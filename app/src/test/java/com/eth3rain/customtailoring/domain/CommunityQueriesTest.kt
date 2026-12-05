package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CommunityQueriesTest {

    private val users = listOf(
        CommunityUser("u_a", "裁缝阿玲", "十年裁缝"),
        CommunityUser("u_b", "木木成衣"),
    ).associateBy { it.id }

    private fun post(id: String, author: String, text: String, topics: List<String> = PostTopics.extract(text)) =
        Post(id = id, authorId = author, createdAt = id.hashCode().toLong(), text = text, topics = topics)

    private val posts = listOf(
        post("p1", "u_a", "衬衫下线了 #衬衫 #自制成衣"),
        post("p2", "u_b", "大衣试穿 #大衣 #自制成衣"),
        post("p3", "u_a", "裤装打版 #裤装"),
        post("m1", CommunityUser.ME, "我的第一件衬衫 #衬衫"),
    )

    private val comments = listOf(
        Comment("c1", "p1", "u_b", 3, "好看"),
        Comment("c2", "p1", CommunityUser.ME, 4, "谢谢"),
        Comment("c3", "p2", "u_a", 5, "袖子长了"),
    )

    @Test
    fun `the following feed only shows posts from people I follow`() {
        val shown = CommunityQueries.following(posts, setOf("u_a"))

        assertEquals(listOf("p1", "p3"), shown.map { it.id })
    }

    @Test
    fun `nobody followed means an empty following feed`() {
        assertEquals(emptyList<Post>(), CommunityQueries.following(posts, emptySet()))
    }

    @Test
    fun `a user page lists that author's posts in feed order`() {
        assertEquals(listOf("p1", "p3"), CommunityQueries.byAuthor(posts, "u_a").map { it.id })
        assertEquals(listOf("m1"), CommunityQueries.byAuthor(posts, CommunityUser.ME).map { it.id })
        assertEquals(emptyList<Post>(), CommunityQueries.byAuthor(posts, "nobody"))
    }

    @Test
    fun `comments are picked per post`() {
        assertEquals(listOf("c1", "c2"), CommunityQueries.commentsOf(comments, "p1").map { it.id })
        assertEquals(emptyList<Comment>(), CommunityQueries.commentsOf(comments, "p3"))
    }

    @Test
    fun `a topic page shows every post carrying that topic`() {
        assertEquals(listOf("p1", "m1"), CommunityQueries.inTopic(posts, "衬衫").map { it.id })
        assertEquals(listOf("p1", "p2"), CommunityQueries.inTopic(posts, "自制成衣").map { it.id })
        assertEquals(emptyList<Post>(), CommunityQueries.inTopic(posts, "没有的话题"))
    }

    @Test
    fun `hot topics are ordered by post count and ties keep their first appearance`() {
        // 衬衫 2 条；自制成衣、大衣、裤装各 1 条，按第一次出现的顺序
        assertEquals(listOf("衬衫", "自制成衣", "大衣", "裤装"), CommunityQueries.hotTopics(posts))
    }

    @Test
    fun `hot topics can be limited and never go negative`() {
        assertEquals(listOf("衬衫", "自制成衣"), CommunityQueries.hotTopics(posts, limit = 2))
        assertEquals(emptyList<String>(), CommunityQueries.hotTopics(posts, limit = -1))
    }

    @Test
    fun `the query ignores surrounding spaces a leading hash and letter case`() {
        assertEquals("衬衫", CommunityQueries.normalizeQuery("  #衬衫 "))
        assertEquals("shirt", CommunityQueries.normalizeQuery("Shirt"))
        assertEquals("", CommunityQueries.normalizeQuery("   "))
        assertEquals("", CommunityQueries.normalizeQuery("##"))
    }

    @Test
    fun `search matches the text a topic or the author's nickname`() {
        val byText = CommunityQueries.search(posts, users, "下线")
        val byTopic = CommunityQueries.search(posts, users, "#大衣")
        val byAuthor = CommunityQueries.search(posts, users, "木木")

        assertEquals(listOf("p1"), byText.map { it.id })
        assertEquals(listOf("p2"), byTopic.map { it.id })
        assertEquals(listOf("p2"), byAuthor.map { it.id })
    }

    @Test
    fun `search is case-insensitive and a partial topic counts`() {
        assertEquals(listOf("p1", "m1"), CommunityQueries.search(posts, users, "衬衫").map { it.id })
        assertEquals(emptyList<Post>(), CommunityQueries.search(posts, users, "不存在的词"))
    }

    @Test
    fun `a blank query matches nothing`() {
        assertEquals(emptyList<Post>(), CommunityQueries.search(posts, users, ""))
        assertEquals(emptyList<Post>(), CommunityQueries.search(posts, users, "  "))
        assertEquals(emptyList<Post>(), CommunityQueries.search(posts, users, "#"))
    }

    @Test
    fun `a query starting with a hash only looks at topics`() {
        // 这条动态的文字里有「衬衫」，但没有加话题
        val all = posts + post("p9", "u_b", "买了衬衫布料", topics = emptyList())

        assertEquals(listOf("p1", "m1", "p9"), CommunityQueries.search(all, users, "衬衫").map { it.id })
        assertEquals(listOf("p1", "m1"), CommunityQueries.search(all, users, "#衬衫").map { it.id })
        // 带 # 时也不找昵称
        assertEquals(emptyList<Post>(), CommunityQueries.search(all, users, "#木木"))
    }

    @Test
    fun `a full-width hash typed on a chinese keyboard works the same way`() {
        val all = posts + post("p9", "u_b", "买了衬衫布料", topics = emptyList())

        assertEquals("衬衫", CommunityQueries.normalizeQuery(" ＃衬衫 "))
        assertEquals(listOf("p1", "m1"), CommunityQueries.search(all, users, "＃衬衫").map { it.id })
        assertEquals(emptyList<Post>(), CommunityQueries.search(all, users, "＃木木"))
    }

    @Test
    fun `users are found by a part of their nickname`() {
        assertEquals(listOf("u_a"), CommunityQueries.matchUsers(users.values, "裁缝").map { it.id })
        assertEquals(listOf("u_b"), CommunityQueries.matchUsers(users.values, "成衣").map { it.id })
        assertEquals(emptyList<CommunityUser>(), CommunityQueries.matchUsers(users.values, ""))
    }

    @Test
    fun `shooting examples come only from posts whose author consented`() {
        val withConsent = post("p1", "u_a", "我的正面和侧面 #量体拍照", topics = listOf("量体拍照"))
            .copy(imagePaths = listOf("/img/front.jpg", "/img/side.jpg"), allowAsExample = true)
        // 勾了同意但没有配图，不算
        val noImages = post("p2", "u_b", "只有文字").copy(allowAsExample = true)
        // 有配图但没有勾同意，不算
        val noConsent = post("p3", "u_b", "不想被当示例").copy(imagePaths = listOf("/img/private.jpg"))
        val mine = post("m1", CommunityUser.ME, "我的投稿").copy(imagePaths = listOf("/img/mine.jpg"), allowAsExample = true)

        val photos = CommunityQueries.examplePhotos(listOf(withConsent, noImages, noConsent, mine), users)

        assertEquals(
            listOf("/img/front.jpg", "/img/side.jpg", "/img/mine.jpg"),
            photos.map { it.path },
        )
        assertEquals("裁缝阿玲", photos[0].authorName)
        assertEquals("u_a", photos[0].authorId)
        assertEquals(CommunityUser.ME, photos[2].authorId)
    }

    @Test
    fun `an unknown example author gets a placeholder name`() {
        val post = post("p1", "u_gone", "已经不存在的用户").copy(imagePaths = listOf("/img/a.jpg"), allowAsExample = true)

        assertEquals("用户", CommunityQueries.examplePhotos(listOf(post), users).single().authorName)
    }

    @Test
    fun `without consented posts there are no shooting examples`() {
        assertEquals(emptyList<ExamplePhoto>(), CommunityQueries.examplePhotos(posts, users))
    }

    @Test
    fun `matching topics are suggested hottest first`() {
        assertEquals(listOf("衬衫"), CommunityQueries.matchTopics(posts, "衬"))
        assertEquals(listOf("自制成衣"), CommunityQueries.matchTopics(posts, "#自制"))
        assertEquals(emptyList<String>(), CommunityQueries.matchTopics(posts, " "))
    }
}
