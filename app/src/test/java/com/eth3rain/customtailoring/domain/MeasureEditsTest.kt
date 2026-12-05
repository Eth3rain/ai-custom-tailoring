package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeasureEditsTest {

    private val measurements = BodyMeasurements(
        values = mapOf(MeasureId.HEIGHT to 170.0, MeasureId.WEIGHT to 65.0, MeasureId.SHOULDER to 43.9),
        confidence = mapOf(MeasureId.SHOULDER to 0.9, MeasureId.HEIGHT to 0.99),
    )

    @Test
    fun `stepping adds half a unit, rounds to one decimal and leaves the other values alone`() {
        val next = MeasureEdits.adjust(measurements, MeasureId.SHOULDER, MeasureEdits.STEP)

        assertEquals(44.4, next[MeasureId.SHOULDER]!!, 1e-9)
        assertEquals(measurements.values - MeasureId.SHOULDER, next.values - MeasureId.SHOULDER)
        assertEquals(64.5, MeasureEdits.adjust(measurements, MeasureId.WEIGHT, -MeasureEdits.STEP)[MeasureId.WEIGHT]!!, 0.0)
    }

    @Test
    fun `a hand-edited value no longer carries the confidence the model gave`() {
        val next = MeasureEdits.adjust(measurements, MeasureId.SHOULDER, MeasureEdits.STEP)

        assertNull(next.confidenceOf(MeasureId.SHOULDER))
        assertEquals(0.99, next.confidenceOf(MeasureId.HEIGHT)!!, 0.0)
    }

    @Test
    fun `values stop at a floor, and a value that was never measured stays missing`() {
        val tiny = BodyMeasurements(mapOf(MeasureId.WEIGHT to 10.4, MeasureId.SHOULDER to 10.2))

        assertEquals(10.0, MeasureEdits.adjust(tiny, MeasureId.WEIGHT, -MeasureEdits.STEP)[MeasureId.WEIGHT]!!, 0.0)
        assertEquals(10.0, MeasureEdits.adjust(tiny, MeasureId.SHOULDER, -MeasureEdits.STEP)[MeasureId.SHOULDER]!!, 0.0)
        assertEquals(tiny, MeasureEdits.adjust(tiny, MeasureId.CHEST, MeasureEdits.STEP))
    }

    @Test
    fun `the message to the model lists every change in order, with Chinese units`() {
        val edits = linkedMapOf(MeasureId.SHOULDER to 44.5, MeasureId.WEIGHT to 66.0, MeasureId.WAIST to 78.3)

        assertEquals("调整量体数据：肩宽 44.5 厘米、体重 66 公斤、腰围 78.3 厘米", MeasureEdits.message(edits))
    }

    @Test
    fun `kept changes win over the measurements the model sent back`() {
        val state = FlowState(
            stage = FlowStage.MEASURE,
            measurements = BodyMeasurements(
                values = mapOf(MeasureId.SHOULDER to 43.9, MeasureId.CHEST to 92.4, MeasureId.WAIST to 80.0),
                confidence = mapOf(MeasureId.SHOULDER to 0.9, MeasureId.CHEST to 0.9),
            ),
        )

        val after = MeasureEdits.keep(state, mapOf(MeasureId.SHOULDER to 44.5, MeasureId.WAIST to 78.0)).measurements!!

        assertEquals(44.5, after[MeasureId.SHOULDER]!!, 0.0)
        assertEquals(78.0, after[MeasureId.WAIST]!!, 0.0)
        // 没改过的项照模型回的来
        assertEquals(92.4, after[MeasureId.CHEST]!!, 0.0)
        assertNull(after.confidenceOf(MeasureId.SHOULDER))
        assertEquals(0.9, after.confidenceOf(MeasureId.CHEST)!!, 0.0)
    }

    @Test
    fun `with nothing to keep the state is returned as is`() {
        val state = FlowState(measurements = measurements)

        assertEquals(state, MeasureEdits.keep(state, emptyMap()))
        assertNull(MeasureEdits.keep(FlowState(), mapOf(MeasureId.SHOULDER to 44.5)).measurements)
    }
}
