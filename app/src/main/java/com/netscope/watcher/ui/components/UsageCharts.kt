package com.netscope.watcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.common.shape.toVicoShape
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer

@Composable
fun TrafficTimelineVicoChart(
    points: List<TimeSeriesUsagePoint>,
    modifier: Modifier = Modifier
) {
    val modelProducer = remember { CartesianChartModelProducer() }
    val safePoints = remember(points) {
        if (points.isEmpty()) listOf(TimeSeriesUsagePoint(0L, "-", 0L, 0L)) else points
    }

    val rxMb = remember(safePoints) {
        safePoints.map { (it.receivedBytes.toDouble() / 1_048_576.0).coerceAtLeast(0.0) }
    }
    val txMb = remember(safePoints) {
        safePoints.map { (it.transmittedBytes.toDouble() / 1_048_576.0).coerceAtLeast(0.0) }
    }
    val hasNonZero = remember(rxMb, txMb) { rxMb.any { it > 0.0 } || txMb.any { it > 0.0 } }

    LaunchedEffect(safePoints) {
        modelProducer.runTransaction {
            columnSeries {
                series(if (hasNonZero) rxMb else List(safePoints.size) { 0.01 })
                series(if (hasNonZero) txMb else List(safePoints.size) { 0.0 })
            }
        }
    }

    val axisTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelComponent = rememberTextComponent(color = axisTextColor)

    val bottomFormatter = remember(safePoints) {
        CartesianValueFormatter { _, x, _ ->
            val idx = x.toInt().coerceIn(0, safePoints.lastIndex)
            safePoints[idx].label
        }
    }
    val startFormatter = remember {
        CartesianValueFormatter { _, y, _ ->
            if (y < 0.05) "0"
            else if (y >= 1024.0) "%.1fG".format(y / 1024.0)
            else "%.0fM".format(y)
        }
    }

    Column(modifier = modifier) {
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberColumnCartesianLayer(
                    columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                        rememberLineComponent(
                            fill = fill(CyanDownload),
                            thickness = 9.dp,
                            shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp).toVicoShape()
                        ),
                        rememberLineComponent(
                            fill = fill(EmeraldUpload),
                            thickness = 9.dp,
                            shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp).toVicoShape()
                        )
                    )
                ),
                startAxis = VerticalAxis.rememberStart(
                    label = labelComponent,
                    valueFormatter = startFormatter
                ),
                bottomAxis = HorizontalAxis.rememberBottom(
                    label = labelComponent,
                    valueFormatter = bottomFormatter
                )
            ),
            modelProducer = modelProducer,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
        )
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChartLegendDot(color = CyanDownload, label = "Download")
            ChartLegendDot(color = EmeraldUpload, label = "Upload")
        }
    }
}

@Composable
fun LiveSpeedSparklineChart(
    speedHistory: List<Pair<Long, Long>>,
    speedUnit: SpeedUnit = SpeedUnit.BYTES,
    modifier: Modifier = Modifier
) {
    val modelProducer = remember { CartesianChartModelProducer() }
    val samples = remember(speedHistory) {
        if (speedHistory.isEmpty()) List(12) { 0L to 0L } else speedHistory
    }

    LaunchedEffect(samples, speedUnit) {
        modelProducer.runTransaction {
            lineSeries {
                val scale: (Long) -> Double = { bytesPerSec ->
                    when (speedUnit) {
                        SpeedUnit.BYTES -> (bytesPerSec.toDouble() / 1024.0).coerceAtLeast(0.0)
                        SpeedUnit.BITS -> (bytesPerSec.toDouble() * 8.0 / 1000.0).coerceAtLeast(0.0)
                    }
                }
                series(samples.map { scale(it.first) })
                series(samples.map { scale(it.second) })
            }
        }
    }

    val axisTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelComponent = rememberTextComponent(color = axisTextColor)
    val startFormatter = remember(speedUnit) {
        CartesianValueFormatter { _, y, _ ->
            when (speedUnit) {
                SpeedUnit.BYTES -> if (y >= 1024.0) "%.1fM/s".format(y / 1024.0) else "%.0fK/s".format(y)
                SpeedUnit.BITS -> if (y >= 1000.0) "%.1fMbps".format(y / 1000.0) else "%.0fKbps".format(y)
            }
        }
    }

    Column(modifier = modifier) {
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberLineCartesianLayer(
                    lineProvider = LineCartesianLayer.LineProvider.series(
                        LineCartesianLayer.rememberLine(
                            fill = LineCartesianLayer.LineFill.single(fill(CyanDownload)),
                            areaFill = LineCartesianLayer.AreaFill.single(fill(CyanDownload.copy(alpha = 0.20f)))
                        ),
                        LineCartesianLayer.rememberLine(
                            fill = LineCartesianLayer.LineFill.single(fill(EmeraldUpload)),
                            areaFill = LineCartesianLayer.AreaFill.single(fill(EmeraldUpload.copy(alpha = 0.16f)))
                        )
                    )
                ),
                startAxis = VerticalAxis.rememberStart(
                    label = labelComponent,
                    valueFormatter = startFormatter
                )
            ),
            modelProducer = modelProducer,
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ChartLegendDot(CyanDownload, "Download Speed")
            ChartLegendDot(EmeraldUpload, "Upload Speed")
        }
    }
}

@Composable
fun ProportionalSplitBar(
    leftLabel: String,
    leftBytes: Long,
    leftColor: Color,
    rightLabel: String,
    rightBytes: Long,
    rightColor: Color,
    modifier: Modifier = Modifier
) {
    val sum = leftBytes + rightBytes
    val total = sum.coerceAtLeast(1L)
    val leftRatio = (leftBytes.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    val leftPct = if (sum > 0L) ((leftBytes * 100.0) / total.toDouble()).toInt() else 0
    val rightPct = if (sum > 0L) 100 - leftPct else 0

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (sum > 0L) {
                drawRoundRect(
                    color = rightColor,
                    size = size,
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                )
                if (leftRatio > 0f) {
                    drawRoundRect(
                        color = leftColor,
                        size = Size(size.width * leftRatio, size.height),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(leftColor))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$leftLabel: ${ByteFormatter.formatBytes(leftBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (sum > 0L) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "$leftPct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(rightColor))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$rightLabel: ${ByteFormatter.formatBytes(rightBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (sum > 0L) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "$rightPct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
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
