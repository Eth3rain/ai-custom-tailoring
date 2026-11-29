package com.eth3rain.customtailoring.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.eth3rain.customtailoring.ui.agent.AgentScreen
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.home.HomeScreen
import com.eth3rain.customtailoring.ui.measure.MeasureScreen
import com.eth3rain.customtailoring.ui.models.ModelsScreen
import com.eth3rain.customtailoring.ui.pattern.PatternScreen
import com.eth3rain.customtailoring.ui.records.RecordDetailScreen
import com.eth3rain.customtailoring.ui.records.RecordsScreen
import com.eth3rain.customtailoring.ui.settings.SettingsScreen
import com.eth3rain.customtailoring.ui.tryon.TryOnScreen

private class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(Routes.HOME, "工作台", Icons.Outlined.Home, Icons.Filled.Home),
    TopLevelDestination(Routes.RECORDS, "记录", Icons.Outlined.History, Icons.Filled.History),
    TopLevelDestination(Routes.MODELS, "模型", Icons.Outlined.Memory, Icons.Filled.Memory),
    TopLevelDestination(Routes.SETTINGS, "设置", Icons.Outlined.Settings, Icons.Filled.Settings),
)

/**
 * 应用外壳。导航分两层：
 *
 * - 外层管详情页。标签页面在最底下，量体、制版、试穿、AI 助手等详情页在它上面整屏滑入滑出。
 *   这样进出详情页时，底部导航栏随标签页面一起移动，不会在原地伸缩挤压页面。
 * - 内层管四个标签页，之间只做淡入淡出。
 *
 * 返回手势进行中时页面跟着手指滑动，松手后从当前位置继续滑完，两段用的是同一套过渡。
 */
@Composable
fun MainScreen() {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    // 「要切到哪个标签页」的请求。AI 助手在详情页里发起切换时，需要先退回标签页面再切换。
    var pendingTab by rememberSaveable { mutableStateOf<String?>(null) }

    fun openTab(route: String) {
        pendingTab = route
        navController.popBackStack(route = Routes.MAIN, inclusive = false)
    }

    fun back() {
        navController.popBackStack()
    }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.MAIN,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { pagePushEnter() },
                exitTransition = { pagePushExit() },
                popEnterTransition = { pagePopEnter() },
                popExitTransition = { pagePopExit() },
                // 手势进行中沿手势方向滑动；这些过渡和松手后的返回过渡是同一套，衔接处没有跳变
                predictivePopEnterTransition = { swipeEdge -> pagePopEnter(swipeEdge) },
                predictivePopExitTransition = { swipeEdge -> pagePopExit(swipeEdge) },
            ) {
                composable(Routes.MAIN) {
                    MainTabsScreen(
                        pendingTab = pendingTab,
                        onTabConsumed = { pendingTab = null },
                        onOpenDetail = navController::navigate,
                    )
                }

                composable(
                    route = Routes.MEASURE,
                    arguments = listOf(navArgument("recordId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { entry ->
                    Page {
                        MeasureScreen(
                            recordId = entry.arguments?.getString("recordId"),
                            onBack = ::back,
                            onDone = { recordId ->
                                navController.navigate(Routes.pattern(recordId)) {
                                    popUpTo(Routes.MAIN)
                                }
                            },
                            onOpenModels = { openTab(Routes.MODELS) },
                            onOpenSettings = { openTab(Routes.SETTINGS) },
                        )
                    }
                }

                composable(
                    route = Routes.PATTERN,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        PatternScreen(
                            recordId = entry.arguments?.getString("recordId").orEmpty(),
                            onBack = ::back,
                            onTryOn = { navController.navigate(Routes.tryOn(it)) },
                            onOpenModels = { openTab(Routes.MODELS) },
                            onOpenSettings = { openTab(Routes.SETTINGS) },
                        )
                    }
                }

                composable(
                    route = Routes.TRY_ON,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    TryOnScreen(
                        recordId = entry.arguments?.getString("recordId").orEmpty(),
                        onBack = ::back,
                        onGoPattern = { navController.navigate(Routes.pattern(it)) },
                    )
                }

                composable(
                    route = Routes.RECORD_DETAIL,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        RecordDetailScreen(
                            recordId = entry.arguments?.getString("recordId").orEmpty(),
                            onBack = ::back,
                            onMeasure = { navController.navigate(Routes.measure(it)) },
                            onPattern = { navController.navigate(Routes.pattern(it)) },
                            onTryOn = { navController.navigate(Routes.tryOn(it)) },
                        )
                    }
                }

                composable(Routes.AGENT) {
                    Page {
                        AgentScreen(
                            onClose = ::back,
                            onNavigate = navController::navigate,
                            onNavigateTopLevel = ::openTab,
                            onOpenSettings = { openTab(Routes.SETTINGS) },
                        )
                    }
                }
            }

            // 提示条盖在最上层，标签页面和详情页都能用
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
    }
}

/** 详情页的不透明底色。页面滑动时不会透出下面的页面。 */
@Composable
private fun Page(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) { content() }
}

/** 四个底部标签页，连同底部导航栏和 AI 助手按钮。 */
@Composable
private fun MainTabsScreen(
    pendingTab: String?,
    onTabConsumed: () -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val tabController = rememberNavController()
    val currentEntry by tabController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route

    LaunchedEffect(pendingTab) {
        val target = pendingTab ?: return@LaunchedEffect
        tabController.navigateTopLevel(target)
        onTabConsumed()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    topLevelDestinations.forEach { destination ->
                        val selected = currentRoute == destination.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { tabController.navigateTopLevel(destination.route) },
                            icon = {
                                Icon(
                                    if (selected) destination.selectedIcon else destination.icon,
                                    contentDescription = null,
                                )
                            },
                            label = {
                                Text(
                                    destination.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onOpenDetail(Routes.AGENT) },
                icon = { Icon(Icons.Outlined.SmartToy, contentDescription = null) },
                text = { Text("AI 助手") },
                // 悬浮按钮的文字不会自动进入无障碍树，这里显式补上
                modifier = Modifier.semantics { contentDescription = "打开 AI 助手" },
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        },
        floatingActionButtonPosition = FabPosition.End,
    ) { innerPadding ->
        NavHost(
            navController = tabController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            enterTransition = { tabFadeIn() },
            exitTransition = { tabFadeOut() },
            popEnterTransition = { tabFadeIn() },
            popExitTransition = { tabFadeOut() },
            predictivePopEnterTransition = { tabFadeIn() },
            predictivePopExitTransition = { tabFadeOut() },
        ) {
            composable(Routes.HOME) {
                HomeScreen(onNavigate = onOpenDetail)
            }
            composable(Routes.RECORDS) {
                RecordsScreen(
                    onOpen = { onOpenDetail(Routes.recordDetail(it)) },
                    onCreate = { onOpenDetail(Routes.measure()) },
                )
            }
            composable(Routes.MODELS) {
                ModelsScreen()
            }
            composable(Routes.SETTINGS) {
                SettingsScreen()
            }
        }
    }
}

private fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
