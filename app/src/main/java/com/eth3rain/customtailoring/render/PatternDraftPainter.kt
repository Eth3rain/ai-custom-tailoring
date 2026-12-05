package com.eth3rain.customtailoring.render

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.Immutable
import com.eth3rain.customtailoring.util.Formats
import kotlin.math.hypot
import kotlin.math.max

/** 展开图用的几种颜色：纸、网格、线条、布色。 */
@Immutable
data class DraftPalette(
    val paper: Color,
    val grid: Color,
    val ink: Color,
    val seam: Color,
    val cloth: Color,
    val guide: Color,
)

/** 浅色的纸和墨：米黄的纸配深墨。对话里浅色主题用这一套，导出的文件也用它（文件在别的应用里看，纸不能跟着深色主题变深）。 */
val PRINT_PAPER = Color(0xFFFBF6EA)
val PRINT_INK = Color(0xFF2B2622)

/** 导出文件的配色：裁片用这件衣服自己的颜色，缝份线往墨色靠一靠才看得见。 */
fun printDraftPalette(clothArgb: Long): DraftPalette = DraftPalette(
    paper = PRINT_PAPER,
    grid = PRINT_INK.copy(alpha = 0.1f),
    ink = PRINT_INK,
    seam = lerp(Color(clothArgb), PRINT_INK, 0.4f),
    cloth = Color(clothArgb).copy(alpha = 0.28f),
    guide = PRINT_INK.copy(alpha = 0.6f),
)

/**
 * 把排好的展开图画出来：纸、网格，每个裁片的轮廓、缝份线、辅助线、布纹箭头和标签。
 * 裁片的路径按厘米预先建好，画的时候整体缩放到画布宽度。
 * 对话里的卡片直接画；导出 PNG 时用 [androidx.compose.ui.graphics.drawscope.CanvasDrawScope] 把同一个函数画到图片上，画出来一模一样。
 */
class PatternDraftPainter(private val draft: PatternDraft, private val sheet: PatternSheet) {

    /** 一个裁片画出来要的路径。坐标是裁片在纸上的位置，单位厘米。 */
    private class PieceArt(piece: DraftPiece, origin: DraftPoint, cellWidth: Double) {
        val fill = path(piece.outline, origin, closed = true)
        val seam = path(offsetOutline(piece.outline, PatternDrafts.SEAM_CM), origin, closed = true)
        val outline = path(piece.outline, origin, closed = true)
        val solid = path(piece.marks.filter { it.style == DraftLineStyle.SOLID }, origin)
        val dashed = path(piece.marks.filter { it.style == DraftLineStyle.DASH }, origin)
        val folded = path(piece.marks.filter { it.style == DraftLineStyle.FOLD }, origin)
        val grain = piece.grain.map { line -> line.map { it + origin } }
        val arrows = piece.grain.filter { it.size == 2 }.flatMap { line ->
            listOf(arrow(line[0], line[1], origin), arrow(line[1], line[0], origin))
        }
        val dots = piece.dots.map { (it.center + origin) to it.radius.toFloat() }
        val label = piece.label

        /** 标签行的中点和基线：标签排在裁片下面、格子的正中。 */
        val labelX = (origin.x + piece.origin.x - SEAM_PAD + cellWidth / 2).toFloat()
        val labelY = (origin.y + piece.origin.y + piece.height + 5.6).toFloat()
        val cellWidth = cellWidth.toFloat()
    }

