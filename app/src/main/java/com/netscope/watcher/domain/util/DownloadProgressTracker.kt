package com.netscope.watcher.domain.util

import com.netscope.watcher.domain.model.DownloadProgress

/**
 * Tracks byte-stream download throughput with an exponential moving average
 * so progress UI displays stable speed and estimated remaining time (ETA).
 */
class DownloadProgressTracker {
    private var startTimeMillis: Long = 0L
    private var lastSampleTimeMillis: Long = 0L
    private var lastSampleBytes: Long = 0L
    private var smoothedBytesPerSec: Double = 0.0

    fun record(
        downloadedBytes: Long,
        totalBytes: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): DownloadProgress {
        if (startTimeMillis == 0L) {
            startTimeMillis = nowMillis
            lastSampleTimeMillis = nowMillis
            lastSampleBytes = downloadedBytes
        }

        val elapsedSinceSample = nowMillis - lastSampleTimeMillis
        if (elapsedSinceSample >= 150L) {
            val deltaBytes = (downloadedBytes - lastSampleBytes).coerceAtLeast(0L)
            val instantBps = (deltaBytes.toDouble() * 1000.0) / elapsedSinceSample.toDouble()
            smoothedBytesPerSec = if (smoothedBytesPerSec <= 0.0) {
                instantBps
            } else {
                0.35 * instantBps + 0.65 * smoothedBytesPerSec
            }
            lastSampleTimeMillis = nowMillis
            lastSampleBytes = downloadedBytes
        }

        val totalElapsed = nowMillis - startTimeMillis
        val effectiveBps = when {
            smoothedBytesPerSec > 0.0 -> smoothedBytesPerSec.toLong()
            totalElapsed >= 250L && downloadedBytes > 0L -> ((downloadedBytes * 1000L) / totalElapsed)
            else -> 0L
        }.coerceAtLeast(0L)

        if (totalBytes > 0L && downloadedBytes >= totalBytes) {
            return DownloadProgress(
                downloadedBytes = totalBytes,
                totalBytes = totalBytes,
                bytesPerSecond = effectiveBps,
                etaMillis = 0L
            )
        }

        val etaMillis = if (totalBytes > 0L && effectiveBps > 0L && totalElapsed >= 250L) {
            val remainingBytes = (totalBytes - downloadedBytes).coerceAtLeast(0L)
            (remainingBytes * 1000L) / effectiveBps
        } else {
            null
        }

        return DownloadProgress(
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            bytesPerSecond = effectiveBps,
            etaMillis = etaMillis
        )
    }
}
