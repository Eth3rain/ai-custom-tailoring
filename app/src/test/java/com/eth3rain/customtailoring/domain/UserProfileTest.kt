package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileTest {

    @Test
    fun `summary lists sex, height and weight in that order`() {
        val profile = UserProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.5)

        assertEquals("男 · 170 cm · 65.5 kg", profile.summary())
    }

    @Test
    fun `summary leaves out whatever is not filled`() {
        assertEquals("女 · 168 cm", UserProfile(sex = Sex.FEMALE, heightCm = 168.0).summary())
        assertEquals("60 kg", UserProfile(weightKg = 60.0).summary())
    }

    @Test
    fun `summary asks for the three basics when none is filled`() {
        assertEquals("还没有填写性别、身高和体重", UserProfile(age = 20).summary())
    }

    @Test
    fun `basics count as complete only with sex, height and weight all filled`() {
        assertTrue(UserProfile(sex = Sex.FEMALE, heightCm = 160.0, weightKg = 50.0).hasBasics)
        assertFalse(UserProfile(heightCm = 160.0, weightKg = 50.0).hasBasics)
        assertFalse(UserProfile(sex = Sex.FEMALE, weightKg = 50.0).hasBasics)
        assertFalse(UserProfile(sex = Sex.FEMALE, heightCm = 160.0).hasBasics)
    }

    @Test
    fun `profile converts to the hints the measuring model receives`() {
        val profile = UserProfile(sex = Sex.MALE, heightCm = 172.0, weightKg = 68.0, age = 30)

        assertEquals(MeasurementHints(heightCm = 172.0, weightKg = 68.0, age = 30, sex = Sex.MALE), profile.toHints())
    }

    @Test
    fun `a blank nickname falls back to the default name`() {
        assertEquals("本地用户", UserProfile(nickname = "   ").displayName)
        assertEquals("阿裁", UserProfile(nickname = " 阿裁 ").displayName)
    }
}
