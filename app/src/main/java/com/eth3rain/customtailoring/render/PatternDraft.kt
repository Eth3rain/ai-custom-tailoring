package com.eth3rain.customtailoring.render

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.engine.PatternMath
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** 展开图上的一个点，单位厘米。x 向右，y 向下。 */
data class DraftPoint(val x: Double, val y: Double) {
    operator fun plus(other: DraftPoint) = DraftPoint(x + other.x, y + other.y)
    operator fun minus(other: DraftPoint) = DraftPoint(x - other.x, y - other.y)
    operator fun times(factor: Double) = DraftPoint(x * factor, y * factor)

    /** 左右翻转。 */
    fun mirrored() = DraftPoint(-x, y)
}

/** 裁片上辅助线的线型。 */
enum class DraftLineStyle { SOLID, DASH, FOLD }

/** 裁片内部的辅助线：省道、折线、门襟、口袋位等等。 */
data class DraftLine(val points: List<DraftPoint>, val style: DraftLineStyle = DraftLineStyle.DASH)

/** 扣子这类小圆点。 */
data class DraftDot(val center: DraftPoint, val radius: Double = 0.8)

/**
 * 展开图上的一个裁片。[outline] 是净样轮廓（不含缝份）的闭合折线，单位厘米。
 * 它是按量体数据和制版数据画的基础版型示意，不是可以直接下料的裁剪图。
 */
data class DraftPiece(
    val name: String,
    /** 一共要裁几片。 */
    val count: Int,
    val outline: List<DraftPoint>,
    val marks: List<DraftLine> = emptyList(),
    val dots: List<DraftDot> = emptyList(),
    /** 布纹线，每条是箭头的两个端点。 */
    val grain: List<List<DraftPoint>> = emptyList(),
    /** 标在裁片下面的一个关键尺寸，例如「衣长 72」。 */
    val note: String = "",
) {
    val width: Double = outline.maxOf { it.x } - outline.minOf { it.x }
    val height: Double = outline.maxOf { it.y } - outline.minOf { it.y }

    /** 外接框的左上角。 */
    val origin: DraftPoint = DraftPoint(outline.minOf { it.x }, outline.minOf { it.y })

    /** 裁片下面的一行字：「后片 ×2 · 衣长 72」。 */
    val label: String = "$name ×$count" + if (note.isBlank()) "" else " · $note"
}

/** 一件衣服的全部裁片。 */
data class PatternDraft(
    /** 纸上左上角的标题，例如「衬衫 · 基础版型」。 */
    val title: String,
    val pieces: List<DraftPiece>,
)

/**
 * 裁片在纸上的排法。坐标都是厘米，纸的左上角是原点；
 * 把第 i 个裁片整体平移 [origins] 的第 i 项，它的外接框就落在纸上留好的位置。
 */
data class PatternSheet(
    val widthCm: Double,
    val heightCm: Double,
    val origins: List<DraftPoint>,
    /** 每个裁片连标签一起占的宽度，标签文字不能比它宽。 */
    val cellWidths: List<Double>,
    val marginCm: Double,
    val titleCm: Double,
)

/**
 * 按量体数据和制版数据算出各裁片的轮廓，再把它们排进一张纸。
 * 数值来自规格表（模型给的，缺的行按量体数据推算），所以对话里改了衣长、袖长，展开图跟着变。
 * 画法是简化的基础版型：上装有前后身、袖、领（衬衫加门襟，西装和外套加挂面），
 * 裤装有前后裤片和腰头，裙装有前后裙片和腰头。都是纯函数，页面显示和导出 PNG 共用。
 */
object PatternDrafts {

    /** 缝份宽度，画在轮廓外面的虚线。 */
    const val SEAM_CM = 1.0

    /** 裁片之间留的空隙。 */
    private const val GAP_CM = 6.0

    /** 每个裁片下面留给标签的高度。 */
    private const val LABEL_CM = 8.0

    /** 标签里一个汉字的宽度。 */
    private const val CHAR_CM = 3.9

    fun build(pattern: FlowPattern, measurements: BodyMeasurements, sex: Sex): PatternDraft {
        val m = DraftMeasures(pattern, measurements, sex)
        val pieces = if (m.category.lowerBody) lower(m) else upper(m)
        return PatternDraft(title = "${m.category.label} · 基础版型", pieces = pieces)
    }

