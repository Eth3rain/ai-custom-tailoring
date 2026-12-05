package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowRulesTest {

    private val complete = FlowProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

    private fun state(
        stage: FlowStage = FlowStage.INFO,
        profile: FlowProfile = complete,
        measurements: BodyMeasurements? = null,
        pattern: FlowPattern? = null,
    ) = FlowState(stage = stage, profile = profile, measurements = measurements, pattern = pattern)

    private val measured = BodyMeasurements(mapOf(MeasureId.HEIGHT to 170.0, MeasureId.CHEST to 92.0))

    private val pattern = FlowPattern(sizeSpec = listOf(SizeSpecItem("衣长", 72.0)))

    @Test
    fun `only an explicit next-step request counts as advancing`() {
        assertTrue(FlowRules.isAdvanceRequest("下一步"))
        assertTrue(FlowRules.isAdvanceRequest("好的，下一步吧"))
        assertTrue(FlowRules.isAdvanceRequest("下一步 ")) 
        assertTrue(FlowRules.isAdvanceRequest("开始制版"))

        assertFalse(FlowRules.isAdvanceRequest("采用这组数据"))
        assertFalse(FlowRules.isAdvanceRequest("肩宽 44"))
        assertFalse(FlowRules.isAdvanceRequest("可以"))
        // 进入对话时的第一句话不算「下一步」
        assertFalse(FlowRules.isAdvanceRequest(FlowRequest.OPENING))
    }

    @Test
    fun `the next stage is the following one and nothing after the last`() {
        assertEquals(FlowStage.MEASURE, FlowRules.next(FlowStage.INFO))
        assertEquals(FlowStage.DONE, FlowRules.next(FlowStage.TRYON))
        assertNull(FlowRules.next(FlowStage.DONE))
    }

    @Test
    fun `applying a block merges the data but never changes the stage`() {
        val block = FlowBlock(
            stage = FlowStage.DONE,
            profile = FlowProfile(weightKg = 66.0),
            measurements = measured,
            pattern = pattern,
            exports = listOf("json", "csv"),
        )

        val next = FlowRules.apply(state(), block)

        assertEquals(FlowStage.INFO, next.stage)
        assertEquals(66.0, next.profile.weightKg!!, 0.0)
        // 没给的两项保持原样
        assertEquals(Sex.MALE, next.profile.sex)
        assertEquals(170.0, next.profile.heightCm!!, 0.0)
        assertEquals(measured, next.measurements)
        assertEquals(pattern, next.pattern)
        assertEquals(listOf("json", "csv"), next.exports)
    }

    @Test
    fun `an empty measurement never wipes the data already collected`() {
        val before = state(stage = FlowStage.MEASURE, measurements = measured)

        val next = FlowRules.apply(before, FlowBlock(measurements = BodyMeasurements(emptyMap())))

        assertEquals(measured, next.measurements)
    }

    @Test
    fun `a profile patch only overrides the fields the model gave`() {
        val next = FlowRules.mergeProfile(complete, FlowProfile(sex = Sex.FEMALE))

        assertEquals(Sex.FEMALE, next.sex)
        assertEquals(170.0, next.heightCm!!, 0.0)
        assertEquals(65.0, next.weightKg!!, 0.0)
        // 确认过一次就一直算确认
        assertTrue(next.confirmed)

        val blank = FlowProfile()
        assertEquals(Sex.UNSPECIFIED, FlowRules.mergeProfile(blank, FlowProfile(heightCm = 180.0)).sex)
        assertFalse(FlowRules.mergeProfile(FlowProfile(heightCm = 170.0), FlowProfile(heightCm = 171.0)).confirmed)
    }

    @Test
    fun `declaring the current stage changes nothing`() {
        assertEquals(FlowRules.Advance.Unchanged, FlowRules.check(FlowStage.MEASURE, FlowStage.MEASURE, state(FlowStage.MEASURE, measurements = measured), "下一步"))
    }

    @Test
    fun `the flow cannot go backwards or skip a stage`() {
        val backwards = FlowRules.check(FlowStage.PATTERN, FlowStage.INFO, state(FlowStage.PATTERN, measurements = measured, pattern = pattern), "下一步")
        val skipped = FlowRules.check(FlowStage.INFO, FlowStage.PATTERN, state(), "下一步")

        assertTrue(backwards is FlowRules.Advance.Blocked)
        assertTrue(skipped is FlowRules.Advance.Blocked)
    }

    @Test
    fun `the model cannot advance unless the user said next`() {
        val verdict = FlowRules.check(FlowStage.INFO, FlowStage.MEASURE, state(), userText = "好的")

        val blocked = verdict as FlowRules.Advance.Blocked
        assertTrue(blocked.reason.contains("下一步"))
        // 给用户看的另一句话，不是给模型的那段
        assertFalse(blocked.userReason.contains("请继续当前阶段"))
        assertTrue(blocked.userReason.contains("下一步"))
    }

    @Test
    fun `measuring needs all three basics confirmed`() {
        val allowed = FlowRules.check(FlowStage.INFO, FlowStage.MEASURE, state(), "下一步")
        val unconfirmed = FlowRules.check(FlowStage.INFO, FlowStage.MEASURE, state(profile = complete.copy(confirmed = false)), "下一步")
        val missing = FlowRules.check(FlowStage.INFO, FlowStage.MEASURE, state(profile = complete.copy(weightKg = null)), "下一步")

        assertEquals(FlowRules.Advance.Allowed(FlowStage.MEASURE), allowed)
        assertTrue((unconfirmed as FlowRules.Advance.Blocked).reason.contains("用户还没有确认"))
        assertTrue((missing as FlowRules.Advance.Blocked).reason.contains("体重"))
    }

    @Test
    fun `patterning needs measurements and trying on needs a pattern`() {
        assertEquals(
            FlowRules.Advance.Allowed(FlowStage.PATTERN),
            FlowRules.check(FlowStage.MEASURE, FlowStage.PATTERN, state(FlowStage.MEASURE, measurements = measured), "下一步"),
        )
        assertTrue(FlowRules.check(FlowStage.MEASURE, FlowStage.PATTERN, state(FlowStage.MEASURE), "下一步") is FlowRules.Advance.Blocked)
        assertTrue(
            FlowRules.check(FlowStage.MEASURE, FlowStage.PATTERN, state(FlowStage.MEASURE, measurements = BodyMeasurements()), "下一步") is FlowRules.Advance.Blocked,
        )

        assertEquals(
            FlowRules.Advance.Allowed(FlowStage.TRYON),
            FlowRules.check(FlowStage.PATTERN, FlowStage.TRYON, state(FlowStage.PATTERN, measurements = measured, pattern = pattern), "下一步"),
        )
        assertTrue(
            FlowRules.check(FlowStage.PATTERN, FlowStage.TRYON, state(FlowStage.PATTERN, measurements = measured), "下一步") is FlowRules.Advance.Blocked,
        )
    }

    @Test
    fun `the last stage is saving and the reason shown to the user differs from the one sent to the model`() {
        val done = FlowRules.check(FlowStage.TRYON, FlowStage.DONE, state(FlowStage.TRYON, measurements = measured, pattern = pattern), "下一步")
        assertEquals(FlowRules.Advance.Allowed(FlowStage.DONE), done)

        val blocked = FlowRules.check(FlowStage.MEASURE, FlowStage.PATTERN, state(FlowStage.MEASURE), "下一步") as FlowRules.Advance.Blocked
        assertNotEquals(blocked.reason, blocked.userReason)
    }

    @Test
    fun `a pattern keeps where its design came from unless the model names a new one`() {
        val reference = FlowPattern(
            spec = PatternSpec(source = PatternSource.REFERENCE, referencePhotoPaths = listOf("/photos/ref.jpg")),
            sizeSpec = listOf(SizeSpecItem("衣长", 72.0)),
        )

        // 模型只是按文字调整，没提来源：还是照着参考图做的那一版，规格换成新的
        val adjusted = FlowRules.apply(state(pattern = reference), FlowBlock(pattern = pattern))
        assertEquals(PatternSource.REFERENCE, adjusted.pattern?.spec?.source)
        assertEquals(listOf("/photos/ref.jpg"), adjusted.pattern?.spec?.referencePhotoPaths)
        assertEquals(pattern.sizeSpec, adjusted.pattern?.sizeSpec)

        // 模型明说是勾勒：换成新的来源
        val sketch = FlowPattern(spec = PatternSpec(source = PatternSource.SKETCH, referencePhotoPaths = listOf("/photos/sketch.png")))
        assertEquals(sketch.spec, FlowRules.mergePattern(reference, sketch).spec)

        // 同一种来源换了一张图
        val another = FlowPattern(spec = PatternSpec(source = PatternSource.REFERENCE, referencePhotoPaths = listOf("/photos/second.jpg")))
        assertEquals(another.spec, FlowRules.mergePattern(reference, another).spec)

        // 还没有制版数据时原样使用；新款式默认算用文字定的
        assertEquals(pattern, FlowRules.mergePattern(null, pattern))
        assertEquals(PatternSource.TEXT, PatternSpec().source)
    }
}
