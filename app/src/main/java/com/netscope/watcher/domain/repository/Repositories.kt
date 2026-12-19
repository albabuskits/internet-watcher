package com.netscope.watcher.domain.repository

import com.netscope.watcher.domain.model.AppNetworkBreakdownRow
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.BucketGranularity
import com.netscope.watcher.domain.model.DataLimit
import com.netscope.watcher.domain.model.DiagnosticEvent
import com.netscope.watcher.domain.model.FeasibilityStatus
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.NetworkUsageSlice
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.model.ValidationComparisonRow
import kotlinx.coroutines.flow.Flow
import java.io.File

interface NetworkRepository {
    fun observeAllNetworks(): Flow<List<NetworkRecord>>
    fun observeNetwork(networkId: Long): Flow<NetworkRecord?>
    fun observeNetworkSessions(networkId: Long): Flow<List<NetworkSession>>
    fun observeRecentSessions(limit: Int = 20): Flow<List<NetworkSession>>
    fun observeDiagnosticEvents(limit: Int = 100): Flow<List<DiagnosticEvent>>
    suspend fun getNetworkById(networkId: Long): NetworkRecord?
    suspend fun renameOrLabelNetwork(networkId: Long, newDisplayName: String)
}

interface AppUsageRepository {
    fun observeAppsUsage(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter,
        sortOrder: SortOrder,
        searchQuery: String
    ): Flow<List<AppUsageSummary>>

    fun observeTotalUsage(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter
    ): Flow<Pair<Long, Long>>

    fun observeUsageTimeSeries(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter,
        appId: Long? = null,
        granularity: BucketGranularity = BucketGranularity.AUTO
    ): Flow<List<TimeSeriesUsagePoint>>

    fun observeNetworkUsageSlices(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter
    ): Flow<List<NetworkUsageSlice>>


    fun observeAppDetails(appId: Long): Flow<AppRecord?>

    fun observeAppNetworkBreakdown(
        appId: Long,
        timeRangeFilter: TimeRangeFilter
    ): Flow<List<AppNetworkBreakdownRow>>

    fun observeAppFilteredTotals(
        appId: Long,
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter
    ): Flow<Pair<Long, Long>>

    suspend fun getValidationComparison(timeRangeFilter: TimeRangeFilter): List<ValidationComparisonRow>
}

interface DataLimitRepository {
    fun observeAllLimits(): Flow<List<DataLimit>>
    suspend fun upsertLimit(limit: DataLimit): Long
    suspend fun deleteLimit(limitId: Long)
    suspend fun toggleLimit(limitId: Long, enabled: Boolean)
}

interface PreferencesRepository {
    val selectedNetworkFilter: Flow<NetworkFilter>
    val themeMode: Flow<ThemeMode>
    val speedUnit: Flow<SpeedUnit>
    val liveNotificationEnabled: Flow<Boolean>
    val onboardingCompleted: Flow<Boolean>
    val pollingIntervalSeconds: Flow<Int>
    val lastNotifiedUpdateVersion: Flow<String?>
    val lastUpdateCheckMillis: Flow<Long>
    val vpnFirewallEnabled: Flow<Boolean>
    val blockedAppPackages: Flow<Set<String>>
    val telemetryOptIn: Flow<Boolean>
    val telemetryInstallId: Flow<String?>
    val lastTelemetryPingMillis: Flow<Long>

    suspend fun setSelectedNetworkFilter(filter: NetworkFilter)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setSpeedUnit(unit: SpeedUnit)
    suspend fun setLiveNotificationEnabled(enabled: Boolean)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setPollingIntervalSeconds(seconds: Int)
    suspend fun setLastNotifiedUpdateVersion(version: String)
    suspend fun setLastUpdateCheckMillis(timestampMillis: Long)
    suspend fun setVpnFirewallEnabled(enabled: Boolean)
    suspend fun setAppsBlocked(packageNames: Collection<String>, blocked: Boolean)
    suspend fun clearBlockedApps()
    suspend fun setTelemetryOptIn(enabled: Boolean)
    suspend fun getOrCreateTelemetryInstallId(): String
    suspend fun setLastTelemetryPingMillis(timestampMillis: Long)
}

interface DiagnosticRepository {
    suspend fun runFeasibilityProbe(): FeasibilityStatus
}

interface BackupRepository {
    suspend fun exportAppsCsv(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter,
        destinationFile: File
    ): File

    suspend fun exportNetworksCsv(
        timeRangeFilter: TimeRangeFilter,
        destinationFile: File
    ): File

    suspend fun exportHistoricalSessionsCsv(
        timeRangeFilter: TimeRangeFilter,
        destinationFile: File
    ): File

    suspend fun createDatabaseBackup(destinationFile: File): File
    suspend fun restoreDatabaseBackup(sourceFile: File): Result<Unit>
}
