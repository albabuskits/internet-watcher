package com.netscope.watcher.ui.screens.apps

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.ConfidenceBadge
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TimeRangeBar
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.screens.dashboard.EmptyInfoCard
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.AppsViewModel

@Composable
fun AppsScreen(
    onOpenAppDetails: (Long) -> Unit,
    viewModel: AppsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val totalFilteredBytes = remember(state.apps) { state.apps.sumOf { it.totalBytes } }
    val maxAppBytes = remember(state.apps) {
        state.apps.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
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
                    Text("Apps", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "See which apps used the most data. Tap an app for details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.apps.isNotEmpty()) {
                    StatusPill(
                        label = "${state.apps.size} • ${ByteFormatter.formatBytes(totalFilteredBytes)}",
                        color = MaterialTheme.colorScheme.primary
                    )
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
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearch,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search app name or package...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.updateSearch("") },
                            modifier = Modifier.netScopeFocusRing(CircleShape)
                        ) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SortOrder.entries.forEach { sort ->
                    FilterChip(
                        selected = state.sortOrder == sort,
                        onClick = { viewModel.selectSortOrder(sort) },
                        label = { Text(sort.label, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                    )
                }
                FilterChip(
                    selected = state.includeSystemApps,
                    onClick = viewModel::toggleSystemApps,
                    label = { Text("System Apps", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                )
            }
        }

        if (state.apps.isEmpty()) {
            item {
                EmptyInfoCard(
                    title = "No matching application usage",
                    body = "No recorded traffic matches the current network filter, time window, and search query."
                )
            }
        } else {
            items(state.apps, key = { it.app.id }) { item ->
                AppUsageRowCard(
                    item = item,
                    maxBytes = maxAppBytes,
                    onClick = { onOpenAppDetails(item.app.id) }
                )
            }
        }
    }
}

@Composable
private fun AppUsageRowCard(
    item: AppUsageSummary,
    maxBytes: Long,
    onClick: () -> Unit
) {
    val share = (item.totalBytes.toDouble() / maxBytes.coerceAtLeast(1L).toDouble())
        .toFloat()
        .coerceIn(0f, 1f)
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(
                    packageName = item.app.packageName,
                    contentDescription = item.app.applicationName,
                    size = 44.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.app.applicationName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.app.packageName} • UID ${item.app.uid}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = ByteFormatter.formatBytes(item.totalBytes),
                    style = MaterialTheme.typography.titleMedium,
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
                    Text(
                        text = "↓ ${ByteFormatter.formatBytes(item.receivedBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanDownload
                    )
                    Text(
                        text = "↑ ${ByteFormatter.formatBytes(item.transmittedBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldUpload
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.wifiBytes > 0L) {
                        StatusPill("Wi-Fi ${ByteFormatter.formatBytes(item.wifiBytes)}", IndigoWifi)
                    }
                    if (item.mobileBytes > 0L) {
                        StatusPill("Mob ${ByteFormatter.formatBytes(item.mobileBytes)}", AmberMobile)
                    }
                }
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

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ConfidenceBadge(item.primaryConfidence)
                if (item.app.isSharedUid && item.app.sharedPackages.size > 1) {
                    StatusPill("Shared UID (${item.app.sharedPackages.size} apps)", AmberMobile)
                }
            }
        }
    }
}
