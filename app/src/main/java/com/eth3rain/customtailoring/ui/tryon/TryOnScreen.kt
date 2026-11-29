package com.eth3rain.customtailoring.ui.tryon

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.render3d.ViewPreset
import com.eth3rain.customtailoring.render3d.TryOnScene
import com.eth3rain.customtailoring.render3d.measurementMarks
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.GarmentColorRow

/** 底部控制面板的大致高度，三维画布据此留出空间。 */
private val PanelHeight = 250.dp

@Composable
fun TryOnScreen(
    recordId: String,
    onBack: () -> Unit,
    onGoPattern: (String) -> Unit,
) {
    val vm: TryOnViewModel = appViewModel(key = "tryon") { TryOnViewModel(it, recordId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? Activity

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        val body = state.body
        if (body != null) {
            TryOnScene(
                body = body,
                garment = if (state.showGarment) state.garment else null,
                garmentModelPath = if (state.showGarment) state.garmentModelPath else null,
                colorArgb = state.spec.colorArgb,
                roughness = 0.9f - state.spec.fabric.drape.toFloat() * 0.25f,
                showMarks = state.showMarks,
                labels = measurementMarks(body, state.measurements),
                preset = state.preset,
                viewNonce = state.viewNonce,
                topPadding = 120.dp,
                bottomPadding = PanelHeight,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!state.recordMissing) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        if (state.recordMissing) {
            Box(Modifier.fillMaxSize()) {
                EmptyState(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = "记录不存在",
                    subtitle = "它可能已经被删除",
                    modifier = Modifier.align(Alignment.Center),
                    actionLabel = "返回",
                    onAction = onBack,
                )
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                BackTopBar(title = "三维试穿", onBack = onBack)
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(state.recordName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        description(state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!state.hasPattern) {
                        TextButton(
                            onClick = { onGoPattern(recordId) },
                            contentPadding = PaddingValues(0.dp),
                        ) { Text("去制版，生成自己的款式") }
                    }
                }
            }

            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 3.dp,
            ) {
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("视角", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.width(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ViewPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.preset == preset,
                                    onClick = { vm.lookFrom(preset) },
                                    label = { Text(preset.label) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.showGarment,
                            onClick = vm::toggleGarment,
                            label = { Text("显示服装") },
                        )
                        FilterChip(
                            selected = state.showMarks,
                            onClick = vm::toggleMarks,
                            label = { Text("测量标注") },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("颜色", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    GarmentColorRow(selectedArgb = state.spec.colorArgb, onSelect = vm::setColor, swatchSize = 32.dp)
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { activity?.window?.let(vm::capture) },
                            enabled = !state.capturing,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.capturing) "保存中…" else "截图保存")
                        }
                        Spacer(Modifier.width(12.dp))
                        Button(onClick = onBack, modifier = Modifier.weight(1f)) { Text("完成") }
                    }
                    state.captureResult?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun description(state: TryOnUiState): String = when {
    !state.hasPattern -> "还没有制版结果，现在展示的是一件默认衬衫"
    !state.hasMeasurements -> "这条记录没有量体数据，人体按平均身材生成"
    else -> "按你的身体数据生成的人体，穿着${state.spec.category.label}（${state.spec.style.label}）"
}
