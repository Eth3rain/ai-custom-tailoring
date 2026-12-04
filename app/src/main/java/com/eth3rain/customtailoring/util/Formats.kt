package com.eth3rain.customtailoring.util

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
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

    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L

    /** 社区里的相对时间：刚刚、几分钟前、几小时前、昨天 HH:mm，更早的只给日期。 */
    fun relativeTime(epochMs: Long, now: Long = System.currentTimeMillis()): String {
        val diff = now - epochMs
        if (diff < MINUTE) return "刚刚"
        // 先按日历比，再看差了多久：昨晚 11 点离现在 21 小时，也应该说「昨天」
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (day) {
            today -> if (diff < HOUR) "${diff / MINUTE} 分钟前" else "${diff / HOUR} 小时前"
            today.minusDays(1) -> "昨天 " + SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(epochMs))
            else -> if (day.year == today.year) {
                date(epochMs)
            } else {
                SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(epochMs))
            }
        }
    }

    fun duration(ms: Long): String = when {
        ms < 1000 -> "$ms ms"
        ms < 60_000 -> String.format(Locale.US, "%.1f 秒", ms / 1000.0)
        else -> String.format(Locale.US, "%d 分 %d 秒", ms / 60_000, ms % 60_000 / 1000)
    }
}
