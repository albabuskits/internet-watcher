package com.netscope.watcher.domain.model

import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.engine.collector.GlobalInterfaceSnapshot
import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.reconciler.SpeedTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class DomainAndSpeedTest {

    @Test
    fun `network filter persistence round-trip preserves every variant`() {
        val filters = listOf(
            NetworkFilter.AllNetworks,
            NetworkFilter.AllWifi,
            NetworkFilter.AllMobile,
            NetworkFilter.SingleNetwork(42L),
            NetworkFilter.SimSlot(0),
            NetworkFilter.SimSlot(1)
        )
        filters.forEach { original ->
            val decoded = NetworkFilter.fromPersistenceKey(original.persistenceKey)
            assertEquals(original.persistenceKey, decoded.persistenceKey)
        }
    }

    @Test
    fun `time range filters produce ordered inclusive windows`() {
        val fixedNow = 1_764_550_000_000L
        val ranges = listOf(
            TimeRangeFilter.LastHour,
            TimeRangeFilter.Today,
            TimeRangeFilter.Yesterday,
            TimeRangeFilter.Last7Days,
            TimeRangeFilter.Last30Days,
            TimeRangeFilter.ThisMonth,
            TimeRangeFilter.PreviousMonth,
            TimeRangeFilter.Custom(fixedNow - 10_000L, fixedNow)
        )
        ranges.forEach { r ->
            val (start, end) = r.resolveRange(fixedNow, ZoneOffset.UTC)
            assertTrue("Expected start <= end for ${r.label}", start <= end)
        }
    }

    @Test
    fun `byte formatter and speed tracker handle edge values cleanly`() {
        assertEquals("0 B", ByteFormatter.formatBytes(0L))
        assertEquals("512 B", ByteFormatter.formatBytes(512L))
        assertEquals("1.00 KB", ByteFormatter.formatBytes(1024L))
        assertEquals("1.00 MB/s", ByteFormatter.formatSpeed(1_048_576L))
        assertEquals("1.00 MB/s", ByteFormatter.formatSpeed(1_048_576L, SpeedUnit.BYTES))
        assertEquals("0 bps", ByteFormatter.formatSpeed(0L, SpeedUnit.BITS))
        assertEquals("800 bps", ByteFormatter.formatSpeed(100L, SpeedUnit.BITS))
        assertEquals("1.00 Kbps", ByteFormatter.formatSpeed(125L, SpeedUnit.BITS))
        assertEquals("1.00 Mbps", ByteFormatter.formatSpeed(125_000L, SpeedUnit.BITS))
        assertEquals("100 Mbps", ByteFormatter.formatSpeed(12_500_000L, SpeedUnit.BITS))
        assertEquals("0" to "B/s", ByteFormatter.formatCompactSpeedParts(0L, SpeedUnit.BYTES))
        assertEquals("0" to "B/s", ByteFormatter.formatCompactSpeedParts(512L, SpeedUnit.BYTES))
        assertEquals("0" to "B/s", ByteFormatter.formatCompactSpeedParts(1023L, SpeedUnit.BYTES))
        assertEquals("1" to "K/s", ByteFormatter.formatCompactSpeedParts(1024L, SpeedUnit.BYTES))
        assertEquals("2" to "K/s", ByteFormatter.formatCompactSpeedParts(1536L, SpeedUnit.BYTES))
        assertEquals("1.0" to "M/s", ByteFormatter.formatCompactSpeedParts(1_048_576L, SpeedUnit.BYTES))
        assertEquals("0" to "bps", ByteFormatter.formatCompactSpeedParts(0L, SpeedUnit.BITS))
        assertEquals("0" to "bps", ByteFormatter.formatCompactSpeedParts(100L, SpeedUnit.BITS))
        assertEquals("0" to "bps", ByteFormatter.formatCompactSpeedParts(124L, SpeedUnit.BITS))
        assertEquals("1" to "Kbps", ByteFormatter.formatCompactSpeedParts(125L, SpeedUnit.BITS))
        assertEquals("2" to "Kbps", ByteFormatter.formatCompactSpeedParts(250L, SpeedUnit.BITS))
        assertEquals("1.2" to "Mbps", ByteFormatter.formatCompactSpeedParts(150_000L, SpeedUnit.BITS))
        assertEquals("100" to "Mbps", ByteFormatter.formatCompactSpeedParts(12_500_000L, SpeedUnit.BITS))
        assertEquals("1h 01m 05s", ByteFormatter.formatDuration(3_665_000L))

        val tracker = SpeedTracker()
        val s0 = tracker.recordSample(GlobalInterfaceSnapshot(1000L, 500L, 0L, 0L, 1_000L))
        assertEquals(0L, s0.downloadBytesPerSec)

        val s1 = tracker.recordSample(GlobalInterfaceSnapshot(11_000L, 2_500L, 0L, 0L, 3_000L))
        assertEquals(5_000L, s1.downloadBytesPerSec)
        assertEquals(1_000L, s1.uploadBytesPerSec)

        // Counter reset -> never negative speed
        val s2 = tracker.recordSample(GlobalInterfaceSnapshot(100L, 50L, 0L, 0L, 4_000L))
        assertEquals(0L, s2.downloadBytesPerSec)
        assertEquals(0L, s2.uploadBytesPerSec)

        // Transport-aware tracking: offline always reports 0 and resets baseline
        val tTracker = SpeedTracker()
        assertEquals(
            SpeedTracker.SpeedSample(0L, 0L),
            tTracker.recordSampleForTransport(GlobalInterfaceSnapshot(10_000L, 5_000L, 2_000L, 1_000L, 1_000L), null)
        )
        // Seed Wi-Fi baseline
        assertEquals(
            SpeedTracker.SpeedSample(0L, 0L),
            tTracker.recordSampleForTransport(GlobalInterfaceSnapshot(10_000L, 5_000L, 2_000L, 1_000L, 2_000L), TransportKind.WIFI)
        )
        // Mobile ticks while on Wi-Fi (+1000 rx, +500 tx) must NOT count as Wi-Fi speed; only Wi-Fi delta (+4000 rx, +1000 tx) counts
        val wifiSample = tTracker.recordSampleForTransport(
            GlobalInterfaceSnapshot(15_000L, 6_500L, 3_000L, 1_500L, 3_000L),
            TransportKind.WIFI
        )
        assertEquals(4_000L, wifiSample.downloadBytesPerSec)
        assertEquals(1_000L, wifiSample.uploadBytesPerSec)

        // Switch to Mobile: first sample only re-seeds baseline
        assertEquals(
            SpeedTracker.SpeedSample(0L, 0L),
            tTracker.recordSampleForTransport(GlobalInterfaceSnapshot(20_000L, 8_000L, 3_000L, 1_500L, 4_000L), TransportKind.MOBILE)
        )
        // Non-mobile ticks while on Mobile must NOT count; only mobile delta counts
        val mobSample = tTracker.recordSampleForTransport(
            GlobalInterfaceSnapshot(30_000L, 12_000L, 5_000L, 2_500L, 5_000L),
            TransportKind.MOBILE
        )
        assertEquals(2_000L, mobSample.downloadBytesPerSec)
        assertEquals(1_000L, mobSample.uploadBytesPerSec)

        // Turn both off: immediately 0/0 even if global counters keep rising
        assertEquals(
            SpeedTracker.SpeedSample(0L, 0L),
            tTracker.recordSampleForTransport(GlobalInterfaceSnapshot(50_000L, 20_000L, 8_000L, 4_000L, 6_000L), null)
        )
    }
}
