package com.eth3rain.customtailoring.ui.me

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.Entry
import com.eth3rain.customtailoring.ui.components.EntryGroup
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.navigation.Routes
import kotlinx.coroutines.launch

class MeViewModel(container: AppContainer) : ViewModel() {
    val records = container.records.records

    init {
        viewModelScope.launch { container.records.ensureLoaded() }
    }
}

/** 「我的」标签页：账户、个人资料、我的动态、量体记录和设置的入口。 */
@Composable
fun MeScreen(onOpen: (String) -> Unit) {
    val vm: MeViewModel = appViewModel { MeViewModel(it) }
    val records by vm.records.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item { MeHeader(nickname = "本地用户", accountLabel = "本地账户") }

        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                EntryGroup(
                    listOf(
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

/** 头部的账户区：页面标题、头像、昵称、账户类型。 */
@Composable
private fun MeHeader(nickname: String, accountLabel: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text("我的", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        AccountRow(nickname, accountLabel)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun AccountRow(nickname: String, accountLabel: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Person,
                contentDescription = "头像",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(nickname, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            InfoChip(accountLabel, icon = Icons.Outlined.Person)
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
