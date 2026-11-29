package com.eth3rain.customtailoring.ui.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.InferenceMode
import com.eth3rain.customtailoring.domain.ModelEntry
import com.eth3rain.customtailoring.domain.ModelInfo
import com.eth3rain.customtailoring.domain.ModelTask
import com.eth3rain.customtailoring.engine.local.OnnxSessions
import com.eth3rain.customtailoring.engine.local.SelfTestRunner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 「运行自检」的状态。 */
sealed interface SelfTestState {
    data object Idle : SelfTestState
    data object Running : SelfTestState
    data class Done(val report: SelfTestRunner.Report) : SelfTestState
}

class ModelsViewModel(private val container: AppContainer) : ViewModel() {

    val entries: StateFlow<List<ModelEntry>> = container.models.entries

    val registryError: StateFlow<String?> = container.models.registryError

    val inferenceMode: StateFlow<InferenceMode> = container.settings.settings
        .map { it.inferenceMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InferenceMode.LOCAL)

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _selfTest = MutableStateFlow<SelfTestState>(SelfTestState.Idle)
    val selfTest: StateFlow<SelfTestState> = _selfTest.asStateFlow()

    init {
        refresh()
    }

    fun setMode(mode: InferenceMode) {
        viewModelScope.launch { container.settings.update { it.copy(inferenceMode = mode) } }
    }

    /** 重新拉取服务器清单并扫描本机模型目录。 */
    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            container.models.refreshRegistry()
            container.models.store.scan()
            _refreshing.value = false
        }
    }

    fun download(info: ModelInfo) = container.models.download(info)

    fun pause(id: String) = container.models.pause(id)

    /** 删除模型，同时释放它在内存里的会话。 */
    fun delete(entry: ModelEntry) {
        val path = container.models.store.modelFile(entry.info).path
        container.models.delete(entry.info.id)
        OnnxSessions.release(path)
        if (entry.info.task == ModelTask.SELF_TEST) _selfTest.value = SelfTestState.Idle
    }

    fun runSelfTest() {
        val installed = container.models.installed(ModelTask.SELF_TEST)
        if (installed == null) {
            _selfTest.value = SelfTestState.Done(
                SelfTestRunner.Report(ok = false, message = "自检模型还没有下载", durationMs = 0),
            )
            return
        }
        _selfTest.value = SelfTestState.Running
        viewModelScope.launch {
            _selfTest.value = SelfTestState.Done(SelfTestRunner.run(installed.file, installed.info))
        }
    }
}
