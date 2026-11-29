package com.eth3rain.customtailoring.domain

import kotlinx.serialization.Serializable

/** Agent 可以请求前端执行的操作类型。 */
@Serializable
enum class ActionType {
    /** 跳转页面。target 取 Routes 中的名称：home / measure / records / models / settings。 */
    NAVIGATE,

    /** 切换推理方式。target 取 local 或 cloud。 */
    SET_MODE,

    /** 基于某条记录开始下一步。target 为记录 id，可为空表示最近一条。 */
    CONTINUE_RECORD,
}

/** Agent 回复中附带的一个操作建议，界面渲染成可点击的操作卡片。 */
@Serializable
data class AgentAction(
    val type: ActionType,
    val target: String = "",
    /** 界面上显示的按钮文字。 */
    val label: String,
    /** 会改变状态的操作执行前需要用户确认。 */
    val requiresConfirm: Boolean = false,
)

/** Agent 可以看到的应用上下文，随每次请求发送。 */
@Serializable
data class AgentContext(
    val currentRoute: String,
    val inferenceMode: InferenceMode,
    val demoMode: Boolean,
    val recordSummary: String,
)

@Serializable
data class AgentMessage(
    val role: String,
    val content: String,
)

/** 一次对话请求。 */
data class AgentRequest(
    val history: List<AgentMessage>,
    val context: AgentContext,
)

/** 对话流式返回的事件。 */
sealed interface AgentEvent {
    /** 一段增量文本。 */
    data class Token(val text: String) : AgentEvent

    /** 回复中解析出的操作建议。 */
    data class Actions(val actions: List<AgentAction>) : AgentEvent

    /** 流结束。 */
    data object Done : AgentEvent

    /** 出错，流终止。 */
    data class Error(val message: String) : AgentEvent
}

/** Agent 服务的接入方式。 */
interface AgentGateway {
    val kind: EngineKind

    fun chat(request: AgentRequest): kotlinx.coroutines.flow.Flow<AgentEvent>
}
