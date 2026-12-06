package com.eth3rain.customtailoring.domain

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** 一条动态最多能带几张图。 */
const val MAX_POST_IMAGES = 9

/** 一条动态文字的最大长度。 */
const val MAX_POST_TEXT = 500

/** 一条评论的最大长度。 */
const val MAX_COMMENT_TEXT = 200

/** 社区里的一位用户。 */
@Serializable
data class CommunityUser(
    val id: String,
    val nickname: String,
    val bio: String = "",
    /** 关注这位用户的人数。 */
    val followers: Int = 0,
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
    /** 点赞数。 */
    val likeCount: Int = 0,
    /** 本人是否已经点过赞。 */
    val liked: Boolean = false,
) {
    val isExample: Boolean get() = allowAsExample && imagePaths.isNotEmpty()
}

/** 一条评论。 */
@Serializable
data class Comment(
    val id: String,
    val postId: String,
    val authorId: String,
    val createdAt: Long,
    val text: String,
)

/** 一张可以用作拍摄示例的社区照片。 */
data class ExamplePhoto(
    val path: String,
    val authorId: String,
    val authorName: String,
)

/** 发布动态时的内容。话题从文字里解析，不用单独传。 */
data class PostDraft(
    val text: String,
    val imagePaths: List<String> = emptyList(),
    val allowAsExample: Boolean = false,
)

/**
 * 社区操作的门槛：只有云端账户能发动态、关注别人、点赞和评论，本地账户只能浏览。
 * 仓库写入之前和界面都用这一个判断。
 */
object CommunityAccess {

    /** 按现在的账户，能不能发动态、关注、点赞、评论。 */
    fun canInteract(account: AccountState): Boolean = account.isCloud

    /** 本地账户点了这些操作时的提示。 */
    const val SIGN_IN_HINT = "本地账户只能浏览社区，注册或登录云端账户后才能发动态、关注、点赞和评论"
}

/**
 * 社区数据仓库。后端接口还没有给出，目前只有本机实现。
 * 写入类的操作（发布、修改、删除、点赞、评论、关注）只有云端账户能做，本地账户只能浏览，见 [CommunityAccess]。
 */
interface CommunityRepository {

    /** 全部动态，最新的在前。 */
    val posts: StateFlow<List<Post>>

    /** 除本人以外的用户，按 id 索引。 */
    val users: StateFlow<Map<String, CommunityUser>>

    /** 全部评论，最新的在前。 */
    val comments: StateFlow<List<Comment>>

    /** 本人关注的用户 id。 */
    val following: StateFlow<Set<String>>

    suspend fun ensureLoaded()

    suspend fun post(id: String): Post?

    /** 发布一条动态，返回发出去的那条；现在的账户不能发动态时返回 null。 */
    suspend fun publish(draft: PostDraft): Post?

    /** 修改文字和示例授权；配图发布后不能更换。话题跟着新文字重新解析。 */
    suspend fun update(id: String, text: String, allowAsExample: Boolean)

    /** 删除本人的动态，连同它的评论和不再使用的配图。 */
    suspend fun delete(id: String)

    /** 点赞或取消点赞。 */
    suspend fun toggleLike(id: String)

    /** 给一条动态发评论；动态不存在或文字为空时返回 null。 */
    suspend fun addComment(postId: String, text: String): Comment?

    /** 只能删除本人的评论。 */
    suspend fun deleteComment(id: String)

    /** 关注或取消关注，返回操作之后是否已关注。不能关注自己。 */
    suspend fun toggleFollow(userId: String): Boolean

    /** 同意用作拍摄示例的动态，最新的在前。 */
    suspend fun examplePosts(): List<Post>

    fun isMine(post: Post): Boolean = post.authorId == CommunityUser.ME

    fun isMine(comment: Comment): Boolean = comment.authorId == CommunityUser.ME
}

/** 信息流的筛选和搜索规则，都是纯函数，界面按需组合。 */
object CommunityQueries {

