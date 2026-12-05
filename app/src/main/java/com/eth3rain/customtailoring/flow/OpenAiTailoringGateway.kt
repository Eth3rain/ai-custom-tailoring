package com.eth3rain.customtailoring.flow

import android.util.Base64
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.TailoringGateway
import com.eth3rain.customtailoring.util.Urls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.File

/**
 * 量体制版大模型的云端实现：OpenAI 兼容的 /v1/chat/completions 接口，SSE 流式返回，多模态消息。
 * 地址用设置里的「量体服务地址」，不需要用户另外配置。协议见 README「接入真实后端」第 1 节。
 */
class OpenAiTailoringGateway(
    private val client: OkHttpClient,
    private val json: Json,
    private val settings: SettingsRepository,
) : TailoringGateway {

    override val kind = EngineKind.CLOUD

    override fun chat(request: FlowRequest): Flow<FlowEvent> = callbackFlow {
        val config: AppSettings = settings.settings.first()
        val payload = buildJsonObject {
            // 不带 model：量体制版用哪个模型由服务端决定，用户不用配置
            put("stream", true)
            put("temperature", 0.4)
            put("messages", messages(request))
        }.toString()

        val httpRequest = Request.Builder()
            .url(Urls.join(Urls.apiBase(config.cloudBaseUrl), "v1/chat/completions"))
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        // 已经收到的全部文字；从数据块标记开始的部分不显示给用户
        val received = StringBuilder()
        var emitted = 0

        fun emitVisible() {
            val cut = received.indexOf(FlowBlockParser.MARKER)
            val safe = if (cut >= 0) {
                cut
            } else {
                received.length - FlowBlockParser.trailingMarkerPrefixLength(received)
            }
            if (safe > emitted) {
                trySend(FlowEvent.Token(received.substring(emitted, safe)))
                emitted = safe
            }
        }

        fun finish() {
            val parsed = FlowBlockParser.parse(received.toString())
            emitVisible()
            parsed.block?.let { trySend(FlowEvent.Block(it)) }
            trySend(FlowEvent.Done)
            close()
        }

        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (data == "[DONE]") return
                val delta = runCatching {
                    json.parseToJsonElement(data).jsonObject["choices"]?.jsonArray?.first()?.jsonObject
                        ?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.content
                }.getOrNull()
                if (!delta.isNullOrEmpty()) {
                    received.append(delta)
                    emitVisible()
                }
            }

            override fun onClosed(eventSource: EventSource) = finish()

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (response != null && !response.isSuccessful) {
                    trySend(FlowEvent.Error("量体服务返回 HTTP ${response.code}"))
                } else {
                    trySend(FlowEvent.Error(t?.message ?: "连接量体服务失败"))
                }
                close()
            }
        }

        val source = EventSources.createFactory(client).newEventSource(httpRequest, listener)
        awaitClose { source.cancel() }
    }

    /** 组装发给模型的消息：系统提示在前，后面是对话历史和用户这一句。 */
    private suspend fun messages(request: FlowRequest): JsonArray = withContext(Dispatchers.IO) {
        buildJsonArray {
            add(message("system", text(systemPrompt(request))))
            // 量体阶段模型要看照片：照片放在对话最前面那条用户消息里
            val withPhotos = request.state.stage == FlowStage.INFO || request.state.stage == FlowStage.MEASURE
            var photosSent = false
            request.history.forEach { item ->
                when (item.role) {
                    FlowRole.USER -> {
                        val parts = buildJsonArray {
                            if (item.text.isNotBlank()) add(text(item.text))
                            if (withPhotos && !photosSent && request.photos.isNotEmpty()) {
                                photosSent = true
                                request.photos.forEach { path -> add(image(path)) }
                            }
                            item.imagePaths.forEach { path -> add(image(path)) }
                        }
                        add(message("user", parts))
                    }

                    FlowRole.ASSISTANT -> {
                        val card = item.card
                        val block = card?.let {
                            FlowBlock(
                                profile = it.profile,
                                measurements = it.measurements,
                                pattern = it.pattern?.forModel(),
                                exports = it.exports.takeIf { e -> e.isNotEmpty() },
                            )
                        }
                        val content = if (block != null) {
                            item.text + "\n\n" + FlowBlockParser.encode(block, json)
                        } else {
                            item.text
                        }
                        add(message("assistant", text(content)))
                    }

                    // 前端的提示已经通过 blocked 字段告诉模型了，不再重复
                    FlowRole.NOTICE -> Unit
                }
            }
            add(message("user", buildJsonArray {
                if (request.message.text.isNotBlank()) add(text(request.message.text))
                if (withPhotos && !photosSent && request.photos.isNotEmpty()) {
                    request.photos.forEach { path -> add(image(path)) }
                }
                request.message.imagePaths.forEach { path -> add(image(path)) }
            }))
        }
    }

    private fun systemPrompt(request: FlowRequest): String {
        val state = buildJsonObject {
            put("stage", request.state.stage.name)
            put("profile", json.encodeToJsonElement(FlowProfile.serializer(), request.state.profile))
            request.state.measurements?.let { put("measurements", json.encodeToJsonElement(BodyMeasurements.serializer(), it)) }
            request.state.pattern?.let { put("pattern", json.encodeToJsonElement(FlowPattern.serializer(), it.forModel())) }
            put("exports", JsonArray(request.state.exports.map { JsonPrimitive(it) }))
        }
        val blocked = request.blocked?.let { "\n上一轮你请求进入下一阶段，被应用拦下了，原因是：$it。请向用户说明，并继续当前阶段。\n" } ?: ""
        return """
            你是「量体成衣」应用里的量体制版助手，负责从照片量体、制版到三维试穿的整个过程。用户已经拍好照片，并通过了合规检查。
            流程分五步：资料（INFO）→ 量体（MEASURE）→ 制版（PATTERN）→ 试穿（TRYON）→ 保存（DONE）。
            各阶段要做的事：
            - 资料：看下面个人资料里的性别、身高、体重。三项都有时问用户这次是否采用、还是要改；缺哪项就请用户在对话里说明。这三项确认之前不能离开这一步。
            - 量体：结合照片和资料给出量体结果，逐项告诉用户。用户会在对话里或通过页面上的模块微调，按用户的意思更新数据。
            - 制版：定款式有三种方式。一是用户发来参考图（消息里带着图片，没有说是勾勒的）：你从图片里分析衣物数据，
              直接给出制版数据，不要再让用户填复杂的品类和要求，用户可以在对话里补充；二是用户自己勾勒的线条加文字说明
              （消息里会说「这是我勾勒的款式」）；三是直接按用户文字里的要求来。
              给出或更新制版数据时，pattern 里带上完整的 spec、sizeSpec、notes；袖型和领型写在 design 里
              （sleeveType：LONG / SHORT / SLEEVELESS，collarType：TURNDOWN / STAND / ROUND / VNECK / NONE）。
              用户在对话里改了品类、版型、袖长、领型、衣长等，都要写进 pattern（design.lengthCm 在上装是衣长，在裤装是裤长、在裙装是裙长）。
              展开图由应用按这些数据绘制。
            - 试穿：告诉用户可以三维试穿了，模型由应用按 pattern 绘制，会穿在用户的三维人体上。用户会用对话提出修改
              （例如「袖子太长，剪短一点」「换个颜色」），按意思更新 pattern 里的品类、版型、袖型、领型、衣长、袖长、松量、颜色，
              模型跟着更新；没有改动就不要说模型更新了。
            - 保存：告诉用户全部完成，可以选择格式保存。
            必须遵守的规则：
            1. 只有用户明确说「下一步」时，才能把数据块里的 stage 写成下一个阶段。用户没说时不要改 stage，并适时提醒用户「准备好后说下一步」。
            2. 不能跳步：资料没确认不能进量体，没有量体数据不能进制版，没有制版数据不能进试穿。
            3. 回复末尾可以附一个数据块，格式严格如下，字段都是可选的，有更新才写：
            ```flow
            {"stage":"MEASURE","profile":{"sex":"MALE","heightCm":170,"weightKg":65,"confirmed":true},
             "measurements":{"values":{"HEIGHT":166.6},"confidence":{"HEIGHT":0.93}},
             "pattern":{"spec":{"category":"SHIRT","fit":"REGULAR"},
                        "design":{"lengthCm":72,"sleeveLengthCm":58,"sleeveType":"LONG","collarType":"TURNDOWN"},
                        "sizeSpec":[{"name":"衣长","valueCm":72}],"notes":[]},
             "suggestions":["采用这组数据","下一步"],"exports":["json","csv","png","pdf"]}
            ```
            4. suggestions 是 2 到 4 条快捷回复，可以有一条是「下一步」。
            5. 用户可能在页面的量体数据卡上直接加减某一项。这时你会收到一条「调整量体数据：…」的消息，
               应用已经按新数值更新了数据；你只需确认，并在数据块里带上更新后的完整量体数据，不要改回旧值。
            6. 款式是照参考图、勾勒图还是文字做的（spec.source、spec.referencePhotoPaths）由应用记录，你不用写。
            回答要求：简体中文，简洁友好，每次不超过 200 字。
            当前阶段：${request.state.stage.name}
            当前状态（JSON）：$state
            $blocked
        """.trimIndent()
    }

    private fun message(role: String, content: JsonElement) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun text(value: String) = buildJsonObject {
        put("type", "text")
        put("text", value)
    }

    /** 发给模型的制版数据：款式来源（照参考图、勾勒图还是文字做的）留着，本机的图片路径模型用不上，不带出去。 */
    private fun FlowPattern.forModel(): FlowPattern = copy(spec = spec.copy(referencePhotoPaths = emptyList()))

    /** 图片按 data URL 内嵌。导入时已经压到最长边 1600px，每张几百 KB；勾勒图是应用自己存的 PNG。 */
    private fun image(path: String): JsonElement = runCatching {
        val bytes = File(path).readBytes()
        val png = path.endsWith(".png", ignoreCase = true)
        buildJsonObject {
            put("type", "image_url")
            put("image_url", buildJsonObject {
                put("url", "data:image/${if (png) "png" else "jpeg"};base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
            })
        }
    }.getOrNull() ?: text("（有一张图片读取失败）")

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
