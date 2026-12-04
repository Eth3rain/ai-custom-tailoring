package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.util.Formats

/** 记录的进度文字。 */
fun TailoringRecord.statusLabel(): String = when {
    flow?.stage == FlowStage.DONE -> "已完成"
    flow != null -> "对话到「${flow.stage.label}」"
    hasPattern -> "已制版"
    hasMeasurements -> "已量体"
    else -> "待量体"
}

/** 记录的显示名称。 */
fun TailoringRecord.displayName(): String = name.ifBlank { "未命名记录" }

/** 列表中的一条记录。 */
@Composable
fun RecordRow(
    record: TailoringRecord,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhotoThumb(record.photoPaths.firstOrNull(), modifier = Modifier.size(56.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                record.displayName(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(2.dp))
            Text(
                Formats.dateTime(record.updatedAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) trailing() else InfoChip(record.statusLabel())
    }
}
