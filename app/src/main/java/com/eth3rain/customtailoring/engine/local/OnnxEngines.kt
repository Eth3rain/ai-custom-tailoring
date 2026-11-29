package com.eth3rain.customtailoring.engine.local

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Color
import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.EngineUnavailableException
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.MeasurementEngine
import com.eth3rain.customtailoring.domain.MeasurementHints
import com.eth3rain.customtailoring.domain.ModelInput
import com.eth3rain.customtailoring.domain.ModelInfo
import com.eth3rain.customtailoring.domain.ModelTask
import com.eth3rain.customtailoring.domain.PatternEngine
import com.eth3rain.customtailoring.domain.PatternResult
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import com.eth3rain.customtailoring.domain.StageProgress
import com.eth3rain.customtailoring.engine.PatternMath
import com.eth3rain.customtailoring.modelstore.ModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 本地量体：用已下载的 ONNX 模型在手机上推理。
 * 模型输出到各量体项目的对应关系由模型清单里的 bindings 描述。
 */
class OnnxMeasurementEngine(
    private val models: ModelRepository,
) : MeasurementEngine {

    override val kind = EngineKind.LOCAL

    override suspend fun measure(
        photos: List<String>,
        hints: MeasurementHints,
        onProgress: (StageProgress) -> Unit,
    ): BodyMeasurements = withContext(Dispatchers.Default) {
        val installed = models.installed(ModelTask.MEASUREMENT)
            ?: throw EngineUnavailableException("本地量体模型还没有下载", EngineAction.DOWNLOAD_MODEL)
        require(photos.isNotEmpty()) { "请至少提供一张照片" }
        val info = installed.info

        onProgress(StageProgress("加载本地模型", 0.05f, "${info.name} v${info.version}"))
        val session = OnnxSessions.acquire(installed.file.path)
        val inputName = session.inputNames.first()

        val results: List<BodyMeasurements?> = when (info.input) {
            ModelInput.IMAGE -> photos.mapIndexed { index, path ->
                val position = index + 1
                onProgress(StageProgress("预处理照片 $position/${photos.size}", 0.05f + 0.2f * position / photos.size))
                val bitmap = decodeUpright(path) ?: return@mapIndexed null
                val tensor = OnnxTensors.image(OnnxSessions.environment, bitmap, info)
                bitmap.recycle()
                onProgress(StageProgress("本地推理 $position/${photos.size}", 0.25f + 0.6f * position / photos.size))
                session.run(mapOf(inputName to tensor)).use { output ->
                    tensor.close()
                    decode(output, info)
                }
            }

            ModelInput.MEASUREMENTS -> {
                // 输入是身体数据的向量：用户填的身高体重优先，其余用经验值
                onProgress(StageProgress("整理身体数据", 0.3f))
                val reference = Anthropometry.referenceSet(hints.heightCm, hints.weightKg, hints.sex)
                val tensor = OnnxTensors.vector(
                    OnnxSessions.environment,
                    MeasureId.entries.map { reference[it] ?: 0.0 },
                )
                onProgress(StageProgress("本地推理", 0.6f))
                listOf(
                    session.run(mapOf(inputName to tensor)).use { output ->
                        tensor.close()
                        decode(output, info)
                    },
                )
            }
        }

        onProgress(StageProgress("汇总身体数据", 0.95f))
        merge(results.filterNotNull(), hints)
    }

    private fun decode(output: OrtSession.Result, info: ModelInfo): BodyMeasurements {
        val values = info.bindings.mapNotNull { binding ->
            val measure = binding.measure ?: return@mapNotNull null
            val tensor = output.get(binding.index) as? OnnxTensor ?: return@mapNotNull null
            val raw = floatAt(tensor, binding.element) ?: return@mapNotNull null
            measure to (raw.toDouble() * binding.multiplier + binding.offset)
        }
        return BodyMeasurements(values = values.toMap())
    }

    /** 多张照片的结果取平均；用户填过的身高体重优先。 */
    private fun merge(results: List<BodyMeasurements>, hints: MeasurementHints): BodyMeasurements {
        if (results.isEmpty()) {
            throw IOException("模型没有输出任何量体数据，请检查模型清单里的输出配置")
        }
        val averaged = results.flatMap { it.values.entries }
            .groupBy({ it.key }, { it.value })
            .mapValues { (_, list) -> round1(list.average()) }
            .toMutableMap()
        hints.heightCm?.let { averaged[MeasureId.HEIGHT] = it }
        hints.weightKg?.let { averaged[MeasureId.WEIGHT] = it }
        return BodyMeasurements(values = averaged)
    }

    private fun round1(value: Double): Double = (value * 10).roundToInt() / 10.0
}

