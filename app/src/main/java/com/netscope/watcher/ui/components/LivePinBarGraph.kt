package com.netscope.watcher.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.LiveAppTraffic
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.util.ByteFormatter
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// Iconic GlassWire-inspired live graph semantic colors
val PinDownloadCyan = Color(0xFF1FC8FF)
val PinDownloadCyanTextLight = Color(0xFF009CE0)
val PinDownloadCyanTextDark = Color(0xFF47D4FF)
val PinUploadLime = Color(0xFF8BE800)
val PinUploadLimeTextLight = Color(0xFF62B800)
val PinUploadLimeTextDark = Color(0xFFA0F228)
val PinPeakCoral = Color(0xFFFF5722)

data class GraphAppBubble(
    val uid: Int,
    val appId: Long?,
    val packageName: String,
    val appName: String,
    val downloadBytes: Long,
    val uploadBytes: Long,
    /** When true, [downloadBytes]/[uploadBytes] are bytes-per-second (current moment). */
    val displayAsSpeed: Boolean = false
) {
    val bytes: Long get() = downloadBytes + uploadBytes
    val isUploadDominant: Boolean get() = uploadBytes > downloadBytes
}

/**
 * Pure helper functions for the pin-bar hourly timeline graph and floating app bubbles.
 */
object LivePinBarMath {

    private val headerDateFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.US)
    private val axisDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val hourAmPmFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun dayBoundsMillis(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        return start to end
    }

    fun formatHeaderDateLabel(date: LocalDate): String = date.format(headerDateFormatter)

    fun formatAxisDateLabel(date: LocalDate): String = date.format(axisDateFormatter)

    fun formatHourRangeLabel(hour: Int): String {
        val clamped = hour.coerceIn(0, 23)
        val start = LocalTime.of(clamped, 0).format(hourAmPmFormatter)
        val end = LocalTime.of(clamped, 59).format(hourAmPmFormatter)
        return "$start – $end"
    }

    /**
     * Pads/aligns time-series buckets into an exact 24-slot hourly array (00..23)
     * for [date] in [zone].
     */
    fun normalizeTo24Hours(
        points: List<TimeSeriesUsagePoint>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TimeSeriesUsagePoint> {
        val byHour = HashMap<Int, Pair<Long, Long>>()
        points.forEach { pt ->
            val zdt = Instant.ofEpochMilli(pt.bucketEpochMillis).atZone(zone)
            if (zdt.toLocalDate() == date) {
                val h = zdt.hour
                val prev = byHour[h]
                byHour[h] = ((prev?.first ?: 0L) + pt.receivedBytes) to
                    ((prev?.second ?: 0L) + pt.transmittedBytes)
            }
        }
        return (0..23).map { hour ->
            val epoch = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
            val pair = byHour[hour]
            TimeSeriesUsagePoint(
                bucketEpochMillis = epoch,
                label = String.format(Locale.US, "%02d", hour),
                receivedBytes = pair?.first ?: 0L,
                transmittedBytes = pair?.second ?: 0L
            )
        }
    }

    fun findPeakHourIndex(points: List<TimeSeriesUsagePoint>): Int? {
        var bestIdx: Int? = null
        var bestBytes = 0L
        points.forEachIndexed { idx, pt ->
            if (pt.totalBytes > bestBytes) {
                bestBytes = pt.totalBytes
                bestIdx = idx
            }
        }
        return bestIdx
    }

    fun findLatestActiveHourIndex(
        points: List<TimeSeriesUsagePoint>,
        currentHour: Int,
        isToday: Boolean
    ): Int {
        if (points.isEmpty()) return 0
        // Live bubbles always belong to the current moment/hour bar, even if that
        // hour's persisted history has not been flushed yet.
        if (isToday) return currentHour.coerceIn(0, points.lastIndex)
        for (idx in points.lastIndex downTo 0) {
            if (points[idx].totalBytes > 0L) return idx
        }
        return points.lastIndex
    }

    /**
     * Today's current moment (with no hour selected or with the current hour tapped)
     * always shows instant per-app speed bubbles. Only past days or past hours use
     * cumulative hourly app summaries.
     */
    fun useLiveBubbles(
        isToday: Boolean,
        selectedHour: Int?,
        currentHour: Int
    ): Boolean = isToday && (selectedHour == null || selectedHour == currentHour)

    fun buildBubblesFromLiveApps(
        liveApps: List<LiveAppTraffic>,
        maxCount: Int = 4
    ): List<GraphAppBubble> {
        if (liveApps.isEmpty() || maxCount <= 0) return emptyList()
        return liveApps
            .filter { it.isCurrentlyActive && (it.momentTotalBytes > 0L || it.totalSpeedBytesPerSec > 0L) }
            .sortedWith(
                compareByDescending<LiveAppTraffic> { it.totalSpeedBytesPerSec }
                    .thenByDescending { it.momentTotalBytes }
                    .thenByDescending { it.lastActivityMillis }
            )
            .take(maxCount)
            .map { app ->
                // Show current-moment speed (bytes/sec) so the bubble reflects what the app
                // is using right now, not a cumulative 60s window total.
                GraphAppBubble(
                    uid = app.uid,
                    appId = app.appId,
                    packageName = app.packageName,
                    appName = app.applicationName,
                    downloadBytes = app.downloadBytesPerSec,
                    uploadBytes = app.uploadBytesPerSec,
                    displayAsSpeed = true
                )
            }
    }

    fun buildBubblesFromSummaries(
        summaries: List<AppUsageSummary>,
        maxCount: Int = 4
    ): List<GraphAppBubble> {
        if (summaries.isEmpty() || maxCount <= 0) return emptyList()
        return summaries
            .filter { it.totalBytes > 0L }
            .sortedByDescending { it.totalBytes }
            .take(maxCount)
            .map { summary ->
                GraphAppBubble(
                    uid = summary.app.uid,
                    appId = summary.app.id,
                    packageName = summary.app.packageName,
                    appName = summary.app.applicationName,
                    downloadBytes = summary.receivedBytes,
                    uploadBytes = summary.transmittedBytes,
                    displayAsSpeed = false
                )
            }
    }
}

