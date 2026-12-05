package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoTailoringGatewayTest {

    private suspend fun events(state: FlowState, text: String): List<FlowEvent> =
        DemoTailoringGateway()
            .chat(FlowRequest(state, photos = emptyList(), history = emptyList(), message = FlowMessage(0, FlowRole.USER, text)))
            .toList()

    @Test
    fun `the reply comes out as text and the quick answers travel in the block`() = runTest {
        val events = events(FlowState(), FlowRequest.OPENING)

        val text = events.filterIsInstance<FlowEvent.Token>().joinToString("") { it.text }
        assertTrue(text.startsWith("量体之前要先知道"))
        // 没有数据的回复也给一个块，快捷回复靠它送到界面
        val block = events.filterIsInstance<FlowEvent.Block>().single().block
        assertNull(block.stage)
        assertEquals(listOf("男，175 厘米，70 公斤", "女，162 厘米，52 公斤"), block.suggestions)
        assertEquals(FlowEvent.Done, events.last())
    }

    @Test
    fun `a reply that carries data keeps the data and still has the quick answers`() = runTest {
        val confirmed = FlowProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

        val block = events(FlowState(profile = confirmed), "下一步").filterIsInstance<FlowEvent.Block>().single().block

        assertEquals(FlowStage.MEASURE, block.stage)
        assertNotNull(block.measurements)
        assertTrue("下一步" in block.suggestions)
    }

    @Test
    fun `images attached to the message reach the demo script`() = runTest {
        val pattern = FlowPattern(sizeSpec = listOf(SizeSpecItem("衣长", 72.0)))
        val request = FlowRequest(
            state = FlowState(stage = FlowStage.PATTERN, pattern = pattern),
            photos = emptyList(),
            history = emptyList(),
            message = FlowMessage(0, FlowRole.USER, "就按照图片上的效果来", imagePaths = listOf("/photos/ref.jpg")),
        )

        val events = DemoTailoringGateway().chat(request).toList()

        val text = events.filterIsInstance<FlowEvent.Token>().joinToString("") { it.text }
        assertTrue(text.startsWith("收到参考图"))
        assertNotNull(events.filterIsInstance<FlowEvent.Block>().single().block.pattern)
    }
}
