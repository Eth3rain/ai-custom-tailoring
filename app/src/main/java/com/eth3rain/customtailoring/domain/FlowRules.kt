package com.eth3rain.customtailoring.domain

/** 对话流程的把关规则。都是纯函数：必填项由前端把关，不依赖模型自觉。 */
object FlowRules {

    sealed interface Advance {
        /** 模型声明的还是当前阶段，什么都没发生。 */
        data object Unchanged : Advance

        data class Allowed(val stage: FlowStage) : Advance

        /** [reason] 是告诉模型的原因，[userReason] 是给用户看的一句话。 */
        data class Blocked(val reason: String, val userReason: String) : Advance
    }

    private fun blocked(reason: String, userReason: String) = Advance.Blocked(reason, userReason)

    private val ADVANCE_WORDS = listOf(
        "下一步", "下一环节", "下一阶段", "进入下一",
        "开始量体", "开始制版", "去制版", "开始试穿", "去试穿", "去保存",
    )

    fun next(stage: FlowStage): FlowStage? = FlowStage.entries.getOrNull(stage.ordinal + 1)

    /** 用户这句话是不是在明确要求进入下一步。快捷按钮发的就是「下一步」。 */
    fun isAdvanceRequest(text: String): Boolean {
        val compact = text.replace(" ", "")
        return ADVANCE_WORDS.any { it in compact }
    }

    /**
     * 把数据块里的资料、量体、制版数据并入状态，阶段不变。
     * 没给的字段保持原样；空的量体数据不会把已有的数据清掉。
     */
    fun apply(state: FlowState, block: FlowBlock): FlowState {
        var next = state
        block.profile?.let { next = next.copy(profile = mergeProfile(state.profile, it)) }
        block.measurements?.takeIf { !it.isEmpty }?.let { next = next.copy(measurements = it) }
        block.pattern?.let { next = next.copy(pattern = mergePattern(state.pattern, it)) }
        block.exports?.let { next = next.copy(exports = it) }
        return next
    }

    /**
     * 制版数据整份换成新的。款式来源和参考图、勾勒图是应用记下的：
     * 模型没带这几项时沿用原来的，只按文字调整不会把「照参考图做的」抹掉。
     */
    fun mergePattern(old: FlowPattern?, patch: FlowPattern): FlowPattern {
        val previous = old ?: return patch
        val spec = patch.spec
        val keepsOrigin = spec.referencePhotoPaths.isEmpty() &&
            (spec.source == PatternSource.TEXT || spec.source == previous.spec.source)
        if (!keepsOrigin) return patch
        return patch.copy(
            spec = spec.copy(source = previous.spec.source, referencePhotoPaths = previous.spec.referencePhotoPaths),
        )
    }

    /** 资料只覆盖模型给了的项；确认过一次就一直算确认。 */
    fun mergeProfile(old: FlowProfile, patch: FlowProfile): FlowProfile = FlowProfile(
        sex = if (patch.sex != Sex.UNSPECIFIED) patch.sex else old.sex,
        heightCm = patch.heightCm ?: old.heightCm,
        weightKg = patch.weightKg ?: old.weightKg,
        age = patch.age ?: old.age,
        confirmed = old.confirmed || patch.confirmed,
    )

    /**
     * 模型声明要进入 [requested] 阶段时，前端决定放行还是拦下。
     * [state] 是并入这一轮数据之后、阶段还没变的状态；[userText] 是用户刚说的那句话。
     */
    fun check(current: FlowStage, requested: FlowStage, state: FlowState, userText: String): Advance {
        val nextLabel = next(current)?.label ?: ""
        val basicRule = "只有用户明确说「下一步」时才能进入下一阶段"
        return when {
            requested == current -> Advance.Unchanged
            requested.ordinal < current.ordinal -> blocked(
                "流程不能退回到「${requested.label}」，请继续「${current.label}」这一步",
                "流程不能往回走，现在还在「${current.label}」这一步",
            )

            requested != next(current) -> blocked(
                "不能跳过中间的步骤，下一步应该进入「$nextLabel」",
                "不能跳过中间的步骤，下一步应该进入「$nextLabel」",
            )

            !isAdvanceRequest(userText) -> blocked(
                "用户这句话没有说「下一步」。$basicRule，请继续当前阶段的事情，并提醒用户准备好后说「下一步」",
                "你还没有说「下一步」。想进入「${requested.label}」，对我说「下一步」就行",
            )

            requested == FlowStage.MEASURE ->
                if (state.profile.confirmed && state.profile.complete) {
                    Advance.Allowed(FlowStage.MEASURE)
                } else {
                    val missing = state.profile.missing.ifEmpty { "用户还没有确认采用这组数据" }
                    blocked(
                        "性别、身高、体重还没有确认（$missing），不能进入量体。请先和用户确认这三项",
                        "性别、身高、体重还没有确认（$missing），确认之后才能进入量体",
                    )
                }

            requested == FlowStage.PATTERN ->
                if (state.measurements?.isEmpty == false) {
                    Advance.Allowed(FlowStage.PATTERN)
                } else {
                    blocked(
                        "还没有量体数据，不能进入制版。请先分析照片，把量体结果告诉用户",
                        "还没有量体数据，有了量体结果才能进入制版",
                    )
                }

            requested == FlowStage.TRYON ->
                state.pattern?.let { Advance.Allowed(FlowStage.TRYON) } ?: blocked(
                    "还没有制版数据，不能进入试穿。请先把制版数据发给用户",
                    "还没有制版数据，制版之后才能试穿",
                )

            else -> Advance.Allowed(FlowStage.DONE)
        }
    }
}
