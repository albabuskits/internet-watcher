package com.netscope.watcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi

@Composable
fun NetworkSelectorBar(
    selectedFilter: NetworkFilter,
    networks: List<NetworkRecord>,
    onSelectFilter: (NetworkFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    val resolvedLabel = remember(selectedFilter, networks) {
        when (selectedFilter) {
            is NetworkFilter.SingleNetwork -> networks.firstOrNull { it.id == selectedFilter.networkId }?.networkName
                ?: selectedFilter.name
            else -> selectedFilter.displayLabel
        }
    }

    val leadingIcon = when (selectedFilter) {
        NetworkFilter.AllNetworks -> Icons.Rounded.Public
        NetworkFilter.AllWifi -> Icons.Rounded.Wifi
        NetworkFilter.AllMobile -> Icons.Rounded.CellTower
        is NetworkFilter.SimSlot -> Icons.Rounded.SimCard
        is NetworkFilter.SingleNetwork -> {
            val type = networks.firstOrNull { it.id == selectedFilter.networkId }?.networkType
            if (type == NetworkType.MOBILE) Icons.Rounded.CellTower else Icons.Rounded.Wifi
        }
    }

    val iconTint = when (selectedFilter) {
        NetworkFilter.AllNetworks -> MaterialTheme.colorScheme.primary
        NetworkFilter.AllWifi -> IndigoWifi
        NetworkFilter.AllMobile, is NetworkFilter.SimSlot -> AmberMobile
        is NetworkFilter.SingleNetwork -> {
            val type = networks.firstOrNull { it.id == selectedFilter.networkId }?.networkType
            if (type == NetworkType.MOBILE) AmberMobile else IndigoWifi
        }
    }

    val wifiNetworks = remember(networks) {
        networks.filter { it.networkType == NetworkType.WIFI }
    }
    val simSlots = remember(networks) {
        networks.mapNotNull { it.simSlotIndex }.distinct().sorted()
    }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .netScopeFocusRing(RoundedCornerShape(16.dp))
                .clickable { expanded = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                NetIconBadge(
                    icon = leadingIcon,
                    tint = iconTint,
                    size = 34.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = resolvedLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Filter network",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Select network filter",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(300.dp)
        ) {
            SelectorOptionItem(
                label = "All Networks",
                subtitle = "Combined Wi-Fi & Mobile",
                selected = selectedFilter is NetworkFilter.AllNetworks,
                icon = Icons.Rounded.Public,
                tint = MaterialTheme.colorScheme.primary
            ) {
                onSelectFilter(NetworkFilter.AllNetworks)
                expanded = false
            }

            SelectorOptionItem(
                label = "All Wi-Fi",
                subtitle = "Every tracked Wi-Fi SSID",
                selected = selectedFilter is NetworkFilter.AllWifi,
                icon = Icons.Rounded.Wifi,
                tint = IndigoWifi
            ) {
                onSelectFilter(NetworkFilter.AllWifi)
                expanded = false
            }

            if (wifiNetworks.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "WI-FI NETWORKS (PER SSID)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
                wifiNetworks.forEach { net ->
                    val isSelected = selectedFilter is NetworkFilter.SingleNetwork &&
                        selectedFilter.networkId == net.id
                    DropdownMenuItem(
                        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (net.isActive) EmeraldUpload else Color.Transparent)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = net.networkName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${ByteFormatter.formatBytes(net.totalBytes)} • ${net.sessionCount} sessions",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            onSelectFilter(NetworkFilter.SingleNetwork(net.id, net.networkName))
                            expanded = false
                        }
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = "CELLULAR DATA",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )

            SelectorOptionItem(
                label = "Mobile Data",
                subtitle = "All cellular SIMs combined",
                selected = selectedFilter is NetworkFilter.AllMobile,
                icon = Icons.Rounded.CellTower,
                tint = AmberMobile
            ) {
                onSelectFilter(NetworkFilter.AllMobile)
                expanded = false
            }

            val slotsToShow = if (simSlots.isEmpty()) listOf(0, 1) else simSlots
            slotsToShow.forEach { slot ->
                SelectorOptionItem(
                    label = "SIM ${slot + 1}",
                    subtitle = networks.firstOrNull { it.simSlotIndex == slot }?.networkName
                        ?: "Cellular slot ${slot + 1}",
                    selected = selectedFilter is NetworkFilter.SimSlot && selectedFilter.slotIndex == slot,
                    icon = Icons.Rounded.SimCard,
                    tint = AmberMobile
                ) {
                    onSelectFilter(NetworkFilter.SimSlot(slot))
                    expanded = false
                }
            }
        }
    }
}

@Composable
private fun SelectorOptionItem(
    label: String,
    subtitle: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        onClick = onClick
    )
}
