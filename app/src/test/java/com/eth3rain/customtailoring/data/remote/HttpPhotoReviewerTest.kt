package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.di.AppJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpPhotoReviewerTest {

    private val paths = listOf("/img/a.jpg", "/img/b.jpg", "/img/c.jpg")

    @Test
    fun `every photo accepted`() {
        val review = parsePhotoReview(
            paths,
            """{"results":[{"index":0,"accepted":true,"reason":null},
                          {"index":1,"accepted":true,"reason":null},
                          {"index":2,"accepted":true,"reason":null}]}""",
            AppJson,
        )

        assertTrue(review.passed)
        assertTrue(review.verdicts.all { it.reason == null })
    }

    @Test
    fun `a refused photo keeps the reason the server wrote`() {
        val review = parsePhotoReview(
            paths,
            """{"results":[{"index":0,"accepted":true},
                          {"index":1,"accepted":false,"reason":"不是全身照，脚被裁掉了"},
                          {"index":2,"accepted":false}]}""",
            AppJson,
        )

        assertFalse(review.passed)
        assertEquals(listOf("/img/b.jpg", "/img/c.jpg"), review.failures.map { it.path })
        assertEquals("不是全身照，脚被裁掉了", review.failures[0].reason)
        // 服务器没写原因时用统一的说法
        assertEquals("不符合拍摄要求", review.failures[1].reason)
    }

    @Test
    fun `results without an index are matched by their position`() {
        val review = parsePhotoReview(
            paths,
            """{"results":[{"accepted":false,"reason":"画面里是风景"},{"accepted":true}]}""",
            AppJson,
        )

        // 第一项对应第一张，第二项对应第二张；第三张没有结论，按不通过处理
        assertEquals(listOf("/img/a.jpg", "/img/c.jpg"), review.failures.map { it.path })
        assertEquals("画面里是风景", review.failures[0].reason)
        assertEquals("没有得到这张照片的检查结果", review.failures[1].reason)
    }

    @Test
    fun `unknown fields and out-of-range indexes do not break parsing`() {
        val review = parsePhotoReview(
            paths,
            """{"model":"photo-check-1","results":[
                 {"index":0,"accepted":true,"score":0.97},
                 {"index":9,"accepted":true},
                 {"index":1,"accepted":true}]}""",
            AppJson,
        )

        assertNull(review.verdicts[0].reason)
        assertTrue(review.verdicts[0].accepted)
        assertTrue(review.verdicts[1].accepted)
        assertFalse(review.passed)
    }

    @Test
    fun `an empty result list refuses everything instead of letting it through`() {
        val review = parsePhotoReview(paths, """{"results":[]}""", AppJson)

        assertFalse(review.passed)
        assertEquals(3, review.failures.size)
    }
}
