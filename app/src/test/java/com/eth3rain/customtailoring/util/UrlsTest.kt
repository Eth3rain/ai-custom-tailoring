package com.eth3rain.customtailoring.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlsTest {

    @Test
    fun `normalizeBase trims, drops trailing slashes and keeps empty`() {
        assertEquals("", Urls.normalizeBase("   "))
        assertEquals("https://api.example.com", Urls.normalizeBase(" https://api.example.com/ "))
        assertEquals("https://api.example.com/v1", Urls.normalizeBase("https://api.example.com/v1//"))
    }

    @Test
    fun `normalizeBase adds https when the scheme is missing`() {
        assertEquals("https://10.0.2.2:8000", Urls.normalizeBase("10.0.2.2:8000"))
        assertEquals("http://10.0.2.2:8000", Urls.normalizeBase("http://10.0.2.2:8000/"))
    }

    @Test
    fun `join inserts exactly one slash`() {
        assertEquals(
            "https://api.example.com/v1/models",
            Urls.join("https://api.example.com/", "/v1/models"),
        )
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            Urls.join("https://api.example.com/v1", "chat/completions"),
        )
    }

    @Test
    fun `apiBase drops a trailing v1 so every endpoint can add its own`() {
        assertEquals("https://api.example.com", Urls.apiBase("https://api.example.com/v1/"))
        assertEquals("https://api.example.com", Urls.apiBase("https://api.example.com"))
        assertEquals("https://api.example.com/v2", Urls.apiBase("https://api.example.com/v2"))
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            Urls.join(Urls.apiBase("https://api.example.com/v1"), "v1/chat/completions"),
        )
    }

    @Test
    fun `isValidHttpUrl rejects junk`() {
        assertTrue(Urls.isValidHttpUrl("https://api.example.com"))
        assertTrue(Urls.isValidHttpUrl("api.example.com"))
        assertFalse(Urls.isValidHttpUrl("   "))
    }
}
