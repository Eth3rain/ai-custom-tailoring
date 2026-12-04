package com.eth3rain.customtailoring.ui.flow

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.flow.TailoringRouter
import com.eth3rain.customtailoring.domain.TailoringGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FlowUiState(
    val loaded: Boolean = false,
    /** 这条记录已经不存在。 */
    val missing: Boolean = false,
    val stage: FlowStage = FlowStage.INFO,
    val profile: FlowProfile = FlowProfile(),
    val measurements: BodyMeasurements? = null,
    val pattern: FlowPattern? = null,
    val exports: List<String> = emptyList(),
    val messages: List<FlowMessage> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    /** 这次对话用的是云端的大模型，还是演示实现。 */
    val gatewayKind: EngineKind? = null,
    val usedDemo: Boolean = false,
    val unavailableReason: String? = null,
    val unavailableAction: EngineAction? = null,
) {
    /** 存进记录、发给模型的状态：不带出错的提示，也不带还在输出中的那一条。 */
    fun toFlowState(): FlowState = FlowState(
        stage = stage,
        profile = profile,
        measurements = measurements,
        pattern = pattern,
        exports = exports,
        messages = messages.filterNot { it.error || it.streaming },
    )
}

/**
 * 对话流程页的状态机。选完照片、通过检查之后进来，和大模型一问一答地完成
 * 资料 → 量体 → 制版 → 试穿 → 保存。每一轮的把关规则在 [FlowRules]，这里只负责调度和存盘。
 */