    /**
     * 把裁片排进一张纸：个高的排在前面，一行一行地放，同一行里按裁片本来的先后从左往右。
     * 换几种行宽各排一遍，取最省纸、又不过分狭长的排法。
     */
    fun layout(draft: PatternDraft, marginCm: Double = 6.0, titleCm: Double = 11.0): PatternSheet {
        if (draft.pieces.isEmpty()) {
            return PatternSheet(marginCm * 2, marginCm * 2 + titleCm, emptyList(), emptyList(), marginCm, titleCm)
        }
        val pad = SEAM_CM + 0.5
        val widths = draft.pieces.map { max(it.width + pad * 2, textCm(it.label)) }
        val heights = draft.pieces.map { it.height + pad * 2 + LABEL_CM }
        val tallestFirst = heights.indices.sortedByDescending { heights[it] }

        // 行宽的候选值：各种裁片组合的总宽。排出来一样的行宽只算一次
        val sums = mutableSetOf(0.0)
        widths.forEach { w -> sums += sums.map { round6(it + w + GAP_CM) } }
        var best: PatternSheet? = null
        var bestScore = Double.MAX_VALUE
        for (candidate in sums) {
            val inner = candidate - GAP_CM
            if (inner < widths.max()) continue
            val rows = mutableListOf<MutableList<Int>>()
            val rowWidths = mutableListOf<Double>()
            for (index in tallestFirst) {
                val last = rows.lastIndex
                if (last >= 0 && rowWidths[last] + GAP_CM + widths[index] <= inner + 1e-6) {
                    rows[last] += index
                    rowWidths[last] += GAP_CM + widths[index]
                } else {
                    rows += mutableListOf(index)
                    rowWidths += widths[index]
                }
            }
            val rowHeights = rows.map { row -> row.maxOf { heights[it] } }
            val height = rowHeights.sum() + GAP_CM * (rows.size - 1)
            val aspect = inner / height
            val score = inner * height * (1.0 + 0.6 * abs(ln(aspect / 1.1)))
            if (score >= bestScore) continue
            bestScore = score
            val origins = arrayOfNulls<DraftPoint>(draft.pieces.size)
            var y = marginCm + titleCm
            rows.forEachIndexed { rowIndex, row ->
                var x = marginCm
                for (index in row.sorted()) {
                    val piece = draft.pieces[index]
                    // 外接框的左上角落在格子里留出缝份之后的位置
                    origins[index] = DraftPoint(x + pad - piece.origin.x, y + pad - piece.origin.y)
                    x += widths[index] + GAP_CM
                }
                y += rowHeights[rowIndex] + GAP_CM
            }
            best = PatternSheet(
                widthCm = inner + marginCm * 2,
                heightCm = y - GAP_CM + marginCm,
                origins = origins.map { requireNotNull(it) },
                cellWidths = widths,
                marginCm = marginCm,
                titleCm = titleCm,
            )
        }
        return requireNotNull(best)
    }

    /** 一行字大约多宽：汉字按一个字宽，其余字符窄一些。 */
    private fun textCm(text: String): Double =
        text.sumOf { if (it.code > 0x2E7F) CHAR_CM else CHAR_CM * 0.55 }

    private fun round6(value: Double): Double = Math.round(value * 1e6) / 1e6

    // ───────────────────────── 共用 ─────────────────────────

    /** 画图要用的数值。规格表里模型给了的行直接用，没给的按量体数据推算。 */
    private class DraftMeasures(pattern: FlowPattern, body: BodyMeasurements, sex: Sex) {
        val design: GarmentDesign = pattern.design
        val spec: PatternSpec = pattern.spec
        val category: GarmentCategory = spec.category
        val fit: Fit = spec.fit
        val heightCm = body.resolved(MeasureId.HEIGHT, sex)
        val upperArmCm = body.resolved(MeasureId.UPPER_ARM, sex)
        val thighCm = body.resolved(MeasureId.THIGH, sex)

        private val table: Map<String, Double> = run {
            val computed = PatternMath.sizeSpec(body, sex, spec).associate { it.name to it.valueCm }.toMutableMap()
            // 连衣裙按无袖出规格；模型说它有袖时，袖长和袖口借上衣的
            val sleevedDress = spec.category == GarmentCategory.DRESS &&
                pattern.design.sleeveType(spec.category) != SleeveType.SLEEVELESS
            if (sleevedDress) {
                PatternMath.sizeSpec(body, sex, spec.copy(category = GarmentCategory.BLOUSE))
                    .forEach { computed.putIfAbsent(it.name, it.valueCm) }
            }
            // 模型给的行覆盖推算值
            pattern.sizeSpec.forEach { computed[it.name] = it.valueCm }
            computed
        }

        fun cm(name: String): Double = table.getValue(name)

        fun has(name: String): Boolean = table.containsKey(name)

        /** 衣长（连衣裙在规格表里也叫衣长）。对话里调过就用调过的值。 */
        val lengthCm: Double
            get() = design.lengthCm ?: cm("衣长")

        val sleeveLengthCm: Double
            get() = design.sleeveLengthCm ?: cm("袖长")

        /** 袖子里比手臂多出来的松量。 */
        val easeCm: Double
            get() = design.easeCm ?: fit.easeCm

        /** 袖窿深，从后领围线往下量。 */
        val armholeY: Double
            get() = cm("胸围") / 6 + 6.5
    }

    /** 后领中点比领围线高出的量。各片的高度都从领围线（y = 0）量起。 */
    private const val NECK_RISE = 2.0

    /** 腰头的高度。规格里的上裆和裤长都含着它。 */
    private const val WAISTBAND = 4.0

    // ───────────────────────── 上装 ─────────────────────────

