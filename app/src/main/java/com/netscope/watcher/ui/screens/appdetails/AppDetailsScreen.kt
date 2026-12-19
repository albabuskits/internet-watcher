package com.netscope.watcher.ui.screens.appdetails

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.AppNetworkBreakdownRow
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.AppIconImage
import com.netscope.watcher.ui.components.ConfidenceBadge
import com.netscope.watcher.ui.components.NetHairlineDivider
import com.netscope.watcher.ui.components.NetHeroCard
import com.netscope.watcher.ui.components.NetIconBadge
import com.netscope.watcher.ui.components.NetSectionHeader
import com.netscope.watcher.ui.components.NetSurfaceCard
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = app?.applicationName ?: "App Details",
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (app != null) {
                item {
                    NetSurfaceCard(cornerRadius = 20.dp) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppIconImage(
                                    packageName = app.packageName,
                                    contentDescription = app.applicationName,
                                    size = 54.dp
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        app.applicationName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    StatusPill("UID ${app.uid}", MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (app.isSharedUid && app.sharedPackages.size > 1) {
                                Text(
                                    text = "Shared UID: Android counts traffic per Linux UID across ${app.sharedPackages.joinToString()}",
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
                    val accent = if (state.isBlocked) CrimsonAlert else EmeraldUpload
                    NetHeroCard(
                        accentStart = accent,
                        accentEnd = MaterialTheme.colorScheme.surface,
                        cornerRadius = 20.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NetIconBadge(
                                icon = if (state.isBlocked) Icons.Rounded.Block else Icons.Rounded.Shield,
                                tint = accent,
                                size = 38.dp,
                                iconSize = 20.dp,
                                cornerRadius = 12.dp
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
                                        "Disconnect this app via local on-device VPN"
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

            item {
                NetworkSelectorBar(
                    selectedFilter = state.selectedFilter,
                    networks = state.networks,
                    onSelectFilter = viewModel::selectFilter
                )
            }

            item {
                val chipShape = RoundedCornerShape(12.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppGraphPeriod.entries.forEach { period ->
                        val selected = state.graphPeriod == period
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectGraphPeriod(period) },
                            shape = chipShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            ),
                            label = { Text(period.label, style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.netScopeFocusRing(chipShape)
                        )
                    }
                }
            }

            item {
                NetHeroCard(accentStart = CyanDownload, accentEnd = EmeraldUpload) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "${state.graphPeriod.label} usage",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ByteFormatter.formatBytes(state.filteredTotalBytes),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(ByteFormatter.formatBytes(state.filteredRxBytes), style = MaterialTheme.typography.titleMedium, color = CyanDownload, fontWeight = FontWeight.Bold)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text("Upload", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(ByteFormatter.formatBytes(state.filteredTxBytes), style = MaterialTheme.typography.titleMedium, color = EmeraldUpload, fontWeight = FontWeight.Bold)
                            }
                        }
                        ProportionalSplitBar(
                            leftLabel = "Wi-Fi",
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
                NetSurfaceCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "${state.graphPeriod.label} Usage Graph",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        TrafficTimelineVicoChart(points = state.chartPoints)
                    }
                }
            }

            item {
                NetSectionHeader(title = "Per-Network Breakdown")
            }

            item {
                if (state.networkBreakdown.isEmpty()) {
                    EmptyInfoCard(
                        title = "No per-network records in this window",
                        body = "As this app transfers data across Wi-Fi SSIDs or Mobile networks, each network appears in its own isolated row."
                    )
                } else {
                    NetSurfaceCard {
                        state.networkBreakdown.forEachIndexed { index, row ->
                            PerSsidBreakdownRow(
                                row = row,
                                onClick = { onOpenNetworkDetails(row.network.id) }
                            )
                            if (index < state.networkBreakdown.lastIndex) {
                                NetHairlineDivider(startIndent = 62.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerSsidBreakdownRow(
    row: AppNetworkBreakdownRow,
    onClick: () -> Unit
) {
    val isMobile = row.network.networkType == NetworkType.MOBILE
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .netScopeFocusRing(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NetIconBadge(
                icon = if (isMobile) Icons.Rounded.CellTower else Icons.Rounded.Wifi,
                tint = if (isMobile) AmberMobile else IndigoWifi,
                size = 36.dp,
                iconSize = 18.dp,
                cornerRadius = 10.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    row.network.networkName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "↓ ${ByteFormatter.formatBytes(row.receivedBytes)}  •  ↑ ${ByteFormatter.formatBytes(row.transmittedBytes)}",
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
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(16.dp)
            )
        }
        Row(
            modifier = Modifier.padding(start = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ConfidenceBadge(row.confidenceLevel)
            row.network.securityType?.let {
                StatusPill(it, MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
