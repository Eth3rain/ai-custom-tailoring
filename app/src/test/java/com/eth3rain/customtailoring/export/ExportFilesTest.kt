package com.eth3rain.customtailoring.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 展开图放进 PDF 一页时的尺寸：不变形，不伸出页面。 */
class ExportFilesTest {

    private val pageWidth = 595f - 2 * 46f
    private val pageHeight = 842f - 2 * 46f - 13f - 52f - 1f

    private fun assertFits(imageWidth: Int, imageHeight: Int): Pair<Float, Float> {
        val (width, height) = ExportFiles.fitted(imageWidth, imageHeight, pageWidth, pageHeight)
        assertTrue("$width should not exceed the page width", width <= pageWidth + 0.01f)
        assertTrue("$height should not exceed the page height", height <= pageHeight + 0.01f)
        // 长宽比不变
        assertEquals(imageHeight.toFloat() / imageWidth, height / width, 0.001f)
        // 至少有一边放满，不会白白缩小
        assertTrue(Math.max(width / pageWidth, height / pageHeight) > 0.999f)
        return width to height
    }

    @Test
    fun `a shirt draft fills the width and leaves room below`() {
        val (width, height) = assertFits(2480, 2936)

        assertEquals(pageWidth, width, 0.01f)
        assertTrue(height < pageHeight)
    }

    @Test
    fun `a tall draft such as trousers is shrunk to the page height and keeps its width inside the page`() {
        val (width, height) = assertFits(2480, 4000)

        assertEquals(pageHeight, height, 0.01f)
        assertTrue(width < pageWidth)
    }

    @Test
    fun `a wide draft fills the width`() {
        val (width, height) = assertFits(4000, 2480)

        assertEquals(pageWidth, width, 0.01f)
        assertEquals(pageWidth * 2480f / 4000f, height, 0.01f)
    }
}
