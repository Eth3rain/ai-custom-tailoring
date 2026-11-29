package com.eth3rain.customtailoring.ui.components

import com.eth3rain.customtailoring.ui.measure.MeasureStep
import com.eth3rain.customtailoring.ui.pattern.PatternStep
import org.junit.Assert.assertEquals
import org.junit.Test

class StepContainerTest {

    @Test
    fun `moving to a later step slides the new step in from the right`() {
        assertEquals(1, stepSlideSign(fromOrdinal = MeasureStep.GUIDE.ordinal, toOrdinal = MeasureStep.PHOTOS.ordinal))
        assertEquals(1, stepSlideSign(fromOrdinal = PatternStep.DESIGN.ordinal, toOrdinal = PatternStep.RESULT.ordinal))
    }

    @Test
    fun `going back slides the previous step in from the left`() {
        assertEquals(-1, stepSlideSign(MeasureStep.PHOTOS.ordinal, MeasureStep.GUIDE.ordinal))
        assertEquals(-1, stepSlideSign(MeasureStep.RESULT.ordinal, MeasureStep.HINTS.ordinal))
        assertEquals(-1, stepSlideSign(PatternStep.RESULT.ordinal, PatternStep.DESIGN.ordinal))
    }

    @Test
    fun `staying on the same step keeps the forward direction`() {
        assertEquals(1, stepSlideSign(2, 2))
    }
}