    private val art = draft.pieces.mapIndexed { index, piece ->
        PieceArt(piece, sheet.origins[index], sheet.cellWidths[index])
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /**
     * 在 [scope] 上画满整个画布。文字的字号按厘米定，但不小于某个 dp，纸再宽标签也不会小到看不清。
     * 卡片上在 drawBehind 里调用；导出 PNG 时套一层 CanvasDrawScope，画出来一模一样。
     */
    fun draw(scope: DrawScope, palette: DraftPalette, largerText: Boolean = false) = with(scope) {
        val width = size.width
        val height = size.height
        val scale = width / sheet.widthCm.toFloat()
        drawRect(palette.paper, topLeft = Offset.Zero, size = size)

        // 网格画在像素坐标里，线始终是一像素；每 5 cm 一条主格线
        val fine = Path()
        val major = Path()
        var position = 0f
        var step = 0
        while (position <= width) {
            val target = if (step % 5 == 0) major else fine
            target.moveTo(position, 0f)
            target.lineTo(position, height)
            step++
            position = step * scale
        }
        position = 0f
        step = 0
        while (position <= height) {
            val target = if (step % 5 == 0) major else fine
            target.moveTo(0f, position)
            target.lineTo(width, position)
            step++
            position = step * scale
        }
        drawPath(fine, palette.grid.copy(alpha = palette.grid.alpha * 0.5f), style = Stroke(1f))
        drawPath(major, palette.grid, style = Stroke(1f))

        // 往下都用厘米作单位。直接缩放底层画布，以左上角为基点
        // （DrawScope 自己的 scale 以画布中心为基点，会把厘米坐标的内容挪出画面）
        val canvas = drawContext.canvas
        canvas.save()
        canvas.scale(scale, scale)
        try {
            // 全屏查看时字放大一些
            val boost = if (largerText) 1.3f else 1f
            fun sizeCm(minDp: Float, atLeastCm: Float): Float = max(atLeastCm, minDp * boost * density / scale)
            val margin = sheet.marginCm.toFloat()
            drawText(draft.title, margin, margin + 6.2f, sizeCm(14f, 4.6f), palette.ink, Paint.Align.LEFT, medium)
            val unit = "单位 cm · 缝份 ${Formats.trim(PatternDrafts.SEAM_CM)} cm"
            drawText(unit, sheet.widthCm.toFloat() - margin, margin + 6.2f, sizeCm(10f, 3.2f), palette.ink, Paint.Align.RIGHT)

            val guideStroke = Stroke(0.2f, cap = StrokeCap.Round)
            art.forEach { item ->
                drawPath(item.fill, palette.cloth)
                drawPath(item.seam, palette.seam, style = Stroke(0.22f, pathEffect = SEAM_DASH))
                drawPath(item.outline, palette.ink, style = Stroke(0.42f, join = StrokeJoin.Round))
                drawPath(item.solid, palette.guide, style = guideStroke)
                drawPath(item.dashed, palette.guide, style = Stroke(0.2f, cap = StrokeCap.Round, pathEffect = MARK_DASH))
                drawPath(item.folded, palette.guide, style = Stroke(0.2f, pathEffect = FOLD_DASH))
                item.grain.forEach { line ->
                    if (line.size == 2) {
                        drawLine(
                            palette.guide,
                            Offset(line[0].x.toFloat(), line[0].y.toFloat()),
                            Offset(line[1].x.toFloat(), line[1].y.toFloat()),
                            strokeWidth = 0.2f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
                item.arrows.forEach { drawPath(it, palette.guide) }
                item.dots.forEach { (center, radius) -> drawCircle(palette.ink, radius, Offset(center.x.toFloat(), center.y.toFloat())) }

                // 标签放不下就缩小一点，最小到 8.5 dp，再放不下只好超出格子
                var labelSize = sizeCm(10.5f, 3.3f)
                val room = item.cellWidth - 1f
                val measured = textWidth(item.label, labelSize)
                if (measured > room) labelSize = max(labelSize * room / measured, sizeCm(8.5f, 2.6f))
                drawText(item.label, item.labelX, item.labelY, labelSize, palette.ink, Paint.Align.CENTER)
            }
        } finally {
            canvas.restore()
        }
    }

    private fun DrawScope.drawText(
        value: String,
        x: Float,
        y: Float,
        sizeCm: Float,
        color: Color,
        align: Paint.Align,
        face: Typeface = regular,
    ) {
        textPaint.textSize = sizeCm
        textPaint.color = color.toArgb()
        textPaint.textAlign = align
        textPaint.typeface = face
        drawContext.canvas.nativeCanvas.drawText(value, x, y, textPaint)
    }

    private fun textWidth(value: String, sizeCm: Float): Float {
        textPaint.textSize = sizeCm
        textPaint.typeface = regular
        return textPaint.measureText(value)
    }

    private companion object {
        /** 裁片外框到格子边上的留白，和排版时用的一致（缝份再加一点）。 */
        val SEAM_PAD = PatternDrafts.SEAM_CM + 0.5

        val SEAM_DASH = PathEffect.dashPathEffect(floatArrayOf(0.9f, 0.6f))
        val MARK_DASH = PathEffect.dashPathEffect(floatArrayOf(1.0f, 0.6f))
        val FOLD_DASH = PathEffect.dashPathEffect(floatArrayOf(1.6f, 0.5f, 0.2f, 0.5f))
    }
}

private fun path(points: List<DraftPoint>, origin: DraftPoint, closed: Boolean = false): Path {
    val path = Path()
    points.forEachIndexed { index, point ->
        val x = (point.x + origin.x).toFloat()
        val y = (point.y + origin.y).toFloat()
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    if (closed) path.close()
    return path
}

private fun path(lines: List<DraftLine>, origin: DraftPoint): Path {
    val path = Path()
    lines.forEach { line ->
        line.points.forEachIndexed { index, point ->
            val x = (point.x + origin.x).toFloat()
            val y = (point.y + origin.y).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
    }
    return path
}

/** 布纹箭头的一个头：尖在 [from]，往离开 [to] 的方向指。 */
private fun arrow(from: DraftPoint, to: DraftPoint, origin: DraftPoint): Path {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val length = max(hypot(dx, dy), 1e-6)
    val along = DraftPoint(dx / length, dy / length)
    val across = DraftPoint(-along.y, along.x)
    return path(
        listOf(from, from + along * 1.4 + across * 0.5, from + along * 1.4 - across * 0.5),
        origin,
        closed = true,
    )
}
