package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.data.db.dao.NetworkDao
import com.netscope.watcher.data.db.dao.TrafficDao
import com.netscope.watcher.domain.model.LiveTrafficState
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.collector.SystemStatsCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LiveMonitorCoordinator @Inject constructor(
    private val statsCollector: SystemStatsCollector,
    private val networkProbe: ActiveNetworkProbe,
    private val networkDao: NetworkDao,
    private val trafficDao: TrafficDao,
    private val appUsageRepository: AppUsageRepository
) {
    private val speedTracker = SpeedTracker()
    private val _liveState = MutableStateFlow(LiveTrafficState())
    val liveState: StateFlow<LiveTrafficState> = _liveState.asStateFlow()
    private var lastTodayTotalsRefreshMillis: Long = 0L

    fun setServiceRunning(running: Boolean) {
        if (!running) speedTracker.reset()
        _liveState.update { it.copy(isMonitoringServiceRunning = running) }
    }

    suspend fun sampleSpeedAndRefreshState(includeAppRefresh: Boolean = false) {
        val now = System.currentTimeMillis()
        val sample = speedTracker.recordSample(statsCollector.readGlobalInterfaceSnapshot(now))
        val activeDescriptor = networkProbe.activeNetwork.value ?: networkProbe.refreshNow()
        val openSession = networkDao.getLatestOpenSession()
        val sessionBytes = openSession?.let { trafficDao.sumBytesForSession(it.id) } ?: 0L

        val shouldRefreshTodayTotals = includeAppRefresh || (now - lastTodayTotalsRefreshMillis >= 5_000L)
        val (todayWifiBytes, todayMobileBytes) = if (shouldRefreshTodayTotals) {
            lastTodayTotalsRefreshMillis = now
            val (todayStart, todayEnd) = TimeRangeFilter.Today.resolveRange(now)
            val wifi = trafficDao.sumTotalByTransport("WIFI", todayStart, todayEnd)
            val mobile = trafficDao.sumTotalByTransport("MOBILE", todayStart, todayEnd)
            wifi to mobile
        } else {
            _liveState.value.todayWifiBytes to _liveState.value.todayMobileBytes
        }

        val recentApps = if (includeAppRefresh) {
            appUsageRepository.observeAppsUsage(
                networkFilter = openSession?.let { NetworkFilter.SingleNetwork(it.networkId) }
                    ?: NetworkFilter.AllNetworks,
                timeRangeFilter = TimeRangeFilter.LastHour,
                sortOrder = SortOrder.HIGHEST_USAGE,
                searchQuery = ""
            ).first().take(5)
        } else {
            _liveState.value.recentActiveApps
        }

        _liveState.update { prev ->
            val updatedHistory = (prev.recentSpeedHistory + (sample.downloadBytesPerSec to sample.uploadBytesPerSec))
                .takeLast(45)
            prev.copy(
                activeNetwork = activeDescriptor,
                activeSessionStartMillis = openSession?.startTime,
                downloadBytesPerSec = sample.downloadBytesPerSec,
                uploadBytesPerSec = sample.uploadBytesPerSec,
                recentSpeedHistory = updatedHistory,
                recentActiveApps = recentApps,
                activeNetworkSessionBytes = sessionBytes,
                todayWifiBytes = todayWifiBytes,
                todayMobileBytes = todayMobileBytes,
                lastPollTimestamp = if (includeAppRefresh) now else prev.lastPollTimestamp
            )
        }
    }
}
