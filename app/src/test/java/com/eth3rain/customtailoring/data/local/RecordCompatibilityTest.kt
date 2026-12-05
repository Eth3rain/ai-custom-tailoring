package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.domain.TailoringRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        // 旧记录没记过对话是谁给出的，按真实数据看
        assertFalse(record.demoData)
    }

    @Test
    fun `a record that got its data from the demo remembers that when it is opened again`() {
        val record = TailoringRecord(id = "r5", createdAt = 1, demoData = true)

        val restored = AppJson.decodeFromString(TailoringRecord.serializer(), AppJson.encodeToString(TailoringRecord.serializer(), record))

        // 关掉应用再打开这条记录，导出时照样要标明是演示数据
        assertTrue(restored.demoData)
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

    @Test
    fun `a conversation saved while the measurement card still had step buttons reads back`() {
        // 那时的加减按钮会替用户发一句「调整量体数据：…」，这一轮的消息带着 viaModule。
        // 卡片上已经没有按钮，不会再产生这种轮次，字段只为读旧记录留着
        val raw = """{"id":"r6","createdAt":1,"flow":{"stage":"MEASURE","messages":[
            {"id":1,"role":"USER","text":"下一步"},
            {"id":2,"role":"ASSISTANT","text":"量体结果如下"},
            {"id":3,"role":"USER","text":"调整量体数据：肩宽 44.5 厘米","viaModule":true},
            {"id":4,"role":"ASSISTANT","text":"好的，肩宽就按 44.5 厘米。","viaModule":true}
        ]}}"""

        val messages = AppJson.decodeFromString(TailoringRecord.serializer(), raw).flow!!.messages

        assertEquals(4, messages.size)
        assertFalse(messages[0].viaModule)
        assertEquals("调整量体数据：肩宽 44.5 厘米", messages[2].text)
        assertTrue(messages[2].viaModule)
        assertTrue(messages[3].viaModule)
    }

    @Test
    fun `patterns made from a sketch or from words read back, and the old source keeps its name`() {
        val raw = """{"id":"r4","createdAt":1,"pattern":{"spec":{"source":"SKETCH","referencePhotoPaths":["/p/sketch.png"]}}}"""

        val record = AppJson.decodeFromString(TailoringRecord.serializer(), raw)

        assertEquals(PatternSource.SKETCH, record.pattern?.spec?.source)
        assertEquals(listOf("/p/sketch.png"), record.pattern?.spec?.referencePhotoPaths)
        assertEquals("自行勾勒", PatternSource.SKETCH.label)
        assertEquals("参考款式样例", PatternSource.REFERENCE.label)
        assertEquals("文字要求", PatternSpec().source.label)
        // 已经不提供的做法只留了个名字，旧记录照样能打开
        assertEquals("AI 自主设计", PatternSource.AI_DESIGN.label)
    }

    @Test
    fun `sleeve and collar types travel with the design and fall back to the category default`() {
        val design = GarmentDesign(sleeveType = SleeveType.SHORT, collarType = CollarType.STAND)
        val restored = AppJson.decodeFromString(GarmentDesign.serializer(), AppJson.encodeToString(GarmentDesign.serializer(), design))
        assertEquals(design, restored)

        // 模型没说的按品类取默认
        assertEquals(SleeveType.SLEEVELESS, GarmentDesign().sleeveType(GarmentCategory.DRESS))
        assertEquals(SleeveType.LONG, GarmentDesign().sleeveType(GarmentCategory.SHIRT))
        assertEquals(CollarType.ROUND, GarmentDesign().collarType(GarmentCategory.BLOUSE))
        assertEquals(CollarType.TURNDOWN, GarmentDesign().collarType(GarmentCategory.JACKET))
        // 不认识的袖型当作没说
        assertNull(AppJson.decodeFromString(GarmentDesign.serializer(), """{"sleeveType":"CAPED"}""").sleeveType)
    }
}
