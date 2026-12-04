package com.eth3rain.customtailoring.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 数值输入框的文字与数值同步规则。 */
class NumberEntryTest {

    @Test
    fun `typing a decimal point is not wiped by the value echoing back`() {
        // 这是 0.1.x 量体「辅助信息」一步的缺陷：输入「170.」后数值变成 170 并回填，小数点消失
        val entry = NumberEntry(null)
        entry.focusChanged(true)

        // 每输入一步，界面都会拿着新的数值回传一次
        assertEquals(170.0, entry.typed("170"))
        entry.external(170.0)
        assertEquals(170.0, entry.typed("170."))
        entry.external(170.0)
        assertEquals(170.5, entry.typed("170.5"))
        entry.external(170.5)

        assertEquals("170.5", entry.text)
    }

    @Test
    fun `an empty or non-numeric input gives null while focused`() {
        val entry = NumberEntry(65.0)
        entry.focusChanged(true)

        assertNull(entry.typed(""))
        assertNull(entry.typed("abc"))
        assertEquals("abc", entry.text)
    }

    @Test
    fun `leaving the field shows the stored value again`() {
        val entry = NumberEntry(65.0)
        entry.focusChanged(true)
        entry.typed("6")
        entry.focusChanged(false)

        assertEquals("65", entry.text)
    }

    @Test
    fun `a change made elsewhere shows up once the field is not focused`() {
        val entry = NumberEntry(170.0)

        entry.external(168.5)

        assertEquals("168.5", entry.text)
    }

    @Test
    fun `a change made elsewhere does not interrupt typing`() {
        val entry = NumberEntry(170.0)
        entry.focusChanged(true)
        entry.typed("17")

        entry.external(180.0)

        assertEquals("17", entry.text)
    }

    @Test
    fun `an integer-only field drops the fraction`() {
        val entry = NumberEntry(null)

        assertEquals(30.0, entry.typed("30.7", integerOnly = true))
        assertNull(entry.typed("三十", integerOnly = true))
    }

    @Test
    fun `full-width and Chinese punctuation decimal points are accepted`() {
        // 部分输入法会把点号转成中文句号或全角字符
        val entry = NumberEntry(null)

        assertEquals(170.5, entry.typed("170.5"))
        assertEquals(170.5, entry.typed("170，5"))
        assertEquals(170.5, entry.typed("170。5"))
        assertEquals(170.5, entry.typed(" 170．5 "))
    }
}
