package com.eth3rain.customtailoring.util

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** 文件内容的 SHA-256，用来判断两张照片是不是同一张。读不到文件时返回 null。 */
object FileHashes {
    private const val BUFFER_SIZE = 64 * 1024
    private const val HEX = "0123456789abcdef"

    fun sha256(file: File): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        toHex(digest.digest())
    } catch (e: IOException) {
        null
    }

    private fun toHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            append(HEX[value ushr 4])
            append(HEX[value and 0x0F])
        }
    }
}
