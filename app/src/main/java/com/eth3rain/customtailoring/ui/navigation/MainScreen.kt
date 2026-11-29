package com.eth3rain.customtailoring.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

/** 应用外壳：底部导航、全局 AI 助手入口和页面路由。 */
@Composable
fun MainScreen() {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTopLevel = currentRoute in Routes.topLevel

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                AnimatedVisibility(
                    visible = isTopLevel,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                            topLevelDestinations.forEach { destination ->
                                val selected = currentRoute == destination.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navController.navigateTopLevel(destination.route) },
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
                }
            },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = isTopLevel,
                    enter = scaleIn() + fadeIn(),
                    exit = scaleOut() + fadeOut(),
                ) {
                    ExtendedFloatingActionButton(
                        onClick = { navController.navigate(Routes.AGENT) },
                        icon = { Icon(Icons.Outlined.SmartToy, contentDescription = null) },
                        text = { Text("AI 助手") },
                        // 悬浮按钮的文字不会自动进入无障碍树，这里显式补上
                        modifier = Modifier.semantics { contentDescription = "打开 AI 助手" },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            },
            floatingActionButtonPosition = FabPosition.End,
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                enterTransition = { fadeIn(androidx.compose.animation.core.tween(220)) },
                exitTransition = { fadeOut(androidx.compose.animation.core.tween(160)) },
                popEnterTransition = { fadeIn(androidx.compose.animation.core.tween(220)) },
                popExitTransition = { fadeOut(androidx.compose.animation.core.tween(160)) },
            ) {
                composable(Routes.HOME) {
                    HomeScreen(onNavigate = navController::navigate)
                }
                composable(Routes.RECORDS) {
                    RecordsScreen(
                        onOpen = { navController.navigate(Routes.recordDetail(it)) },
                        onCreate = { navController.navigate(Routes.measure()) },
                    )
                }
                composable(Routes.MODELS) {
                    ModelsScreen()
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen()
                }
                composable(
                    route = Routes.MEASURE,
                    arguments = listOf(navArgument("recordId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { entry ->
                    MeasureScreen(
                        recordId = entry.arguments?.getString("recordId"),
                        onBack = { navController.popBackStack() },
                        onDone = { recordId ->
                            navController.navigate(Routes.pattern(recordId)) {
                                popUpTo(Routes.HOME)
                            }
                        },
                        onOpenModels = { navController.navigateTopLevel(Routes.MODELS) },
                        onOpenSettings = { navController.navigateTopLevel(Routes.SETTINGS) },
                    )
                }
                composable(
                    route = Routes.PATTERN,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    PatternScreen(
                        recordId = entry.arguments?.getString("recordId").orEmpty(),
                        onBack = { navController.popBackStack() },
                        onTryOn = { navController.navigate(Routes.tryOn(it)) },
                        onOpenModels = { navController.navigateTopLevel(Routes.MODELS) },
                        onOpenSettings = { navController.navigateTopLevel(Routes.SETTINGS) },
                    )
                }
                composable(
                    route = Routes.TRY_ON,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    TryOnScreen(
                        recordId = entry.arguments?.getString("recordId").orEmpty(),
                        onBack = { navController.popBackStack() },
                        onGoPattern = { navController.navigate(Routes.pattern(it)) },
                    )
                }
                composable(
                    route = Routes.RECORD_DETAIL,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    RecordDetailScreen(
                        recordId = entry.arguments?.getString("recordId").orEmpty(),
                        onBack = { navController.popBackStack() },
                        onMeasure = { navController.navigate(Routes.measure(it)) },
                        onPattern = { navController.navigate(Routes.pattern(it)) },
                        onTryOn = { navController.navigate(Routes.tryOn(it)) },
                    )
                }
                composable(Routes.AGENT) {
                    AgentScreen(
                        onClose = { navController.popBackStack() },
                        onNavigate = { navController.navigate(it) },
                        onNavigateTopLevel = { navController.navigateTopLevel(it) },
                        onOpenSettings = { navController.navigateTopLevel(Routes.SETTINGS) },
                    )
                }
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
