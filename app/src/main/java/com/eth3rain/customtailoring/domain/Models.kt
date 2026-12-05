package com.eth3rain.customtailoring.domain

import kotlinx.serialization.Serializable

/** 量体项目。枚举顺序即界面展示顺序。 */
@Serializable
enum class MeasureId(val label: String, val hint: String) {
    HEIGHT("身高", "头顶至脚底的垂直距离"),
    WEIGHT("体重", "裸重或扣除衣物重量后的体重"),
    NECK("颈围", "喉结下方颈部最细处水平一周"),
    SHOULDER("肩宽", "左右肩峰点之间的直线距离"),
    CHEST("胸围", "胸部最丰满处水平一周"),
    WAIST("腰围", "腰部最细处水平一周"),
    HIP("臀围", "臀部最丰满处水平一周"),
    UPPER_ARM("上臂围", "上臂最粗处水平一周"),
    ARM_LENGTH("臂长", "肩峰点至手腕骨点的距离"),
    THIGH("大腿围", "大腿根部最粗处水平一周"),
    LEG_LENGTH("腿长", "腰围线至脚踝骨点的距离");

    val isWeight: Boolean get() = this == WEIGHT

    /** 单位。 */
    val unit: String get() = if (isWeight) "kg" else "cm"
}

/** 一组量体结果。values 缺失的项视为本次未测出。 */
@Serializable
data class BodyMeasurements(
    val values: Map<MeasureId, Double> = emptyMap(),
    /** 每个项目的置信度 0~1，模型未给出时为空。 */
    val confidence: Map<MeasureId, Double> = emptyMap(),
) {
    operator fun get(id: MeasureId): Double? = values[id]

    fun set(id: MeasureId, value: Double): BodyMeasurements =
        copy(values = values + (id to value))

    fun confidenceOf(id: MeasureId): Double? = confidence[id]

    val heightCm: Double? get() = values[MeasureId.HEIGHT]
    val weightKg: Double? get() = values[MeasureId.WEIGHT]
    val shoulderCm: Double? get() = values[MeasureId.SHOULDER]
    val chestCm: Double? get() = values[MeasureId.CHEST]
    val waistCm: Double? get() = values[MeasureId.WAIST]
    val hipCm: Double? get() = values[MeasureId.HIP]

    val isEmpty: Boolean get() = values.isEmpty()

    /** 实测优先，缺失项用基于身高的经验值补齐（供三维人体和制版使用）。 */
    fun resolved(id: MeasureId, sex: Sex): Double =
        values[id] ?: Anthropometry.reference(id, heightCm, sex)
}

@Serializable
enum class Sex(val label: String) {
    MALE("男"),
    FEMALE("女"),
    UNSPECIFIED("不指定"),
}

/** 一次量体最多用几张照片。 */
const val MAX_MEASURE_PHOTOS = 6

/** 用户填写的辅助信息，可选，用于提高量体精度。 */
@Serializable
data class MeasurementHints(
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val age: Int? = null,
    val sex: Sex = Sex.UNSPECIFIED,
)

/** [lengthLabel] 是长度在成品规格表和对话里的叫法。 */
@Serializable
enum class GarmentCategory(val label: String, val lowerBody: Boolean = false, val lengthLabel: String = "衣长") {
    SHIRT("衬衫"),
    BLOUSE("上衣"),
    JACKET("西装外套"),
    COAT("大衣"),
    DRESS("连衣裙"),
    TROUSER("裤装", lowerBody = true, lengthLabel = "裤长"),
    SKIRT("半身裙", lowerBody = true, lengthLabel = "裙长"),
}

@Serializable
enum class Fit(val label: String, val easeCm: Double) {
    SLIM("修身", 4.0),
    REGULAR("标准", 8.0),
    LOOSE("宽松", 14.0),
}

@Serializable
enum class Style(val label: String) {
    BUSINESS("商务"),
    CASUAL("休闲"),
    MINIMAL("极简"),
    VINTAGE("复古"),
    SWEET("甜美"),
}

