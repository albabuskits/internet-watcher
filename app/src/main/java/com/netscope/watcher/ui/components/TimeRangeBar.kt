package com.netscope.watcher.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    selectedLabelColor = MaterialTheme.colorScheme.primary
                )
            )
        }
        val isCustom = selectedRange is TimeRangeFilter.Custom
        FilterChip(
            selected = isCustom,
            onClick = { showCustomDialog = true },
            label = { Text("Custom", style = MaterialTheme.typography.labelMedium) },
            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                selectedLabelColor = MaterialTheme.colorScheme.primary
            )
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
