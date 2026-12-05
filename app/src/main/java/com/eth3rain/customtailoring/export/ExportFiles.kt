package com.eth3rain.customtailoring.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ImageCanvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.eth3rain.customtailoring.render.PRINT_INK
import com.eth3rain.customtailoring.render.PatternDraftPainter
import com.eth3rain.customtailoring.render.PatternDrafts
import com.eth3rain.customtailoring.render.printDraftPalette
import com.eth3rain.customtailoring.util.Formats
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/**
 * 要画图的两种导出（PNG、PDF），以及往用户选的位置写文件。
 * 界面在主线程上，这里的函数都在 IO 线程上调用。文字内容来自 [FlowExporter]，和 JSON、CSV 是同一份。
 */
object ExportFiles {

    /** 导出的展开图多宽（像素）：A4 纸 300 dpi 的宽度。 */
    private const val IMAGE_WIDTH_PX = 2480

    /** 展开图下面那行小字的字号和占的高度，单位厘米，和图里其他的字一样按纸面大小定。 */
    private const val NOTE_CM = 3f
    private const val NOTE_BAND_CM = 5f

    /** A4 纸的大小，单位是点（1/72 英寸）。 */
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 46f

    /** 一行字占的高度。 */
    private const val LINE_HEIGHT = 15f

    private const val INK = 0xFF2B2622.toInt()
    private const val MUTED = 0xFF7A736A.toInt()
    private const val RULE = 0xFFDDD5C4.toInt()

