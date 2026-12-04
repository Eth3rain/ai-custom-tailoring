package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.di.AppJson
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DemoAccountApiTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun file() = File(folder.root, "demo-accounts.json")

    private fun api() = DemoAccountApi(file(), AppJson)

    @Test
    fun `an account registered here can log in again, also from a fresh instance`() = runTest {
        api().register("阿裁", "a@example.com", "password-1")

        val session = api().login("a@example.com", "password-1")

        assertEquals("阿裁", session.nickname)
        assertEquals("a@example.com", session.email)
        assertFalse(session.token.isBlank())
    }

    @Test
    fun `an email can only be registered once, regardless of letter case`() = runTest {
        api().register("阿裁", "Tailor@Example.com", "password-1")

        val error = runCatching { api().register("另一个人", "tailor@example.com", "password-2") }.exceptionOrNull()

        assertEquals("这个邮箱已经注册过了", error?.message)
    }

    @Test
    fun `the email is case-insensitive when logging in too`() = runTest {
        api().register("阿裁", "Tailor@Example.com", "password-1")

        assertEquals("阿裁", api().login("TAILOR@example.com", "password-1").nickname)
    }

    @Test
    fun `a wrong password and an unknown email give the same message`() = runTest {
        api().register("阿裁", "a@example.com", "password-1")

        val wrongPassword = runCatching { api().login("a@example.com", "password-2") }.exceptionOrNull()
        val unknownEmail = runCatching { api().login("b@example.com", "password-1") }.exceptionOrNull()

        assertEquals("邮箱或密码不对", wrongPassword?.message)
        assertEquals("邮箱或密码不对", unknownEmail?.message)
    }

    @Test
    fun `each login gets its own token and the password is never written to disk in plain text`() = runTest {
        val api = api()
        val first = api.register("阿裁", "a@example.com", "password-1")
        val second = api.login("a@example.com", "password-1")

        assertNotEquals(first.token, second.token)
        assertFalse(file().readText().contains("password-1"))
    }
}
