package com.eth3rain.customtailoring.ui.agent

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.domain.ActionType
import com.eth3rain.customtailoring.domain.AgentAction
import com.eth3rain.customtailoring.domain.InferenceMode
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction
import kotlinx.coroutines.launch

@Composable
fun AgentScreen(
    onClose: () -> Unit,
    onNavigate: (String) -> Unit,
    onNavigateTopLevel: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm: AgentViewModel = appViewModel(key = "agent") { AgentViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    var confirmAction by remember { mutableStateOf<AgentAction?>(null) }

    fun perform(action: AgentAction) {
        when (action.type) {
            ActionType.NAVIGATE -> {
                onClose()
                if (action.target == "measure") onNavigate("measure") else onNavigateTopLevel(action.target)
            }

            ActionType.SET_MODE -> {
                vm.setMode(action.target)
                val label = if (action.target.equals("cloud", true)) InferenceMode.CLOUD.label else InferenceMode.LOCAL.label
                scope.launch { snackbar.showSnackbar("已切换为「$label」") }
            }

            ActionType.CONTINUE_RECORD -> scope.launch {
                onClose()
                onNavigate(vm.continueRoute())
            }
        }
    }

    fun runAction(action: AgentAction) {
        if (action.type == ActionType.NAVIGATE && !vm.isKnownNavigateTarget(action.target)) {
            scope.launch { snackbar.showSnackbar("助手想去一个不存在的页面：${action.target}") }
            return
        }
        if (action.requiresConfirm) confirmAction = action else perform(action)
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        BackTopBar(
            title = "AI 助手",
            onBack = onClose,
            actions = {
                IconButton(onClick = vm::clear, enabled = state.messages.isNotEmpty()) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = "清空对话")
                }
            },
        )

        when {
            state.unavailableReason != null -> Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                ErrorNotice(
                    text = "${state.unavailableReason}。可以先在设置里填写服务地址和模型名，或者打开演示模式。",
                    actionLabel = state.unavailableAction?.let(::actionLabel),
                    onAction = { fixAction(state.unavailableAction, onOpenSettings, onOpenSettings) },
                )
            }

            state.gatewayKind != null -> Row(
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EngineBadge(state.gatewayKind!!)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.usedDemo) "当前是内置的演示助手" else "回答由你配置的服务生成",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val listState = rememberLazyListState()
        LaunchedEffect(state.messages.size, state.busy) {
            if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.messages.isEmpty()) {
                item { Welcome() }
            }
            items(state.messages, key = { it.id }) { message -> MessageRow(message, onAction = ::runAction) }
        }

        if (!state.busy) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestionsFor(state).forEach { suggestion ->
                    SuggestionChip(suggestion, onClick = { vm.send(suggestion) })
                }
                Spacer(Modifier.width(4.dp))
            }
        }

        InputBar(
            value = state.input,
            onValueChange = vm::setInput,
            onSend = { vm.send(state.input) },
            enabled = !state.busy,
        )
    }

    confirmAction?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text("助手的建议") },
            text = { Text("要执行「${action.label}」吗？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAction = null
                    perform(action)
                }) { Text("执行") }
            },
            dismissButton = { TextButton(onClick = { confirmAction = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun Welcome() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.SmartToy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("我是量体成衣的 AI 助手", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "可以问我怎么拍照、怎么选模型，也可以让我直接带你去做某一步。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MessageRow(message: ChatMessage, onAction: (AgentAction) -> Unit) {
    val fromUser = message.role == ChatRole.USER
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (fromUser) 18.dp else 4.dp,
                bottomEnd = if (fromUser) 4.dp else 18.dp,
            ),
            color = when {
                message.error -> MaterialTheme.colorScheme.errorContainer
                fromUser -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
            contentColor = when {
                message.error -> MaterialTheme.colorScheme.onErrorContainer
                fromUser -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = message.text.ifBlank { if (message.streaming) "…" else "" },
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (message.streaming) {
                    Spacer(Modifier.width(3.dp))
                    Text("▍", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        if (message.actions.isNotEmpty() && !message.streaming) {
            Spacer(Modifier.height(6.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start,
            ) {
                message.actions.forEach { action ->
                    OutlinedButton(onClick = { onAction(action) }) {
                        Icon(Icons.Outlined.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(action.label)
                    }
                }
            }
        }
    }
}

/** 自己画的快捷提问按钮，比组件库的 AssistChip 更省高度。 */
@Composable
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    enabled: Boolean,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 3.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("输入你的问题") },
                maxLines = 4,
                enabled = enabled,
                shape = MaterialTheme.shapes.large,
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onSend, enabled = enabled && value.isNotBlank()) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "发送",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
