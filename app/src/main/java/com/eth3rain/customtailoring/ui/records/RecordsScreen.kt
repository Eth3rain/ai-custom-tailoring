package com.eth3rain.customtailoring.ui.records

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.RecordRow
import com.eth3rain.customtailoring.ui.components.ScreenTitle
import com.eth3rain.customtailoring.ui.components.displayName
import kotlinx.coroutines.launch

class RecordsViewModel(container: AppContainer) : ViewModel() {
    private val repository = container.records

    val records = repository.records

    init {
        viewModelScope.launch { repository.ensureLoaded() }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.delete(id) }
    }
}

@Composable
fun RecordsScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
) {
    val vm: RecordsViewModel = appViewModel { RecordsViewModel(it) }
    val records by vm.records.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<TailoringRecord?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(
            title = "记录",
            subtitle = "每一次量体与设计都保存在本机",
            onBack = onBack,
        )

        if (records.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.History,
                title = "还没有记录",
                subtitle = "完成一次量体后，结果会显示在这里",
                modifier = Modifier
                    .weight(1f)
                    .navigationBarsPadding(),
                actionLabel = "开始量体",
                onAction = onCreate,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(records, key = { it.id }) { record ->
                    RecordRow(
                        record = record,
                        onClick = { onOpen(record.id) },
                        trailing = {
                            IconButton(onClick = { pendingDelete = record }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除记录")
                            }
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 88.dp, end = 20.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这条记录？") },
            text = { Text("「${record.displayName()}」及其照片会被删除，且无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(record.id)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}