class FlowViewModel(
    private val container: AppContainer,
    private val recordId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(FlowUiState())
    val state: StateFlow<FlowUiState> = _state.asStateFlow()

    private var photos: List<String> = emptyList()

    private var nextId = 1L

    private var job: Job? = null

    /** 上一轮模型想进入下一阶段、被拦下的原因，随下一次请求告诉模型。 */
    private var blocked: String? = null

    /** 最近一次发出去的用户消息，出错时用它重试。 */
    private var lastUser: FlowMessage? = null

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        container.profile.ensureLoaded()
        val record = container.records.get(recordId)
        if (record == null) {
            _state.update { it.copy(loaded = true, missing = true) }
            return
        }
        photos = record.photoPaths
        val saved = record.flow
        if (saved == null || saved.messages.isEmpty()) {
            // 新开始一次对话：资料先用「我的 → 个人资料」里填过的
            val profile = saved?.profile?.takeIf { it != FlowProfile() } ?: FlowProfile.from(container.profile.current())
            _state.value = FlowUiState(
                loaded = true,
                stage = saved?.stage ?: FlowStage.INFO,
                profile = profile,
                measurements = saved?.measurements,
                pattern = saved?.pattern,
                exports = saved?.exports.orEmpty(),
            )
            deliver(FlowMessage(nextId++, FlowRole.USER, FlowRequest.OPENING))
        } else {
            nextId = saved.messages.maxOf { it.id } + 1
            // 上次没等到回复的那一句还能重试
            lastUser = saved.messages.lastOrNull { it.role == FlowRole.USER }
            _state.value = FlowUiState(
                loaded = true,
                stage = saved.stage,
                profile = saved.profile,
                measurements = saved.measurements,
                pattern = saved.pattern,
                exports = saved.exports,
                messages = saved.messages,
            )
        }
    }

    fun setInput(value: String) = _state.update { it.copy(input = value) }

    /** 固定的「下一步」按钮。 */
    fun advance() = send(ADVANCE_TEXT)

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || _state.value.busy) return
        deliver(FlowMessage(nextId++, FlowRole.USER, text))
    }

    /** 把上一句再发一遍。 */
    fun retry() {
        val again = lastUser ?: return
        if (_state.value.busy) return
        _state.update { it.copy(messages = it.messages.filterNot { message -> message.error }) }
        deliver(again.copy(id = nextId++))
    }

    // ───────────────────────── 附件：相册和拍照 ─────────────────────────

    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.photos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.photos.discardCapture(target)

    /** 带着图片发一句；输入框里有文字就一起发。 */
    fun addFromUris(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.busy) return
        viewModelScope.launch {
            val paths = uris.take(MAX_ATTACHMENTS).mapNotNull { container.photos.import(it) }
            if (paths.isNotEmpty()) deliver(FlowMessage(nextId++, FlowRole.USER, _state.value.input.trim(), imagePaths = paths))
        }
    }

    fun addFromCapture(target: PhotoStore.CaptureTarget) {
        if (_state.value.busy) return
        viewModelScope.launch {
            val imported = container.photos.importFile(target.file.path)
            container.photos.discardCapture(target)
            if (imported != null) deliver(FlowMessage(nextId++, FlowRole.USER, _state.value.input.trim(), imagePaths = listOf(imported)))
        }
    }

    // ───────────────────────── 一轮对话 ─────────────────────────

    private fun deliver(user: FlowMessage) {
        if (_state.value.busy) return
        lastUser = user
        val pending = FlowMessage(nextId++, FlowRole.ASSISTANT, streaming = true)
        _state.update {
            it.copy(
                messages = it.messages + user + pending,
                input = "",
                busy = true,
                unavailableReason = null,
                unavailableAction = null,
            )
        }
        job = viewModelScope.launch {
            when (val resolved = container.tailoring.resolve()) {
                is TailoringRouter.Resolved.Unavailable -> _state.update {
                    it.copy(
                        // 没有模型可用时把这一问一答都收回去，输入框里的字留着
                        messages = it.messages.filterNot { message -> message.id == pending.id || message.id == user.id },
                        busy = false,
                        input = if (user.text == FlowRequest.OPENING || user.imagePaths.isNotEmpty()) "" else user.text,
                        unavailableReason = resolved.reason,
                        unavailableAction = resolved.action,
                    )
                }

                is TailoringRouter.Resolved.Ready -> stream(resolved.gateway, pending, user, usedDemo = false)
                is TailoringRouter.Resolved.DemoFallback -> stream(resolved.gateway, pending, user, usedDemo = true)
            }
        }
    }

    private suspend fun stream(gateway: TailoringGateway, pending: FlowMessage, user: FlowMessage, usedDemo: Boolean) {
        val before = _state.value
        val history = before.messages.filter {
            it.id != pending.id && it.id != user.id && !it.error && it.role != FlowRole.NOTICE
        }
        val request = FlowRequest(
            state = before.toFlowState().copy(messages = emptyList()),
            photos = photos,
            history = history,
            message = user,
            blocked = blocked.also { blocked = null },
        )
        var block: FlowBlock? = null

        fun patch(change: (FlowMessage) -> FlowMessage) {
            _state.update { s -> s.copy(messages = s.messages.map { if (it.id == pending.id) change(it) else it }) }
        }

        try {
            gateway.chat(request).collect { event ->
                when (event) {
                    is FlowEvent.Token -> patch { it.copy(text = it.text + event.text) }
                    is FlowEvent.Block -> block = event.block
                    FlowEvent.Done -> patch { it.copy(streaming = false) }
                    is FlowEvent.Error -> patch { it.copy(streaming = false, error = true, text = event.message) }
                }
            }
        } catch (e: CancellationException) {
            patch { it.copy(streaming = false) }
            throw e
        } catch (e: Exception) {
            patch { it.copy(streaming = false, error = true, text = e.message ?: "连接失败，请稍后再试") }
        } finally {
            _state.update { it.copy(busy = false, gatewayKind = gateway.kind, usedDemo = usedDemo) }
        }

        val reply = _state.value.messages.firstOrNull { it.id == pending.id } ?: return
        settle(before.toFlowState().copy(messages = emptyList()), block, reply, user.text)
    }

    /**
     * 一轮结束：把数据块并入状态，再决定放不放行模型声明的阶段，最后存盘。
     * 回复出错时对话原样存下来，下次进来还能重试；被拦下时插一条提示，并把原因留给下一次请求。
     * [block] 为空表示这一轮模型只说了话，没有附带数据。
     */
    private suspend fun settle(base: FlowState, block: FlowBlock?, reply: FlowMessage, userText: String) {
        // 出错的这一轮不算数：数据不并入，阶段不前进
        val data = block?.takeIf { !reply.error } ?: FlowBlock()
        val withData = FlowRules.apply(base, data)
        var next = withData
        var notice: String? = null
        val requested = data.stage
        if (requested != null && requested != withData.stage) {
            when (val verdict = FlowRules.check(withData.stage, requested, withData, userText)) {
                is FlowRules.Advance.Allowed -> next = withData.copy(stage = verdict.stage)
                is FlowRules.Advance.Blocked -> {
                    notice = verdict.userReason
                    blocked = verdict.reason
                }

                FlowRules.Advance.Unchanged -> Unit
            }
        }
        val answered = if (reply.error) {
            reply
        } else {
            reply.copy(
                streaming = false,
                card = FlowCard(
                    profile = data.profile?.let { next.profile },
                    measurements = data.measurements?.let { next.measurements },
                    pattern = data.pattern?.let { next.pattern },
                    exports = data.exports.orEmpty(),
                ).takeUnless { it.isEmpty },
                suggestions = data.suggestions.filter { it.isNotBlank() }.distinct().take(MAX_SUGGESTIONS),
            )
        }
        val messages = _state.value.messages.map { if (it.id == reply.id) answered else it } +
            (notice?.let { listOf(FlowMessage(nextId++, FlowRole.NOTICE, it)) } ?: emptyList())
        val finalState = next.copy(messages = messages)
        _state.update {
            it.copy(
                stage = finalState.stage,
                profile = finalState.profile,
                measurements = finalState.measurements,
                pattern = finalState.pattern,
                exports = finalState.exports,
                messages = messages,
            )
        }
        persist(finalState)
    }

    /** 对话状态存进记录；量体和制版的结果同时写进记录原有的字段，详情页照常能看。 */
    private suspend fun persist(flow: FlowState) {
        val record = container.records.get(recordId) ?: return
        container.records.save(
            record.copy(
                flow = flow,
                hints = if (flow.profile != FlowProfile()) flow.profile.toHints() else record.hints,
                measurements = flow.measurements ?: record.measurements,
                pattern = flow.pattern?.toPatternResult() ?: record.pattern,
            ),
        )
    }

    private companion object {
        const val ADVANCE_TEXT = "下一步"

        /** 一次最多带几张图。 */
        const val MAX_ATTACHMENTS = 4

        /** 最多显示几条快捷回复。 */
        const val MAX_SUGGESTIONS = 4
    }
}
