package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.MeasurementEngine
import com.eth3rain.customtailoring.domain.PatternEngine
import kotlinx.coroutines.flow.first

/** 引擎路由：结合量体服务地址的配置情况和演示模式开关，给出要用的引擎。 */
class EngineRouter(
    private val settings: SettingsRepository,
    private val dependencies: Dependencies,
) {
    class Dependencies(
        val cloudMeasurement: MeasurementEngine,
        val cloudPattern: PatternEngine,
        val demoMeasurement: MeasurementEngine,
        val demoPattern: PatternEngine,
    )

    sealed interface Resolved<out T> {
        data class Ready<T>(val engine: T) : Resolved<T>

        /** 量体服务还没配置，用演示引擎顶上了，界面要提示用户。 */
        data class DemoFallback<T>(val engine: T) : Resolved<T>

        data class Unavailable(val reason: String, val action: EngineAction) : Resolved<Nothing>
    }

    suspend fun measurement(): Resolved<MeasurementEngine> =
        resolve(dependencies.cloudMeasurement, dependencies.demoMeasurement)

    suspend fun pattern(): Resolved<PatternEngine> =
        resolve(dependencies.cloudPattern, dependencies.demoPattern)

    private suspend fun <T> resolve(cloud: T, demo: T): Resolved<T> {
        val current = settings.settings.first()
        return when {
            current.cloudConfigured -> Resolved.Ready(cloud)
            current.demoMode -> Resolved.DemoFallback(demo)
            else -> Resolved.Unavailable("还没有填写量体服务地址", EngineAction.CONFIGURE_CLOUD)
        }
    }
}
