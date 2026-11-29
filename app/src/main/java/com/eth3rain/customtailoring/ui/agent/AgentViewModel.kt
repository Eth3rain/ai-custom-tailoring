package com.eth3rain.customtailoring.ui.agent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.AgentAction
import com.eth3rain.customtailoring.domain.AgentContext
import com.eth3rain.customtailoring.domain.AgentEvent
import com.eth3rain.customtailoring.domain.AgentGateway
import com.eth3rain.customtailoring.domain.AgentMessage
import com.eth3rain.customtailoring.domain.AgentRequest
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.InferenceMode
import com.eth3rain.customtailoring.agent.AgentRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChatRole { USER, ASSISTANT }

data class ChatMessage(
    val id: Long,
    val role: ChatRole,
    val text: String,
    val actions: List<AgentAction> = emptyList(),
    /** 还在接收流式输出。 */
    val streaming: Boolean = false,
    /** 这一条是错误提示而不是助手的回答。 */
    val error: Boolean = false,
)

data class AgentUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    /** 这次对话用的引擎。 */
    val gatewayKind: EngineKind? = null,
    /** 没有配置真实 Agent，正在用演示助手。 */
    val usedDemo: Boolean = false,
    val unavailableReason: String? = null,
    val unavailableAction: EngineAction? = null,
)

/** 按当前状态给出的快捷提问。 */
fun suggestionsFor(state: AgentUiState): List<String> = listOf(
    "怎么拍出合格的照片？",
    "本地模型和云端模型怎么选？",
    if (state.usedDemo) "演示模式是什么意思？" else "量体结果准不准？",
    "带我去做下一步",
)

class AgentViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AgentUiState())
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    private var nextId = 1L

    private var streamJob: Job? = null

    fun setInput(value: String) = _state.update { it.copy(input = value) }

    fun clear() {
        streamJob?.cancel()
        _state.value = AgentUiState()
    }

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || _state.value.busy) return
        val user = ChatMessage(nextId++, ChatRole.USER, text)
        val pending = ChatMessage(nextId++, ChatRole.ASSISTANT, "", streaming = true)
        _state.update {
            it.copy(messages = it.messages + user + pending, input = "", busy = true, unavailableReason = null)
        }
        streamJob = viewModelScope.launch {
            when (val resolved = container.agent.resolve()) {
                is AgentRouter.Resolved.Unavailable -> _state.update {
                    it.copy(
                        messages = it.messages.filterNot { m -> m.id == pending.id },
                        busy = false,
                        unavailableReason = resolved.reason,
                        unavailableAction = resolved.action,
                        gatewayKind = null,
                        usedDemo = false,
                    )
                }
                is AgentRouter.Resolved.Ready -> stream(resolved.gateway, pending.id, usedDemo = false)
                is AgentRouter.Resolved.DemoFallback -> stream(resolved.gateway, pending.id, usedDemo = true)
            }
        }
    }

    private suspend fun stream(gateway: AgentGateway, pendingId: Long, usedDemo: Boolean) {
        val history = _state.value.messages
            .filter { !it.streaming && !it.error && it.text.isNotBlank() }
            .takeLast(12)
            .map { AgentMessage(if (it.role == ChatRole.USER) "user" else "assistant", it.text) }
        val request = AgentRequest(history = history, context = buildContext())

        fun patch(block: (ChatMessage) -> ChatMessage) {
            _state.update { s ->
                s.copy(messages = s.messages.map { if (it.id == pendingId) block(it) else it })
            }
        }

        try {
            gateway.chat(request).collect { event ->
                when (event) {
                    is AgentEvent.Token -> patch { it.copy(text = it.text + event.text) }
                    is AgentEvent.Actions -> patch { it.copy(actions = event.actions) }
                    AgentEvent.Done -> patch { it.copy(streaming = false) }
                    is AgentEvent.Error -> patch { it.copy(streaming = false, error = true, text = event.message) }
                }
            }
        } catch (e: CancellationException) {
            patch { it.copy(streaming = false) }
            throw e
        } catch (e: Exception) {
            patch { it.copy(streaming = false, error = true, text = e.message ?: "连接失败，请稍后再试") }
        } finally {
            _state.update { s ->
                s.copy(
                    busy = false,
                    gatewayKind = gateway.kind,
                    usedDemo = usedDemo,
                    messages = s.messages.map { if (it.id == pendingId) it.copy(streaming = false) else it },
                )
            }
        }
    }

    private suspend fun buildContext(): AgentContext {
        val settings = container.settings.settings.first()
        val latest = container.records.latest()
        val summary = when {
            latest == null -> "还没有任何记录"
            latest.hasPattern -> "最近一条记录已完成量体和制版（${latest.pattern?.spec?.category?.label}），可以去三维试穿"
            latest.hasMeasurements -> "最近一条记录已量体，还没有制版"
            else -> "最近一条记录还没有量体"
        }
        return AgentContext(
            currentRoute = "agent",
            inferenceMode = settings.inferenceMode,
            demoMode = settings.demoMode,
            recordSummary = summary,
        )
    }

    fun setMode(target: String) {
        val mode = if (target.equals("cloud", ignoreCase = true)) InferenceMode.CLOUD else InferenceMode.LOCAL
        viewModelScope.launch { container.settings.update { it.copy(inferenceMode = mode) } }
    }

    /** 「继续上次的」该去哪：有制版结果去试穿，有量体结果去制版，否则从头量体。 */
    suspend fun continueRoute(): String {
        val latest = container.records.latest() ?: return "measure"
        return when {
            latest.hasPattern -> "tryon/${latest.id}"
            latest.hasMeasurements -> "pattern/${latest.id}"
            else -> "measure?recordId=${latest.id}"
        }
    }

    fun isKnownNavigateTarget(target: String): Boolean = target in NAVIGATE_TARGETS

    private companion object {
        val NAVIGATE_TARGETS = setOf("home", "measure", "records", "models", "settings")
    }
}
