package com.eth3rain.customtailoring.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eth3rain.customtailoring.TailoringApp
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 取得当前应用的依赖容器。 */
@Composable
fun appContainer(): AppContainer =
    (LocalContext.current.applicationContext as TailoringApp).container

/**
 * 用一个固定的构造函数创建 ViewModel。
 * 必须是 public，因为内联函数 [appViewModel] 要直接调用它的构造函数。
 */
class InstanceFactory(
    private val creator: () -> ViewModel,
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(
        modelClass: kotlin.reflect.KClass<T>,
        extras: androidx.lifecycle.viewmodel.CreationExtras,
    ): T = creator() as T
}

/** 用依赖容器创建 ViewModel。 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM,
): VM {
    val container = appContainer()
    return viewModel(key = key, factory = InstanceFactory { create(container) })
}

/**
 * 现在的账户能不能在社区里发帖、关注、点赞、评论（只有云端账户能，本地账户只能浏览）。
 * 社区的各个页面共用这一个判断。账户文件还没读到时先按「不能」算，读到后自动更新。
 * 页面没有收集它的时候也要跟着变（ViewModel 里的操作也靠它把关），所以一直在听着账户的变化。
 */
fun AppContainer.communityAccess(scope: CoroutineScope): StateFlow<Boolean> {
    // 一打开应用就进了社区页时，账户文件可能还没读过：在这里读一次
    scope.launch { account.ensureLoaded() }
    return account.state
        .map { CommunityAccess.canInteract(it) }
        .stateIn(scope, SharingStarted.Eagerly, CommunityAccess.canInteract(account.state.value))
}
