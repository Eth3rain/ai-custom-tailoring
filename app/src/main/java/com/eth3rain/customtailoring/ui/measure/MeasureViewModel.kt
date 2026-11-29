package com.eth3rain.customtailoring.ui.measure

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.EngineUnavailableException
import com.eth3rain.customtailoring.domain.InferenceMode
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.MeasurementEngine
import com.eth3rain.customtailoring.domain.MeasurementHints
import com.eth3rain.customtailoring.domain.PhotoDeduper
import com.eth3rain.customtailoring.domain.StageProgress
import com.eth3rain.customtailoring.engine.EngineRouter
import com.eth3rain.customtailoring.ui.components.EngineExpectation
import com.eth3rain.customtailoring.util.FileHashes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** 量体流程的五个步骤。 */
enum class MeasureStep {
    /** 拍摄指引。 */
    GUIDE,

    /** 选择照片。 */
    PHOTOS,

    /** 填写辅助信息并确认推理方式。 */
    HINTS,

    /** 引擎执行中。 */
    ANALYZING,

    /** 查看和微调结果。 */
    RESULT,
}

data class MeasureUiState(
    val recordId: String? = null,
    val step: MeasureStep = MeasureStep.GUIDE,
    val photoPaths: List<String> = emptyList(),
    val hints: MeasurementHints = MeasurementHints(),
    val expectation: EngineExpectation = EngineExpectation(),
    val progress: StageProgress? = null,
    val measurements: BodyMeasurements? = null,
    val engineKind: EngineKind? = null,
    val usedDemo: Boolean = false,
    val durationMs: Long = 0,
    val error: String? = null,
    val errorAction: EngineAction? = null,

    /** 正在导入照片。 */
    val importing: Boolean = false,
)

