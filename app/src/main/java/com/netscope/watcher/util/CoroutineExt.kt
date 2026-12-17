package com.netscope.watcher.util

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

const val NET_SCOPE_TAG = "NetScope"

/**
 * Logs without ever letting logging itself take down the app or a JVM unit
 * test (android.util.Log is a stub outside Robolectric/Android).
 */
fun logError(message: String, throwable: Throwable? = null, tag: String = NET_SCOPE_TAG) {
    try {
        if (throwable == null) {
            Log.e(tag, message)
        } else {
            Log.e(tag, message, throwable)
        }
    } catch (_: Throwable) {
        // Logging is best-effort only.
    }
}

/**
 * Launches work whose failure should be logged instead of crashing the app.
 * Cancellation is always propagated so structured concurrency still works.
 */
fun CoroutineScope.launchSafely(
    context: CoroutineContext = EmptyCoroutineContext,
    start: CoroutineStart = CoroutineStart.DEFAULT,
    block: suspend CoroutineScope.() -> Unit
): Job = launch(context, start) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError("Background operation failed", e)
    }
}
