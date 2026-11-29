package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.Fabric
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * 成衣规格的推算。演示引擎用它生成规格表；
 * 云端只返回版型图时，也用它补出规格表。
 */
object PatternMath {

    /** 衣长占身高的比例。 */
    private val bodyLengthFactor = mapOf(
        GarmentCategory.SHIRT to 0.42,
        GarmentCategory.BLOUSE to 0.38,
        GarmentCategory.JACKET to 0.44,
        GarmentCategory.COAT to 0.62,
        GarmentCategory.DRESS to 0.58,
    )

    /** 国标号型：按性别给出 XS 到 XXL 对应的净体基础值（上装看胸围，下装看腰围）。 */
    private val upperSizeBases = mapOf(
        Sex.FEMALE to listOf(80.0, 84.0, 88.0, 92.0, 96.0, 100.0),
        Sex.MALE to listOf(84.0, 88.0, 92.0, 96.0, 100.0, 104.0),
        Sex.UNSPECIFIED to listOf(84.0, 88.0, 92.0, 96.0, 100.0, 104.0),
    )

    private val lowerSizeBases = mapOf(
        Sex.FEMALE to listOf(62.0, 66.0, 70.0, 74.0, 78.0, 82.0),
        Sex.MALE to listOf(72.0, 76.0, 80.0, 84.0, 88.0, 92.0),
        Sex.UNSPECIFIED to listOf(72.0, 76.0, 80.0, 84.0, 88.0, 92.0),
    )

    private val sizeLetters = listOf("XS", "S", "M", "L", "XL", "XXL")

    /** 有袖上装的袖口半围。 */
    private val cuffWidth = mapOf(
        GarmentCategory.SHIRT to 22.0,
        GarmentCategory.BLOUSE to 20.0,
        GarmentCategory.JACKET to 26.0,
        GarmentCategory.COAT to 28.0,
    )

    /** 袖长比臂长缩短的量，留给袖口。 */
    private val cuffDeduction = mapOf(
        GarmentCategory.SHIRT to 2.5,
        GarmentCategory.BLOUSE to 2.5,
        GarmentCategory.JACKET to 3.0,
        GarmentCategory.COAT to 3.5,
    )

    /** 不同品类在版型松量之外额外需要的放松量。 */
    private fun extraEase(category: GarmentCategory): Double = when (category) {
        GarmentCategory.COAT -> 6.0
        GarmentCategory.JACKET -> 2.0
        else -> 0.0
    }

    /** 成品规格表，单位 cm，数值保留到 0.5。 */
    fun sizeSpec(measurements: BodyMeasurements, sex: Sex, spec: PatternSpec): List<SizeSpecItem> {
        val m: (MeasureId) -> Double = { measurements.resolved(it, sex) }
        val ease = spec.fit.easeCm + extraEase(spec.category)
        return if (spec.category.lowerBody) lowerBody(m, ease, spec) else upperBody(m, ease, spec)
    }

    private fun upperBody(m: (MeasureId) -> Double, ease: Double, spec: PatternSpec): List<SizeSpecItem> {
        val category = spec.category
        val structured = category == GarmentCategory.JACKET || category == GarmentCategory.COAT
        val chest = m(MeasureId.CHEST) + ease
        val items = mutableListOf(
            SizeSpecItem("衣长", half(m(MeasureId.HEIGHT) * bodyLengthFactor.getValue(category))),
            SizeSpecItem("胸围", half(chest)),
            SizeSpecItem("肩宽", half(m(MeasureId.SHOULDER) + if (structured) 1.2 else 0.6)),
            SizeSpecItem("领围", half(m(MeasureId.NECK) + 2.0)),
        )
        if (category != GarmentCategory.SHIRT) {
            items += SizeSpecItem("中腰", half(m(MeasureId.WAIST) + ease * 0.6))
        }
        items += SizeSpecItem("下摆", half(maxOf(m(MeasureId.HIP) + ease, chest) + 4.0))
        cuffWidth[category]?.let { cuff ->
            items += SizeSpecItem("袖长", half(m(MeasureId.ARM_LENGTH) - cuffDeduction.getValue(category)))
            items += SizeSpecItem("袖口", half(cuff + (spec.fit.easeCm - Fit.REGULAR.easeCm) * 0.5))
        }
        return items
    }