    private fun upper(m: DraftMeasures): List<DraftPiece> {
        val category = m.category
        val structured = category == GarmentCategory.JACKET || category == GarmentCategory.COAT
        val sleeveless = m.design.sleeveType(category) == SleeveType.SLEEVELESS
        val collar = m.design.collarType(category)
        val block = UpperBlock(m, collar, sleeveless)
        val pieces = mutableListOf(block.back(), block.front())
        if (!sleeveless) pieces += sleeve(m)
        pieces += collarPiece(m, collar)
        if (category == GarmentCategory.SHIRT) pieces += block.placket()
        if (structured) pieces += block.facing()
        return pieces
    }

    /** 上装的前后身共用的一组数值和画法。x = 0 是前中线或后中线，先画右半边，再镜像出左半边。 */
    private class UpperBlock(private val m: DraftMeasures, private val collar: CollarType, private val sleeveless: Boolean) {
        private val category = m.category
        private val dress = category == GarmentCategory.DRESS
        private val chest = m.cm("胸围")
        private val halfShoulder = m.cm("肩宽") / 2
        private val halfChest = chest / 4
        private val armholeY = m.armholeY

        /** 背长：领围线到腰线。 */
        private val waistY = m.heightCm * 0.24 - NECK_RISE

        /** 下摆线。衣长从肩颈点量起，量到下摆；再短也得留出袖窿以下的一段。 */
        private val hemY = (m.lengthCm - NECK_RISE).coerceAtLeast(armholeY + 6.0)

        private val halfHem = m.cm("下摆") / 4
        private val halfWaist = if (m.has("中腰")) m.cm("中腰") / 4 + 1.0 else null

        /** 下摆过腰的款式收腰；衬衫和宽松款是直筒。 */
        private val shaped = halfWaist != null && m.fit != Fit.LOOSE && hemY > waistY + 10

        private val neck = m.cm("领围")
        private val neckWidthBack = neck / 5 - 0.5
        private val neckWidthFront = neck / 5 + 0.3

        /** 后领中点在后中线上最高；前后领肩点依次略低，肩缝才有斜度。 */
        private val backNeckY = -NECK_RISE
        private val backNeckSideY = -NECK_RISE + 0.4
        private val frontNeckSideY = -NECK_RISE + 0.9

        /** 前领口深。V 领最深，立领最浅。 */
        private val neckDepth = when (collar) {
            CollarType.VNECK -> neck / 5 + 12.0
            CollarType.STAND -> neck / 5 - 1.0
            else -> neck / 5 + 1.0
        }

        /** 从袖窿底的侧缝点往下到下摆。收腰的款式在腰线处收进去。 */
        private fun Outline.sideSeam(underarm: DraftPoint): Outline {
            val waistX = halfWaist
            if (!shaped || waistX == null || waistX >= underarm.x) {
                return line(DraftPoint(halfHem, hemY))
            }
            val waist = DraftPoint(waistX, waistY)
            return curve(
                DraftPoint(underarm.x, underarm.y + (waistY - underarm.y) * 0.45),
                DraftPoint(waistX, waistY - (waistY - underarm.y) * 0.4),
                waist,
            ).curve(
                DraftPoint(waistX, waistY + (hemY - waistY) * 0.35),
                DraftPoint(halfHem, hemY - (hemY - waistY) * 0.3),
                DraftPoint(halfHem, hemY),
            )
        }

        /** 只画在右半边的辅助线，在左半边也画一份。压在中线上的、本来就横贯左右的都不重复。 */
        private fun both(lines: List<DraftLine>): List<DraftLine> {
            val mirrored = lines
                .filter { line -> line.points.any { it.x != 0.0 } }
                .map { line -> DraftLine(line.points.map { it.mirrored() }, line.style) }
            return lines + mirrored.filter { candidate ->
                lines.none { it.points == candidate.points || it.points == candidate.points.reversed() }
            }
        }

        /** 两头尖的省道，最宽处在腰线上。连衣裙在腰线断开，上下各一个。 */
        private fun dart(x: Double, top: Double, bottom: Double) = listOf(
            DraftLine(listOf(DraftPoint(x, top), DraftPoint(x + 0.9, waistY), DraftPoint(x, bottom)), DraftLineStyle.SOLID),
            DraftLine(listOf(DraftPoint(x, top), DraftPoint(x - 0.9, waistY), DraftPoint(x, bottom)), DraftLineStyle.SOLID),
        )

        private fun waistDarts(dartX: Double): List<DraftLine> = when {
            !shaped -> emptyList()
            dress -> dart(dartX, armholeY + 3.0, waistY - 0.5) + dart(dartX, waistY + 2.5, hemY - 9.0)
            else -> dart(dartX, armholeY + 3.0, hemY - 9.0)
        }

        private fun grain(x: Double) = listOf(listOf(DraftPoint(x, armholeY + 3.0), DraftPoint(x, hemY - 3.0)))

        private val pieceName = if (dress) "裙片" else "片"

