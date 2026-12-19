package com.netscope.watcher.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.netscope.watcher.domain.model.TimeRangeFilter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeRangeBar(
    selectedRange: TimeRangeFilter,
    onSelectRange: (TimeRangeFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomDialog by remember { mutableStateOf(false) }

    val presets = listOf(
        TimeRangeFilter.LastHour,
        TimeRangeFilter.Today,
        TimeRangeFilter.Yesterday,
        TimeRangeFilter.Last7Days,
        TimeRangeFilter.Last30Days,
        TimeRangeFilter.ThisMonth,
        TimeRangeFilter.PreviousMonth
    )

    val chipShape = RoundedCornerShape(12.dp)
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surface,
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
        selectedLabelColor = MaterialTheme.colorScheme.primary,
        selectedLeadingIconColor = MaterialTheme.colorScheme.primary
    )
    val chipBorder = FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = false,
        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
        selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    )

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { preset ->
            val selected = selectedRange::class == preset::class
            FilterChip(
                selected = selected,
                onClick = { onSelectRange(preset) },
                label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                shape = chipShape,
                colors = chipColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                ),
                modifier = Modifier.netScopeFocusRing(chipShape)
            )
        }
        val isCustom = selectedRange is TimeRangeFilter.Custom
        FilterChip(
            selected = isCustom,
            onClick = { showCustomDialog = true },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
            },
            label = { Text("Custom", style = MaterialTheme.typography.labelMedium) },
            shape = chipShape,
            colors = chipColors,
            border = if (isCustom) {
                FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = true,
                    selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                )
            } else {
                chipBorder
            },
            modifier = Modifier.netScopeFocusRing(chipShape)
        )
    }

    if (showCustomDialog) {
        val currentCustom = selectedRange as? TimeRangeFilter.Custom
        CustomDateRangeDialog(
            initialStartMillis = currentCustom?.startMillis,
            initialEndMillis = currentCustom?.endMillis,
            onDismiss = { showCustomDialog = false },
            onApply = { startMillis, endMillis ->
                onSelectRange(TimeRangeFilter.Custom(startMillis, endMillis))
                showCustomDialog = false
            }
        )
    }
}
