package com.netscope.watcher.ui.screens.appdetails

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.AppNetworkBreakdownRow
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.ConfidenceBadge
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.ProportionalSplitBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TrafficTimelineVicoChart
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.screens.dashboard.EmptyInfoCard
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.AppDetailsViewModel
import com.netscope.watcher.ui.viewmodel.AppGraphPeriod

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailsScreen(
    onBack: () -> Unit,
    onOpenNetworkDetails: (Long) -> Unit,
    viewModel: AppDetailsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val app = state.app

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.setAppBlocked(blocked = true, enableFirewallIfReady = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = app?.applicationName ?: "Application Details",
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
            if (app != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(packageName = app.packageName, contentDescription = app.applicationName, size = 52.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.applicationName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Linux UID ${app.uid}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (app.isSharedUid && app.sharedPackages.size > 1) {
                                Text(
                                    text = "Shared UID Notice: Android measures network counters per Linux UID, not per individual APK when sharedUserId is declared. Combined packages: ${app.sharedPackages.joinToString()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberMobile
                                )
                            }
                        }
                    }
                }
            }

            if (app != null && state.canBlock) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = if (state.isBlocked) CrimsonAlert.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(16.dp)
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (state.isBlocked) Icons.Rounded.Block else Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (state.isBlocked) CrimsonAlert else EmeraldUpload
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (state.isBlocked) "Internet Blocked" else "Block Internet Access",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (state.isBlocked) {
                                        "Disconnected on Wi-Fi & Mobile via local VPN"
                                    } else {
                                        "Disconnect this app from Wi-Fi & Mobile via local VPN"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.isBlocked,
                                onCheckedChange = { shouldBlock ->
                                    if (shouldBlock) {
                                        val prepareIntent = VpnService.prepare(context)
                                        if (prepareIntent != null) {
                                            vpnPermissionLauncher.launch(prepareIntent)
                                        } else {
                                            viewModel.setAppBlocked(blocked = true, enableFirewallIfReady = true)
                                        }
                                    } else {
                                        viewModel.setAppBlocked(blocked = false)
                                    }
                                },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                            )
                        }
                    }
                }
            }

            // Internal Network Filter: e.g., YouTube -> FFRA2 -> Daily / Weekly / Monthly
            item {
                NetworkSelectorBar(
                    selectedFilter = state.selectedFilter,
                    networks = state.networks,
                    onSelectFilter = viewModel::selectFilter
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppGraphPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = state.graphPeriod == period,
                            onClick = { viewModel.selectGraphPeriod(period) },
                            label = { Text(period.label) },
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                        )
                    }
                }
            }

            // Filtered totals card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Filtered Consumption (${state.graphPeriod.label})",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(ByteFormatter.formatBytes(state.filteredTotalBytes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Column {
                                Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(ByteFormatter.formatBytes(state.filteredRxBytes), style = MaterialTheme.typography.titleMedium, color = CyanDownload)
                            }
                            Column {
                                Text("Upload", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(ByteFormatter.formatBytes(state.filteredTxBytes), style = MaterialTheme.typography.titleMedium, color = EmeraldUpload)
                            }
                        }
                        ProportionalSplitBar(
                            leftLabel = "All Wi-Fi",
                            leftBytes = state.overallWifiBytes,
                            leftColor = IndigoWifi,
                            rightLabel = "Mobile",
                            rightBytes = state.overallMobileBytes,
                            rightColor = AmberMobile
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${state.graphPeriod.label} Usage Graph", style = MaterialTheme.typography.titleSmall)
                        TrafficTimelineVicoChart(points = state.chartPoints)
                    }
                }
            }

            item {
                Text(
                    text = "Per-Network & Per-SSID Breakdown",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (state.networkBreakdown.isEmpty()) {
                item {
                    EmptyInfoCard(
                        title = "No per-network records in this window",
                        body = "As this app transfers data across Wi-Fi SSIDs or Mobile networks, each network appears in its own isolated row."
                    )
                }
            } else {
                items(state.networkBreakdown, key = { it.network.id }) { row ->
                    PerSsidBreakdownCard(
                        row = row,
                        onClick = { onOpenNetworkDetails(row.network.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PerSsidBreakdownCard(
    row: AppNetworkBreakdownRow,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .netScopeFocusRing(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.network.networkName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = buildString {
                            append(row.network.networkType.name)
                            row.network.securityType?.let { append(" • $it") }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = ByteFormatter.formatBytes(row.totalBytes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("↓ ${ByteFormatter.formatBytes(row.receivedBytes)}", style = MaterialTheme.typography.bodySmall, color = CyanDownload)
                    Text("↑ ${ByteFormatter.formatBytes(row.transmittedBytes)}", style = MaterialTheme.typography.bodySmall, color = EmeraldUpload)
                }
                ConfidenceBadge(row.confidenceLevel)
            }
        }
    }
}
