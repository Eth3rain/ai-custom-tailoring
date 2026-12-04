package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoReviewTest {

    @Test
    fun `a review passes only when every photo is accepted`() {
        assertTrue(PhotoReview(listOf(PhotoVerdict("a", accepted = true), PhotoVerdict("b", accepted = true))).passed)
        assertFalse(PhotoReview(listOf(PhotoVerdict("a", accepted = true), PhotoVerdict("b", false, "不是全身照"))).passed)
    }

    @Test
    fun `a review with no verdicts does not pass`() {
        // 服务什么都没返回时不能当成通过
        assertFalse(PhotoReview(emptyList()).passed)
    }

    @Test
    fun `failures keep their reasons and get a fallback when the reason is blank`() {
        val failures = PhotoReview(
            listOf(
                PhotoVerdict("a", accepted = true),
                PhotoVerdict("b", accepted = false, reason = "不是全身照"),
                PhotoVerdict("c", accepted = false, reason = "   "),
                PhotoVerdict("d", accepted = false),
            ),
        ).failures

        assertEquals(listOf("b", "c", "d"), failures.map { it.path })
        assertEquals("不是全身照", failures[0].reason)
        assertEquals(PhotoReview.DEFAULT_REASON, failures[1].reason)
        assertEquals(PhotoReview.DEFAULT_REASON, failures[2].reason)
    }

    @Test
    fun `verdicts line up with the photos that were sent`() {
        val review = PhotoReview.of(
            paths = listOf("a", "b", "c"),
            verdicts = listOf(
                PhotoVerdict("c", accepted = true),
                PhotoVerdict("a", accepted = false, "画面里有多个人"),
            ),
        )

        assertEquals(listOf("a", "b", "c"), review.verdicts.map { it.path })
        assertEquals("画面里有多个人", review.verdicts[0].reason)
        // 没有结论的照片按不通过处理，并说明原因
        assertFalse(review.verdicts[1].accepted)
        assertEquals(PhotoReview.MISSING_REASON, review.verdicts[1].reason)
        assertTrue(review.verdicts[2].accepted)
        assertFalse(review.passed)
    }

    @Test
    fun `verdicts for photos that were not sent are dropped`() {
        val review = PhotoReview.of(paths = listOf("a"), verdicts = listOf(PhotoVerdict("a", true), PhotoVerdict("zzz", false, "无关")))

        assertEquals(listOf("a"), review.verdicts.map { it.path })
        assertTrue(review.passed)
        assertNull(review.verdicts.single().reason)
    }
}
