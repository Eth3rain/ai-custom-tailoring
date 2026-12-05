package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowProfileTest {

    private val flow = FlowProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

    private val user = UserProfile(nickname = "小王", sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0)

    @Test
    fun `a new conversation starts from what was entered for this record and takes the rest from the user profile`() {
        // 旧版本的记录没有对话，只留下量体时填的辅助信息：这里性别和体重有，身高没有
        val hints = MeasurementHints(sex = Sex.FEMALE, weightKg = 55.0, age = 28)
        val profile = UserProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0)

        val start = FlowProfile.from(hints, profile)

        assertEquals(Sex.FEMALE, start.sex)
        assertEquals(55.0, start.weightKg!!, 0.0)
        assertEquals(170.0, start.heightCm!!, 0.0)
        assertEquals(28, start.age)
        // 只是预填，还要用户在对话里确认过才算数
        assertFalse(start.confirmed)
    }

    @Test
    fun `a record without hints starts from the user profile alone`() {
        val profile = UserProfile(nickname = "小王", sex = Sex.FEMALE, heightCm = 168.0, weightKg = 55.0, age = 28)

        assertEquals(FlowProfile.from(profile), FlowProfile.from(MeasurementHints(), profile))
    }

    @Test
    fun `the basics match the profile they were saved to, nickname and avatar aside`() {
        assertTrue(flow.matchesBasics(user))
        assertTrue(flow.copy(age = 30).matchesBasics(user))
    }

    @Test
    fun `a different value, or basics that were never completed, do not match`() {
        assertFalse(flow.matchesBasics(user.copy(heightCm = 171.0)))
        assertFalse(flow.matchesBasics(user.copy(sex = Sex.FEMALE)))
        assertFalse(flow.matchesBasics(user.copy(weightKg = null)))
        assertFalse(FlowProfile(heightCm = 170.0).matchesBasics(UserProfile(heightCm = 170.0)))
    }
}
