package com.netscope.watcher.domain.model

import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.engine.collector.GlobalInterfaceSnapshot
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
    }
}
