package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnthropometryTest {

    @Test
    fun `referenceSet gives anatomically plausible values for an average man`() {
        val body = Anthropometry.referenceSet(heightCm = 170.0, weightKg = 65.0, sex = Sex.MALE)

        assertEquals(170.0, body.heightCm!!, 1e-9)
        assertEquals(65.0, body.weightKg!!, 1e-9)
        assertEquals(170.0 * 0.530, body.chestCm!!, 1e-9)

        // 胸围 > 腰围，臀围与胸围接近，肩宽约为身高的一半不到
        assertTrue(body.chestCm!! > body.waistCm!!)
        assertTrue(body.hipCm!! in body.waistCm!!..body.chestCm!! + 5.0)
        assertTrue(body.shoulderCm!! in 35.0..48.0)
        // 腰至踝的腿长应明显长于臂长
        assertTrue(body[MeasureId.LEG_LENGTH]!! > body[MeasureId.ARM_LENGTH]!!)
    }

    @Test
    fun `female reference has wider hips and narrower shoulders than male`() {
        val male = Anthropometry.referenceSet(170.0, null, Sex.MALE)
        val female = Anthropometry.referenceSet(170.0, null, Sex.FEMALE)

        assertTrue(female.hipCm!! > male.hipCm!!)
        assertTrue(female.shoulderCm!! < male.shoulderCm!!)
        assertEquals(male[MeasureId.ARM_LENGTH]!!, female[MeasureId.ARM_LENGTH]!!, 1e-9)
    }

    @Test
    fun `invalid or missing height falls back to the default`() {
        assertEquals(Anthropometry.DEFAULT_HEIGHT_CM, Anthropometry.height(null), 1e-9)
        assertEquals(Anthropometry.DEFAULT_HEIGHT_CM, Anthropometry.height(12.0), 1e-9)
        assertEquals(Anthropometry.DEFAULT_HEIGHT_CM, Anthropometry.height(400.0), 1e-9)
        assertEquals(182.5, Anthropometry.height(182.5), 1e-9)
    }

    @Test
    fun `referenceSet uses a given weight but derives a missing one from bmi`() {
        val given = Anthropometry.referenceSet(170.0, 80.0, Sex.FEMALE)
        val derived = Anthropometry.referenceSet(170.0, null, Sex.FEMALE)
        val invalid = Anthropometry.referenceSet(170.0, 2.0, Sex.FEMALE)

        assertEquals(80.0, given.weightKg!!, 1e-9)
        assertEquals(Anthropometry.reference(MeasureId.WEIGHT, 170.0, Sex.FEMALE), derived.weightKg!!, 1e-9)
        assertEquals(derived.weightKg!!, invalid.weightKg!!, 1e-9)
    }

    @Test
    fun `every measure id has a reference value`() {
        val body = Anthropometry.referenceSet(165.0, null, Sex.UNSPECIFIED)
        MeasureId.entries.forEach { id ->
            assertTrue("$id 应有参考值", body.values.getValue(id) > 0.0)
        }
    }

    @Test
    fun `body measurements serialise with enum keys and round-trip`() {
        val body = BodyMeasurements(
            values = mapOf(MeasureId.HEIGHT to 170.0, MeasureId.CHEST to 88.5),
            confidence = mapOf(MeasureId.CHEST to 0.93),
        )
        val encoded = kotlinx.serialization.json.Json.encodeToString(BodyMeasurements.serializer(), body)
        val decoded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString(BodyMeasurements.serializer(), encoded)

        assertEquals(body, decoded)
        assertNull(decoded[MeasureId.WAIST])
    }

    @Test
    fun `set returns a new object and keeps the original untouched`() {
        val body = BodyMeasurements(values = mapOf(MeasureId.HEIGHT to 170.0))
        val updated = body.set(MeasureId.WAIST, 72.0)

        assertEquals(72.0, updated[MeasureId.WAIST]!!, 1e-9)
        assertNull(body[MeasureId.WAIST])
        assertTrue(updated.isEmpty.not())
        assertTrue(BodyMeasurements().isEmpty)
    }
}
