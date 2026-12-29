package com.shroud.crossprofile.ui.navigation

import com.shroud.crossprofile.ui.components.CrossProfileIcons

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.ui.screens.AboutScreen
import com.shroud.crossprofile.ui.screens.BubbleSettingsScreen
import com.shroud.crossprofile.ui.screens.HistoryScreen
import com.shroud.crossprofile.ui.screens.HomeScreen
import com.shroud.crossprofile.ui.screens.OnDeviceModelsScreen
import com.shroud.crossprofile.ui.screens.ProcessingScreen
import com.shroud.crossprofile.ui.screens.ProvidersScreen
import com.shroud.crossprofile.ui.screens.SettingsScreen

object Routes {
    const val HOME = "home"
    const val PROCESSING = "processing"
    const val HISTORY = "history"
    const val PROVIDERS = "providers"
    const val BUBBLE = "bubble"
    const val SETTINGS = "settings"
    const val ON_DEVICE_MODELS = "on_device_models"
    const val ABOUT = "about"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val TOP_LEVEL_TABS = listOf(
    BottomNavTab(Routes.HOME, "Home", Icons.Rounded.Home),
    BottomNavTab(Routes.HISTORY, "History", CrossProfileIcons.History),
    BottomNavTab(Routes.PROVIDERS, "Providers", CrossProfileIcons.AutoAwesome),
    BottomNavTab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings)
)

@Composable
fun CrossProfileNavHost(
    app: CrossProfileApp,
    prefs: UserPreferences,
    pendingNavigationRoute: String?,
    onPendingNavigationConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    LaunchedEffect(pendingNavigationRoute) {
        if (!pendingNavigationRoute.isNullOrBlank()) {
            navController.navigate(pendingNavigationRoute) {
                launchSingleTop = true
            }
            onPendingNavigationConsumed()
        }
    }

    val showBottomBar = currentRoute in TOP_LEVEL_TABS.map { it.route }

    fun navigateToTab(targetRoute: String) {
        if (currentRoute == targetRoute) return
        if (targetRoute == Routes.HOME) {
            val popped = navController.popBackStack(Routes.HOME, inclusive = false)
            if (!popped) {
                navController.navigate(Routes.HOME) {
                    popUpTo(navController.graph.startDestinationId) {
                        inclusive = false
                        saveState = false
                    }
                    launchSingleTop = true
                    restoreState = false
                }
            }
        } else {
            navController.navigate(targetRoute) {
                popUpTo(Routes.HOME) {
                    inclusive = false
                    saveState = false
                }
                launchSingleTop = true
                restoreState = false
            }
        }
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TOP_LEVEL_TABS.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    app = app,
                    prefs = prefs,
                    onOpenProviders = { navigateToTab(Routes.PROVIDERS) },
                    onOpenBubble = { navController.navigate(Routes.BUBBLE) { launchSingleTop = true } },
                    onOpenHistory = { navigateToTab(Routes.HISTORY) },
                    onOpenProcessing = { navController.navigate(Routes.PROCESSING) { launchSingleTop = true } },
                    onOpenSettings = { navigateToTab(Routes.SETTINGS) }
                )
            }
            composable(Routes.PROCESSING) {
                ProcessingScreen(
                    app = app,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.HISTORY) {
                HistoryScreen(app = app)
            }
            composable(Routes.PROVIDERS) {
                ProvidersScreen(
                    app = app,
                    prefs = prefs
                )
            }
            composable(Routes.BUBBLE) {
                BubbleSettingsScreen(
                    app = app,
                    prefs = prefs,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    app = app,
                    prefs = prefs,
                    onOpenProviders = { navigateToTab(Routes.PROVIDERS) },
                    onOpenBubble = { navController.navigate(Routes.BUBBLE) { launchSingleTop = true } },
                    onOpenOnDeviceModels = { navController.navigate(Routes.ON_DEVICE_MODELS) { launchSingleTop = true } },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) { launchSingleTop = true } }
                )
            }
            composable(Routes.ON_DEVICE_MODELS) {
                OnDeviceModelsScreen(
                    app = app,
                    prefs = prefs,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.ABOUT) {
                AboutScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
