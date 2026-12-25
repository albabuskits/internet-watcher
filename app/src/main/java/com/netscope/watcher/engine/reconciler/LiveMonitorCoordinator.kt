package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.data.db.dao.NetworkDao
import com.netscope.watcher.data.db.dao.TrafficDao
import com.netscope.watcher.data.db.entity.NetworkEntity
import com.netscope.watcher.domain.model.ActiveNetworkDescriptor
import com.netscope.watcher.domain.model.LiveTrafficState
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.collector.TransportKind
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

    @Volatile
    private var lastTodayTotalsRefreshMillis: Long = 0L

    @Volatile
    private var lastRefreshedNetworkKey: String? = null

    fun setServiceRunning(running: Boolean) {
        if (!running) speedTracker.reset()
        _liveState.update { it.copy(isMonitoringServiceRunning = running) }
    }

    suspend fun sampleSpeedAndRefreshState(includeAppRefresh: Boolean = false) {
        val now = System.currentTimeMillis()
        val activeDescriptor = networkProbe.activeNetwork.value ?: networkProbe.refreshNow()
        val activeTransport = when (activeDescriptor?.networkType) {
            NetworkType.WIFI -> TransportKind.WIFI
            NetworkType.MOBILE -> TransportKind.MOBILE
            else -> null
        }
        val sample = speedTracker.recordSampleForTransport(
            current = statsCollector.readGlobalInterfaceSnapshot(now),
            activeTransport = activeTransport
        )
        val openSession = networkDao.getLatestOpenSession()
        val openNetwork = openSession?.let { networkDao.getById(it.networkId) }
        val isOpenSessionForActive = openSession != null &&
            activeDescriptor != null &&
            openNetwork?.stableIdentity == activeDescriptor.stableIdentity

        val sessionBytes = if (isOpenSessionForActive) {
            trafficDao.sumBytesForSession(openSession!!.id)
        } else {
            0L
        }
        val activeSessionStart = if (isOpenSessionForActive) openSession?.startTime else null

        val activeNetworkKey = activeDescriptor?.cacheKey()
        val networkChanged = activeNetworkKey != lastRefreshedNetworkKey
        val shouldRefreshTotals = includeAppRefresh ||
            networkChanged ||
            (now - lastTodayTotalsRefreshMillis >= 5_000L)

        val (todayWifiBytes, todayMobileBytes, activeTodayBytes, activeTotalBytes) = if (shouldRefreshTotals) {
            lastTodayTotalsRefreshMillis = now
            lastRefreshedNetworkKey = activeNetworkKey
            val (todayStart, todayEnd) = TimeRangeFilter.Today.resolveRange(now)
            val wifi = trafficDao.sumTotalByTransport("WIFI", todayStart, todayEnd)
            val mobile = trafficDao.sumTotalByTransport("MOBILE", todayStart, todayEnd)
            val (activeToday, activeTotal) = queryActiveNetworkUsage(
                activeDescriptor = activeDescriptor,
                openNetwork = openNetwork,
                todayStart = todayStart,
                todayEnd = todayEnd
            )
            UsageTotals(wifi, mobile, activeToday, activeTotal)
        } else {
            val current = _liveState.value
            UsageTotals(
                todayWifiBytes = current.todayWifiBytes,
                todayMobileBytes = current.todayMobileBytes,
                activeTodayBytes = current.activeNetworkTodayBytes,
                activeTotalBytes = current.activeNetworkTotalBytes
            )
        }

        val recentApps = if (includeAppRefresh) {
            appUsageRepository.observeAppsUsage(
                networkFilter = openSession?.takeIf { isOpenSessionForActive }
                    ?.let { NetworkFilter.SingleNetwork(it.networkId) }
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
                activeSessionStartMillis = activeSessionStart,
                downloadBytesPerSec = sample.downloadBytesPerSec,
                uploadBytesPerSec = sample.uploadBytesPerSec,
                recentSpeedHistory = updatedHistory,
                recentActiveApps = recentApps,
                activeNetworkSessionBytes = sessionBytes,
                activeNetworkTodayBytes = activeTodayBytes,
                activeNetworkTotalBytes = activeTotalBytes,
                todayWifiBytes = todayWifiBytes,
                todayMobileBytes = todayMobileBytes,
                lastPollTimestamp = if (includeAppRefresh) now else prev.lastPollTimestamp
            )
        }
    }

    /**
     * Immediately refreshes active-network usage totals and session bytes without
     * sampling SpeedTracker, so network switches update the notification bar
     * without distorting the 1-second speed delta.
     */
    suspend fun refreshActiveNetworkUsageNow() {
        val now = System.currentTimeMillis()
        val activeDescriptor = networkProbe.activeNetwork.value ?: networkProbe.refreshNow()
        if (activeDescriptor == null) {
            speedTracker.reset()
        }
        val openSession = networkDao.getLatestOpenSession()
        val openNetwork = openSession?.let { networkDao.getById(it.networkId) }
        val isOpenSessionForActive = openSession != null &&
            activeDescriptor != null &&
            openNetwork?.stableIdentity == activeDescriptor.stableIdentity

        val sessionBytes = if (isOpenSessionForActive) {
            trafficDao.sumBytesForSession(openSession!!.id)
        } else {
            0L
        }
        val activeSessionStart = if (isOpenSessionForActive) openSession?.startTime else null

        val (todayStart, todayEnd) = TimeRangeFilter.Today.resolveRange(now)
        val wifi = trafficDao.sumTotalByTransport("WIFI", todayStart, todayEnd)
        val mobile = trafficDao.sumTotalByTransport("MOBILE", todayStart, todayEnd)
        val (activeToday, activeTotal) = queryActiveNetworkUsage(
            activeDescriptor = activeDescriptor,
            openNetwork = openNetwork,
            todayStart = todayStart,
            todayEnd = todayEnd
        )
        lastTodayTotalsRefreshMillis = now
        lastRefreshedNetworkKey = activeDescriptor?.cacheKey()

        _liveState.update { prev ->
            prev.copy(
                activeNetwork = activeDescriptor,
                activeSessionStartMillis = activeSessionStart,
                downloadBytesPerSec = if (activeDescriptor == null) 0L else prev.downloadBytesPerSec,
                uploadBytesPerSec = if (activeDescriptor == null) 0L else prev.uploadBytesPerSec,
                activeNetworkSessionBytes = sessionBytes,
                activeNetworkTodayBytes = activeToday,
                activeNetworkTotalBytes = activeTotal,
                todayWifiBytes = wifi,
                todayMobileBytes = mobile
            )
        }
    }

    private suspend fun queryActiveNetworkUsage(
        activeDescriptor: ActiveNetworkDescriptor?,
        openNetwork: NetworkEntity?,
        todayStart: Long,
        todayEnd: Long
    ): Pair<Long, Long> {
        if (activeDescriptor == null) return 0L to 0L
        return when (activeDescriptor.networkType) {
            NetworkType.WIFI -> {
                val ssid = activeDescriptor.rawSsid
                if (ssid != null) {
                    trafficDao.sumBytesForWifiSsidInRange(ssid, todayStart, todayEnd) to
                        trafficDao.sumAllTimeBytesForWifiSsid(ssid)
                } else {
                    val networkId = if (openNetwork?.stableIdentity == activeDescriptor.stableIdentity) {
                        openNetwork.id
                    } else {
                        networkDao.getByStableIdentity(activeDescriptor.stableIdentity)?.id
                    }
                    if (networkId != null) {
                        trafficDao.sumBytesForNetworkInRange(networkId, todayStart, todayEnd) to
                            trafficDao.sumAllTimeBytesForNetwork(networkId)
                    } else {
                        0L to 0L
                    }
                }
            }
            NetworkType.MOBILE -> {
                val simSlot = activeDescriptor.simSlotIndex
                if (simSlot != null) {
                    trafficDao.sumBytesForMobileSimInRange(simSlot, todayStart, todayEnd) to
                        trafficDao.sumAllTimeBytesForMobileSim(simSlot)
                } else {
                    trafficDao.sumTotalByTransport("MOBILE", todayStart, todayEnd) to
                        trafficDao.sumAllTimeBytesForTransport("MOBILE")
                }
            }
            NetworkType.UNKNOWN -> 0L to 0L
        }
    }

    private fun ActiveNetworkDescriptor.cacheKey(): String =
        "${networkType.name}|${rawSsid.orEmpty()}|${simSlotIndex ?: -1}|$stableIdentity"

    private data class UsageTotals(
        val todayWifiBytes: Long,
        val todayMobileBytes: Long,
        val activeTodayBytes: Long,
        val activeTotalBytes: Long
    )
}
