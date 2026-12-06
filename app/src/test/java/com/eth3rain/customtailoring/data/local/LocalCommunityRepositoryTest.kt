package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
import com.eth3rain.customtailoring.domain.MAX_COMMENT_TEXT
import com.eth3rain.customtailoring.domain.MAX_POST_TEXT
import com.eth3rain.customtailoring.domain.PostDraft
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalCommunityRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** 被删掉的图片路径。 */
    private val deleted = mutableListOf<String>()

    /** 演示配图：「图片键 → 路径」。 */
    private var images = mapOf(
        "shirt_blue" to "/img/shirt_blue.jpg",
        "figure_front" to "/img/figure_front.jpg",
        "figure_side" to "/img/figure_side.jpg",
    )

    private fun file() = File(folder.root, "community.json")

    private fun repository(cloud: Boolean = true) = LocalCommunityRepository(
        communityFile = file(),
        json = AppJson,
        deleteImage = { deleted.add(it) },
        demoImages = { images },
        canInteract = { cloud },
    )

    @Test
    fun `the first launch seeds a few demo users and posts`() = runTest {
        val repository = repository()

        repository.ensureLoaded()

        assertTrue(repository.posts.value.size >= 8)
        assertTrue(repository.posts.value.first().createdAt >= repository.posts.value.last().createdAt)
        assertTrue(repository.users.value.containsKey("u_ling"))
        // 有一条演示动态带图，并且授权用作拍摄示例
        assertTrue(repository.posts.value.any { it.imagePaths == listOf("/img/shirt_blue.jpg") })
        assertTrue(repository.examplePosts().isNotEmpty())
        // 演示动态带点赞数，评论的时间都晚于对应动态
        assertTrue(repository.posts.value.any { it.likeCount > 0 })
        val comments = repository.comments.value
        assertTrue(comments.size >= 3)
        comments.forEach { comment ->
            val post = repository.post(comment.postId)
            assertNotNull(post)
            assertTrue("评论 ${comment.id} 应晚于动态", comment.createdAt >= post!!.createdAt)
        }
    }

    @Test
    fun `the demo data is written once and not repeated on the next launch`() = runTest {
        repository().ensureLoaded()

        val restarted = repository()
        restarted.ensureLoaded()

        val ids = restarted.posts.value.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains("p1"))
    }

    @Test
    fun `publishing puts my post on top with topics parsed from the text`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        val post = repository.publish(PostDraft("  我的第二件衬衫。#衬衫  ", listOf("/img/mine.jpg"), allowAsExample = true))!!

        assertEquals("我的第二件衬衫。#衬衫", post.text)
        assertEquals(listOf("衬衫"), post.topics)
        assertEquals(CommunityUser.ME, post.authorId)
        assertTrue(repository.isMine(post))
        assertTrue(post.allowAsExample)
        assertEquals(post.id, repository.posts.value.first().id)
    }

    @Test
    fun `publishing trims text and images to the limits`() = runTest {
        val repository = repository()

        val post = repository.publish(
            PostDraft(
                text = "长".repeat(MAX_POST_TEXT + 50),
                imagePaths = (1..MAX_POST_IMAGES + 3).map { "/img/$it.jpg" },
            ),
        )!!

        assertEquals(MAX_POST_TEXT, post.text.length)
        assertEquals(MAX_POST_IMAGES, post.imagePaths.size)
    }

    @Test
    fun `consent needs photos`() = runTest {
        val repository = repository()

        val post = repository.publish(PostDraft("没有照片的动态", allowAsExample = true))!!

        assertFalse(post.allowAsExample)
        assertFalse(post.isExample)
    }

    @Test
    fun `editing replaces the text, re-parses topics and can withdraw consent`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("原来说的是衬衫 #衬衫", listOf("/img/mine.jpg"), allowAsExample = true))!!

        repository.update(post.id, "后来改成了西装 #西装", allowAsExample = false)

        val edited = repository.post(post.id)
        assertEquals("后来改成了西装 #西装", edited?.text)
        assertEquals(listOf("西装"), edited?.topics)
        assertFalse(edited!!.allowAsExample)
        // 配图不变
        assertEquals(listOf("/img/mine.jpg"), edited.imagePaths)
    }

    @Test
    fun `someone else's post cannot be edited or deleted`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        repository.update("p1", "改不掉", allowAsExample = false)
        repository.delete("p1")

        assertEquals("第一件自己量的衬衫下线了。胸围放量 8 cm，肩线按量体结果收了 0.5 cm，上身很服帖。#衬衫 #自制成衣", repository.post("p1")?.text)
        assertNotNull(repository.post("p1"))
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `deleting a post removes it and deletes images nobody else uses`() = runTest {
        val repository = repository()
        val shared = repository.publish(PostDraft("共用一张图", listOf("/img/shared.jpg", "/img/only-mine.jpg")))!!
        repository.publish(PostDraft("另一条也用了这张图", listOf("/img/shared.jpg")))

        repository.delete(shared.id)

        assertNull(repository.post(shared.id))
        assertEquals(listOf("/img/only-mine.jpg"), deleted)
        assertEquals(1, repository.posts.value.count { it.authorId == CommunityUser.ME })
    }

    @Test
    fun `everything survives a restart`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("要留着的动态", listOf("/img/mine.jpg"), allowAsExample = true))!!

        val restarted = repository()
        restarted.ensureLoaded()

        assertEquals(post, restarted.post(post.id))
        assertEquals(post.id, restarted.examplePosts().first().id)
    }

    @Test
    fun `a damaged file falls back to a fresh seed instead of crashing`() = runTest {
        file().writeText("{broken")

        val repository = repository()
        repository.ensureLoaded()

        assertTrue(repository.posts.value.isNotEmpty())
    }

    @Test
    fun `without demo images the demo posts simply have no pictures`() = runTest {
        images = emptyMap()

        val repository = repository()
        repository.ensureLoaded()

        assertTrue(repository.posts.value.none { it.authorId != CommunityUser.ME && it.imagePaths.isNotEmpty() })
    }
    @Test
    fun `liking adds one and liking again takes it back`() = runTest {
        val repository = repository()
        repository.ensureLoaded()
        val before = repository.post("p1")!!.likeCount

        repository.toggleLike("p1")

        val liked = repository.post("p1")!!
        assertTrue(liked.liked)
        assertEquals(before + 1, liked.likeCount)

        repository.toggleLike("p1")

        val unliked = repository.post("p1")!!
        assertFalse(unliked.liked)
        assertEquals(before, unliked.likeCount)
    }

    @Test
    fun `the like count never drops below zero`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("没有赞的动态", listOf("/img/mine.jpg")))!!
        // 点赞、取消各一次之后再取消一次，不该出现负数
        repository.toggleLike(post.id)
        repository.toggleLike(post.id)
        assertEquals(0, repository.post(post.id)!!.likeCount)
        assertFalse(repository.post(post.id)!!.liked)
    }

    @Test
    fun `comments land on their post newest first and blank text is refused`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        val first = repository.addComment("p2", "  腰线好看  ")
        val second = repository.addComment("p2", "侧面照有用")

        assertEquals("腰线好看", first!!.text)
        assertNotNull(second)
        assertEquals(
            listOf(second!!.id, first.id),
            CommunityQueries.commentsOf(repository.comments.value, "p2").map { it.id },
        )
        assertTrue(repository.isMine(first))
        // 空白文字、不存在的动态都不能评论
        assertNull(repository.addComment("p2", "   "))
        assertNull(repository.addComment("no-such-post", "在吗"))
    }

    @Test
    fun `a comment is cut to the length limit`() = runTest {
        val repository = repository()

        val comment = repository.addComment("p3", "长".repeat(MAX_COMMENT_TEXT + 20))!!

        assertEquals(MAX_COMMENT_TEXT, comment.text.length)
    }

    @Test
    fun `only my own comments can be deleted`() = runTest {
        val repository = repository()
        repository.ensureLoaded()
        val mine = repository.addComment("p1", "我的评论")!!
        val theirs = repository.comments.value.first { it.postId == "p1" && it.authorId != CommunityUser.ME }

        repository.deleteComment(theirs.id)
        repository.deleteComment(mine.id)

        assertNotNull(repository.comments.value.firstOrNull { it.id == theirs.id })
        assertNull(repository.comments.value.firstOrNull { it.id == mine.id })
    }

    @Test
    fun `deleting a post takes its comments along`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("带评论的动态"))!!
        repository.addComment(post.id, "第一条")
        repository.addComment("p1", "别处的评论")
        val elsewhere = repository.comments.value.count { it.postId == "p1" }

        repository.delete(post.id)

        // 这条动态的评论没了，别的动态的评论（包括演示数据里的）原样保留
        assertTrue(repository.comments.value.none { it.postId == post.id })
        assertEquals(elsewhere, repository.comments.value.count { it.postId == "p1" })
    }

    @Test
    fun `following toggles and is remembered after a restart`() = runTest {
        val repository = repository()
        repository.ensureLoaded()
        val followersBefore = repository.users.value.getValue("u_mu").followers

        assertTrue(repository.toggleFollow("u_mu"))
        assertTrue("u_mu" in repository.following.value)
        // 主页上的关注者人数跟着变
        assertEquals(followersBefore + 1, repository.users.value.getValue("u_mu").followers)

        val restarted = repository()
        restarted.ensureLoaded()

        assertTrue("u_mu" in restarted.following.value)
        assertEquals(followersBefore + 1, restarted.users.value.getValue("u_mu").followers)

        assertFalse(restarted.toggleFollow("u_mu"))
        assertFalse("u_mu" in restarted.following.value)
        assertEquals(followersBefore, restarted.users.value.getValue("u_mu").followers)
    }

    @Test
    fun `I cannot follow myself`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        assertFalse(repository.toggleFollow(CommunityUser.ME))

        assertFalse(CommunityUser.ME in repository.following.value)
    }

    @Test
    fun `a local account can only browse`() = runTest {
        var cloud = false
        val repository = LocalCommunityRepository(
            communityFile = file(),
            json = AppJson,
            deleteImage = { deleted.add(it) },
            demoImages = { images },
            canInteract = { cloud },
        )
        repository.ensureLoaded()
        val posts = repository.posts.value
        val users = repository.users.value
        val comments = repository.comments.value

        assertNull(repository.publish(PostDraft("本地账户想发的动态")))
        repository.toggleLike("p1")
        repository.toggleFollow("u_mu")
        assertNull(repository.addComment("p1", "本地账户想发的评论"))
        repository.deleteComment(comments.first().id)
        repository.delete("p1")
        repository.update("p1", "改不掉", allowAsExample = true)

        // 什么都没变，也没有图片被删
        assertEquals(posts, repository.posts.value)
        assertEquals(users, repository.users.value)
        assertEquals(comments, repository.comments.value)
        assertTrue(repository.following.value.isEmpty())
        assertTrue(deleted.isEmpty())

        // 登录云端账户之后，同样的操作就生效了
        cloud = true

        assertNotNull(repository.publish(PostDraft("登录后发的动态")))
        repository.toggleLike("p1")
        assertTrue(repository.post("p1")!!.liked)
        assertTrue(repository.toggleFollow("u_mu"))
        assertNotNull(repository.addComment("p1", "登录后发的评论"))

        // 退出登录之后关注关系还在；这时问「关注了没有」如实回答，不会被取消
        cloud = false

        assertTrue(repository.toggleFollow("u_mu"))
        assertTrue("u_mu" in repository.following.value)
    }

    @Test
    fun `data saved before likes comments and following existed still opens`() = runTest {
        // 第 4 个提交写出的文件：没有点赞、评论、关注的字段，也没有关注者人数
        file().writeText(
            """{"seeded":true,"users":[{"id":"u_old","nickname":"老用户","bio":"以前存的"}],""" +
                """"posts":[{"id":"old1","authorId":"u_old","createdAt":10,"text":"旧动态 #旧话题",""" +
                """"imagePaths":[],"topics":["旧话题"],"allowAsExample":false}]}""",
        )

        val repository = repository()
        repository.ensureLoaded()

        val post = repository.post("old1")
        assertNotNull(post)
        assertEquals(0, post!!.likeCount)
        assertFalse(post.liked)
        assertEquals(0, repository.users.value.getValue("u_old").followers)
        assertEquals(emptyList<String>(), repository.following.value.toList())
        assertTrue(repository.comments.value.isEmpty())
    }
}
