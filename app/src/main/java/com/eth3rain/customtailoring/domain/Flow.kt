package com.eth3rain.customtailoring.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import com.eth3rain.customtailoring.util.Formats
import kotlinx.serialization.Transient

/**
 * 对话流程的阶段。选完照片、通过合规检查之后，量体、制版、试穿、保存都在和大模型的对话里完成。
 * 只有模型在数据块里声明了新阶段、并且用户明确说了「下一步」，才会进入下一阶段（见 [FlowRules]）。
 */
@Serializable
enum class FlowStage(val label: String) {
    /** 确认性别、身高、体重。三项没有确认不能往后走。 */
    INFO("资料"),

    /** 看照片、给出量体结果，可以在对话里微调。 */
    MEASURE("量体"),

    /** 定款式和制版数据。 */
    PATTERN("制版"),

    /** 三维试穿，可以在对话里改衣服。 */
    TRYON("试穿"),

    /** 全部完成，保存结果。 */
    DONE("保存"),
}

/** 大模型用到的个人资料。性别、身高、体重是必须确认的三项。 */
@Serializable
data class FlowProfile(
    val sex: Sex = Sex.UNSPECIFIED,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val age: Int? = null,
    /** 用户已经在对话里确认采用这组数据。 */
    val confirmed: Boolean = false,
) {
    /** 必须的三项是否都有。 */
    val complete: Boolean get() = sex != Sex.UNSPECIFIED && heightCm != null && weightKg != null

    /** 缺的是哪几项，用顿号连起来；三项都有时为空。 */
    val missing: String
        get() = listOfNotNull(
            if (sex == Sex.UNSPECIFIED) "性别" else null,
            if (heightCm == null) "身高" else null,
            if (weightKg == null) "体重" else null,
        ).joinToString("、")

    /** 一行摘要，例如「男 · 170 cm · 65 kg」；什么都没有时给出提示。 */
    fun summary(): String {
        val parts = buildList {
            if (sex != Sex.UNSPECIFIED) add(sex.label)
            heightCm?.let { add("${Formats.trim(it)} cm") }
            weightKg?.let { add("${Formats.trim(it)} kg") }
        }
        return if (parts.isEmpty()) "还没有填写性别、身高和体重" else parts.joinToString(" · ")
    }

    fun toHints(): MeasurementHints = MeasurementHints(
        heightCm = heightCm,
        weightKg = weightKg,
        age = age,
        sex = sex,
    )

    /** 三项必填和个人资料（「我的 → 个人资料」）里的是否一致，用来判断对话里确认的资料存没存进去。 */
    fun matchesBasics(user: UserProfile): Boolean =
        complete && sex == user.sex && heightCm == user.heightCm && weightKg == user.weightKg

    companion object {
        fun from(profile: UserProfile): FlowProfile = FlowProfile(
            sex = profile.sex,
            heightCm = profile.heightCm,
            weightKg = profile.weightKg,
            age = profile.age,
        )

        /**
         * 对话刚开始、这条记录还没有资料时用：先取这条记录的辅助信息（旧版本量体时填的性别、身高、体重、年龄），
         * 缺的项再取「我的 → 个人资料」。只是预填，用户仍要在对话里确认。
         */
        fun from(hints: MeasurementHints, profile: UserProfile): FlowProfile = FlowProfile(
            sex = hints.sex.takeIf { it != Sex.UNSPECIFIED } ?: profile.sex,
            heightCm = hints.heightCm ?: profile.heightCm,
            weightKg = hints.weightKg ?: profile.weightKg,
            age = hints.age ?: profile.age,
        )
    }
}

/** 服装的设计参数，模型给出、前端用来画图；没给的项用 null。 */
@Serializable
data class GarmentDesign(
    val lengthCm: Double? = null,
    val sleeveLengthCm: Double? = null,
    val collarCm: Double? = null,
    val hemCm: Double? = null,
    val easeCm: Double? = null,
    val sleeveType: SleeveType? = null,
    val collarType: CollarType? = null,
) {
    /** 模型没说袖型时按品类取默认：连衣裙无袖，其余长袖。 */
    fun sleeveType(category: GarmentCategory): SleeveType =
        sleeveType ?: if (category == GarmentCategory.DRESS) SleeveType.SLEEVELESS else SleeveType.LONG

    /** 模型没说领型时按品类取默认：上衣和连衣裙是圆领，其余翻领。 */
    fun collarType(category: GarmentCategory): CollarType =
        collarType ?: if (category.lowerBody || category == GarmentCategory.BLOUSE || category == GarmentCategory.DRESS) {
            CollarType.ROUND
        } else {
            CollarType.TURNDOWN
        }
}

/**
 * 对话里得出的制版数据。规格表里没有的行按量体数据推算（[com.eth3rain.customtailoring.engine.GarmentMeasures]），
 * [design] 里是用户在对话里调过的设计参数，展开图和三维试穿都按它们画。
 */
