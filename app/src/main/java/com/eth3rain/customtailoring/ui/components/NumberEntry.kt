package com.eth3rain.customtailoring.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.eth3rain.customtailoring.util.Formats

/**
 * 数值输入框里的文字和数值。
 *
 * 聚焦期间以用户输入的文字为准：输入「170.」时数值已经是 170，但不能拿它回填，
 * 否则小数点会被冲掉、再输入 5 就成了 1705。失焦后才跟随外部的值。
 */
class NumberEntry(initial: Double?) {

    private var latest: Double? = initial

    var text: String by mutableStateOf(initial?.let(Formats::trim) ?: "")
        private set

    var focused: Boolean by mutableStateOf(false)
        private set

    /** 用户输入了一个字符。返回这次输入对应的数值；空或不合要求时为 null。 */
    fun typed(raw: String, integerOnly: Boolean = false): Double? {
        text = raw
        val parsed = normalize(raw).toDoubleOrNull()
        return if (integerOnly) parsed?.toInt()?.toDouble() else parsed
    }

    fun focusChanged(isFocused: Boolean) {
        focused = isFocused
        // 失焦时按数值重新显示：输入到一半的「17a」不会一直留在框里
        if (!isFocused) text = display(latest)
    }

    /** 外部的数值变了（例如其他地方改了资料）。 */
    fun external(value: Double?) {
        latest = value
        if (!focused) text = display(value)
    }

    private fun display(value: Double?): String = value?.let(Formats::trim) ?: ""

    /** 统一小数点：输入法可能给出全角的「．」，或把点号转成中文的句号、逗号。 */
    private fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.trim()) sb.append(if (ch in DOT_LIKE) '.' else ch)
        return sb.toString()
    }

    private companion object {
        const val DOT_LIKE = "。，,．"
    }
}
