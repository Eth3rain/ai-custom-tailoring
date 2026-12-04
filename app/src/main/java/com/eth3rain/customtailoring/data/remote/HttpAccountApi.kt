package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.domain.AccountException
import com.eth3rain.customtailoring.domain.CloudAccountApi
import com.eth3rain.customtailoring.domain.CloudSession
import com.eth3rain.customtailoring.util.Urls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * 云端账户接口（后端按此实现即可对接，地址用的是设置里的量体服务地址）：
 *
 *  POST {base}/v1/account/register   {"nickname","email","password"} → CloudSession 的 JSON
 *  POST {base}/v1/account/login      {"email","password"}            → CloudSession 的 JSON
 *  POST {base}/v1/account/logout     请求头 Authorization: Bearer <token>，成功返回 204
 *
 * 出错时返回 4xx，正文是 {"error": "给用户看的原因"}。
 */
class HttpAccountApi(
    private val client: OkHttpClient,
    private val json: Json,
    private val baseUrl: suspend () -> String,
) : CloudAccountApi {

    override suspend fun register(nickname: String, email: String, password: String): CloudSession =
        session("account/register", buildJsonObject {
            put("nickname", nickname)
            put("email", email)
            put("password", password)
        })

    override suspend fun login(email: String, password: String): CloudSession =
        session("account/login", buildJsonObject {
            put("email", email)
            put("password", password)
        })

    override suspend fun logout(session: CloudSession) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(Urls.join(baseUrl(), "v1/account/logout"))
            .header("Authorization", "Bearer ${session.token}")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw AccountException(errorOf(response.code, response.body.string()))
        }
    }

    private suspend fun session(path: String, payload: JsonObject): CloudSession =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(Urls.join(baseUrl(), "v1/$path"))
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) throw AccountException(errorOf(response.code, text))
                runCatching { json.decodeFromString(CloudSession.serializer(), text) }
                    .getOrElse { throw IOException("服务器返回的内容无法识别") }
            }
        }

    /** 服务器给了 error 字段就用它，否则按状态码给一句通用的。 */
    private fun errorOf(code: Int, text: String): String {
        val detail = runCatching {
            json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content
        }.getOrNull()
        if (!detail.isNullOrBlank()) return detail
        return when (code) {
            409 -> "这个邮箱已经注册过了"
            401 -> "邮箱或密码不对"
            else -> "服务器返回 HTTP $code"
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
