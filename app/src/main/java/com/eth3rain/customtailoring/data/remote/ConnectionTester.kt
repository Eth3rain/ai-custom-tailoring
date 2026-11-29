package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.util.Urls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 设置页「测试连接」用的轻量探测，只判断服务是否可达。 */
class ConnectionTester(private val client: OkHttpClient) {

    sealed interface Result {
        data class Ok(val message: String) : Result
        data class Failed(val message: String) : Result
    }

    /** 云端服务：只要服务器有应答就算可达，根路径返回 404 也正常。 */
    suspend fun testCloud(baseUrl: String): Result = probe(Urls.normalizeBase(baseUrl), auth = null, requireSuccess = false)

    /** Agent 服务：按 OpenAI 兼容约定请求 GET /models，需要 2xx。 */
    suspend fun testAgent(baseUrl: String, apiKey: String): Result =
        probe(Urls.join(baseUrl, "models"), auth = apiKey.ifBlank { null }, requireSuccess = true)

    private suspend fun probe(url: String, auth: String?, requireSuccess: Boolean): Result =
        withContext(Dispatchers.IO) {
            if (url.isBlank()) {
                return@withContext Result.Failed("请先填写服务地址")
            }
            val request = Request.Builder().url(url).get().apply {
                if (auth != null) header("Authorization", "Bearer $auth")
            }.build()
            val shortClient = client.newBuilder()
                .callTimeout(10, TimeUnit.SECONDS)
                .build()
            try {
                shortClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> Result.Ok("连接成功（HTTP ${response.code}）")
                        requireSuccess && (response.code == 401 || response.code == 403) ->
                            Result.Failed("地址可达，但 API Key 被拒绝（HTTP ${response.code}）")
                        requireSuccess -> Result.Failed("服务器返回 HTTP ${response.code}")
                        else -> Result.Ok("服务可达（HTTP ${response.code}）")
                    }
                }
            } catch (e: IOException) {
                Result.Failed("无法连接：${e.message ?: e.javaClass.simpleName}")
            }
        }
}
