package com.eth3rain.customtailoring.engine.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlattenFloatsTest {

    @Test
    fun `a two dimensional array is flattened in row major order`() {
        val value = arrayOf(floatArrayOf(1f, 2f, 3f), floatArrayOf(4f, 5f, 6f))
        assertEquals(listOf(1f, 2f, 3f, 4f, 5f, 6f), flattenFloats(value))
    }

    @Test
    fun `deeper nesting and flat arrays are handled`() {
        val rank3 = arrayOf(arrayOf(floatArrayOf(1f), floatArrayOf(2f, 3f)))
        assertEquals(listOf(1f, 2f, 3f), flattenFloats(rank3))
        assertEquals(listOf(7f, 8f), flattenFloats(floatArrayOf(7f, 8f)))
        assertTrue(flattenFloats(null).isEmpty())
        assertTrue(flattenFloats("not a tensor").isEmpty())
    }
}
