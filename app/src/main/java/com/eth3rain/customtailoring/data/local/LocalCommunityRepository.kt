package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.data.mock.DemoCommunity
import com.eth3rain.customtailoring.domain.CommunityRepository
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
import com.eth3rain.customtailoring.domain.MAX_POST_TEXT
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostDraft
import com.eth3rain.customtailoring.domain.PostTopics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** 存在文件里的社区数据。 */
@Serializable
data class CommunityData(
    /** 是否已经写入过演示数据。 */
    val seeded: Boolean = false,
    val users: List<CommunityUser> = emptyList(),
    val posts: List<Post> = emptyList(),
)

/**
 * 社区数据的本机实现：全部数据存为应用私有目录下的一个 JSON 文件。
 * 后端接口给出之前，发布、修改、删除都只发生在本机。
 */
class LocalCommunityRepository(
    communityFile: File,
    json: Json,
    /** 删除不再被任何动态引用的配图文件。 */
    private val deleteImage: (String) -> Unit = {},
    /** 第一次打开时给演示动态配图：返回「图片键 → 文件路径」。画不出来就不配图。 */
    private val demoImages: suspend () -> Map<String, String> = { emptyMap() },
) : CommunityRepository {

    private val store = JsonFileStore(communityFile, CommunityData.serializer(), json) { CommunityData() }

    private val mutex = Mutex()

    private val _posts = MutableStateFlow<List<Post>>(emptyList())

    private val _users = MutableStateFlow<Map<String, CommunityUser>>(emptyMap())

    override val posts: StateFlow<List<Post>> = _posts.asStateFlow()

    override val users: StateFlow<Map<String, CommunityUser>> = _users.asStateFlow()

    override suspend fun ensureLoaded() = change { it }

    override suspend fun post(id: String): Post? {
        ensureLoaded()
        return _posts.value.firstOrNull { it.id == id }
    }

    override suspend fun publish(draft: PostDraft): Post {
        val text = draft.text.trim().take(MAX_POST_TEXT)
        val images = draft.imagePaths.take(MAX_POST_IMAGES)
        val post = Post(
            id = UUID.randomUUID().toString(),
            authorId = CommunityUser.ME,
            createdAt = System.currentTimeMillis(),
            text = text,
            imagePaths = images,
            topics = PostTopics.extract(text),
            // 没有配图的动态谈不上「用作拍摄示例」
            allowAsExample = draft.allowAsExample && images.isNotEmpty(),
        )
        change { data -> data.copy(posts = listOf(post) + data.posts) }
        return post
    }

    override suspend fun update(id: String, text: String, allowAsExample: Boolean) {
        val clean = text.trim().take(MAX_POST_TEXT)
        change { data ->
            data.copy(
                posts = data.posts.map {
                    // 只能改自己的动态；没有配图时授权没有意义
                    if (it.id == id && isMine(it)) {
                        it.copy(
                            text = clean,
                            topics = PostTopics.extract(clean),
                            allowAsExample = allowAsExample && it.imagePaths.isNotEmpty(),
                        )
                    } else {
                        it
                    }
                },
            )
        }
    }

    override suspend fun delete(id: String) {
        var removed: Post? = null
        change { data ->
            // 只能删自己的动态
            val target = data.posts.firstOrNull { it.id == id && isMine(it) } ?: return@change data
            removed = target
            data.copy(posts = data.posts - target)
        }
        val target = removed ?: return
        // 同一张图可能被别的动态引用，只删没人用的
        val stillUsed = _posts.value.flatMapTo(mutableSetOf()) { it.imagePaths }
        target.imagePaths.filter { it !in stillUsed }.forEach(deleteImage)
    }

    override suspend fun examplePosts(): List<Post> {
        ensureLoaded()
        return _posts.value.filter { it.isExample }
    }

    /**
     * 读文件、改数据、写回去，并刷新内存里的列表。
     * 每次都先确认演示数据在不在：没载入过就发布的话，不能让之后的载入把新动态覆盖掉。
     */
    private suspend fun change(transform: suspend (CommunityData) -> CommunityData) = mutex.withLock {
        val stored = store.read()
        val current = if (stored.seeded) stored else DemoCommunity.seed(demoImages())
        val next = transform(current)
        // 第一次载入也要落盘，否则每次启动都会重新画一遍演示配图
        if (next != current || !stored.seeded) store.write(next)
        _posts.value = next.posts.sortedByDescending { it.createdAt }
        _users.value = next.users.associateBy { it.id }
        Unit
    }
}
