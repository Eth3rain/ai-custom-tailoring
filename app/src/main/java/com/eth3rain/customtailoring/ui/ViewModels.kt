package com.eth3rain.customtailoring.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eth3rain.customtailoring.TailoringApp
import com.eth3rain.customtailoring.di.AppContainer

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
