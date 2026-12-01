package com.netscope.watcher.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.netscope.watcher.ui.screens.appdetails.AppDetailsScreen
import com.netscope.watcher.ui.screens.apps.AppsScreen
import com.netscope.watcher.ui.screens.dashboard.DashboardScreen
import com.netscope.watcher.ui.screens.livetraffic.LiveTrafficScreen
import com.netscope.watcher.ui.screens.networks.NetworkDetailScreen
import com.netscope.watcher.ui.screens.networks.NetworksScreen
import com.netscope.watcher.ui.screens.onboarding.OnboardingScreen
import com.netscope.watcher.ui.screens.settings.SettingsScreen
import com.netscope.watcher.ui.screens.statistics.StatisticsScreen

enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    Dashboard("dashboard", "Home", Icons.Rounded.Dashboard),
    Apps("apps", "Apps", Icons.Rounded.Apps),
    Networks("networks", "Networks", Icons.Rounded.Router),
    Live("live", "Live", Icons.Rounded.Speed),
    Stats("stats", "Stats", Icons.Rounded.BarChart),
    Settings("settings", "Settings", Icons.Rounded.Settings)
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val APP_DETAILS = "app_details/{appId}"
    const val NETWORK_DETAILS = "network_details/{networkId}"

    fun appDetails(appId: Long) = "app_details/$appId"
    fun networkDetails(networkId: Long) = "network_details/$networkId"
}

@Composable
fun NetScopeRootNav(
    onboardingCompleted: Boolean,
    onCompleteOnboarding: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val showBottomBar = TopDestination.entries.any { it.route == currentRoute }
    val startRoute = if (onboardingCompleted) TopDestination.Dashboard.route else Routes.ONBOARDING

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopDestination.entries.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(TopDestination.Dashboard.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = {
                                Text(
                                    text = dest.label,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startRoute,
            modifier = Modifier.padding(padding)
        ) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onContinue = {
                        onCompleteOnboarding()
                        navController.navigate(TopDestination.Dashboard.route) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                        }
                    }
                )
            }

            composable(TopDestination.Dashboard.route) {
                DashboardScreen(
                    onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) },
                    onOpenNetworkDetails = { netId -> navController.navigate(Routes.networkDetails(netId)) },
                    onOpenPermissionsSetup = { navController.navigate(Routes.ONBOARDING) }
                )
            }

            composable(TopDestination.Apps.route) {
                AppsScreen(
                    onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) }
                )
            }

            composable(TopDestination.Networks.route) {
                NetworksScreen(
                    onOpenNetworkDetails = { netId -> navController.navigate(Routes.networkDetails(netId)) }
                )
            }

            composable(TopDestination.Live.route) {
                LiveTrafficScreen(
                    onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) }
                )
            }

            composable(TopDestination.Stats.route) {
                StatisticsScreen(
                    onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) },
                    onOpenNetworkDetails = { netId -> navController.navigate(Routes.networkDetails(netId)) }
                )
            }

            composable(TopDestination.Settings.route) {
                SettingsScreen(
                    onOpenOnboarding = { navController.navigate(Routes.ONBOARDING) }
                )
            }

            composable(
                route = Routes.APP_DETAILS,
                arguments = listOf(navArgument("appId") { type = NavType.LongType })
            ) {
                AppDetailsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenNetworkDetails = { netId -> navController.navigate(Routes.networkDetails(netId)) }
                )
            }

            composable(
                route = Routes.NETWORK_DETAILS,
                arguments = listOf(navArgument("networkId") { type = NavType.LongType })
            ) {
                NetworkDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) }
                )
            }
        }
    }
}