class MeasureViewModel(
    private val container: AppContainer,
    private val initialRecordId: String?,
) : ViewModel() {

    private val _state = MutableStateFlow(MeasureUiState(recordId = initialRecordId))
    val state: StateFlow<MeasureUiState> = _state.asStateFlow()

    private val _notices = Channel<String>(Channel.BUFFERED)

    /** 只显示一次的提示，例如「这张照片已经添加过了」。 */
    val notices: Flow<String> = _notices.receiveAsFlow()

    val inferenceMode: StateFlow<InferenceMode> = container.settings.settings
        .map { it.inferenceMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InferenceMode.LOCAL)

    private var analysisJob: Job? = null

    init {
        viewModelScope.launch {
            val record = initialRecordId?.let { container.records.get(it) }
            val photos = record?.photoPaths.orEmpty()
            _state.update {
                it.copy(
                    photoPaths = photos,
                    hints = record?.hints ?: MeasurementHints(),
                    step = MeasureFlow.startStep(photos.size),
                )
            }
        }
    }

    /** 从系统相机拍照用的临时文件。 */
    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.photos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.photos.discardCapture(target)

    fun addFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = uris.mapNotNull { container.photos.import(it) }
            acceptImported(imported, failureMessage = "没能读取这些照片，请换一张试试")
        }
    }

    fun addFromCapture(target: PhotoStore.CaptureTarget) {
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = container.photos.importFile(target.file.path)
            container.photos.discardCapture(target)
            acceptImported(listOfNotNull(imported), failureMessage = "没能读取刚拍的照片")
        }
    }

    /**
     * 把导入好的照片并入记录，并按流程规则推进步骤。
     * 和已有照片重复的不要，并用提示条告诉用户；一张都没有加进去时给出提示。
     */
    private suspend fun acceptImported(imported: List<String>, failureMessage: String) {
        if (imported.isEmpty()) {
            _state.update { it.copy(importing = false, error = failureMessage) }
            return
        }
        // 同一张照片每导入一次都会另存为新文件，路径不同，要按内容判断是否重复
        val picked = withContext(Dispatchers.IO) {
            val existing = _state.value.photoPaths.map { FileHashes.sha256(File(it)) ?: it }
            val candidates = imported.mapNotNull { path ->
                FileHashes.sha256(File(path))?.let { PhotoDeduper.Candidate(path = path, digest = it) }
            }
            PhotoDeduper.pickNew(existingDigests = existing, candidates = candidates)
        }
        // 重复的和读不出来的都不留在磁盘上
        (imported - picked.added).forEach(container.photos::delete)
        val skipped = picked.duplicates.size
        if (skipped > 0) {
            _notices.send(
                when {
                    picked.added.isEmpty() && skipped == 1 -> "这张照片已经添加过了"
                    picked.added.isEmpty() -> "这几张照片都已经添加过了"
                    else -> "已跳过 $skipped 张重复的照片"
                },
            )
        }
        if (picked.added.isEmpty()) {
            _state.update { it.copy(importing = false, error = if (skipped > 0) null else failureMessage) }
            return
        }
        _state.update {
            val photos = (it.photoPaths + picked.added).distinct()
            it.copy(
                photoPaths = photos,
                importing = false,
                step = MeasureFlow.stepAfterPhotosAdded(it.step, photos.size),
            )
        }
        persistDraft()
    }

    fun removePhoto(path: String) {
        _state.update { it.copy(photoPaths = it.photoPaths - path) }
        container.photos.delete(path)
        viewModelScope.launch { persistDraft() }
    }

    fun setHints(hints: MeasurementHints) {
        _state.update { it.copy(hints = hints) }
        viewModelScope.launch { persistDraft() }
    }

    fun goTo(step: MeasureStep) {
        _state.update { it.copy(step = step, error = null) }
    }

    /** 进入确认页时预估这次会用到的引擎。 */
    fun prepareHintsStep() {
        _state.update { it.copy(step = MeasureStep.HINTS, error = null) }
        viewModelScope.launch {
            val expectation = when (val resolved = container.engines.measurement()) {
                is EngineRouter.Resolved.Ready -> EngineExpectation(kind = resolved.engine.kind)
                is EngineRouter.Resolved.DemoFallback -> EngineExpectation(kind = EngineKind.DEMO, fallbackToDemo = true)
                is EngineRouter.Resolved.Unavailable ->
                    EngineExpectation(unavailableReason = resolved.reason, action = resolved.action)
            }
            _state.update { it.copy(expectation = expectation) }
        }
    }

    fun analyze() {
        val photos = _state.value.photoPaths
        if (photos.isEmpty() || analysisJob?.isActive == true) return
        analysisJob = viewModelScope.launch {
            _state.update { it.copy(step = MeasureStep.ANALYZING, progress = null, error = null) }
            when (val resolved = container.engines.measurement()) {
                is EngineRouter.Resolved.Unavailable ->
                    _state.update { it.copy(step = MeasureStep.HINTS, error = resolved.reason, errorAction = resolved.action) }
                is EngineRouter.Resolved.Ready -> run(resolved.engine, fallback = false)
                is EngineRouter.Resolved.DemoFallback -> run(resolved.engine, fallback = true)
            }
        }
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
        _state.update { it.copy(step = MeasureStep.HINTS) }
    }

    private suspend fun run(engine: MeasurementEngine, fallback: Boolean) {
        val startedAt = SystemClock.elapsedRealtime()
        val current = _state.value
        try {
            val result = engine.measure(current.photoPaths, current.hints) { progress ->
                _state.update { it.copy(progress = progress) }
            }
            _state.update {
                it.copy(
                    measurements = result,
                    engineKind = engine.kind,
                    usedDemo = fallback,
                    durationMs = SystemClock.elapsedRealtime() - startedAt,
                    step = MeasureStep.RESULT,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    step = MeasureStep.HINTS,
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

    /** 用户微调某一项；传 null 表示清除这一项。 */
    fun adjust(id: MeasureId, value: Double?) {
        val measurements = _state.value.measurements ?: return
        val next = if (value == null) {
            BodyMeasurements(measurements.values - id, measurements.confidence - id)
        } else {
            // 用户改过的值视为确认值
            BodyMeasurements(measurements.values + (id to value), measurements.confidence + (id to 1.0))
        }
        _state.update { it.copy(measurements = next) }
    }

    /** 返回键：在流程内部逐步后退，已经在第一步时由调用方退出页面。 */
    fun back() {
        when (_state.value.step) {
            MeasureStep.ANALYZING -> cancelAnalysis()
            MeasureStep.RESULT -> _state.update { it.copy(step = MeasureStep.HINTS, error = null) }
            MeasureStep.HINTS -> _state.update { it.copy(step = MeasureStep.PHOTOS, error = null) }
            MeasureStep.PHOTOS -> _state.update { it.copy(step = MeasureStep.GUIDE, error = null) }
            MeasureStep.GUIDE -> Unit
        }
    }

    /** 保存结果并进入下一步。 */
    fun saveAndContinue(onDone: (String) -> Unit) {
        viewModelScope.launch {
            val current = _state.value
            val base = current.recordId?.let { container.records.get(it) } ?: container.records.create()
            val saved = container.records.save(
                base.copy(
                    photoPaths = current.photoPaths,
                    hints = current.hints,
                    measurements = current.measurements,
                ),
            )
            _state.update { it.copy(recordId = saved.id) }
            onDone(saved.id)
        }
    }

    /** 中途退出时也不丢照片和辅助信息。 */
    private suspend fun persistDraft() {
        val current = _state.value
        if (current.photoPaths.isEmpty() && current.hints == MeasurementHints()) return
        val base = current.recordId?.let { container.records.get(it) } ?: container.records.create()
        val saved = container.records.save(base.copy(photoPaths = current.photoPaths, hints = current.hints))
        _state.update { it.copy(recordId = saved.id) }
    }
}
