package com.netscope.watcher.engine.collector

enum class TransportKind {
    WIFI,
    MOBILE
}

data class UidTrafficCounter(
    val uid: Int,
    val rxBytes: Long,
    val txBytes: Long
) {
    val totalBytes: Long get() = rxBytes + txBytes
}

data class StatsQueryResult(
    val transportKind: TransportKind,
    val startMillis: Long,
    val endMillis: Long,
    val countersByUid: Map<Int, UidTrafficCounter>,
    val permissionGranted: Boolean,
    val errorMessage: String? = null
)

data class GlobalInterfaceSnapshot(
    val totalRxBytes: Long,
    val totalTxBytes: Long,
    val mobileRxBytes: Long,
    val mobileTxBytes: Long,
    val timestampMillis: Long
)

interface SystemStatsCollector {
    fun hasUsageStatsPermission(): Boolean

    fun queryUidSummary(
        transportKind: TransportKind,
        startMillis: Long,
        endMillis: Long
    ): StatsQueryResult

    fun queryDeviceSummaryTotal(
        transportKind: TransportKind,
        startMillis: Long,
        endMillis: Long
    ): Pair<Long, Long>?

    fun readGlobalInterfaceSnapshot(nowMillis: Long = System.currentTimeMillis()): GlobalInterfaceSnapshot
}
