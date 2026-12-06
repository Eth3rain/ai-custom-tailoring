package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 社区数据和相关操作。社区里的各个页面各用一个实例，数据都在仓库里，互不相干。 */
class CommunityViewModel(private val container: AppContainer) : ViewModel() {
    val posts = container.community.posts
    val users = container.community.users
    val comments = container.community.comments
    val following = container.community.following
    val profile = container.profile.profile

    /** 现在的账户能不能发帖、关注、点赞、评论；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    /** 热门话题。 */
    val hotTopics: StateFlow<List<String>> = posts
        .map { CommunityQueries.hotTopics(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 「关注」栏目里的动态。 */
    val followingPosts: StateFlow<List<Post>> = combine(posts, following) { list, ids ->
        CommunityQueries.following(list, ids)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            container.community.ensureLoaded()
            container.profile.ensureLoaded()
        }
    }

    /** 点赞或取消点赞。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleLike(id: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { container.community.toggleLike(id) }
    }

    /** 关注或取消关注。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleFollow(userId: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { container.community.toggleFollow(userId) }
    }
}

/** 社区的两个栏目。 */
enum class FeedTab(val label: String) {
    RECOMMEND("推荐"),
    FOLLOWING("关注"),
}

/** 作者怎么显示：本人用个人资料里的昵称和头像，其他人用社区里的资料。 */
fun authorOf(authorId: String, nickname: String, avatarPath: String?, users: Map<String, CommunityUser>): PostAuthor {
    if (authorId == CommunityUser.ME) return PostAuthor(nickname, avatarPath, isMe = true)
    val user = users[authorId]
    return PostAuthor(user?.nickname ?: "用户", avatarPath = null, isMe = false)
}

fun authorOf(post: Post, nickname: String, avatarPath: String?, users: Map<String, CommunityUser>): PostAuthor =
    authorOf(post.authorId, nickname, avatarPath, users)

/** 列表里的一条动态：带点赞、评论栏和关注按钮。[onLike] 和 [onFollow] 由页面决定本地账户点了之后怎么办。 */
@Composable
fun FeedPostCard(
    post: Post,
    author: PostAuthor,
    timeLabel: String,
    commentCount: Int,
    isFollowing: Boolean,
    onLike: () -> Unit,
    onComment: () -> Unit,
    onOpen: () -> Unit,
    onOpenAuthor: () -> Unit,
    onTopic: (String) -> Unit,
    onFollow: () -> Unit,
) {
    PostCard(
        post = post,
        author = author,
        timeLabel = timeLabel,
        trailing = if (author.isMe) null else ({ FollowButton(following = isFollowing, onClick = onFollow) }),
        footer = { PostActions(post, commentCount, onLike = onLike, onComment = onComment) },
        onOpen = onOpen,
        onOpenAuthor = onOpenAuthor,
        onTopic = onTopic,
    )
}

/** 每条动态各有几条评论。 */
fun commentCounts(comments: List<Comment>): Map<String, Int> =
    comments.groupingBy { it.postId }.eachCount()

/** 社区标签页：「推荐」和「关注」两个栏目的信息流。 */
@Composable
fun CommunityScreen(onOpen: (String) -> Unit) {
    val vm: CommunityViewModel = appViewModel { CommunityViewModel(it) }
    val posts by vm.posts.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val comments by vm.comments.collectAsStateWithLifecycle()
    val following by vm.following.collectAsStateWithLifecycle()
    val hotTopics by vm.hotTopics.collectAsStateWithLifecycle()
    val followingPosts by vm.followingPosts.collectAsStateWithLifecycle()
    val canInteract by vm.canInteract.collectAsStateWithLifecycle()
    val counts = remember(comments) { commentCounts(comments) }
    // 进入页面时取一次当前时间，滚动过程中「x 分钟前」不会跳来跳去
    val now = remember { System.currentTimeMillis() }
    // 本地账户只能浏览：点了发帖、点赞、关注，提示并带去账户页
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    var tab by rememberSaveable { mutableStateOf(FeedTab.RECOMMEND) }
    val shown = if (tab == FeedTab.RECOMMEND) posts else followingPosts

    // 两个栏目共用一个列表，换栏目时回到顶部，不然会停在上一栏目的滚动位置
    val listState = rememberLazyListState()
    LaunchedEffect(tab) { listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize()) {
        CommunityHeader(
            onCompose = { if (canInteract) onOpen(Routes.compose()) else signIn() },
            onSearch = { onOpen(Routes.SEARCH) },
        )

        PrimaryTabRow(
            selectedTabIndex = FeedTab.entries.indexOf(tab),
            containerColor = Color.Transparent,
            divider = {},
        ) {
            FeedTab.entries.forEach { item ->
                Tab(
                    selected = tab == item,
                    onClick = { tab = item },
                    modifier = Modifier.height(44.dp),
                    text = {
                        Text(
                            item.label,
                            fontWeight = if (tab == item) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 本地账户只能浏览：列表顶上常驻一条提示，点「去注册或登录」进入账户页
            if (!canInteract) {
                item(key = "sign-in") { SignInNotice(onSignIn = { onOpen(Routes.ACCOUNT) }) }
            }

            if (tab == FeedTab.RECOMMEND && hotTopics.isNotEmpty()) {
                item(key = "topics") {
                    HotTopics(hotTopics) { onOpen(Routes.topic(it)) }
                }
            }

            if (shown.isEmpty()) {
                item(key = "empty") {
                    // 本地账户只能浏览：关注、点赞、评论都要先注册或登录云端账户
                    EmptyState(
                        icon = Icons.Outlined.GroupAdd,
                        title = if (canInteract) "还没有关注的人" else "云端账户才能关注别人",
                        subtitle = if (canInteract) {
                            "点别人名字右边的「关注」，他们的新动态就会出现在这里"
                        } else {
                            "本地账户只能浏览社区。注册或登录后，可以关注作者、点赞和评论"
                        },
                        modifier = Modifier.padding(top = 24.dp),
                        actionLabel = if (canInteract) "去找找看" else "去注册或登录",
                        onAction = { onOpen(if (canInteract) Routes.SEARCH else Routes.ACCOUNT) },
                    )
                }
            }

            items(shown, key = { it.id }) { post ->
                FeedPostCard(
                    post = post,
                    author = authorOf(post, profile.displayName, profile.avatarPath, users),
                    timeLabel = Formats.relativeTime(post.createdAt, now),
                    commentCount = counts[post.id] ?: 0,
                    isFollowing = post.authorId in following,
                    onLike = { vm.toggleLike(post.id, signIn) },
                    onComment = { onOpen(Routes.post(post.id)) },
                    onOpen = { onOpen(Routes.post(post.id)) },
                    onOpenAuthor = { onOpen(Routes.user(post.authorId)) },
                    onTopic = { onOpen(Routes.topic(it)) },
                    onFollow = { vm.toggleFollow(post.authorId, signIn) },
                )
            }
        }
    }
}

@Composable
private fun CommunityHeader(onCompose: () -> Unit, onSearch: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("社区", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    "分享你的制衣效果，看看别人的作品",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            FilledTonalButton(
                onClick = onCompose,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.height(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("发布")
            }
        }

        Spacer(Modifier.height(12.dp))
        SearchBar(onClick = onSearch)
        Spacer(Modifier.height(4.dp))
    }
}

/** 搜索入口：看起来是输入框，点下去进入搜索页。 */
@Composable
fun SearchBar(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            // 可点击范围包含下面的内边距，整条都能点
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Search,
            contentDescription = "搜索",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            "搜索动态、话题、用户",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 信息流顶部的一排热门话题，可以横向滑动。 */
@Composable
fun HotTopics(topics: List<String>, onTopic: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            "热门话题",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        TopicPills(topics, onTopic = onTopic)
    }
}

/** 一排话题药丸，可以横向滑动。 */
@Composable
fun TopicPills(topics: List<String>, modifier: Modifier = Modifier, onTopic: (String) -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        topics.forEach { topic -> TopicPill(topic) { onTopic(topic) } }
    }
}

/** 一个话题药丸。 */
@Composable
fun TopicPill(topic: String, onClick: () -> Unit) {
    Text(
        "#$topic",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
