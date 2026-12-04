package com.eth3rain.customtailoring.ui.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.MeasurementHints
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.MeasurementCard
import com.eth3rain.customtailoring.ui.components.PatternOverviewCard
import com.eth3rain.customtailoring.ui.components.PhotoThumb
import com.eth3rain.customtailoring.ui.components.SectionHeader
import com.eth3rain.customtailoring.ui.components.displayName
import com.eth3rain.customtailoring.ui.components.statusLabel
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RecordDetailUiState(
    val record: TailoringRecord? = null,
    val loaded: Boolean = false,
)

class RecordDetailViewModel(
    container: AppContainer,
    private val recordId: String,
) : ViewModel() {
    private val repository = container.records

    private val loaded = MutableStateFlow(false)

    val state: StateFlow<RecordDetailUiState> = combine(repository.records, loaded) { list, isLoaded ->
        RecordDetailUiState(list.firstOrNull { it.id == recordId }, isLoaded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordDetailUiState())

    init {
        viewModelScope.launch {
            repository.ensureLoaded()
            loaded.value = true
        }
    }

    fun rename(name: String) {
        viewModelScope.launch { repository.rename(recordId, name) }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.delete(recordId)
            onDone()
        }
    }
}

/** 用户是否填写过任何辅助信息。 */
private val MeasurementHints.isProvided: Boolean
    get() = heightCm != null || weightKg != null || age != null || sex != Sex.UNSPECIFIED

@Composable
fun RecordDetailScreen(
    recordId: String,
    onBack: () -> Unit,
    onMeasure: (String) -> Unit,
    onFlow: (String) -> Unit,
) {
    val vm: RecordDetailViewModel = appViewModel(key = recordId) { RecordDetailViewModel(it, recordId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val record = state.record

    var showRename by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(
            title = record?.displayName() ?: "记录详情",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showRename = true }, enabled = record != null) {
                    Icon(Icons.Outlined.Edit, contentDescription = "重命名")
                }
                IconButton(onClick = { confirmDelete = true }, enabled = record != null) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除记录")
                }
            },
        )

        when {
            record == null && !state.loaded -> Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            record == null -> Box(Modifier.weight(1f).fillMaxWidth()) {
                EmptyState(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = "记录不存在",
                    subtitle = "它可能已经被删除",
                    modifier = Modifier.align(Alignment.Center),
                    actionLabel = "返回",
                    onAction = onBack,
                )
            }

            else -> RecordBody(record, Modifier.weight(1f))
        }

        if (record != null) {
            RecordBottomBar(
                record = record,
                onMeasure = { onMeasure(record.id) },
                onFlow = { onFlow(record.id) },
            )
        }
    }

    if (showRename && record != null) {
        var name by remember(record.id) { mutableStateOf(record.name) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("重命名") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.rename(name)
                    showRename = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("取消") } },
        )
    }

    if (confirmDelete && record != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这条记录？") },
            text = { Text("「${record.displayName()}」及其照片会被删除，且无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.delete(onBack)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun RecordBody(record: TailoringRecord, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(bottom = 24.dp)) {
        if (record.photoPaths.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(record.photoPaths, key = { it }) { path ->
                        PhotoThumb(path, modifier = Modifier.size(96.dp))
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InfoChip(record.statusLabel())
                Text(
                    Formats.dateTime(record.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (record.hints.isProvided) {
            item {
                SectionHeader("辅助信息")
                HintChips(record.hints)
            }
        }

        val measurements = record.measurements
        if (record.hasMeasurements && measurements != null) {
            item { SectionHeader("身体数据") }
            item {
                MeasurementCard(measurements, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }

        val pattern = record.pattern
        if (pattern != null) {
            item { SectionHeader("制版结果") }
            item {
                PatternOverviewCard(pattern, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
    }
}

@Composable
private fun HintChips(hints: MeasurementHints) {
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hints.sex != Sex.UNSPECIFIED) InfoChip("性别：${hints.sex.label}")
            hints.age?.let { InfoChip("年龄 $it 岁") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            hints.heightCm?.let { InfoChip("身高 ${Formats.cm(it, 0)}") }
            hints.weightKg?.let { InfoChip("体重 ${Formats.kg(it, 0)}") }
        }
    }
}

@Composable
private fun RecordBottomBar(
    record: TailoringRecord,
    onMeasure: () -> Unit,
    onFlow: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 量体、制版、试穿都在对话里完成；开始过的对话可以直接接着聊
            val conversation = record.flow
            Button(
                onClick = if (conversation != null) onFlow else onMeasure,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        conversation?.stage == FlowStage.DONE -> "查看对话记录"
                        conversation != null -> "继续对话（${conversation.stage.label}）"
                        record.photoPaths.isNotEmpty() -> "继续：检查照片并开始对话"
                        else -> "开始量体"
                    },
                )
            }
            if (conversation != null) {
                OutlinedButton(onClick = onMeasure, modifier = Modifier.fillMaxWidth()) {
                    Text("重新选照片")
                }
            }
        }
    }
}
