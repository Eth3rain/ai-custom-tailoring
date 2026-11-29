package com.eth3rain.customtailoring.domain

/**
 * 人体尺寸经验公式。各项用身高的比例表示，取自成衣行业的常用参考值，
 * 只在实测值缺失时用于补齐，不替代模型输出。
 */
object Anthropometry {

    /** 未提供身高时的参考身高（cm）。 */
    const val DEFAULT_HEIGHT_CM = 168.0

    private const val DEFAULT_BMI = 22.0

    // 各项相对身高的比例
    private const val F_NECK = 0.216
    private const val F_SHOULDER = 0.238
    private const val F_CHEST = 0.530
    private const val F_WAIST = 0.435
    private const val F_HIP = 0.540
    private const val F_UPPER_ARM = 0.186
    private const val F_ARM_LENGTH = 0.390
    private const val F_THIGH = 0.315
    private const val F_LEG_LENGTH = 0.575

    private val sexFactors: Map<Sex, Map<MeasureId, Double>> = mapOf(
        Sex.FEMALE to mapOf(
            MeasureId.NECK to 0.94,
            MeasureId.SHOULDER to 0.92,
            MeasureId.CHEST to 0.97,
            MeasureId.WAIST to 0.97,
            MeasureId.HIP to 1.06,
            MeasureId.UPPER_ARM to 0.95,
            MeasureId.THIGH to 1.03,
        ),
    )

    fun height(heightCm: Double?): Double =
        if (heightCm != null && heightCm in 80.0..250.0) heightCm else DEFAULT_HEIGHT_CM

    /** 某一项的参考值。 */
    fun reference(id: MeasureId, heightCm: Double?, sex: Sex): Double {
        val h = height(heightCm)
        val base = when (id) {
            MeasureId.HEIGHT -> h
            MeasureId.WEIGHT -> DEFAULT_BMI * (h / 100.0) * (h / 100.0)
            MeasureId.NECK -> F_NECK * h
            MeasureId.SHOULDER -> F_SHOULDER * h
            MeasureId.CHEST -> F_CHEST * h
            MeasureId.WAIST -> F_WAIST * h
            MeasureId.HIP -> F_HIP * h
            MeasureId.UPPER_ARM -> F_UPPER_ARM * h
            MeasureId.ARM_LENGTH -> F_ARM_LENGTH * h
            MeasureId.THIGH -> F_THIGH * h
            MeasureId.LEG_LENGTH -> F_LEG_LENGTH * h
        }
        val factor = sexFactors[sex]?.get(id) ?: 1.0
        return base * factor
    }

    /** 由身高、体重和性别得到一整套参考值。 */
    fun referenceSet(heightCm: Double?, weightKg: Double?, sex: Sex): BodyMeasurements {
        val values = MeasureId.entries.associateWith { id ->
            when (id) {
                MeasureId.HEIGHT -> height(heightCm)
                MeasureId.WEIGHT ->
                    if (weightKg != null && weightKg in 20.0..300.0) weightKg
                    else reference(MeasureId.WEIGHT, heightCm, sex)
                else -> reference(id, heightCm, sex)
            }
        }
        return BodyMeasurements(values = values)
    }
}
