package com.netscope.watcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload

@Composable
fun ConfidenceBadge(
    confidence: ConfidenceLevel,
    modifier: Modifier = Modifier
) {
    val (label, color) = when (confidence) {
        ConfidenceLevel.EXACT_SESSION -> "Session Exact" to EmeraldUpload
        ConfidenceLevel.BOUNDARY_DELAYED -> "Switch Boundary" to CyanDownload
        ConfidenceLevel.RECONCILED_GAP -> "Gap Reconciled" to AmberMobile
        ConfidenceLevel.ESTIMATED_AGGREGATE -> "Estimated" to AmberMobile
    }
    StatusPill(label = label, color = color, modifier = modifier)
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}