/**
 * 本地制版：用已下载的 ONNX 模型生成规格表或版型预览图。
 * 输入可以是款式参考图，也可以是由身体数据组成的向量，由模型清单的 input 字段决定。
 */
class OnnxPatternEngine(
    private val models: ModelRepository,
    private val outputDir: File,
) : PatternEngine {

    override val kind = EngineKind.LOCAL

    override suspend fun generate(
        measurements: BodyMeasurements,
        spec: PatternSpec,
        sex: Sex,
        onProgress: (StageProgress) -> Unit,
    ): PatternResult = withContext(Dispatchers.Default) {
        val startedAt = System.nanoTime()
        val installed = models.installed(ModelTask.PATTERN)
            ?: throw EngineUnavailableException("本地制版模型还没有下载", EngineAction.DOWNLOAD_MODEL)
        val info = installed.info

        onProgress(StageProgress("加载本地模型", 0.1f, "${info.name} v${info.version}"))
        val session = OnnxSessions.acquire(installed.file.path)
        val inputName = session.inputNames.first()

        val tensor = when (info.input) {
            ModelInput.IMAGE -> {
                val reference = spec.referencePhotoPaths.firstOrNull { File(it).isFile }
                    ?: throw IOException("这个制版模型需要一张款式参考图，请切换到「参考款式示例」")
                onProgress(StageProgress("预处理参考图", 0.3f))
                val bitmap = decodeUpright(reference) ?: throw IOException("无法读取参考图")
                OnnxTensors.image(OnnxSessions.environment, bitmap, info).also { bitmap.recycle() }
            }
            ModelInput.MEASUREMENTS -> {
                onProgress(StageProgress("整理身体数据", 0.3f))
                OnnxTensors.vector(
                    OnnxSessions.environment,
                    MeasureId.entries.map { measurements.resolved(it, sex) },
                )
            }
        }

        onProgress(StageProgress("本地推理", 0.6f))
        val output = session.run(mapOf(inputName to tensor))
        tensor.close()

        var sizeSpec: List<SizeSpecItem>? = null
        var previewPath: String? = null
        output.use { result ->
            if (info.outputIsImage) {
                onProgress(StageProgress("生成版型预览", 0.9f))
                previewPath = saveImage(result, info)
            } else {
                sizeSpec = info.bindings.mapNotNull { binding ->
                    val tensorOut = result.get(binding.index) as? OnnxTensor ?: return@mapNotNull null
                    val raw = floatAt(tensorOut, binding.element) ?: return@mapNotNull null
                    SizeSpecItem(binding.label.ifBlank { "规格 ${binding.index}" }, round1(raw.toDouble() * binding.multiplier + binding.offset))
                }.ifEmpty { null }
            }
        }

        PatternResult(
            spec = spec,
            sizeSpec = sizeSpec ?: PatternMath.sizeSpec(measurements, sex, spec),
            suggestedSize = PatternMath.suggestedSize(measurements, sex, spec.category),
            notes = PatternMath.notes(measurements, sex, spec),
            previewImagePath = previewPath,
            engine = EngineKind.LOCAL,
            durationMs = (System.nanoTime() - startedAt) / 1_000_000,
        )
    }

    /** 把模型输出的图像张量存成 PNG；支持 NCHW 和 NHWC 两种排列，数值范围 0~1 或 0~255。 */
    private fun saveImage(result: OrtSession.Result, info: ModelInfo): String? {
        val tensor = result.get(0) as? OnnxTensor ?: return null
        val shape = tensor.getInfo().getShape()
        if (shape.size != 4) return null
        val (channels, height, width) = when {
            info.layoutNCHW -> Triple(shape[1].toInt(), shape[2].toInt(), shape[3].toInt())
            else -> Triple(shape[3].toInt(), shape[1].toInt(), shape[2].toInt())
        }
        if (channels !in 1..3 || width <= 0 || height <= 0) return null
        val data = tensorFloats(tensor) ?: return null
        if (data.size < channels * width * height) return null
        val scale = if (data.maxOrNull() ?: 0f > 1.5f) 1f else 255f
        val plane = width * height

        fun channel(index: Int, c: Int): Int {
            val raw = if (channels == 1) data[index] else data[if (info.layoutNCHW) c * plane + index else index * channels + c]
            return (raw * scale).toInt().coerceIn(0, 255)
        }

        val pixels = IntArray(plane) { index ->
            val red = channel(index, 0)
            if (channels == 1) Color.rgb(red, red, red) else Color.rgb(red, channel(index, 1), channel(index, 2))
        }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        outputDir.mkdirs()
        val file = File(outputDir, "${UUID.randomUUID()}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file.path
    }

    private fun round1(value: Double): Double = (value * 10).roundToInt() / 10.0
}
