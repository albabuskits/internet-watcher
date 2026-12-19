package com.netscope.watcher.ui.screens.dashboard

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.ConfidenceBadge
import com.netscope.watcher.ui.components.LiveSpeedSparklineChart
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.ProportionalSplitBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TrafficTimelineVicoChart
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import androidx.compose.ui.platform.LocalContext
import com.netscope.watcher.ui.viewmodel.DashboardViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    onOpenAppDetails: (Long) -> Unit,
    onOpenNetworkDetails: (Long) -> Unit,
    onOpenAppsTab: () -> Unit = {},
    onOpenPermissionsSetup: () -> Unit = {},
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
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("NetScope", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "Per-SSID & mobile data telemetry",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = state.speedUnit == SpeedUnit.BITS,
                        onClick = viewModel::toggleSpeedUnit,
                        label = {
                            Text(
                                text = state.speedUnit.shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(10.dp))
                    )
                    IconButton(
                        onClick = { showGuide = !showGuide },
                        modifier = Modifier.netScopeFocusRing(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "How to use NetScope",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = viewModel::refreshNow,
                        modifier = Modifier.netScopeFocusRing(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh usage now",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            AnimatedVisibility(visible = showGuide) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("How to use NetScope", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("1. Tap the active network card to inspect Today, Yesterday, Last Month, or Custom totals.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("2. Toggle B/s or bps at the top (or on the notification bar) to switch speed units.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("3. Open Apps to block selected apps from the internet using the local on-device VPN.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            NetworkSelectorBar(
                selectedFilter = state.selectedFilter,
                networks = state.networks,
                onSelectFilter = viewModel::selectFilter
            )
        }

        // Current Active Network + Live Speed Hero Card
        item {
            val active = state.liveState.activeNetwork
            val currentRec = state.currentNetworkRecord
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (active != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(18.dp)
                    )
                    .netScopeFocusRing(RoundedCornerShape(18.dp))
                    .clickable(enabled = currentRec != null) {
                        currentRec?.let { onOpenNetworkDetails(it.id) }
                    }
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (active != null) EmeraldUpload else MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = active?.displayName ?: "No Active Internet Network",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (active != null) {
                            ConfidenceBadge(active.confidenceLevel)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SpeedMetric(
                            label = "Download",
                            speedBps = state.liveState.downloadBytesPerSec,
                            speedUnit = state.speedUnit,
                            color = CyanDownload,
                            isDownload = true
                        )
                        SpeedMetric(
                            label = "Upload",
                            speedBps = state.liveState.uploadBytesPerSec,
                            speedUnit = state.speedUnit,
                            color = EmeraldUpload,
                            isDownload = false
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Today on Network",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ByteFormatter.formatBytes(state.liveState.activeNetworkTodayBytes),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "All-time: ${ByteFormatter.formatBytes(state.liveState.activeNetworkTotalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "All Wi-Fi Today: ${ByteFormatter.formatBytes(state.wifiTodayBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = IndigoWifi,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Mobile Today: ${ByteFormatter.formatBytes(state.mobileTodayBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberMobile,
                            fontWeight = FontWeight.Medium
                        )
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

        // Merged Live Monitor & Firewall Quick Controls
        item {
            val isRunning = state.liveState.isMonitoringServiceRunning
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Live Bar & Monitoring", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Shows speed & active SSID / SIM usage in status bar",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.liveNotificationEnabled,
                            onCheckedChange = viewModel::setNotificationEnabled,
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = viewModel::toggleForegroundMonitor,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRunning) CrimsonAlert else MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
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
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = if (state.isFirewallTunnelActive) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant,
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
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(10.dp))
                        )
                    }

                    if (state.liveState.recentSpeedHistory.size >= 2) {
                        LiveSpeedSparklineChart(
                            speedHistory = state.liveState.recentSpeedHistory,
                            speedUnit = state.speedUnit
                        )
                    }
                }
            }
        }

        // Today & This Month KPI Row (Filtered by Network Selector)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricTile(
                    title = "Today",
                    totalBytes = state.todayTotalBytes,
                    subtitle = "↓ ${ByteFormatter.formatBytes(state.todayRxBytes)}  ↑ ${ByteFormatter.formatBytes(state.todayTxBytes)}",
                    accent = CyanDownload,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "This Month",
                    totalBytes = state.monthTotalBytes,
                    subtitle = "↓ ${ByteFormatter.formatBytes(state.monthRxBytes)}  ↑ ${ByteFormatter.formatBytes(state.monthTxBytes)}",
                    accent = EmeraldUpload,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Wi-Fi vs Mobile Breakdown Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Wi-Fi vs Mobile (This Month)", style = MaterialTheme.typography.titleSmall)
                    ProportionalSplitBar(
                        leftLabel = "All Wi-Fi",
                        leftBytes = state.wifiMonthBytes,
                        leftColor = IndigoWifi,
                        rightLabel = "Mobile",
                        rightBytes = state.mobileMonthBytes,
                        rightColor = AmberMobile
                    )
                }
            }
        }

        // 7-Day Vico Chart
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("7-Day Usage Trend", style = MaterialTheme.typography.titleSmall)
                    TrafficTimelineVicoChart(points = state.last7DaysChart)
                }
            }
        }

        // Top 5 Apps Today
        item {
            Text(
                text = "Top 5 Apps Today",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (state.topAppsToday.isEmpty()) {
            item {
                EmptyInfoCard(
                    title = "No app traffic recorded today for this filter",
                    body = "NetScope separates every network from the moment tracking begins. Ensure Usage Access is granted and browse using Wi-Fi or Mobile data."
                )
            }
        } else {
            items(state.topAppsToday, key = { it.app.id }) { summary ->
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
            }
        }

        // Recent Network Activity Sessions
        item {
            Text(
                text = "Recent Network Activity",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (state.recentSessions.isEmpty()) {
            item {
                EmptyInfoCard(
                    title = "No network sessions logged yet",
                    body = "Sessions appear automatically as you connect to Wi-Fi SSIDs or Mobile networks."
                )
            }
        } else {
            items(state.recentSessions, key = { it.id }) { session ->
                RecentSessionRow(
                    session = session,
                    onClick = { onOpenNetworkDetails(session.networkId) }
                )
            }
        }
    }
}

@Composable
private fun SpeedMetric(
    label: String,
    speedBps: Long,
    speedUnit: SpeedUnit,
    color: Color,
    isDownload: Boolean
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (isDownload) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = ByteFormatter.formatSpeed(speedBps, speedUnit),
            style = MaterialTheme.typography.titleMedium,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MetricTile(
    title: String,
    totalBytes: Long,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = ByteFormatter.formatBytes(totalBytes),
                style = MaterialTheme.typography.headlineSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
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
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .netScopeFocusRing(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(packageName = summary.app.packageName, contentDescription = summary.app.applicationName)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = summary.app.applicationName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isBlocked) {
                            StatusPill("BLOCKED", CrimsonAlert)
                        }
                    }
                    Text(
                        text = "↓ ${ByteFormatter.formatBytes(summary.receivedBytes)}   ↑ ${ByteFormatter.formatBytes(summary.transmittedBytes)}",
                        style = MaterialTheme.typography.bodySmall,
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
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }
    }
}

@Composable
private fun RecentSessionRow(
    session: NetworkSession,
    onClick: () -> Unit
) {
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    val endText = if (session.isOpen) "Active now" else formatter.format(Date(session.endTime!!))
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .netScopeFocusRing(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Router,
                contentDescription = null,
                tint = if (session.isOpen) EmeraldUpload else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(session.networkName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (session.isOpen) StatusPill("LIVE", EmeraldUpload)
                }
                Text(
                    text = "${formatter.format(Date(session.startTime))} → $endText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = ByteFormatter.formatBytes(session.totalBytes),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun EmptyInfoCard(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
