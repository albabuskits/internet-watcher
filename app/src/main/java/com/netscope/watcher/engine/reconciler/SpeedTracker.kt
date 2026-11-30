package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.engine.collector.GlobalInterfaceSnapshot

/**
 * Computes real-time upload/download throughput strictly from TrafficStats global interface deltas.
 * Output is transient (for live speedometers & live graphs) and never summed into persistent Room totals,
 * preventing any double-counting with NetworkStatsManager.
 */
class SpeedTracker {
    private var lastSnapshot: GlobalInterfaceSnapshot? = null

    data class SpeedSample(
        val downloadBytesPerSec: Long,
        val uploadBytesPerSec: Long
    )

    fun recordSample(current: GlobalInterfaceSnapshot): SpeedSample {
        val prev = lastSnapshot
        lastSnapshot = current
        if (prev == null) return SpeedSample(0L, 0L)

        val elapsedMs = current.timestampMillis - prev.timestampMillis
        if (elapsedMs <= 0L) return SpeedSample(0L, 0L)

        // Guard against TrafficStats counter reset on rare interface restarts
        val rxDelta = (current.totalRxBytes - prev.totalRxBytes).coerceAtLeast(0L)
        val txDelta = (current.totalTxBytes - prev.totalTxBytes).coerceAtLeast(0L)

        val dlBps = (rxDelta * 1000L) / elapsedMs
        val ulBps = (txDelta * 1000L) / elapsedMs
        return SpeedSample(dlBps, ulBps)
    }

    fun reset() {
        lastSnapshot = null
    }
}
