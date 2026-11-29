package com.eth3rain.customtailoring.agent

import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.AgentGateway
import com.eth3rain.customtailoring.domain.EngineAction
import kotlinx.coroutines.flow.first

/** 决定这次对话用真实 Agent 还是演示助手：配置了服务地址就用真实的，否则在演示模式下用演示助手。 */
class AgentRouter(
    private val settings: SettingsRepository,
    private val cloud: AgentGateway,
    private val demo: AgentGateway,
) {
    sealed interface Resolved {
        data class Ready(val gateway: AgentGateway) : Resolved

        data class DemoFallback(val gateway: AgentGateway) : Resolved

        data class Unavailable(val reason: String, val action: EngineAction) : Resolved
    }

    suspend fun resolve(): Resolved {
        val current = settings.settings.first()
        return when {
            current.agentConfigured -> Resolved.Ready(cloud)
            current.demoMode -> Resolved.DemoFallback(demo)
            else -> Resolved.Unavailable("还没有配置 AI 助手服务", EngineAction.CONFIGURE_AGENT)
        }
    }
}
