package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.MeasurementEngine
import com.eth3rain.customtailoring.domain.MeasurementHints
import com.eth3rain.customtailoring.domain.PatternEngine
import com.eth3rain.customtailoring.domain.PatternResult
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.StageProgress
import com.eth3rain.customtailoring.engine.PatternMath
import com.eth3rain.customtailoring.render.PatternPreviewRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong
import kotlin.random.Random

/** 每个阶段停留片刻，让进度条按阶段推进，便于观察和取消。 */
private suspend fun playStages(stages: List<Pair<String, Float>>, onProgress: (StageProgress) -> Unit) {
    stages.forEach { (label, fraction) ->
        onProgress(StageProgress(label, fraction))
        delay(360)
    }
}

/**
 * 演示量体引擎。用人体经验值加上小幅随机扰动生成一套看起来合理的数据，
 * 只用于没有真实模型时走通界面流程，不代表任何测量精度。
 */
class MockMeasurementEngine(
    private val random: Random = Random.Default,
) : MeasurementEngine {

    override val kind = EngineKind.DEMO

    override suspend fun measure(
        photos: List<String>,
        hints: MeasurementHints,
        onProgress: (StageProgress) -> Unit,
    ): BodyMeasurements {
        require(photos.isNotEmpty()) { "请至少提供一张照片" }

        playStages(
            listOf(
                "读取照片" to 0.1f,
                "检测人体关键点" to 0.35f,
                "提取身体轮廓" to 0.6f,
                "计算各部位围度" to 0.85f,
                "汇总身体数据" to 1f,
            ),
            onProgress,
        )

        val height = (hints.heightCm ?: when (hints.sex) {
            Sex.MALE -> 172.0 + random.nextDouble(-4.0, 4.0)
            Sex.FEMALE -> 162.0 + random.nextDouble(-4.0, 4.0)
            Sex.UNSPECIFIED -> Anthropometry.DEFAULT_HEIGHT_CM + random.nextDouble(-4.0, 4.0)
        }) * 10.0
        val heightCm = height.roundToLong() / 10.0

        val reference = Anthropometry.referenceSet(heightCm, hints.weightKg, hints.sex)
        val provided = setOfNotNull(
            MeasureId.HEIGHT.takeIf { hints.heightCm != null },
            MeasureId.WEIGHT.takeIf { hints.weightKg != null },
        )
        val values = reference.values.mapValues { (id, value) ->
            if (id in provided || id == MeasureId.HEIGHT) value
            else value * (1.0 + random.nextDouble(-0.025, 0.025))
        }
        val confidence = values.keys.associateWith { id ->
            if (id in provided) 1.0 else random.nextDouble(0.86, 0.97)
        }
        return BodyMeasurements(values = values, confidence = confidence)
    }
}

/** 演示制版引擎：按规格公式推算成衣规格，并在本地画出一张版型预览图。 */
class MockPatternEngine(
    private val previewRenderer: PatternPreviewRenderer,
) : PatternEngine {

    override val kind = EngineKind.DEMO

    override suspend fun generate(
        measurements: BodyMeasurements,
        spec: PatternSpec,
        sex: Sex,
        onProgress: (StageProgress) -> Unit,
    ): PatternResult {
        val startedAt = System.nanoTime()

        val designStage = if (spec.source == PatternSource.REFERENCE) {
            "提取参考款式特征" to 0.75f
        } else {
            "生成款式细节" to 0.75f
        }
        playStages(
            listOf(
                "解析款式参数" to 0.2f,
                "推算成品规格" to 0.5f,
                designStage,
                "绘制版型预览" to 1f,
            ),
            onProgress,
        )

        val sizeSpec = PatternMath.sizeSpec(measurements, sex, spec)
        return PatternResult(
            spec = spec,
            sizeSpec = sizeSpec,
            suggestedSize = PatternMath.suggestedSize(measurements, sex, spec.category),
            notes = PatternMath.notes(measurements, sex, spec),
            previewImagePath = withContext(Dispatchers.Default) { previewRenderer.render(spec, sizeSpec) },
            engine = EngineKind.DEMO,
            durationMs = (System.nanoTime() - startedAt) / 1_000_000,
        )
    }
}
