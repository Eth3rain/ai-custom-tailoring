package com.eth3rain.customtailoring.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.SizeSpecItem
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * 画出一张服装「款式图」风格的版型预览：正面平铺的服装轮廓加关键尺寸标注。
 * 后端没有返回版型图时用它补位，不代表真实的裁剪图。
 * 在后台线程调用。
 */
class PatternPreviewRenderer(private val outputDir: File) {

    private val width = 900
    private val height = 1200
    private val centerX = width / 2f

    /** 画布上每 1 cm 对应的像素。 */
    private val pxPerCm = 5.2

    private fun px(lookups: Map<String, Double>, name: String, fallback: Double): Float =
        ((lookups[name] ?: fallback) * pxPerCm).toFloat()

    fun render(spec: PatternSpec, sizeSpec: List<SizeSpecItem>): String {
        outputDir.mkdirs()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        canvas.drawColor(BACKGROUND)
        drawGrid(canvas)
        val lookups = sizeSpec.associate { it.name to it.valueCm }
        if (spec.category.lowerBody) drawLower(canvas, spec, lookups) else drawUpper(canvas, spec, lookups)
        drawTitle(canvas, spec)

        val file = File(outputDir, "${UUID.randomUUID()}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file.path
    }

    private fun drawGrid(canvas: Canvas) {
        val paint = Paint().apply {
            color = GRID
            strokeWidth = 1f
        }
        var x = 0f
        while (x <= width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), paint)
            x += 45f
        }
        var y = 0f
        while (y <= height) {
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
            y += 45f
        }
    }

    private fun drawTitle(canvas: Canvas, spec: PatternSpec) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 40f
            isFakeBoldText = true
        }
        canvas.drawText("${spec.category.label} · ${spec.fit.label} · ${spec.fabric.label}", 48f, 86f, paint)
        paint.isFakeBoldText = false
        paint.textSize = 26f
        paint.color = TEXT_SECONDARY
        canvas.drawText("版型预览 · 由前端按规格公式绘制，仅供参考", 48f, 128f, paint)
    }

    private fun drawUpper(canvas: Canvas, spec: PatternSpec, lookups: Map<String, Double>) {
        val paints = GarmentPaints(spec)
        val isDress = spec.category == GarmentCategory.DRESS
        val structured = spec.category == GarmentCategory.JACKET || spec.category == GarmentCategory.COAT

        val shoulderY = 300f
        val shoulderHalf = if (isDress) 120f else 195f
        val neckTop = shoulderY - 22f
        val neckHalf = if (isDress) 48f else 58f
        val chestHalf = 172f
        val armholeY = shoulderY + 112f
        val hemY = shoulderY + px(lookups, "衣长", 70.0)
        val waistY = shoulderY + (hemY - shoulderY) * (if (isDress) 0.38f else 0.45f)
        val waistHalf = chestHalf - 14f
        val hemHalf = when {
            isDress -> chestHalf + 150f
            spec.category == GarmentCategory.COAT -> chestHalf + 30f
            spec.fit == Fit.LOOSE -> chestHalf + 26f
            else -> chestHalf + 12f
        }

        // 袖子
        if (!isDress) {
            val sleeveBottom = shoulderY + px(lookups, "袖长", 58.0)
            val reach = if (spec.fit == Fit.LOOSE) 112f else 88f
            val cuff = ((lookups["袖口"] ?: 22.0) * 2.4).toFloat()
            for (side in listOf(-1f, 1f)) {
                val shoulderX = centerX + side * shoulderHalf
                val outerX = shoulderX + side * reach
                val sleeve = Path().apply {
                    moveTo(shoulderX, shoulderY + 6f)
                    lineTo(outerX, sleeveBottom - 30f)
                    quadTo(outerX + side * 6f, sleeveBottom, outerX - side * 24f, sleeveBottom + 6f)
                    lineTo(outerX - side * cuff, sleeveBottom - 18f)
                    lineTo(centerX + side * chestHalf, armholeY)
                    close()
                }
                canvas.drawPath(sleeve, paints.fill)
                canvas.drawPath(sleeve, paints.line)
            }
        }

        // 衣身
        val body = Path().apply {
            moveTo(centerX - neckHalf, neckTop)
            quadTo(centerX - shoulderHalf * 0.55f, shoulderY - 14f, centerX - shoulderHalf, shoulderY)
            lineTo(centerX - chestHalf, armholeY)
            quadTo(centerX - chestHalf - 8f, armholeY + 60f, centerX - waistHalf, waistY)
            lineTo(centerX - hemHalf, hemY)
            quadTo(centerX, hemY + (if (isDress) 40f else 8f), centerX + hemHalf, hemY)
            lineTo(centerX + waistHalf, waistY)
            quadTo(centerX + chestHalf + 8f, armholeY + 60f, centerX + chestHalf, armholeY)
            lineTo(centerX + shoulderHalf, shoulderY)
            quadTo(centerX + shoulderHalf * 0.55f, shoulderY - 14f, centerX + neckHalf, neckTop)
            quadTo(centerX, neckTop + 110f, centerX - neckHalf, neckTop)
            close()
        }
        canvas.drawPath(body, paints.fill)
        canvas.drawPath(body, paints.line)

        // 门襟与纽扣
        if (!isDress && spec.category != GarmentCategory.BLOUSE) {
            val placketTop = if (spec.category == GarmentCategory.SHIRT) neckTop + 80f else neckTop + 120f
            canvas.drawLine(centerX, placketTop, centerX, hemY - 6f, paints.dash)
            val count = 5
            for (i in 0 until count) {
                val y = placketTop + 26f + (hemY - placketTop - 60f) * i / (count - 1)
                canvas.drawCircle(centerX, y, 7f, paints.button)
            }
        }

        // 驳领
        if (structured) {
            val lapelBottom = neckTop + 150f
            val lapel = Path().apply {
                moveTo(centerX - neckHalf, neckTop)
                lineTo(centerX - neckHalf - 52f, neckTop + 60f)
                lineTo(centerX - 8f, lapelBottom)
                moveTo(centerX + neckHalf, neckTop)
                lineTo(centerX + neckHalf + 52f, neckTop + 60f)
                lineTo(centerX + 8f, lapelBottom)
            }
            canvas.drawPath(lapel, paints.detail)
        }

        // 腰省
        if (isDress) {
            for (x in listOf(-70f, 70f)) {
                canvas.drawLine(centerX + x, armholeY + 20f, centerX + x * 0.8f, waistY - 6f, paints.detail)
            }
        }

        drawHorizontalDimension(canvas, centerX - chestHalf, centerX + chestHalf, armholeY + 4f, "胸围", lookups["胸围"])
        drawVerticalDimension(
            canvas,
            centerX + hemHalf + 70f,
            shoulderY,
            hemY,
            if (isDress) "裙长" else "衣长",
            lookups["衣长"],
        )
        lookups["肩宽"]?.let {
            drawHorizontalDimension(canvas, centerX - shoulderHalf, centerX + shoulderHalf, shoulderY - 44f, "肩宽", it)
        }
    }

    private fun drawLower(canvas: Canvas, spec: PatternSpec, lookups: Map<String, Double>) {
        val paints = GarmentPaints(spec)
        val waistY = 260f
        val waistHalf = 150f
        val hipHalf = waistHalf + 62f

        if (spec.category == GarmentCategory.TROUSER) {
            val crotchY = waistY + px(lookups, "上裆", 25.0)
            val ankleY = waistY + ((lookups["裤长"] ?: 100.0) * 3.7).toFloat()
            val ankleHalf = ((lookups["裤口"] ?: 22.0) * 2.4).toFloat().coerceAtMost(hipHalf - 10f)
            val innerAnkleHalf = max(ankleHalf - 62f, 34f)

            val trousers = Path().apply {
                moveTo(centerX - waistHalf, waistY)
                quadTo(centerX - hipHalf - 14f, crotchY - 40f, centerX - hipHalf, crotchY)
                lineTo(centerX - ankleHalf, ankleY)
                lineTo(centerX - innerAnkleHalf, ankleY)
                lineTo(centerX, crotchY + 24f)
                lineTo(centerX + innerAnkleHalf, ankleY)
                lineTo(centerX + ankleHalf, ankleY)
                lineTo(centerX + hipHalf, crotchY)
                quadTo(centerX + hipHalf + 14f, crotchY - 40f, centerX + waistHalf, waistY)
                close()
            }
            canvas.drawPath(trousers, paints.fill)
            canvas.drawPath(trousers, paints.line)
            // 腰头、门襟、侧缝线
            canvas.drawLine(centerX - waistHalf, waistY + 26f, centerX + waistHalf, waistY + 26f, paints.detail)
            canvas.drawLine(centerX, waistY + 26f, centerX, crotchY + 24f, paints.detail)
            for (side in listOf(-1f, 1f)) {
                canvas.drawLine(centerX + side * waistHalf, waistY + 26f, centerX + side * ankleHalf, ankleY, paints.detail)
            }
            drawHorizontalDimension(canvas, centerX - waistHalf, centerX + waistHalf, waistY - 44f, "腰围", lookups["腰围"])
            drawVerticalDimension(canvas, centerX + hipHalf + 70f, waistY, ankleY, "裤长", lookups["裤长"])
            drawHorizontalDimension(canvas, centerX - hipHalf, centerX + hipHalf, crotchY + 30f, "臀围", lookups["臀围"])
        } else {
            val hemY = waistY + px(lookups, "裙长", 60.0)
            val hipY = waistY + 150f
            val hemHalf = when (spec.fit) {
                Fit.SLIM -> hipHalf + 40f
                Fit.LOOSE -> hipHalf + 190f
                else -> hipHalf + 110f
            }
            val skirt = Path().apply {
                moveTo(centerX - waistHalf, waistY)
                quadTo(centerX - hipHalf - 16f, waistY + 90f, centerX - hipHalf, hipY)
                lineTo(centerX - hemHalf, hemY)
                quadTo(centerX, hemY + 34f, centerX + hemHalf, hemY)
                lineTo(centerX + hipHalf, hipY)
                quadTo(centerX + hipHalf + 16f, waistY + 90f, centerX + waistHalf, waistY)
                close()
            }
            canvas.drawPath(skirt, paints.fill)
            canvas.drawPath(skirt, paints.line)
            canvas.drawLine(centerX - waistHalf, waistY + 24f, centerX + waistHalf, waistY + 24f, paints.detail)
            for (side in listOf(-1f, 1f)) {
                canvas.drawLine(centerX + side * hipHalf * 0.5f, hipY, centerX + side * hemHalf * 0.5f, hemY - 8f, paints.detail)
            }
            drawHorizontalDimension(canvas, centerX - waistHalf, centerX + waistHalf, waistY - 44f, "腰围", lookups["腰围"])
            drawVerticalDimension(canvas, centerX + hemHalf + 70f, waistY, hemY, "裙长", lookups["裙长"])
            drawHorizontalDimension(canvas, centerX - hipHalf, centerX + hipHalf, hipY + 40f, "臀围", lookups["臀围"])
        }
    }

    private fun drawHorizontalDimension(canvas: Canvas, x1: Float, x2: Float, y: Float, label: String, valueCm: Double?) {
        val left = min(x1, x2)
        val right = max(x1, x2)
        canvas.drawLine(left, y, right, y, dimensionPaint)
        for (x in listOf(left, right)) canvas.drawLine(x, y - 14f, x, y + 14f, dimensionPaint)
        drawLabel(canvas, (left + right) / 2f, y - 22f, "$label ${formatCm(valueCm)}")
    }

    private fun drawVerticalDimension(canvas: Canvas, x: Float, y1: Float, y2: Float, label: String, valueCm: Double?) {
        val top = min(y1, y2)
        val bottom = max(y1, y2)
        canvas.drawLine(x, top, x, bottom, dimensionPaint)
        for (y in listOf(top, bottom)) canvas.drawLine(x - 14f, y, x + 14f, y, dimensionPaint)
        drawLabel(canvas, x, (top + bottom) / 2f - 14f, "$label ${formatCm(valueCm)}")
    }

    private fun drawLabel(canvas: Canvas, anchorX: Float, y: Float, text: String) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
        val halfWidth = textPaint.measureText(text) / 2f + 14f
        val x = anchorX.coerceIn(halfWidth + 20f, width - halfWidth - 20f)
        canvas.drawRect(x - halfWidth, y - 26f, x + halfWidth, y + 10f, labelBackgroundPaint)
        canvas.drawText(text, x, y, textPaint)
    }

    private fun formatCm(valueCm: Double?): String =
        if (valueCm == null) "" else String.format(Locale.US, "%.1f cm", valueCm)

    /** 一套服装轮廓用的画笔，描边色由填充色压暗得到。 */
    private class GarmentPaints(spec: PatternSpec) {
        private val outline = darken(spec.colorArgb.toInt())

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.colorArgb.toInt()
            alpha = 205
        }

        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = outline
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeJoin = Paint.Join.ROUND
        }

        val detail = Paint(line).apply { strokeWidth = 3f }

        val dash = Paint(detail).apply { pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f) }

        val button = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = outline }
    }

    private companion object {
        val BACKGROUND = Color.rgb(245, 247, 251)
        val GRID = Color.rgb(231, 235, 243)
        val TEXT_PRIMARY = Color.rgb(27, 31, 39)
        val TEXT_SECONDARY = Color.rgb(110, 118, 134)

        val dimensionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 99, 118)
            strokeWidth = 2.5f
        }
        val labelBackgroundPaint = Paint().apply { color = BACKGROUND }

        fun darken(argb: Int): Int {
            val factor = 0.62f
            return Color.rgb(
                (Color.red(argb) * factor).toInt(),
                (Color.green(argb) * factor).toInt(),
                (Color.blue(argb) * factor).toInt(),
            )
        }
    }
}
