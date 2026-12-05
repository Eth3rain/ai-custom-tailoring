package com.eth3rain.customtailoring.render

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.engine.PatternMath
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 展开图的几何：各裁片画得出来、互不相交，大小跟着量体数据和制版数据走。 */
class PatternDraftTest {

    private val measurements: BodyMeasurements = Anthropometry.referenceSet(heightCm = 175.0, weightKg = 70.0, sex = Sex.MALE)

    private fun pattern(
        category: GarmentCategory,
        design: GarmentDesign = GarmentDesign(),
        fit: Fit = Fit.REGULAR,
        body: BodyMeasurements = measurements,
    ): FlowPattern {
        val spec = PatternSpec(category = category, fit = fit)
        return FlowPattern(spec = spec, design = design, sizeSpec = PatternMath.sizeSpec(body, Sex.MALE, spec))
    }

    private fun draft(category: GarmentCategory, design: GarmentDesign = GarmentDesign(), fit: Fit = Fit.REGULAR, body: BodyMeasurements = measurements) =
        PatternDrafts.build(pattern(category, design, fit, body), body, Sex.MALE)

    private fun List<DraftPoint>.area(): Double {
        var twice = 0.0
        indices.forEach { i ->
            val a = this[i]
            val b = this[(i + 1) % size]
            twice += a.x * b.y - b.x * a.y
        }
        return abs(twice) / 2
    }

