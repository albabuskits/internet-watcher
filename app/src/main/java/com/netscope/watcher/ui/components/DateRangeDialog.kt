package com.netscope.watcher.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.netscope.watcher.domain.util.LocalDayBounds
import java.time.ZoneId

/**
 * Shared Material 3 date-range picker. The picker works in UTC day
 * milliseconds; [LocalDayBounds] converts the picked days to full local-day
 * bounds so reports do not lose hours at either end of the range.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomDateRangeDialog(
    initialStartMillis: Long?,
    initialEndMillis: Long?,
    onDismiss: () -> Unit,
    onApply: (startMillis: Long, endMillis: Long) -> Unit,
    zone: ZoneId = ZoneId.systemDefault()
) {
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStartMillis?.let {
            LocalDayBounds.localMillisToPickerMillis(it, zone)
        },
        initialSelectedEndDateMillis = initialEndMillis?.let {
            LocalDayBounds.localMillisToPickerMillis(it, zone)
        }
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = pickerState.selectedStartDateMillis != null,
                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp)),
                onClick = {
                    val start = pickerState.selectedStartDateMillis
                    val end = pickerState.selectedEndDateMillis ?: start
                    if (start != null && end != null) {
                        val (localStart, localEnd) =
                            LocalDayBounds.pickerMillisToLocalRange(start, end, zone)
                        onApply(localStart, localEnd)
                    }
                }
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
            ) {
                Text("Cancel")
            }
        }
    ) {
        DateRangePicker(
            state = pickerState,
            modifier = Modifier.padding(8.dp)
        )
    }
}