    /** 「关注」栏目：只看关注的人发的动态。 */
    fun following(posts: List<Post>, following: Set<String>): List<Post> =
        posts.filter { it.authorId in following }

    fun byAuthor(posts: List<Post>, userId: String): List<Post> =
        posts.filter { it.authorId == userId }

    fun commentsOf(comments: List<Comment>, postId: String): List<Comment> =
        comments.filter { it.postId == postId }

    fun inTopic(posts: List<Post>, topic: String): List<Post> =
        posts.filter { topic in it.topics }

    /** 热门话题：按动态数量从多到少，数量相同的先出现的在前。 */
    fun hotTopics(posts: List<Post>, limit: Int = 8): List<String> = buildList {
        posts.forEach { post -> post.topics.forEach { if (it !in this) add(it) } }
    }.sortedByDescending { topic -> posts.count { topic in it.topics } }
        .take(limit.coerceAtLeast(0))

    /** 搜索词：去掉首尾空白和开头的 #（全角的 ＃ 也算），不区分大小写。 */
    fun normalizeQuery(raw: String): String = raw.trim().trimStart('#', '＃').lowercase()

    /** 文字、话题或作者昵称里带搜索词的动态；搜索词以 # 开头时只按话题找。搜索词为空时返回空列表。 */
    fun search(posts: List<Post>, users: Map<String, CommunityUser>, rawQuery: String): List<Post> {
        val query = normalizeQuery(rawQuery)
        if (query.isEmpty()) return emptyList()
        val byTopic = posts.filter { post -> post.topics.any { it.lowercase().contains(query) } }
        val leading = rawQuery.trimStart().firstOrNull()
        if (leading != null && PostTopics.isHash(leading)) return byTopic
        return posts.filter { post ->
            post.text.lowercase().contains(query) ||
                post in byTopic ||
                users[post.authorId]?.nickname?.lowercase()?.contains(query) == true
        }
    }

    /** 昵称里带搜索词的用户。 */
    fun matchUsers(users: Collection<CommunityUser>, rawQuery: String): List<CommunityUser> {
        val query = normalizeQuery(rawQuery)
        if (query.isEmpty()) return emptyList()
        return users.filter { it.nickname.lowercase().contains(query) }
    }

    /** 带搜索词的话题，按热门程度排序。 */
    fun matchTopics(posts: List<Post>, rawQuery: String): List<String> {
        val query = normalizeQuery(rawQuery)
        if (query.isEmpty()) return emptyList()
        return hotTopics(posts, Int.MAX_VALUE).filter { it.lowercase().contains(query) }
    }

    /**
     * 拍摄示例：作者勾选了「同意用作拍摄示例」的动态里的照片，每张一条，沿用传入的先后顺序。
     * 没有配图或没有同意的动态不算。
     */
    fun examplePhotos(posts: List<Post>, users: Map<String, CommunityUser>): List<ExamplePhoto> =
        posts.filter { it.isExample }.flatMap { post ->
            val name = if (post.authorId == CommunityUser.ME) "我" else users[post.authorId]?.nickname ?: "用户"
            post.imagePaths.map { path -> ExamplePhoto(path = path, authorId = post.authorId, authorName = name) }
        }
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

    /** 话题的井号。中文输入法在中文状态下打出来的常常是全角的「＃」，两种都认。 */
    private const val HASH = "#＃"

    private val bracketed = Regex("[$HASH]([^$HASH\\s]+)[$HASH]")
    private val bare = Regex("[$HASH]([^$HASH\\s]+)")

    fun extract(text: String): List<String> = buildList {
        var rest = text
        bracketed.findAll(rest).forEach { add(it.groupValues[1]) }
        rest = rest.replace(bracketed, " ")
        bare.findAll(rest).forEach { add(it.groupValues[1]) }
    }.map { it.trim().take(MAX_LENGTH) }
        .filter { it.isNotEmpty() }
        .distinct()

    /** 井号本身：半角或全角都算。 */
    fun isHash(char: Char): Boolean = char in HASH
}
