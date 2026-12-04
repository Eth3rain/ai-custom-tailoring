package com.eth3rain.customtailoring.ui.flow

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.ChatBubble
import com.eth3rain.customtailoring.ui.components.ChatInputBar
import com.eth3rain.customtailoring.ui.components.ChatSuggestionChip
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.MeasurementCard
import com.eth3rain.customtailoring.ui.components.PatternOverviewCard
import com.eth3rain.customtailoring.ui.components.PhotoGrid
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction
import com.eth3rain.customtailoring.util.Formats

/**
 * 对话流程页：选完照片、通过合规检查之后，量体、制版、试穿、保存都在这里和大模型对话完成。
 * 顶部是阶段条，中间是对话，底部可以发文字、发图片，右侧固定一个「下一步」。
 */
@Composable
fun FlowScreen(
    recordId: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm: FlowViewModel = appViewModel(key = "flow/$recordId") { FlowViewModel(it, recordId) }
    val state by vm.state.collectAsStateWithLifecycle()

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4),
    ) { uris -> vm.addFromUris(uris) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = pendingCapture
        pendingCapture = null
        if (target != null) {
            if (saved) vm.addFromCapture(target) else vm.discardCapture(target)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        BackTopBar(title = "量体制版", onBack = onBack)

        when {
            !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            state.missing -> EmptyState(
                icon = Icons.Outlined.SmartToy,
                title = "记录不存在",
                subtitle = "它可能已经被删除",
                modifier = Modifier.fillMaxWidth(),
                actionLabel = "返回",
                onAction = onBack,
            )

            else -> {
                StageBar(state.stage, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))

                val reason = state.unavailableReason
                if (reason != null) {
                    ErrorNotice(
                        text = "$reason，暂时不能开始对话。可以填写量体服务地址，或者打开演示模式。",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        actionLabel = state.unavailableAction?.let(::actionLabel),
                        onAction = { fixAction(state.unavailableAction, onOpenSettings) },
                    )
                } else if (state.gatewayKind != null) {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EngineBadge(state.gatewayKind!!)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (state.usedDemo) "当前是内置的演示对话" else "回答由量体服务生成",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Conversation(state, modifier = Modifier.weight(1f), onSuggestion = vm::send, onRetry = vm::retry)

                ChatInputBar(
                    value = state.input,
                    onValueChange = vm::setInput,
                    onSend = { vm.send(state.input) },
                    enabled = !state.busy,
                    placeholder = "说说你的想法",
                    leading = {
                        AttachMenu(
                            enabled = !state.busy,
                            onPick = {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onCapture = {
                                val target = vm.newCaptureTarget()
                                pendingCapture = target
                                camera.launch(target.uri)
                            },
                        )
                    },
                    trailing = {
                        FilledTonalButton(
                            onClick = vm::advance,
                            enabled = !state.busy && state.stage != FlowStage.DONE,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                        ) {
                            Text("下一步", maxLines = 1, overflow = TextOverflow.Clip)
                        }
                    },
                )
            }
        }
    }
}

/** 输入栏左边的附件按钮。相册和拍照收在一个菜单里，把宽度留给输入框。 */
@Composable
private fun AttachMenu(enabled: Boolean, onPick: () -> Unit, onCapture: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            Icon(Icons.Outlined.AddCircleOutline, contentDescription = "添加图片")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("从相册选图") },
                leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                onClick = {
                    open = false
                    onPick()
                },
            )
            DropdownMenuItem(
                text = { Text("拍照") },
                leadingIcon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null) },
                onClick = {
                    open = false
                    onCapture()
                },
            )
        }
    }
}

/** 对话列表：有新消息时滚到底。 */
@Composable
private fun Conversation(
    state: FlowUiState,
    modifier: Modifier = Modifier,
    onSuggestion: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size, state.busy) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
    }
    // 快捷回复只显示在最后一条模型回复下面
    val lastReply = state.messages.lastOrNull { it.role == FlowRole.ASSISTANT && !it.error }?.id
    // 同一种数据卡只完整显示最后一张，之前的收成一行，免得对话被长表格撑满
    val lastMeasurements = state.messages.lastOrNull { it.card?.measurements != null }?.id
    val lastPattern = state.messages.lastOrNull { it.card?.pattern != null }?.id

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(state.messages, key = { it.id }) { message ->
            MessageItem(
                message = message,
                withSuggestions = !state.busy && message.id == lastReply,
                fullMeasurements = message.id == lastMeasurements,
                fullPattern = message.id == lastPattern,
                onSuggestion = onSuggestion,
                onRetry = onRetry,
            )
        }
    }
}