        fun back(): DraftPiece {
            val side = halfChest + 0.5
            val center = DraftPoint(0.0, backNeckY)
            val neckSide = DraftPoint(neckWidthBack, backNeckSideY)
            val shoulder = DraftPoint(halfShoulder, backNeckSideY + (halfShoulder - neckWidthBack) * 0.33)
            val underarm = DraftPoint(side, armholeY)
            val half = Outline(center)
                // 后领口：后中最高，往领肩点略微下垂的浅弧
                .curve(DraftPoint(neckWidthBack * 0.5, backNeckY), DraftPoint(neckWidthBack * 0.9, backNeckSideY - 0.1), neckSide)
                .line(shoulder)
                // 后袖窿：从肩点往下走，到底下抹圆拐到袖窿底，和侧缝差不多成直角
                .curve(DraftPoint(shoulder.x + 1.0, shoulder.y + 12.0), DraftPoint(side - 4.5, armholeY - 0.3), underarm)
                .sideSeam(underarm)
                .line(DraftPoint(0.0, hemY))
                .closed()
            val marks = mutableListOf(DraftLine(listOf(center, DraftPoint(0.0, hemY)), DraftLineStyle.FOLD))
            marks += waistDarts(side * 0.55)
            if (dress) marks += DraftLine(listOf(DraftPoint(-side, waistY), DraftPoint(side, waistY)))
            return DraftPiece(
                name = "后$pieceName",
                count = 2,
                outline = symmetric(half),
                marks = both(marks),
                grain = grain(halfChest * 0.5),
                note = "衣长 ${format(hemY + NECK_RISE)}",
            )
        }

        fun front(): DraftPiece {
            val side = halfChest - 0.5
            val center = DraftPoint(0.0, neckDepth)
            val neckSide = DraftPoint(neckWidthFront, frontNeckSideY)
            // 无袖的款式肩带窄一些
            val shoulder = DraftPoint(
                halfShoulder - if (sleeveless) 2.5 else 0.0,
                frontNeckSideY + (halfShoulder - neckWidthFront) * 0.38,
            )
            val underarm = DraftPoint(side, armholeY + if (sleeveless) 1.5 else 0.0)
            // 领口的形状在圆领和 V 领之间：圆领是弧线，V 领是两条直线
            val v = when (collar) {
                CollarType.VNECK -> 1.0
                CollarType.TURNDOWN -> 0.4
                else -> 0.0
            }
            fun neckControl(round: DraftPoint, pointed: DraftPoint) = DraftPoint(
                round.x + (pointed.x - round.x) * v,
                round.y + (pointed.y - round.y) * v,
            )
            val half = Outline(center)
                .curve(
                    neckControl(DraftPoint(neckWidthFront * 0.75, neckDepth), DraftPoint(neckWidthFront * 0.12, neckDepth * 0.6)),
                    neckControl(DraftPoint(neckWidthFront * 1.05, neckDepth * 0.18), DraftPoint(neckWidthFront * 0.75, neckDepth * 0.28)),
                    neckSide,
                )
                .line(shoulder)
                // 前袖窿比后袖窿弯，底下的弯更紧
                .curve(
                    DraftPoint(shoulder.x + if (sleeveless) 0.6 else 0.4, shoulder.y + if (sleeveless) 8.0 else 10.0),
                    DraftPoint(side - 3.0, underarm.y - if (sleeveless) 1.0 else 1.5),
                    underarm,
                )
                .sideSeam(underarm)
                .line(DraftPoint(0.0, hemY))
                .closed()
            val marks = mutableListOf(DraftLine(listOf(center, DraftPoint(0.0, hemY)), DraftLineStyle.FOLD))
            marks += waistDarts(side * 0.55)
            if (dress) marks += DraftLine(listOf(DraftPoint(-side, waistY), DraftPoint(side, waistY)))
            val dots = mutableListOf<DraftDot>()
            when (category) {
                GarmentCategory.SHIRT -> {
                    // 门襟和一排扣子
                    marks += DraftLine(listOf(DraftPoint(1.6, neckDepth + 1.0), DraftPoint(1.6, hemY)))
                    var y = neckDepth + 7.0
                    while (y < hemY - 5.0) {
                        dots += DraftDot(DraftPoint(0.0, y))
                        y += 11.0
                    }
                }

                GarmentCategory.JACKET, GarmentCategory.COAT -> {
                    // 翻驳线：从领口斜到第一颗扣子
                    val breakPoint = DraftPoint(0.0, waistY - 4.0)
                    marks += DraftLine(listOf(DraftPoint(neckWidthFront - 2.2, frontNeckSideY + 1.4), breakPoint), DraftLineStyle.SOLID)
                    dots += listOf(DraftDot(breakPoint), DraftDot(DraftPoint(0.0, waistY + 7.0)))
                }

                else -> Unit
            }
            return DraftPiece(
                name = "前$pieceName",
                count = 2,
                outline = symmetric(half),
                marks = both(marks),
                // 扣子都钉在中线上
                dots = dots,
                grain = grain(halfChest * 0.5),
                note = "肩宽 ${format(m.cm("肩宽"))}",
            )
        }

        /** 衬衫的门襟条：一条对折的长条。 */
        fun placket(): DraftPiece {
            val width = 4.0
            val length = hemY - neckDepth
            return DraftPiece(
                name = "门襟条",
                count = 2,
                outline = listOf(DraftPoint(0.0, 0.0), DraftPoint(width, 0.0), DraftPoint(width, length), DraftPoint(0.0, length)),
                grain = listOf(listOf(DraftPoint(width / 2, length * 0.15), DraftPoint(width / 2, length * 0.85))),
            )
        }

