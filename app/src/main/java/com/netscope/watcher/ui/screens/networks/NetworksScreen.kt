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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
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
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Networks", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Tap any Wi-Fi or SIM to inspect period usage, charts, and top apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenStats,
                    modifier = Modifier.netScopeFocusRing(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BarChart,
                        contentDescription = "Open full statistics",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (networks.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("All-Time Network Split", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            StatusPill("${networks.size} tracked", MaterialTheme.colorScheme.primary)
                        }
                        ProportionalSplitBar(
                            leftLabel = "All Wi-Fi",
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
    val df = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .netScopeFocusRing(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (net.networkType == NetworkType.MOBILE) Icons.Rounded.CellTower else Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = if (net.networkType == NetworkType.MOBILE) AmberMobile else IndigoWifi
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(net.networkName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (net.isActive) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(EmeraldUpload))
                            }
                        }
                        Text(
                            text = buildString {
                                append(net.networkType.name)
                                net.securityType?.let { append(" • $it") }
                                net.bssidSuffix?.let { append(" • AP $it") }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = ByteFormatter.formatBytes(net.totalBytes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("↓ ${ByteFormatter.formatBytes(net.totalRxBytes)}", style = MaterialTheme.typography.bodySmall, color = CyanDownload)
                Text("↑ ${ByteFormatter.formatBytes(net.totalTxBytes)}", style = MaterialTheme.typography.bodySmall, color = EmeraldUpload)
                StatusPill("${net.sessionCount} sessions", MaterialTheme.colorScheme.primary)
            }

            Text(
                text = "First: ${df.format(Date(net.firstSeen))}  •  Last: ${df.format(Date(net.lastSeen))}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
        topBar = {
            TopAppBar(
                title = { Text(net?.networkName ?: "Network Dashboard") },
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TimeRangeBar(selectedRange = state.timeRange, onSelectRange = viewModel::selectTimeRange)
            }

            if (net != null) {
                item {
                    val periodLabel = remember(state.timeRange) { formatDetailRangeLabel(state.timeRange) }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(18.dp)
                            )
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$periodLabel on ${net.networkName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(net.networkType.name, if (net.networkType == NetworkType.MOBILE) AmberMobile else IndigoWifi)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        ByteFormatter.formatBytes(state.periodTotalBytes),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column {
                                    Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        ByteFormatter.formatBytes(state.periodRxBytes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CyanDownload
                                    )
                                }
                                Column {
                                    Text("Upload", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        ByteFormatter.formatBytes(state.periodTxBytes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldUpload
                                    )
                                }
                            }
                            Text(
                                text = "All-time: ${ByteFormatter.formatBytes(net.totalBytes)}  •  Sessions: ${net.sessionCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                val periodLabel = remember(state.timeRange) { formatDetailRangeLabel(state.timeRange) }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Usage History ($periodLabel)", style = MaterialTheme.typography.titleSmall)
                        TrafficTimelineVicoChart(points = state.dailyHistory)
                    }
                }
            }

            item {
                Text("Top Applications on This Network", style = MaterialTheme.typography.titleMedium)
            }

            if (state.topApps.isEmpty()) {
                item {
                    EmptyInfoCard(
                        title = "No app traffic in selected window",
                        body = "Try choosing Last 30 Days or This Month."
                    )
                }
            } else {
                items(state.topApps, key = { it.app.id }) { appSummary ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                            .netScopeFocusRing(RoundedCornerShape(14.dp))
                            .clickable { onOpenAppDetails(appSummary.app.id) }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(appSummary.app.packageName, appSummary.app.applicationName)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(appSummary.app.applicationName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "↓ ${ByteFormatter.formatBytes(appSummary.receivedBytes)}  ↑ ${ByteFormatter.formatBytes(appSummary.transmittedBytes)}",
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
                        }
                    }
                }
            }

            item {
                Text("Connection Sessions (${state.sessions.size})", style = MaterialTheme.typography.titleMedium)
            }

            items(state.sessions, key = { it.id }) { s ->
                val df = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }
                val dur = ((s.endTime ?: System.currentTimeMillis()) - s.startTime).coerceAtLeast(0L)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(df.format(Date(s.startTime)), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Duration ${ByteFormatter.formatDuration(dur)} • ${s.measurementQuality.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(ByteFormatter.formatBytes(s.totalBytes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showRenameDialog && net != null) {
        var text by remember { mutableStateOf(net.networkName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Label Network") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Display Name") },
                    singleLine = true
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
