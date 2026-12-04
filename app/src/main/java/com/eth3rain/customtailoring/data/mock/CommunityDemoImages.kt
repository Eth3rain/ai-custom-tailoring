package com.eth3rain.customtailoring.data.mock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 给社区里的演示动态画配图，不依赖任何素材文件：
 * 六件衣服的平铺示意，和两张量体拍照姿势示意。
 * 都是程序画出来的示意图，图上有标注，不是真实照片。
 */
object CommunityDemoImages {

    private const val EDGE = 900

    private const val PORTRAIT_HEIGHT = 1060

    suspend fun generate(dir: File): Map<String, String> = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val entries = GARMENTS.map { (key, garment) -> save(dir, key) { garmentCard(key, garment) } } + listOf(
            save(dir, "figure_front") { figureCard(side = false) },
            save(dir, "figure_side") { figureCard(side = true) },
        )
        entries.mapNotNull { pair -> pair?.takeIf { File(it.second).length() > 0 } }.toMap()
    }

    private fun save(dir: File, key: String, draw: () -> Bitmap): Pair<String, String>? {
        val target = File(dir, "$key.jpg")
        return runCatching {
            target.outputStream().use { draw().compress(Bitmap.CompressFormat.JPEG, 90, it) }
            key to target.path
        }.getOrNull()
    }

    // ───────────────────────────── 小工具 ─────────────────────────────

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        this.color = color
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun card(width: Int, height: Int, block: (Canvas) -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        block(Canvas(bitmap))
        return bitmap
    }

    private fun Canvas.both(path: Path, fillPaint: Paint, linePaint: Paint) {
        drawPath(path, fillPaint)
        drawPath(path, linePaint)
    }

    private fun textPaint(size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        isFakeBoldText = true
    }

    /** 左下角的说明标签。 */
    private fun tag(canvas: Canvas, text: String, y: Float = 828f) {
        val paint = textPaint(34f, 0xFF4A4A48.toInt())
        val width = paint.measureText(text)
        val box = RectF(40f, y, 40f + width + 44f, y + 62f)
        canvas.drawRoundRect(box, 18f, 18f, fill(0xB8FFFFFF.toInt()))
        canvas.drawText(text, 62f, y + 43f, paint)
    }

    // ───────────────────────────── 衣服平铺示意 ─────────────────────────────

    private class Garment(val background: Int, val cloth: Int, val dark: Int, val label: String)

    private val GARMENTS = linkedMapOf(
        "shirt_blue" to Garment(0xEEF2F6, 0x2F5D8A, 0x22456A, "衬衫"),
        "dress_pink" to Garment(0xFBF0F2, 0xD98A9E, 0xB76D82, "连衣裙"),
        "jacket_grey" to Garment(0xF1F1EF, 0x5B6470, 0x444C57, "西装外套"),
        "coat_camel" to Garment(0xF7F1E8, 0xC2A06B, 0x9E8049, "大衣"),
        "trousers_navy" to Garment(0xEEF0F4, 0x2E3F55, 0x1F2D3F, "裤装"),
        "skirt_green" to Garment(0xEEF4EF, 0x5E8F6E, 0x497456, "半身裙"),
    )

    private fun Garment.argb(value: Int): Int = (value.toLong() or 0xFF000000L).toInt()

    /** 一套画笔：布料、深色部位、轮廓线、缝线、纽扣。 */
    private class Brushes(cloth: Int, dark: Int) {
        val cloth = fill(cloth).apply { setShadowLayer(30f, 0f, 18f, 0x3D000000) }
        val flat = fill(cloth)
        val dark = fill(dark).apply { setShadowLayer(14f, 0f, 8f, 0x33000000) }
        val outline = stroke(dark, 6f)
        val stitch = stroke(dark, 3.5f).apply {
            pathEffect = DashPathEffect(floatArrayOf(16f, 12f), 0f)
            alpha = 175
        }
        val button = fill(0xFFF8F6F0.toInt()).apply { setShadowLayer(6f, 0f, 2f, 0x40000000) }
    }

    private fun garmentCard(key: String, g: Garment): Bitmap {
        val background = g.argb(g.background)
        val brushes = Brushes(g.argb(g.cloth), g.argb(g.dark))
        return card(EDGE, EDGE) { canvas ->
            canvas.drawColor(background)
            canvas.drawCircle(450f, 480f, 350f, fill(0x2EFFFFFF))
            when (key) {
                "shirt_blue" -> shirt(canvas, brushes)
                "dress_pink" -> dress(canvas, brushes, background)
                "jacket_grey" -> openFront(canvas, brushes, background, long = false)
                "coat_camel" -> openFront(canvas, brushes, background, long = true)
                "trousers_navy" -> trousers(canvas, brushes, background)
                else -> skirt(canvas, brushes)
            }
            tag(canvas, g.label + " · 平铺示意")
        }
    }

    /** 袖子：以肩点为轴向外转一点的圆角长条。画布顺时针为正，所以左侧取正、右侧取负。 */
    private fun sleeve(canvas: Canvas, shoulderX: Float, top: Float, bottom: Float, outward: Float, b: Brushes) {
        canvas.save()
        canvas.rotate(outward, shoulderX, top + 26f)
        val rect = RectF(shoulderX - 58f, top, shoulderX + 58f, bottom)
        canvas.drawRoundRect(rect, 34f, 34f, b.cloth)
        canvas.drawRoundRect(rect, 34f, 34f, b.outline)
        canvas.restore()
    }

    private fun shirt(canvas: Canvas, b: Brushes) {
        sleeve(canvas, shoulderX = 302f, top = 262f, bottom = 508f, outward = 25f, b)
        sleeve(canvas, shoulderX = 598f, top = 262f, bottom = 508f, outward = -25f, b)
        val body = RectF(300f, 260f, 600f, 706f)
        canvas.drawRoundRect(body, 26f, 26f, b.cloth)
        canvas.drawRoundRect(body, 26f, 26f, b.outline)
        canvas.drawRoundRect(RectF(386f, 252f, 514f, 294f), 14f, 14f, b.dark)
        val collar = Path().apply {
            moveTo(392f, 264f); lineTo(450f, 264f); lineTo(450f, 342f); close()
            moveTo(508f, 264f); lineTo(450f, 264f); lineTo(450f, 342f); close()
        }
        canvas.drawPath(collar, b.dark)
        canvas.drawRoundRect(RectF(437f, 300f, 463f, 702f), 6f, 6f, b.dark)
        listOf(348f, 418f, 488f, 558f, 628f).forEach { y -> canvas.drawCircle(450f, y, 7.5f, b.button) }
        canvas.drawLine(320f, 682f, 580f, 682f, b.stitch)
    }

    private fun dress(canvas: Canvas, b: Brushes, background: Int) {
        val bodice = Path().apply {
            moveTo(362f, 256f); lineTo(538f, 256f); lineTo(526f, 442f); lineTo(374f, 442f); close()
        }
        val skirt = Path().apply {
            moveTo(374f, 440f); lineTo(526f, 440f)
            quadTo(566f, 592f, 608f, 732f); lineTo(292f, 732f)
            quadTo(334f, 592f, 374f, 440f); close()
        }
        canvas.both(skirt, b.cloth, b.outline)
        canvas.both(bodice, b.cloth, b.outline)
        canvas.drawRoundRect(RectF(372f, 236f, 392f, 268f), 8f, 8f, b.dark)
        canvas.drawRoundRect(RectF(508f, 236f, 528f, 268f), 8f, 8f, b.dark)
        canvas.drawCircle(450f, 258f, 24f, fill(background))
        canvas.drawLine(382f, 436f, 518f, 436f, b.stitch)
        canvas.drawLine(402f, 452f, 372f, 722f, b.stitch)
        canvas.drawLine(498f, 452f, 528f, 722f, b.stitch)
    }

    /** 开襟外套（西装外套、大衣）：驳头、纽扣、口袋。 */
    private fun openFront(canvas: Canvas, b: Brushes, background: Int, long: Boolean) {
        val top: Float
        val hem: Float
        val sleeveBottom: Float
        val vBottom: Float
        val buttonRows: List<Float>
        val pocketTop: Float
        if (long) {
            top = 258f; hem = 822f; sleeveBottom = 566f; vBottom = 520f
            buttonRows = listOf(548f, 628f); pocketTop = 656f
        } else {
            top = 262f; hem = 742f; sleeveBottom = 540f; vBottom = 468f
            buttonRows = listOf(500f, 578f); pocketTop = 566f
        }
        sleeve(canvas, shoulderX = 300f, top = top, bottom = sleeveBottom, outward = 20f, b)
        sleeve(canvas, shoulderX = 600f, top = top, bottom = sleeveBottom, outward = -20f, b)
        val body = RectF(296f, top - 4f, 604f, hem)
        canvas.drawRoundRect(body, 26f, 26f, b.cloth)
        canvas.drawRoundRect(body, 26f, 26f, b.outline)

        // 门襟：用背景色抠出一条缝，上面开成 V 领
        val opening = Path().apply {
            moveTo(450f, top - 8f); lineTo(504f, top - 8f); lineTo(455f, vBottom)
            lineTo(455f, hem + 6f); lineTo(445f, hem + 6f); lineTo(445f, vBottom)
            lineTo(396f, top - 8f); close()
        }
        canvas.drawPath(opening, fill(background))
        // 驳头
        val reach = if (long) 60f else 46f
        val lapel = Path().apply {
            moveTo(396f, top - 8f); lineTo(445f, vBottom); lineTo(422f, vBottom - 64f); lineTo(372f, top + 34f); close()
            moveTo(504f, top - 8f); lineTo(455f, vBottom); lineTo(478f, vBottom - 64f); lineTo(528f, top + 34f); close()
        }
        canvas.drawPath(lapel, b.dark)
        buttonRows.forEach { y ->
            canvas.drawCircle(450f + 30f, y, 8f, b.button)
            if (long) canvas.drawCircle(450f - 30f, y, 8f, b.button)
        }
        val flap = RectF(318f, pocketTop, 318f + 76f + reach, pocketTop + 26f)
        canvas.drawRoundRect(flap, 8f, 8f, b.dark)
        val flapRight = RectF(600f - 76f - reach, pocketTop, 582f, pocketTop + 26f)
        canvas.drawRoundRect(flapRight, 8f, 8f, b.dark)
        canvas.drawLine(316f, hem - 22f, 584f, hem - 22f, b.stitch)
    }

    private fun trousers(canvas: Canvas, b: Brushes, background: Int) {
        canvas.drawRoundRect(RectF(326f, 280f, 442f, 740f), 22f, 22f, b.cloth)
        canvas.drawRoundRect(RectF(326f, 280f, 442f, 740f), 22f, 22f, b.outline)
        canvas.drawRoundRect(RectF(458f, 280f, 574f, 740f), 22f, 22f, b.cloth)
        canvas.drawRoundRect(RectF(458f, 280f, 574f, 740f), 22f, 22f, b.outline)
        // 档部：用背景色抠出一个小三角
        val crotch = Path().apply { moveTo(442f, 282f); lineTo(458f, 282f); lineTo(450f, 358f); close() }
        canvas.drawPath(crotch, fill(background))
        canvas.drawRoundRect(RectF(318f, 236f, 582f, 286f), 14f, 14f, b.dark)
        listOf(352f, 444f, 536f).forEach { x -> canvas.drawRect(RectF(x, 240f, x + 12f, 282f), b.flat) }
        canvas.drawLine(384f, 302f, 384f, 724f, b.stitch)
        canvas.drawLine(516f, 302f, 516f, 724f, b.stitch)
        canvas.drawLine(342f, 716f, 426f, 716f, b.stitch)
        canvas.drawLine(474f, 716f, 558f, 716f, b.stitch)
    }

    private fun skirt(canvas: Canvas, b: Brushes) {
        val body = Path().apply {
            moveTo(356f, 284f); lineTo(544f, 284f)
            quadTo(578f, 500f, 614f, 704f); lineTo(286f, 704f)
            quadTo(322f, 500f, 356f, 284f); close()
        }
        canvas.both(body, b.cloth, b.outline)
        canvas.drawRoundRect(RectF(352f, 246f, 548f, 290f), 14f, 14f, b.dark)
        canvas.drawLine(390f, 296f, 362f, 696f, b.stitch)
        canvas.drawLine(450f, 296f, 450f, 696f, b.stitch)
        canvas.drawLine(510f, 296f, 538f, 696f, b.stitch)
        canvas.drawLine(298f, 684f, 602f, 684f, b.stitch)
    }

    // ───────────────────────────── 拍照姿势示意 ─────────────────────────────

    private const val SKIN = 0xFFE9C6AB.toInt()
    private const val HAIR = 0xFF4B3A32.toInt()
    private const val TOP = 0xFF4F7FA8.toInt()
    private const val TOP_DARK = 0xFF416A90.toInt()
    private const val PANTS = 0xFF2F3B4C.toInt()
    private const val SHOE = 0xFF3A3F47.toInt()
    private const val ACCENT = 0xFFC9743A.toInt()

    // 信息流里配图多半会被裁成正方形，所以人物和标注都放在画面中间 85% 的范围内
    private fun figureCard(side: Boolean): Bitmap = card(EDGE, PORTRAIT_HEIGHT) { canvas ->
        // 画渐变时画笔本身必须不透明，否则渐变会跟着画笔的透明度一起消失
        val wall = fill(0xFFFFFFFF.toInt()).apply {
            shader = LinearGradient(
                0f, 0f, 0f, PORTRAIT_HEIGHT.toFloat(),
                0xFFF6F5F2.toInt(), 0xFFE8E5DF.toInt(), Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, EDGE.toFloat(), PORTRAIT_HEIGHT.toFloat(), wall)
        canvas.drawRect(0f, 930f, EDGE.toFloat(), PORTRAIT_HEIGHT.toFloat(), fill(0xFFDBD7CF.toInt()))
        canvas.drawCircle(450f, 540f, 300f, fill(0x3DFFFFFF))

        // 取景框：全身都要在框里
        canvas.drawRoundRect(
            RectF(70f, 74f, 830f, 1000f), 30f, 30f,
            stroke(ACCENT, 5f).apply { pathEffect = DashPathEffect(floatArrayOf(24f, 16f), 0f) },
        )
        if (side) sideFigure(canvas) else frontFigure(canvas)

        val guide = stroke(ACCENT, 3.5f).apply {
            pathEffect = DashPathEffect(floatArrayOf(14f, 12f), 0f)
            alpha = 190
        }
        canvas.drawLine(100f, 118f, 800f, 118f, guide)
        canvas.drawLine(100f, 962f, 800f, 962f, guide)
        tag(canvas, if (side) "侧面全身照 · 示意" else "正面全身照 · 示意", y = 132f)
        // 要点写在人物左下方的空位上，不压住人物
        val tips = if (side) listOf("身体转向一侧", "手臂自然下垂") else listOf("穿贴身的薄衣服", "手臂自然分开")
        tips.forEachIndexed { index, tip -> tag(canvas, tip, y = 690f + index * 72f) }
    }

    private fun frontFigure(canvas: Canvas) {
        val body = fill(TOP)
        val legs = fill(PANTS)
        // 腿和脚
        canvas.drawRoundRect(RectF(384f, 544f, 446f, 918f), 28f, 28f, legs)
        canvas.drawRoundRect(RectF(454f, 544f, 516f, 918f), 28f, 28f, legs)
        canvas.drawRoundRect(RectF(366f, 908f, 448f, 944f), 16f, 16f, fill(SHOE))
        canvas.drawRoundRect(RectF(452f, 908f, 534f, 944f), 16f, 16f, fill(SHOE))
        // 手臂：以肩点为轴向外转一点，末端是手
        arm(canvas, pivotX = 380f, pivotY = 288f, outward = 12f, paint = body)
        arm(canvas, pivotX = 520f, pivotY = 288f, outward = -12f, paint = body)
        // 上衣、脖子、头
        canvas.drawRoundRect(RectF(372f, 264f, 528f, 566f), 44f, 44f, body)
        canvas.drawRect(RectF(432f, 232f, 468f, 272f), fill(SKIN))
        canvas.drawCircle(450f, 186f, 56f, fill(SKIN))
        canvas.drawArc(RectF(390f, 126f, 510f, 228f), 180f, 180f, true, fill(HAIR))
    }

    private fun sideFigure(canvas: Canvas) {
        val body = fill(TOP)
        // 侧面只看到一条腿的宽度，脚尖朝前
        canvas.drawRoundRect(RectF(414f, 544f, 486f, 918f), 28f, 28f, fill(PANTS))
        canvas.drawRoundRect(RectF(424f, 908f, 512f, 944f), 16f, 16f, fill(SHOE))
        canvas.drawRoundRect(RectF(500f, 924f, 530f, 944f), 10f, 10f, fill(SHOE))
        canvas.drawRoundRect(RectF(410f, 264f, 490f, 566f), 36f, 36f, body)
        // 手臂垂在身前（朝向脚尖所指的一侧），盖在上衣上面才看得见
        arm(canvas, pivotX = 480f, pivotY = 290f, outward = 4f, paint = fill(TOP_DARK), narrow = true)
        canvas.drawRect(RectF(434f, 232f, 470f, 272f), fill(SKIN))
        canvas.drawCircle(450f, 186f, 54f, fill(SKIN))
        canvas.drawArc(RectF(388f, 128f, 512f, 226f), 180f, 180f, true, fill(HAIR))
    }

    private fun arm(canvas: Canvas, pivotX: Float, pivotY: Float, outward: Float, paint: Paint, narrow: Boolean = false) {
        canvas.save()
        canvas.rotate(outward, pivotX, pivotY)
        val half = if (narrow) 18f else 23f
        canvas.drawRoundRect(RectF(pivotX - half, pivotY - 10f, pivotX + half, 556f), half, half, paint)
        canvas.drawCircle(pivotX, 566f, 19f, fill(SKIN))
        canvas.restore()
    }
}