@Composable
private fun MessageItem(
    message: FlowMessage,
    withSuggestions: Boolean,
    fullMeasurements: Boolean,
    fullPattern: Boolean,
    onSuggestion: (String) -> Unit,
    onRetry: () -> Unit,
) {
    when (message.role) {
        FlowRole.NOTICE -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                message.text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        FlowRole.USER -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            if (message.text.isNotBlank()) ChatBubble(text = message.text, fromUser = true)
            if (message.imagePaths.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                PhotoGrid(message.imagePaths)
            }
        }

        FlowRole.ASSISTANT -> Column(Modifier.fillMaxWidth()) {
            if (message.text.isNotBlank() || message.streaming) {
                ChatBubble(
                    text = message.text,
                    fromUser = false,
                    streaming = message.streaming,
                    error = message.error,
                )
            }
            val card = message.card
            if (!message.streaming && !message.error && card != null && !card.isEmpty) {
                Spacer(Modifier.height(8.dp))
                FlowCardView(card, fullMeasurements, fullPattern, onSuggestion = onSuggestion)
            }
            if (message.error) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onRetry) { Text("重试") }
            }
            if (withSuggestions && message.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    message.suggestions.forEach { suggestion ->
                        ChatSuggestionChip(suggestion, onClick = { onSuggestion(suggestion) })
                    }
                }
            }
        }
    }
}

/**
 * 回复附带的结构化数据：有哪项显示哪项。
 * 量体和制版的数据卡每轮回复都会带，[fullMeasurements] 和 [fullPattern] 为 false 的是旧结果，只收成一行。
 */
@Composable
private fun FlowCardView(
    card: FlowCard,
    fullMeasurements: Boolean,
    fullPattern: Boolean,
    onSuggestion: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        card.profile?.let { ProfileCard(it, onSuggestion = onSuggestion) }
        card.measurements?.let {
            if (fullMeasurements) MeasurementCard(it) else CollapsedCard("量体数据已更新，最新结果在下方")
        }
        card.pattern?.let { pattern ->
            if (fullPattern) {
                PatternOverviewCard(pattern.toPatternResult())
                DesignCard(pattern.design)
            } else {
                CollapsedCard("制版数据已更新，最新结果在下方")
            }
        }
        if (card.exports.isNotEmpty()) ExportCard(card.exports)
    }
}

@Composable
private fun CollapsedCard(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** 对话里调整过的设计参数。模型没给的项不显示。 */
@Composable
private fun DesignCard(design: GarmentDesign) {
    val items = listOf(
        "衣长" to design.lengthCm,
        "袖长" to design.sleeveLengthCm,
        "领围" to design.collarCm,
        "下摆" to design.hemCm,
        "松量" to design.easeCm,
    ).mapNotNull { (label, value) -> value?.let { "$label ${Formats.trim(it)} cm" } }
    if (items.isEmpty()) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("设计调整", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach {
                    InfoChip(
                        it,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

/** 资料卡：性别、身高、体重，以及有没有确认。 */
@Composable
private fun ProfileCard(profile: FlowProfile, onSuggestion: (String) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("个人资料", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                InfoChip(
                    text = if (profile.confirmed) "已确认" else "待确认",
                    containerColor = if (profile.confirmed) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                ProfileStat("性别", if (profile.sex == Sex.UNSPECIFIED) "—" else profile.sex.label)
                ProfileStat("身高", profile.heightCm?.let { Formats.cm(it) } ?: "—")
                ProfileStat("体重", profile.weightKg?.let { Formats.kg(it) } ?: "—")
                profile.age?.let { ProfileStat("年龄", "$it 岁") }
            }
            if (!profile.confirmed && profile.complete) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onSuggestion("采用这组数据") }, modifier = Modifier.weight(1f)) {
                        Text("采用这组数据", maxLines = 1)
                    }
                    OutlinedButton(onClick = { onSuggestion("我来改") }, modifier = Modifier.weight(1f)) {
                        Text("我来改", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** 完成后可以保存的格式。 */
@Composable
private fun ExportCard(exports: List<String>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("可以保存为", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                exports.forEach { format ->
                    InfoChip(formatLabel(format), containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

private fun formatLabel(format: String): String = when (format.lowercase()) {
    "json" -> "JSON 数据文件"
    "csv" -> "CSV 数据表格"
    "png" -> "PNG 效果图"
    "pdf" -> "PDF 汇总报告"
    else -> format.uppercase()
}

/** 顶部的阶段条：资料 · 量体 · 制版 · 试穿 · 保存。 */
@Composable
private fun StageBar(stage: FlowStage, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowStage.entries.forEach { item ->
            val current = item == stage
            val done = item.ordinal < stage.ordinal
            val background = when {
                current -> MaterialTheme.colorScheme.primary
                done -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val foreground = when {
                current -> MaterialTheme.colorScheme.onPrimary
                done -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(background)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (done) {
                    Icon(
                        Icons.Outlined.Check,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier
                            .size(14.dp)
                            .background(foreground.copy(alpha = 0.15f), CircleShape),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(item.label, style = MaterialTheme.typography.labelMedium, color = foreground)
            }
        }
    }
}
