package com.netscope.watcher.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.screens.appdetails.AppDetailsScreen
import com.netscope.watcher.ui.screens.apps.AppsScreen
import com.netscope.watcher.ui.screens.dashboard.DashboardScreen
import com.netscope.watcher.ui.screens.livegraph.LiveGraphScreen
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
    Settings("settings", "Settings", Icons.Rounded.Settings)
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val STATS = "stats"
    const val LIVE_GRAPH = "live_graph?epochDay={epochDay}"
    const val APP_DETAILS = "app_details/{appId}"
    const val NETWORK_DETAILS = "network_details/{networkId}"

    fun appDetails(appId: Long) = "app_details/$appId"
    fun networkDetails(networkId: Long) = "network_details/$networkId"
    fun liveGraph(epochDay: Long? = null) =
        if (epochDay != null) "live_graph?epochDay=$epochDay" else "live_graph?epochDay=-1"
}

private val AdaptiveContentMaxWidth = 1040.dp

/**
 * Root navigation shell.
 *
 * Phones (compact width) get the original bottom navigation bar. Tablets,
 * landscape phones and TVs (medium/expanded width) get a navigation rail, and
 * the content column is capped and centered so cards stay readable instead of
 * stretching across a large screen.
 */
@Composable
fun NetScopeRootNav(
    onboardingCompleted: Boolean,
    onCompleteOnboarding: () -> Unit,
    useNavigationRail: Boolean = false,
    isTv: Boolean = false
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val showChrome = TopDestination.entries.any { it.route == currentRoute }
    val startRoute = if (onboardingCompleted) TopDestination.Dashboard.route else Routes.ONBOARDING
    val railFocusRequester = remember { FocusRequester() }

    val navigateToTopLevel: (TopDestination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(TopDestination.Dashboard.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // On TV, give the D-pad an obvious starting point on the navigation rail.
    LaunchedEffect(isTv, showChrome, useNavigationRail) {
        if (isTv && showChrome && useNavigationRail) {
            runCatching { railFocusRequester.requestFocus() }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showChrome && !useNavigationRail) {
                Column {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        TopDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = {
                                    Text(
                                        text = dest.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                // Modern TVs rarely overscan, but keep a small safe margin so
                // rail labels and cards are never clipped by older panels.
                .then(
                    if (isTv) Modifier.padding(horizontal = 16.dp, vertical = 8.dp) else Modifier
                )
        ) {
            if (showChrome && useNavigationRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    windowInsets = WindowInsets(0, 0, 0, 0)
                ) {
                    // Scrollable so all six tabs stay reachable on short
                    // landscape phones as well as tall tablets and TVs.
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(Modifier.height(8.dp))
                            TopDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTopLevel(dest) },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier
                                        .netScopeFocusRing(RoundedCornerShape(16.dp))
                                        .then(
                                            if (isTv && selected) {
                                                Modifier.focusRequester(railFocusRequester)
                                            } else {
                                                Modifier
                                            }
                                        )
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
                VerticalDivider(
                    modifier = Modifier.fillMaxHeight(),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.TopCenter
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startRoute,
                    modifier = Modifier
                        .widthIn(max = AdaptiveContentMaxWidth)
                        .fillMaxWidth()
                        .fillMaxHeight()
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
                            onOpenAppsTab = { navigateToTopLevel(TopDestination.Apps) },
                            onOpenPermissionsSetup = { navController.navigate(Routes.ONBOARDING) },
                            onOpenLiveGraph = { epochDay -> navController.navigate(Routes.liveGraph(epochDay)) },
                            onOpenLimits = { navigateToTopLevel(TopDestination.Settings) }
                        )
                    }

                    composable(
                        route = Routes.LIVE_GRAPH,
                        arguments = listOf(
                            navArgument("epochDay") {
                                type = NavType.LongType
                                defaultValue = -1L
                            }
                        )
                    ) {
                        LiveGraphScreen(
                            onBack = { navController.popBackStack() },
                            onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) },
                            onOpenLimits = { navigateToTopLevel(TopDestination.Settings) }
                        )
                    }

                    composable(TopDestination.Apps.route) {
                        AppsScreen(
                            onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) }
                        )
                    }

                    composable(TopDestination.Networks.route) {
                        NetworksScreen(
                            onOpenNetworkDetails = { netId -> navController.navigate(Routes.networkDetails(netId)) },
                            onOpenStats = { navController.navigate(Routes.STATS) }
                        )
                    }

                    composable(Routes.STATS) {
                        StatisticsScreen(
                            onOpenAppDetails = { appId -> navController.navigate(Routes.appDetails(appId)) },
                            onOpenNetworkDetails = { netId -> navController.navigate(Routes.networkDetails(netId)) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(TopDestination.Settings.route) {
                        SettingsScreen(
                            onOpenOnboarding = { navController.navigate(Routes.ONBOARDING) },
                            onOpenStats = { navController.navigate(Routes.STATS) },
                            onOpenAppsTab = { navigateToTopLevel(TopDestination.Apps) }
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
    }
}
