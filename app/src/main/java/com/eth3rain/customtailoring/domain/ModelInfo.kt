package com.eth3rain.customtailoring.domain

import kotlinx.serialization.Serializable

/** 模型承担的任务。 */
@Serializable
enum class ModelTask(val label: String) {
    MEASUREMENT("量体"),
    PATTERN("制版"),

    /** 只用来验证「下载 → 校验 → 加载 → 推理」这条通路，不参与业务。 */
    SELF_TEST("通路自检"),
}

@Serializable
enum class ModelFormat(val fileExtension: String) {
    ONNX("onnx"),
    TFLITE("tflite"),
}

/** 模型的输入是什么。 */
@Serializable
enum class ModelInput {
    /** 一张 RGB 照片，尺寸为 inputWidth × inputHeight。 */
    IMAGE,

    /** 身体数据组成的特征向量，按 [MeasureId] 的顺序，单位除以 100。 */
    MEASUREMENTS,
}

/**
 * 把模型的一个标量输出映射到一个含义：
 * 实际值 = 原始值 × multiplier + offset。
 */
@Serializable
data class OutputBinding(
    /** 输出张量名，为空则按 index 取。 */
    val name: String = "",
    val index: Int = 0,

    /** 在张量展平后的下标。 */
    val element: Int = 0,

    /** 对应的量体项目；制版模型的输出不需要填。 */
    val measure: MeasureId? = null,

    /** 界面上显示的名称，例如「衣长」。 */
    val label: String = "",
    val multiplier: Double = 1.0,
    val offset: Double = 0.0,
)

/** 一个可下载的本地模型及其输入输出约定。 */
@Serializable
data class ModelInfo(
    val id: String,
    val task: ModelTask,
    val name: String,
    val version: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    /** 模型文件的 SHA-256（十六进制），为空则不校验。 */
    val sha256: String = "",
    val format: ModelFormat = ModelFormat.ONNX,
    val input: ModelInput = ModelInput.IMAGE,
    val inputWidth: Int = 256,
    val inputHeight: Int = 256,

    /** 输入通道数：3 为 RGB，1 为灰度。 */
    val channels: Int = 3,

    /** 各通道的归一化参数：(pixel / 255 - mean) / std。 */
    val mean: List<Double> = listOf(0.485, 0.456, 0.406),
    val std: List<Double> = listOf(0.229, 0.224, 0.225),

    /** true 为 NCHW，false 为 NHWC。 */
    val layoutNCHW: Boolean = true,
    val bindings: List<OutputBinding> = emptyList(),

    /** true 表示模型输出一张图（版型预览）。 */
    val outputIsImage: Boolean = false,
    val notes: String = "",
)

/** 模型在当前设备上的状态。 */
sealed interface ModelState {
    data object NotDownloaded : ModelState

    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : ModelState

    data object Paused : ModelState

    data class Failed(val reason: String) : ModelState

    data class Installed(val installedBytes: Long) : ModelState
}

data class ModelEntry(
    val info: ModelInfo,
    val state: ModelState,
) {
    /** 下载进度 0~1；没有在下载时为 0。 */
    val progress: Float
        get() = when (val s = state) {
            is ModelState.Downloading ->
                if (s.totalBytes > 0) (s.downloadedBytes.toFloat() / s.totalBytes).coerceIn(0f, 1f) else 0f
            is ModelState.Installed -> 1f
            else -> 0f
        }
}
