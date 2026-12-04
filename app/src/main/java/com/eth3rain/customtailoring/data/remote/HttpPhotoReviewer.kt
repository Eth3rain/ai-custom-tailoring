package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.domain.PhotoReview
import com.eth3rain.customtailoring.domain.PhotoReviewException
import com.eth3rain.customtailoring.domain.PhotoReviewer
import com.eth3rain.customtailoring.domain.PhotoVerdict
import com.eth3rain.customtailoring.util.Urls
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MultipartBody
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * 照片合规检查的云端接口（后端按此实现即可对接，地址用的是设置里的量体服务地址）：
 *
 *  POST {base}/v1/photos/review
 *      multipart：photos（一到多张 jpg，顺序和提交的一致）
 *      → {"results":[{"index":0,"accepted":true,"reason":null}, ...]}
 *
 * results 里每一项对应一张照片：index 是照片的序号（从 0 开始），accepted 是不是合格的全身人体照，
 * reason 是不通过的原因，写成给用户看的中文。没有返回结论的照片按不通过处理。
 */
class HttpPhotoReviewer(
    private val api: CloudApi,
    private val baseUrl: suspend () -> String,
) : PhotoReviewer {

    override suspend fun review(paths: List<String>): PhotoReview {
        require(paths.isNotEmpty()) { "请至少提供一张照片" }

        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        paths.forEachIndexed { index, path ->
            body.addFormDataPart("photos", "photo_$index.jpg", ProgressRequestBody(File(path)) { })
        }
        val text = try {
            api.execute(
                Request.Builder()
                    .url(Urls.join(Urls.apiBase(baseUrl()), "v1/photos/review"))
                    .post(body.build())
                    .build(),
            )
        } catch (e: IOException) {
            throw PhotoReviewException("照片检查服务没有响应，请稍后重试")
        }
        return try {
            parsePhotoReview(paths, text, api.json)
        } catch (e: SerializationException) {
            throw PhotoReviewException("照片检查服务返回的内容无法识别")
        }
    }
}

@Serializable
private data class CloudReviewItem(
    val index: Int? = null,
    val accepted: Boolean? = null,
    val reason: String? = null,
)

@Serializable
private data class CloudReviewResponse(val results: List<CloudReviewItem> = emptyList())

/** 把接口返回的 JSON 换成逐张的结论。序号越界的项丢掉，没有写序号的项按出现顺序算。 */
internal fun parsePhotoReview(paths: List<String>, text: String, json: Json): PhotoReview {
    val response = json.decodeFromString(CloudReviewResponse.serializer(), text)
    val verdicts = response.results.mapIndexedNotNull { position, item ->
        val path = paths.getOrNull(item.index ?: position) ?: return@mapIndexedNotNull null
        PhotoVerdict(path = path, accepted = item.accepted == true, reason = item.reason)
    }
    return PhotoReview.of(paths, verdicts)
}
