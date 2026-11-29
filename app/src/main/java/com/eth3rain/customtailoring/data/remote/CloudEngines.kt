package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.MeasurementEngine
import com.eth3rain.customtailoring.domain.MeasurementHints
import com.eth3rain.customtailoring.domain.PatternEngine
import com.eth3rain.customtailoring.domain.PatternResult
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import com.eth3rain.customtailoring.domain.StageProgress
import com.eth3rain.customtailoring.engine.PatternMath
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.UUID

@Serializable
private data class CloudMeasureResponse(val measurements: BodyMeasurements? = null)

@Serializable
private data class CloudPatternRequest(
    val measurements: BodyMeasurements,
    val sex: Sex,
    val spec: PatternSpec,
)

@Serializable
private data class CloudPatternResponse(
    val sizeSpec: List<SizeSpecItem>? = null,
    val suggestedSize: String? = null,
    val notes: List<String>? = null,
    val previewImageUrl: String? = null,
    val garmentModelUrl: String? = null,
)

/** 云端量体：把照片上传到用户配置的服务器，由服务器测量后返回身体数据。 */
class CloudMeasurementEngine(
    private val api: CloudApi,
    private val baseUrl: suspend () -> String,
) : MeasurementEngine {

    override val kind = EngineKind.CLOUD

    override suspend fun measure(
        photos: List<String>,
        hints: MeasurementHints,
        onProgress: (StageProgress) -> Unit,
    ): BodyMeasurements {
        require(photos.isNotEmpty()) { "请至少提供一张照片" }

        val files = photos.map { File(it) }
        val totalBytes = files.sumOf { it.length() }.coerceAtLeast(1L)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        files.forEachIndexed { index, file ->
            body.addFormDataPart(
                "photos",
                "photo_$index.jpg",
                ProgressRequestBody(file) { sent ->
                    onProgress(StageProgress("上传照片", sent.toFloat() / totalBytes * 0.8f))
                },
            )
        }
        body.addPart(api.jsonPart("hints", api.json.encodeToString(MeasurementHints.serializer(), hints)))

        val text = api.execute(
            Request.Builder()
                .url(apiBase(baseUrl()) + "/v1/measure")
                .post(body.build())
                .build(),
        )
        onProgress(StageProgress("服务器计算中", -1f))
        return decodeMeasurements(text)
    }

    private fun decodeMeasurements(text: String): BodyMeasurements {
        val wrapped = runCatching { api.json.decodeFromString(CloudMeasureResponse.serializer(), text) }.getOrNull()
        wrapped?.measurements?.takeIf { !it.isEmpty }?.let { return it }
        val direct = runCatching { api.json.decodeFromString(BodyMeasurements.serializer(), text) }.getOrNull()
        if (direct != null && !direct.isEmpty) return direct
        throw IOException("无法识别服务器返回的量体数据格式")
    }
}

/** 云端制版：把身体数据和款式描述发到服务器，取回规格表、版型图和可选的服装模型。 */
class CloudPatternEngine(
    private val api: CloudApi,
    private val baseUrl: suspend () -> String,
    private val downloadDir: File,
) : PatternEngine {

    override val kind = EngineKind.CLOUD

    override suspend fun generate(
        measurements: BodyMeasurements,
        spec: PatternSpec,
        sex: Sex,
        onProgress: (StageProgress) -> Unit,
    ): PatternResult {
        val startedAt = System.nanoTime()
        val references = spec.referencePhotoPaths.map { File(it) }.filter { it.isFile }
        val url = apiBase(baseUrl()) + "/v1/pattern"
        val payload = api.json.encodeToString(
            CloudPatternRequest.serializer(),
            CloudPatternRequest(measurements, sex, spec),
        )

        val request = if (references.isNotEmpty()) {
            val totalBytes = references.sumOf { it.length() }.coerceAtLeast(1L)
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            references.forEachIndexed { index, file ->
                body.addFormDataPart(
                    "photos",
                    "reference_$index.jpg",
                    ProgressRequestBody(file) { sent ->
                        onProgress(StageProgress("上传参考图", sent.toFloat() / totalBytes * 0.6f))
                    },
                )
            }
            body.addPart(api.jsonPart("spec", payload))
            Request.Builder().url(url).post(body.build()).build()
        } else {
            api.postJson(url, payload)
        }

        onProgress(StageProgress("发送制版请求", 0.7f))
        val text = api.execute(request)
        onProgress(StageProgress("服务器制版中", -1f))
        val response = api.json.decodeFromString(CloudPatternResponse.serializer(), text)

        var previewPath: String? = null
        var garmentPath: String? = null
        response.previewImageUrl?.takeIf { it.isNotBlank() }?.let { imageUrl ->
            onProgress(StageProgress("下载版型图", 0.9f))
            val target = File(downloadDir, "${UUID.randomUUID()}.${extensionFor(imageUrl, "png")}")
            previewPath = api.download(imageUrl, target).path
        }
        response.garmentModelUrl?.takeIf { it.isNotBlank() }?.let { modelUrl ->
            onProgress(StageProgress("下载服装模型", 0.95f))
            val target = File(downloadDir, "${UUID.randomUUID()}.${extensionFor(modelUrl, "glb")}")
            garmentPath = api.download(modelUrl, target).path
        }

        return PatternResult(
            spec = spec,
            sizeSpec = response.sizeSpec ?: PatternMath.sizeSpec(measurements, sex, spec),
            suggestedSize = response.suggestedSize ?: PatternMath.suggestedSize(measurements, sex, spec.category),
            notes = response.notes ?: PatternMath.notes(measurements, sex, spec),
            previewImagePath = previewPath,
            garmentModelPath = garmentPath,
            engine = EngineKind.CLOUD,
            durationMs = (System.nanoTime() - startedAt) / 1_000_000,
        )
    }
}
