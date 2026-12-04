package com.eth3rain.customtailoring.data.mock

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoPhotoReviewerTest {

    @Test
    fun `readable photos pass and the order follows the input`() = runTest {
        val reviewer = DemoPhotoReviewer(readable = { it != "/img/broken.jpg" }, delayMs = 0)

        val review = reviewer.review(listOf("/img/front.jpg", "/img/side.jpg"))

        assertTrue(review.passed)
        assertEquals(listOf("/img/front.jpg", "/img/side.jpg"), review.verdicts.map { it.path })
    }

    @Test
    fun `a photo that cannot be read is refused with a reason`() = runTest {
        val reviewer = DemoPhotoReviewer(readable = { it != "/img/broken.jpg" }, delayMs = 0)

        val review = reviewer.review(listOf("/img/front.jpg", "/img/broken.jpg"))

        assertFalse(review.passed)
        assertEquals(listOf("/img/broken.jpg"), review.failures.map { it.path })
        assertEquals("这张照片读不出来，请换一张", review.failures.single().reason)
    }

    @Test
    fun `the demo reviewer does not judge poses by itself`() = runTest {
        // 名字叫什么都行：演示实现不看内容，否则会让人误以为真的判断过了
        val reviewer = DemoPhotoReviewer(readable = { true }, delayMs = 0)

        assertTrue(reviewer.review(listOf("/img/cat.jpg", "/img/landscape.jpg")).passed)
    }
}
