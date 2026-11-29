package com.eth3rain.customtailoring.domain

/** 量体引擎：输入照片路径，输出身体数据。 */
interface MeasurementEngine {
    val kind: EngineKind

    suspend fun measure(
        photos: List<String>,
        hints: MeasurementHints,
        onProgress: (StageProgress) -> Unit = {},
    ): BodyMeasurements
}

/** 制版引擎：输入身体数据与款式描述，输出规格表和版型。 */
interface PatternEngine {
    val kind: EngineKind

    suspend fun generate(
        measurements: BodyMeasurements,
        spec: PatternSpec,
        sex: Sex,
        onProgress: (StageProgress) -> Unit = {},
    ): PatternResult
}

/** 引擎不可用时抛出，message 是给用户看的原因，action 是建议的下一步。 */
class EngineUnavailableException(
    message: String,
    val action: EngineAction,
) : Exception(message)

enum class EngineAction {
    /** 去模型页下载本地模型。 */
    DOWNLOAD_MODEL,

    /** 去设置页配置云端地址。 */
    CONFIGURE_CLOUD,

    /** 去设置页配置 AI 助手服务。 */
    CONFIGURE_AGENT,

    /** 去设置页开启演示模式。 */
    ENABLE_DEMO,
}
