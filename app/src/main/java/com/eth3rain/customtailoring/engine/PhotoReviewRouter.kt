package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.PhotoReviewer
import kotlinx.coroutines.flow.first

/** 照片检查的路由：和量体制版的对话一样，先看量体服务地址填没填，再看演示模式开没开。 */
class PhotoReviewRouter(
    private val settings: SettingsRepository,
    private val cloud: PhotoReviewer,
    private val demo: PhotoReviewer,
) {
    sealed interface Resolved {
        data class Ready(val reviewer: PhotoReviewer) : Resolved

        /** 量体服务还没配置，演示模式下用演示检查顶上，界面要提示用户这是演示。 */
        data class DemoFallback(val reviewer: PhotoReviewer) : Resolved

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
