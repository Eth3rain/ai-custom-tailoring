package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.domain.CloudAccountApi
import com.eth3rain.customtailoring.domain.CloudSession
import com.eth3rain.customtailoring.domain.AccountState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 账户仓库。默认是本地账户，资料和数据只保存在这台手机上；
 * 注册或登录云端账户后把会话存为 account.json，退出登录时清掉，回到本地账户。
 */
class AccountRepository(
    accountFile: File,
    json: Json,
    private val api: CloudAccountApi,
    /** 当前是不是在用演示实现（没有配置服务地址时），界面据此给出提示。 */
    private val usesDemo: suspend () -> Boolean = { false },
) {
    private val store = JsonFileStore(
        accountFile,
        CloudSession.serializer().nullable,
        json,
    ) { null }

    private val mutex = Mutex()

    private var loaded = false

    private val _state = MutableStateFlow(AccountState())

    val state: StateFlow<AccountState> = _state.asStateFlow()

    suspend fun ensureLoaded() = mutex.withLock { loadIfNeeded() }

    suspend fun usesDemo(): Boolean = usesDemo.invoke()

    /** 现在是不是云端账户。社区里只有云端账户能发帖、关注、点赞、评论。 */
    suspend fun isCloud(): Boolean {
        ensureLoaded()
        return _state.value.isCloud
    }

    suspend fun register(nickname: String, email: String, password: String): CloudSession {
        val session = api.register(nickname.trim(), email.trim(), password)
        save(session)
        return session
    }

    suspend fun login(email: String, password: String): CloudSession {
        val session = api.login(email.trim(), password)
        save(session)
        return session
    }

    /** 退出登录，回到本地账户。服务端那边的退出失败也不影响本机。 */
    suspend fun logout() {
        mutex.withLock {
            loadIfNeeded()
            val session = _state.value.session ?: return
            runCatching { api.logout(session) }
            store.write(null)
            _state.value = AccountState()
        }
    }

    private suspend fun save(session: CloudSession) {
        mutex.withLock {
            loadIfNeeded()
            store.write(session)
            _state.value = AccountState(session)
        }
    }

    private suspend fun loadIfNeeded() {
        if (loaded) return
        _state.value = AccountState(store.read())
        loaded = true
    }
}
