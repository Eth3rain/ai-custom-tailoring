package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.util.Urls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.File
import java.io.IOException

/**
 * 云端接口约定（后端按此实现即可对接）：
 *
 *  POST {base}/v1/measure
 *      multipart：photos（一到多张 jpg）+ hints（MeasurementHints 的 JSON）
 *      → {"measurements": BodyMeasurements}，或直接返回 BodyMeasurements
 *
 *  POST {base}/v1/pattern
 *      有参考图时 multipart：photos + spec（{measurements, sex, spec} 的 JSON）；
 *      没有参考图时直接发送 {measurements, sex, spec} 的 JSON
 *      → {sizeSpec, suggestedSize, notes, previewImageUrl, garmentModelUrl}，字段都可选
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

    /** 下载到本地文件，返回这个文件。 */
    suspend fun download(url: String, target: File): File = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("下载失败，服务器返回 HTTP ${response.code}")
            val body = response.body
            val tmp = File(target.parentFile, target.name + ".part")
            tmp.outputStream().use { output -> body.byteStream().copyTo(output) }
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "无法写入文件" }
        }
        target
    }

    fun postJson(url: String, body: String): Request =
        Request.Builder().url(url).post(body.toRequestBody(JSON_MEDIA_TYPE)).build()

    fun jsonPart(name: String, value: String): MultipartBody.Part =
        MultipartBody.Part.createFormData(name, "$name.json", value.toRequestBody(JSON_MEDIA_TYPE))

    private companion object {
        val JSON_MEDIA_TYPE: MediaType = "application/json; charset=utf-8".toMediaTypeOrNull()!!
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

/** 根据地址推断下载文件的扩展名。 */
internal fun extensionFor(url: String, fallback: String): String {
    val lastSegment = url.substringBefore('?').substringAfterLast('/')
    val extension = lastSegment.substringAfterLast('.', "").lowercase()
    return if (extension.length in 2..4 && extension.all { it.isLetterOrDigit() }) extension else fallback
}

/** 去掉地址末尾的 /v1，这样填不填 v1 都能拼出 /v1/... 的接口地址。 */
internal fun apiBase(baseUrl: String): String = Urls.normalizeBase(baseUrl).removeSuffix("/v1")
