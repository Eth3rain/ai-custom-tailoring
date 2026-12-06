package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_COMMENT_TEXT
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PostDetailViewModel(
    container: AppContainer,
    private val postId: String,
) : ViewModel() {
    private val community = container.community

    val post: StateFlow<Post?> = community.posts
        .map { list -> list.firstOrNull { it.id == postId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 这条动态的评论，从旧到新，像对话一样往下读。 */
    val comments: StateFlow<List<Comment>> = community.comments
        .map { CommunityQueries.commentsOf(it, postId).asReversed() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val users = community.users

    val following = community.following

    val profile = container.profile.profile

    /** 现在的账户能不能发帖、关注、点赞、评论；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    private val _missing = MutableStateFlow(false)

    /** 这条动态已经被删掉。 */
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    init {
        viewModelScope.launch {
            community.ensureLoaded()
            container.profile.ensureLoaded()
            _missing.value = community.posts.value.none { it.id == postId }
        }
    }

    /** 点赞或取消点赞。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleLike(onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleLike(postId) }
    }

    /** 关注或取消关注。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleFollow(userId: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleFollow(userId) }
    }

    fun addComment(text: String, onAdded: () -> Unit, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { if (community.addComment(postId, text) != null) onAdded() }
    }

    fun deleteComment(id: String) {
        if (!canInteract.value) return
        viewModelScope.launch { community.deleteComment(id) }
    }
}

/** 动态详情：完整的动态、全部评论，底下是评论输入框（本地账户只能浏览，那里换成去注册或登录的入口）。 */
@Composable
fun PostDetailScreen(
    postId: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val vm: PostDetailViewModel = appViewModel(key = "post/$postId") { PostDetailViewModel(it, postId) }
    val post by vm.post.collectAsStateWithLifecycle()
    val comments by vm.comments.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val following by vm.following.collectAsStateWithLifecycle()
    val canInteract by vm.canInteract.collectAsStateWithLifecycle()
    val now = remember { System.currentTimeMillis() }
    // 本地账户只能浏览：点了点赞、关注，提示并带去账户页
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    // 自己发出一条评论后，滚到最新的那条。列表前两项是动态和「评论」标题。
    var seenCount by remember { mutableIntStateOf(-1) }
    LaunchedEffect(comments.size) {
        val count = comments.size
        if (seenCount in 0 until count) listState.animateScrollToItem(count + 1)
        seenCount = count
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        BackTopBar(title = "动态", onBack = onBack)

        val current = post
        when {
            missing -> EmptyState(
                icon = Icons.AutoMirrored.Outlined.Chat,
                title = "动态不存在",
                subtitle = "它可能已经被作者删除",
                modifier = Modifier.fillMaxWidth(),
                actionLabel = "返回",
                onAction = onBack,
            )

            // 还没读到数据
            current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "post") {
                        FeedPostCard(
                            post = current,
                            author = authorOf(current, profile.displayName, profile.avatarPath, users),
                            timeLabel = Formats.relativeTime(current.createdAt, now),
                            commentCount = comments.size,
                            isFollowing = current.authorId in following,
                            onLike = { vm.toggleLike(signIn) },
                            // 已经在详情页里了
                            onComment = {},
                            onOpen = {},
                            onOpenAuthor = { onOpen(Routes.user(current.authorId)) },
                            onTopic = { onOpen(Routes.topic(it)) },
                            onFollow = { vm.toggleFollow(current.authorId, signIn) },
                        )
                    }

                    item(key = "comments-title") {
                        Text(
                            if (comments.isEmpty()) "还没有评论" else "评论 ${comments.size}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                        )
                    }

                    items(comments, key = { it.id }) { comment ->
                        CommentRow(
                            comment = comment,
                            author = authorOf(comment.authorId, profile.displayName, profile.avatarPath, users),
                            timeLabel = Formats.relativeTime(comment.createdAt, now),
                            onOpenAuthor = { onOpen(Routes.user(comment.authorId)) },
                            // 删除自己的评论也要云端账户
                            onDelete = if (comment.authorId == CommunityUser.ME && canInteract) {
                                { vm.deleteComment(comment.id) }
                            } else {
                                null
                            },
                        )
                    }
                }

                // 本地账户只能浏览：评论输入框换成去注册或登录的入口
                if (canInteract) {
                    CommentInput(
                        value = draft,
                        onChange = { draft = it.take(MAX_COMMENT_TEXT) },
                        onSend = { vm.addComment(draft, onAdded = { draft = "" }, onRefused = signIn) },
                    )
                } else {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        SignInNotice(
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            onSignIn = { onOpen(Routes.ACCOUNT) },
                        )
                    }
                }
            }
        }
    }
}

/** 一条评论：头像、昵称、时间、内容；本人的评论可以删除。 */
@Composable
private fun CommentRow(
    comment: Comment,
    author: PostAuthor,
    timeLabel: String,
    onOpenAuthor: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth()) {
        Avatar(author.avatarPath, author.nickname, size = 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    author.nickname,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .let { if (author.isMe) it else it.clickable(onClick = onOpenAuthor) }
                        .padding(vertical = 2.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text(
                            "删除",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            Text(comment.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** 评论输入框和发送按钮，贴在页面底部。 */
@Composable
private fun CommentInput(
    value: String,
    onChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val container = MaterialTheme.colorScheme.surfaceContainerHigh
            TextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("说点什么…") },
                maxLines = 4,
                shape = MaterialTheme.shapes.extraLarge,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = container,
                    unfocusedContainerColor = container,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onClick = onSend, enabled = value.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送评论")
            }
        }
    }
}
