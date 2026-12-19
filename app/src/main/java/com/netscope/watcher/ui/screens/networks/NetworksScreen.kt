package com.netscope.watcher.ui.screens.networks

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.NetHairlineDivider
import com.netscope.watcher.ui.components.NetHeroCard
import com.netscope.watcher.ui.components.NetIconBadge
import com.netscope.watcher.ui.components.NetSectionHeader
import com.netscope.watcher.ui.components.NetSurfaceCard
import com.netscope.watcher.ui.components.ProportionalSplitBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TimeRangeBar
import com.netscope.watcher.ui.components.TrafficTimelineVicoChart
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.screens.dashboard.EmptyInfoCard
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.NetworkDetailViewModel
import com.netscope.watcher.ui.viewmodel.NetworksViewModel
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

@Composable
fun NetworksScreen(
    onOpenNetworkDetails: (Long) -> Unit,
    onOpenStats: () -> Unit = {},
    viewModel: NetworksViewModel = hiltViewModel()
) {
    val networks by viewModel.networks.collectAsStateWithLifecycle()
    val totalWifiBytes = remember(networks) {
        networks.filter { it.networkType == NetworkType.WIFI }.sumOf { it.totalBytes }
    }
    val totalMobileBytes = remember(networks) {
        networks.filter { it.networkType == NetworkType.MOBILE }.sumOf { it.totalBytes }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Networks", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "Tap any Wi-Fi or SIM for period totals & charts",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), CircleShape)
                        .netScopeFocusRing(CircleShape)
                        .clickable(onClick = onOpenStats),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BarChart,
                        contentDescription = "Open full statistics",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (networks.isNotEmpty()) {
            item {
                NetHeroCard(
                    accentStart = IndigoWifi,
                    accentEnd = AmberMobile,
                    cornerRadius = 22.dp
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "All-Time Split",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    ByteFormatter.formatBytes(totalWifiBytes + totalMobileBytes),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            StatusPill("${networks.size} tracked", MaterialTheme.colorScheme.primary)
                        }
                        ProportionalSplitBar(
                            leftLabel = "Wi-Fi",
                            leftBytes = totalWifiBytes,
                            leftColor = IndigoWifi,
                            rightLabel = "Mobile",
                            rightBytes = totalMobileBytes,
                            rightColor = AmberMobile
                        )
                    }
                }
            }
        }

        if (networks.isEmpty()) {
            item {
                EmptyInfoCard(
                    title = "No networks recorded yet",
                    body = "Once NetScope observes a Wi-Fi SSID or Mobile connection, its persistent profile and session logs are stored here."
                )
            }
        } else {
            items(networks, key = { it.id }) { net ->
                NetworkHistoryCard(net = net, onClick = { onOpenNetworkDetails(net.id) })
            }
        }
    }
}

