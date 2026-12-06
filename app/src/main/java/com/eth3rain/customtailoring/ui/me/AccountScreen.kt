package com.eth3rain.customtailoring.ui.me

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.AccountState
import com.eth3rain.customtailoring.domain.AccountInput
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.BoundTextField
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** 账户页当前显示哪一块。 */
enum class AccountPanel { LOCAL, REGISTER, LOGIN, CLOUD }

data class AccountUiState(
    val panel: AccountPanel = AccountPanel.LOCAL,
    val nickname: String = "",
    val email: String = "",
    val password: String = "",
    val confirm: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    /** 没有配置服务地址，注册的账户只保存在这台手机上。 */
    val usesDemo: Boolean = false,
    /** 既没有服务地址也没开演示模式，云端账户用不了，需要去设置页。 */
    val serviceMissing: Boolean = false,
)

class AccountViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    val account: StateFlow<AccountState> = container.account.state

    private val _notices = Channel<String>(Channel.BUFFERED)

    /** 只显示一次的提示，例如「登录成功」。 */
    val notices: Flow<String> = _notices.receiveAsFlow()

    init {
        viewModelScope.launch {
            container.account.ensureLoaded()
            val settings = container.settings.settings.first()
            _state.value = _state.value.copy(
                panel = if (container.account.state.value.isCloud) AccountPanel.CLOUD else AccountPanel.LOCAL,
                usesDemo = !settings.cloudConfigured && settings.demoMode,
                serviceMissing = !settings.cloudConfigured && !settings.demoMode,
            )
        }
    }

    fun show(panel: AccountPanel) {
        _state.value = _state.value.copy(panel = panel, error = null)
    }

    fun setNickname(value: String) {
        _state.value = _state.value.copy(nickname = value)
    }

    fun setEmail(value: String) {
        _state.value = _state.value.copy(email = value)
    }

    fun setPassword(value: String) {
        _state.value = _state.value.copy(password = value)
    }

    fun setConfirm(value: String) {
        _state.value = _state.value.copy(confirm = value)
    }

    fun submit() {
        val current = _state.value
        val registering = current.panel == AccountPanel.REGISTER
        if (current.busy || (!registering && current.panel != AccountPanel.LOGIN)) return
        val problem = if (registering) {
            AccountInput.validateRegister(current.nickname, current.email, current.password, current.confirm)
        } else {
            AccountInput.validateLogin(current.email, current.password)
        }
        if (problem != null) {
            _state.value = current.copy(error = problem)
            return
        }
        _state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                // 登录后昵称跟着账户走，社区和「我的」里显示的都是账户上的名字
                val session = if (registering) {
                    container.account.register(current.nickname, current.email, current.password)
                        .also { _notices.send("注册成功，已登录云端账户") }
                } else {
                    container.account.login(current.email, current.password)
                        .also { _notices.send("登录成功") }
                }
                container.profile.update { it.copy(nickname = session.nickname) }
                _state.value = _state.value.copy(busy = false, panel = AccountPanel.CLOUD, password = "", confirm = "")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(busy = false, error = e.message ?: "连接失败，请稍后再试")
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            container.account.logout()
            _state.value = _state.value.copy(panel = AccountPanel.LOCAL, email = "", password = "", confirm = "")
            _notices.send("已退出登录，回到本地账户")
        }
    }
}

