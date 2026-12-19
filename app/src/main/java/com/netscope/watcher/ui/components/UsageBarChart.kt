package com.netscope.watcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netscope.watcher.domain.model.UsageBarDatum
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload

private val ChartHeight = 150.dp
private val BarWidth = 26.dp
private val SlotWidth = 46.dp

/**
 * Horizontally scrollable stacked column chart. Each bar is tappable and shows
 * the exact down/up bytes for its own bucket, network, or app. Unlike a fixed
 * width chart this keeps 180-day custom ranges readable because bars scroll
 * instead of shrinking to hairlines.
 */
@Composable
fun UsageBarChart(
    bars: List<UsageBarDatum>,
    modifier: Modifier = Modifier,
    emptyText: String = "No usage recorded in this range"
) {
    if (bars.isEmpty()) {
        Text(
            text = emptyText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
        return
    }

    var selectedIndex by remember(bars) { mutableStateOf<Int?>(null) }
    val maxBytes = remember(bars) { bars.maxOf { it.totalBytes }.coerceAtLeast(1L) }
    val showValueLabels = bars.size <= 24
    val selectedBar = selectedIndex?.let(bars::getOrNull)

    Column(modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = selectedBar?.let {
                    "${it.detail} • ↓ ${ByteFormatter.formatBytes(it.receivedBytes)}   ↑ ${ByteFormatter.formatBytes(it.transmittedBytes)}"
                } ?: "Tap a bar for its exact values",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "max ${ByteFormatter.formatBytes(maxBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            bars.forEachIndexed { index, bar ->
                BarColumn(
                    bar = bar,
                    maxBytes = maxBytes,
                    selected = index == selectedIndex,
                    dimmed = selectedIndex != null && index != selectedIndex,
                    showValueLabel = showValueLabels,
                    onClick = {
                        selectedIndex = if (selectedIndex == index) null else index
                    }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ChartLegendDot(CyanDownload, "Download")
            ChartLegendDot(EmeraldUpload, "Upload")
        }
    }
}

@Composable
private fun BarColumn(
    bar: UsageBarDatum,
    maxBytes: Long,
    selected: Boolean,
    dimmed: Boolean,
    showValueLabel: Boolean,
    onClick: () -> Unit
) {
    val ratio = (bar.totalBytes.toDouble() / maxBytes.toDouble()).coerceIn(0.0, 1.0)
    val barHeight: Dp = if (bar.totalBytes <= 0L) {
        2.dp
    } else {
        (ChartHeight * ratio.toFloat()).coerceAtLeast(4.dp)
    }

    Column(
        modifier = Modifier
            .width(SlotWidth)
            .clip(RoundedCornerShape(6.dp))
            .netScopeFocusRing(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showValueLabel) {
            Text(
                text = if (bar.totalBytes > 0L) ByteFormatter.formatBytes(bar.totalBytes) else "",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(SlotWidth)
            )
        }

        Box(
            modifier = Modifier
                .height(ChartHeight)
                .fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter
        ) {
            if (bar.totalBytes <= 0L) {
                Box(
                    modifier = Modifier
                        .width(BarWidth)
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                )
            } else {
                Column(
                    modifier = Modifier
                        .width(BarWidth)
                        .height(barHeight)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                        .alpha(if (dimmed) 0.4f else 1f)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp)
                                )
                            } else {
                                Modifier
                            }
                        )
                ) {
                    if (bar.transmittedBytes > 0L) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(bar.transmittedBytes.toFloat())
                                .background(EmeraldUpload)
                        )
                    }
                    if (bar.receivedBytes > 0L) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(bar.receivedBytes.toFloat())
                                .background(CyanDownload)
                        )
                    }
                }
            }
        }

        Text(
            text = bar.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(SlotWidth)
        )
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
