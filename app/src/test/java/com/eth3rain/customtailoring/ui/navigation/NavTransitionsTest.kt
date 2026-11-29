package com.eth3rain.customtailoring.ui.navigation

import androidx.activity.BackEventCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavTransitionsTest {

    @Test
    fun `edge constants match the framework values`() {
        // 过渡里拿到的只是整数，靠这两个常量对上系统给的 swipeEdge
        assertEquals(BackEventCompat.EDGE_LEFT, SWIPE_EDGE_LEFT)
        assertEquals(BackEventCompat.EDGE_RIGHT, SWIPE_EDGE_RIGHT)
    }

    @Test
    fun `swiping from the left edge slides the current page out to the right`() {
        assertEquals(1, backSlideDirection(SWIPE_EDGE_LEFT))
    }

    @Test
    fun `swiping from the right edge slides the current page out to the left`() {
        // Android 的返回手势左右边缘都能触发，方向必须跟着手势走
        assertEquals(-1, backSlideDirection(SWIPE_EDGE_RIGHT))
    }

    @Test
    fun `an unknown edge is treated as the left edge`() {
        // 没有手势时（点左上角返回、键盘返回键）按从左边缘返回处理
        assertEquals(1, backSlideDirection(null))
        assertEquals(1, backSlideDirection(BackEventCompat.EDGE_NONE))
        assertEquals(1, backSlideDirection(42))
    }

    @Test
    fun `durations stay short`() {
        // 太慢会显得拖沓，太快看不清滑动
        assertTrue(PAGE_SLIDE_MS in 250..450)
        assertTrue(TAB_FADE_OUT_MS in 80..250)
        assertTrue(TAB_FADE_IN_MS in 150..350)
    }
}
