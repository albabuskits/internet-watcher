package com.netscope.watcher.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Draws a high-contrast focus ring when the next focus target in this modifier
 * chain is focused. Essential on Android TV / D-pad devices where hover and
 * touch feedback do not exist, and also helpful with keyboards on tablets.
 *
 * Apply it before `.clickable(...)` / `.selectable(...)` (or pass it as the
 * `modifier` of a Material component) so onFocusChanged observes that target.
 * The transparent border is always present, avoiding layout/focus changes when
 * focus enters or leaves.
 */
@Composable
fun Modifier.netScopeFocusRing(
    shape: Shape = RoundedCornerShape(12.dp),
    width: Dp = 2.dp
): Modifier {
    val focusColor = MaterialTheme.colorScheme.primary
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .border(
            width = width,
            color = if (focused) focusColor else Color.Transparent,
            shape = shape
        )
}
