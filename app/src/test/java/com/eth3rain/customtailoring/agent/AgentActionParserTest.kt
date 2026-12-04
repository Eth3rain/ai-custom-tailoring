package com.eth3rain.customtailoring.agent

import com.eth3rain.customtailoring.domain.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentActionParserTest {

    @Test
    fun `actions in a fenced block are extracted and removed from the text`() {
        val raw = "先去量体吧。\n```actions\n" +
            "[{\"type\":\"NAVIGATE\",\"target\":\"measure\",\"label\":\"开始量体\"}," +
            "{\"type\":\"CONTINUE_RECORD\",\"target\":\"\",\"label\":\"继续上次的\",\"requiresConfirm\":true}]\n" +
            "```"

        val parsed = AgentActionParser.parse(raw)

        assertEquals("先去量体吧。", parsed.text)
        assertEquals(2, parsed.actions.size)
        assertEquals(ActionType.NAVIGATE, parsed.actions[0].type)
        assertEquals("measure", parsed.actions[0].target)
        assertEquals("开始量体", parsed.actions[0].label)
        assertEquals(false, parsed.actions[0].requiresConfirm)
        assertEquals(ActionType.CONTINUE_RECORD, parsed.actions[1].type)
        assertEquals(true, parsed.actions[1].requiresConfirm)
    }

    @Test
    fun `an object wrapping the array is also accepted`() {
        val raw = "好的。\n```actions\n{\"actions\":[{\"type\":\"NAVIGATE\",\"target\":\"records\",\"label\":\"看记录\"}]}\n```"

        val parsed = AgentActionParser.parse(raw)

        assertEquals("好的。", parsed.text)
        assertEquals(listOf("看记录"), parsed.actions.map { it.label })
    }

    @Test
    fun `unknown fields in an action are ignored`() {
        val raw = "```actions\n[{\"type\":\"NAVIGATE\",\"target\":\"home\",\"label\":\"回首页\",\"extra\":1}]\n```"

        val parsed = AgentActionParser.parse(raw)

        assertEquals(1, parsed.actions.size)
        assertEquals("home", parsed.actions[0].target)
    }

    @Test
    fun `text without a block is returned untouched`() {
        val parsed = AgentActionParser.parse("  这里没有操作。\n")

        assertEquals("这里没有操作。", parsed.text)
        assertTrue(parsed.actions.isEmpty())
    }

    @Test
    fun `a broken block is dropped without actions`() {
        val raw = "先看看。\n```actions\n[{not json\n```"

        val parsed = AgentActionParser.parse(raw)

        assertEquals("先看看。", parsed.text)
        assertTrue(parsed.actions.isEmpty())
    }

    @Test
    fun `an action the app does not know is skipped and the others still work`() {
        // 服务可能返回这个版本已经不认识的 type，不能连累同一块里的其他操作
        val raw = "```actions\n" +
            "[{\"type\":\"TELEPORT\",\"target\":\"x\",\"label\":\"传送\"}," +
            "{\"type\":\"NAVIGATE\",\"target\":\"home\",\"label\":\"回首页\"}]\n```"

        val parsed = AgentActionParser.parse(raw)

        assertEquals(listOf("回首页"), parsed.actions.map { it.label })
    }

    @Test
    fun `actions without a label are dropped`() {
        val raw = "```actions\n[{\"type\":\"NAVIGATE\",\"target\":\"home\",\"label\":\"  \"}]\n```"

        assertTrue(AgentActionParser.parse(raw).actions.isEmpty())
    }

    @Test
    fun `a partial marker at the end is detected so streaming can hold it back`() {
        assertEquals(2, AgentActionParser.trailingMarkerPrefixLength("回答``"))
        assertEquals(10, AgentActionParser.trailingMarkerPrefixLength("回答```actions"))
        assertEquals(0, AgentActionParser.trailingMarkerPrefixLength("回答完了。"))
        assertEquals(0, AgentActionParser.trailingMarkerPrefixLength(""))
    }
}