/** 账户页：默认是本地账户；注册或登录云端账户是选填的。 */
@Composable
fun AccountScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm: AccountViewModel = appViewModel { AccountViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current

    LaunchedEffect(vm) {
        vm.notices.collect { snackbar.showSnackbar(it) }
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = "账户", onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(12.dp))
            AccountCard(account)
            Spacer(Modifier.height(20.dp))

            when (state.panel) {
                AccountPanel.LOCAL -> LocalPanel(
                    state = state,
                    onRegister = { vm.show(AccountPanel.REGISTER) },
                    onLogin = { vm.show(AccountPanel.LOGIN) },
                )

                AccountPanel.REGISTER, AccountPanel.LOGIN -> FormPanel(
                    state = state,
                    onPanel = vm::show,
                    onNickname = vm::setNickname,
                    onEmail = vm::setEmail,
                    onPassword = vm::setPassword,
                    onConfirm = vm::setConfirm,
                    onSubmit = vm::submit,
                )

                AccountPanel.CLOUD -> CloudPanel(onLogout = vm::logout)
            }

            state.error?.let { error ->
                Spacer(Modifier.height(12.dp))
                ErrorNotice(
                    text = error,
                    actionLabel = if (state.serviceMissing) "去设置" else null,
                    onAction = onOpenSettings,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 当前账户的类型和说明。 */
@Composable
private fun AccountCard(account: AccountState) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (account.isCloud) {
                    InfoChip(
                        text = "云端账户",
                        icon = Icons.Outlined.CloudDone,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    InfoChip("本地账户", icon = Icons.Outlined.Person)
                }
            }
            Spacer(Modifier.height(10.dp))
            val session = account.session
            if (session != null) {
                Text(session.nickname, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(2.dp))
                Text(
                    session.email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text("未登录云端账户", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "不登录也能量体、制版、试穿、保存和浏览社区。个人资料和量体记录都保存在这台手机上。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LocalPanel(state: AccountUiState, onRegister: () -> Unit, onLogin: () -> Unit) {
    Text("云端账户（选填）", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(
        "注册后换一台手机也能登录同一个账户。要在社区发动态、关注、点赞和评论，需要云端账户。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.usesDemo) {
        Spacer(Modifier.height(4.dp))
        Text(
            "还没有配置服务地址，现在注册的账户只保存在这台手机上。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
    Spacer(Modifier.height(16.dp))
    Button(onClick = onRegister, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("注册云端账户") }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = onLogin, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("已有账户，登录") }
}

/** 注册和登录共用的表单，顶部用分段按钮切换。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormPanel(
    state: AccountUiState,
    onPanel: (AccountPanel) -> Unit,
    onNickname: (String) -> Unit,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val registering = state.panel == AccountPanel.REGISTER

    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        val options = listOf(AccountPanel.REGISTER to "注册", AccountPanel.LOGIN to "登录")
        options.forEachIndexed { index, (panel, label) ->
            SegmentedButton(
                selected = state.panel == panel,
                onClick = { onPanel(panel) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                label = { Text(label) },
            )
        }
    }
    Spacer(Modifier.height(16.dp))

    if (registering) {
        BoundTextField(value = state.nickname, onValueChange = onNickname, label = "昵称")
        Spacer(Modifier.height(12.dp))
    }
    BoundTextField(
        value = state.email,
        onValueChange = onEmail,
        label = "邮箱",
        keyboardType = KeyboardType.Email,
    )
    Spacer(Modifier.height(12.dp))
    PasswordField(value = state.password, label = "密码", onChange = onPassword)
    if (registering) {
        Spacer(Modifier.height(12.dp))
        PasswordField(value = state.confirm, label = "确认密码", onChange = onConfirm)
    }
    Spacer(Modifier.height(20.dp))
    Button(onClick = onSubmit, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (state.busy) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(if (registering) "注册并登录" else "登录云端账户")
        }
    }
}

@Composable
private fun CloudPanel(onLogout: () -> Unit) {
    Text("已登录云端账户", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(
        "换手机时登录同一个账户即可。退出后回到本地账户，本机的资料和记录不受影响。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("退出登录") }
}

/** 密码框：默认隐藏内容，右侧按钮切换是否明文显示。 */
@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    BoundTextField(
        value = value,
        onValueChange = onChange,
        label = label,
        keyboardType = KeyboardType.Password,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            IconButton(onClick = { show = !show }) {
                Icon(
                    if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (show) "隐藏密码" else "显示密码",
                )
            }
        },
    )
}
