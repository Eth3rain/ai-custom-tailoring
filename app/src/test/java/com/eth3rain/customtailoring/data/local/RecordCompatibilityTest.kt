package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.TailoringRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 旧版本存下的记录在新版本里必须还能打开。 */
class RecordCompatibilityTest {

    @Test
    fun `an engine kind that no longer exists falls back to the default instead of failing`() {
        // 0.1.x 的制版结果可能带着 LOCAL 引擎
        val raw = """{"id":"r1","createdAt":1,"pattern":{"spec":{"source":"AI_DESIGN"},"engine":"LOCAL"}}"""

        val record = AppJson.decodeFromString(TailoringRecord.serializer(), raw)

        assertNotNull(record.pattern)
        assertEquals(EngineKind.DEMO, record.pattern?.engine)
    }

    @Test
    fun `fields added later are simply absent from an old record`() {
        val raw = """{"id":"r2","createdAt":1}"""

        val record = AppJson.decodeFromString(TailoringRecord.serializer(), raw)

        assertNull(record.measurements)
        assertNull(record.pattern)
    }
}
