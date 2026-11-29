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
