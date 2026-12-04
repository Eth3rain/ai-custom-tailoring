package com.eth3rain.customtailoring.domain

import kotlinx.serialization.Serializable

/** 登录云端账户后保存的会话。 */
@Serializable
data class CloudSession(
    val accountId: String,
    val nickname: String,
    val email: String,
    val token: String,
    val createdAt: Long,
)

/** 当前账户。没有会话时是本地账户。 */
data class AccountState(
    val session: CloudSession? = null,
) {
    val isCloud: Boolean get() = session != null

    val label: String get() = if (isCloud) "云端账户" else "本地账户"
}

/** 账户操作失败，message 是给用户看的原因。 */
class AccountException(message: String) : Exception(message)

/** 云端账户接口。后端还没有给出文档，请求和响应格式见 README「账户接口」。 */
interface CloudAccountApi {

    suspend fun register(nickname: String, email: String, password: String): CloudSession

    suspend fun login(email: String, password: String): CloudSession

    suspend fun logout(session: CloudSession)
}

/** 注册和登录前的输入检查。 */
object AccountInput {

    const val MIN_PASSWORD = 8

    private val emailPattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    /** 返回第一条不合要求的提示；全部合格时返回 null。 */
    fun validateRegister(nickname: String, email: String, password: String, confirm: String): String? {
        val name = nickname.trim()
        if (name.isEmpty()) return "请填写昵称"
        if (name.length > UserProfile.MAX_NICKNAME) return "昵称最多 ${UserProfile.MAX_NICKNAME} 个字"
        validateCredentials(email, password)?.let { return it }
        if (password != confirm) return "两次输入的密码不一致"
        return null
    }

    fun validateLogin(email: String, password: String): String? = validateCredentials(email, password)

    private fun validateCredentials(email: String, password: String): String? {
        if (!emailPattern.matches(email.trim())) return "邮箱格式不对"
        if (password.length < MIN_PASSWORD) return "密码至少 $MIN_PASSWORD 位"
        return null
    }
}
