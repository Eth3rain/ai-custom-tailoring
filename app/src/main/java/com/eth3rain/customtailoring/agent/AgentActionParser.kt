package com.eth3rain.customtailoring.agent

import com.eth3rain.customtailoring.domain.AgentAction
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject

/**
 * 解析 Agent 回复末尾的操作块。
 *
 * 约定：回复末尾可以附一个用 ```actions 标记的围栏代码块，内容是 [AgentAction] 的 JSON 数组，
 * 也可以是 {"actions": [...]} 形式的对象。其余文字照常显示给用户。
 */
object AgentActionParser {

    data class Parsed(val text: String, val actions: List<AgentAction>)

    /** 操作块的起始标记。流式输出时从这里开始不再显示。 */
    const val MARKER = "```actions"

    private val block = Regex("```actions\\s*\\n?(.*?)\\n?```", RegexOption.DOT_MATCHES_ALL)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(raw: String): Parsed {
        val actions = block.findAll(raw).flatMap { decode(it.groupValues[1]) }.toList()
        val text = raw.replace(block, "").trim()
        return Parsed(text = text, actions = actions)
    }

    private fun decode(body: String): List<AgentAction> {
        val element = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() ?: return emptyList()
        val array = when (element) {
            is JsonArray -> element
            else -> element.jsonObject["actions"] as? JsonArray ?: return emptyList()
        }
        return runCatching { json.decodeFromJsonElement(ListSerializer(AgentAction.serializer()), array) }
            .getOrDefault(emptyList())
            .filter { it.label.isNotBlank() }
    }

    /**
     * 文本末尾若有几个字符可能是操作块的开头（包括完整的标记），返回这段长度；
     * 流式输出时先不显示它们，避免代码块的起始反引号闪现。
     */
    fun trailingMarkerPrefixLength(text: CharSequence): Int {
        for (length in minOf(MARKER.length, text.length) downTo 1) {
            val tail = text.subSequence(text.length - length, text.length).toString()
            if (MARKER.startsWith(tail)) return length
        }
        return 0
    }
}