/** drape 越大面料越垂顺，weight 越大越厚实，用于三维试穿的视觉提示。 */
@Serializable
enum class Fabric(val label: String, val drape: Double, val weight: Double) {
    COTTON("棉", 0.40, 0.60),
    LINEN("亚麻", 0.45, 0.35),
    SILK("真丝", 0.90, 0.15),
    WOOL("羊毛", 0.55, 0.70),
    DENIM("牛仔", 0.15, 0.90),
    POLYESTER("化纤", 0.50, 0.40),
    BLEND("混纺", 0.50, 0.50),
}

/** 款式是怎么定下来的。 */
@Serializable
enum class PatternSource(val label: String) {
    /** 旧版本的做法，现在不再提供，只为读出以前存的记录而保留。 */
    AI_DESIGN("AI 自主设计"),
    /** 用户发来一张参考图，由大模型分析图片里的衣物数据。 */
    REFERENCE("参考款式样例"),
    /** 用户自己在手机上勾勒了大致的线条。 */
    SKETCH("自行勾勒"),
    /** 用户在对话里用文字说明要求。 */
    TEXT("文字要求"),
}

/** 袖子的长短。 */
@Serializable
enum class SleeveType(val label: String) {
    LONG("长袖"),
    SHORT("短袖"),
    SLEEVELESS("无袖"),
}

/** 领子的样式。 */
@Serializable
enum class CollarType(val label: String) {
    TURNDOWN("翻领"),
    STAND("立领"),
    ROUND("圆领"),
    VNECK("V 领"),
    NONE("无领"),
}

/** 一件衣服的品类、风格、面料等，是制版的输入。 */
@Serializable
data class PatternSpec(
    val source: PatternSource = PatternSource.TEXT,
    val category: GarmentCategory = GarmentCategory.SHIRT,
    val style: Style = Style.CASUAL,
    val fabric: Fabric = Fabric.COTTON,
    val fit: Fit = Fit.REGULAR,
    /** ARGB 颜色，Long 以免 32 位溢出。 */
    val colorArgb: Long = 0xFF2F5D8A,
    val description: String = "",
    /** 款式参考图或勾勒图的应用内路径，由应用记下。 */
    val referencePhotoPaths: List<String> = emptyList(),
)

@Serializable
data class SizeSpecItem(val name: String, val valueCm: Double)

/** 制版结果。 */
@Serializable
data class PatternResult(
    val spec: PatternSpec,
    /** 成品规格表：衣长、胸围、肩宽…… */
    val sizeSpec: List<SizeSpecItem> = emptyList(),
    val suggestedSize: String = "",
    val notes: List<String> = emptyList(),
    /** 旧版本的版型预览图路径，只为读出以前存的记录而保留。 */
    val previewImagePath: String? = null,
    /** 服装三维模型（GLB）路径，后端提供时才有。 */
    val garmentModelPath: String? = null,
)

/** 结果是谁算出来的：云端的大模型，还是没有接服务时的演示实现。 */
@Serializable
enum class EngineKind(val label: String) {
    CLOUD("云端"),
    DEMO("演示"),
}

/** 一次量体制版的会话：照片、对话里得出的量体和制版结果。 */
@Serializable
data class TailoringRecord(
    val id: String,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val name: String = "",
    val photoPaths: List<String> = emptyList(),
    val hints: MeasurementHints = MeasurementHints(),
    val measurements: BodyMeasurements? = null,
    val pattern: PatternResult? = null,
    /** 对话流程的状态。旧记录和只拍了照片的记录没有这一项。 */
    val flow: FlowState? = null,
    /** 对话里有演示实现给出的量体或制版数据（没接量体服务时应用自己演示了流程）。导出的文件里要标明，免得被当成真实的结果。 */
    val demoData: Boolean = false,
) {
    val hasMeasurements: Boolean get() = measurements?.isEmpty == false
    val hasPattern: Boolean get() = pattern != null
}
