package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.domain.sketchMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoFlowTest {

    private val filled = FlowProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0)
    private val confirmed = filled.copy(confirmed = true)

    private fun state(
        stage: FlowStage = FlowStage.INFO,
        profile: FlowProfile = filled,
    ) = FlowState(
        stage = stage,
        profile = profile,
        measurements = if (stage.ordinal >= FlowStage.MEASURE.ordinal) DemoFlow.demoMeasurements(profile) else null,
        pattern = if (stage.ordinal >= FlowStage.PATTERN.ordinal) {
            DemoFlow.demoPattern(DemoFlow.demoMeasurements(profile), profile.sex)
        } else {
            null
        },
    )

    private val measureNames = mapOf("肩宽" to "SHOULDER", "胸围" to "CHEST", "腰围" to "WAIST")

    // ─────────────────────────────── 资料 ───────────────────────────────

    @Test
    fun `with a filled profile the opening asks whether to adopt it and does not confirm anything`() {
        val reply = DemoFlow.reply(state(), FlowRequest.OPENING)

        assertTrue(reply.text.contains("这次量体用这组数据吗"))
        assertEquals(filled, reply.block?.profile)
        assertFalse(reply.block?.profile?.confirmed ?: true)
        assertNull(reply.block?.stage)
        assertTrue("采用这组数据" in reply.suggestions)
    }

    @Test
    fun `adopting the profile confirms it, and only then does next enter measuring`() {
        val adopted = DemoFlow.reply(state(), "采用这组数据")

        assertTrue(adopted.block?.profile?.confirmed == true)
        assertEquals(adopted.block?.profile, confirmed)
        assertNull(adopted.block?.stage)

        val advanced = DemoFlow.reply(state(profile = confirmed), "下一步")

        assertEquals(FlowStage.MEASURE, advanced.block?.stage)
        val measurements = advanced.block?.measurements
        assertNotNull(measurements)
        assertFalse(measurements!!.isEmpty)
        assertEquals(170.0, measurements[MeasureId.HEIGHT]!!, 0.0)
        assertEquals(65.0, measurements[MeasureId.WEIGHT]!!, 0.0)
    }

    @Test
    fun `next is refused while the three basics are not confirmed`() {
        val reply = DemoFlow.reply(state(), "下一步")

        assertNull(reply.block)
        assertTrue(reply.text.contains("确认"))
        assertTrue("采用这组数据" in reply.suggestions)
    }

    @Test
    fun `choosing to edit the profile asks for the new numbers and confirms nothing`() {
        val reply = DemoFlow.reply(state(), "我来改")

        assertNull(reply.block)
        assertTrue(reply.text.contains("175"))
        assertTrue("下一步" in reply.suggestions)
    }

    @Test
    fun `without a profile the opening asks for the basics, and reporting them counts as confirming`() {
        val blank = FlowProfile()
        val opening = DemoFlow.reply(state(profile = blank), FlowRequest.OPENING)

        // 回复带一张空的资料卡，用户可以直接在卡片上填写
        assertEquals(FlowProfile(), opening.block?.profile)
        assertNull(opening.block?.stage)
        assertTrue(opening.text.contains("性别、身高、体重"))

        val reported = DemoFlow.reply(state(profile = blank), "男，170 厘米，65 公斤")

        assertEquals(confirmed, reported.block?.profile)
    }

    @Test
    fun `reporting only what was missing keeps what the profile already had`() {
        val partial = FlowProfile(heightCm = 168.0)

        // 身高已经有了，报上性别和体重就齐了：算作确认，身高沿用原来的
        val both = DemoFlow.reply(state(profile = partial), "女，52 公斤")

        assertEquals(
            FlowProfile(sex = Sex.FEMALE, heightCm = 168.0, weightKg = 52.0, confirmed = true),
            both.block?.profile,
        )

        // 还缺性别：继续问。资料卡照样给（方便直接填写），但不给确认
        val still = DemoFlow.reply(state(profile = partial), "体重 52 公斤")

        assertEquals(partial.copy(weightKg = 52.0), still.block?.profile)
        assertTrue(still.text.contains("性别"))
    }

    // ─────────────────────────────── 量体 ───────────────────────────────

    @Test
    fun `adjusting one measurement in the conversation leaves the others alone`() {
        val before = DemoFlow.demoMeasurements(confirmed)
        val shoulder = before[MeasureId.SHOULDER]!!

        val reply = DemoFlow.reply(state(FlowStage.MEASURE), "肩宽调大 1 厘米")

        val after = reply.block?.measurements
        assertEquals(shoulder + 1.0, after!![MeasureId.SHOULDER]!!, 1e-6)
        assertEquals(before[MeasureId.CHEST], after[MeasureId.CHEST])
        assertEquals(before.values.keys, after.values.keys)
        assertNull(reply.block.stage)
    }

    @Test
    fun `an unclear request in measuring changes nothing and next moves on to patterning`() {
        val unclear = DemoFlow.reply(state(FlowStage.MEASURE), "嗯嗯好的")

        assertNull(unclear.block)
        assertTrue("下一步" in unclear.suggestions)

        val next = DemoFlow.reply(state(FlowStage.MEASURE), "下一步")

        assertEquals(FlowStage.PATTERN, next.block?.stage)
        val pattern = next.block?.pattern
        assertNotNull(pattern)
        assertTrue(pattern!!.sizeSpec.isNotEmpty())
        // 还没在对话里调过，设计参数是空的
        assertEquals(GarmentDesign(), pattern.design)
    }

    @Test
    fun `a change made on the measurement card is already applied, so the reply just confirms it`() {
        val one = DemoFlow.demoMeasurements(confirmed).set(MeasureId.SHOULDER, 44.5)
        val single = DemoFlow.reply(state(FlowStage.MEASURE).copy(measurements = one), "调整量体数据：肩宽 44.5 厘米")

        assertTrue(single.text.startsWith("好的，肩宽就按 44.5 cm。"))
        assertEquals(one, single.block?.measurements)
        assertNull(single.block?.stage)

        val two = one.set(MeasureId.WAIST, 78.0)
        val several = DemoFlow.reply(state(FlowStage.MEASURE).copy(measurements = two), "调整量体数据：肩宽 44.5 厘米、腰围 78 厘米")

        assertTrue(several.text.startsWith("已更新：肩宽 44.5 cm、腰围 78.0 cm。"))
        assertEquals(two, several.block?.measurements)
    }

    // ─────────────────────────────── 制版与试穿 ───────────────────────────────

    @Test
    fun `the category and the design can be changed by talking, and the size spec follows`() {
        val category = DemoFlow.reply(state(FlowStage.PATTERN), "换成西装外套")

        assertEquals(GarmentCategory.JACKET, category.block?.pattern?.spec?.category)
        assertNull(category.block?.stage)

        val coat = DemoFlow.reply(state(FlowStage.PATTERN, profile = confirmed), "换成大衣")
        assertEquals(GarmentCategory.COAT, coat.block?.pattern?.spec?.category)
        assertNotEquals(category.block?.pattern?.sizeSpec, coat.block?.pattern?.sizeSpec)

        val current = state(FlowStage.PATTERN).pattern!!
        val specLength = current.sizeSpec.first { it.name == "衣长" }.valueCm
        val longer = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN), "衣长加长 3 厘米").block?.pattern)

        // 没调过的参数以规格表为基数；规格表里同名的行跟着改，卡片上两处数字才对得上
        assertEquals(specLength + 3.0, longer.design.lengthCm!!, 1e-6)
        assertEquals(specLength + 3.0, longer.sizeSpec.first { it.name == "衣长" }.valueCm, 1e-6)
        assertNull(longer.design.sleeveLengthCm)

        // 调过一次之后，再调就以调过的值为基数
        val again = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN).copy(pattern = longer), "衣长加长 1 厘米").block?.pattern)
        assertEquals(specLength + 4.0, again.design.lengthCm!!, 1e-6)
    }

    @Test
    fun `trying on starts without data of its own, a sleeve can be shortened, and the last step offers the formats`() {
        val tryOn = DemoFlow.reply(state(FlowStage.PATTERN), "下一步")

        assertEquals(FlowStage.TRYON, tryOn.block?.stage)
        assertNull(tryOn.block?.pattern)
        assertNull(tryOn.block?.exports)

        val current = state(FlowStage.TRYON).pattern!!
        val sleeveBefore = current.sizeSpec.first { it.name == "袖长" }.valueCm
        val sleeve = requireNotNull(DemoFlow.reply(state(FlowStage.TRYON), "袖子剪短 2 厘米").block?.pattern)

        assertEquals(sleeveBefore - 2.0, sleeve.design.sleeveLengthCm!!, 1e-6)
        assertEquals(sleeveBefore - 2.0, sleeve.sizeSpec.first { it.name == "袖长" }.valueCm, 1e-6)
        assertEquals(current.spec, sleeve.spec)
        assertEquals(current.sizeSpec.filter { it.name != "袖长" }, sleeve.sizeSpec.filter { it.name != "袖长" })

        val done = DemoFlow.reply(state(FlowStage.TRYON), "下一步")

        assertEquals(FlowStage.DONE, done.block?.stage)
        assertEquals(DemoFlow.EXPORTS, done.block?.exports)
        assertEquals(listOf("json", "csv", "png", "pdf"), DemoFlow.EXPORTS)
    }

    @Test
    fun `lower garments take their length from the conversation, and the examples follow the garment`() {
        val trousers = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN), "换成裤子").block?.pattern)
        assertEquals(GarmentCategory.TROUSER, trousers.spec.category)

        val entry = DemoFlow.reply(state(FlowStage.PATTERN).copy(pattern = trousers), "下一步")
        assertEquals("裤长加长 3 厘米", entry.suggestions.first())
        assertTrue(entry.text.contains("裤长加长"))

        val before = trousers.sizeSpec.first { it.name == "裤长" }.valueCm
        val longer = requireNotNull(DemoFlow.reply(state(FlowStage.TRYON).copy(pattern = trousers), "裤长加长 3 厘米").block?.pattern)
        assertEquals(before + 3.0, longer.design.lengthCm!!, 1e-6)
        assertEquals(before + 3.0, longer.sizeSpec.first { it.name == "裤长" }.valueCm, 1e-6)
        assertTrue(longer.sizeSpec.none { it.name == "衣长" })
    }

    @Test
    fun `a round that was blocked by the front end does not try to advance again`() {
        val reply = DemoFlow.reply(state(FlowStage.MEASURE), "下一步", blocked = "还没有量体数据，不能进入制版")

        assertNull(reply.block)
        assertTrue(reply.text.contains("量体"))
        assertEquals(listOf("下一步"), reply.suggestions)
    }

    @Test
    fun `demo data is stable for the same profile and follows height and weight`() {
        val a = DemoFlow.demoMeasurements(confirmed)
        val b = DemoFlow.demoMeasurements(confirmed)

        assertEquals(a, b)
        assertEquals(MeasureId.entries.size, a.values.size)
        assertEquals(a.values.keys, a.confidence.keys)

        val other = DemoFlow.demoMeasurements(confirmed.copy(heightCm = 180.0, weightKg = 80.0, sex = Sex.FEMALE))
        assertEquals(180.0, other[MeasureId.HEIGHT]!!, 0.0)
        assertEquals(80.0, other[MeasureId.WEIGHT]!!, 0.0)
        assertTrue(other[MeasureId.CHEST]!! != a[MeasureId.CHEST]!!)
    }

    // ─────────────────────────────── 解析用户的话 ───────────────────────────────

    @Test
    fun `profile replies are read with or without units`() {
        assertEquals(ProfileReply(Sex.MALE, 170.0, 65.0), ProfileReply.parse("男，170 厘米，65 公斤"))
        assertEquals(ProfileReply(Sex.FEMALE, 162.0, 52.0), ProfileReply.parse("女 162 52"))
        assertEquals(ProfileReply(null, 175.0, 70.0), ProfileReply.parse("身高175，体重70"))
        assertEquals(ProfileReply(null, 170.0, null), ProfileReply.parse("170"))
        assertEquals(ProfileReply(null, null, 65.0), ProfileReply.parse("我65公斤"))
        assertNull(ProfileReply.parse("好的"))
        assertNull(ProfileReply.parse("采用这组数据"))
    }

    @Test
    fun `an age in the sentence is not mistaken for a height or a weight`() {
        assertEquals(ProfileReply(Sex.FEMALE, 162.0, 48.0), ProfileReply.parse("女，19岁，162，48"))
    }

    @Test
    fun `a value edit can set, add or subtract`() {
        val set = ValueEdit.parse("肩宽 44", measureNames)!!
        assertEquals("SHOULDER", set.key)
        assertEquals(44.0, set.applyTo(42.0), 0.0)

        val add = ValueEdit.parse("胸围加大 2 厘米", measureNames)!!
        assertEquals("CHEST", add.key)
        assertEquals(94.0, add.applyTo(92.0), 0.0)

        val sub = ValueEdit.parse("腰围减小 2 厘米", measureNames)!!
        assertEquals("WAIST", sub.key)
        assertEquals(78.0, sub.applyTo(80.0), 0.0)
        assertEquals(0.0, sub.applyTo(1.0), 0.0)
    }

    @Test
    fun `several changes in one sentence are all picked up, in order`() {
        val names = measureNames + ("身高" to "HEIGHT")
        val edits = ValueEdit.parseAll("肩宽 44，腰围减小 2 厘米，身高175", names)

        assertEquals(listOf("SHOULDER", "WAIST", "HEIGHT"), edits.map { it.key })
        assertEquals(listOf(44.0, 98.0, 175.0), edits.map { it.applyTo(100.0) })

        // 只要第一处时和以前一样
        assertEquals("SHOULDER", ValueEdit.parse("肩宽 44，腰围减小 2 厘米", names)!!.key)
        assertTrue(ValueEdit.parseAll("好看", names).isEmpty())
    }

    @Test
    fun `an edit needs both a known name and a number`() {
        assertNull(ValueEdit.parse("袖子剪短一点", measureNames))
        assertNull(ValueEdit.parse("好看", measureNames))
        assertNull(ValueEdit.parse("肩宽 44", emptyMap()))
        // 有名字没有数字、有数字没有名字，都不算
        assertNull(ValueEdit.parse("肩宽", measureNames))
        assertNull(ValueEdit.parse("44", measureNames))
    }

    @Test
    fun `the longer name wins when one name contains another`() {
        val names = mapOf("袖" to "SLEEVE_WIDTH", "袖长" to "SLEEVE")

        assertEquals("SLEEVE", ValueEdit.parse("袖长改成 58", names)!!.key)
        assertEquals("SLEEVE_WIDTH", ValueEdit.parse("袖 30", names)!!.key)
    }

    // ───────────────────────── 参考图与勾勒 ─────────────────────────

    @Test
    fun `a reference image starts a new version, taking the category from the words that came with it`() {
        val asIs = DemoFlow.reply(state(FlowStage.PATTERN), "就按照图片上的效果来", images = 1)
        assertEquals(GarmentCategory.SHIRT, asIs.block?.pattern?.spec?.category)
        assertTrue(asIs.text.startsWith("收到参考图"))
        assertNull(asIs.block?.stage)
        assertTrue(asIs.block?.pattern?.sizeSpec?.isNotEmpty() == true)

        val coat = DemoFlow.reply(state(FlowStage.PATTERN), "就照图片上的效果来，做成大衣", images = 1)
        assertEquals(GarmentCategory.COAT, coat.block?.pattern?.spec?.category)
    }

    @Test
    fun `a sketch is recognised by its message and uses the category and wishes sent with it`() {
        val reply = DemoFlow.reply(state(FlowStage.PATTERN), sketchMessage(GarmentCategory.DRESS, "宽松一点"), images = 1)

        assertTrue(reply.text.startsWith("收到你的勾勒"))
        val pattern = reply.block?.pattern
        assertEquals(GarmentCategory.DRESS, pattern?.spec?.category)
        assertEquals(Fit.LOOSE, pattern?.spec?.fit)
        assertTrue(pattern?.notes?.isNotEmpty() == true)
    }

    @Test
    fun `sleeve collar and fit can be changed by talking, and the size spec follows the fit`() {
        val before = state(FlowStage.PATTERN).pattern!!

        val loose = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN), "宽松一点").block?.pattern)
        assertEquals(Fit.LOOSE, loose.spec.fit)
        assertEquals(GarmentCategory.SHIRT, loose.spec.category)
        assertTrue(loose.sizeSpec.first { it.name == "胸围" }.valueCm > before.sizeSpec.first { it.name == "胸围" }.valueCm)

        val short = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN), "换成短袖").block?.pattern)
        assertEquals(SleeveType.SHORT, short.design.sleeveType)
        val stand = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN), "立领").block?.pattern)
        assertEquals(CollarType.STAND, stand.design.collarType)

        // 没说到的项保持原样
        assertNull(short.design.collarType)
        assertNull(short.design.lengthCm)
        assertEquals(before.sizeSpec, short.sizeSpec)
    }

    @Test
    fun `a number set in the conversation survives a later change of category`() {
        val shortened = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN), "袖长改成 50").block?.pattern)
        val coat = requireNotNull(DemoFlow.reply(state(FlowStage.PATTERN).copy(pattern = shortened), "换成大衣").block?.pattern)

        assertEquals(GarmentCategory.COAT, coat.spec.category)
        assertEquals(50.0, coat.design.sleeveLengthCm!!, 1e-6)
        assertEquals(50.0, coat.sizeSpec.first { it.name == "袖长" }.valueCm, 1e-6)
    }
}
