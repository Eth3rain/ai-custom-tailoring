package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PostTopicsTest {

    @Test
    fun `hash words become topics without the hash`() {
        assertEquals(listOf("衬衫", "自制成衣"), PostTopics.extract("第一件衬衫下线了。#衬衫 #自制成衣"))
    }

    @Test
    fun `a topic runs until the next hash, whitespace or the end`() {
        assertEquals(listOf("量体小技巧"), PostTopics.extract("补了侧面照。#量体小技巧"))
        assertEquals(listOf("三维试穿"), PostTopics.extract("袖子改短了#三维试穿"))
    }

    @Test
    fun `weibo style double hashes are accepted and give a clean topic`() {
        assertEquals(listOf("衬衫", "西装"), PostTopics.extract("#衬衫# 搭 #西装# 很好看"))
    }

    @Test
    fun `a lone hash is not a topic`() {
        assertEquals(emptyList<String>(), PostTopics.extract("这是第 3 件 # 了"))
        assertEquals(emptyList<String>(), PostTopics.extract("# # 衣服"))
        assertEquals(emptyList<String>(), PostTopics.extract("没有话题的文字"))
    }

    @Test
    fun `topics keep their order and repeats are dropped`() {
        assertEquals(listOf("衬衫", "西装"), PostTopics.extract("#衬衫 #西装 #衬衫"))
    }

    @Test
    fun `overlong topics are cut to the length limit`() {
        val long = "很".repeat(PostTopics.MAX_LENGTH + 10)
        assertEquals(listOf("很".repeat(PostTopics.MAX_LENGTH)), PostTopics.extract("#$long"))
    }
}
