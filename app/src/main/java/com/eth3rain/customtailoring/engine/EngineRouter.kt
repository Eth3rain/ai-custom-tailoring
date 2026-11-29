package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.MeasurementEngine
import com.eth3rain.customtailoring.domain.PatternEngine
import kotlinx.coroutines.flow.first

/**
 * 引擎路由：读取用户的推理方式设置，结合本地模型和云端服务的实际可用性，给出要用的引擎。
 */
class EngineRouter(
    private val settings: SettingsRepository,
    private val dependencies: Dependencies,
) {
    /** 各引擎的提供者。本地引擎返回 null 表示对应的模型还没下载。 */
    class Dependencies(
        val localMeasurement: () -> MeasurementEngine?,
        val localPattern: () -> PatternEngine?,
        val cloudMeasurement: MeasurementEngine,
        val cloudPattern: PatternEngine,
        val demoMeasurement: MeasurementEngine,
        val demoPattern: PatternEngine,
    )

    sealed interface Resolved<out T> {
        data class Ready<T>(val engine: T) : Resolved<T>

        /** 用户选的引擎条件不满足，用演示引擎顶上了，界面要提示用户。 */
        data class DemoFallback<T>(val engine: T) : Resolved<T>

        data class Unavailable(val reason: String, val action: EngineAction) : Resolved<Nothing>
    }

    suspend fun measurement(): Resolved<MeasurementEngine> {
        val local = dependencies.localMeasurement()
        return when (val decision = decide(local != null)) {
            EngineDecision.UseLocal -> Resolved.Ready(checkNotNull(local))
            EngineDecision.UseCloud -> Resolved.Ready(dependencies.cloudMeasurement)
            EngineDecision.UseDemo -> Resolved.DemoFallback(dependencies.demoMeasurement)
            is EngineDecision.Reject -> Resolved.Unavailable(decision.reason, decision.action)
        }
    }

    suspend fun pattern(): Resolved<PatternEngine> {
        val local = dependencies.localPattern()
        return when (val decision = decide(local != null)) {
            EngineDecision.UseLocal -> Resolved.Ready(checkNotNull(local))
            EngineDecision.UseCloud -> Resolved.Ready(dependencies.cloudPattern)
            EngineDecision.UseDemo -> Resolved.DemoFallback(dependencies.demoPattern)
            is EngineDecision.Reject -> Resolved.Unavailable(decision.reason, decision.action)
        }
    }

    private suspend fun decide(localReady: Boolean): EngineDecision {
        val current = settings.settings.first()
        return EngineSelector.decide(
            mode = current.inferenceMode,
            localReady = localReady,
            cloudReady = current.cloudConfigured,
            demoAllowed = current.demoMode,
        )
    }
}
