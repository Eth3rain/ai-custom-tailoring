package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.Fabric
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternMathTest {

    private val man = Anthropometry.referenceSet(heightCm = 170.0, weightKg = 65.0, sex = Sex.MALE)

    private val woman = Anthropometry.referenceSet(heightCm = 165.0, weightKg = null, sex = Sex.FEMALE)

    private fun names(spec: PatternSpec, body: BodyMeasurements = man, sex: Sex = Sex.MALE) =
        PatternMath.sizeSpec(body, sex, spec).map { it.name }

    private fun value(name: String, spec: PatternSpec, body: BodyMeasurements = man, sex: Sex = Sex.MALE) =
        PatternMath.sizeSpec(body, sex, spec).first { it.name == name }.valueCm

    @Test
    fun `shirt has the expected spec items and no waist`() {
        val names = names(PatternSpec(category = GarmentCategory.SHIRT))
        assertEquals(listOf("衣长", "胸围", "肩宽", "领围", "下摆", "袖长", "袖口"), names)
    }

    @Test
    fun `dress has a waist item and no sleeves`() {
        val names = names(PatternSpec(category = GarmentCategory.DRESS))
        assertTrue("中腰" in names)
        assertTrue("袖长" !in names)
        assertTrue("袖口" !in names)
    }

    @Test
    fun `trousers use lower body items`() {
        val names = names(PatternSpec(category = GarmentCategory.TROUSER))
        assertEquals(listOf("腰围", "臀围", "裤长", "上裆", "横裆", "中裆", "裤口"), names)
    }

    @Test
    fun `skirt has length but no leg items`() {
        val names = names(PatternSpec(category = GarmentCategory.SKIRT))
        assertEquals(listOf("腰围", "臀围", "裙长"), names)
    }

    @Test
    fun `finished chest is body chest plus the fit ease`() {
        // 规格表里的数值保留到 0.5 cm
        fun rounded(value: Double) = Math.round(value * 2) / 2.0
        val bodyChest = man.chestCm!!
        assertEquals(rounded(bodyChest + Fit.REGULAR.easeCm), value("胸围", PatternSpec(fit = Fit.REGULAR)), 1e-9)
        assertEquals(rounded(bodyChest + Fit.SLIM.easeCm), value("胸围", PatternSpec(fit = Fit.SLIM)), 1e-9)
        val loose = value("胸围", PatternSpec(fit = Fit.LOOSE))
        val slim = value("胸围", PatternSpec(fit = Fit.SLIM))
        assertEquals(10.0, loose - slim, 1e-9)
    }

    @Test
    fun `coat adds extra ease on top of the fit ease`() {
        val coat = value("胸围", PatternSpec(category = GarmentCategory.COAT))
        val jacket = value("胸围", PatternSpec(category = GarmentCategory.JACKET))
        val shirt = value("胸围", PatternSpec(category = GarmentCategory.SHIRT))
        assertEquals(6.0, coat - shirt, 1e-9)
        assertEquals(2.0, jacket - shirt, 1e-9)
    }

    @Test
    fun `all spec values are multiples of half a centimetre and positive`() {
        GarmentCategory.entries.forEach { category ->
            PatternMath.sizeSpec(man, Sex.MALE, PatternSpec(category = category)).forEach { item ->
                assertEquals("${item.name} 应保留到 0.5", 0.0, (item.valueCm * 2) % 1.0, 1e-9)
                assertTrue("${item.name} 应为正数", item.valueCm > 0)
            }
        }
    }

    @Test
    fun `upper size follows the national type table for women`() {
        // 女 165/86A：净胸围 86 落在 84 到 88 之间，取 88 一档，即 M
        val body = BodyMeasurements(mapOf(com.eth3rain.customtailoring.domain.MeasureId.HEIGHT to 165.0, com.eth3rain.customtailoring.domain.MeasureId.CHEST to 86.0))
        assertEquals("M · 165/88A", PatternMath.suggestedSize(body, Sex.FEMALE, GarmentCategory.SHIRT))
    }

    @Test
    fun `largest size is used when the body exceeds every band`() {
        val body = BodyMeasurements(mapOf(com.eth3rain.customtailoring.domain.MeasureId.HEIGHT to 178.0, com.eth3rain.customtailoring.domain.MeasureId.CHEST to 110.0))
        assertEquals("XXL · 180/104A", PatternMath.suggestedSize(body, Sex.MALE, GarmentCategory.JACKET))
    }

    @Test
    fun `lower body sizes are based on the waist`() {
        val body = BodyMeasurements(mapOf(com.eth3rain.customtailoring.domain.MeasureId.HEIGHT to 165.0, com.eth3rain.customtailoring.domain.MeasureId.WAIST to 68.0))
        assertEquals("M · 165/70A（腰围）", PatternMath.suggestedSize(body, Sex.FEMALE, GarmentCategory.TROUSER))
    }

    @Test
    fun `suggested size falls back to reference values when measurements are missing`() {
        val text = PatternMath.suggestedSize(BodyMeasurements(), Sex.FEMALE, GarmentCategory.DRESS)
        assertTrue(text, Regex("[A-Z]+ · 1[0-9]{2}/[0-9]{2,3}A").matches(text))
    }

    @Test
    fun `notes always mention the fit and the fabric`() {
        val notes = PatternMath.notes(woman, Sex.FEMALE, PatternSpec(fit = Fit.SLIM, fabric = Fabric.SILK))
        assertTrue(notes.first().contains("修身"))
        assertTrue(notes.last().contains("真丝"))
    }

    @Test
    fun `wide shoulders get a specific note`() {
        val wide = BodyMeasurements(mapOf(com.eth3rain.customtailoring.domain.MeasureId.HEIGHT to 170.0, com.eth3rain.customtailoring.domain.MeasureId.SHOULDER to 45.0))
        val notes = PatternMath.notes(wide, Sex.MALE, PatternSpec())
        assertTrue(notes.any { it.contains("肩宽偏宽") })
    }
}
