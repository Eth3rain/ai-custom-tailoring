package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityAccessTest {

    @Test
    fun `only a cloud account can publish follow like and comment`() {
        // 没有会话就是本地账户
        assertFalse(CommunityAccess.canInteract(AccountState()))
        assertFalse(CommunityAccess.canInteract(AccountState(session = null)))

        val session = CloudSession(accountId = "a1", nickname = "小满", email = "xiaoman@example.com", token = "t", createdAt = 1L)
        assertTrue(CommunityAccess.canInteract(AccountState(session)))
    }
}
