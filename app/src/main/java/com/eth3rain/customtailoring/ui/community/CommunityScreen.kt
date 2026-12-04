package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.launch

class CommunityViewModel(container: AppContainer) : ViewModel() {
    val posts = container.community.posts
    val users = container.community.users
    val profile = container.profile.profile

    init {
        viewModelScope.launch {
            container.community.ensureLoaded()
            container.profile.ensureLoaded()
        }
    }
}

/** 这条动态的作者怎么显示：本人用个人资料里的昵称和头像，其他人用社区里的资料。 */
fun authorOf(post: Post, nickname: String, avatarPath: String?, users: Map<String, CommunityUser>): PostAuthor {
    if (post.authorId == CommunityUser.ME) return PostAuthor(nickname, avatarPath, isMe = true)
    val user = users[post.authorId]
    return PostAuthor(user?.nickname ?: "用户", avatarPath = null, isMe = false)
}

/** 社区标签页：全部动态的信息流。 */
@Composable
fun CommunityScreen(onOpen: (String) -> Unit) {
    val vm: CommunityViewModel = appViewModel { CommunityViewModel(it) }
    val posts by vm.posts.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    // 进入页面时取一次当前时间，滚动过程中「x 分钟前」不会跳来跳去
    val now = remember { System.currentTimeMillis() }

    Column(Modifier.fillMaxSize()) {
        CommunityHeader(onCompose = { onOpen(Routes.compose()) })

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(posts, key = { it.id }) { post ->
                PostCard(
                    post = post,
                    author = authorOf(post, profile.displayName, profile.avatarPath, users),
                    timeLabel = Formats.relativeTime(post.createdAt, now),
                )
            }
        }
    }
}

@Composable
private fun CommunityHeader(onCompose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
}
