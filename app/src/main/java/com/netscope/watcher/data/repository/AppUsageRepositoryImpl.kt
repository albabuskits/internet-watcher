package com.netscope.watcher.data.repository

import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.data.db.dao.SnapshotSeriesRow
import com.netscope.watcher.data.db.dao.TrafficDao
import com.netscope.watcher.data.repository.RepositoryMappers.toDomain
import com.netscope.watcher.domain.model.AppNetworkBreakdownRow
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.model.ValidationComparisonRow
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.collector.TransportKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUsageRepositoryImpl @Inject constructor(
    private val appDao: AppDao,
    private val trafficDao: TrafficDao,
    private val statsCollector: SystemStatsCollector
) : AppUsageRepository {

    override fun observeAppsUsage(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter,
        sortOrder: SortOrder,
        searchQuery: String
    ): Flow<List<AppUsageSummary>> {
        val (start, end) = timeRangeFilter.resolveRange()
        val params = RepositoryMappers.toSqlParams(networkFilter)
        val trimmedQuery = searchQuery.trim()

        return trafficDao.observeAppsUsage(
            startTime = start,
            endTime = end,
            filterType = params.filterType,
            networkId = params.networkId,
            simSlot = params.simSlot
        ).map { rows ->
            val domain = rows.map { it.toDomain() }
                .filter { summary ->
                    trimmedQuery.isEmpty() ||
                        summary.app.applicationName.contains(trimmedQuery, ignoreCase = true) ||
                        summary.app.packageName.contains(trimmedQuery, ignoreCase = true) ||
                        summary.app.sharedPackages.any { it.contains(trimmedQuery, ignoreCase = true) }
                }

            when (sortOrder) {
                SortOrder.HIGHEST_USAGE -> domain.sortedByDescending { it.totalBytes }
                SortOrder.LOWEST_USAGE -> domain.sortedBy { it.totalBytes }
                SortOrder.APP_NAME -> domain.sortedBy { it.app.applicationName.lowercase() }
                SortOrder.DOWNLOAD -> domain.sortedByDescending { it.receivedBytes }
                SortOrder.UPLOAD -> domain.sortedByDescending { it.transmittedBytes }
            }
        }
    }

    override fun observeTotalUsage(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter
    ): Flow<Pair<Long, Long>> {
        val (start, end) = timeRangeFilter.resolveRange()
        val params = RepositoryMappers.toSqlParams(networkFilter)
        return trafficDao.observeTotalUsage(
            startTime = start,
            endTime = end,
            filterType = params.filterType,
            networkId = params.networkId,
            simSlot = params.simSlot
        ).map { it.receivedBytes to it.transmittedBytes }
    }

    override fun observeUsageTimeSeries(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter,
        appId: Long?
    ): Flow<List<TimeSeriesUsagePoint>> {
        val (start, end) = timeRangeFilter.resolveRange()
        val params = RepositoryMappers.toSqlParams(networkFilter)
        return trafficDao.observeSnapshotsInRange(
            startTime = start,
            endTime = end,
            filterType = params.filterType,
            networkId = params.networkId,
            simSlot = params.simSlot,
            appId = appId ?: -1L
        ).map { rows ->
            bucketSeries(rows, timeRangeFilter, start, end)
        }
    }

    override fun observeAppDetails(appId: Long): Flow<AppRecord?> =
        appDao.observeById(appId).map { it?.toDomain() }

    override fun observeAppNetworkBreakdown(
        appId: Long,
        timeRangeFilter: TimeRangeFilter
    ): Flow<List<AppNetworkBreakdownRow>> {
        val (start, end) = timeRangeFilter.resolveRange()
        return trafficDao.observeAppNetworkBreakdown(appId, start, end)
            .map { rows -> rows.map { it.toDomain() } }
    }

    override fun observeAppFilteredTotals(
        appId: Long,
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter
    ): Flow<Pair<Long, Long>> {
        val (start, end) = timeRangeFilter.resolveRange()
        val params = RepositoryMappers.toSqlParams(networkFilter)
        return trafficDao.observeTotalUsage(
            startTime = start,
            endTime = end,
            filterType = params.filterType,
            networkId = params.networkId,
            simSlot = params.simSlot,
            appId = appId
        ).map { it.receivedBytes to it.transmittedBytes }
    }

    override suspend fun getValidationComparison(timeRangeFilter: TimeRangeFilter): List<ValidationComparisonRow> {
        val (start, end) = timeRangeFilter.resolveRange()
        val trackedWifi = trafficDao.sumTotalByTransport(NetworkType.WIFI.name, start, end)
        val trackedMobile = trafficDao.sumTotalByTransport(NetworkType.MOBILE.name, start, end)

        val sysWifi = statsCollector.queryDeviceSummaryTotal(TransportKind.WIFI, start, end)
            ?.let { it.first + it.second } ?: 0L
        val sysMobile = statsCollector.queryDeviceSummaryTotal(TransportKind.MOBILE, start, end)
            ?.let { it.first + it.second } ?: 0L

        return listOf(
            ValidationComparisonRow(
                category = "Wi-Fi Total (${timeRangeFilter.label})",
                netScopeTrackedBytes = trackedWifi,
                systemReportedBytes = sysWifi,
                discrepancyBytes = sysWifi - trackedWifi,
                explanation = "System Wi-Fi includes traffic from before NetScope installation and coarse ~2h OS bucket boundaries; NetScope records incremental deltas strictly from tracking start forward."
            ),
            ValidationComparisonRow(
                category = "Mobile Data Total (${timeRangeFilter.label})",
                netScopeTrackedBytes = trackedMobile,
                systemReportedBytes = sysMobile,
                discrepancyBytes = sysMobile - trackedMobile,
                explanation = "System Mobile total reflects kernel cellular interface bytes across all SIMs; minor lag (~15s-120s) can occur until OS stats poll flushes."
            )
        )
    }

    private fun bucketSeries(
        rows: List<SnapshotSeriesRow>,
        filter: TimeRangeFilter,
        startMillis: Long,
        endMillis: Long
    ): List<TimeSeriesUsagePoint> {
        val zone = ZoneId.systemDefault()
        return when (filter) {
            TimeRangeFilter.LastHour -> {
                val bucketMs = 5 * 60_000L
                val firstBucket = (startMillis / bucketMs) * bucketMs
                val grouped = rows.groupBy { (it.timestamp / bucketMs) * bucketMs }
                val fmt = DateTimeFormatter.ofPattern("HH:mm")
                val points = mutableListOf<TimeSeriesUsagePoint>()
                var cursor = firstBucket
                while (cursor <= endMillis) {
                    val items = grouped[cursor].orEmpty()
                    val label = Instant.ofEpochMilli(cursor).atZone(zone).format(fmt)
                    points += TimeSeriesUsagePoint(
                        bucketEpochMillis = cursor,
                        label = label,
                        receivedBytes = items.sumOf { it.receivedBytes },
                        transmittedBytes = items.sumOf { it.transmittedBytes }
                    )
                    cursor += bucketMs
                }
                points
            }

            TimeRangeFilter.Today, TimeRangeFilter.Yesterday -> {
                val dayStart = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
                val grouped = rows.groupBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).hour }
                (0..23).map { hour ->
                    val items = grouped[hour].orEmpty()
                    val epoch = dayStart.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
                    TimeSeriesUsagePoint(
                        bucketEpochMillis = epoch,
                        label = "%02d".format(hour),
                        receivedBytes = items.sumOf { it.receivedBytes },
                        transmittedBytes = items.sumOf { it.transmittedBytes }
                    )
                }
            }

            else -> {
                val startDay = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
                val endDay = Instant.ofEpochMilli(endMillis).atZone(zone).toLocalDate()
                val grouped = rows.groupBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }
                val fmt = DateTimeFormatter.ofPattern("MMM d")
                val points = mutableListOf<TimeSeriesUsagePoint>()
                var day: LocalDate = startDay
                while (!day.isAfter(endDay)) {
                    val items = grouped[day].orEmpty()
                    points += TimeSeriesUsagePoint(
                        bucketEpochMillis = day.atStartOfDay(zone).toInstant().toEpochMilli(),
                        label = day.format(fmt),
                        receivedBytes = items.sumOf { it.receivedBytes },
                        transmittedBytes = items.sumOf { it.transmittedBytes }
                    )
                    day = day.plusDays(1)
                }
                points
            }
        }
    }
}
