package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import com.eth3rain.customtailoring.domain.SleeveType

/**
 * 一件衣服的成品尺寸：规格表加上对话里调过的设计参数。
 * 展开图和三维试穿都按它来画，两边的数值才对得上。
 * 规格表的行先按量体数据推算（[PatternMath.sizeSpec]），模型给的行覆盖推算值，单位都是厘米。
 */
class GarmentMeasures(pattern: FlowPattern, val body: BodyMeasurements, val sex: Sex) {
    val design: GarmentDesign = pattern.design
    val spec: PatternSpec = pattern.spec
    val category: GarmentCategory = spec.category
    val fit: Fit = spec.fit
    val heightCm: Double = body.resolved(MeasureId.HEIGHT, sex)
    val upperArmCm: Double = body.resolved(MeasureId.UPPER_ARM, sex)
    val thighCm: Double = body.resolved(MeasureId.THIGH, sex)

    private val table: Map<String, Double> = run {
        val computed = PatternMath.sizeSpec(body, sex, spec).associate { it.name to it.valueCm }.toMutableMap()
        // 连衣裙按无袖出规格；模型说它有袖时，袖长和袖口借上衣的
        val sleevedDress = category == GarmentCategory.DRESS && sleeveType != SleeveType.SLEEVELESS
        if (sleevedDress) {
            PatternMath.sizeSpec(body, sex, spec.copy(category = GarmentCategory.BLOUSE))
                .forEach { computed.putIfAbsent(it.name, it.valueCm) }
        }
        // 模型给的行覆盖推算值
        pattern.sizeSpec.forEach { computed[it.name] = it.valueCm }
        computed
    }

    /** 规格表里的一行。这个品类没有的行（例如裤装没有「袖长」）要先用 [has] 问过。 */
    fun cm(name: String): Double = table.getValue(name)

    fun has(name: String): Boolean = table.containsKey(name)

    /** 整张规格表：推算的行加上模型给的行，按原来的先后；对话里调过的设计参数写回同名的行，和展开图上画的是同一组数。导出时用。 */
    fun rows(): List<SizeSpecItem> = table.map { (name, valueCm) -> SizeSpecItem(name, designValue(name) ?: valueCm) }

    private fun designValue(name: String): Double? = when (name) {
        category.lengthLabel -> design.lengthCm
        "袖长" -> design.sleeveLengthCm
        "领围" -> design.collarCm
        "下摆" -> design.hemCm
        else -> null
    }

    fun measure(id: MeasureId): Double = body.resolved(id, sex)

    /** 袖型。模型没说时按品类取默认。 */
    val sleeveType: SleeveType get() = design.sleeveType(category)

    /** 领型。模型没说时按品类取默认。 */
    val collarType: CollarType get() = design.collarType(category)

    /**
     * 衣长，对话里调过就用调过的值。上装从肩颈点量到下摆，连衣裙在规格表里也叫衣长；
     * 下装是裤长、裙长，从腰口量到下摆。
     */
    val lengthCm: Double
        get() = design.lengthCm ?: cm(category.lengthLabel)

    /** 袖长，从肩端点量到袖口。对话里调过就用调过的值。 */
    val sleeveLengthCm: Double
        get() = design.sleeveLengthCm ?: cm("袖长")

    /** 松量：对话里调过就用调过的值，否则是版型自带的。 */
    val easeCm: Double
        get() = design.easeCm ?: fit.easeCm

    /** 袖窿深，从后领围线往下量。 */
    val armholeY: Double
        get() = cm("胸围") / 6 + 6.5
}
