package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.engine.collector.GlobalInterfaceSnapshot
import com.netscope.watcher.engine.collector.TransportKind

/**
 * Computes real-time upload/download throughput strictly from TrafficStats global interface deltas.
 * Output is transient (for live speedometers & live graphs) and never summed into persistent Room totals,
 * preventing any double-counting with NetworkStatsManager.
 */
class SpeedTracker {
    private var lastSnapshot: GlobalInterfaceSnapshot? = null
    private var lastTransport: TransportKind? = null

    data class SpeedSample(
        val downloadBytesPerSec: Long,
        val uploadBytesPerSec: Long
    )

    fun recordSample(current: GlobalInterfaceSnapshot): SpeedSample {
        val prev = lastSnapshot
        lastSnapshot = current
        lastTransport = null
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

    /**
     * Tracks live speed strictly for the currently active internet transport.
     * When [activeTransport] is null (both Wi-Fi and Mobile Data are off), resets baselines
     * and returns 0/0 so offline/local/loopback counter drift is never shown as live speed.
     */
    fun recordSampleForTransport(
        current: GlobalInterfaceSnapshot,
        activeTransport: TransportKind?
    ): SpeedSample {
        if (activeTransport == null) {
            reset()
            return SpeedSample(0L, 0L)
        }

        val prev = lastSnapshot
        val prevTransport = lastTransport
        lastSnapshot = current
        lastTransport = activeTransport

        if (prev == null || prevTransport != activeTransport) {
            return SpeedSample(0L, 0L)
        }

        val elapsedMs = current.timestampMillis - prev.timestampMillis
        if (elapsedMs <= 0L) return SpeedSample(0L, 0L)

        val (prevRx, prevTx) = extractTransportBytes(prev, activeTransport)
        val (currRx, currTx) = extractTransportBytes(current, activeTransport)

        val rxDelta = (currRx - prevRx).coerceAtLeast(0L)
        val txDelta = (currTx - prevTx).coerceAtLeast(0L)
        return SpeedSample(
            downloadBytesPerSec = (rxDelta * 1000L) / elapsedMs,
            uploadBytesPerSec = (txDelta * 1000L) / elapsedMs
        )
    }

    private fun extractTransportBytes(
        snapshot: GlobalInterfaceSnapshot,
        transport: TransportKind
    ): Pair<Long, Long> = when (transport) {
        TransportKind.MOBILE -> snapshot.mobileRxBytes.coerceAtLeast(0L) to snapshot.mobileTxBytes.coerceAtLeast(0L)
        TransportKind.WIFI -> {
            val wifiRx = (snapshot.totalRxBytes - snapshot.mobileRxBytes).coerceAtLeast(0L)
            val wifiTx = (snapshot.totalTxBytes - snapshot.mobileTxBytes).coerceAtLeast(0L)
            wifiRx to wifiTx
        }
    }

    fun reset() {
        lastSnapshot = null
        lastTransport = null
    }
}