@Serializable
data class FlowPattern(
    val spec: PatternSpec = PatternSpec(),
    val sizeSpec: List<SizeSpecItem> = emptyList(),
    val suggestedSize: String = "",
    val notes: List<String> = emptyList(),
    val design: GarmentDesign = GarmentDesign(),
) {
    /** 给用户举的修改例子，按衣服说：有袖子的改袖长，下装改长度，无袖的改衣长。 */
    fun exampleEdit(): String = when {
        spec.category.lowerBody -> "${spec.category.lengthLabel}加长 3 厘米"
        design.sleeveType(spec.category) == SleeveType.SLEEVELESS -> "衣长加长 3 厘米"
        else -> "袖子剪短 2 厘米"
    }

    /** 存进记录、给详情页看的制版结果。 */
    fun toPatternResult(): PatternResult = PatternResult(
        spec = spec,
        sizeSpec = sizeSpec,
        suggestedSize = suggestedSize,
        notes = notes,
    )

    companion object {
        fun from(result: PatternResult): FlowPattern = FlowPattern(
            spec = result.spec,
            sizeSpec = result.sizeSpec,
            suggestedSize = result.suggestedSize,
            notes = result.notes,
        )
    }
}

@Serializable
enum class FlowRole {
    USER,
    ASSISTANT,

    /** 前端自己的提示，例如「还不能进入下一步」的原因。 */
    NOTICE,
}

/** 跟着某条回复一起展示的结构化数据，有哪项显示哪项。 */
@Serializable
data class FlowCard(
    val profile: FlowProfile? = null,
    val measurements: BodyMeasurements? = null,
    val pattern: FlowPattern? = null,
    val exports: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = profile == null && measurements == null && pattern == null && exports.isEmpty()
}

/** 对话里的一条消息。 */
@Serializable
data class FlowMessage(
    val id: Long,
    val role: FlowRole,
    val text: String = "",
    /** 这条消息带的图片（参考图、勾勒图）的应用内路径。 */
    val imagePaths: List<String> = emptyList(),
    val card: FlowCard? = null,
    /** 模型给的快捷回复，显示在这条消息下面。 */
    val suggestions: List<String> = emptyList(),
    /** 这一条是出错提示。 */
    val error: Boolean = false,
    /**
     * 这一条属于用户在量体数据卡上加减引出的一轮：应用替用户自动发出的那句（「调整量体数据：…」）和它的回复。
     * 量体数据卡上已经没有加减按钮，不会再产生这种轮次；字段留着读旧记录：读到的这类回复不另起一张数据卡，
     * 整张卡片留在原来那条回复上。
     */
    val viaModule: Boolean = false,
    /** 还在接收流式输出。只在界面上用，不存进记录。 */
    @Transient val streaming: Boolean = false,
)

/** 对话流程的全部状态，存在记录里，中途退出后可以接着聊。 */
@Serializable
data class FlowState(
    val stage: FlowStage = FlowStage.INFO,
    val profile: FlowProfile = FlowProfile(),
    val measurements: BodyMeasurements? = null,
    val pattern: FlowPattern? = null,
    /** 完成后可以保存的格式，例如 json、csv、png、pdf。 */
    val exports: List<String> = emptyList(),
    val messages: List<FlowMessage> = emptyList(),
)

/**
 * 模型在回复末尾附上的数据块（用 ```flow 围起来的 JSON）。字段全部可选，给了才更新。
 */
@Serializable
data class FlowBlock(
    val stage: FlowStage? = null,
    val profile: FlowProfile? = null,
    val measurements: BodyMeasurements? = null,
    val pattern: FlowPattern? = null,
    val suggestions: List<String> = emptyList(),
    val exports: List<String>? = null,
)

/** 一次对话请求。 */
class FlowRequest(
    /** 发这句话之前的流程状态。 */
    val state: FlowState,
    /** 量体用的照片。 */
    val photos: List<String>,
    /** 之前的对话。 */
    val history: List<FlowMessage>,
    /** 用户这一句，可以带图片。 */
    val message: FlowMessage,
    /** 上一轮模型想进入下一阶段、被前端拦下的原因；没有被拦时为空。 */
    val blocked: String? = null,
) {
    companion object {
        /** 进入对话时的第一句话：用户已经选好照片并通过检查。它不算「下一步」。 */
        const val OPENING = "照片已经选好了，开始吧"
    }
}

/** 对话流式返回的事件。 */
sealed interface FlowEvent {
    data class Token(val text: String) : FlowEvent

    data class Block(val block: FlowBlock) : FlowEvent

    data object Done : FlowEvent

    data class Error(val message: String) : FlowEvent
}

/** 量体制版大模型的接入方式。和「使用向导」不是同一个模型，这个由量体服务提供，用户不用配置。 */
interface TailoringGateway {
    val kind: EngineKind

    fun chat(request: FlowRequest): Flow<FlowEvent>
}
