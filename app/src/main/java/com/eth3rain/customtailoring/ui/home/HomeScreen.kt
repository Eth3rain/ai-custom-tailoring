package com.eth3rain.customtailoring.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.components.RecordRow
import com.eth3rain.customtailoring.ui.components.SectionHeader
import com.eth3rain.customtailoring.ui.navigation.Routes
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime

class HomeViewModel(container: AppContainer) : ViewModel() {
    val records: StateFlow<List<TailoringRecord>> = container.records.records

    init {
        viewModelScope.launch { container.records.ensureLoaded() }
    }
}

@Composable
fun HomeScreen(onNavigate: (String) -> Unit) {
    val vm: HomeViewModel = appViewModel { HomeViewModel(it) }
    val records by vm.records.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()

    val latestMeasured = records.firstOrNull { it.hasMeasurements }
    val latestPattern = records.firstOrNull { it.hasPattern }
    // 旧记录没有对话状态，那时有制版结果就算试穿过；新记录要真的聊到试穿
    val latestTriedOn = records.firstOrNull { record ->
        record.flow?.stage?.let { it >= FlowStage.TRYON } ?: record.hasPattern
    }
    // 量体、制版、试穿在同一段对话里完成：有没聊完的对话就接着聊，否则从头开始
    val inProgress = records.firstOrNull { it.flow != null && it.flow.stage != FlowStage.DONE }

    fun openConversation() {
        inProgress?.let { onNavigate(Routes.flow(it.id)) } ?: onNavigate(Routes.measure())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item { HomeHeader() }

        item {
            HeroCard(
                hasDraft = inProgress != null,
                onPrimary = {
                    if (inProgress != null) onNavigate(Routes.flow(inProgress.id)) else onNavigate(Routes.measure())
                },
            )
        }

        item { SectionHeader("制作流程") }
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 20.dp),
            ) {
                StepRow(
                    number = 1,
                    title = "AI 量体",
                    subtitle = "拍照或选图，通过检查后进入对话",
                    icon = Icons.Outlined.Straighten,
                    done = latestMeasured != null,
                    onClick = { onNavigate(Routes.measure()) },
                )
                StepRow(
                    number = 2,
                    title = "智能制版",
                    subtitle = "发参考图、自己勾勒，或直接说要求",
                    icon = Icons.Outlined.ContentCut,
                    done = latestPattern != null,
                    onClick = ::openConversation,
                )
                StepRow(
                    number = 3,
                    title = "三维试穿",
                    subtitle = "在对话里试穿，让模型修改衣服",
                    icon = Icons.Outlined.ViewInAr,
                    done = latestTriedOn != null,
                    onClick = ::openConversation,
                )
            }
        }

        item {
            SectionHeader(
                title = "最近记录",
                actionLabel = if (records.isEmpty()) null else "全部",
                onAction = { onNavigate(Routes.RECORDS) },
            )
        }
        if (records.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.Checkroom,
                    title = "还没有记录",
                    subtitle = "完成第一次量体后，结果会保存在这里",
                )
            }
        } else {
            items(records.take(3), key = { it.id }) { record ->
                RecordRow(record, onClick = { onNavigate(Routes.recordDetail(record.id)) })
                HorizontalDivider(
                    modifier = Modifier.padding(start = 88.dp, end = 20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun HomeHeader() {
    val greeting = when (LocalTime.now().hour) {
        in 6..11 -> "上午好"
        in 12..13 -> "中午好"
        in 14..17 -> "下午好"
        in 18..23 -> "晚上好"
        else -> "夜深了"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
    ) {
        Text(
            "量体成衣",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(4.dp))
        Text("$greeting，今天想做点什么？", style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun HeroCard(
    hasDraft: Boolean,
    onPrimary: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val onGradient = scheme.onPrimary.copy(alpha = 0.85f)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = scheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "AI 量体 · 智能制版 · 三维试穿",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onPrimary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (hasDraft) "对话还没聊完，接着来" else "从一张照片开始",
                style = MaterialTheme.typography.headlineSmall,
                color = scheme.onPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "上传全身照，AI 精准测量身体数据，再按你的喜好制版、试穿。",
                style = MaterialTheme.typography.bodyMedium,
                color = onGradient,
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onPrimary,
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.onPrimary,
                    contentColor = scheme.primary,
                ),
            ) {
                Text(if (hasDraft) "继续对话" else "开始量体")
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "量体、制版和试穿都由云端大模型完成，不需要下载模型，也不用做任何配置。",
                style = MaterialTheme.typography.bodySmall,
                color = onGradient,
            )
        }
    }
}

@Composable
private fun StepRow(
    number: Int,
    title: String,
    subtitle: String,
    icon: ImageVector,
    done: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (done) scheme.primaryContainer else scheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (done) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (done) "已完成" else "第 $number 步",
                style = MaterialTheme.typography.labelMedium,
                color = if (done) scheme.primary else scheme.onSurfaceVariant,
            )
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
            )
        }
    }
}
