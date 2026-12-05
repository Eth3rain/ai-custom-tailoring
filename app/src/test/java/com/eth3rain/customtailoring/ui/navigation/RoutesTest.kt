package com.eth3rain.customtailoring.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesTest {

    @Test
    fun `the tab page is the root and holds exactly the three bottom tabs`() {
        // 底部导航栏按这个集合切换标签页；量体等详情页不在这里面
        assertEquals(setOf(Routes.HOME, Routes.COMMUNITY, Routes.ME), Routes.topLevel)
        assertFalse(Routes.topLevel.contains(Routes.MAIN))
        assertFalse(Routes.topLevel.contains(Routes.MEASURE))
        assertFalse(Routes.topLevel.contains(Routes.AGENT))
    }

    @Test
    fun `records and settings are pages under Me, not tabs`() {
        assertFalse(Routes.RECORDS in Routes.topLevel)
        assertFalse(Routes.SETTINGS in Routes.topLevel)
    }

    @Test
    fun `page names used by the guide resolve to routes`() {
        // 协议里写的是页面名，这里换成真正的路由
        assertEquals(Routes.HOME, Routes.fromGuide("home"))
        assertEquals(Routes.COMMUNITY, Routes.fromGuide("community"))
        assertEquals(Routes.ME, Routes.fromGuide("me"))
        assertEquals(Routes.RECORDS, Routes.fromGuide("records"))
        assertEquals(Routes.SETTINGS, Routes.fromGuide("settings"))
        assertEquals(Routes.measure(), Routes.fromGuide("measure"))
    }

    @Test
    fun `unknown page names are rejected so the guide cannot open anything else`() {
        assertNull(Routes.fromGuide("models"))
        assertNull(Routes.fromGuide(""))
        assertNull(Routes.fromGuide("https://example.com"))
        assertNull(Routes.fromGuide("pattern/r1"))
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
        listOf(Routes.FLOW, Routes.RECORD_DETAIL).forEach { pattern ->
            assertTrue("$pattern 应带 recordId 参数", pattern.contains("/{recordId}"))
        }
        assertEquals("flow/r1", Routes.flow("r1"))
        assertEquals("record/r1", Routes.recordDetail("r1"))
    }

    @Test
    fun `agent page is a fixed route`() {
        assertEquals("agent", Routes.AGENT)
    }

    @Test
    fun `community detail routes carry their id in the path`() {
        assertEquals("post/p1", Routes.post("p1"))
        assertEquals("user/u_ling", Routes.user("u_ling"))
        assertEquals("search", Routes.SEARCH)
        assertTrue(Routes.POST.endsWith("/{postId}"))
        assertTrue(Routes.USER.endsWith("/{userId}"))
        // 详情页的路由都不在底部标签页里
        assertFalse(Routes.topLevel.any { it.contains("post") || it.contains("user") || it.contains("search") })
    }

    @Test
    fun `a topic is percent-encoded so slashes and spaces cannot break the route`() {
        // 中文按 UTF-8 逐字节编码
        assertEquals("topic/%E8%A1%AC%E8%A1%AB", Routes.topic("衬衫"))
        // 斜杠不编码的话会被当成路径的分隔
        assertEquals("topic/a%2Fb%20c", Routes.topic("a/b c"))
        // 不用编码的字符保持原样
        assertEquals("topic/skirt-A_1.~", Routes.topic("skirt-A_1.~"))
    }

    @Test
    fun `the guide can open the community search page`() {
        assertEquals(Routes.SEARCH, Routes.fromGuide("search"))
    }

    @Test
    fun `the sketch page belongs to one conversation and is not a tab`() {
        assertEquals("sketch/r1", Routes.sketch("r1"))
        assertTrue(Routes.SKETCH.endsWith("/{recordId}"))
        assertFalse(Routes.SKETCH in Routes.topLevel)
    }
}
