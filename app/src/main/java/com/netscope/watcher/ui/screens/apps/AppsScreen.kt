package com.netscope.watcher.ui.screens.apps

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.ConfidenceBadge
import com.netscope.watcher.ui.components.NetworkSelectorBar
import com.netscope.watcher.ui.components.StatusPill
import com.netscope.watcher.ui.components.TimeRangeBar
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.screens.dashboard.EmptyInfoCard
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
import com.netscope.watcher.ui.viewmodel.AppsViewModel

@Composable
fun AppsScreen(
    onOpenAppDetails: (Long) -> Unit,
    viewModel: AppsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val totalFilteredBytes = remember(state.apps) { state.apps.sumOf { it.totalBytes } }
    val maxAppBytes = remember(state.apps) {
        state.apps.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
    }

    var pendingBlockApp by remember { mutableStateOf<AppRecord?>(null) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val appToBlock = pendingBlockApp
            pendingBlockApp = null
            if (appToBlock != null) {
                viewModel.setAppBlocked(appToBlock, blocked = true, enableFirewallIfReady = true)
            } else {
                viewModel.setVpnFirewallEnabled(true)
            }
        } else {
            pendingBlockApp = null
        }
    }

    val requestEnableFirewall: (AppRecord?) -> Unit = { appToBlock ->
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            pendingBlockApp = appToBlock
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            if (appToBlock != null) {
                viewModel.setAppBlocked(appToBlock, blocked = true, enableFirewallIfReady = true)
            } else {
                viewModel.setVpnFirewallEnabled(true)
            }
        }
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
                    Text("Apps & Firewall", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Inspect usage or tap the shield icon to disconnect an app from the internet.",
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

        // Compact VPN Firewall Control Card
        item {
            val isActive = state.isFirewallTunnelActive
            val statusColor = when {
                isActive -> CrimsonAlert
                state.vpnFirewallEnabled -> AmberMobile
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val statusText = when {
                isActive -> "Blocking ${state.blockedCount} app(s) on Wi-Fi & Mobile via local VPN"
                state.vpnFirewallEnabled && state.blockedCount == 0 ->
                    "Armed • Tap any app's shield icon below to block it"
                state.blockedCount > 0 ->
                    "Paused • ${state.blockedCount} app(s) selected"
                else -> "Local on-device VPN blocks only selected apps"
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (isActive) CrimsonAlert.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isActive) "VPN Firewall Active" else "VPN App Blocker",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.vpnFirewallEnabled,
                        onCheckedChange = { enable ->
                            if (enable) requestEnableFirewall(null)
                            else viewModel.setVpnFirewallEnabled(false)
                        },
                        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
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
                placeholder = { Text("Search any app to view or block...") },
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
                FilterChip(
                    selected = state.showBlockedOnly,
                    onClick = viewModel::toggleBlockedOnly,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Block,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (state.showBlockedOnly) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    label = {
                        Text(
                            if (state.blockedCount > 0) "Blocked (${state.blockedCount})" else "Blocked",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                )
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
                    title = if (state.showBlockedOnly) "No blocked apps yet" else "No matching application usage",
                    body = if (state.showBlockedOnly) {
                        "Turn off the Blocked filter and tap the shield icon next to any app to disconnect it from the internet."
                    } else {
                        "No recorded traffic matches the current network filter, time window, and search query."
                    }
                )
            }
        } else {
            items(state.apps, key = { it.app.id }) { item ->
                val canBlock = FirewallPackages.blockablePackagesFor(item.app, context.packageName).isNotEmpty()
                val isBlocked = FirewallPackages.isAppBlocked(item.app, state.blockedPackages, context.packageName)
                AppUsageRowCard(
                    item = item,
                    maxBytes = maxAppBytes,
                    canBlock = canBlock,
                    isBlocked = isBlocked,
                    onToggleBlock = {
                        if (isBlocked) {
                            viewModel.setAppBlocked(item.app, blocked = false)
                        } else {
                            if (!state.vpnFirewallEnabled || VpnService.prepare(context) != null) {
                                requestEnableFirewall(item.app)
                            } else {
                                viewModel.setAppBlocked(item.app, blocked = true, enableFirewallIfReady = true)
                            }
                        }
                    },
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
    canBlock: Boolean,
    isBlocked: Boolean,
    onToggleBlock: () -> Unit,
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
            .border(
                width = 1.dp,
                color = if (isBlocked) CrimsonAlert.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(16.dp)
            )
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = item.app.applicationName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isBlocked) {
                            StatusPill("BLOCKED", CrimsonAlert)
                        }
                    }
                    Text(
                        text = "${ByteFormatter.formatBytes(item.totalBytes)}  •  ↓ ${ByteFormatter.formatBytes(item.receivedBytes)}  ↑ ${ByteFormatter.formatBytes(item.transmittedBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (canBlock) {
                    IconButton(
                        onClick = onToggleBlock,
                        modifier = Modifier.netScopeFocusRing(CircleShape)
                    ) {
                        Icon(
                            imageVector = if (isBlocked) Icons.Rounded.Block else Icons.Rounded.Wifi,
                            contentDescription = if (isBlocked) "Allow internet for ${item.app.applicationName}" else "Block internet for ${item.app.applicationName}",
                            tint = if (isBlocked) CrimsonAlert else EmeraldUpload
                        )
                    }
                }
            }

            if (item.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { share },
                    color = if (isBlocked) CrimsonAlert else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConfidenceBadge(item.primaryConfidence)
                    if (item.app.isSharedUid && item.app.sharedPackages.size > 1) {
                        StatusPill("Shared UID (${item.app.sharedPackages.size})", AmberMobile)
                    }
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
        }
    }
}