        /** 西装和外套的挂面：沿前襟的一条，上面带着一小段领口和肩缝。 */
        fun facing(): DraftPiece {
            val reach = 4.5
            val alongShoulder = DraftPoint(neckWidthFront + reach, frontNeckSideY + reach * 0.38)
            val outline = Outline(DraftPoint(0.0, neckDepth))
                .curve(
                    DraftPoint(neckWidthFront * 0.75, neckDepth),
                    DraftPoint(neckWidthFront * 1.05, neckDepth * 0.18),
                    DraftPoint(neckWidthFront, frontNeckSideY),
                )
                .line(alongShoulder)
                .curve(DraftPoint(neckWidthFront + reach - 1.5, 12.0), DraftPoint(reach + 1.0, hemY - 20.0), DraftPoint(reach, hemY))
                .line(DraftPoint(0.0, hemY))
                .closed()
            return DraftPiece(
                name = "挂面",
                count = 2,
                outline = outline,
                grain = listOf(listOf(DraftPoint(reach * 0.5, 14.0), DraftPoint(reach * 0.5, hemY - 4.0))),
            )
        }
    }

    /** 袖片：一片完整的袖子，中间是布纹线，两边是袖底缝。 */
    private fun sleeve(m: DraftMeasures): DraftPiece {
        val type = m.design.sleeveType(m.category)
        val structured = m.category == GarmentCategory.JACKET || m.category == GarmentCategory.COAT
        val armhole = m.armholeY
        val halfWidth = (m.upperArmCm + 6.0 + m.easeCm * 0.5) / 2
        val capHeight = armhole * if (structured) 0.66 else 0.6
        val long = type == SleeveType.LONG
        val length = (m.sleeveLengthCm * if (long) 1.0 else 0.42).coerceAtLeast(capHeight + 8.0)
        val cuffHalf = if (long) max(m.cm("袖口") / 2, halfWidth * 0.55) else halfWidth * 0.86

        val top = DraftPoint(halfWidth, 0.0)
        val frontUnderarm = DraftPoint(0.0, capHeight)
        val backUnderarm = DraftPoint(halfWidth * 2, capHeight)
        val frontCuff = DraftPoint(halfWidth - cuffHalf, length)
        val backCuff = DraftPoint(halfWidth + cuffHalf, length)
        val drop = (length - capHeight) * 0.35
        val outline = Outline(frontUnderarm)
            .curve(DraftPoint(halfWidth * 0.35, capHeight * 0.84), DraftPoint(halfWidth * 0.4, 0.0), top)
            .curve(DraftPoint(halfWidth * 1.6, 0.0), DraftPoint(halfWidth * 1.65, capHeight * 0.84), backUnderarm)
            .curve(DraftPoint(halfWidth * 2 + 0.3, capHeight + drop), DraftPoint(backCuff.x + 0.5, length - drop), backCuff)
            .line(frontCuff)
            .curve(DraftPoint(frontCuff.x - 0.5, length - drop), DraftPoint(0.3, capHeight + drop), frontUnderarm)
            .closed()
        val marks = mutableListOf<DraftLine>()
        if (long) {
            // 袖肘线
            val elbowY = capHeight + (length - capHeight) * 0.45
            marks += DraftLine(listOf(DraftPoint(halfWidth * 0.22, elbowY), DraftPoint(halfWidth * 1.78, elbowY)))
        }
        // 对刀眼：前袖山一个，后袖山两个，装袖时和衣身的刀眼对上
        marks += DraftLine(
            listOf(DraftPoint(halfWidth * 0.41, capHeight * 0.44), DraftPoint(halfWidth * 0.41 + 1.0, capHeight * 0.44 + 0.25)),
            DraftLineStyle.SOLID,
        )
        for (row in 0..1) {
            val y = capHeight * 0.44 + row * 0.8
            marks += DraftLine(listOf(DraftPoint(halfWidth * 1.59, y), DraftPoint(halfWidth * 1.59 - 1.0, y + 0.25)), DraftLineStyle.SOLID)
        }
        return DraftPiece(
            name = "袖片",
            count = 2,
            outline = outline,
            marks = marks,
            grain = listOf(listOf(DraftPoint(halfWidth, capHeight + 1.0), DraftPoint(halfWidth, length - 1.5))),
            note = "袖长 ${format(length)}",
        )
    }

    /** 领子。按领型画领片或领口贴边；无领的款式没有这一片。 */
    private fun collarPiece(m: DraftMeasures, collar: CollarType): List<DraftPiece> {
        val neck = m.cm("领围")
        val note = "领围 ${format(neck)}"
        return when (collar) {
            CollarType.TURNDOWN -> listOf(turndownCollar(neck))
            CollarType.STAND -> {
                // 立领是两片在后中拼接的，标出后中线
                val piece = band("领片", 2, neck + 3.0, 5.0, 1.6, note)
                val middle = piece.width / 2
                listOf(piece.copy(marks = listOf(DraftLine(listOf(DraftPoint(middle, -1.1), DraftPoint(middle, 4.4)), DraftLineStyle.FOLD))))
            }

            CollarType.ROUND -> listOf(band("领口贴边", 1, neck * 0.92, 3.0, 1.0, note))
            CollarType.VNECK -> listOf(band("领口贴边", 1, neck + 8.0, 2.6, 0.5, note))
            CollarType.NONE -> emptyList()
        }
    }

