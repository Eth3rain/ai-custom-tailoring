package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoDeduperTest {

    private fun candidate(path: String, digest: String) = PhotoDeduper.Candidate(path = path, digest = digest)

    @Test
    fun `every photo is new when the record is empty`() {
        val result = PhotoDeduper.pickNew(
            existingDigests = emptyList(),
            candidates = listOf(candidate("a.jpg", "A"), candidate("b.jpg", "B")),
        )
        assertEquals(listOf("a.jpg", "b.jpg"), result.added)
        assertTrue(result.duplicates.isEmpty())
    }

    @Test
    fun `a photo already in the record is skipped`() {
        // 这是用户报的 bug：第 2 步里可以把同一张照片加好几次
        val result = PhotoDeduper.pickNew(
            existingDigests = listOf("A"),
            candidates = listOf(candidate("copy-of-a.jpg", "A")),
        )
        assertTrue(result.added.isEmpty())
        assertEquals(listOf("copy-of-a.jpg"), result.duplicates)
    }

    @Test
    fun `only the duplicates are skipped when the batch has both`() {
        val result = PhotoDeduper.pickNew(
            existingDigests = listOf("A", "B"),
            candidates = listOf(candidate("new1.jpg", "C"), candidate("copy-of-a.jpg", "A"), candidate("new2.jpg", "D")),
        )
        assertEquals(listOf("new1.jpg", "new2.jpg"), result.added)
        assertEquals(listOf("copy-of-a.jpg"), result.duplicates)
    }

    @Test
    fun `photos repeated inside the same batch keep only the first`() {
        // 系统相册一般不会让同一张选两次，这里保证规则本身是闭合的
        val result = PhotoDeduper.pickNew(
            existingDigests = emptyList(),
            candidates = listOf(candidate("first.jpg", "A"), candidate("second.jpg", "A"), candidate("third.jpg", "A")),
        )
        assertEquals(listOf("first.jpg"), result.added)
        assertEquals(listOf("second.jpg", "third.jpg"), result.duplicates)
    }

    @Test
    fun `the caller's digest list is left untouched`() {
        val existing = mutableListOf("A")
        PhotoDeduper.pickNew(existingDigests = existing, candidates = listOf(candidate("b.jpg", "B")))
        assertEquals(listOf("A"), existing)
    }
}
