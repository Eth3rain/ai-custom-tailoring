package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import com.eth3rain.customtailoring.domain.SleeveType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 成品尺寸的取值：先按量体数据推算，模型给的行覆盖，对话里调过的设计参数最优先。 */
class GarmentMeasuresTest {

    private val measurements = Anthropometry.referenceSet(175.0, 70.0, Sex.MALE)

    private fun measures(pattern: FlowPattern) = GarmentMeasures(pattern, measurements, Sex.MALE)

    private fun computed(category: GarmentCategory, fit: Fit = Fit.REGULAR) =
        PatternMath.sizeSpec(measurements, Sex.MALE, PatternSpec(category = category, fit = fit))

    @Test
    fun `rows from the model override the computed ones and the design values override both`() {
        val spec = PatternSpec(category = GarmentCategory.SHIRT)
        val plain = measures(FlowPattern(spec = spec, sizeSpec = computed(GarmentCategory.SHIRT)))
        val adjusted = measures(
            FlowPattern(
                spec = spec,
                design = GarmentDesign(lengthCm = 81.0, sleeveLengthCm = 50.0, easeCm = 14.0),
                sizeSpec = listOf(SizeSpecItem("衣长", 80.0), SizeSpecItem("胸围", 130.0)),
            ),
        )

        assertTrue(adjusted.cm("胸围") > plain.cm("胸围"))
        assertEquals(80.0, adjusted.cm("衣长"), 1e-9)
        // 没有设计参数时：规格表没给袖长就按推算值，给了就按规格表；设计参数给了就用设计参数
        assertEquals(plain.cm("袖长"), plain.sleeveLengthCm, 1e-9)
        assertEquals(50.0, adjusted.sleeveLengthCm, 1e-9)
        assertEquals(
            47.0,
            measures(FlowPattern(spec = spec, sizeSpec = listOf(SizeSpecItem("袖长", 47.0)))).sleeveLengthCm,
            1e-9,
        )
        assertEquals(81.0, adjusted.lengthCm, 1e-9)
        assertEquals(50.0, measures(FlowPattern(spec = spec, design = GarmentDesign(sleeveLengthCm = 50.0))).sleeveLengthCm, 1e-9)
        assertEquals(14.0, adjusted.easeCm, 1e-9)
        assertEquals(Fit.REGULAR.easeCm, plain.easeCm, 1e-9)
        // 衬衫的规格表没有中腰
        assertFalse(plain.has("中腰"))
        assertTrue(plain.has("下摆"))
    }

    @Test
    fun `the length of lower garments is the trouser or skirt length, and examples follow the garment`() {
        val trousers = measures(FlowPattern(spec = PatternSpec(category = GarmentCategory.TROUSER), sizeSpec = computed(GarmentCategory.TROUSER)))
        assertEquals(trousers.cm("裤长"), trousers.lengthCm, 1e-9)
        val skirt = measures(FlowPattern(spec = PatternSpec(category = GarmentCategory.SKIRT), design = GarmentDesign(lengthCm = 50.0)))
        assertEquals(50.0, skirt.lengthCm, 1e-9)

        assertEquals("裤长", GarmentCategory.TROUSER.lengthLabel)
        assertEquals("裙长加长 3 厘米", FlowPattern(spec = PatternSpec(category = GarmentCategory.SKIRT)).exampleEdit())
        assertEquals("衣长加长 3 厘米", FlowPattern(spec = PatternSpec(category = GarmentCategory.DRESS)).exampleEdit())
        assertEquals("袖子剪短 2 厘米", FlowPattern().exampleEdit())
    }

    @Test
    fun `a dress only gets sleeve rows when it has sleeves, and lower garments have no length`() {
        val dress = PatternSpec(category = GarmentCategory.DRESS)
        val sleeveless = measures(FlowPattern(spec = dress, sizeSpec = computed(GarmentCategory.DRESS)))
        assertFalse(sleeveless.has("袖长"))
        assertTrue(sleeveless.has("衣长"))
        assertEquals(SleeveType.SLEEVELESS, sleeveless.sleeveType)

        val sleeved = measures(FlowPattern(spec = dress, design = GarmentDesign(sleeveType = SleeveType.LONG), sizeSpec = computed(GarmentCategory.DRESS)))
        assertTrue(sleeved.has("袖长"))
        assertTrue(sleeved.has("袖口"))
        assertEquals(SleeveType.LONG, sleeved.sleeveType)

        val trousers = measures(FlowPattern(spec = PatternSpec(category = GarmentCategory.TROUSER), sizeSpec = computed(GarmentCategory.TROUSER)))
        assertFalse(trousers.has("袖长"))
        assertFalse(trousers.has("衣长"))
        assertTrue(trousers.has("裤长"))
        // 下装的袖型、领型按默认值算，反正用不上
        assertEquals(SleeveType.LONG, trousers.sleeveType)
    }
}