    /** 翻领：领座缝在领口上，领面向外翻，前端是领尖。左右对称的一整条。 */
    private fun turndownCollar(neck: Double): DraftPiece {
        val length = neck + 3.0
        val band = 6.4
        val seamStart = DraftPoint(0.0, band)
        val seamEnd = DraftPoint(length - 4.6, band + 8.0)
        // 装领线：中间高、两头往下弯
        val seam = bezier(seamStart, DraftPoint(length * 0.32, band + 1.6), DraftPoint(length * 0.66, band + 6.4), seamEnd)
        // 外缘：装领线往上偏移一个领宽，靠近领尖略微变窄
        val outer = seam.indices.map { index ->
            val width = band * (1.0 - 0.08 * index.toDouble() / (seam.size - 1))
            seam[index] + upwardNormal(seam, index) * width
        }
        val tip = DraftPoint(length + 2.2, band + 5.6)
        val half = outer + listOf(tip) + seam.asReversed()
        // 布纹顺着领子的走向，左右各一段
        fun grainLine(index: Int) = listOf(seam[index] + upwardNormal(seam, index) * (band * 0.5))
        val right = grainLine(seam.size / 3) + grainLine(seam.size * 2 / 3)
        return DraftPiece(
            name = "领片",
            count = 2,
            outline = half + half.asReversed().drop(1).dropLast(1).map { it.mirrored() },
            grain = listOf(right, right.map { it.mirrored() }),
            note = "领围 ${format(neck)}",
        )
    }

    /** 一条两端略微上翘的长带子：立领、领口贴边、腰头都是这个形状。 */
    private fun band(name: String, count: Int, length: Double, height: Double, bow: Double, note: String): DraftPiece {
        val outline = Outline(DraftPoint(0.0, 0.0))
            .curve(DraftPoint(length * 0.35, -bow), DraftPoint(length * 0.7, -bow), DraftPoint(length, bow * 0.1))
            .line(DraftPoint(length - 0.5, height + bow * 0.2))
            .curve(DraftPoint(length * 0.7, height - bow * 0.5), DraftPoint(length * 0.35, height - bow * 0.5), DraftPoint(0.0, height))
            .closed()
        return DraftPiece(
            name = name,
            count = count,
            outline = outline,
            grain = listOf(listOf(DraftPoint(length * 0.3, height * 0.55 - bow * 0.7), DraftPoint(length * 0.7, height * 0.55 - bow * 0.7))),
            note = note,
        )
    }

    // ───────────────────────── 下装 ─────────────────────────

    private fun lower(m: DraftMeasures): List<DraftPiece> =
        if (m.category == GarmentCategory.TROUSER) trousers(m) else skirt(m)

