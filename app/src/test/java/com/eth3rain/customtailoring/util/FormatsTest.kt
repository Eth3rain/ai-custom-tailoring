package com.eth3rain.customtailoring.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

class FormatsTest {

    @Test
    fun `values always use a dot as the decimal separator`() {
        assertEquals("88.5 cm", Formats.cm(88.456))
        assertEquals("170 cm", Formats.cm(170.0, 0))
        assertEquals("62.1 kg", Formats.kg(62.12))
        assertEquals("93%", Formats.percent(0.932))
    }

    @Test
    fun `bytes pick the largest unit that fits`() {
        assertEquals("512 B", Formats.bytes(512))
        assertEquals("1.5 KB", Formats.bytes(1536))
        assertEquals("2.0 MB", Formats.bytes(2L * 1024 * 1024))
        assertEquals("1.2 GB", Formats.bytes(1_288_490_188L))
    }

    @Test
    fun `duration scales from milliseconds to minutes`() {
        assertEquals("842 ms", Formats.duration(842))
        assertEquals("3.5 秒", Formats.duration(3500))
        assertEquals("1 分 5 秒", Formats.duration(65_000))
    }

    @Test
    fun `relative time picks the coarsest unit that applies`() {
        val now = 1_800_000_000_000L
        assertEquals("刚刚", Formats.relativeTime(now - 30_000, now))
        assertEquals("刚刚", Formats.relativeTime(now, now))
        // 手机时钟比服务器慢一点时不要出现负数
        assertEquals("刚刚", Formats.relativeTime(now + 5_000, now))
        assertEquals("5 分钟前", Formats.relativeTime(now - 5 * 60_000, now))
        assertEquals("3 小时前", Formats.relativeTime(now - 3 * 3_600_000, now))
    }

    @Test
    fun `relative time says yesterday only for the previous calendar day`() {
        val zone = TimeZone.getTimeZone("Asia/Shanghai")
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(zone)
        try {
            val zoneId = ZoneId.of("Asia/Shanghai")
            val now = ZonedDateTime.of(2026, 12, 4, 20, 0, 0, 0, zoneId).toInstant().toEpochMilli()
            // 今天凌晨 1 点：已经过了 19 小时，但还在今天
            assertEquals("19 小时前", Formats.relativeTime(now - 19 * 3_600_000L, now))
            // 昨天晚上 11 点
            assertEquals("昨天 23:00", Formats.relativeTime(now - 21 * 3_600_000L, now))
            // 前天
            assertEquals("12月2日", Formats.relativeTime(now - 2 * 86_400_000L, now))

            val newYear = ZonedDateTime.of(2027, 1, 2, 9, 0, 0, 0, zoneId).toInstant().toEpochMilli()
            val lastYear = ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, zoneId).toInstant().toEpochMilli()
            assertEquals("2026年12月20日", Formats.relativeTime(lastYear, newYear))
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun `dates are rendered in chinese`() {
        val zone = TimeZone.getTimeZone("Asia/Shanghai")
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(zone)
        try {
            val epoch = ZonedDateTime.of(2026, 11, 29, 15, 30, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli()
            assertEquals("2026年11月29日 15:30", Formats.dateTime(epoch))
            assertEquals("11月29日", Formats.date(epoch))
        } finally {
            TimeZone.setDefault(previous)
        }
    }
}