    private fun lowerBody(m: (MeasureId) -> Double, ease: Double, spec: PatternSpec): List<SizeSpecItem> {
        val items = mutableListOf(
            SizeSpecItem("腰围", half(m(MeasureId.WAIST) + ease * 0.5)),
            SizeSpecItem("臀围", half(m(MeasureId.HIP) + ease)),
        )
        if (spec.category == GarmentCategory.TROUSER) {
            items += SizeSpecItem("裤长", half(m(MeasureId.LEG_LENGTH) + 8.0))
            items += SizeSpecItem("上裆", half(m(MeasureId.HEIGHT) * 0.148))
            items += SizeSpecItem("横裆", half(m(MeasureId.THIGH) * 0.62 + ease * 0.5 + 3.0))
            items += SizeSpecItem("中裆", half(m(MeasureId.THIGH) * 0.50 + ease * 0.4))
            items += SizeSpecItem("裤口", half(22.0 + (spec.fit.easeCm - Fit.REGULAR.easeCm) * 0.5))
        } else {
            val adjustment = when (spec.fit) {
                Fit.SLIM -> -4.0
                Fit.LOOSE -> 6.0
                else -> 0.0
            }
            items += SizeSpecItem("裙长", half(m(MeasureId.HEIGHT) * 0.36 + adjustment))
        }
        return items
    }

    /** 按国标号型给出推荐尺码，例如「M · 165/88A」或「L · 170/84A（腰围）」。 */
    fun suggestedSize(measurements: BodyMeasurements, sex: Sex, category: GarmentCategory): String {
        val height = measurements.resolved(MeasureId.HEIGHT, sex)
        val heightBucket = (height / 5.0).roundToInt() * 5
        val lower = category.lowerBody
        val bases = if (lower) lowerSizeBases.getValue(sex) else upperSizeBases.getValue(sex)
        val value = measurements.resolved(if (lower) MeasureId.WAIST else MeasureId.CHEST, sex)
        val index = sizeIndex(value, bases)
        val typeValue = bases[index].roundToInt()
        val suffix = if (lower) "（腰围）" else ""
        return "${sizeLetters[index]} · $heightBucket/${typeValue}A$suffix"
    }

    /** 找到第一个不小于实测值的号型档；都小于实测值时取最大一档。 */
    private fun sizeIndex(value: Double, bases: List<Double>): Int {
        val index = bases.indexOfFirst { value <= it + 1.0 }
        return if (index < 0) bases.lastIndex else index
    }

    /** 制版说明：版型、体型特点和面料各给一到两条。 */
    fun notes(measurements: BodyMeasurements, sex: Sex, spec: PatternSpec): List<String> {
        val m: (MeasureId) -> Double = { measurements.resolved(it, sex) }
        val notes = mutableListOf<String>()
        notes += when (spec.fit) {
            Fit.SLIM -> "修身版型，放松量 ${Fit.SLIM.easeCm.toInt()} cm，建议选择带弹性的面料"
            Fit.LOOSE -> "宽松版型，肩线下落，适合叠穿"
            else -> "标准版型，日常通勤都合适"
        }
        if (!spec.category.lowerBody && m(MeasureId.SHOULDER) / m(MeasureId.HEIGHT) > 0.245) {
            notes += "肩宽偏宽，建议做插肩袖或落肩设计"
        }
        val waistHipGap = m(MeasureId.HIP) - m(MeasureId.WAIST)
        if (spec.category.lowerBody && waistHipGap > 20.0) {
            notes += "腰臀差较大，建议做高腰片并加弹性腰头"
        }
        if (!spec.category.lowerBody && m(MeasureId.CHEST) - m(MeasureId.WAIST) > 18.0) {
            notes += "胸腰差较大，建议做收腰分割"
        }
        notes += when (spec.fabric) {
            Fabric.SILK -> "真丝悬垂感强，建议减少结构分割"
            Fabric.LINEN -> "亚麻易皱，建议保留宽松松量"
            Fabric.DENIM -> "牛仔面料硬挺，建议加大袖窿松量"
            Fabric.WOOL -> "羊毛面料保暖性好，适合做夹里"
            else -> "${spec.fabric.label}面料，按常规工艺制版"
        }
        return notes
    }

    private fun half(value: Double): Double = round(value * 2.0) / 2.0
}