    private fun trousers(m: DraftMeasures): List<DraftPiece> {
        val hip = m.cm("臀围")
        val waist = m.cm("腰围")
        // 规格里的上裆和裤长都带着腰头，裁片从腰头以下画起
        val rise = (m.cm("上裆") - WAISTBAND).coerceAtLeast(14.0)
        val length = (m.cm("裤长") - WAISTBAND).coerceAtLeast(rise + 20.0)
        val frontHip = hip / 4 - 1.0
        val backHip = hip / 4 + 1.0
        val frontFork = hip * 0.045
        val backFork = hip * 0.105
        // 裤口是平摊的宽度。规格里的值太窄时按大腿围兜底，免得画成细管子
        val opening = max(m.cm("裤口") / 2, m.thighCm * 0.36)
        val frontHem = opening - 2.0
        val backHem = opening + 2.0
        val kneeY = rise + (length - rise) * 0.52
        val frontKnee = (frontHip + frontFork + frontHem) / 2 + 0.5
        val backKnee = (backHip + backFork + backHem) / 2 - 1.0
        val hipY = rise * 0.6

        val front = Outline(DraftPoint(0.0, 0.0))
            .curve(DraftPoint(frontHip * 0.35, -1.0), DraftPoint(frontHip * 0.7, -1.0), DraftPoint(frontHip, 0.0))
            .curve(DraftPoint(frontHip, hipY), DraftPoint(frontHip + frontFork * 0.15, rise * 0.92), DraftPoint(frontHip + frontFork, rise))
            .curve(DraftPoint(frontHip + frontFork - 0.6, rise + (kneeY - rise) * 0.4), DraftPoint(frontKnee + 0.8, kneeY), DraftPoint(frontKnee, kneeY))
            .line(DraftPoint(frontHem, length))
            .line(DraftPoint(0.0, length))
            .line(DraftPoint(0.0, 0.0))
            .closed()
        val frontMarks = mutableListOf(
            DraftLine(listOf(DraftPoint(0.0, hipY), DraftPoint(frontHip + frontFork * 0.25, hipY))),
            DraftLine(listOf(DraftPoint(0.0, rise), DraftPoint(frontHip + frontFork, rise))),
            DraftLine(listOf(DraftPoint(0.0, kneeY), DraftPoint(frontKnee, kneeY))),
            // 门襟
            DraftLine(listOf(DraftPoint(frontHip - 3.5, 0.0), DraftPoint(frontHip - 3.2, rise - 2.0))),
            // 两个褶
            DraftLine(listOf(DraftPoint(frontHip * 0.25, -0.8), DraftPoint(frontHip * 0.28, 13.0)), DraftLineStyle.SOLID),
            DraftLine(listOf(DraftPoint(frontHip * 0.5, -1.0), DraftPoint(frontHip * 0.52, 12.0)), DraftLineStyle.SOLID),
        )

        val back = Outline(DraftPoint(0.0, 0.5))
            .curve(DraftPoint(backHip * 0.4, -2.0), DraftPoint(backHip * 0.8, -3.5), DraftPoint(backHip, -3.0))
            .curve(DraftPoint(backHip + 0.4, rise * 0.55), DraftPoint(backHip + backFork * 0.2, rise * 0.94), DraftPoint(backHip + backFork, rise))
            .curve(DraftPoint(backHip + backFork - 3.0, rise + (kneeY - rise) * 0.42), DraftPoint(backKnee + 1.6, kneeY), DraftPoint(backKnee, kneeY))
            .line(DraftPoint(backHem, length))
            .line(DraftPoint(0.0, length))
            .line(DraftPoint(0.0, 0.5))
            .closed()
        val backMarks = mutableListOf(
            DraftLine(listOf(DraftPoint(0.0, hipY), DraftPoint(backHip + backFork * 0.3, hipY))),
            DraftLine(listOf(DraftPoint(0.0, rise), DraftPoint(backHip + backFork, rise))),
            DraftLine(listOf(DraftPoint(0.0, kneeY), DraftPoint(backKnee, kneeY))),
            // 后省
            DraftLine(listOf(DraftPoint(backHip * 0.6, -2.4), DraftPoint(backHip * 0.6 + 0.4, 13.0)), DraftLineStyle.SOLID),
        )

        return listOf(
            DraftPiece(
                name = "前裤片",
                count = 2,
                outline = front,
                marks = frontMarks,
                // 挺缝线就是布纹线，对着裤口的中间
                grain = listOf(listOf(DraftPoint(frontHem / 2, 1.0), DraftPoint(frontHem / 2, length - 1.0))),
                note = "裤长 ${format(length + WAISTBAND)}",
            ),
            DraftPiece(
                name = "后裤片",
                count = 2,
                outline = back,
                marks = backMarks,
                grain = listOf(listOf(DraftPoint(backHem / 2, 0.5), DraftPoint(backHem / 2, length - 1.0))),
                note = "臀围 ${format(hip)}",
            ),
            band("腰头", 1, waist + 3.0, WAISTBAND, 0.4, "腰围 ${format(waist)}"),
        )
    }

    private fun skirt(m: DraftMeasures): List<DraftPiece> {
        val waist = m.cm("腰围")
        val hip = m.cm("臀围")
        val length = m.cm("裙长")
        val hipY = (m.heightCm * 0.148 - WAISTBAND).coerceAtLeast(12.0)
        val hem = hip + when (m.fit) {
            Fit.SLIM -> 14.0
            Fit.LOOSE -> 56.0
            else -> 30.0
        }

        fun piece(name: String, front: Boolean): DraftPiece {
            // 腰口里含着省道的量，收掉省才是腰围
            val intake = if (front) 5.0 else 4.0
            val waistEdge = waist / 4 + intake
            val sideWaist = DraftPoint(waistEdge, -0.8)
            val hipPoint = DraftPoint(hip / 4, hipY)
            val hemPoint = DraftPoint(hem / 4, length)
            val dip = if (front) 1.5 else 0.0
            val centerTop = DraftPoint(0.0, 1.2)
            val half = Outline(centerTop)
                .curve(DraftPoint(waistEdge * 0.4, 1.2), DraftPoint(waistEdge - 3.0, 0.2), sideWaist)
                // 侧缝：腰到臀略向外鼓，臀到摆撇出去
                .curve(DraftPoint(hipPoint.x + 1.0, hipY * 0.4), DraftPoint(hipPoint.x, hipY - 2.0), hipPoint)
                .curve(
                    DraftPoint(hipPoint.x + 0.6, hipY + (length - hipY) * 0.35),
                    DraftPoint(hemPoint.x - 1.0, length - 3.0),
                    hemPoint,
                )
                .curve(DraftPoint(hemPoint.x / 2, length), DraftPoint(hemPoint.x / 6, length + dip), DraftPoint(0.0, length + dip))
                .closed()
            val marks = mutableListOf(DraftLine(listOf(centerTop, DraftPoint(0.0, length + dip)), DraftLineStyle.FOLD))
            marks += DraftLine(listOf(DraftPoint(0.0, hipY), DraftPoint(hipPoint.x, hipY)))
            // 两个省道，靠近侧缝的短一些
            for ((share, width, depth) in listOf(Triple(0.42, 2.5, 13.0), Triple(0.78, 2.0, 11.0))) {
                val x = waistEdge * share
                val top = 1.2 - 2.0 * x / waistEdge
                marks += DraftLine(
                    listOf(
                        DraftPoint(x - width / 2, top),
                        DraftPoint(x + width / 2, top),
                        DraftPoint(x + 0.3, top + depth),
                        DraftPoint(x - 0.3, top + depth),
                        DraftPoint(x - width / 2, top),
                    ),
                    DraftLineStyle.SOLID,
                )
            }
            return DraftPiece(
                name = name,
                count = 2,
                outline = symmetric(half),
                marks = marks + marks.filter { line -> line.points.any { it.x != 0.0 } }
                    .map { line -> DraftLine(line.points.map { it.mirrored() }, line.style) },
                grain = listOf(listOf(DraftPoint(hemPoint.x / 2, hipY), DraftPoint(hemPoint.x / 2, length - 2.0))),
                note = if (front) "裙长 ${format(length)}" else "臀围 ${format(hip)}",
            )
        }

        return listOf(
            piece("前裙片", front = true),
            piece("后裙片", front = false),
            band("腰头", 1, waist + 3.0, 3.5, 0.4, "腰围 ${format(waist)}"),
        )
    }

