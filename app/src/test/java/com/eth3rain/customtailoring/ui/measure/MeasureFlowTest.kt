package com.eth3rain.customtailoring.ui.measure

import org.junit.Assert.assertEquals
import org.junit.Test

class MeasureFlowTest {

    @Test
    fun `flow starts on the guide when the record has no photos`() {
        assertEquals(MeasureStep.GUIDE, MeasureFlow.startStep(existingPhotoCount = 0))
    }

    @Test
    fun `flow starts on the photo step when the record already has photos`() {
        assertEquals(MeasureStep.PHOTOS, MeasureFlow.startStep(existingPhotoCount = 1))
        assertEquals(MeasureStep.PHOTOS, MeasureFlow.startStep(existingPhotoCount = 4))
    }

    @Test
    fun `picking a photo on the guide moves to the photo step`() {
        // 这是本次修复的重大 bug：在「拍摄要点」页选完照片后必须进入第 2 步
        assertEquals(MeasureStep.PHOTOS, MeasureFlow.stepAfterPhotosAdded(MeasureStep.GUIDE, photoCount = 1))
    }

    @Test
    fun `staying on the guide when nothing was imported`() {
        assertEquals(MeasureStep.GUIDE, MeasureFlow.stepAfterPhotosAdded(MeasureStep.GUIDE, photoCount = 0))
    }

    @Test
    fun `adding photos on any later step does not change the step`() {
        MeasureStep.entries.filter { it != MeasureStep.GUIDE }.forEach { step ->
            assertEquals("$step 不应被改变", step, MeasureFlow.stepAfterPhotosAdded(step, photoCount = 3))
        }
    }

    @Test
    fun `steps are ordered from guide to result`() {
        assertEquals(
            listOf(MeasureStep.GUIDE, MeasureStep.PHOTOS, MeasureStep.HINTS, MeasureStep.ANALYZING, MeasureStep.RESULT),
            MeasureStep.entries.toList(),
        )
    }
}
