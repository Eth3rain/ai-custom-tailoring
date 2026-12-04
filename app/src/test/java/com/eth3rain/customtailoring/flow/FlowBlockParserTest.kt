package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowBlockParserTest {

    @Test
    fun `the fenced block at the end of a reply is split from the text`() {
        val raw = "量体结果如下，请确认。\n\n```flow\n{\"stage\":\"MEASURE\",\"profile\":{\"sex\":\"MALE\",\"heightCm\":170,\"weightKg\":65,\"confirmed\":true}}\n```"

        val parsed = FlowBlockParser.parse(raw)

        assertEquals("量体结果如下，请确认。", parsed.text)
        val block = parsed.block
        assertNotNull(block)
        assertEquals(FlowStage.MEASURE, block!!.stage)
        assertEquals(true, block.profile?.confirmed)
        assertEquals(170.0, block.profile?.heightCm!!, 0.0)
    }

    @Test
    fun `fields the model left out and fields it invented are both fine`() {
        val raw = "```flow\n{\"suggestions\":[\"下一步\",\"采用这组数据\"],\"unknown\":{\"x\":1},\"exports\":null}\n```"

        val block = FlowBlockParser.parse(raw).block

        assertNotNull(block)
        assertNull(block!!.stage)
        assertNull(block.profile)
        assertEquals(listOf("下一步", "采用这组数据"), block.suggestions)
    }

    @Test
    fun `only the last block counts when a reply has several`() {
        val raw = "```flow\n{\"stage\":\"MEASURE\"}\n```\n中间的话\n```flow\n{\"stage\":\"PATTERN\"}\n```"

        val parsed = FlowBlockParser.parse(raw)

        assertEquals(FlowStage.PATTERN, parsed.block?.stage)
        assertEquals("中间的话", parsed.text)
    }

    @Test
    fun `a reply that is just a JSON object is used as the block and not shown as text`() {
        val parsed = FlowBlockParser.parse("  {\"stage\":\"DONE\",\"exports\":[\"json\"]}  ")

        assertEquals("", parsed.text)
        assertEquals(FlowStage.DONE, parsed.block?.stage)
        assertEquals(listOf("json"), parsed.block?.exports)
    }

    @Test
    fun `plain text and a broken block never fail`() {
        val plain = FlowBlockParser.parse("你好，我们开始吧。")
        assertNull(plain.block)
        assertEquals("你好，我们开始吧。", plain.text)

        val broken = FlowBlockParser.parse("好的。\n```flow\n{not json at all\n```")
        assertNull(broken.block)
        assertEquals("好的。", broken.text)
    }

    @Test
    fun `a partial marker at the end of the streamed text is held back`() {
        assertEquals(7, FlowBlockParser.trailingMarkerPrefixLength("请确认```flow"))
        assertEquals(6, FlowBlockParser.trailingMarkerPrefixLength("请确认```flo"))
        assertEquals(1, FlowBlockParser.trailingMarkerPrefixLength("好的`"))
        assertEquals(0, FlowBlockParser.trailingMarkerPrefixLength("好的。"))
    }

    @Test
    fun `a block survives being written back into the conversation history`() {
        val block = FlowBlock(stage = FlowStage.PATTERN, profile = FlowProfile(confirmed = true), suggestions = listOf("下一步"))

        val parsed = FlowBlockParser.parse("制版数据在这。\n\n" + FlowBlockParser.encode(block, AppJson))

        assertTrue(parsed.text.startsWith("制版数据在这。"))
        assertEquals(block, parsed.block)
    }
}
