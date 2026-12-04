package com.eth3rain.customtailoring.agent

import com.eth3rain.customtailoring.domain.ActionType
import com.eth3rain.customtailoring.domain.AgentAction
import com.eth3rain.customtailoring.domain.AgentContext
import com.eth3rain.customtailoring.domain.AgentEvent
import com.eth3rain.customtailoring.domain.AgentGateway
import com.eth3rain.customtailoring.domain.AgentRequest
import com.eth3rain.customtailoring.domain.EngineKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 给演示向导用的一条内置回复。 */
private data class Reply(val text: String, val actions: List<AgentAction> = emptyList())

private fun navigate(target: String, label: String) =
    AgentAction(type = ActionType.NAVIGATE, target = target, label = label)

/**
 * 演示向导：没有接入真实的大模型时，用内置的几段话回答常见问题，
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
            // 数据和隐私的问题放在最前面：「照片和数据保存在哪里」也带有「照」字
            listOf("隐私", "上传", "安全", "数据", "保存在哪", "存在哪", "删除").any { it in q } -> Reply(
                "量体、制版和试穿都由云端大模型完成，照片会上传到量体服务分析，手机上不需要下载模型。" +
                    "结果保存在「我的 → 量体记录」里，随时可以查看和删除。",
                listOf(navigate("records", "看记录")),
            )

            listOf("拍", "照", "姿势", "全身", "正面", "侧面").any { it in q } -> Reply(
                "拍量体照片有三个要点：\n" +
                    "1. 穿贴身的薄衣服，站在纯色墙前，光线均匀；\n" +
                    "2. 全身都要在画面里，手臂自然分开，离镜头 2 到 3 米；\n" +
                    "3. 正面照必选，侧面照可选，最多六张。\n" +
                    "选好后点「下一步」，会先检查照片是不是合格的全身照。",
                listOf(navigate("measure", "去量体")),
            )

            listOf("制版", "款式", "设计", "衬衫", "西装", "勾勒", "参考").any { it in q } -> Reply(
                "量体完成后，直接在对话里告诉大模型你想要什么衣服。可以发一张参考图，说「就按照图片上的效果来」；" +
                    "也可以自己勾勒一个大致的线条，再说明品类和要求。不用填复杂的表单。",
                listOf(continueAction(context)),
            )

            listOf("试穿", "三维", "3d", "效果").any { it in q } -> Reply(
                "制版完成后可以进入三维试穿：大模型会给出穿着这件衣服的三维人体，可以旋转查看。" +
                    "觉得袖子长了、腰身肥了，直接在对话里说，模型会实时更新。需要先完成量体和制版。",
                listOf(continueAction(context)),
            )

            listOf("保存", "导出", "pdf", "csv", "json").any { it in q } -> Reply(
                "全部完成后可以让大模型提供保存，一共有四种格式：数据文件（JSON）、数据表格（CSV）、" +
                    "效果图（PNG）和汇总报告（PDF）。",
                listOf(continueAction(context)),
            )

            listOf("社区", "分享", "动态", "关注", "粉丝", "点赞", "评论", "投稿", "搜索", "话题").any { it in q } -> Reply(
                "在「社区」可以分享自己的制衣效果，也可以看别人的作品，点赞、评论、关注。" +
                    "顶上能搜索动态、话题和用户，热门话题可以直接点进去看。" +
                    "发布时如果同意相关条款，你的照片还可能出现在拍摄示例里。",
                listOf(navigate("community", "去社区"), navigate("search", "去搜索")),
            )

            listOf("账户", "账号", "资料", "昵称", "头像", "登录", "注册", "身高", "体重").any { it in q } -> Reply(
                "在「我的」里可以修改个人资料。填好性别、身高和体重后，量体时大模型会先问你是否采用这组数据，不用每次重新说。" +
                    "默认是本地账户，也可以注册云端账户。",
                listOf(navigate("me", "去我的")),
            )

            listOf("设置", "主题", "深色", "演示模式", "地址", "key", "配置").any { it in q } -> Reply(
                "「设置」在「我的」里面：可以切换主题、填写量体服务地址，以及配置我（使用向导）的服务地址、API Key 和模型名。" +
                    "量体和制版用的大模型不需要你配置。",
                listOf(navigate("settings", "去设置")),
            )

            listOf("尺码", "规格", "胸围", "腰围", "准吗", "准不准", "精度", "量体").any { it in q } -> Reply(
                "量体结果包含身高、体重、颈围、肩宽、胸围、腰围、臀围等 11 项，由云端大模型根据照片分析。" +
                    "结果不准的话可以在对话里让大模型重测，或者自己微调。照片质量很关键。",
                listOf(navigate("measure", "去量体")),
            )

            else -> Reply(
                "我是使用向导，可以教你用这个应用，也可以直接带你去做某一步。\n" +
                    "流程是：先在工作台拍量体照片，然后和量体制版大模型对话，完成量体、制版和三维试穿，最后保存结果。",
                listOf(navigate("home", "回工作台"), continueAction(context)),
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
