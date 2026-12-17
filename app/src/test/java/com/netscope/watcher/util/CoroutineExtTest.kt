package com.netscope.watcher.util

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoroutineExtTest {

    @Test
    fun `launchSafely swallows ordinary failures and completes normally`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val job = scope.launchSafely {
            throw IllegalStateException("boom")
        }
        job.join()
        assertFalse(job.isCancelled)
        assertTrue(job.isCompleted)
    }

    @Test
    fun `launchSafely propagates cancellation instead of swallowing it`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val started = CompletableDeferred<Unit>()
        val job = scope.launchSafely {
            started.complete(Unit)
            awaitCancellation()
        }
        started.await()
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }

    @Test
    fun `logError never throws even when android Log is unavailable`() {
        logError("plain message")
        logError("failure message", IllegalStateException("cause"))
    }
}
