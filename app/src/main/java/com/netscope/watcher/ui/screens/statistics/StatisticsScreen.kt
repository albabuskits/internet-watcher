package com.netscope.watcher.ui.screens.statistics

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.ProportionalSplitBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TimeRangeBar
import com.netscope.watcher.ui.components.TrafficTimelineVicoChart
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.StatisticsViewModel

@Composable
fun StatisticsScreen(
    onOpenAppDetails: (Long) -> Unit,
    onOpenNetworkDetails: (Long) -> Unit,
    viewModel: StatisticsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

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
                Text("Statistics & Reports", style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = viewModel::refreshValidationAndDiagnostics) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh validation", tint = MaterialTheme.colorScheme.primary)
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

        item {
            TimeRangeBar(
                selectedRange = state.timeRange,
                onSelectRange = viewModel::selectTimeRange
            )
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
                    Text("Period Consumption (${state.timeRange.label})", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(ByteFormatter.formatBytes(state.totalBytes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(ByteFormatter.formatBytes(state.rxBytes), style = MaterialTheme.typography.titleMedium, color = CyanDownload)
                        }
                        Column {
                            Text("Upload", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(ByteFormatter.formatBytes(state.txBytes), style = MaterialTheme.typography.titleMedium, color = EmeraldUpload)
                        }
                    }
                    ProportionalSplitBar(
                        leftLabel = "All Wi-Fi",
                        leftBytes = state.wifiBytes,
                        leftColor = IndigoWifi,
                        rightLabel = "Mobile",
                        rightBytes = state.mobileBytes,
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Usage Chart (${state.timeRange.label})", style = MaterialTheme.typography.titleSmall)
                    TrafficTimelineVicoChart(points = state.chartPoints)
                }
            }
        }

        item {
            Text("Per-Network / Per-SSID Summary", style = MaterialTheme.typography.titleMedium)
        }

        items(state.networks, key = { "net_${it.id}" }) { net ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .clickable { onOpenNetworkDetails(net.id) }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(net.networkName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${net.networkType.name} • ↓ ${ByteFormatter.formatBytes(net.totalRxBytes)}  ↑ ${ByteFormatter.formatBytes(net.totalTxBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(ByteFormatter.formatBytes(net.totalBytes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Text("Top Apps in Selected Period", style = MaterialTheme.typography.titleMedium)
        }

        items(state.topApps, key = { "app_${it.app.id}" }) { appSummary ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .clickable { onOpenAppDetails(appSummary.app.id) }
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIconImage(appSummary.app.packageName, appSummary.app.applicationName, size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(appSummary.app.applicationName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "↓ ${ByteFormatter.formatBytes(appSummary.receivedBytes)}  ↑ ${ByteFormatter.formatBytes(appSummary.transmittedBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(ByteFormatter.formatBytes(appSummary.totalBytes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Text("System Accounting Validation Report", style = MaterialTheme.typography.titleMedium)
        }

        items(state.validationRows, key = { it.category }) { row ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(row.category, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("NetScope: ${ByteFormatter.formatBytes(row.netScopeTrackedBytes)}", style = MaterialTheme.typography.bodySmall, color = CyanDownload)
                        Text("Android OS: ${ByteFormatter.formatBytes(row.systemReportedBytes)}", style = MaterialTheme.typography.bodySmall, color = EmeraldUpload)
                    }
                    Text(row.explanation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        state.feasibilityStatus?.let { feas ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Phase 1 Live API Probe", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            StatusPill("Android ${feas.androidRelease} (API ${feas.androidSdkInt})", MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            "Wi-Fi UIDs observed: ${feas.wifiUidCountObserved}  •  Mobile UIDs observed: ${feas.mobileUidCountObserved}  •  SIM slots: ${feas.activeSimSlotCount}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Current SSID: ${feas.currentSsidDetected ?: if (feas.ssidRedactedByOs) "<redacted by OS>" else "Not on Wi-Fi"}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        feas.notes.forEach { note ->
                            Text("• $note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
