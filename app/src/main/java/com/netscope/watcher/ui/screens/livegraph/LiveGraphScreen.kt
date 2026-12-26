package com.netscope.watcher.ui.screens.livegraph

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.LivePinBarGraphCard
import com.netscope.watcher.ui.components.LivePinBarMath
import com.netscope.watcher.ui.components.NetHairlineDivider
import com.netscope.watcher.ui.components.NetSectionHeader
import com.netscope.watcher.ui.components.NetSurfaceCard
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.PinDownloadCyan
import com.netscope.watcher.ui.components.PinDownloadCyanTextDark
import com.netscope.watcher.ui.components.PinDownloadCyanTextLight
import com.netscope.watcher.ui.components.PinUploadLime
import com.netscope.watcher.ui.components.PinUploadLimeTextDark
import com.netscope.watcher.ui.components.PinUploadLimeTextLight
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.screens.dashboard.EmptyInfoCard
import com.netscope.watcher.ui.viewmodel.LiveGraphViewModel
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveGraphScreen(
    onBack: () -> Unit,
    onOpenAppDetails: (Long) -> Unit,
    onOpenLimits: () -> Unit,
    viewModel: LiveGraphViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val backdropTop = if (isLight) Color(0xFFE7F7FB) else Color(0xFF0A1520)
    val backdropBottom = MaterialTheme.colorScheme.background
    val dlColor = if (isLight) PinDownloadCyanTextLight else PinDownloadCyanTextDark
    val ulColor = if (isLight) PinUploadLimeTextLight else PinUploadLimeTextDark

    val useLiveBubbles = LivePinBarMath.useLiveBubbles(
        isToday = state.isToday,
        selectedHour = state.selectedHour,
        currentHour = LocalTime.now().hour
    )
    val bubbles = remember(useLiveBubbles, state.liveApps, state.appsForSelection) {
        if (useLiveBubbles) {
            LivePinBarMath.buildBubblesFromLiveApps(state.liveApps, maxCount = 4)
        } else {
            LivePinBarMath.buildBubblesFromSummaries(state.appsForSelection, maxCount = 4)
        }
    }

    val maxAppBytes = remember(state.appsForSelection) {
        state.appsForSelection.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
    }

    Scaffold(
        containerColor = backdropBottom,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = backdropTop
                ),
                title = {
                    Column {
                        Text(
                            text = "Live Graph",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        val activeName = state.liveState.activeNetwork?.displayName ?: "Offline"
                        Text(
                            text = "$activeName  •  ↓ ${ByteFormatter.formatSpeed(state.liveState.downloadBytesPerSec, state.speedUnit)}  ↑ ${ByteFormatter.formatSpeed(state.liveState.uploadBytesPerSec, state.speedUnit)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
                    FilterChip(
                        selected = false,
                        onClick = viewModel::toggleSpeedUnit,
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        label = { Text(state.speedUnit.shortLabel, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.padding(end = 10.dp)
                    )
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(backdropTop, backdropBottom, backdropBottom)))
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                LivePinBarGraphCard(
                    selectedDate = state.selectedDate,
                    isToday = state.isToday,
                    hourlyPoints = state.hourlyPoints,
                    bubbles = bubbles,
                    selectedHour = state.selectedHour,
                    alertCount = state.alertCount,
                    onPrevDay = { viewModel.shiftDate(-1) },
                    onNextDay = { viewModel.shiftDate(1) },
                    onResetToday = viewModel::resetToday,
                    onSelectHour = viewModel::selectHour,
                    onOpenAppDetails = onOpenAppDetails,
                    onBellClick = onOpenLimits,
                    onExpandClick = onBack,
                    isExpandedMode = true,
                    chartHeight = 310.dp
                )
            }

            // Day summary strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GraphSummaryTile(
                        label = "Day Total",
                        value = ByteFormatter.formatBytes(state.dayTotalBytes),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    GraphSummaryTile(
                        label = "Download",
                        value = ByteFormatter.formatBytes(state.dayRxBytes),
                        color = dlColor,
                        modifier = Modifier.weight(1f)
                    )
                    GraphSummaryTile(
                        label = "Upload",
                        value = ByteFormatter.formatBytes(state.dayTxBytes),
                        color = ulColor,
                        modifier = Modifier.weight(1f)
                    )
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
                val selectedHour = state.selectedHour
                val sectionTitle = when {
                    selectedHour != null -> "Apps • ${LivePinBarMath.formatHourRangeLabel(selectedHour)}"
                    state.isToday -> "Apps Today"
                    else -> "Apps • ${LivePinBarMath.formatHeaderDateLabel(state.selectedDate)}"
                }
                NetSectionHeader(
                    title = sectionTitle,
                    trailing = {
                        if (selectedHour != null) {
                            StatusPill(
                                label = "Clear hour",
                                color = PinDownloadCyan,
                                modifier = Modifier.clickable { viewModel.selectHour(null) }
                            )
                        }
                    }
                )
            }

            item {
                if (state.appsForSelection.isEmpty()) {
                    EmptyInfoCard(
                        title = "No app traffic for this window",
                        body = "Tap another hour pin on the chart or switch days with the arrows above."
                    )
                } else {
                    NetSurfaceCard {
                        state.appsForSelection.forEachIndexed { idx, summary ->
                            val share = (summary.totalBytes.toDouble() / maxAppBytes.toDouble())
                                .toFloat()
                                .coerceIn(0f, 1f)
                            val rxShare = if (summary.totalBytes > 0L) {
                                (summary.receivedBytes.toFloat() / summary.totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else 1f

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenAppDetails(summary.app.id) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AppIconImage(
                                        packageName = summary.app.packageName,
                                        contentDescription = summary.app.applicationName,
                                        size = 40.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = summary.app.applicationName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "↓ ${ByteFormatter.formatBytes(summary.receivedBytes)}   ↑ ${ByteFormatter.formatBytes(summary.transmittedBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = ByteFormatter.formatBytes(summary.totalBytes),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (summary.transmittedBytes > summary.receivedBytes) ulColor else dlColor
                                    )
                                }
                                // Stacked cyan/lime mini bar matching the pin-bar colors
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 52.dp)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    if (share > 0f) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth(share)
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                        ) {
                                            if (summary.receivedBytes > 0L) {
                                                LinearProgressIndicator(
                                                    progress = { 1f },
                                                    color = PinDownloadCyan,
                                                    trackColor = Color.Transparent,
                                                    modifier = Modifier
                                                        .weight(rxShare.coerceAtLeast(0.01f))
                                                        .height(5.dp)
                                                )
                                            }
                                            if (summary.transmittedBytes > 0L) {
                                                LinearProgressIndicator(
                                                    progress = { 1f },
                                                    color = PinUploadLime,
                                                    trackColor = Color.Transparent,
                                                    modifier = Modifier
                                                        .weight((1f - rxShare).coerceAtLeast(0.01f))
                                                        .height(5.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (idx < state.appsForSelection.lastIndex) {
                                NetHairlineDivider(startIndent = 66.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphSummaryTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