    private fun crosses(a: DraftPoint, b: DraftPoint, c: DraftPoint, d: DraftPoint): Boolean {
        fun turn(p: DraftPoint, q: DraftPoint, r: DraftPoint) = (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        val t1 = turn(a, b, c)
        val t2 = turn(a, b, d)
        val t3 = turn(c, d, a)
        val t4 = turn(c, d, b)
        return t1 * t2 < 0 && t3 * t4 < 0
    }

    private fun assertSimple(outline: List<DraftPoint>, name: String) {
        assertTrue("$name 的点数太少", outline.size >= 3)
        outline.forEach { point ->
            assertTrue("$name 里有不是数字的点", !point.x.isNaN() && !point.y.isNaN())
        }
        val n = outline.size
        for (i in 0 until n) {
            val a = outline[i]
            val b = outline[(i + 1) % n]
            for (j in i + 1 until n) {
                // 相邻的两段共用一个端点，不算相交
                if (j == i + 1 || (i == 0 && j == n - 1)) continue
                val c = outline[j]
                val d = outline[(j + 1) % n]
                assertTrue("$name 的轮廓自己交叉（第 $i 段和第 $j 段）", !crosses(a, b, c, d))
            }
        }
    }

    // ───────────────────────── 每个品类都画得出来 ─────────────────────────

    @Test
    fun `every category gives pieces with simple outlines of a sensible size`() {
        for (category in GarmentCategory.entries) {
            for (fit in Fit.entries) {
                val pieces = draft(category, fit = fit).pieces
                assertTrue("${category.name} 没有裁片", pieces.isNotEmpty())
                pieces.forEach { piece ->
                    assertSimple(piece.outline, "${category.name} ${piece.name}")
                    assertTrue("${piece.name} 太小", piece.width > 2.0 && piece.height > 2.0)
                    assertTrue("${piece.name} 超过了一整块布", piece.width < 200 && piece.height < 200)
                    piece.marks.forEach { assertSimple(it.points + it.points.first(), "${piece.name} 的辅助线") }
                }
            }
        }
    }

    @Test
    fun `a shirt has front back sleeves collar and placket, a jacket has a facing, a dress has no sleeves`() {
        val shirt = draft(GarmentCategory.SHIRT).pieces.map { it.name }
        assertEquals(listOf("后片", "前片", "袖片", "领片", "门襟条"), shirt)

        val jacket = draft(GarmentCategory.JACKET).pieces.map { it.name }
        assertEquals(listOf("后片", "前片", "袖片", "领片", "挂面"), jacket)

        val dress = draft(GarmentCategory.DRESS).pieces.map { it.name }
        assertEquals(listOf("后裙片", "前裙片", "领口贴边"), dress)

        val trousers = draft(GarmentCategory.TROUSER).pieces.map { it.name }
        assertEquals(listOf("前裤片", "后裤片", "腰头"), trousers)

        assertEquals(listOf("前裙片", "后裙片", "腰头"), draft(GarmentCategory.SKIRT).pieces.map { it.name })
    }

    @Test
    fun `the pieces are cut in pairs and the full pattern is labelled with its category`() {
        assertEquals("衬衫 · 基础版型", draft(GarmentCategory.SHIRT).title)

        draft(GarmentCategory.SHIRT).pieces.forEach { piece ->
            assertEquals("${piece.name} 应该裁 2 片", 2, piece.count)
            assertTrue(piece.label, piece.label.startsWith("${piece.name} ×2"))
        }
        assertEquals(1, draft(GarmentCategory.TROUSER).pieces.last().count)
    }

    // ───────────────────────── 跟着数据变 ─────────────────────────

    @Test
    fun `a longer garment makes the body pieces longer, a wider chest makes them wider`() {
        val base = draft(GarmentCategory.SHIRT)
        fun piece(draft: PatternDraft, name: String) = draft.pieces.first { it.name == name }

        val longer = draft(GarmentCategory.SHIRT, design = GarmentDesign(lengthCm = 80.0))
        val grew = piece(longer, "后片").height - piece(base, "后片").height
        val expected = 80.0 - pattern(GarmentCategory.SHIRT).sizeSpec.first { it.name == "衣长" }.valueCm
        assertEquals(expected, grew, 0.5)
        assertEquals(grew, piece(longer, "门襟条").height - piece(base, "门襟条").height, 0.5)
        // 袖子不跟着衣长变
        assertEquals(piece(base, "袖片").height, piece(longer, "袖片").height, 1e-9)

        val broader = BodyMeasurements(measurements.values + (com.eth3rain.customtailoring.domain.MeasureId.CHEST to 110.0))
        val wide = draft(GarmentCategory.SHIRT, body = broader)
        assertTrue(piece(wide, "后片").width > piece(base, "后片").width + 4.0)
        assertTrue(piece(wide, "前片").width > piece(base, "前片").width + 4.0)
        assertEquals(piece(base, "后片").height, piece(wide, "后片").height, 0.5)
    }

    @Test
    fun `the sleeve follows the sleeve length the model was told in the conversation`() {
        val base = draft(GarmentCategory.SHIRT)
        val shortened = draft(GarmentCategory.SHIRT, design = GarmentDesign(sleeveLengthCm = 40.0))
        val before = base.pieces.first { it.name == "袖片" }
        val after = shortened.pieces.first { it.name == "袖片" }

        val specLength = pattern(GarmentCategory.SHIRT).sizeSpec.first { it.name == "袖长" }.valueCm
        assertEquals(specLength, before.height, 0.5)
        assertEquals(40.0, after.height, 0.5)
        assertEquals(before.width, after.width, 0.5)
        assertTrue("袖长 40", after.label.endsWith("袖长 40"))
    }

    @Test
    fun `sleeve and collar types change which pieces there are`() {
        val short = draft(GarmentCategory.SHIRT, design = GarmentDesign(sleeveType = SleeveType.SHORT))
        val shortSleeve = short.pieces.first { it.name == "袖片" }
        assertTrue(shortSleeve.height < draft(GarmentCategory.SHIRT).pieces.first { it.name == "袖片" }.height * 0.6)

        assertTrue(draft(GarmentCategory.SHIRT, design = GarmentDesign(sleeveType = SleeveType.SLEEVELESS)).pieces.none { it.name == "袖片" })

        // 连衣裙默认无袖，说它有袖就借上衣的规格把袖子画出来
        assertTrue(draft(GarmentCategory.DRESS).pieces.none { it.name == "袖片" })
        assertTrue(draft(GarmentCategory.DRESS, design = GarmentDesign(sleeveType = SleeveType.LONG)).pieces.any { it.name == "袖片" })

        assertTrue(draft(GarmentCategory.SHIRT, design = GarmentDesign(collarType = CollarType.NONE)).pieces.none { it.name.startsWith("领") })
        assertEquals("领片", draft(GarmentCategory.SHIRT, design = GarmentDesign(collarType = CollarType.STAND)).pieces.first { it.name.startsWith("领") }.name)
        // 上衣默认圆领，是贴边而不是领片
        assertEquals("领口贴边", draft(GarmentCategory.BLOUSE).pieces.first { it.name.startsWith("领") }.name)
    }

    @Test
    fun `a v-neck is deeper than a round neck`() {
        fun neckDepth(collar: CollarType): Double {
            val front = draft(GarmentCategory.SHIRT, design = GarmentDesign(collarType = collar)).pieces.first { it.name == "前片" }
            // 前中线上最高的那个点是前领中点
            return front.outline.filter { abs(it.x) < 1e-9 }.minOf { it.y }
        }

        assertTrue(neckDepth(CollarType.VNECK) > neckDepth(CollarType.ROUND) + 8.0)
        assertTrue(neckDepth(CollarType.STAND) < neckDepth(CollarType.ROUND))
    }

    @Test
    fun `trouser pieces are the length of the spec and the back leg is the wider one`() {
        val pieces = draft(GarmentCategory.TROUSER).pieces
        val front = pieces.first { it.name == "前裤片" }
        val back = pieces.first { it.name == "后裤片" }
        val spec = pattern(GarmentCategory.TROUSER).sizeSpec

        // 腰口微微上凸，裁片比规格里的裤长略高一点
        assertEquals(spec.first { it.name == "裤长" }.valueCm, front.height + 4.0, 1.0)
        assertTrue(back.width > front.width + 6.0)
        assertEquals(abs(front.height - back.height) < 4.5, true)
        assertEquals(4.0, pieces.first { it.name == "腰头" }.height, 0.5)
    }

    @Test
    fun `trouser pieces are as wide as the finished garment`() {
        val front = draft(GarmentCategory.TROUSER).pieces.first { it.name == "前裤片" }
        val back = draft(GarmentCategory.TROUSER).pieces.first { it.name == "后裤片" }
        val spec = pattern(GarmentCategory.TROUSER).sizeSpec
        fun row(name: String) = spec.first { it.name == name }.valueCm

        /** 裁片在高度 y 附近有多宽：取这一带最左和最右的点。 */
        fun widthAt(piece: DraftPiece, y: Double): Double {
            val xs = piece.outline.filter { abs(it.y - y) < 1.0 }.map { it.x }
            return xs.max() - xs.min()
        }

        val length = row("裤长") - 4.0
        // 臀围线：一片占四分之一，前片减 1
        assertEquals(row("臀围") / 4 - 1.0, widthAt(front, (row("上裆") - 4.0) * 0.5), 1.5)
        // 中裆和裤口是一条腿平摊的宽度，前后片各占一半，前片略窄、后片略宽
        assertEquals(row("中裆") / 2 - 1.0, widthAt(front, (row("上裆") - 4.0) + (length - (row("上裆") - 4.0)) * 0.45), 0.8)
        assertEquals(row("中裆") / 2 + 1.0, widthAt(back, (row("上裆") - 4.0) + (length - (row("上裆") - 4.0)) * 0.45), 0.8)
        assertEquals(row("裤口") / 2 - 1.0, widthAt(front, length), 0.3)
        assertEquals(row("裤口") / 2 + 1.0, widthAt(back, length), 0.3)
        // 裆部的宽量在下裆缝一侧：裆点比腰口的左端更靠左
        val rise = row("上裆") - 4.0
        fun leftAt(y: Double) = front.outline.filter { abs(it.y - y) < 1.0 }.minOf { it.x }
        assertTrue(leftAt(rise) < leftAt(0.0) - 3.0)
    }

    @Test
    fun `a loose skirt flares more than a slim one`() {
        fun hem(fit: Fit) = draft(GarmentCategory.SKIRT, fit = fit).pieces.first { it.name == "前裙片" }
        assertTrue(hem(Fit.LOOSE).width > hem(Fit.REGULAR).width + 10.0)
        assertTrue(hem(Fit.SLIM).width < hem(Fit.REGULAR).width - 4.0)
    }

    @Test
    fun `a skirt follows the length given in the conversation`() {
        val pieces = draft(GarmentCategory.SKIRT, GarmentDesign(lengthCm = 50.0)).pieces
        val front = pieces.first { it.name == "前裙片" }
        // 腰口上拱、下摆下垂，裁片比裙长略高一点
        assertEquals(50.0, front.height, 2.5)
        assertTrue(front.label.endsWith("裙长 50"))
        assertEquals(50.0, pieces.first { it.name == "后裙片" }.height, 2.5)
        assertEquals(pattern(GarmentCategory.SKIRT).sizeSpec.first { it.name == "裙长" }.valueCm + 2.3, draft(GarmentCategory.SKIRT).pieces.first { it.name == "前裙片" }.height, 0.5)
    }

    // ───────────────────────── 缝份和排版 ─────────────────────────

    @Test
    fun `the seam allowance lies about one centimetre outside the outline`() {
        draft(GarmentCategory.SHIRT).pieces.forEach { piece ->
            val seam = offsetOutline(piece.outline, PatternDrafts.SEAM_CM)
            assertEquals(piece.outline.size, seam.size)
            assertTrue("${piece.name} 的缝份应在轮廓外面", seam.area() > piece.outline.area())
            val outline = piece.outline
            seam.forEach { point ->
                // 每个缝份点到原轮廓的距离不小于一个缝份
                var nearest = Double.MAX_VALUE
                outline.indices.forEach { i ->
                    val a = outline[i]
                    val b = outline[(i + 1) % outline.size]
                    val ab = DraftPoint(b.x - a.x, b.y - a.y)
                    val ap = DraftPoint(point.x - a.x, point.y - a.y)
                    val t = max(0.0, min(1.0, (ap.x * ab.x + ap.y * ab.y) / max(ab.x * ab.x + ab.y * ab.y, 1e-12)))
                    nearest = min(nearest, Math.hypot(ap.x - ab.x * t, ap.y - ab.y * t))
                }
                assertTrue("${piece.name} 的缝份离轮廓太近：$nearest", nearest >= PatternDrafts.SEAM_CM - 0.02)
                assertTrue("${piece.name} 的缝份离轮廓太远：$nearest", nearest <= PatternDrafts.SEAM_CM * 3.2)
            }
        }
    }

    @Test
    fun `the sheet holds every piece with room for its seam and label, and none of them overlap`() {
        for (category in GarmentCategory.entries) {
            val draft = draft(category)
            val sheet = PatternDrafts.layout(draft)
            val pad = PatternDrafts.SEAM_CM + 0.5
            assertEquals(draft.pieces.size, sheet.origins.size)
            val cells = draft.pieces.mapIndexed { index, piece ->
                val origin = sheet.origins[index] + piece.origin
                DraftPoint(origin.x - pad, origin.y - pad) to DraftPoint(origin.x + piece.width + pad, origin.y + piece.height + pad + 8.0)
            }
            cells.forEachIndexed { index, (topLeft, bottomRight) ->
                val name = "${category.name} ${draft.pieces[index].name}"
                assertTrue("$name 超出纸的左边或上边", topLeft.x >= sheet.marginCm - 1e-6 && topLeft.y >= sheet.marginCm + sheet.titleCm - 1e-6)
                assertTrue("$name 超出纸的右边", bottomRight.x <= sheet.widthCm - sheet.marginCm + 1e-6)
                assertTrue("$name 超出纸的下边", bottomRight.y <= sheet.heightCm - sheet.marginCm + 1e-6)
                // 标签这一行要放得下裁片下面的那行字
                assertTrue("$name 的格子太窄，放不下标签", sheet.cellWidths[index] >= pieceCellWidth(draft.pieces[index].label))
                for (other in cells.drop(index + 1)) {
                    val (otherTop, otherBottom) = other
                    val apart = bottomRight.x <= otherTop.x + 1e-6 || otherBottom.x <= topLeft.x + 1e-6 ||
                        bottomRight.y <= otherTop.y + 1e-6 || otherBottom.y <= topLeft.y + 1e-6
                    assertTrue("$name 和别的裁片叠在一起", apart)
                }
            }
            val aspect = sheet.widthCm / sheet.heightCm
            assertTrue("${category.name} 的纸太狭长：$aspect", aspect in 0.35..3.6)
        }
    }

    private fun pieceCellWidth(label: String): Double =
        label.sumOf { if (it.code > 0x2E7F) 3.9 else 3.9 * 0.55 }

    @Test
    fun `the layout is the same every time and an empty draft still gives a sheet`() {
        val draft = draft(GarmentCategory.COAT)
        assertEquals(PatternDrafts.layout(draft), PatternDrafts.layout(draft))

        val empty = PatternDrafts.layout(PatternDraft("空", emptyList()))
        assertEquals(0, empty.origins.size)
        assertTrue(empty.widthCm > 0 && empty.heightCm > 0)
    }
}
