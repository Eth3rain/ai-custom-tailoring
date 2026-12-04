package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.ScreenTitle
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MyPostsViewModel(private val container: AppContainer) : ViewModel() {
    val posts: StateFlow<List<Post>> = container.community.posts
        .map { list -> list.filter { it.authorId == CommunityUser.ME } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { container.community.ensureLoaded() }
    }

    fun delete(id: String) {
        viewModelScope.launch { container.community.delete(id) }
    }
}

/** 「我的」下的页面：本人发布过的动态，可以修改文字或删除。 */
@Composable
fun MyPostsScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onCompose: () -> Unit,
) {
    val vm: MyPostsViewModel = appViewModel { MyPostsViewModel(it) }
    val posts by vm.posts.collectAsStateWithLifecycle()
    val now = remember { System.currentTimeMillis() }
    var pendingDelete by remember { mutableStateOf<Post?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(
            title = "我的动态",
            subtitle = if (posts.isEmpty()) "发布过的动态都在这里" else "共 ${posts.size} 条，可以修改文字或删除",
            onBack = onBack,
            actions = {
                TextButton(onClick = onCompose) { Text("发布") }
            },
        )

        if (posts.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.Edit,
                title = "还没有发布过动态",
                subtitle = "去社区分享你的第一件作品",
                modifier = Modifier
                    .weight(1f)
                    .navigationBarsPadding(),
                actionLabel = "去发布",
                onAction = onCompose,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(posts, key = { it.id }) { post ->
                    MyPostRow(
                        post = post,
                        timeLabel = Formats.relativeTime(post.createdAt, now),
                        onOpen = { onEdit(post.id) },
                        onEdit = { onEdit(post.id) },
                        onDelete = { pendingDelete = post },
                    )
                }
            }
        }
    }

    pendingDelete?.let { post ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这条动态？") },
            text = { Text("删除后配图会一并删除，且无法恢复。如果它被用作拍摄示例，也会从示例里撤下。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(post.id)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun MyPostRow(
    post: Post,
    timeLabel: String,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            if (post.text.isNotBlank()) {
                Text(
                    text = postText(post.text, MaterialTheme.colorScheme.primary),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
            }
            if (post.imagePaths.isNotEmpty()) {
                PostThumbs(post.imagePaths)
                Spacer(Modifier.height(8.dp))
            }
            Text(
                buildString {
                    append(timeLabel)
                    if (post.imagePaths.isNotEmpty()) append(" · ${post.imagePaths.size} 张图")
                    if (post.isExample) append(" · 已授权用作拍摄示例")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onEdit) { Text("修改") }
                TextButton(onClick = onDelete) { Text("删除", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
