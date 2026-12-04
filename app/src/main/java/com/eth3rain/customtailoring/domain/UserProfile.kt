package com.eth3rain.customtailoring.domain

import com.eth3rain.customtailoring.util.Formats
import kotlinx.serialization.Serializable

/** 个人资料，保存在本机。性别、身高、体重是量体前必须确认的三项。 */
@Serializable
data class UserProfile(
    val nickname: String = DEFAULT_NICKNAME,
    /** 头像的应用内路径，没有设置过时为空。 */
    val avatarPath: String? = null,
    val sex: Sex = Sex.UNSPECIFIED,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val age: Int? = null,
    val bio: String = "",
) {
    companion object {
        const val DEFAULT_NICKNAME = "本地用户"

        const val MAX_NICKNAME = 16

        const val MAX_BIO = 120
    }

    /** 界面上显示的昵称：空白时用默认名字。 */
    val displayName: String get() = nickname.trim().ifEmpty { DEFAULT_NICKNAME }

    /** 量体必须的三项是否都已填写。 */
    val hasBasics: Boolean get() = sex != Sex.UNSPECIFIED && heightCm != null && weightKg != null

    fun toHints(): MeasurementHints = MeasurementHints(
        heightCm = heightCm,
        weightKg = weightKg,
        age = age,
        sex = sex,
    )

    /** 一行摘要，例如「男 · 170 cm · 65 kg」；什么都没填时给出提示。 */
    fun summary(): String {
        val parts = buildList {
            if (sex != Sex.UNSPECIFIED) add(sex.label)
            heightCm?.let { add("${Formats.trim(it)} cm") }
            weightKg?.let { add("${Formats.trim(it)} kg") }
        }
        return if (parts.isEmpty()) "还没有填写性别、身高和体重" else parts.joinToString(" · ")
    }
}
