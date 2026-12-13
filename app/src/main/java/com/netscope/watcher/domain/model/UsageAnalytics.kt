package com.netscope.watcher.domain.model

/**
 * One bar/row of the Usage Explorer. Bytes always refer to the bar's own label
 * (a time bucket, a network, or an app), never to a global total.
 */
data class UsageBarDatum(
    val label: String,
    val detail: String,
    val receivedBytes: Long,
    val transmittedBytes: Long
) {
    val totalBytes: Long get() = receivedBytes + transmittedBytes
}

/** How the Usage Explorer aggregates the selected date range. */
enum class ChartGrouping(val label: String) {
    BY_TIME("By time"),
    BY_NETWORK("By network"),
    BY_APP("By app")
}

/** Bucket width for the time series. [AUTO] is resolved from the range length. */
enum class BucketGranularity(val label: String) {
    AUTO("Auto"),
    FIVE_MINUTES("5 min"),
    HOUR("Hour"),
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month");

    /** Granularities offered as chips in the UI (Last Hour stays 5-minute). */
    companion object {
        val selectable: List<BucketGranularity> =
            listOf(AUTO, DAY, WEEK, MONTH)
    }
}

/** Total bytes per network/SSID inside a selected date range. */
data class NetworkUsageSlice(
    val networkId: Long,
    val networkName: String,
    val networkType: NetworkType,
    val simSlotIndex: Int?,
    val receivedBytes: Long,
    val transmittedBytes: Long
) {
    val totalBytes: Long get() = receivedBytes + transmittedBytes
}
