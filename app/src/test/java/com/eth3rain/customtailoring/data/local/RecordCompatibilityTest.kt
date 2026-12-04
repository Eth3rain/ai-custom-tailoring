package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.TailoringRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 旧版本存下的记录在新版本里必须还能打开。 */
class RecordCompatibilityTest {

    @Test
    fun `fields that no longer exist are ignored`() {
        // 0.1.x 的制版结果带着引擎和耗时，现在这两项已经去掉了
        val raw = """{"id":"r1","createdAt":1,"pattern":{"spec":{"source":"AI_DESIGN"},"engine":"LOCAL","durationMs":1200}}"""

        val record = AppJson.decodeFromString(TailoringRecord.serializer(), raw)

        assertNotNull(record.pattern)
        assertEquals(PatternSource.AI_DESIGN, record.pattern?.spec?.source)
        // 旧记录没有对话，打开时从头开始
        assertNull(record.flow)
    }

    @Test
    fun `fields added later are simply absent from an old record`() {
        val raw = """{"id":"r2","createdAt":1}"""

        val record = AppJson.decodeFromString(TailoringRecord.serializer(), raw)

        assertNull(record.measurements)
        assertNull(record.pattern)
        assertNull(record.flow)
    }

    @Test
    fun `a saved conversation can be opened again exactly as it was`() {
        val measurements = BodyMeasurements(mapOf(MeasureId.HEIGHT to 170.0))
        val state = FlowState(
            stage = FlowStage.MEASURE,
            profile = FlowProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0, confirmed = true),
            measurements = measurements,
            messages = listOf(
                FlowMessage(1, FlowRole.USER, "下一步"),
                FlowMessage(2, FlowRole.ASSISTANT, "量体结果如下", card = FlowCard(measurements = measurements), suggestions = listOf("下一步")),
                FlowMessage(3, FlowRole.NOTICE, "还不能进入制版"),
            ),
        )
        val record = TailoringRecord(id = "r3", createdAt = 1, flow = state)

        val restored = AppJson.decodeFromString(TailoringRecord.serializer(), AppJson.encodeToString(TailoringRecord.serializer(), record))

        assertEquals(state, restored.flow)
    }
}
