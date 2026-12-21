package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.collector.UidTrafficCounter

/**
 * Computes per-UID live download/upload speeds and rolling moment byte usage in memory
 * from periodic [com.netscope.watcher.engine.collector.SystemStatsCollector.queryUidSummary]
 * snapshots, without writing every tick to Room.
 *
 * The first sample for a transport only seeds baselines so cumulative history is never
 * misreported as instant speed. Subsequent non-zero deltas compute honest burst rates
 * (clamped between [MIN_RATE_DT_MS] and [MAX_RATE_DT_MS]) and accumulate into a rolling
 * [LIVE_WINDOW_MS] window so apps stay visible between Android eBPF counter flushes.
 */
class LiveAppActivityTracker(
    private val liveWindowMs: Long = LIVE_WINDOW_MS,
    private val speedHoldMs: Long = SPEED_HOLD_MS,
    private val anchorLookbackMs: Long = ANCHOR_LOOKBACK_MS,
    private val anchorMaxAgeMs: Long = ANCHOR_MAX_AGE_MS
) {
    data class UidLiveSample(
        val uid: Int,
        val downloadBytesPerSec: Long,
        val uploadBytesPerSec: Long,
        val momentRxBytes: Long,
        val momentTxBytes: Long,
        val lastActivityMillis: Long,
        val isCurrentlyActive: Boolean
    ) {
        val totalSpeedBytesPerSec: Long get() = downloadBytesPerSec + uploadBytesPerSec
        val momentTotalBytes: Long get() = momentRxBytes + momentTxBytes
    }

    private data class BurstEntry(
        val timestampMillis: Long,
        val rxBytes: Long,
        val txBytes: Long
    )

    private class UidHistory {
        val bursts = ArrayDeque<BurstEntry>()
        var lastNonZeroMillis: Long = 0L
        var lastDownloadBps: Long = 0L
        var lastUploadBps: Long = 0L
    }

    private val baselinesByKey = HashMap<Pair<TransportKind, Int>, UidTrafficCounter>()
    private val seededTransports = HashSet<TransportKind>()
    private val lastPollByTransport = HashMap<TransportKind, Long>()
    private val historyByUid = HashMap<Int, UidHistory>()
    private var anchorMillis: Long? = null

    /**
     * Returns the fixed start timestamp to pass to `queryUidSummary` for this tracker.
     * Rolls the anchor cleanly when it exceeds [anchorMaxAgeMs] and resets baselines so
     * no fake delta spike is emitted during rollover.
     */
    @Synchronized
    fun currentAnchorMillis(nowMillis: Long): Long {
        val existing = anchorMillis
        if (existing != null && (nowMillis - existing) <= anchorMaxAgeMs && nowMillis >= existing) {
            return existing
        }
        val next = (nowMillis - anchorLookbackMs).coerceAtLeast(0L)
        anchorMillis = next
        baselinesByKey.clear()
        seededTransports.clear()
        lastPollByTransport.clear()
        return next
    }

    @Synchronized
    fun recordSample(
        transportKind: TransportKind,
        nowMillis: Long,
        countersByUid: Map<Int, UidTrafficCounter>
    ): List<UidLiveSample> {
        val wasSeeded = seededTransports.contains(transportKind)
        val prevPollMillis = lastPollByTransport[transportKind]
        lastPollByTransport[transportKind] = nowMillis

        if (!wasSeeded || (prevPollMillis != null && (nowMillis - prevPollMillis) > MAX_CONTINUOUS_GAP_MS)) {
            for ((uid, counter) in countersByUid) {
                baselinesByKey[transportKind to uid] = UidTrafficCounter(
                    uid = uid,
                    rxBytes = counter.rxBytes.coerceAtLeast(0L),
                    txBytes = counter.txBytes.coerceAtLeast(0L)
                )
            }
            seededTransports.add(transportKind)
            return snapshotActiveLocked(nowMillis)
        }

        val pollDtMs = ((nowMillis - (prevPollMillis ?: nowMillis)).coerceIn(MIN_RATE_DT_MS, MAX_RATE_DT_MS))

        for ((uid, rawCounter) in countersByUid) {
            val rx = rawCounter.rxBytes.coerceAtLeast(0L)
            val tx = rawCounter.txBytes.coerceAtLeast(0L)
            val key = transportKind to uid
            val prev = baselinesByKey[key]
            baselinesByKey[key] = UidTrafficCounter(uid = uid, rxBytes = rx, txBytes = tx)

            if (prev == null) {
                // First time seeing this UID on this transport: treat current cumulative counter as baseline
                // only if it's large, otherwise wait for the next delta to avoid fake spikes.
                continue
            }

            // Counter reset guard: never emit negative deltas.
            val rxDelta = if (rx >= prev.rxBytes) rx - prev.rxBytes else 0L
            val txDelta = if (tx >= prev.txBytes) tx - prev.txBytes else 0L
            if (rxDelta <= 0L && txDelta <= 0L) continue

            val history = historyByUid.getOrPut(uid) { UidHistory() }
            val sinceLastBurst = if (history.lastNonZeroMillis > 0L) {
                nowMillis - history.lastNonZeroMillis
            } else {
                Long.MAX_VALUE
            }
            val effectiveDtMs = if (sinceLastBurst in MIN_RATE_DT_MS..MAX_RATE_DT_MS) {
                sinceLastBurst
            } else {
                pollDtMs
            }

            history.bursts.addLast(BurstEntry(nowMillis, rxDelta, txDelta))
            history.lastNonZeroMillis = nowMillis
            history.lastDownloadBps = (rxDelta * 1_000L) / effectiveDtMs
            history.lastUploadBps = (txDelta * 1_000L) / effectiveDtMs
        }

        return snapshotActiveLocked(nowMillis)
    }

    @Synchronized
    fun snapshotActive(nowMillis: Long): List<UidLiveSample> = snapshotActiveLocked(nowMillis)

    private fun snapshotActiveLocked(nowMillis: Long): List<UidLiveSample> {
        val cutoff = nowMillis - liveWindowMs
        val result = ArrayList<UidLiveSample>(historyByUid.size)
        val iterator = historyByUid.entries.iterator()
        while (iterator.hasNext()) {
            val (uid, history) = iterator.next()
            while (history.bursts.isNotEmpty() && history.bursts.first().timestampMillis < cutoff) {
                history.bursts.removeFirst()
            }
            if (history.bursts.isEmpty()) {
                iterator.remove()
                continue
            }

            var momentRx = 0L
            var momentTx = 0L
            for (entry in history.bursts) {
                momentRx += entry.rxBytes
                momentTx += entry.txBytes
            }
            val ageMs = (nowMillis - history.lastNonZeroMillis).coerceAtLeast(0L)
            val isActive = ageMs <= speedHoldMs
            result.add(
                UidLiveSample(
                    uid = uid,
                    downloadBytesPerSec = if (isActive) history.lastDownloadBps else 0L,
                    uploadBytesPerSec = if (isActive) history.lastUploadBps else 0L,
                    momentRxBytes = momentRx,
                    momentTxBytes = momentTx,
                    lastActivityMillis = history.lastNonZeroMillis,
                    isCurrentlyActive = isActive
                )
            )
        }

        result.sortWith(
            compareByDescending<UidLiveSample> { it.isCurrentlyActive }
                .thenByDescending { it.totalSpeedBytesPerSec }
                .thenByDescending { it.lastActivityMillis }
                .thenByDescending { it.momentTotalBytes }
        )
        return result
    }

    @Synchronized
    fun reset() {
        baselinesByKey.clear()
        seededTransports.clear()
        lastPollByTransport.clear()
        historyByUid.clear()
        anchorMillis = null
    }

    companion object {
        const val LIVE_WINDOW_MS = 60_000L
        const val SPEED_HOLD_MS = 6_000L
        const val ANCHOR_LOOKBACK_MS = 6L * 3_600_000L
        const val ANCHOR_MAX_AGE_MS = 24L * 3_600_000L
        const val MIN_RATE_DT_MS = 1_000L
        const val MAX_RATE_DT_MS = 15_000L
        const val MAX_CONTINUOUS_GAP_MS = 30_000L
    }
}
