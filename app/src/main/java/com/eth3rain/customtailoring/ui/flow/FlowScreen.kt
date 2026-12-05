package com.eth3rain.customtailoring.ui.flow

import android.net.Uri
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
import androidx.compose.material.icons.outlined.Draw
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
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.export.ExportFormat
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.ChatBubble
import com.eth3rain.customtailoring.ui.components.ChatInputBar
import com.eth3rain.customtailoring.ui.components.ChatSuggestionChip
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.PhotoGrid
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction

/**
 * 对话流程页：选完照片、通过合规检查之后，量体、制版、试穿、保存都在这里和大模型对话完成。
 * 顶部是阶段条，中间是对话，底部可以发文字、发图片，右侧固定一个「下一步」。
 * 回复下面的数据卡在 [FlowCards] 里；制版数据卡和展开图在 [PatternCard]。
 * [onSketch] 打开勾勒页：用户自己画个大概，再由大模型按图和文字来制版。
 */
@Composable
fun FlowScreen(
    recordId: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSketch: () -> Unit,
) {
    val vm: FlowViewModel = appViewModel(key = "flow/$recordId") { FlowViewModel(it, recordId) }
    val state by vm.state.collectAsStateWithLifecycle()

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4),
    ) { uris -> vm.addFromUris(uris) }

    val onPickImage = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // 保存卡上的四个按钮各用一个启动器：系统「保存到」能选的文件类型在创建启动器时就定下来
    val exporters = ExportFormat.entries.associateWith { format ->
        rememberExporter(format, onCreated = { uri, name -> vm.export(format, uri, name) }, fileName = { vm.suggestedFileName(format) })
    }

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

                Conversation(
                    state = state,
                    modifier = Modifier.weight(1f),
                    onSuggestion = vm::send,
                    onRetry = vm::retry,
                    onAdjust = vm::adjust,
                    onSaveProfile = vm::saveProfile,
                    onPickImage = onPickImage,
                    onSketch = onSketch,
                    onExport = { format -> exporters[format]?.invoke() },
                )

                ChatInputBar(
                    value = state.input,
                    onValueChange = vm::setInput,
                    onSend = { vm.send(state.input) },
                    enabled = !state.busy,
                    placeholder = "说说你的想法",
                    leading = {
                        AttachMenu(
                            enabled = !state.busy,
                            showSketch = state.stage == FlowStage.PATTERN,
                            onPick = onPickImage,
                            onSketch = onSketch,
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

/**
 * 输入栏左边的附件按钮。相册、拍照和自己勾勒收在一个菜单里，把宽度留给输入框。
 * 勾勒是定款式的一种方式，只在制版阶段显示。
 */
@Composable
private fun AttachMenu(enabled: Boolean, showSketch: Boolean, onPick: () -> Unit, onCapture: () -> Unit, onSketch: () -> Unit) {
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
            if (showSketch) {
                DropdownMenuItem(
                    text = { Text("自己勾勒") },
                    leadingIcon = { Icon(Icons.Outlined.Draw, contentDescription = null) },
                    onClick = {
                        open = false
                        onSketch()
                    },
                )
            }
        }
    }
}

/**
 * 系统的「保存到」：返回的是用户选的位置，对话框里预先填的名字由 [fileName] 给出（没有可存的数据时是 null，不弹对话框）。
 * 用户可能过一会儿才点保存，所以把弹出去的那个名字记下来，连同位置一起交给 [onCreated]。
 */
@Composable
private fun rememberExporter(format: ExportFormat, onCreated: (Uri, String) -> Unit, fileName: () -> String?): () -> Unit {
    var launchedName by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { uri ->
        if (uri != null) onCreated(uri, launchedName)
    }
    return {
        fileName()?.let { name ->
            launchedName = name
            launcher.launch(name)
        }
    }
}

/** 对话列表。进入页面时滚到最后一条；用户发了消息也滚到最后一条，看得到模型的回复。 */
@Composable
private fun Conversation(
    state: FlowUiState,
    modifier: Modifier = Modifier,
    onSuggestion: (String) -> Unit,
    onRetry: () -> Unit,
    onAdjust: (MeasureId, Double) -> Unit,
    onSaveProfile: () -> Unit,
    onPickImage: () -> Unit,
    onSketch: () -> Unit,
    onExport: (ExportFormat) -> Unit,
) {
    val listState = rememberLazyListState()
    val lastUser = state.messages.lastOrNull { it.role == FlowRole.USER }
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(state.messages.size, state.busy) {
        if (state.messages.isEmpty()) return@LaunchedEffect
        // 在量体卡上加减引出的那一轮不滚，正在调整的卡片留在原处；刚进入页面时不受这条限制
        if (!arrived || lastUser?.viaModule != true) listState.animateScrollToItem(state.messages.lastIndex)
        arrived = true
    }

    // 快捷回复只显示在最后一条模型回复下面
    val lastReply = state.messages.lastOrNull { it.role == FlowRole.ASSISTANT && !it.error }?.id
    // 同一种数据卡只完整显示最后一张，之前的收成一行，免得对话被长表格撑满
    val lastMeasurements = state.messages.lastOrNull { it.card?.measurements != null && !it.viaModule }?.id
    // 制版数据卡显示的是当前最新的制版数据，只留最后给出的那一张
    val lastPattern = state.messages.lastOrNull { it.card?.pattern != null && !it.viaModule }?.id
    // 三维试穿卡挂在试穿、保存阶段最后一条说完的回复上。回复还在生成时它留在上一条回复上，三维视图不会先消失再出现
    val tryOnHost = if (state.stage == FlowStage.TRYON || state.stage == FlowStage.DONE) {
        state.messages.lastOrNull { it.role == FlowRole.ASSISTANT && !it.error && !it.streaming }?.id
    } else {
        null
    }
    // 保存卡只挂在保存环节最后一条说完的回复上，只留一张：之后在对话里继续改衣服，新的回复不会再长出第二张。
    // 模型列出过格式就用它列的；一次都没列过时给出全部四种，全部完成后总有地方可以保存。
    val saveHost = if (state.stage == FlowStage.DONE) tryOnHost else null
    val saveFormats = state.exports.ifEmpty { ExportFormat.entries.map { it.key } }
    // 资料卡在资料阶段固定挂在最后一条回复下面（模型没给资料卡时也能直接填写），之后只留最后给出的那张
    val lastProfile = if (state.stage == FlowStage.INFO) {
        lastReply
    } else {
        state.messages.lastOrNull { it.card?.profile != null && !it.viaModule }?.id
    }

    val context = CardContext(
        profile = state.profile,
        userProfile = state.userProfile,
        profileEditable = state.stage == FlowStage.INFO,
        measureEditable = state.stage == FlowStage.MEASURE,
        sync = state.measureSync,
        onSuggestion = onSuggestion,
        onAdjust = onAdjust,
        onRetry = onRetry,
        onSaveProfile = onSaveProfile,
        patternEditable = state.stage == FlowStage.PATTERN,
        onPickImage = onPickImage,
        onSketch = onSketch,
        onExport = onExport,
        exporting = state.exporting,
        exportNotice = state.exportNotice,
        exportFailed = state.exportFailed,
    )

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
                // 完整显示的卡片上是当前最新的数据，在卡片上改过的也在这里
                profileModule = state.profile.takeIf { message.id == lastProfile && message.role == FlowRole.ASSISTANT },
                measureModule = state.measurements.takeIf { message.id == lastMeasurements },
                patternModule = state.pattern.takeIf { message.id == lastPattern && message.role == FlowRole.ASSISTANT },
                // 定款式的两种方式只挂在制版阶段最后一条回复上
                patternActions = state.stage == FlowStage.PATTERN && message.id == lastReply,
                body = state.measurements,
                tryOn = state.pattern.takeIf { message.id == tryOnHost },
                save = saveFormats.takeIf { message.id == saveHost && message.role == FlowRole.ASSISTANT },
                context = context,
            )
        }
    }
}

