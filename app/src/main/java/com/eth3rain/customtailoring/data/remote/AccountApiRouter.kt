package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.AccountException
import com.eth3rain.customtailoring.domain.CloudAccountApi
import com.eth3rain.customtailoring.domain.CloudSession
import kotlinx.coroutines.flow.first

/**
 * 账户接口的路由：填写了量体服务地址就走真实接口，否则在演示模式下走演示实现。
 * 两个条件都不满足时提示去设置页填写。
 */
class AccountApiRouter(
    private val settings: SettingsRepository,
    private val cloud: CloudAccountApi,
    private val demo: CloudAccountApi,
) : CloudAccountApi {

    /** 这一次请求会不会走演示实现。 */
    suspend fun usesDemo(): Boolean {
        val current = settings.settings.first()
        return !current.cloudConfigured && current.demoMode
    }

    override suspend fun register(nickname: String, email: String, password: String): CloudSession =
        pick().register(nickname, email, password)

    override suspend fun login(email: String, password: String): CloudSession = pick().login(email, password)

    override suspend fun logout(session: CloudSession) {
        // 退出登录只在服务端清理会话：地址没配好也不该把人困在云端账户里
        runCatching { pick().logout(session) }
    }

    private suspend fun pick(): CloudAccountApi {
        val current = settings.settings.first()
        return when {
            current.cloudConfigured -> cloud
            current.demoMode -> demo
            else -> throw AccountException("还没有填写服务地址，暂时无法使用云端账户")
        }
    }
}
