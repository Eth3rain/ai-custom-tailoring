package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.TabTitle

/** 社区标签页：信息流、发布和互动在后续提交里补上，这里先占位。 */
@Composable
fun CommunityScreen() {
    Column(Modifier.fillMaxSize()) {
        TabTitle(title = "社区", subtitle = "分享你的制衣效果，看看别人的作品")
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            EmptyState(
                icon = Icons.Outlined.Forum,
                title = "还没有动态",
                subtitle = "发布、点赞、评论和关注功能正在开发中",
            )
        }
    }
}