/**
 * Compact GlassWire-inspired Live Pin-Bar Graph card embedded on Home (and reusable anywhere).
 */
@Composable
fun LivePinBarGraphCard(
    selectedDate: LocalDate,
    isToday: Boolean,
    hourlyPoints: List<TimeSeriesUsagePoint>,
    bubbles: List<GraphAppBubble>,
    selectedHour: Int?,
    alertCount: Int,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onResetToday: () -> Unit,
    onSelectHour: (Int?) -> Unit,
    onOpenAppDetails: (Long) -> Unit,
    onBellClick: () -> Unit,
    onExpandClick: (() -> Unit)? = null,
    isExpandedMode: Boolean = false,
    chartHeight: Dp = 215.dp,
    modifier: Modifier = Modifier
) {
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val canvasTopColor = if (isLight) Color(0xFFEAF8FC) else Color(0xFF0C1824)
    val canvasBottomColor = if (isLight) Color(0xFFF6FCFE) else Color(0xFF102030)
    val borderColor = if (isLight) Color(0xFFCDE9F0) else Color(0xFF20384D)
    val headerMutedColor = if (isLight) Color(0xFF6B93A1) else Color(0xFF8AA8BA)
    val headerTitleColor = if (isLight) Color(0xFF476F7D) else Color(0xFFE2EEF5)

    val shape = RoundedCornerShape(22.dp)
    val zone = remember { ZoneId.systemDefault() }
    val normalizedPoints = remember(hourlyPoints, selectedDate, zone) {
        LivePinBarMath.normalizeTo24Hours(hourlyPoints, selectedDate, zone)
    }
    val currentHour = LocalTime.now().hour
    val peakHourIndex = remember(normalizedPoints) {
        LivePinBarMath.findPeakHourIndex(normalizedPoints)
    }
    val activeHourIndex = remember(normalizedPoints, selectedHour, currentHour, isToday) {
        selectedHour?.coerceIn(0, 23)
            ?: LivePinBarMath.findLatestActiveHourIndex(normalizedPoints, currentHour, isToday)
    }
    val selectedPoint = selectedHour?.let { normalizedPoints.getOrNull(it) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(canvasTopColor, canvasBottomColor)))
            .border(1.dp, borderColor, shape)
            .padding(top = 12.dp, bottom = 10.dp)
    ) {
        // Header: Bell count | < 25 December > | Expand / Collapse
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Alert bell + count
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onBellClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                val bellColor = if (alertCount > 0) PinPeakCoral else headerMutedColor
                Icon(
                    imageVector = Icons.Rounded.NotificationsNone,
                    contentDescription = "Data limit alerts",
                    tint = bellColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = alertCount.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = bellColor
                )
            }

            // Date switcher: < 25 December >
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPrevDay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Previous day",
                        tint = headerMutedColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = LivePinBarMath.formatHeaderDateLabel(selectedDate),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = headerTitleColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !isToday, onClick = onResetToday)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !isToday, onClick = onNextDay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Next day",
                        tint = if (isToday) headerMutedColor.copy(alpha = 0.28f) else headerMutedColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Expand / collapse button
            if (onExpandClick != null) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onExpandClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isExpandedMode) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = if (isExpandedMode) "Close full screen" else "Expand live graph",
                        tint = headerMutedColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            } else {
                Spacer(Modifier.width(30.dp))
            }
        }

        Spacer(Modifier.height(6.dp))

        // Main interactive Pin-Bar Chart with Floating App Bubbles
        LivePinBarGraphCanvas(
            selectedDate = selectedDate,
            points = normalizedPoints,
            bubbles = bubbles,
            activeHourIndex = activeHourIndex,
            peakHourIndex = peakHourIndex,
            selectedHour = selectedHour,
            isToday = isToday,
            isLight = isLight,
            chartHeight = chartHeight,
            onSelectHour = onSelectHour,
            onOpenAppDetails = onOpenAppDetails,
            modifier = Modifier.fillMaxWidth()
        )

        // Selected hour breakdown pill (compact, only when user taps a bar)
        if (selectedPoint != null) {
            val pillBg = if (isLight) Color.White.copy(alpha = 0.9f) else Color(0xFF172738)
            val dlColor = if (isLight) PinDownloadCyanTextLight else PinDownloadCyanTextDark
            val ulColor = if (isLight) PinUploadLimeTextLight else PinUploadLimeTextDark
            Row(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(pillBg)
                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                    .clickable { onSelectHour(null) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = LivePinBarMath.formatHourRangeLabel(selectedHour),
                    style = MaterialTheme.typography.labelMedium,
                    color = headerTitleColor,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "↓ ${ByteFormatter.formatBytes(selectedPoint.receivedBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = dlColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "↑ ${ByteFormatter.formatBytes(selectedPoint.transmittedBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ulColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun LivePinBarGraphCanvas(
    selectedDate: LocalDate,
    points: List<TimeSeriesUsagePoint>,
    bubbles: List<GraphAppBubble>,
    activeHourIndex: Int,
    peakHourIndex: Int?,
    selectedHour: Int?,
    isToday: Boolean,
    isLight: Boolean,
    chartHeight: Dp,
    onSelectHour: (Int?) -> Unit,
    onOpenAppDetails: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxBytes = remember(points) {
        points.maxOfOrNull { it.totalBytes }?.coerceAtLeast(0L) ?: 0L
    }
    val safeMax = maxBytes.coerceAtLeast(1L)
    val guideColor = if (isLight) Color(0xFFBBDDE7) else Color(0xFF28435B)
    val ghostBarColor = if (isLight) Color(0xFFD8EEF4) else Color(0xFF1A2B3D)
    val axisLabelColor = if (isLight) Color(0xFF7CA3B0) else Color(0xFF7E9EB0)
    val scaleLabelColor = if (isLight) Color(0xFF6C97A6) else Color(0xFF8EB0C2)
    val selectedGlowColor = if (isLight) PinDownloadCyan.copy(alpha = 0.14f) else PinDownloadCyan.copy(alpha = 0.12f)

    val horizontalPad = 14.dp
    val topReservedForBubbles = 58.dp
    val bottomAxisHeight = 28.dp
    val totalHeight = chartHeight

    val density = LocalDensity.current

    Column(modifier = modifier) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeight)
                .padding(horizontal = horizontalPad)
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val bubbleReservePx = with(density) { topReservedForBubbles.toPx() }
            val baselineY = heightPx - with(density) { bottomAxisHeight.toPx() }
            val maxBarAreaHeight = (baselineY - bubbleReservePx).coerceAtLeast(40f)
            val slotCount = points.size.coerceAtLeast(24)
            val slotWidthPx = widthPx / slotCount.toFloat()
            val barWidthPx = (slotWidthPx * 0.56f).coerceIn(
                with(density) { 5.dp.toPx() },
                with(density) { 12.dp.toPx() }
            )

            // Max scale label + subtle hairline on top-left (like "566.54 MB")
            if (maxBytes > 0L) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(y = with(density) { (bubbleReservePx - 20.dp.toPx()).coerceAtLeast(0f).toDp() })
                ) {
                    Column {
                        Text(
                            text = ByteFormatter.formatBytes(maxBytes),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            fontWeight = FontWeight.Medium,
                            color = scaleLabelColor
                        )
                        Box(
                            modifier = Modifier
                                .width(76.dp)
                                .height(1.dp)
                                .background(guideColor.copy(alpha = 0.85f))
                        )
                    }
                }
            }

            // Main Canvas: ghost bars, pin bars (cyan DL top + lime UL pointed bottom), peak coral pin, axis ticks
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(points, selectedHour, slotWidthPx) {
                        detectTapGestures { offset ->
                            val tappedHour = (offset.x / slotWidthPx)
                                .toInt()
                                .coerceIn(0, (points.size - 1).coerceAtLeast(0))
                            if (selectedHour == tappedHour) {
                                onSelectHour(null)
                            } else {
                                onSelectHour(tappedHour)
                            }
                        }
                    }
            ) {
                // Draw subtle selected hour column backdrop
                val highlightIdx = selectedHour ?: if (isToday && maxBytes > 0L) activeHourIndex else null
                if (highlightIdx != null && highlightIdx in points.indices && selectedHour != null) {
                    val cx = (highlightIdx + 0.5f) * slotWidthPx
                    drawRect(
                        color = selectedGlowColor,
                        topLeft = Offset(cx - slotWidthPx * 0.5f, bubbleReservePx * 0.4f),
                        size = androidx.compose.ui.geometry.Size(slotWidthPx, baselineY - bubbleReservePx * 0.4f)
                    )
                }

                // Draw baseline hair ticks at 0, 6, 12, 18, 24
                val tickHours = listOf(0f, 6f, 12f, 18f, 23.5f)
                tickHours.forEach { h ->
                    val tx = (h * slotWidthPx).coerceIn(2f, size.width - 2f)
                    drawCircle(
                        color = guideColor,
                        radius = 1.6.dp.toPx(),
                        center = Offset(tx, baselineY + 8.dp.toPx())
                    )
                }

                // Draw each hourly pin-bar
                val minVisibleHeight = 16.dp.toPx().coerceAtMost(maxBarAreaHeight * 0.25f)
                val tipHeightFactor = 0.58f // How pointy the teardrop bottom tip is relative to bar width

                points.forEachIndexed { idx, pt ->
                    val cx = (idx + 0.5f) * slotWidthPx
                    val total = pt.totalBytes
                    val isDimmed = selectedHour != null && selectedHour != idx

                    if (total <= 0L) {
                        // Subtle ghost capsule on key intervals or past hours so timeline has rhythm
                        val showGhost = idx % 3 == 0 && (!isToday || idx <= activeHourIndex)
                        if (showGhost) {
                            val ghostH = (maxBarAreaHeight * 0.24f).coerceAtLeast(18.dp.toPx())
                            drawPinBar(
                                cx = cx,
                                bottomY = baselineY,
                                totalHeight = ghostH,
                                uploadFraction = 0f,
                                barWidth = barWidthPx,
                                tipHeight = barWidthPx * tipHeightFactor,
                                downloadColor = ghostBarColor.copy(alpha = if (isDimmed) 0.4f else 0.72f),
                                uploadColor = ghostBarColor.copy(alpha = if (isDimmed) 0.4f else 0.72f)
                            )
                        }
                    } else {
                        val ratio = (total.toDouble() / safeMax.toDouble()).toFloat().coerceIn(0f, 1f)
                        // Gentle perceptual boost for tiny bursts so they stay visible as cute pins
                        val shapedRatio = Math.pow(ratio.toDouble(), 0.78).toFloat().coerceIn(0f, 1f)
                        val barH = (minVisibleHeight + (maxBarAreaHeight - minVisibleHeight) * shapedRatio)
                            .coerceAtMost(maxBarAreaHeight)
                        val uploadFraction = (pt.transmittedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        val alpha = if (isDimmed) 0.36f else 1f
                        drawPinBar(
                            cx = cx,
                            bottomY = baselineY,
                            totalHeight = barH,
                            uploadFraction = uploadFraction,
                            barWidth = barWidthPx,
                            tipHeight = barWidthPx * tipHeightFactor,
                            downloadColor = PinDownloadCyan.copy(alpha = alpha),
                            uploadColor = PinUploadLime.copy(alpha = alpha)
                        )

                        // Coral-red teardrop alert/peak marker hovering above the peak bar
                        if (peakHourIndex == idx && maxBytes > 0L) {
                            val markerRadius = (barWidthPx * 0.48f).coerceIn(4.5.dp.toPx(), 7.dp.toPx())
                            val markerBottomY = (baselineY - barH - 4.dp.toPx()).coerceAtLeast(markerRadius * 2.4f)
                            drawTeardropMarker(
                                cx = cx,
                                bottomY = markerBottomY,
                                radius = markerRadius,
                                color = PinPeakCoral.copy(alpha = alpha)
                            )
                        }
                    }
                }
            }

            // Floating app bubbles: show one app at a time, keep it visible for a few
            // seconds, then roll it back and pop the next app in front. If only one app
            // is active it stays visible and pops up again when it stops/starts using internet.
            val latestBubbles by rememberUpdatedState(bubbles)
            val spotlightIds = bubbles.map { it.uid }
            val spotlightSignature = spotlightIds.joinToString("|")
            var spotlightUid by remember { mutableStateOf<Int?>(null) }
            var previousUids by remember { mutableStateOf<Set<Int>>(emptySet()) }
            LaunchedEffect(spotlightSignature) {
                val ids = spotlightIds
                val currentUidSet = ids.toSet()
                val newestUid = ids.firstOrNull { it !in previousUids }
                previousUids = currentUidSet
                spotlightUid = null
                if (ids.isEmpty()) return@LaunchedEffect

                // New app appears: show it in front first. Otherwise keep the rolling order.
                var index = newestUid?.let { uid -> ids.indexOf(uid) }?.takeIf { it >= 0 } ?: 0
                while (true) {
                    val currentIds = latestBubbles.map { it.uid }
                    if (currentIds.isEmpty()) {
                        spotlightUid = null
                        return@LaunchedEffect
                    }
                    // Follow current active ids while preserving carousel position.
                    if (index >= currentIds.size) index = 0
                    val current = currentIds[index % currentIds.size]
                    spotlightUid = current
                    delay(3_200L) // keep each pop-up readable for several seconds

                    // Brief hide/roll gap before the next pop-up.
                    spotlightUid = null
                    delay(260L)
                    val afterIds = latestBubbles.map { it.uid }
                    if (afterIds.isEmpty()) {
                        spotlightUid = null
                        return@LaunchedEffect
                    }
                    if (afterIds.size > 1) {
                        val curPos = afterIds.indexOf(current)
                        index = if (curPos >= 0) (curPos + 1) % afterIds.size else 0
                    } else {
                        // Single app still active: pop up again after a short pause.
                        index = 0
                    }
                }
            }
            val spotlightBubble = spotlightUid?.let { uid -> bubbles.firstOrNull { it.uid == uid } }
            if (bubbles.isNotEmpty()) {
                val targetIndex = activeHourIndex.coerceIn(0, (points.size - 1).coerceAtLeast(0))
                val targetPt = points.getOrNull(targetIndex)
                val targetRatio = if (targetPt != null && targetPt.totalBytes > 0L) {
                    Math.pow((targetPt.totalBytes.toDouble() / safeMax.toDouble()).coerceIn(0.0, 1.0), 0.78).toFloat()
                } else {
                    0.22f
                }
                val minVisiblePx = with(density) { 16.dp.toPx() }.coerceAtMost(maxBarAreaHeight * 0.25f)
                val barH = (minVisiblePx + (maxBarAreaHeight - minVisiblePx) * targetRatio)
                    .coerceAtMost(maxBarAreaHeight)
                val barTopY = baselineY - barH

                val bubbleWidthDp = 96.dp
                val bubbleHeightDp = 32.dp
                val edgeMarginPx = with(density) { 10.dp.toPx() }
                val bubbleWidthPx = with(density) { bubbleWidthDp.toPx() }
                val barCenterX = (targetIndex + 0.5f) * slotWidthPx
                val desiredLeftPx = (barCenterX - bubbleWidthPx / 2f).coerceIn(
                    edgeMarginPx,
                    (widthPx - bubbleWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                )
                val bubbleLeftDp by animateDpAsState(
                    targetValue = with(density) { desiredLeftPx.toDp() },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "bubbleAnchorX"
                )

                val desiredTopPx = (barTopY - with(density) { bubbleHeightDp.toPx() } - with(density) { 8.dp.toPx() }).coerceIn(
                    with(density) { 2.dp.toPx() },
                    (baselineY - with(density) { bubbleHeightDp.toPx() } - with(density) { 4.dp.toPx() })
                        .coerceAtLeast(with(density) { 2.dp.toPx() })
                )
                val bubbleTopDp by animateDpAsState(
                    targetValue = with(density) { desiredTopPx.toDp() },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "bubbleAnchorY"
                )

                Box(
                    modifier = Modifier
                        .offset(x = bubbleLeftDp, y = bubbleTopDp)
                        .width(bubbleWidthDp)
                        .height(bubbleHeightDp)
                        .zIndex(2f)
                ) {
                    AnimatedContent(
                        targetState = spotlightBubble,
                        transitionSpec = {
                            (
                                fadeIn(tween(220)) +
                                    scaleIn(initialScale = 0.84f, animationSpec = tween(240)) +
                                    slideInVertically(animationSpec = tween(240)) { fullHeight -> fullHeight / 3 }
                                ) togetherWith
                                (
                                    fadeOut(tween(180)) +
                                        scaleOut(targetScale = 0.9f, animationSpec = tween(180)) +
                                        slideOutVertically(animationSpec = tween(180)) { fullHeight -> -fullHeight / 4 }
                                    )
                        },
                        contentKey = { it?.uid ?: Int.MIN_VALUE },
                        label = "appBubbleSpotlight"
                    ) { current ->
                        if (current != null) {
                            FloatingAppBubblePill(
                                bubble = current,
                                isLight = isLight,
                                onClick = {
                                    current.appId?.let(onOpenAppDetails)
                                }
                            )
                        }
                    }
                }
            }

            // Bottom time labels matching GlassWire: "25 Dec   6:00 AM   12:00 PM   6:00 PM   26 Dec"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val startLabel = LivePinBarMath.formatAxisDateLabel(selectedDate)
                val endLabel = LivePinBarMath.formatAxisDateLabel(selectedDate.plusDays(1))
                listOf(startLabel, "6:00 AM", "12:00 PM", "6:00 PM", endLabel).forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Medium,
                        color = axisLabelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingAppBubblePill(
    bubble: GraphAppBubble,
    isLight: Boolean,
    onClick: () -> Unit
) {
    val pillBg = if (isLight) Color.White.copy(alpha = 0.97f) else Color(0xFF192A3D)
    val downloadColor = if (isLight) PinDownloadCyanTextLight else PinDownloadCyanTextDark
    val uploadColor = if (isLight) PinUploadLimeTextLight else PinUploadLimeTextDark
    val borderColor = if (isLight) Color(0xFFDCEEF4) else Color(0xFF2A4258)
    val shape = RoundedCornerShape(50)
    val valueStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 9.5.sp,
        lineHeight = 10.5.sp,
        fontWeight = FontWeight.Bold
    )

    Row(
        modifier = Modifier
            .width(96.dp)
            .height(32.dp)
            .shadow(
                elevation = if (isLight) 4.dp else 6.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.18f)
            )
            .clip(shape)
            .background(pillBg)
            .border(width = 0.8.dp, color = borderColor, shape = shape)
            .clickable(
                enabled = bubble.appId != null,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(start = 3.dp, end = 7.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isLight) Color(0xFF14202B) else Color(0xFF0B141D)),
            contentAlignment = Alignment.Center
        ) {
            AppIconImage(
                packageName = bubble.packageName,
                contentDescription = bubble.appName,
                size = 24.dp,
                shape = CircleShape,
                showBorder = false
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            val formatValue: (Long) -> String = { bytes ->
                if (bubble.displayAsSpeed) ByteFormatter.formatSpeed(bytes) else ByteFormatter.formatBytes(bytes)
            }
            if (bubble.downloadBytes > 0L) {
                Text(
                    text = formatValue(bubble.downloadBytes),
                    style = valueStyle,
                    color = downloadColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (bubble.uploadBytes > 0L) {
                Text(
                    text = formatValue(bubble.uploadBytes),
                    style = valueStyle,
                    color = uploadColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (bubble.downloadBytes <= 0L && bubble.uploadBytes <= 0L) {
                Text(
                    text = if (bubble.displayAsSpeed) ByteFormatter.formatSpeed(0L) else "0 B",
                    style = valueStyle,
                    color = downloadColor,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Draws the iconic GlassWire-style pin bar: semicircular rounded top cap,
 * straight sides, and a smooth pointed teardrop tip touching [bottomY].
 * The bottom [uploadFraction] is drawn in [uploadColor] and the upper portion
 * in [downloadColor].
 */
private fun DrawScope.drawPinBar(
    cx: Float,
    bottomY: Float,
    totalHeight: Float,
    uploadFraction: Float,
    barWidth: Float,
    tipHeight: Float,
    downloadColor: Color,
    uploadColor: Color
) {
    val halfW = barWidth / 2f
    val topY = bottomY - totalHeight
    val effectiveTipH = tipHeight.coerceAtMost(totalHeight * 0.48f)
    val shoulderY = bottomY - effectiveTipH
    val capRadius = halfW.coerceAtMost((shoulderY - topY).coerceAtLeast(halfW) * 0.55f)

    // Full pin silhouette path for clipping/filling download color
    val fullPath = Path().apply {
        moveTo(cx, bottomY)
        cubicTo(
            cx - halfW * 0.25f, bottomY - effectiveTipH * 0.28f,
            cx - halfW, shoulderY + effectiveTipH * 0.22f,
            cx - halfW, shoulderY
        )
        lineTo(cx - halfW, topY + capRadius)
        cubicTo(
            cx - halfW, topY,
            cx + halfW, topY,
            cx + halfW, topY + capRadius
        )
        lineTo(cx + halfW, shoulderY)
        cubicTo(
            cx + halfW, shoulderY + effectiveTipH * 0.22f,
            cx + halfW * 0.25f, bottomY - effectiveTipH * 0.28f,
            cx, bottomY
        )
        close()
    }

    drawPath(path = fullPath, color = downloadColor)

    // Upload portion on the bottom, clipped smoothly into the pin shape
    val clampedUpload = uploadFraction.coerceIn(0f, 1f)
    if (clampedUpload > 0.005f) {
        val uploadH = (totalHeight * clampedUpload).coerceAtLeast(effectiveTipH * 0.9f).coerceAtMost(totalHeight)
        val splitY = bottomY - uploadH
        val uploadPath = if (splitY >= shoulderY) {
            Path().apply {
                moveTo(cx, bottomY)
                cubicTo(
                    cx - halfW * 0.25f, bottomY - effectiveTipH * 0.28f,
                    cx - halfW, shoulderY + effectiveTipH * 0.22f,
                    cx - halfW, splitY
                )
                lineTo(cx + halfW, splitY)
                cubicTo(
                    cx + halfW, shoulderY + effectiveTipH * 0.22f,
                    cx + halfW * 0.25f, bottomY - effectiveTipH * 0.28f,
                    cx, bottomY
                )
                close()
            }
        } else {
            val cappedSplitY = splitY.coerceAtLeast(topY + capRadius)
            Path().apply {
                moveTo(cx, bottomY)
                cubicTo(
                    cx - halfW * 0.25f, bottomY - effectiveTipH * 0.28f,
                    cx - halfW, shoulderY + effectiveTipH * 0.22f,
                    cx - halfW, shoulderY
                )
                lineTo(cx - halfW, cappedSplitY)
                if (clampedUpload >= 0.97f) {
                    cubicTo(
                        cx - halfW, topY,
                        cx + halfW, topY,
                        cx + halfW, cappedSplitY
                    )
                } else {
                    lineTo(cx + halfW, cappedSplitY)
                }
                lineTo(cx + halfW, shoulderY)
                cubicTo(
                    cx + halfW, shoulderY + effectiveTipH * 0.22f,
                    cx + halfW * 0.25f, bottomY - effectiveTipH * 0.28f,
                    cx, bottomY
                )
                close()
            }
        }
        drawPath(path = uploadPath, color = uploadColor)
    }
}

/**
 * Draws a small coral-red teardrop pin floating above the peak bar.
 */
private fun DrawScope.drawTeardropMarker(
    cx: Float,
    bottomY: Float,
    radius: Float,
    color: Color
) {
    val circleCy = bottomY - radius * 1.45f
    val path = Path().apply {
        moveTo(cx, bottomY)
        cubicTo(
            cx - radius * 0.35f, bottomY - radius * 0.45f,
            cx - radius, circleCy + radius * 0.55f,
            cx - radius, circleCy
        )
        cubicTo(
            cx - radius, circleCy - radius * 1.15f,
            cx + radius, circleCy - radius * 1.15f,
            cx + radius, circleCy
        )
        cubicTo(
            cx + radius, circleCy + radius * 0.55f,
            cx + radius * 0.35f, bottomY - radius * 0.45f,
            cx, bottomY
        )
        close()
    }
    drawPath(path = path, color = color)
}
