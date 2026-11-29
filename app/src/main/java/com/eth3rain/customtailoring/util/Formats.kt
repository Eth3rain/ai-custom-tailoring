package com.eth3rain.customtailoring.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 界面上的数值与时间格式，统一使用点号小数和中文日期。 */
object Formats {

    private const val CM = "cm"
    private const val KG = "kg"

    fun value(value: Double, unit: String, decimals: Int = 1): String =
        String.format(Locale.US, "%.${decimals}f %s", value, unit)

    fun cm(value: Double, decimals: Int = 1): String = value(value, CM, decimals)

    fun kg(value: Double, decimals: Int = 1): String = value(value, KG, decimals)

    fun percent(fraction: Double): String =
        String.format(Locale.US, "%d%%", (fraction * 100).toInt())

    /** 给输入框用的紧凑数字：整数不带小数点，否则保留一位。 */
    fun trim(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(Locale.US, "%.1f", value)

    fun dateTime(epochMs: Long): String =
        SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(epochMs))

    fun date(epochMs: Long): String =
        SimpleDateFormat("M月d日", Locale.CHINA).format(Date(epochMs))

    /** 文件大小。 */
    fun bytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB")
        var value = bytes.toDouble() / 1024
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    fun duration(ms: Long): String = when {
        ms < 1000 -> "$ms ms"
        ms < 60_000 -> String.format(Locale.US, "%.1f 秒", ms / 1000.0)
        else -> String.format(Locale.US, "%d 分 %d 秒", ms / 60_000, ms % 60_000 / 1000)
    }
}
