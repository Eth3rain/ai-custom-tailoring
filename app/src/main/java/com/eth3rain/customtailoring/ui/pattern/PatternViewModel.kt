package com.eth3rain.customtailoring.ui.pattern

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.EngineUnavailableException
import com.eth3rain.customtailoring.domain.InferenceMode
import com.eth3rain.customtailoring.domain.PatternEngine
import com.eth3rain.customtailoring.domain.PatternResult
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.StageProgress
import com.eth3rain.customtailoring.engine.EngineRouter
import com.eth3rain.customtailoring.ui.components.EngineExpectation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** 制版流程的三个步骤。 */
enum class PatternStep {
    /** 描述想要的衣服。 */
    DESIGN,

    /** 引擎执行中。 */
    GENERATING,

    /** 查看制版结果。 */
    RESULT,
}

private const val MAX_REFERENCES = 4

data class PatternUiState(
    val loaded: Boolean = false,
    val recordMissing: Boolean = false,
    val sex: Sex = Sex.UNSPECIFIED,
    val measurements: BodyMeasurements = BodyMeasurements(),
    val step: PatternStep = PatternStep.DESIGN,
    val spec: PatternSpec = PatternSpec(),
    val expectation: EngineExpectation = EngineExpectation(),
    val progress: StageProgress? = null,
    val pattern: PatternResult? = null,
    val usedDemo: Boolean = false,
    val error: String? = null,
    val errorAction: EngineAction? = null,
    val importing: Boolean = false,
)

class PatternViewModel(
    private val container: AppContainer,
    private val recordId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(PatternUiState())
    val state: StateFlow<PatternUiState> = _state.asStateFlow()

    val inferenceMode: StateFlow<InferenceMode> = container.settings.settings
        .map { it.inferenceMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InferenceMode.LOCAL)

    private var generateJob: Job? = null

    init {
        viewModelScope.launch { load() }
    }

    /** 进来时如果这条记录已经制过版，直接显示上一次的结果。 */
    private suspend fun load() {
        val record = container.records.get(recordId)
        if (record == null) {
            _state.update { it.copy(loaded = true, recordMissing = true) }
            return
        }
        val existing = record.pattern
        _state.update {
            it.copy(
                loaded = true,
                sex = record.hints.sex,
                measurements = record.measurements ?: BodyMeasurements(),
                spec = existing?.spec ?: PatternSpec(),
                step = if (existing != null) PatternStep.RESULT else PatternStep.DESIGN,
                pattern = existing,
                usedDemo = existing?.engine == EngineKind.DEMO,
            )
        }
        if (existing == null) refreshExpectation()
    }

    fun updateSpec(transform: (PatternSpec) -> PatternSpec) {
        _state.update { it.copy(spec = transform(it.spec)) }
    }

    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.photos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.photos.discardCapture(target)

    fun addReferences(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val room = (MAX_REFERENCES - _state.value.spec.referencePhotoPaths.size).coerceAtLeast(0)
            val imported = uris.take(room).mapNotNull { container.photos.import(it) }
            _state.update {
                it.copy(
                    spec = it.spec.copy(referencePhotoPaths = it.spec.referencePhotoPaths + imported),
                    importing = false,
                )
            }
            refreshExpectation()
        }
    }

    fun addCapturedReference(target: PhotoStore.CaptureTarget) {
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = container.photos.importFile(target.file.path)
            container.photos.discardCapture(target)
            _state.update {
                val paths = it.spec.referencePhotoPaths
                it.copy(
                    spec = if (imported != null && paths.size < MAX_REFERENCES) {
                        it.spec.copy(referencePhotoPaths = paths + imported)
                    } else {
                        it.spec
                    },
                    importing = false,
                )
            }
            refreshExpectation()
        }
    }

    fun removeReference(path: String) {
        _state.update { it.copy(spec = it.spec.copy(referencePhotoPaths = it.spec.referencePhotoPaths - path)) }
        container.photos.delete(path)
        viewModelScope.launch { refreshExpectation() }
    }

    /** 回到设计页时重新预估引擎。 */
    fun backToDesign() {
        _state.update { it.copy(step = PatternStep.DESIGN, error = null) }
        viewModelScope.launch { refreshExpectation() }
    }

    private suspend fun refreshExpectation() {
        val expectation = when (val resolved = container.engines.pattern()) {
            is EngineRouter.Resolved.Ready -> EngineExpectation(kind = resolved.engine.kind)
            is EngineRouter.Resolved.DemoFallback -> EngineExpectation(kind = EngineKind.DEMO, fallbackToDemo = true)
            is EngineRouter.Resolved.Unavailable -> EngineExpectation(unavailableReason = resolved.reason, action = resolved.action)
        }
        _state.update { it.copy(expectation = expectation) }
    }

    fun generate() {
        if (generateJob?.isActive == true) return
        val current = _state.value
        if (current.expectation.unavailableReason != null) return
        if (current.spec.source == PatternSource.REFERENCE && current.spec.referencePhotoPaths.isEmpty()) {
            _state.update { it.copy(error = "请先添加至少一张款式参考图") }
            return
        }
        generateJob = viewModelScope.launch {
            _state.update { it.copy(step = PatternStep.GENERATING, progress = null, error = null) }
            when (val resolved = container.engines.pattern()) {
                is EngineRouter.Resolved.Unavailable ->
                    _state.update { it.copy(step = PatternStep.DESIGN, error = resolved.reason, errorAction = resolved.action) }
                is EngineRouter.Resolved.Ready -> run(resolved.engine, fallback = false)
                is EngineRouter.Resolved.DemoFallback -> run(resolved.engine, fallback = true)
            }
        }
    }

    fun cancel() {
        generateJob?.cancel()
        _state.update { it.copy(step = PatternStep.DESIGN) }
    }

    private suspend fun run(engine: PatternEngine, fallback: Boolean) {
        val current = _state.value
        try {
            val result = engine.generate(current.measurements, current.spec, current.sex) { progress ->
                _state.update { it.copy(progress = progress) }
            }
            // 结果直接存进记录，用户离开也不会丢
            container.records.get(recordId)?.let { record ->
                val defaultName = "${result.spec.category.label} · ${result.spec.style.label}"
                container.records.save(record.copy(pattern = result, name = record.name.ifBlank { defaultName }))
            }
            _state.update { it.copy(pattern = result, usedDemo = fallback, step = PatternStep.RESULT) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    step = PatternStep.DESIGN,
                    error = when (e) {
                        is IllegalArgumentException -> e.message ?: "输入有误"
                        is IOException -> "网络或文件读写失败：${e.message ?: "未知原因"}"
                        else -> e.message ?: "出错了，请重试"
                    },
                    errorAction = (e as? EngineUnavailableException)?.action,
                )
            }
        }
    }
}
