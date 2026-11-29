package com.eth3rain.customtailoring.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesTest {

    @Test
    fun `the tab page is the root and holds exactly the four bottom tabs`() {
        // 底部导航栏按这个集合切换标签页；量体等详情页不在这里面
        assertEquals(setOf(Routes.HOME, Routes.RECORDS, Routes.MODELS, Routes.SETTINGS), Routes.topLevel)
        assertFalse(Routes.topLevel.contains(Routes.MAIN))
        assertFalse(Routes.topLevel.contains(Routes.MEASURE))
        assertFalse(Routes.topLevel.contains(Routes.AGENT))
    }

    @Test
    fun `tab routes carry no arguments`() {
        // 标签页按固定字符串切换，带参数的话 restoreState 对不上
        Routes.topLevel.forEach { route ->
            assertFalse("$route 不应带参数", route.contains("{"))
        }
    }

    @Test
    fun `measure route is optional so it can start a new record or continue one`() {
        assertEquals("measure", Routes.measure())
        assertEquals("measure", Routes.measure(recordId = null))
        assertEquals("measure?recordId=r1", Routes.measure(recordId = "r1"))
        assertTrue(Routes.MEASURE.endsWith("recordId={recordId}"))
    }

    @Test
    fun `detail routes put the record id in the path`() {
        listOf(Routes.PATTERN, Routes.TRY_ON, Routes.RECORD_DETAIL).forEach { pattern ->
            assertTrue("$pattern 应带 recordId 参数", pattern.contains("/{recordId}"))
        }
        assertEquals("pattern/r1", Routes.pattern("r1"))
        assertEquals("tryon/r1", Routes.tryOn("r1"))
        assertEquals("record/r1", Routes.recordDetail("r1"))
    }

    @Test
    fun `agent page is a fixed route`() {
        assertEquals("agent", Routes.AGENT)
    }
}
