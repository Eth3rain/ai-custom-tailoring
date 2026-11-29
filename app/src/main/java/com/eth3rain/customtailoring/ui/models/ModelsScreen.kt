package com.eth3rain.customtailoring.ui.models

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.domain.InferenceMode
import com.eth3rain.customtailoring.domain.ModelEntry
import com.eth3rain.customtailoring.domain.ModelState
import com.eth3rain.customtailoring.domain.ModelTask
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.InferenceModeSelector
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.ScreenTitle
import com.eth3rain.customtailoring.ui.components.SectionHeader
import com.eth3rain.customtailoring.util.Formats

@Composable
fun ModelsScreen() {
    val vm: ModelsViewModel = appViewModel { ModelsViewModel(it) }
    val entries by vm.entries.collectAsStateWithLifecycle()
    val registryError by vm.registryError.collectAsStateWithLifecycle()
    val mode by vm.inferenceMode.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val selfTest by vm.selfTest.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<ModelEntry?>(null) }

    val isLocal = mode == InferenceMode.LOCAL
    val business = entries.filter { it.info.task != ModelTask.SELF_TEST }
    val tools = entries.filter { it.info.task == ModelTask.SELF_TEST }
    val installedBytes = entries.sumOf { (it.state as? ModelState.Installed)?.installedBytes ?: 0L }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item { ScreenTitle(title = "模型", subtitle = "下载本地模型，离线也能量体制版") }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                InferenceModeSelector(mode = mode, onModeChange = vm::setMode)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (isLocal) {
                        "本地模式只在手机上计算，照片不会上传。这里下载好的模型会被自动用上。"
                    } else {
                        "云端模式不需要下载模型。切回本地后，已下载的模型会自动启用。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionHeader(
                title = "本地模型",
                actionLabel = if (refreshing) "刷新中…" else "刷新",
                onAction = { if (!refreshing) vm.refresh() },
            )
        }
        registryError?.let { message ->
            item { ErrorNotice(message, Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
        }
        if (business.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.Memory,
                    title = "清单里还没有模型",
                    subtitle = "在设置里填写「模型清单地址」后，可以从服务器拉取模型列表",
                )
            }
        } else {
            items(business, key = { it.info.id }) { entry ->
                ModelCard(
                    entry = entry,
                    isLocal = isLocal,
                    onDownload = { vm.download(entry.info) },
                    onPause = { vm.pause(entry.info.id) },
                    onDelete = { pendingDelete = entry },
                )
            }
        }

        item { SectionHeader(title = "推理通路自检") }
        item {
            Text(
                "下载一个很小的测试模型并运行一次推理，用来确认这台手机上模型的下载、校验、加载和推理都正常。" +
                    "自检模型需要由后端在模型清单里提供。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        if (tools.isEmpty()) {
            item {
                Text(
                    "当前清单里没有自检模型。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        } else {
            items(tools, key = { it.info.id }) { entry ->
                ModelCard(
                    entry = entry,
                    isLocal = false,
                    onDownload = { vm.download(entry.info) },
                    onPause = { vm.pause(entry.info.id) },
                    onDelete = { pendingDelete = entry },
                    extraAction = if (entry.state is ModelState.Installed) ({
                        Button(onClick = vm::runSelfTest, enabled = selfTest !is SelfTestState.Running) { Text("运行自检") }
                    }) else null,
                )
            }
        }
        when (val test = selfTest) {
            SelfTestState.Idle -> Unit
            SelfTestState.Running -> item {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在推理…", style = MaterialTheme.typography.bodySmall)
                }
            }
            is SelfTestState.Done -> item {
                Text(
                    test.report.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (test.report.ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }

        item {
            SectionHeader(title = "存储")
            Text(
                "本地模型共占用 ${Formats.bytes(installedBytes)}，保存在应用私有目录，卸载应用时会一并删除。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除「${entry.info.name}」？") },
            text = { Text("模型文件会从手机上删除，下次使用前需要重新下载。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(entry)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

private fun taskIcon(task: ModelTask): ImageVector = when (task) {
    ModelTask.MEASUREMENT -> Icons.Outlined.Straighten
    ModelTask.PATTERN -> Icons.Outlined.ContentCut
    ModelTask.SELF_TEST -> Icons.Outlined.Build
}

@Composable
private fun ModelCard(
    entry: ModelEntry,
    isLocal: Boolean,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    val info = entry.info
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(taskIcon(info.task), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(info.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${info.task.label} · ${info.version}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StateChip(entry, isLocal)
            }

            when (val state = entry.state) {
                is ModelState.Downloading -> {
                    Spacer(Modifier.height(12.dp))
                    if (state.totalBytes > 0) {
                        LinearProgressIndicator(
                            progress = { entry.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${Formats.bytes(state.downloadedBytes)} / ${Formats.bytes(state.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onPause) { Text("暂停") }
                    }
                }

                is ModelState.Failed -> {
                    Spacer(Modifier.height(8.dp))
                    ErrorNotice(state.reason)
                }

                is ModelState.Installed -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "已下载 · 占用 ${Formats.bytes(state.installedBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                ModelState.Paused -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "已暂停，可以接着下载",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                ModelState.NotDownloaded -> Unit
            }

            if (info.notes.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    info.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (entry.state) {
                    is ModelState.Downloading -> Unit
                    is ModelState.Installed -> {
                        extraAction?.invoke()
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDelete) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    }
                    else -> {
                        if (info.downloadUrl.isBlank()) {
                            Text(
                                "等待后端提供下载地址",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Button(onClick = onDownload) {
                                Text(
                                    when {
                                        entry.state is ModelState.Failed -> "重试"
                                        entry.state is ModelState.Paused -> "继续下载"
                                        info.sizeBytes > 0 -> "下载 ${Formats.bytes(info.sizeBytes)}"
                                        else -> "下载"
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 右上角的状态标签。 */
@Composable
private fun StateChip(entry: ModelEntry, isLocal: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val (text, container, content) = when (val state = entry.state) {
        is ModelState.Installed ->
            if (isLocal) Triple("使用中", scheme.primaryContainer, scheme.onPrimaryContainer)
            else Triple("已下载", scheme.surfaceContainerHigh, scheme.onSurfaceVariant)
        is ModelState.Downloading -> Triple("下载中", scheme.secondaryContainer, scheme.onSecondaryContainer)
        ModelState.Paused -> Triple("已暂停", scheme.surfaceContainerHigh, scheme.onSurfaceVariant)
        is ModelState.Failed -> Triple("失败", scheme.errorContainer, scheme.onErrorContainer)
        ModelState.NotDownloaded -> Triple("未下载", scheme.surfaceContainerHigh, scheme.onSurfaceVariant)
    }
    InfoChip(text, containerColor = container, contentColor = content)
}
