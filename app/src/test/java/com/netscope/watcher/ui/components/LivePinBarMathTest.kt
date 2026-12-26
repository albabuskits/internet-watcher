package com.netscope.watcher.ui.components

import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.LiveAppTraffic
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LivePinBarMathTest {

    private val zone = ZoneId.of("UTC")
    private val dec25 = LocalDate.of(2026, 12, 25)

    @Test
    fun `formats header, axis and hour range labels cleanly`() {
        assertEquals("25 December", LivePinBarMath.formatHeaderDateLabel(dec25))
        assertEquals("25 Dec", LivePinBarMath.formatAxisDateLabel(dec25))
        assertEquals("6:00 PM – 6:59 PM", LivePinBarMath.formatHourRangeLabel(18))
    }

    @Test
    fun `normalizeTo24Hours fills missing hours and aggregates duplicates`() {
        val h6a = dec25.atTime(6, 10).atZone(zone).toInstant().toEpochMilli()
        val h6b = dec25.atTime(6, 45).atZone(zone).toInstant().toEpochMilli()
        val h18 = dec25.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val points = LivePinBarMath.normalizeTo24Hours(
            points = listOf(
                TimeSeriesUsagePoint(h6a, "06", 100L, 20L),
                TimeSeriesUsagePoint(h6b, "06", 50L, 30L),
                TimeSeriesUsagePoint(h18, "18", 200L, 50L)
            ),
            date = dec25,
            zone = zone
        )

        assertEquals(24, points.size)
        assertEquals(150L, points[6].receivedBytes)
        assertEquals(50L, points[6].transmittedBytes)
        assertEquals(250L, points[18].totalBytes)
        assertEquals(0L, points[12].totalBytes)
        assertEquals(18, LivePinBarMath.findPeakHourIndex(points))
    }

    @Test
    fun `findPeakHourIndex returns null when all hours are zero`() {
        val empty = LivePinBarMath.normalizeTo24Hours(emptyList(), dec25, zone)
        assertNull(LivePinBarMath.findPeakHourIndex(empty))
    }

    @Test
    fun `findLatestActiveHourIndex anchors today to current hour and past days to last active hour`() {
        val h6 = dec25.atTime(6, 10).atZone(zone).toInstant().toEpochMilli()
        val h18 = dec25.atTime(18, 10).atZone(zone).toInstant().toEpochMilli()
        val points = LivePinBarMath.normalizeTo24Hours(
            listOf(
                TimeSeriesUsagePoint(h6, "06", 100L, 20L),
                TimeSeriesUsagePoint(h18, "18", 200L, 50L)
            ),
            date = dec25,
            zone = zone
        )

        // Today: live bubbles must sit over the current hour bar, even at hour 22.
        assertEquals(22, LivePinBarMath.findLatestActiveHourIndex(points, currentHour = 22, isToday = true))
        assertEquals(23, LivePinBarMath.findLatestActiveHourIndex(points, currentHour = 30, isToday = true))
        // Past day: bubbles sit over the latest hour that had traffic.
        assertEquals(18, LivePinBarMath.findLatestActiveHourIndex(points, currentHour = 22, isToday = false))
    }

    @Test
    fun `useLiveBubbles applies to today and current hour only`() {
        assertTrue(LivePinBarMath.useLiveBubbles(isToday = true, selectedHour = null, currentHour = 14))
        assertTrue(LivePinBarMath.useLiveBubbles(isToday = true, selectedHour = 14, currentHour = 14))
        assertFalse(LivePinBarMath.useLiveBubbles(isToday = true, selectedHour = 13, currentHour = 14))
        assertFalse(LivePinBarMath.useLiveBubbles(isToday = false, selectedHour = null, currentHour = 14))
        assertFalse(LivePinBarMath.useLiveBubbles(isToday = false, selectedHour = 14, currentHour = 14))
    }

    @Test
    fun `buildBubblesFromLiveApps keeps only active apps, sorts by live speed and shows current speed`() {
        val apps = listOf(
            // Large cumulative moment bytes but low current speed: should rank behind faster apps.
            LiveAppTraffic(1, 10L, "com.a", "AppA", false, 500L, 100L, 10_000L, 2_000L, 1L, true),
            LiveAppTraffic(2, 11L, "com.b", "AppB", false, 100L, 800L, 200L, 14_000L, 1L, true),
            LiveAppTraffic(3, 12L, "com.c", "AppC", false, 0L, 0L, 0L, 0L, 0L, false),
            LiveAppTraffic(4, 13L, "com.d", "AppD", false, 50L, 10L, 572L, 0L, 1L, true),
            LiveAppTraffic(5, 14L, "com.e", "AppE", false, 10L, 5L, 100L, 10L, 1L, true),
            LiveAppTraffic(6, 15L, "com.f", "AppF", false, 5L, 1L, 50L, 1L, 1L, true),
            // Recently stopped app: still has moment bytes in the rolling window but must disappear.
            LiveAppTraffic(7, 16L, "com.g", "AppG", false, 0L, 0L, 5_000L, 4_000L, 1L, false)
        )
        val bubbles = LivePinBarMath.buildBubblesFromLiveApps(apps, maxCount = 4)
        assertEquals(4, bubbles.size)
        // Ordered by live speed: AppB (900), AppA (600), AppD (60), AppE (15)
        assertEquals("com.b", bubbles[0].packageName)
        assertTrue(bubbles[0].displayAsSpeed)
        assertTrue(bubbles[0].isUploadDominant)
        assertEquals(100L, bubbles[0].downloadBytes)
        assertEquals(800L, bubbles[0].uploadBytes)
        assertEquals(900L, bubbles[0].bytes)
        assertEquals("com.a", bubbles[1].packageName)
        assertFalse(bubbles[1].isUploadDominant)
        assertEquals(500L, bubbles[1].downloadBytes)
        assertEquals(100L, bubbles[1].uploadBytes)
        assertEquals(600L, bubbles[1].bytes)
        assertTrue(bubbles.none { it.packageName == "com.c" || it.packageName == "com.g" })
    }

    @Test
    fun `buildBubblesFromLiveApps uses directional speeds when moment bytes are empty`() {
        val apps = listOf(
            LiveAppTraffic(1, 20L, "com.stream", "Stream", false, 700L, 300L, 0L, 0L, 1L, true)
        )
        val bubbles = LivePinBarMath.buildBubblesFromLiveApps(apps, maxCount = 4)
        assertEquals(1, bubbles.size)
        assertEquals(700L, bubbles[0].downloadBytes)
        assertEquals(300L, bubbles[0].uploadBytes)
        assertTrue(bubbles[0].isUploadDominant.not())
    }

    @Test
    fun `buildBubblesFromSummaries sorts descending and skips zero rows`() {
        val mk: (Long, String, Long, Long) -> AppUsageSummary = { id, pkg, rx, tx ->
            AppUsageSummary(
                app = AppRecord(id, id.toInt(), pkg, pkg, false, false, emptyList(), 0L),
                receivedBytes = rx,
                transmittedBytes = tx,
                wifiBytes = rx + tx,
                mobileBytes = 0L,
                primaryConfidence = ConfidenceLevel.EXACT_SESSION
            )
        }
        val bubbles = LivePinBarMath.buildBubblesFromSummaries(
            listOf(
                mk(1L, "com.zero", 0L, 0L),
                mk(2L, "com.small", 500L, 100L),
                mk(3L, "com.big", 200L, 900L)
            ),
            maxCount = 3
        )
        assertEquals(2, bubbles.size)
        assertEquals("com.big", bubbles[0].packageName)
        assertTrue(bubbles[0].isUploadDominant)
        assertEquals(200L, bubbles[0].downloadBytes)
        assertEquals(900L, bubbles[0].uploadBytes)
        assertEquals("com.small", bubbles[1].packageName)
        assertFalse(bubbles[1].isUploadDominant)
        assertEquals(500L, bubbles[1].downloadBytes)
        assertEquals(100L, bubbles[1].uploadBytes)
    }
}
