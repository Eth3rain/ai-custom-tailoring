package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountInputTest {

    private val validEmail = "tailor@example.com"
    private val validPassword = "sew-1234"

    @Test
    fun `a complete registration form passes`() {
        assertNull(AccountInput.validateRegister("阿裁", validEmail, validPassword, validPassword))
    }

    @Test
    fun `registration is rejected one problem at a time`() {
        assertEquals("请填写昵称", AccountInput.validateRegister("  ", validEmail, validPassword, validPassword))
        assertEquals(
            "昵称最多 ${UserProfile.MAX_NICKNAME} 个字",
            AccountInput.validateRegister("名".repeat(UserProfile.MAX_NICKNAME + 1), validEmail, validPassword, validPassword),
        )
        assertEquals("邮箱格式不对", AccountInput.validateRegister("阿裁", "not-an-email", validPassword, validPassword))
        assertEquals("密码至少 8 位", AccountInput.validateRegister("阿裁", validEmail, "short", "short"))
        assertEquals("两次输入的密码不一致", AccountInput.validateRegister("阿裁", validEmail, validPassword, "sew-12345"))
    }

    @Test
    fun `login only needs the email and the password to be well formed`() {
        assertNull(AccountInput.validateLogin(validEmail, validPassword))
        assertEquals("邮箱格式不对", AccountInput.validateLogin("a@b", validPassword))
        assertEquals("密码至少 8 位", AccountInput.validateLogin(validEmail, ""))
    }

    @Test
    fun `an email with spaces around it is accepted`() {
        assertNull(AccountInput.validateLogin("  $validEmail  ", validPassword))
    }
}
