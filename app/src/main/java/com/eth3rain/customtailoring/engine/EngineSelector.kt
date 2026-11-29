package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.InferenceMode

/** 引擎选择的结果。 */
sealed interface EngineDecision {
    data object UseLocal : EngineDecision

    data object UseCloud : EngineDecision

    /** 条件不满足，用演示引擎顶替。界面上必须标明这是演示结果。 */
    data object UseDemo : EngineDecision

    data class Reject(val reason: String, val action: EngineAction) : EngineDecision
}

/**
 * 按用户选的推理方式和实际可用性决定用哪个引擎。
 * 尊重用户在本地和云端之间的选择，两者之间不互相顶替，只允许回落到演示引擎。
 */
object EngineSelector {

    fun decide(
        mode: InferenceMode,
        localReady: Boolean,
        cloudReady: Boolean,
        demoAllowed: Boolean,
    ): EngineDecision = when (mode) {
        InferenceMode.LOCAL -> when {
            localReady -> EngineDecision.UseLocal
            demoAllowed -> EngineDecision.UseDemo
            else -> EngineDecision.Reject("本地模型还没有下载", EngineAction.DOWNLOAD_MODEL)
        }
        InferenceMode.CLOUD -> when {
            cloudReady -> EngineDecision.UseCloud
            demoAllowed -> EngineDecision.UseDemo
            else -> EngineDecision.Reject("还没有配置云端服务地址", EngineAction.CONFIGURE_CLOUD)
        }
    }
}