@Composable
private fun NetworkHistoryCard(
    net: NetworkRecord,
    onClick: () -> Unit
) {
    val df = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val isMobile = net.networkType == NetworkType.MOBILE
    val tint = if (isMobile) AmberMobile else IndigoWifi
    NetSurfaceCard(
        cornerRadius = 18.dp,
        borderColor = if (net.isActive) EmeraldUpload.copy(alpha = 0.4f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        modifier = Modifier
            .netScopeFocusRing(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    NetIconBadge(
                        icon = if (isMobile) Icons.Rounded.CellTower else Icons.Rounded.Wifi,
                        tint = tint,
                        size = 40.dp,
                        iconSize = 20.dp,
                        cornerRadius = 12.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                net.networkName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (net.isActive) {
                                StatusPill("Live", EmeraldUpload, showDot = true)
                            }
                        }
                        Text(
                            text = buildString {
                                append(if (isMobile) "Mobile" else "Wi-Fi")
                                net.securityType?.let { append(" • $it") }
                                net.bssidSuffix?.let { append(" • AP $it") }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ByteFormatter.formatBytes(net.totalBytes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${net.sessionCount} sessions",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "↓ ${ByteFormatter.formatBytes(net.totalRxBytes)}   ↑ ${ByteFormatter.formatBytes(net.totalTxBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Last ${df.format(Date(net.lastSeen))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkDetailScreen(
    onBack: () -> Unit,
    onOpenAppDetails: (Long) -> Unit,
    viewModel: NetworkDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val net = state.network
    var showRenameDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = net?.networkName ?: "Network",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.netScopeFocusRing(CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (net != null) {
                        IconButton(
                            onClick = { showRenameDialog = true },
                            modifier = Modifier.netScopeFocusRing(CircleShape)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Label Network")
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TimeRangeBar(selectedRange = state.timeRange, onSelectRange = viewModel::selectTimeRange)
            }

            if (net != null) {
                item {
                    val periodLabel = remember(state.timeRange) { formatDetailRangeLabel(state.timeRange) }
                    val isMobile = net.networkType == NetworkType.MOBILE
                    NetHeroCard(
                        accentStart = if (isMobile) AmberMobile else IndigoWifi,
                        accentEnd = CyanDownload
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$periodLabel usage",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = ByteFormatter.formatBytes(state.periodTotalBytes),
                                        style = MaterialTheme.typography.displaySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                StatusPill(
                                    label = if (isMobile) "Mobile" else "Wi-Fi",
                                    color = if (isMobile) AmberMobile else IndigoWifi,
                                    showDot = net.isActive
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        ByteFormatter.formatBytes(state.periodRxBytes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = CyanDownload
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text("Upload", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        ByteFormatter.formatBytes(state.periodTxBytes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldUpload
                                    )
                                }
                            }

                            Text(
                                text = "All-time: ${ByteFormatter.formatBytes(net.totalBytes)}  •  ${net.sessionCount} sessions",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                val periodLabel = remember(state.timeRange) { formatDetailRangeLabel(state.timeRange) }
                NetSurfaceCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Usage History ($periodLabel)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        TrafficTimelineVicoChart(points = state.dailyHistory)
                    }
                }
            }

            item {
                NetSectionHeader(title = "Top Apps")
            }

            item {
                if (state.topApps.isEmpty()) {
                    EmptyInfoCard(
                        title = "No app traffic in selected window",
                        body = "Try choosing Last 30 Days or This Month."
                    )
                } else {
                    NetSurfaceCard {
                        state.topApps.forEachIndexed { index, appSummary ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .netScopeFocusRing(RoundedCornerShape(12.dp))
                                    .clickable { onOpenAppDetails(appSummary.app.id) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconImage(
                                    packageName = appSummary.app.packageName,
                                    contentDescription = appSummary.app.applicationName,
                                    size = 40.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        appSummary.app.applicationName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "↓ ${ByteFormatter.formatBytes(appSummary.receivedBytes)}  •  ↑ ${ByteFormatter.formatBytes(appSummary.transmittedBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    ByteFormatter.formatBytes(appSummary.totalBytes),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (index < state.topApps.lastIndex) {
                                NetHairlineDivider(startIndent = 66.dp)
                            }
                        }
                    }
                }
            }

            item {
                NetSectionHeader(
                    title = "Sessions",
                    trailing = {
                        StatusPill("${state.sessions.size}", MaterialTheme.colorScheme.primary)
                    }
                )
            }

            if (state.sessions.isNotEmpty()) {
                item {
                    val df = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }
                    NetSurfaceCard {
                        state.sessions.forEachIndexed { index, s ->
                            val dur = ((s.endTime ?: System.currentTimeMillis()) - s.startTime).coerceAtLeast(0L)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        df.format(Date(s.startTime)),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${ByteFormatter.formatDuration(dur)} • ${s.measurementQuality.name.lowercase().replace('_', ' ')}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    ByteFormatter.formatBytes(s.totalBytes),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (index < state.sessions.lastIndex) {
                                NetHairlineDivider(startIndent = 14.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog && net != null) {
        var text by remember { mutableStateOf(net.networkName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Label Network") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameNetwork(text)
                        showRenameDialog = false
                    },
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRenameDialog = false },
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                ) { Text("Cancel") }
            }
        )
    }
}

private fun formatDetailRangeLabel(range: TimeRangeFilter): String {
    if (range !is TimeRangeFilter.Custom) return range.label
    val zone = ZoneId.systemDefault()
    val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    val start = Instant.ofEpochMilli(range.startMillis).atZone(zone).toLocalDate().format(fmt)
    val end = Instant.ofEpochMilli(range.endMillis).atZone(zone).toLocalDate().format(fmt)
    return if (start == end) start else "$start – $end"
}
