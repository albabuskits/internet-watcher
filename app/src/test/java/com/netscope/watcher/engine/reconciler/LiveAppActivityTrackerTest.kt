package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.collector.UidTrafficCounter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveAppActivityTrackerTest {

    @Test
    fun `first sample only seeds baselines without fake live speeds`() {
        val tracker = LiveAppActivityTracker()
        val now = 100_000_000L
        val res = tracker.recordSample(
            TransportKind.WIFI,
            now,
            mapOf(10001 to UidTrafficCounter(10001, rxBytes = 5_000_000L, txBytes = 1_000_000L))
        )
        assertTrue(res.isEmpty())
    }

    @Test
    fun `computes live speed and rolling moment bytes for all active apps`() {
        val tracker = LiveAppActivityTracker()
        val t0 = 100_000_000L
        tracker.recordSample(
            TransportKind.WIFI,
            t0,
            mapOf(
                10001 to UidTrafficCounter(10001, 1000L, 500L),
                10002 to UidTrafficCounter(10002, 2000L, 1000L)
            )
        )

        val t1 = t0 + 2_000L
        val active = tracker.recordSample(
            TransportKind.WIFI,
            t1,
            mapOf(
                10001 to UidTrafficCounter(10001, 11_000L, 2_500L), // +10KB rx, +2KB tx -> 5KB/s, 1KB/s
                10002 to UidTrafficCounter(10002, 42_000L, 1_000L)  // +40KB rx, 0 tx -> 20KB/s, 0/s
            )
        )

        assertEquals(2, active.size)
        // Highest live speed first
        assertEquals(10002, active[0].uid)
        assertEquals(20_000L, active[0].downloadBytesPerSec)
        assertEquals(0L, active[0].uploadBytesPerSec)
        assertEquals(40_000L, active[0].momentRxBytes)
        assertTrue(active[0].isCurrentlyActive)

        assertEquals(10001, active[1].uid)
        assertEquals(5_000L, active[1].downloadBytesPerSec)
        assertEquals(1_000L, active[1].uploadBytesPerSec)
        assertEquals(10_000L, active[1].momentRxBytes)
        assertEquals(2_000L, active[1].momentTxBytes)
    }

    @Test
    fun `holds speed briefly then drops to idle before expiring after live window`() {
        val tracker = LiveAppActivityTracker(liveWindowMs = 60_000L, speedHoldMs = 6_000L)
        val t0 = 100_000_000L
        tracker.recordSample(TransportKind.WIFI, t0, mapOf(10001 to UidTrafficCounter(10001, 0L, 0L)))
        tracker.recordSample(TransportKind.WIFI, t0 + 2_000L, mapOf(10001 to UidTrafficCounter(10001, 20_000L, 4_000L)))

        // 4s after burst -> still held as active
        val held = tracker.recordSample(TransportKind.WIFI, t0 + 6_000L, mapOf(10001 to UidTrafficCounter(10001, 20_000L, 4_000L)))
        assertEquals(1, held.size)
        assertTrue(held[0].isCurrentlyActive)
        assertEquals(10_000L, held[0].downloadBytesPerSec)

        // 10s after burst -> still visible with moment bytes, speed dropped to 0
        val idle = tracker.recordSample(TransportKind.WIFI, t0 + 12_000L, mapOf(10001 to UidTrafficCounter(10001, 20_000L, 4_000L)))
        assertEquals(1, idle.size)
        assertFalse(idle[0].isCurrentlyActive)
        assertEquals(0L, idle[0].downloadBytesPerSec)
        assertEquals(20_000L, idle[0].momentRxBytes)
        assertEquals(4_000L, idle[0].momentTxBytes)

        // 61s after burst -> pruned cleanly
        val expired = tracker.recordSample(TransportKind.WIFI, t0 + 63_000L, mapOf(10001 to UidTrafficCounter(10001, 20_000L, 4_000L)))
        assertTrue(expired.isEmpty())
    }

    @Test
    fun `counter reset never emits negative speed or bytes`() {
        val tracker = LiveAppActivityTracker()
        val t0 = 100_000_000L
        tracker.recordSample(TransportKind.WIFI, t0, mapOf(10001 to UidTrafficCounter(10001, 100_000L, 50_000L)))
        val afterReset = tracker.recordSample(TransportKind.WIFI, t0 + 2_000L, mapOf(10001 to UidTrafficCounter(10001, 500L, 200L)))
        assertTrue(afterReset.isEmpty())
    }

    @Test
    fun `uses elapsed time since last burst when OS flushes in batches`() {
        val tracker = LiveAppActivityTracker()
        val t0 = 100_000_000L
        tracker.recordSample(TransportKind.WIFI, t0, mapOf(10001 to UidTrafficCounter(10001, 0L, 0L)))
        tracker.recordSample(TransportKind.WIFI, t0 + 2_000L, mapOf(10001 to UidTrafficCounter(10001, 10_000L, 0L)))
        // OS doesn't flush for 10 seconds, then delivers 50_000 bytes
        val batched = tracker.recordSample(TransportKind.WIFI, t0 + 12_000L, mapOf(10001 to UidTrafficCounter(10001, 60_000L, 0L)))
        assertEquals(1, batched.size)
        assertEquals(5_000L, batched[0].downloadBytesPerSec) // 50_000 / 10s
        assertEquals(60_000L, batched[0].momentRxBytes)
    }

    @Test
    fun `re-seeds silently after long polling gap to avoid fake spike`() {
        val tracker = LiveAppActivityTracker()
        val t0 = 100_000_000L
        tracker.recordSample(TransportKind.WIFI, t0, mapOf(10001 to UidTrafficCounter(10001, 0L, 0L)))
        // User leaves Home for 2 minutes; app downloads 5 MB in the meantime
        val afterGap = tracker.recordSample(TransportKind.WIFI, t0 + 120_000L, mapOf(10001 to UidTrafficCounter(10001, 5_000_000L, 0L)))
        assertTrue(afterGap.isEmpty())
    }
}
