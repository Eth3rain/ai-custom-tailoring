package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.FlowBlock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * 解析模型回复末尾的数据块。
 *
 * 约定：回复末尾可以附一个用 ```flow 标记的围栏代码块，内容是 [FlowBlock] 的 JSON。其余文字照常显示给用户。
 * 解析从宽：不认识的字段忽略，读不出来的项按没给处理，不因为格式问题报错。
 */
object FlowBlockParser {

    class Parsed(val text: String, val block: FlowBlock?)

    /** 数据块的起始标记。流式输出时从这里开始不再显示。 */
    const val MARKER = "```flow"

    private val fenced = Regex("```flow\\s*\\n?(.*?)\\n?```", RegexOption.DOT_MATCHES_ALL)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parse(raw: String): Parsed {
        val blocks = fenced.findAll(raw).mapNotNull { decode(it.groupValues[1]) }.toList()
        val text = raw.replace(fenced, "").trim()
        // 回复里有几个块时只认最后一个
        if (blocks.isNotEmpty()) return Parsed(text, blocks.last())
        // 没有围栏、整段就是一个对象：当作数据块用，不把 JSON 原样显示给用户
        val bare = text.takeIf { it.startsWith("{") }?.let(::decode)
        return if (bare != null) Parsed("", bare) else Parsed(text, null)
    }

    /** 把数据块写回回复文本，放进对话历史时让模型记得自己给过什么数据。 */
    fun encode(block: FlowBlock, json: Json): String = "$MARKER\n${json.encodeToString(FlowBlock.serializer(), block)}\n```"

    private fun decode(body: String): FlowBlock? {
        val element = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() as? JsonObject ?: return null
        return runCatching { json.decodeFromJsonElement(FlowBlock.serializer(), element) }.getOrNull()
    }

    /**
     * 文本末尾若有几个字符可能是数据块的开头（包括完整的标记），返回这段长度；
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
