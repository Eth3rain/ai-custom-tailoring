package com.eth3rain.customtailoring.ui.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.AccountState
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.Entry
import com.eth3rain.customtailoring.ui.components.EntryGroup
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.navigation.Routes
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

class MeViewModel(container: AppContainer) : ViewModel() {
    val records = container.records.records
    val profile: StateFlow<UserProfile> = container.profile.profile
    val account: StateFlow<AccountState> = container.account.state

    init {
        viewModelScope.launch {
            container.records.ensureLoaded()
            container.profile.ensureLoaded()
            container.account.ensureLoaded()
        }
    }
}

/** 「我的」标签页：账户区，以及个人资料、量体记录、设置的入口。 */
@Composable
fun MeScreen(onOpen: (String) -> Unit) {
    val vm: MeViewModel = appViewModel { MeViewModel(it) }
    val records by vm.records.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            AccountHeader(
                nickname = profile.displayName,
                avatarPath = profile.avatarPath,
                accountLabel = account.label,
                isCloud = account.isCloud,
                onClick = { onOpen(Routes.ACCOUNT) },
            )
        }

        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                EntryGroup(
                    listOf(
                        Entry(
                            icon = Icons.Outlined.AccountBox,
                            title = "个人资料",
                            subtitle = profile.summary(),
                            onClick = { onOpen(Routes.PROFILE) },
                        ),
                        Entry(
                            icon = Icons.Outlined.Straighten,
                            title = "量体记录",
                            subtitle = if (records.isEmpty()) "还没有记录" else "共 ${records.size} 条",
                            onClick = { onOpen(Routes.RECORDS) },
                        ),
                        Entry(
                            icon = Icons.Outlined.Settings,
                            title = "设置",
                            subtitle = "主题、量体服务、使用向导",
                            onClick = { onOpen(Routes.SETTINGS) },
                        ),
                    ),
                )
                Spacer(Modifier.height(16.dp))
                GuideCard(onAsk = { onOpen(Routes.AGENT) })
            }
        }
    }
}

/** 头部的账户区：页面标题，以及可以点进去的头像、昵称、账户类型。 */
@Composable
private fun AccountHeader(
    nickname: String,
    avatarPath: String?,
    accountLabel: String,
    isCloud: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text("我的", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(avatarPath, nickname, Modifier.size(64.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    nickname,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                InfoChip(
                    text = accountLabel,
                    containerColor = if (isCloud) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isCloud) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "账户",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 头像：设置过就用图片，否则显示昵称的第一个字。 */
@Composable
private fun Avatar(avatarPath: String?, nickname: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarPath != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(avatarPath)).build(),
                contentDescription = "头像",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                nickname.take(1),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun GuideCard(onAsk: () -> Unit) {
    Surface(
        onClick = onAsk,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("不知道怎么用？", style = MaterialTheme.typography.titleSmall)
                Text("让使用向导带你走一遍", style = MaterialTheme.typography.bodySmall)
            }
            Text("问问向导", style = MaterialTheme.typography.labelLarge)
        }
    }
}