@Composable
private fun MessageItem(
    message: FlowMessage,
    withSuggestions: Boolean,
    /** 该完整显示资料卡的那条回复拿到当前的资料，其它回复拿到 null。 */
    profileModule: FlowProfile?,
    /** 该完整显示量体数据卡的那条回复拿到当前的量体数据，其它回复拿到 null。 */
    measureModule: BodyMeasurements?,
    /** 该完整显示制版数据卡的那条回复拿到当前的制版数据，其它回复拿到 null。 */
    patternModule: FlowPattern?,
    /** 在这条回复上给出定款式的两种方式。 */
    patternActions: Boolean,
    /** 当前的量体数据，画展开图和三维试穿用。 */
    body: BodyMeasurements?,
    /** 该挂三维试穿卡的那条回复拿到当前的制版数据，其它回复拿到 null。 */
    tryOn: FlowPattern?,
    /** 该挂保存卡的那条回复拿到可以保存的格式，其它回复拿到 null。 */
    save: List<String>?,
    context: CardContext,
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
            // 卡里的格式列表不算内容：保存卡只挂在保存环节的最后一条回复上（[save]）
            val hasCard = card != null && (card.profile != null || card.measurements != null || card.pattern != null)
            val hasActions = patternActions && patternModule == null
            if (!message.streaming && !message.error && (hasCard || profileModule != null || patternModule != null || tryOn != null || save != null || hasActions)) {
                Spacer(Modifier.height(8.dp))
                FlowCardView(
                    card = card ?: FlowCard(),
                    profile = profileModule,
                    measurements = measureModule,
                    pattern = patternModule,
                    body = body,
                    tryOn = tryOn,
                    save = save,
                    patternActions = patternActions,
                    // 在量体卡上加减引出的回复不提示「最新结果在下方」：卡片就在它上面
                    collapsed = !message.viaModule,
                    context = context,
                )
            }
            if (message.error) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = context.onRetry) { Text("重试") }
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
                        ChatSuggestionChip(suggestion, onClick = { context.onSuggestion(suggestion) })
                    }
                }
            }
        }
    }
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
