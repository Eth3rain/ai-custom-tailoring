package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.TailoringGateway
import kotlinx.coroutines.flow.first

/** 量体制版大模型的选择入口：填了量体服务地址就用它，否则演示模式下用演示实现顶上。 */
class TailoringRouter(
    private val settings: SettingsRepository,
    private val cloud: TailoringGateway,
    private val demo: TailoringGateway,
) {
    sealed interface Resolved {
        data class Ready(val gateway: TailoringGateway) : Resolved

        /** 量体服务还没配置，用演示实现顶上了，界面要提示用户这是演示。 */
        data class DemoFallback(val gateway: TailoringGateway) : Resolved

        data class Unavailable(val reason: String, val action: EngineAction) : Resolved
    }

    suspend fun resolve(): Resolved {
        val current = settings.settings.first()
        return when {
            current.cloudConfigured -> Resolved.Ready(cloud)
            current.demoMode -> Resolved.DemoFallback(demo)
            else -> Resolved.Unavailable("还没有填写量体服务地址", EngineAction.CONFIGURE_CLOUD)
        }
    }
}
