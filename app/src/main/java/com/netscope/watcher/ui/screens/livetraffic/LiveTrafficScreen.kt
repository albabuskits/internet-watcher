package com.netscope.watcher.ui.screens.livetraffic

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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.ConfidenceBadge
import com.netscope.watcher.ui.components.LiveSpeedSparklineChart
import com.netscope.watcher.ui.components.ProportionalSplitBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.screens.dashboard.EmptyInfoCard
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.LiveTrafficViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LiveTrafficScreen(
    onOpenAppDetails: (Long) -> Unit,
    viewModel: LiveTrafficViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val live = state.live
    val df = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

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
                    Text("Live", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Watch current download/upload speed in real time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    label = if (live.isMonitoringServiceRunning) "SERVICE ON" else "SCREEN ONLY",
                    color = if (live.isMonitoringServiceRunning) EmeraldUpload else AmberMobile
                )
            }
        }

        // Foreground monitor control card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = live.activeNetwork?.displayName ?: "Disconnected",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val dur = live.activeSessionStartMillis?.let {
                                ByteFormatter.formatDuration(System.currentTimeMillis() - it)
                            } ?: "0s"
                            Text(
                                text = "Session duration: $dur  •  Session data: ${ByteFormatter.formatBytes(live.activeNetworkSessionBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        live.activeNetwork?.let { ConfidenceBadge(it.confidenceLevel) }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Top notification speed bar", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Shows speed & Today's Wi-Fi / Mobile totals",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.persistentNotificationEnabled,
                            onCheckedChange = viewModel::setNotificationEnabled,
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Speed unit", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SpeedUnit.entries.forEach { unit ->
                                FilterChip(
                                    selected = state.speedUnit == unit,
                                    onClick = { viewModel.setSpeedUnit(unit) },
                                    label = { Text(unit.label) },
                                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (live.isMonitoringServiceRunning) viewModel.stopForegroundMonitor()
                            else viewModel.startForegroundMonitor()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (live.isMonitoringServiceRunning) CrimsonAlert else MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(12.dp))
                    ) {
                        Icon(
                            imageVector = if (live.isMonitoringServiceRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (live.isMonitoringServiceRunning) "Stop Background Foreground Monitor"
                            else "Start Continuous Foreground Monitor"
                        )
                    }
                }
            }
        }

        // Live DL / UL gauges
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Download Speed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = ByteFormatter.formatSpeed(live.downloadBytesPerSec, state.speedUnit),
                            style = MaterialTheme.typography.headlineSmall,
                            color = CyanDownload,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Upload Speed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = ByteFormatter.formatSpeed(live.uploadBytesPerSec, state.speedUnit),
                            style = MaterialTheme.typography.headlineSmall,
                            color = EmeraldUpload,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Today's Collected Usage Card (mirrors the top notification bar totals)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Today's Collected Data", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = ByteFormatter.formatBytes(live.todayWifiBytes + live.todayMobileBytes),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    ProportionalSplitBar(
                        leftLabel = "Wi-Fi",
                        leftBytes = live.todayWifiBytes,
                        leftColor = IndigoWifi,
                        rightLabel = "Mobile",
                        rightBytes = live.todayMobileBytes,
                        rightColor = AmberMobile
                    )
                }
            }
        }

        // Real-time sparkline chart
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Throughput Waveform (${state.speedUnit.label})", style = MaterialTheme.typography.titleSmall)
                    LiveSpeedSparklineChart(
                        speedHistory = live.recentSpeedHistory,
                        speedUnit = state.speedUnit
                    )
                }
            }
        }

        item {
            Text("Recent Active Apps (Last Hour on Active Network)", style = MaterialTheme.typography.titleMedium)
        }

        if (live.recentActiveApps.isEmpty()) {
            item {
                EmptyInfoCard(
                    title = "Waiting for app attribution poll",
                    body = "Start the continuous monitor to refresh per-app snapshots automatically on the configured polling interval."
                )
            }
        } else {
            items(live.recentActiveApps, key = { it.app.id }) { summary ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .netScopeFocusRing(RoundedCornerShape(14.dp))
                        .clickable { onOpenAppDetails(summary.app.id) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(summary.app.packageName, summary.app.applicationName)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(summary.app.applicationName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "↓ ${ByteFormatter.formatBytes(summary.receivedBytes)}  ↑ ${ByteFormatter.formatBytes(summary.transmittedBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(ByteFormatter.formatBytes(summary.totalBytes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Text("Accounting Engine Audit Log", style = MaterialTheme.typography.titleMedium)
        }

        items(state.diagnosticEvents, key = { it.id }) { event ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusPill(
                            event.category,
                            if (event.severity == "WARN") AmberMobile else MaterialTheme.colorScheme.primary
                        )
                        Text(df.format(Date(event.timestamp)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(event.message, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
