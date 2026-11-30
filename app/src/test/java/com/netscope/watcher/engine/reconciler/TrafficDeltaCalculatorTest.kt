package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.collector.UidTrafficCounter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficDeltaCalculatorTest {

    @Test
    fun `initial seeding records baseline without attributing pre-install traffic`() {
        val current = mapOf(
            10100 to UidTrafficCounter(10100, rxBytes = 5_000_000L, txBytes = 500_000L)
        )
        val result = TrafficDeltaCalculator.computeDeltas(
            transportKind = TransportKind.WIFI,
            anchorMillis = 1_000L,
            previousBaselines = emptyMap(),
            currentCounters = current,
            isInitialSeeding = true
        )
        assertTrue(result.deltas.isEmpty())
        assertEquals(5_000_000L, result.updatedBaselines[TrafficDeltaCalculator.BaselineKey(TransportKind.WIFI, 10100)]?.rxBytes)
    }

    @Test
    fun `subsequent poll computes exact non-overlapping deltas across SSIDs`() {
        val anchor = 1_000L
        val baseline0 = mapOf(
            TrafficDeltaCalculator.BaselineKey(TransportKind.WIFI, 10100) to
                TrafficDeltaCalculator.BaselineCounter(anchor, 5_000_000L, 500_000L)
        )

        // Session on FFRA2 consumes +2 GB RX, +100 MB TX
        val ffra2End = mapOf(
            10100 to UidTrafficCounter(10100, rxBytes = 5_000_000L + 2_000_000_000L, txBytes = 500_000L + 100_000_000L)
        )
        val ffra2Result = TrafficDeltaCalculator.computeDeltas(
            TransportKind.WIFI, anchor, baseline0, ffra2End, isInitialSeeding = false
        )
        assertEquals(1, ffra2Result.deltas.size)
        assertEquals(2_000_000_000L, ffra2Result.deltas.first().rxDelta)
        assertEquals(100_000_000L, ffra2Result.deltas.first().txDelta)

        // Switch to DUN#2 and consume +1 GB RX, +50 MB TX
        val dun2End = mapOf(
            10100 to UidTrafficCounter(10100, rxBytes = 5_000_000L + 3_000_000_000L, txBytes = 500_000L + 150_000_000L)
        )
        val dun2Result = TrafficDeltaCalculator.computeDeltas(
            TransportKind.WIFI, anchor, ffra2Result.updatedBaselines, dun2End, isInitialSeeding = false
        )
        assertEquals(1, dun2Result.deltas.size)
        assertEquals(1_000_000_000L, dun2Result.deltas.first().rxDelta)
        assertEquals(50_000_000L, dun2Result.deltas.first().txDelta)
    }

    @Test
    fun `counter reset clamps delta to zero and re-anchors baseline`() {
        val anchor = 1_000L
        val prev = mapOf(
            TrafficDeltaCalculator.BaselineKey(TransportKind.MOBILE, 10200) to
                TrafficDeltaCalculator.BaselineCounter(anchor, 800_000L, 200_000L)
        )
        val afterReset = mapOf(
            10200 to UidTrafficCounter(10200, rxBytes = 10_000L, txBytes = 2_000L)
        )
        val result = TrafficDeltaCalculator.computeDeltas(
            TransportKind.MOBILE, anchor, prev, afterReset, isInitialSeeding = false
        )
        assertEquals(listOf(10200), result.counterResetUids)
        assertEquals(0L, result.deltas.first().rxDelta)
        assertEquals(0L, result.deltas.first().txDelta)
        assertTrue(result.deltas.first().counterResetDetected)
        assertEquals(10_000L, result.updatedBaselines[TrafficDeltaCalculator.BaselineKey(TransportKind.MOBILE, 10200)]?.rxBytes)
    }

    @Test
    fun `reboot detection identifies elapsedRealtime drop or boot epoch shift`() {
        assertFalse(
            TrafficDeltaCalculator.detectReboot(
                previousElapsedRealtimeMs = 100_000L,
                previousBootTimestampApproxMs = 1_700_000_000_000L,
                currentElapsedRealtimeMs = 160_000L,
                currentWallTimeMs = 1_700_000_160_000L
            )
        )
        assertTrue(
            TrafficDeltaCalculator.detectReboot(
                previousElapsedRealtimeMs = 500_000L,
                previousBootTimestampApproxMs = 1_700_000_000_000L,
                currentElapsedRealtimeMs = 30_000L,
                currentWallTimeMs = 1_700_000_600_000L
            )
        )
    }
}
