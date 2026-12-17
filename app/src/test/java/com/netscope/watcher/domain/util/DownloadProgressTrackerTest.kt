package com.netscope.watcher.domain.util

import com.netscope.watcher.domain.model.DownloadProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadProgressTrackerTest {

    @Test
    fun `download progress computes fraction and percent when total is known`() {
        val p = DownloadProgress(downloadedBytes = 1_250_000L, totalBytes = 2_500_000L, bytesPerSecond = 500_000L, etaMillis = 2_500L)
        assertEquals(0.5f, p.fraction!!, 0.001f)
        assertEquals(50, p.percent)

        val unknown = DownloadProgress(downloadedBytes = 500_000L, totalBytes = -1L)
        assertNull(unknown.fraction)
        assertNull(unknown.percent)
    }

    @Test
    fun `tracker estimates speed and eta across transfer samples`() {
        val tracker = DownloadProgressTracker()

        val initial = tracker.record(downloadedBytes = 0L, totalBytes = 2_000_000L, nowMillis = 1_000L)
        assertEquals(0, initial.percent)
        assertNull(initial.etaMillis)

        // 1 MB downloaded in 1 second -> ~1 MB/s, ~1s remaining
        val mid = tracker.record(downloadedBytes = 1_000_000L, totalBytes = 2_000_000L, nowMillis = 2_000L)
        assertEquals(50, mid.percent)
        assertTrue(mid.bytesPerSecond > 0L)
        assertEquals(1_000L, mid.etaMillis)

        val done = tracker.record(downloadedBytes = 2_000_000L, totalBytes = 2_000_000L, nowMillis = 3_000L)
        assertEquals(100, done.percent)
        assertEquals(0L, done.etaMillis)
    }
}
