package com.eth3rain.customtailoring.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileHashesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun file(name: String, content: ByteArray): File =
        folder.newFile(name).apply { writeBytes(content) }

    @Test
    fun `matches the SHA-256 of known content`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            FileHashes.sha256(file("abc.bin", "abc".toByteArray())),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            FileHashes.sha256(file("empty.bin", ByteArray(0))),
        )
    }

    @Test
    fun `two files with the same content get the same digest`() {
        // 同一张照片导入两次会存成两个文件，靠这个判断它们是一张
        val content = ByteArray(70_000) { (it * 31).toByte() }
        assertEquals(FileHashes.sha256(file("one.jpg", content)), FileHashes.sha256(file("two.jpg", content)))
    }

    @Test
    fun `different content gives a different digest`() {
        val base = ByteArray(200_000) { (it * 7).toByte() }
        val changed = base.copyOf().also { it[199_999] = (it[199_999] + 1).toByte() }
        assertNotEquals(FileHashes.sha256(file("base.jpg", base)), FileHashes.sha256(file("changed.jpg", changed)))
    }

    @Test
    fun `files larger than the read buffer are hashed completely`() {
        // 超过一次读取的量（64 KB），结尾的字节也要参与计算
        val content = ByteArray(150_000) { (it % 251).toByte() }
        val whole = FileHashes.sha256(file("big.jpg", content))
        val cut = FileHashes.sha256(file("short.jpg", content.copyOf(149_999)))
        assertEquals(64, whole!!.length)
        assertNotEquals(whole, cut)
    }

    @Test
    fun `a missing file has no digest instead of throwing`() {
        assertNull(FileHashes.sha256(File(folder.root, "no-such-file.jpg")))
    }
}
