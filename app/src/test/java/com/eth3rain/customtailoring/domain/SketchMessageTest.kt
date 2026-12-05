package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** 勾勒完成时替用户发给大模型的那句话。 */
class SketchMessageTest {

    @Test
    fun `the message says it is a sketch and carries the category and the wishes`() {
        assertEquals("这是我勾勒的款式，就按这个样子来", sketchMessage(null, "  "))
        assertEquals("这是我勾勒的款式，品类是裤装", sketchMessage(GarmentCategory.TROUSER, ""))
        assertEquals("这是我勾勒的款式，品类是衬衫，宽松一点、短袖", sketchMessage(GarmentCategory.SHIRT, " 宽松一点、短袖 "))
        assertEquals("这是我勾勒的款式，短袖", sketchMessage(null, "短袖"))
    }
}
