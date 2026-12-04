package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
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

    private fun repository() = LocalCommunityRepository(
        communityFile = file(),
        json = AppJson,
        deleteImage = { deleted.add(it) },
        demoImages = { images },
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

        val post = repository.publish(PostDraft("  我的第二件衬衫。#衬衫  ", listOf("/img/mine.jpg"), allowAsExample = true))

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
        )

        assertEquals(MAX_POST_TEXT, post.text.length)
        assertEquals(MAX_POST_IMAGES, post.imagePaths.size)
    }

    @Test
    fun `consent needs photos`() = runTest {
        val repository = repository()

        val post = repository.publish(PostDraft("没有照片的动态", allowAsExample = true))

        assertFalse(post.allowAsExample)
        assertFalse(post.isExample)
    }

    @Test
    fun `editing replaces the text, re-parses topics and can withdraw consent`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("原来说的是衬衫 #衬衫", listOf("/img/mine.jpg"), allowAsExample = true))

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
        val shared = repository.publish(PostDraft("共用一张图", listOf("/img/shared.jpg", "/img/only-mine.jpg")))
        repository.publish(PostDraft("另一条也用了这张图", listOf("/img/shared.jpg")))

        repository.delete(shared.id)

        assertNull(repository.post(shared.id))
        assertEquals(listOf("/img/only-mine.jpg"), deleted)
        assertEquals(1, repository.posts.value.count { it.authorId == CommunityUser.ME })
    }

    @Test
    fun `everything survives a restart`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("要留着的动态", listOf("/img/mine.jpg"), allowAsExample = true))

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
}
