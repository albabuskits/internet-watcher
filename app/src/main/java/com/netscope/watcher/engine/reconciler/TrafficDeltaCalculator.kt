package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.collector.UidTrafficCounter
import kotlin.math.abs

/**
 * Pure, deterministic differential snapshot engine.
 * Calculates safe per-UID byte deltas from cumulative NetworkStatsManager readings while detecting
 * counter resets, device reboots, and preventing negative or duplicate attribution.
 */
object TrafficDeltaCalculator {

    data class BaselineKey(
        val transportKind: TransportKind,
        val uid: Int
    )

    data class BaselineCounter(
        val anchorMillis: Long,
        val rxBytes: Long,
        val txBytes: Long
    )

    data class ComputedUidDelta(
        val uid: Int,
        val rxDelta: Long,
        val txDelta: Long,
        val counterResetDetected: Boolean
    ) {
        val totalDelta: Long get() = rxDelta + txDelta
    }

    data class DeltaBatchResult(
        val deltas: List<ComputedUidDelta>,
        val updatedBaselines: Map<BaselineKey, BaselineCounter>,
        val counterResetUids: List<Int>
    )

    fun computeDeltas(
        transportKind: TransportKind,
        anchorMillis: Long,
        previousBaselines: Map<BaselineKey, BaselineCounter>,
        currentCounters: Map<Int, UidTrafficCounter>,
        isInitialSeeding: Boolean
    ): DeltaBatchResult {
        val deltas = mutableListOf<ComputedUidDelta>()
        val updated = LinkedHashMap<BaselineKey, BaselineCounter>(previousBaselines)
        val resets = mutableListOf<Int>()

        for ((uid, current) in currentCounters) {
            val key = BaselineKey(transportKind, uid)
            val prev = previousBaselines[key]

            val safeRx = current.rxBytes.coerceAtLeast(0L)
            val safeTx = current.txBytes.coerceAtLeast(0L)

            if (prev == null) {
                // First observation for this UID under the active anchor:
                // - During initial app seeding: baseline = current so pre-install traffic is NOT attributed to current SSID!
                // - During ongoing operation: if a brand new UID appears after seeding, its entire observed counter
                //   since anchorMillis is genuinely new traffic incurred after tracking began!
                if (!isInitialSeeding && (safeRx > 0L || safeTx > 0L)) {
                    deltas += ComputedUidDelta(
                        uid = uid,
                        rxDelta = safeRx,
                        txDelta = safeTx,
                        counterResetDetected = false
                    )
                }
                updated[key] = BaselineCounter(anchorMillis, safeRx, safeTx)
                continue
            }

            // If anchor shifted unexpectedly without an atomic rollover, reset baseline safely.
            if (prev.anchorMillis != anchorMillis) {
                updated[key] = BaselineCounter(anchorMillis, safeRx, safeTx)
                continue
            }

            val rxReset = safeRx < prev.rxBytes
            val txReset = safeTx < prev.txBytes

            if (rxReset || txReset) {
                resets += uid
                // Counter rolled back or OS history bucket dropped: preserve previous DB totals,
                // emit zero delta for this poll, and re-anchor baseline to the new counter.
                deltas += ComputedUidDelta(
                    uid = uid,
                    rxDelta = 0L,
                    txDelta = 0L,
                    counterResetDetected = true
                )
                updated[key] = BaselineCounter(anchorMillis, safeRx, safeTx)
            } else {
                val rxDelta = safeRx - prev.rxBytes
                val txDelta = safeTx - prev.txBytes
                if (rxDelta > 0L || txDelta > 0L) {
                    deltas += ComputedUidDelta(
                        uid = uid,
                        rxDelta = rxDelta,
                        txDelta = txDelta,
                        counterResetDetected = false
                    )
                }
                updated[key] = BaselineCounter(anchorMillis, safeRx, safeTx)
            }
        }

        return DeltaBatchResult(
            deltas = deltas,
            updatedBaselines = updated,
            counterResetUids = resets
        )
    }

    fun detectReboot(
        previousElapsedRealtimeMs: Long?,
        previousBootTimestampApproxMs: Long?,
        currentElapsedRealtimeMs: Long,
        currentWallTimeMs: Long
    ): Boolean {
        if (previousElapsedRealtimeMs == null || previousBootTimestampApproxMs == null) return false
        if (currentElapsedRealtimeMs < previousElapsedRealtimeMs) return true
        val currentBootApprox = currentWallTimeMs - currentElapsedRealtimeMs
        return abs(currentBootApprox - previousBootTimestampApproxMs) > 10_000L
    }
}
