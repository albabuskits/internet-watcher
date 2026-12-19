package com.netscope.watcher.ui.screens.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.BucketGranularity
import com.netscope.watcher.domain.model.ChartGrouping
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.UsageBarDatum
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.CustomDateRangeDialog
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.ProportionalSplitBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TimeRangeBar
import com.netscope.watcher.ui.components.UsageBarChart
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.StatisticsUiState
import com.netscope.watcher.ui.viewmodel.StatisticsViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun StatisticsScreen(
    onOpenAppDetails: (Long) -> Unit,
    onOpenNetworkDetails: (Long) -> Unit,
    onBack: (() -> Unit)? = null,
    viewModel: StatisticsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    var showRangeDialog by remember { mutableStateOf(false) }

    val rangeLabel = remember(state.timeRange) { formatRangeLabel(state.timeRange, zone) }
    val bars = remember(
        state.chartPoints,
        state.networkSlices,
        state.appsInRange,
        state.chartGrouping,
        state.resolvedGranularity
    ) { buildUsageBars(state, zone) }

    if (showRangeDialog) {
        val current = state.timeRange as? TimeRangeFilter.Custom
        CustomDateRangeDialog(
            initialStartMillis = current?.startMillis,
            initialEndMillis = current?.endMillis,
            onDismiss = { showRangeDialog = false },
            onApply = { startMillis, endMillis ->
                viewModel.selectTimeRange(TimeRangeFilter.Custom(startMillis, endMillis))
                showRangeDialog = false
            }
        )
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.netScopeFocusRing(CircleShape)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stats", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Pick a time range and compare usage by day, network, or app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = viewModel::refreshValidationAndDiagnostics,
                    modifier = Modifier.netScopeFocusRing(CircleShape)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh stats", tint = MaterialTheme.colorScheme.primary)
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
                    Text("Period Consumption ($rangeLabel)", style = MaterialTheme.typography.titleSmall)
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Usage Explorer", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = rangeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { showRangeDialog = true },
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DateRange,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Dates")
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ChartGrouping.entries.forEach { grouping ->
                            FilterChip(
                                selected = state.chartGrouping == grouping,
                                onClick = { viewModel.selectChartGrouping(grouping) },
                                label = { Text(grouping.label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }

                    if (state.chartGrouping == ChartGrouping.BY_TIME &&
                        state.timeRange !is TimeRangeFilter.LastHour
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BucketGranularity.selectable.forEach { granularity ->
                                val chipSelected = if (granularity == BucketGranularity.AUTO) {
                                    state.granularity == BucketGranularity.AUTO
                                } else {
                                    state.resolvedGranularity == granularity
                                }
                                FilterChip(
                                    selected = chipSelected,
                                    onClick = { viewModel.selectGranularity(granularity) },
                                    label = { Text(granularity.label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                        selectedLabelColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                    }

                    UsageBarChart(bars = bars)
                }
            }
        }

        item {
            Text(
                text = "Breakdown — $rangeLabel",
                style = MaterialTheme.typography.titleMedium
            )
        }

        itemsIndexed(
            bars,
            key = { index, bar -> "bar_${state.chartGrouping.name}_${index}_${bar.label}" }
        ) { _, bar ->
            BreakdownRow(bar)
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
                    .netScopeFocusRing(RoundedCornerShape(12.dp))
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
                    .netScopeFocusRing(RoundedCornerShape(12.dp))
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

@Composable
private fun BreakdownRow(bar: UsageBarDatum) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bar.label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = bar.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = ByteFormatter.formatBytes(bar.totalBytes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "↓ ${ByteFormatter.formatBytes(bar.receivedBytes)}  ↑ ${ByteFormatter.formatBytes(bar.transmittedBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    }
}

private fun formatRangeLabel(range: TimeRangeFilter, zone: ZoneId): String {
    if (range !is TimeRangeFilter.Custom) return range.label
    val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    val start = Instant.ofEpochMilli(range.startMillis).atZone(zone).format(formatter)
    val end = Instant.ofEpochMilli(range.endMillis).atZone(zone).format(formatter)
    return if (start == end) start else "$start – $end"
}

private fun buildUsageBars(state: StatisticsUiState, zone: ZoneId): List<UsageBarDatum> {
    return when (state.chartGrouping) {
        ChartGrouping.BY_TIME -> {
            val detailFormatter = when (state.resolvedGranularity) {
                BucketGranularity.FIVE_MINUTES, BucketGranularity.HOUR ->
                    DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
                BucketGranularity.MONTH ->
                    DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)
                else -> DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
            }
            state.chartPoints.map { point ->
                UsageBarDatum(
                    label = point.label,
                    detail = Instant.ofEpochMilli(point.bucketEpochMillis).atZone(zone).format(detailFormatter),
                    receivedBytes = point.receivedBytes,
                    transmittedBytes = point.transmittedBytes
                )
            }
        }

        ChartGrouping.BY_NETWORK -> state.networkSlices.map { slice ->
            val typeLabel = if (slice.networkType == NetworkType.MOBILE) "Mobile data" else "Wi-Fi"
            val simLabel = slice.simSlotIndex?.let { " • SIM ${it + 1}" }.orEmpty()
            UsageBarDatum(
                label = slice.networkName,
                detail = "$typeLabel$simLabel",
                receivedBytes = slice.receivedBytes,
                transmittedBytes = slice.transmittedBytes
            )
        }

        ChartGrouping.BY_APP -> state.appsInRange.map { summary ->
            UsageBarDatum(
                label = summary.app.applicationName,
                detail = summary.app.packageName,
                receivedBytes = summary.receivedBytes,
                transmittedBytes = summary.transmittedBytes
            )
        }
    }
}