    /** 左右对称的裁片：右半边从中上到中下，镜像出左半边。 */
    private fun symmetric(half: List<DraftPoint>): List<DraftPoint> =
        half + half.asReversed().drop(1).dropLast(1).map { it.mirrored() }

    private fun format(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else String.format(java.util.Locale.US, "%.1f", value)

    // ───────────────────────── 画轮廓用的小工具 ─────────────────────────

    /** 画轮廓的画笔：从起点出发，依次连直线和三次贝塞尔曲线，曲线用小段折线近似。 */
    private class Outline(start: DraftPoint) {
        private val points = mutableListOf(start)

        fun line(to: DraftPoint): Outline {
            points += to
            return this
        }

        fun curve(control1: DraftPoint, control2: DraftPoint, to: DraftPoint, steps: Int = 20): Outline {
            val from = points.last()
            for (step in 1..steps) {
                points += bezierPoint(from, control1, control2, to, step.toDouble() / steps)
            }
            return this
        }

        /** 闭合的折线：终点和起点重合时去掉重复的那个。 */
        fun closed(): List<DraftPoint> {
            val first = points.first()
            val last = points.last()
            val same = abs(first.x - last.x) < 1e-9 && abs(first.y - last.y) < 1e-9
            return if (same) points.dropLast(1) else points.toList()
        }
    }

    private fun bezier(from: DraftPoint, control1: DraftPoint, control2: DraftPoint, to: DraftPoint, steps: Int = 24): List<DraftPoint> =
        (0..steps).map { bezierPoint(from, control1, control2, to, it.toDouble() / steps) }

    private fun bezierPoint(p0: DraftPoint, p1: DraftPoint, p2: DraftPoint, p3: DraftPoint, t: Double): DraftPoint {
        val u = 1.0 - t
        return DraftPoint(
            u * u * u * p0.x + 3 * u * u * t * p1.x + 3 * u * t * t * p2.x + t * t * t * p3.x,
            u * u * u * p0.y + 3 * u * u * t * p1.y + 3 * u * t * t * p2.y + t * t * t * p3.y,
        )
    }

    /** 折线上第 [index] 个点处、朝上（y 更小）方向的单位法线。 */
    private fun upwardNormal(points: List<DraftPoint>, index: Int): DraftPoint {
        val before = points[max(index - 1, 0)]
        val after = points[min(index + 1, points.lastIndex)]
        val tangent = after - before
        val length = max(hypot(tangent.x, tangent.y), 1e-9)
        return if (tangent.x >= 0) DraftPoint(tangent.y / length, -tangent.x / length) else DraftPoint(-tangent.y / length, tangent.x / length)
    }
}

/**
 * 把闭合折线往外偏移 [distance]，用来画缝份线。
 * 角上是尖角；太尖的角不无限延伸，最多偏三倍，免得缝份线飞出去。
 */
fun offsetOutline(points: List<DraftPoint>, distance: Double): List<DraftPoint> {
    if (points.size < 3) return points
    val count = points.size
    // 有向面积：y 向下时，正值表示这个圈在屏幕上是顺时针（这时往圈外是边的法线里 x 更大的那一边）
    var twiceArea = 0.0
    for (i in 0 until count) {
        val a = points[i]
        val b = points[(i + 1) % count]
        twiceArea += a.x * b.y - b.x * a.y
    }

    fun outward(edge: DraftPoint): DraftPoint {
        val length = max(hypot(edge.x, edge.y), 1e-9)
        val unit = edge * (1.0 / length)
        return if (twiceArea >= 0) DraftPoint(unit.y, -unit.x) else DraftPoint(-unit.y, unit.x)
    }

    return (0 until count).map { index ->
        val previous = points[(index + count - 1) % count]
        val current = points[index]
        val next = points[(index + 1) % count]
        val nextOutward = outward(next - current)
        val bisector = outward(current - previous) + nextOutward
        val length = max(hypot(bisector.x, bisector.y), 1e-9)
        val unit = bisector * (1.0 / length)
        val cosine = max(unit.x * nextOutward.x + unit.y * nextOutward.y, 1.0 / 3.0)
        current + unit * (distance / cosine)
    }
}
