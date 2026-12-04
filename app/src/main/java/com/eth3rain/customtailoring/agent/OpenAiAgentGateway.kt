package com.eth3rain.customtailoring.agent

import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.AgentContext
import com.eth3rain.customtailoring.domain.AgentEvent
import com.eth3rain.customtailoring.domain.AgentGateway
import com.eth3rain.customtailoring.domain.AgentRequest
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.util.Urls
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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

/**
 * 通过 OpenAI 兼容的 /chat/completions 接口接入 Agent 服务，使用 SSE 流式返回。
 * 地址、API Key 和模型名来自设置页。
 */
class OpenAiAgentGateway(
    private val client: OkHttpClient,
    private val json: Json,
    private val settings: SettingsRepository,
) : AgentGateway {

    override val kind = EngineKind.CLOUD

    override fun chat(request: AgentRequest): Flow<AgentEvent> = callbackFlow {
        val config: AppSettings = settings.settings.first()

        val messages = listOf(message("system", systemPrompt(request.context))) +
            request.history.map { message(it.role, it.content) }
        val payload = buildJsonObject {
            put("model", config.agentModel)
            put("stream", true)
            put("temperature", 0.6)
            put("messages", JsonArray(messages))
        }.toString()

        val httpRequest = Request.Builder()
            .url(Urls.join(config.agentBaseUrl, "chat/completions"))
            .header("Authorization", "Bearer ${config.agentApiKey}")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        // 已经收到的全部文字；从操作块标记开始的部分不显示给用户
        val received = StringBuilder()
        var emitted = 0

        fun emitVisible() {
            val cut = received.indexOf(AgentActionParser.MARKER)
            val safe = if (cut >= 0) {
                cut
            } else {
                received.length - AgentActionParser.trailingMarkerPrefixLength(received)
            }
            if (safe > emitted) {
                trySend(AgentEvent.Token(received.substring(emitted, safe)))
                emitted = safe
            }
        }

        fun finish() {
            val parsed = AgentActionParser.parse(received.toString())
            emitVisible()
            if (parsed.actions.isNotEmpty()) trySend(AgentEvent.Actions(parsed.actions))
            trySend(AgentEvent.Done)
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
                    trySend(AgentEvent.Error("服务器返回 HTTP ${response.code}"))
                } else {
                    trySend(AgentEvent.Error(t?.message ?: "连接失败"))
                }
                close()
            }
        }

        val source = EventSources.createFactory(client).newEventSource(httpRequest, listener)
        awaitClose { source.cancel() }
    }

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun systemPrompt(context: AgentContext): String {
        val state = json.encodeToString(AgentContext.serializer(), context)
        return """
            你是「量体成衣」Android 应用里的使用向导，帮用户学会使用这个应用，并在需要时带他们跳到对应的页面。
            底部有三个标签页：
            - 工作台（home）：开始量体、制版、试穿，查看最近的记录
            - 社区（community）：分享自己的制衣效果，看别人的作品，点赞、评论、关注；
              搜索页（search）可以按关键词找动态、话题和用户
            - 我的（me）：个人资料、我的动态，下面还有量体记录（records）和设置（settings）
            制作流程：① 拍照或选照片 ② 完成量体、制版和三维试穿 ③ 在量体记录里查看结果。
            量体和制版由云端大模型完成，用户不需要做任何配置；你自己是另一个模型，由用户在设置里配置。
            当前应用状态（JSON）：$state

            回答要求：用简体中文，简洁友好，每次不超过 150 字。
            如果用户想执行操作，或你的建议需要用户跳转页面，可以在回复的最末尾附加一个操作块，格式严格如下：
            ```actions
            [{"type":"NAVIGATE","target":"measure","label":"开始量体"}]
            ```
            type 只能取：NAVIGATE（target 为 home / community / search / me / records / settings / measure 之一）、
            CONTINUE_RECORD（target 为记录 id，留空表示最近一条）。
            label 是按钮上的文字，不超过 8 个字。最多给出 2 个操作。不需要操作时不要输出操作块。
        """.trimIndent()
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
