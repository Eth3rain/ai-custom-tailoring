package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.AccountException
import com.eth3rain.customtailoring.domain.CloudAccountApi
import com.eth3rain.customtailoring.domain.CloudSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AccountRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** 内存里的账户服务：记下调用，不碰磁盘。 */
    private class FakeApi : CloudAccountApi {
        val sessions = mutableMapOf<String, CloudSession>()
        var logouts = 0
        var failLogout = false
        var nextId = 1

        override suspend fun register(nickname: String, email: String, password: String): CloudSession {
            val session = CloudSession("id-${nextId++}", nickname, email, "token-$email", 1L)
            sessions[email] = session
            return session
        }

        override suspend fun login(email: String, password: String): CloudSession =
            sessions[email]?.copy(token = "renewed-$email") ?: throw AccountException("邮箱或密码不对")

        override suspend fun logout(session: CloudSession) {
            if (failLogout) throw AccountException("服务器返回 HTTP 500")
            logouts++
        }
    }

    private fun file() = File(folder.root, "account.json")

    private fun repository(api: CloudAccountApi, usesDemo: suspend () -> Boolean = { false }) =
        AccountRepository(file(), AppJson, api, usesDemo)

    @Test
    fun `an account starts out local`() = runTest {
        val repository = repository(FakeApi())

        repository.ensureLoaded()

        assertFalse(repository.state.value.isCloud)
        assertEquals("本地账户", repository.state.value.label)
    }

    @Test
    fun `registering switches to the cloud account and it survives a restart`() = runTest {
        val api = FakeApi()
        val repository = repository(api)

        val session = repository.register("阿裁", " a@example.com ", "password-1")

        // 邮箱两头的空白不该进入账户
        assertEquals("a@example.com", session.email)
        assertEquals("云端账户", repository.state.value.label)
        // 新实例只认文件
        val restarted = repository(api)
        restarted.ensureLoaded()
        assertEquals("云端账户", restarted.state.value.label)
        assertEquals("阿裁", restarted.state.value.session?.nickname)
        assertEquals("token-a@example.com", restarted.state.value.session?.token)
    }

    @Test
    fun `logging in stores the new session`() = runTest {
        val api = FakeApi().apply { register("阿裁", "a@example.com", "password-1") }
        val repository = repository(api)

        repository.login("a@example.com", "password-1")

        assertEquals("renewed-a@example.com", repository.state.value.session?.token)
    }

    @Test
    fun `logging out returns to the local account and forgets the session`() = runTest {
        val api = FakeApi().apply { register("阿裁", "a@example.com", "password-1") }
        val repository = repository(api)
        repository.login("a@example.com", "password-1")

        repository.logout()

        assertFalse(repository.state.value.isCloud)
        assertEquals(1, api.logouts)
        val restarted = repository(api)
        restarted.ensureLoaded()
        assertFalse(restarted.state.value.isCloud)
    }

    @Test
    fun `a failing server does not keep the user stuck in the cloud account`() = runTest {
        val api = FakeApi().apply {
            register("阿裁", "a@example.com", "password-1")
            failLogout = true
        }
        val repository = repository(api)
        repository.login("a@example.com", "password-1")

        repository.logout()

        assertFalse(repository.state.value.isCloud)
    }

    @Test
    fun `a login failure leaves the account as it was`() = runTest {
        val repository = repository(FakeApi())

        val error = runCatching { repository.login("nobody@example.com", "password-1") }.exceptionOrNull()

        assertNotNull(error)
        assertFalse(repository.state.value.isCloud)
    }

    @Test
    fun `the repository reports whether the demo implementation is in use`() = runTest {
        assertTrue(repository(FakeApi(), usesDemo = { true }).usesDemo())
        assertFalse(repository(FakeApi(), usesDemo = { false }).usesDemo())
    }
}
