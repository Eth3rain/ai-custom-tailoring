package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowProfileTest {

    private val flow = FlowProfile(sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

    private val user = UserProfile(nickname = "小王", sex = Sex.MALE, heightCm = 170.0, weightKg = 65.0)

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
