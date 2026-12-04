package com.eth3rain.customtailoring.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.File
import java.io.IOException

/**
 * 调用云端接口的公共部分：发出请求，不成功时抛出带状态码的异常。
 * 各个接口的约定分别写在实现类的注释里（照片检查见 [HttpPhotoReviewer]，账户见 [HttpAccountApi]）。
 */
class CloudApi(
    private val client: OkHttpClient,
    val json: Json,
) {
    suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) {
                val detail = text.take(120).let { if (it.isBlank()) "" else "：$it" }
                throw IOException("服务器返回 HTTP ${response.code}$detail")
            }
            text
        }
    }
}

/** 上传文件时回报已发送的字节数，用于显示上传进度。 */
internal class ProgressRequestBody(
    private val file: File,
    private val onSent: (Long) -> Unit,
) : RequestBody() {

    override fun contentType(): MediaType = "image/jpeg".toMediaTypeOrNull()!!

    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var sent = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                sink.write(buffer, 0, read)
                sent += read
                onSent(sent)
            }
        }
    }
}
