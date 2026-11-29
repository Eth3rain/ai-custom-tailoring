package com.eth3rain.customtailoring.ui.settings

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.ThemeMode
import com.eth3rain.customtailoring.data.remote.ConnectionTester
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.InferenceModeSelector
import com.eth3rain.customtailoring.ui.components.ScreenTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 「测试连接」的状态。 */
sealed interface TestState {
    data object Idle : TestState
    data object Running : TestState
    data class Done(val ok: Boolean, val message: String) : TestState
}

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _cloudTest = MutableStateFlow<TestState>(TestState.Idle)
    val cloudTest: StateFlow<TestState> = _cloudTest.asStateFlow()

    private val _agentTest = MutableStateFlow<TestState>(TestState.Idle)
    val agentTest: StateFlow<TestState> = _agentTest.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun testCloud() {
        runTest(_cloudTest) { container.connectionTester.testCloud(settings.value.cloudBaseUrl) }
    }

    fun testAgent() {
        runTest(_agentTest) {
            container.connectionTester.testAgent(settings.value.agentBaseUrl, settings.value.agentApiKey)
        }
    }

    private fun runTest(
        target: MutableStateFlow<TestState>,
        block: suspend () -> ConnectionTester.Result,
    ) {
        target.value = TestState.Running
        viewModelScope.launch {
            target.value = when (val result = block()) {
                is ConnectionTester.Result.Ok -> TestState.Done(ok = true, message = result.message)
                is ConnectionTester.Result.Failed -> TestState.Done(ok = false, message = result.message)
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val vm: SettingsViewModel = appViewModel { SettingsViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val cloudTest by vm.cloudTest.collectAsStateWithLifecycle()
    val agentTest by vm.agentTest.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item { ScreenTitle(title = "设置", subtitle = "推理方式、服务地址与外观") }

        item { SettingsSection("外观") }
        item {
            SettingRow(
                title = "主题",
                subtitle = "深色模式更适合夜间使用",
                trailing = {
                    ThemeModeSelector(
                        mode = settings.themeMode,
                        onChange = { mode -> vm.update { it.copy(themeMode = mode) } },
                    )
                },
            )
        }
        item {
            SettingSwitch(
                title = "跟随壁纸取色",
                subtitle = "Android 12 及以上可用，关闭后使用品牌配色",
                checked = settings.dynamicColor,
                onCheckedChange = { value -> vm.update { it.copy(dynamicColor = value) } },
            )
        }

        item { SettingsSection("推理") }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("默认推理方式", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                InferenceModeSelector(
                    mode = settings.inferenceMode,
                    onModeChange = { mode -> vm.update { it.copy(inferenceMode = mode) } },
                )
            }
        }
        item {
            SettingSwitch(
                title = "演示模式",
                subtitle = "本地模型未下载、云端也未配置时，用演示数据走通全部流程",
                checked = settings.demoMode,
                onCheckedChange = { value -> vm.update { it.copy(demoMode = value) } },
            )
        }
        item {
            SettingField(
                value = settings.cloudBaseUrl,
                onValueChange = { value -> vm.update { it.copy(cloudBaseUrl = value) } },
                label = "云端服务地址",
                placeholder = "https://api.example.com",
                trailing = {
                    TextButton(onClick = vm::testCloud, enabled = cloudTest != TestState.Running) { Text("测试") }
                },
            )
        }
        item { TestResult(cloudTest, Modifier.padding(horizontal = 20.dp)) }
        item {
            SettingField(
                value = settings.modelRegistryUrl,
                onValueChange = { value -> vm.update { it.copy(modelRegistryUrl = value) } },
                label = "模型清单地址（可选）",
                placeholder = "https://api.example.com/models.json",
                supportingText = "留空时使用应用内置的模型清单",
            )
        }

        item { SettingsSection("AI 助手") }
        item {
            SettingField(
                value = settings.agentBaseUrl,
                onValueChange = { value -> vm.update { it.copy(agentBaseUrl = value) } },
                label = "助手服务地址（OpenAI 兼容）",
                placeholder = "https://api.example.com/v1",
            )
        }
        item {
            ApiKeyField(
                value = settings.agentApiKey,
                onValueChange = { value -> vm.update { it.copy(agentApiKey = value) } },
                label = "API Key",
                placeholder = "sk-…",
            )
        }
        item {
            SettingField(
                value = settings.agentModel,
                onValueChange = { value -> vm.update { it.copy(agentModel = value) } },
                label = "模型名",
                placeholder = "由你的 Agent 服务决定",
                keyboardType = KeyboardType.Text,
                trailing = {
                    TextButton(onClick = vm::testAgent, enabled = agentTest != TestState.Running) { Text("测试") }
                },
            )
        }
        item { TestResult(agentTest, Modifier.padding(horizontal = 20.dp)) }

        item { SettingsSection("关于") }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("量体成衣 0.1.0", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "隐私说明：使用本地模型时，照片不会离开手机；使用云端模型或 AI 助手时，" +
                        "照片和身体数据会发送到你自己在上面配置的服务器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SettingRow(title = title, subtitle = subtitle, trailing = {
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeModeSelector(mode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    val labels = mapOf(ThemeMode.SYSTEM to "自动", ThemeMode.LIGHT to "浅色", ThemeMode.DARK to "深色")
    SingleChoiceSegmentedButtonRow {
        ThemeMode.entries.forEachIndexed { index, item ->
            SegmentedButton(
                selected = mode == item,
                onClick = { onChange(item) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                label = { Text(labels.getValue(item), maxLines = 1) },
            )
        }
    }
}

/**
 * 绑定到设置项的文本框。输入时立即写入，但只有未聚焦时才接收外部的新值，
 * 避免异步写盘回传时把正在输入的内容冲掉。
 */
@Composable
private fun SettingField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    keyboardType: KeyboardType = KeyboardType.Uri,
    trailing: (@Composable () -> Unit)? = null,
) {
    var text by rememberSaveable { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(value, focused) {
        if (!focused) text = value
    }

    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onValueChange(it)
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .onFocusChanged { focused = it.isFocused },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
        trailingIcon = trailing,
        supportingText = supportingText?.let { hint -> { Text(hint) } },
        shape = MaterialTheme.shapes.medium,
    )
}

/** API Key 输入框：默认隐藏内容，右侧按钮切换是否明文显示。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApiKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(value)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val latestValue by rememberUpdatedState(value)
    var show by rememberSaveable { mutableStateOf(false) }

    // 未聚焦时才接收外部的新值，避免写盘回传冲掉正在输入的内容
    LaunchedEffect(value, focused) {
        if (!focused && state.text.toString() != value) state.edit { replace(0, length, value) }
    }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != latestValue) onValueChange(text)
        }
    }

    val toggle: @Composable () -> Unit = {
        IconButton(onClick = { show = !show }) {
            Icon(
                if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = if (show) "隐藏 API Key" else "显示 API Key",
            )
        }
    }
    val fieldModifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 6.dp)

    if (show) {
        OutlinedTextField(
            state = state,
            modifier = fieldModifier,
            interactionSource = interactionSource,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = toggle,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            shape = MaterialTheme.shapes.medium,
        )
    } else {
        OutlinedSecureTextField(
            state = state,
            modifier = fieldModifier,
            interactionSource = interactionSource,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = toggle,
            shape = MaterialTheme.shapes.medium,
        )
    }
}

@Composable
private fun TestResult(state: TestState, modifier: Modifier = Modifier) {
    when (state) {
        TestState.Idle -> Unit
        TestState.Running -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("正在连接…", style = MaterialTheme.typography.bodySmall)
        }
        is TestState.Done -> Text(
            state.message,
            style = MaterialTheme.typography.bodySmall,
            color = if (state.ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
            modifier = modifier.padding(vertical = 4.dp),
        )
    }
}
