package com.netscope.watcher.ui.screens.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.LiveAppTraffic
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.ConfidenceBadge
import com.netscope.watcher.ui.components.LivePinBarGraphCard
import com.netscope.watcher.ui.components.LivePinBarMath
import com.netscope.watcher.ui.components.NetHairlineDivider
import com.netscope.watcher.ui.components.NetHeroCard
import com.netscope.watcher.ui.components.NetIconBadge
import com.netscope.watcher.ui.components.NetSectionHeader
import com.netscope.watcher.ui.components.NetSurfaceCard
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.PinDownloadCyan
import com.netscope.watcher.ui.components.PinDownloadCyanTextDark
import com.netscope.watcher.ui.components.PinDownloadCyanTextLight
import com.netscope.watcher.ui.components.PinUploadLime
import com.netscope.watcher.ui.components.PinUploadLimeTextDark
import com.netscope.watcher.ui.components.PinUploadLimeTextLight
import com.netscope.watcher.ui.components.ProportionalSplitBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TrafficTimelineVicoChart
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.DashboardViewModel
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    onOpenAppDetails: (Long) -> Unit,
    onOpenNetworkDetails: (Long) -> Unit,
    onOpenAppsTab: () -> Unit = {},
    onOpenPermissionsSetup: () -> Unit = {},
    onOpenLiveGraph: (Long) -> Unit = {},
    onOpenLimits: () -> Unit = {},
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showGuide by rememberSaveable { mutableStateOf(false) }
    val maxTopAppBytes = remember(state.topAppsToday) {
        state.topAppsToday.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Clean modern top header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NetScope",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Calm, accurate data telemetry",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = state.speedUnit == SpeedUnit.BITS,
                        onClick = viewModel::toggleSpeedUnit,
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = state.speedUnit == SpeedUnit.BITS,
                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                            selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        ),
                        label = {
                            Text(
                                text = state.speedUnit.shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(10.dp))
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.Info,
                        contentDescription = "How to use NetScope",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = { showGuide = !showGuide }
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh usage now",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = viewModel::refreshNow
                    )
                }
            }
        }

        // Collapsible quick guide
        item {
            AnimatedVisibility(visible = showGuide) {
                NetSurfaceCard(
                    cornerRadius = 16.dp,
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                    backgroundColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            "Quick tips",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "• Tap the active network card below to inspect Today, Yesterday, Last Month, or Custom totals.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "• Toggle B/s or bps here (or in the notification shade) anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "• Open Apps to disconnect selected apps using the local VPN firewall.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Network filter pill
        item {
            NetworkSelectorBar(
                selectedFilter = state.selectedFilter,
                networks = state.networks,
                onSelectFilter = viewModel::selectFilter
            )
        }

        // Flagship Live Hero Card
        item {
            val active = state.liveState.activeNetwork
            val currentRec = state.currentNetworkRecord
            val isWifi = active?.networkType != NetworkType.MOBILE
            NetHeroCard(
                accentStart = if (active == null) MaterialTheme.colorScheme.outline else CyanDownload,
                accentEnd = if (active == null) MaterialTheme.colorScheme.surface else EmeraldUpload,
                modifier = Modifier
                    .netScopeFocusRing(RoundedCornerShape(24.dp))
                    .clickable(enabled = currentRec != null) {
                        currentRec?.let { onOpenNetworkDetails(it.id) }
                    }
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Active network row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            NetIconBadge(
                                icon = if (isWifi) Icons.Rounded.Wifi else Icons.Rounded.CellTower,
                                tint = when {
                                    active == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                    isWifi -> IndigoWifi
                                    else -> AmberMobile
                                },
                                size = 38.dp,
                                iconSize = 20.dp,
                                cornerRadius = 12.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (active != null) EmeraldUpload
                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                            )
                                    )
                                    Text(
                                        text = if (active != null) "CONNECTED" else "OFFLINE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active != null) EmeraldUpload else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = active?.displayName ?: "No active network",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (active != null) {
                            ConfidenceBadge(active.confidenceLevel)
                        }
                    }

                    // Live DL / UL recessed speed tiles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SpeedTile(
                            label = "Download",
                            speedBps = state.liveState.downloadBytesPerSec,
                            speedUnit = state.speedUnit,
                            color = CyanDownload,
                            isDownload = true,
                            modifier = Modifier.weight(1f)
                        )
                        SpeedTile(
                            label = "Upload",
                            speedBps = state.liveState.uploadBytesPerSec,
                            speedUnit = state.speedUnit,
                            color = EmeraldUpload,
                            isDownload = false,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Active network Today / All-time strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.45f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Today on network",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ByteFormatter.formatBytes(state.liveState.activeNetworkTodayBytes),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "All-time",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ByteFormatter.formatBytes(state.liveState.activeNetworkTotalBytes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    active?.qualityNotes?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberMobile
                        )
                    }
                    if (active?.isIdentityDegraded == true && active.networkType == NetworkType.WIFI) {
                        TextButton(
                            onClick = onOpenPermissionsSetup,
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp)),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text("Fix SSID Permissions")
                        }
                    }
                }
            }
        }

        // GlassWire-inspired Live Pin-Bar Graph with floating app bubbles & date switcher
        item {
            val useLiveGraphBubbles = LivePinBarMath.useLiveBubbles(
                isToday = state.isGraphDateToday,
                selectedHour = state.selectedGraphHour,
                currentHour = LocalTime.now().hour
            )
            val graphBubbles = remember(
                useLiveGraphBubbles,
                state.liveApps,
                state.selectedHourTopApps
            ) {
                if (useLiveGraphBubbles) {
                    LivePinBarMath.buildBubblesFromLiveApps(state.liveApps, maxCount = 4)
                } else {
                    LivePinBarMath.buildBubblesFromSummaries(state.selectedHourTopApps, maxCount = 4)
                }
            }
            LivePinBarGraphCard(
                selectedDate = state.selectedGraphDate,
                isToday = state.isGraphDateToday,
                hourlyPoints = state.hourlyGraphPoints,
                bubbles = graphBubbles,
                selectedHour = state.selectedGraphHour,
                alertCount = state.activeAlertCount,
                onPrevDay = { viewModel.shiftGraphDate(-1) },
                onNextDay = { viewModel.shiftGraphDate(1) },
                onResetToday = viewModel::resetGraphDateToToday,
                onSelectHour = viewModel::selectGraphHour,
                onOpenAppDetails = onOpenAppDetails,
                onBellClick = onOpenLimits,
                onExpandClick = { onOpenLiveGraph(state.selectedGraphDate.toEpochDay()) },
                chartHeight = 220.dp
            )
        }

        // Live Monitor & Firewall Controls
        item {
            val isRunning = state.liveState.isMonitoringServiceRunning
            NetSurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            NetIconBadge(
                                icon = Icons.Rounded.NotificationsActive,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 34.dp,
                                iconSize = 18.dp,
                                cornerRadius = 10.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Live status bar",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Speed & active SSID / SIM usage",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = state.liveNotificationEnabled,
                            onCheckedChange = viewModel::setNotificationEnabled,
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = viewModel::toggleForegroundMonitor,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRunning) CrimsonAlert.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.primary,
                                contentColor = if (isRunning) CrimsonAlert
                                else MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .netScopeFocusRing(RoundedCornerShape(12.dp))
                        ) {
                            Icon(
                                imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isRunning) "Stop Monitor" else "Start Monitor",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        FilterChip(
                            selected = state.isFirewallTunnelActive,
                            onClick = onOpenAppsTab,
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                selectedContainerColor = CrimsonAlert.copy(alpha = 0.15f),
                                selectedLabelColor = CrimsonAlert,
                                selectedLeadingIconColor = CrimsonAlert
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.isFirewallTunnelActive,
                                borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                selectedBorderColor = CrimsonAlert.copy(alpha = 0.4f)
                            ),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                val text = when {
                                    state.isFirewallTunnelActive -> "${state.blockedCount} Blocked"
                                    state.blockedCount > 0 -> "VPN Off (${state.blockedCount})"
                                    else -> "Firewall"
                                }
                                Text(text, style = MaterialTheme.typography.labelMedium)
                            },
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(12.dp))
                        )
                    }
                }
            }
        }

        // Live Active Apps right now (instant DL/UL speed & moment usage)
        item {
            LiveAppsNowCard(
                liveApps = state.liveApps,
                speedUnit = state.speedUnit,
                usageAccessGranted = state.liveAppsUsageAccessGranted,
                deviceHasLiveTraffic = (state.liveState.downloadBytesPerSec + state.liveState.uploadBytesPerSec) > 0L,
                onOpenAppDetails = onOpenAppDetails,
                onOpenPermissionsSetup = onOpenPermissionsSetup
            )
        }

        // Today & This Month KPI Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricTile(
                    icon = Icons.Rounded.Today,
                    title = "Today",
                    totalBytes = state.todayTotalBytes,
                    rxBytes = state.todayRxBytes,
                    txBytes = state.todayTxBytes,
                    accent = CyanDownload,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    icon = Icons.Rounded.CalendarMonth,
                    title = "This Month",
                    totalBytes = state.monthTotalBytes,
                    rxBytes = state.monthRxBytes,
                    txBytes = state.monthTxBytes,
                    accent = EmeraldUpload,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Wi-Fi vs Mobile Breakdown Card
        item {
            NetSurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Wi-Fi vs Mobile",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "This month",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ProportionalSplitBar(
                        leftLabel = "Wi-Fi",
                        leftBytes = state.wifiMonthBytes,
                        leftColor = IndigoWifi,
                        rightLabel = "Mobile",
                        rightBytes = state.mobileMonthBytes,
                        rightColor = AmberMobile
                    )
                }
            }
        }

        // 7-Day Trend Chart
        item {
            NetSurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "7-Day Usage Trend",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    TrafficTimelineVicoChart(points = state.last7DaysChart)
                }
            }
        }

        // Top 5 Apps Today (sleek grouped card)
        item {
            NetSectionHeader(
                title = "Top Apps Today",
                trailing = {
                    if (state.topAppsToday.isNotEmpty()) {
                        Text(
                            text = "See all",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenAppsTab)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            )
        }

        item {
            if (state.topAppsToday.isEmpty()) {
                EmptyInfoCard(
                    title = "No app traffic recorded today",
                    body = "NetScope separates every network from the moment tracking begins. Ensure Usage Access is granted and browse using Wi-Fi or Mobile data."
                )
            } else {
                NetSurfaceCard {
                    state.topAppsToday.forEachIndexed { index, summary ->
                        val isBlocked = FirewallPackages.isAppBlocked(
                            summary.app,
                            state.blockedAppPackages,
                            context.packageName
                        )
                        DashboardAppRow(
                            summary = summary,
                            maxBytes = maxTopAppBytes,
                            isBlocked = isBlocked,
                            onClick = { onOpenAppDetails(summary.app.id) }
                        )
                        if (index < state.topAppsToday.lastIndex) {
                            NetHairlineDivider(startIndent = 68.dp)
                        }
                    }
                }
            }
        }

        // Recent Network Activity Sessions (sleek grouped card)
        item {
            NetSectionHeader(title = "Recent Activity")
        }

        item {
            if (state.recentSessions.isEmpty()) {
                EmptyInfoCard(
                    title = "No network sessions logged yet",
                    body = "Sessions appear automatically as you connect to Wi-Fi SSIDs or Mobile networks."
                )
            } else {
                NetSurfaceCard {
                    state.recentSessions.forEachIndexed { index, session ->
                        RecentSessionRow(
                            session = session,
                            onClick = { onOpenNetworkDetails(session.networkId) }
                        )
                        if (index < state.recentSessions.lastIndex) {
                            NetHairlineDivider(startIndent = 62.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), CircleShape)
            .netScopeFocusRing(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SpeedTile(
    label: String,
    speedBps: Long,
    speedUnit: SpeedUnit,
    color: Color,
    isDownload: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
            .border(1.dp, color.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isDownload) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = ByteFormatter.formatSpeed(speedBps, speedUnit),
            style = MaterialTheme.typography.titleLarge,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    title: String,
    totalBytes: Long,
    rxBytes: Long,
    txBytes: Long,
    accent: Color,
    modifier: Modifier = Modifier
) {
    NetSurfaceCard(modifier = modifier, cornerRadius = 20.dp) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NetIconBadge(
                    icon = icon,
                    tint = accent,
                    size = 28.dp,
                    iconSize = 15.dp,
                    cornerRadius = 8.dp
                )
                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = ByteFormatter.formatBytes(totalBytes),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "↓ ${ByteFormatter.formatBytes(rxBytes)}  ↑ ${ByteFormatter.formatBytes(txBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DashboardAppRow(
    summary: AppUsageSummary,
    maxBytes: Long,
    isBlocked: Boolean = false,
    onClick: () -> Unit
) {
    val share = (summary.totalBytes.toDouble() / maxBytes.coerceAtLeast(1L).toDouble())
        .toFloat()
        .coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .netScopeFocusRing(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconImage(
                packageName = summary.app.packageName,
                contentDescription = summary.app.applicationName,
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = summary.app.applicationName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isBlocked) {
                        StatusPill("Blocked", CrimsonAlert)
                    }
                }
                Text(
                    text = "↓ ${ByteFormatter.formatBytes(summary.receivedBytes)}  •  ↑ ${ByteFormatter.formatBytes(summary.transmittedBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = ByteFormatter.formatBytes(summary.totalBytes),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        LinearProgressIndicator(
            progress = { share },
            color = if (isBlocked) CrimsonAlert else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 54.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun RecentSessionRow(
    session: NetworkSession,
    onClick: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val endText = if (session.isOpen) "Now" else formatter.format(Date(session.endTime!!))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .netScopeFocusRing(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NetIconBadge(
            icon = if (session.networkType == NetworkType.MOBILE) Icons.Rounded.CellTower else Icons.Rounded.Router,
            tint = if (session.isOpen) EmeraldUpload else MaterialTheme.colorScheme.onSurfaceVariant,
            size = 36.dp,
            iconSize = 18.dp,
            cornerRadius = 10.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    session.networkName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (session.isOpen) StatusPill("Live", EmeraldUpload, showDot = true)
            }
            Text(
                text = "${formatter.format(Date(session.startTime))} → $endText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = ByteFormatter.formatBytes(session.totalBytes),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun LiveAppsNowCard(
    liveApps: List<LiveAppTraffic>,
    speedUnit: SpeedUnit,
    usageAccessGranted: Boolean,
    deviceHasLiveTraffic: Boolean,
    onOpenAppDetails: (Long) -> Unit,
    onOpenPermissionsSetup: () -> Unit
) {
    var expandedGrid by rememberSaveable { mutableStateOf(false) }
    val rowState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var pinnedToStart by remember { mutableStateOf(true) }
    var userWasScrolling by remember { mutableStateOf(false) }
    val activeCount = remember(liveApps) { liveApps.count { it.isCurrentlyActive } }
    val orderedUids = remember(liveApps) { liveApps.map { it.uid } }

    LaunchedEffect(expandedGrid, liveApps.isEmpty()) {
        if (!expandedGrid && liveApps.isEmpty()) {
            pinnedToStart = true
            userWasScrolling = false
        }
    }

    LaunchedEffect(rowState) {
        snapshotFlow {
            Triple(
                rowState.isScrollInProgress,
                rowState.firstVisibleItemIndex,
                rowState.firstVisibleItemScrollOffset
            )
        }.collect { (scrolling, index, offset) ->
            if (scrolling) {
                userWasScrolling = true
            } else if (userWasScrolling) {
                userWasScrolling = false
                pinnedToStart = (index == 0 && offset == 0)
            } else if (pinnedToStart && (index != 0 || offset != 0)) {
                rowState.scrollToItem(0)
            }
        }
    }

    LaunchedEffect(rowState, orderedUids, expandedGrid) {
        if (!expandedGrid && pinnedToStart && !rowState.isScrollInProgress && orderedUids.isNotEmpty()) {
            rowState.scrollToItem(0)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "liveAppsPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liveDotAlpha"
    )

    // GlassWire-inspired live graph palette: light cyan canvas, white floating pills,
    // cyan download values and lime upload values.
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val canvasTopColor = if (isLight) Color(0xFFEAF8FC) else Color(0xFF0C1824)
    val canvasBottomColor = if (isLight) Color(0xFFF6FCFE) else Color(0xFF102030)
    val cardBorderColor = if (isLight) Color(0xFFCDE9F0) else Color(0xFF20384D)
    val headerTitleColor = if (isLight) Color(0xFF476F7D) else Color(0xFFE2EEF5)
    val headerMutedColor = if (isLight) Color(0xFF6B93A1) else Color(0xFF8AA8BA)
    val dlColor = if (isLight) PinDownloadCyanTextLight else PinDownloadCyanTextDark
    val ulColor = if (isLight) PinUploadLimeTextLight else PinUploadLimeTextDark
    val dotColor = if (activeCount > 0) PinUploadLime else PinDownloadCyan
    val cardShape = RoundedCornerShape(22.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Brush.verticalGradient(listOf(canvasTopColor, canvasBottomColor)))
            .border(1.dp, cardBorderColor, cardShape)
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor.copy(alpha = if (usageAccessGranted) pulseAlpha else 0.4f))
                    )
                    Text(
                        text = "Live Apps Now",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = headerTitleColor
                    )
                    if (liveApps.isNotEmpty()) {
                        StatusPill(
                            label = liveApps.size.toString(),
                            color = if (activeCount > 0) PinUploadLime else PinDownloadCyan
                        )
                    }
                }
                Text(
                    text = "Current-moment speed • refreshes every 2s",
                    style = MaterialTheme.typography.labelSmall,
                    color = headerMutedColor
                )
            }
            if (liveApps.size > 3) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!expandedGrid && !pinnedToStart) {
                        Text(
                            text = "Top",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ulColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ulColor.copy(alpha = 0.14f))
                                .clickable {
                                    coroutineScope.launch {
                                        rowState.animateScrollToItem(0)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = if (expandedGrid) "Row" else "All (${liveApps.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = dlColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(dlColor.copy(alpha = 0.12f))
                            .clickable { expandedGrid = !expandedGrid }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        when {
            !usageAccessGranted -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Grant Usage Access so NetScope can show which apps are using the internet right now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = headerMutedColor
                    )
                    TextButton(
                        onClick = onOpenPermissionsSetup,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text("Grant Usage Access")
                    }
                }
            }
            liveApps.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (deviceHasLiveTraffic) {
                            "Live traffic detected — waiting for Android per-app counter update…"
                        } else {
                            "Listening for apps using the internet… Icons, DL/UL speed, and moment usage appear here automatically."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = headerMutedColor
                    )
                    if (deviceHasLiveTraffic) {
                        LinearProgressIndicator(
                            color = PinDownloadCyan,
                            trackColor = cardBorderColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
            expandedGrid -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    liveApps.forEach { app ->
                        LiveAppBubblePill(
                            app = app,
                            speedUnit = speedUnit,
                            isLight = isLight,
                            dlColor = dlColor,
                            ulColor = ulColor,
                            expanded = true,
                            onClick = { app.appId?.let(onOpenAppDetails) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            else -> {
                LazyRow(
                    state = rowState,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = liveApps, key = { it.uid }) { app ->
                        LiveAppBubblePill(
                            app = app,
                            speedUnit = speedUnit,
                            isLight = isLight,
                            dlColor = dlColor,
                            ulColor = ulColor,
                            expanded = false,
                            onClick = { app.appId?.let(onOpenAppDetails) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveAppBubblePill(
    app: LiveAppTraffic,
    speedUnit: SpeedUnit,
    isLight: Boolean,
    dlColor: Color,
    ulColor: Color,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    val pillBg = if (isLight) Color.White else Color(0xFF192A3D)
    val nameColor = if (isLight) Color(0xFF476F7D) else Color(0xFFE2EEF5)
    val mutedColor = if (isLight) Color(0xFF7CA3B0) else Color(0xFF8AA8BA)
    val dominantUpload = app.uploadBytesPerSec > app.downloadBytesPerSec && app.uploadBytesPerSec > 0L
    val accent = if (dominantUpload) ulColor else dlColor
    val borderColor = if (isLight) Color(0xFFDCEEF4) else accent.copy(alpha = 0.28f)
    val hasDl = app.downloadBytesPerSec > 0L
    val hasUl = app.uploadBytesPerSec > 0L

    Row(
        modifier = modifier
            .shadow(
                elevation = if (isLight) 4.dp else 6.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.12f),
                spotColor = Color.Black.copy(alpha = 0.16f)
            )
            .clip(shape)
            .background(pillBg)
            .border(0.8.dp, borderColor, shape)
            .netScopeFocusRing(shape)
            .clickable(enabled = app.appId != null, onClick = onClick)
            .padding(
                horizontal = if (expanded) 12.dp else 9.dp,
                vertical = if (expanded) 8.dp else 7.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (expanded) 10.dp else 7.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            AppIconImage(
                packageName = app.packageName,
                contentDescription = app.applicationName,
                size = if (expanded) 30.dp else 22.dp
            )
            if (app.isCurrentlyActive) {
                Box(
                    modifier = Modifier
                        .size(if (expanded) 10.dp else 8.dp)
                        .clip(CircleShape)
                        .background(pillBg)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(PinUploadLime)
                )
            }
        }
        if (expanded) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = app.applicationName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = nameColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (app.isCurrentlyActive) "Live now • current speed" else "Recently active",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = "↓ ${formatCompactLiveSpeed(app.downloadBytesPerSec, speedUnit)}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (hasDl) dlColor else mutedColor.copy(alpha = 0.6f),
                    maxLines = 1
                )
                Text(
                    text = "↑ ${formatCompactLiveSpeed(app.uploadBytesPerSec, speedUnit)}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (hasUl) ulColor else mutedColor.copy(alpha = 0.6f),
                    maxLines = 1
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = app.applicationName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = nameColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 96.dp)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "↓ ${formatCompactLiveSpeed(app.downloadBytesPerSec, speedUnit)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (hasDl) dlColor else mutedColor.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                    Text(
                        text = "↑ ${formatCompactLiveSpeed(app.uploadBytesPerSec, speedUnit)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (hasUl) ulColor else mutedColor.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}


private fun formatCompactLiveSpeed(bytesPerSecond: Long, speedUnit: SpeedUnit): String {
    if (bytesPerSecond <= 0L) {
        return if (speedUnit == SpeedUnit.BITS) "0 bps" else "0 B/s"
    }
    return when (speedUnit) {
        SpeedUnit.BYTES -> "${formatCompactBytes(bytesPerSecond)}/s"
        SpeedUnit.BITS -> {
            val bits = bytesPerSecond.toDouble() * 8.0
            when {
                bits < 1_000.0 -> "${bits.toLong()}bps"
                bits < 1_000_000.0 -> {
                    val v = bits / 1_000.0
                    if (v < 10.0) String.format(Locale.US, "%.1fKb", v)
                    else String.format(Locale.US, "%.0fKb", v)
                }
                bits < 1_000_000_000.0 -> {
                    val v = bits / 1_000_000.0
                    if (v < 10.0) String.format(Locale.US, "%.1fMb", v)
                    else String.format(Locale.US, "%.0fMb", v)
                }
                else -> String.format(Locale.US, "%.1fGb", bits / 1_000_000_000.0)
            }
        }
    }
}

private fun formatCompactBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe < 1024L) return "${safe}B"
    val kb = safe / 1024.0
    if (kb < 1024.0) {
        return if (kb < 10.0) String.format(Locale.US, "%.1fK", kb)
        else String.format(Locale.US, "%.0fK", kb)
    }
    val mb = kb / 1024.0
    if (mb < 1024.0) {
        return if (mb < 10.0) String.format(Locale.US, "%.1fM", mb)
        else String.format(Locale.US, "%.0fM", mb)
    }
    val gb = mb / 1024.0
    return if (gb < 10.0) String.format(Locale.US, "%.1fG", gb)
    else String.format(Locale.US, "%.0fG", gb)
}

@Composable
fun EmptyInfoCard(title: String, body: String) {
    NetSurfaceCard(cornerRadius = 18.dp) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
