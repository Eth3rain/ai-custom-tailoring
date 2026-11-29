package com.eth3rain.customtailoring.agent

import com.eth3rain.customtailoring.domain.ActionType
import com.eth3rain.customtailoring.domain.AgentAction
import com.eth3rain.customtailoring.domain.AgentContext
import com.eth3rain.customtailoring.domain.AgentEvent
import com.eth3rain.customtailoring.domain.AgentGateway
import com.eth3rain.customtailoring.domain.AgentRequest
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.InferenceMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 给演示助手用的一条内置回复。 */
private data class Reply(val text: String, val actions: List<AgentAction> = emptyList())

private fun navigate(target: String, label: String) =
    AgentAction(type = ActionType.NAVIGATE, target = target, label = label)

/**
 * 演示助手：没有接入真实 Agent 时，用内置的几段话回答常见问题，
 * 并演示「操作卡片」是怎么工作的。
 */
class DemoAgentGateway : AgentGateway {

    override val kind = EngineKind.DEMO

    override fun chat(request: AgentRequest): Flow<AgentEvent> = flow {
        val question = request.history.lastOrNull { it.role == "user" }?.content.orEmpty()
        val reply = answer(question, request.context)
        reply.text.chunked(4).forEach {
            emit(AgentEvent.Token(it))
            delay(45)
        }
        if (reply.actions.isNotEmpty()) emit(AgentEvent.Actions(reply.actions))
        emit(AgentEvent.Done)
    }

    private fun answer(question: String, context: AgentContext): Reply {
        val q = question.lowercase()
        return when {
            listOf("拍", "照", "姿势", "全身").any { it in q } -> Reply(
                "拍量体照片有三个要点：\n" +
                    "1. 穿贴身的薄衣服，站在纯色墙前，光线均匀；\n" +
                    "2. 全身都要在画面里，手臂自然分开，离镜头 2 到 3 米；\n" +
                    "3. 最好拍正面和侧面各一张，侧面照能让围度更准。\n" +
                    "拍完后到「AI 量体」里上传就行。",
                listOf(navigate("measure", "去量体")),
            )

            listOf("本地", "云端", "下载", "模型", "离线", "隐私").any { it in q } -> {
                val toCloud = context.inferenceMode == InferenceMode.LOCAL
                Reply(
                    "本地模型把计算放在手机上做，照片不会离开手机，也没有网络要求，但要先在「模型」页下载模型。" +
                        "云端模型不占手机存储，精度通常更高，不过照片会上传到你配置的服务器。" +
                        "你现在选的是「${context.inferenceMode.label}」。",
                    listOf(
                        navigate("models", "查看模型"),
                        AgentAction(
                            type = ActionType.SET_MODE,
                            target = if (toCloud) "cloud" else "local",
                            label = if (toCloud) "切换到云端" else "切换到本地",
                            requiresConfirm = true,
                        ),
                    ),
                )
            }

            listOf("制版", "款式", "设计", "衬衫", "西装", "裤").any { it in q } -> Reply(
                "制版有两种方式：上传一张喜欢的衣服照片让 AI 参考，或者直接告诉 AI 想要的品类、风格、面料和颜色。" +
                    "生成后能看到推荐尺码和成品规格表，接着就可以去三维试穿。",
                listOf(continueAction(context)),
            )

            listOf("试穿", "三维", "3d", "效果").any { it in q } -> Reply(
                "三维试穿会按你的身体数据生成一个人体模型，把制版得到的衣服穿在上面，可以旋转、缩放，也可以换颜色。" +
                    "需要先完成量体和制版。",
                listOf(continueAction(context)),
            )

            listOf("尺码", "规格", "胸围", "腰围", "数据", "准吗", "精度").any { it in q } -> Reply(
                "量体结果包含身高、体重、颈围、肩宽、胸围、腰围、臀围等 11 项，每项都有测量说明。" +
                    "数值可以手动微调，保存后在「记录」里随时能查。结果准不准取决于模型，照片质量很关键。",
                listOf(navigate("records", "看记录")),
            )

            else -> Reply(
                "我是量体成衣的 AI 助手。这个应用能做三件事：上传照片量体、让 AI 按你的喜好制版、在三维人体上试穿。" +
                    "你可以问我怎么拍照、本地和云端模型怎么选，也可以让我直接带你去做某一步。",
                listOf(navigate("measure", "开始量体")),
            )
        }
    }

    /** 有进行中的记录就带着它去下一步，否则从头开始。 */
    private fun continueAction(context: AgentContext) = AgentAction(
        type = ActionType.CONTINUE_RECORD,
        target = "",
        label = if (context.recordSummary.isBlank()) "开始量体" else "继续上次的",
    )
}
