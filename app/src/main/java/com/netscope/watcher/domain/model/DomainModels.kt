package com.netscope.watcher.domain.model

import kotlinx.serialization.Serializable

data class NetworkRecord(
    val id: Long,
    val networkName: String,
    val rawSsid: String?,
    val bssidSuffix: String?,
    val securityType: String?,
    val networkType: NetworkType,
    val simSlotIndex: Int?,
    val subscriptionId: Int?,
    val stableIdentity: String,
    val isUnattributedBucket: Boolean,
    val firstSeen: Long,
    val lastSeen: Long,
    val sessionCount: Int = 0,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val isActive: Boolean = false
) {
    val totalBytes: Long get() = totalRxBytes + totalTxBytes
}

data class AppRecord(
    val id: Long,
    val uid: Int,
    val packageName: String,
    val applicationName: String,
    val isSystemApp: Boolean,
    val isSharedUid: Boolean,
    val sharedPackages: List<String> = emptyList(),
    val firstSeen: Long
)

data class AppUsageSummary(
    val app: AppRecord,
    val receivedBytes: Long,
    val transmittedBytes: Long,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val primaryConfidence: ConfidenceLevel
) {
    val totalBytes: Long get() = receivedBytes + transmittedBytes
}

data class AppNetworkBreakdownRow(
    val network: NetworkRecord,
    val receivedBytes: Long,
    val transmittedBytes: Long,
    val lastUpdated: Long,
    val confidenceLevel: ConfidenceLevel
) {
    val totalBytes: Long get() = receivedBytes + transmittedBytes
}

data class NetworkSession(
    val id: Long,
    val networkId: Long,
    val networkName: String,
    val networkType: NetworkType,
    val startTime: Long,
    val endTime: Long?,
    val connectionType: String,
    val measurementQuality: MeasurementQuality,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L
) {
    val isOpen: Boolean get() = endTime == null
    val totalBytes: Long get() = totalRxBytes + totalTxBytes
}

data class TrafficSnapshot(
    val id: Long,
    val appId: Long,
    val networkId: Long,
    val sessionId: Long?,
    val timestamp: Long,
    val receivedBytes: Long,
    val transmittedBytes: Long,
    val source: TrafficSource,
    val confidenceLevel: ConfidenceLevel
) {
    val totalBytes: Long get() = receivedBytes + transmittedBytes
}

data class TimeSeriesUsagePoint(
    val bucketEpochMillis: Long,
    val label: String,
    val receivedBytes: Long,
    val transmittedBytes: Long
) {
    val totalBytes: Long get() = receivedBytes + transmittedBytes
}

data class DataLimit(
    val id: Long,
    val networkId: Long?,
    val appId: Long?,
    val targetLabel: String,
    val limitBytes: Long,
    val warningPercentage: Int = 80,
    val criticalPercentage: Int = 95,
    val enabled: Boolean = true,
    val currentUsedBytes: Long = 0L
) {
    val progressRatio: Float
        get() = if (limitBytes <= 0L) 0f else (currentUsedBytes.toDouble() / limitBytes.toDouble()).toFloat()
}

data class DiagnosticEvent(
    val id: Long,
    val timestamp: Long,
    val category: String,
    val message: String,
    val networkId: Long? = null,
    val severity: String = "INFO"
)

data class LiveAppTraffic(
    val uid: Int,
    val appId: Long?,
    val packageName: String,
    val applicationName: String,
    val isSystemApp: Boolean,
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

data class LiveTrafficState(
    val isMonitoringServiceRunning: Boolean = false,
    val activeNetwork: ActiveNetworkDescriptor? = null,
    val activeSessionStartMillis: Long? = null,
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L,
    val recentSpeedHistory: List<Pair<Long, Long>> = emptyList(),
    val recentActiveApps: List<AppUsageSummary> = emptyList(),
    val activeNetworkSessionBytes: Long = 0L,
    val activeNetworkTodayBytes: Long = 0L,
    val activeNetworkTotalBytes: Long = 0L,
    val todayWifiBytes: Long = 0L,
    val todayMobileBytes: Long = 0L,
    val lastPollTimestamp: Long? = null
)

/**
 * Phase 1 live technical feasibility probe snapshot.
 * Inspects real Android APIs without fabricating precision.
 */
@Serializable
data class FeasibilityStatus(
    val androidSdkInt: Int,
    val androidRelease: String,
    val usageAccessGranted: Boolean,
    val locationPermissionGranted: Boolean,
    val nearbyWifiPermissionGranted: Boolean,
    val locationServicesEnabled: Boolean,
    val phoneStatePermissionGranted: Boolean,
    val notificationsPermissionGranted: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val wifiStatsQuerySucceeded: Boolean,
    val mobileStatsQuerySucceeded: Boolean,
    val wifiUidCountObserved: Int,
    val mobileUidCountObserved: Int,
    val currentSsidDetected: String?,
    val ssidRedactedByOs: Boolean,
    val currentSecurityType: String?,
    val activeSimSlotCount: Int,
    val activeDataSimLabel: String?,
    val vpnActiveOnDevice: Boolean,
    val trafficStatsTotalRxBytes: Long,
    val trafficStatsTotalTxBytes: Long,
    val probeTimestampMillis: Long,
    val notes: List<String>
)

data class ValidationComparisonRow(
    val category: String,
    val netScopeTrackedBytes: Long,
    val systemReportedBytes: Long,
    val discrepancyBytes: Long,
    val explanation: String
)
