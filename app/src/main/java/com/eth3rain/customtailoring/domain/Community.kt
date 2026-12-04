package com.eth3rain.customtailoring.domain

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** 一条动态最多能带几张图。 */
const val MAX_POST_IMAGES = 9

/** 一条动态文字的最大长度。 */
const val MAX_POST_TEXT = 500

/** 社区里的一位用户。 */
@Serializable
data class CommunityUser(
    val id: String,
    val nickname: String,
    val bio: String = "",
) {
    companion object {
        /** 这台手机上的用户在社区里的固定身份，不随本地 / 云端账户变化。 */
        const val ME = "me"
    }
}

/** 一条社区动态。 */
@Serializable
data class Post(
    val id: String,
    val authorId: String,
    val createdAt: Long,
    val text: String,
    /** 配图的应用内路径，最多 [MAX_POST_IMAGES] 张。 */
    val imagePaths: List<String> = emptyList(),
    /** 话题，不带 #，由文字里解析出来。 */
    val topics: List<String> = emptyList(),
    /** 作者同意把这条动态的照片用作拍摄示例。 */
    val allowAsExample: Boolean = false,
) {
    val isExample: Boolean get() = allowAsExample && imagePaths.isNotEmpty()
}

/** 发布动态时的内容。话题从文字里解析，不用单独传。 */
data class PostDraft(
    val text: String,
    val imagePaths: List<String> = emptyList(),
    val allowAsExample: Boolean = false,
)

/** 社区数据仓库。后端接口还没有给出，目前只有本机实现。 */
interface CommunityRepository {

    /** 全部动态，最新的在前。 */
    val posts: StateFlow<List<Post>>

    /** 除本人以外的用户，按 id 索引。 */
    val users: StateFlow<Map<String, CommunityUser>>

    suspend fun ensureLoaded()

    suspend fun post(id: String): Post?

    suspend fun publish(draft: PostDraft): Post

    /** 修改文字和示例授权；配图发布后不能更换。话题跟着新文字重新解析。 */
    suspend fun update(id: String, text: String, allowAsExample: Boolean)

    suspend fun delete(id: String)

    /** 同意用作拍摄示例的动态，最新的在前。 */
    suspend fun examplePosts(): List<Post>

    fun isMine(post: Post): Boolean = post.authorId == CommunityUser.ME
}

/** 示例授权条款的占位文案，正式上线前需要项目方过目。 */
const val EXAMPLE_CONSENT_TITLE = "拍摄示例使用授权"

const val EXAMPLE_CONSENT_TEXT =
    "我同意把这条动态里的照片用作本应用的拍摄示例，展示给其他用户，帮助他们拍出合格的量体照片。" +
        "撤回同意后，可以在「我的动态」里删除这条动态。"

/**
 * 从动态文字里解析话题：`#话题` 到下一个 #、空白或结尾为止；也支持微博式的 `#话题#`。
 * 结果去掉 #，去掉首尾空白，去重并保持出现顺序。
 */
object PostTopics {

    const val MAX_LENGTH = 20

    private val bracketed = Regex("#([^#\\s]+)#")
    private val bare = Regex("#([^#\\s]+)")

    fun extract(text: String): List<String> = buildList {
        var rest = text
        bracketed.findAll(rest).forEach { add(it.groupValues[1]) }
        rest = rest.replace(bracketed, " ")
        bare.findAll(rest).forEach { add(it.groupValues[1]) }
    }.map { it.trim().take(MAX_LENGTH) }
        .filter { it.isNotEmpty() }
        .distinct()
}
