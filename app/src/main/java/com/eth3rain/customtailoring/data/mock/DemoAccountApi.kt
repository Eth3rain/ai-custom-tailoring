package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.data.local.JsonFileStore
import com.eth3rain.customtailoring.domain.AccountException
import com.eth3rain.customtailoring.domain.CloudAccountApi
import com.eth3rain.customtailoring.domain.CloudSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * 演示用的云端账户：没有服务器，账户保存在本机的一个文件里。
 * 规则和真实服务保持一致：邮箱统一成小写，同一个邮箱不能注册两次，密码只存摘要。
 */
class DemoAccountApi(accountsFile: File, json: Json) : CloudAccountApi {

    @Serializable
    private data class Stored(
        val id: String,
        val nickname: String,
        val email: String,
        /** 密码的 SHA-256 摘要，不存明文。 */
        val secret: String,
    )

    private val store = JsonFileStore(accountsFile, ListSerializer(Stored.serializer()), json) { emptyList() }

    private val mutex = Mutex()

    override suspend fun register(nickname: String, email: String, password: String): CloudSession =
        mutex.withLock {
            val key = email.trim().lowercase()
            val accounts = store.read()
            if (accounts.any { it.email == key }) throw AccountException("这个邮箱已经注册过了")
            val stored = Stored(
                id = UUID.randomUUID().toString(),
                nickname = nickname.trim(),
                email = key,
                secret = digest(key, password),
            )
            store.write(accounts + stored)
            sessionOf(stored)
        }

    override suspend fun login(email: String, password: String): CloudSession = mutex.withLock {
        val key = email.trim().lowercase()
        // 邮箱没注册和密码不对给出同一句话，不透露哪个邮箱存在
        val stored = store.read().firstOrNull { it.email == key && it.secret == digest(key, password) }
            ?: throw AccountException("邮箱或密码不对")
        sessionOf(stored)
    }

    override suspend fun logout(session: CloudSession) = Unit

    private fun sessionOf(stored: Stored) = CloudSession(
        accountId = stored.id,
        nickname = stored.nickname,
        email = stored.email,
        token = UUID.randomUUID().toString(),
        createdAt = System.currentTimeMillis(),
    )

    private fun digest(email: String, password: String): String =
        MessageDigest.getInstance("SHA-256").digest("demo-account:$email:$password".toByteArray())
            .joinToString("") { "%02x".format(it) }
}
