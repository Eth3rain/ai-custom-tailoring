package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.TailoringGateway
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * 量体制版的演示实现：没有接真实大模型时，按 [DemoFlow] 的剧本把流程演一遍，
 * 回复像真的模型那样一段一段地出来。
 */
class DemoTailoringGateway : TailoringGateway {

    override val kind = EngineKind.DEMO

    override fun chat(request: FlowRequest): Flow<FlowEvent> = flow {
        val reply = DemoFlow.reply(
            request.state,
            request.message.text,
            blocked = request.blocked,
            images = request.message.imagePaths.size,
        )
        reply.text.chunked(4).forEach {
            emit(FlowEvent.Token(it))
            delay(25)
        }
        // 快捷回复跟着数据块一起交给界面；这一轮没有数据时也要送出去
        emit(FlowEvent.Block((reply.block ?: FlowBlock()).copy(suggestions = reply.suggestions)))
        emit(FlowEvent.Done)
    }
}