    /**
     * 把制版展开图画成一张图片：米黄的纸，宽 [widthPx] 像素，高度按纸的长宽比。
     * 和卡片上是同一个画法；纸的下边多一行小字，说明这张图是什么（见 [FlowExporter.imageNote]）。
     */
    fun draftImage(data: ExportData, widthPx: Int = IMAGE_WIDTH_PX): Bitmap {
        val draft = PatternDrafts.build(data.pattern, data.measurements, data.sex)
        val sheet = PatternDrafts.layout(draft)
        val scale = widthPx / sheet.widthCm.toFloat()
        val sheetHeightPx = (sheet.heightCm.toFloat() * scale).roundToInt()
        val noteBandPx = (NOTE_BAND_CM * scale).roundToInt()
        val heightPx = sheetHeightPx + noteBandPx
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val painter = PatternDraftPainter(draft, sheet)
        val palette = printDraftPalette(data.pattern.spec.colorArgb)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = ImageCanvas(bitmap.asImageBitmap()),
            size = Size(widthPx.toFloat(), heightPx.toFloat()),
        ) {
            painter.draw(this, palette)
        }
        // 画布比纸高出来的那一条也是纸：网格一直画到底，小字写在它的上下居中处
        val note = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PRINT_INK.toArgb()
            textSize = NOTE_CM * scale
        }
        Canvas(bitmap).drawText(FlowExporter.imageNote(data.demo), sheet.marginCm.toFloat() * scale, sheetHeightPx + noteBandPx * 0.68f, note)
        return bitmap
    }

    /** PDF 汇总报告：先是一页资料、量体、制版数据的表格和说明，后面是制版展开图。 */
    fun pdf(data: ExportData): ByteArray {
        val document = PdfDocument()
        try {
            val title = textPaint(20f, bold = true)
            val heading = textPaint(13f, bold = true)
            val tableHeader = textPaint(11f, bold = true)
            val body = textPaint(11f)
            val muted = textPaint(9f, color = MUTED)
            val rightMuted = textPaint(9f, color = MUTED, align = Paint.Align.RIGHT)
            val rule = Paint().apply {
                color = RULE
                strokeWidth = 0.8f
            }

            var number = 1
            var page = document.startPage(pageInfo(number))
            var canvas = page.canvas
            // 下一条基线的高度
            var y = MARGIN + title.textSize

            /** 剩下的高度不够放一块内容时换一页。 */
            fun room(needed: Float) {
                if (y + needed <= PAGE_HEIGHT - MARGIN) return
                footer(canvas, number, rightMuted)
                document.finishPage(page)
                number += 1
                page = document.startPage(pageInfo(number))
                canvas = page.canvas
                y = MARGIN + heading.textSize
            }

            fun columnX(columns: Int, column: Int): Float = when (columns) {
                2 -> floatArrayOf(MARGIN, MARGIN + 160f)[column]
                4 -> floatArrayOf(MARGIN, MARGIN + 160f, MARGIN + 260f, MARGIN + 340f)[column]
                else -> MARGIN
            }

            canvas.drawText("AI 量体成衣 · 量体制版报告", MARGIN, y, title)
            y += 20f
            val subtitle = listOfNotNull(data.recordName, Formats.dateTime(data.createdAt), "演示数据".takeIf { data.demo }).joinToString(" · ")
            canvas.drawText(subtitle, MARGIN, y, muted)
            y += 10f

            FlowExporter.reportSections(data).forEach { section ->
                room(30f)
                y += 16f
                canvas.drawText(section.title, MARGIN, y, heading)
                canvas.drawLine(MARGIN, y + 5f, PAGE_WIDTH - MARGIN, y + 5f, rule)
                y += 6f
                section.rows.forEachIndexed { index, row ->
                    val paint = if (index == 0 && row.size > 1) tableHeader else body
                    // 只有一列的是说明文字，按页宽折行
                    val lines = if (row.size == 1) wrap(row[0], paint, PAGE_WIDTH - 2 * MARGIN) else listOf(row)
                    room(lines.size * LINE_HEIGHT)
                    lines.forEach { cells ->
                        y += LINE_HEIGHT
                        cells.forEachIndexed { column, cell -> canvas.drawText(cell, columnX(cells.size, column), y, paint) }
                    }
                }
            }

            // 展开图跟在文字后面，占满页宽；这一页剩下的高度放不下整张图才换一页
            val image = draftImage(data)
            try {
                // 图里的字和线都按纸面大小画，放进不同长宽比时只等比缩小，见 [fitted]
                val maxWidth = PAGE_WIDTH - 2 * MARGIN
                // 标题到图之间的高度（lead）；换页后图的上面还有标题和页边距
                val lead = 52f
                val maxHeight = PAGE_HEIGHT - 2 * MARGIN - heading.textSize - lead - 1f
                val (width, height) = fitted(image.width, image.height, maxWidth, maxHeight)
                room(lead + height)
                y += 16f
                canvas.drawText("制版展开图", MARGIN, y, heading)
                canvas.drawLine(MARGIN, y + 5f, PAGE_WIDTH - MARGIN, y + 5f, rule)
                y += 26f
                // 竖长的展开图（裤装）按高度缩过以后比页窄，左右居中
                val left = MARGIN + (maxWidth - width) / 2
                canvas.drawBitmap(image, null, RectF(left, y, left + width, y + height), Paint(Paint.FILTER_BITMAP_FLAG))
            } finally {
                image.recycle()
            }
            footer(canvas, number, rightMuted)
            document.finishPage(page)

            return ByteArrayOutputStream().use { bytes ->
                document.writeTo(bytes)
                bytes.toByteArray()
            }
        } finally {
            document.close()
        }
    }

    /** 按 [format] 把 [data] 写到用户在系统「保存到」里选的 [uri]。 */
    fun write(context: Context, data: ExportData, format: ExportFormat, uri: Uri) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("打不开保存的位置")
        output.use { stream ->
            when (format) {
                ExportFormat.JSON -> stream.write(FlowExporter.json(data).toByteArray(Charsets.UTF_8))
                ExportFormat.CSV -> stream.write(FlowExporter.csv(data).toByteArray(Charsets.UTF_8))
                ExportFormat.PNG -> {
                    val image = draftImage(data)
                    try {
                        if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException("展开图写不出去")
                    } finally {
                        image.recycle()
                    }
                }

                ExportFormat.PDF -> stream.write(pdf(data))
            }
            stream.flush()
        }
    }

    /**
     * 展开图放进一页时的大小（点）：长宽比不变，宽不超过 [maxWidth]，高不超过 [maxHeight]，至少有一边正好放满。
     * 先按宽度放，太高了再按高度缩——图里的字和线跟着等比缩，不会被拉变形，也不会伸出页面。
     */
    internal fun fitted(imageWidth: Int, imageHeight: Int, maxWidth: Float, maxHeight: Float): Pair<Float, Float> {
        val ratio = imageHeight.toFloat() / imageWidth
        val heightAtFullWidth = maxWidth * ratio
        return if (heightAtFullWidth <= maxHeight) maxWidth to heightAtFullWidth else (maxHeight / ratio) to maxHeight
    }

    /**
     * 用户实际存下来的文件名：系统对话框里可以改名，所以问一下存到的位置。
     * 问不到（别的应用不告诉，或者文件名是空的）就用 [fallback]。
     */
    fun displayName(context: Context, uri: Uri, fallback: String): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback

    private fun pageInfo(number: Int) = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create()

    private fun footer(canvas: Canvas, number: Int, paint: Paint) {
        canvas.drawText("第 $number 页 · 由 AI 量体成衣（Android）导出", PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 24f, paint)
    }

    private fun textPaint(size: Float, bold: Boolean = false, color: Int = INK, align: Paint.Align = Paint.Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        textAlign = align
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
    }

    /** 把一段文字按宽度折成几行，从一个完整的字符处断开。返回的每一行是一格文字，方便和表格行用同一种画法。 */
    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<List<String>> {
        val points = text.codePoints().toArray()
        val lines = mutableListOf<List<String>>()
        var start = 0
        for (index in points.indices) {
            val line = String(points, start, index - start + 1)
            if (paint.measureText(line) > maxWidth && index > start) {
                lines += listOf(String(points, start, index - start))
                start = index
            }
        }
        lines += listOf(String(points, start, points.size - start))
        return lines
    }
}
