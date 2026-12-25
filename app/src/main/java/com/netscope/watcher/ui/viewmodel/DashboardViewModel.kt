package com.netscope.watcher.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.BucketGranularity
import com.netscope.watcher.domain.model.LiveAppTraffic
import com.netscope.watcher.domain.model.LiveTrafficState
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.DataLimitRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.collector.InstalledAppsProvider
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.engine.reconciler.LiveAppActivityTracker
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.service.NetworkMonitorService
import com.netscope.watcher.ui.components.LivePinBarMath
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.util.launchSafely
import com.netscope.watcher.util.logError
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class DashboardUiState(
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val speedUnit: SpeedUnit = SpeedUnit.BYTES,
    val liveNotificationEnabled: Boolean = true,
    val vpnFirewallEnabled: Boolean = false,
    val isFirewallTunnelActive: Boolean = false,
    val blockedAppPackages: Set<String> = emptySet(),
    val networks: List<NetworkRecord> = emptyList(),
    val todayRxBytes: Long = 0L,
    val todayTxBytes: Long = 0L,
    val monthRxBytes: Long = 0L,
    val monthTxBytes: Long = 0L,
    val wifiTodayBytes: Long = 0L,
    val mobileTodayBytes: Long = 0L,
    val wifiMonthBytes: Long = 0L,
    val mobileMonthBytes: Long = 0L,
    val currentNetworkRecord: NetworkRecord? = null,
    val liveState: LiveTrafficState = LiveTrafficState(),
    val liveApps: List<LiveAppTraffic> = emptyList(),
    val liveAppsUsageAccessGranted: Boolean = true,
    val liveAppsLastUpdatedMillis: Long = 0L,
    val topAppsToday: List<AppUsageSummary> = emptyList(),
    val recentSessions: List<NetworkSession> = emptyList(),
    val last7DaysChart: List<TimeSeriesUsagePoint> = emptyList(),
    val selectedGraphDate: LocalDate = LocalDate.now(),
    val selectedGraphHour: Int? = null,
    val hourlyGraphPoints: List<TimeSeriesUsagePoint> = emptyList(),
    val selectedHourTopApps: List<AppUsageSummary> = emptyList(),
    val activeAlertCount: Int = 0
) {
    val todayTotalBytes: Long get() = todayRxBytes + todayTxBytes
    val monthTotalBytes: Long get() = monthRxBytes + monthTxBytes
    val blockedCount: Int get() = blockedAppPackages.size
    val isGraphDateToday: Boolean get() = selectedGraphDate == LocalDate.now()
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val appUsageRepository: AppUsageRepository,
    private val networkRepository: NetworkRepository,
    private val dataLimitRepository: DataLimitRepository,
    private val liveMonitorCoordinator: LiveMonitorCoordinator,
    private val accountingEngine: AccountingEngine,
    private val networkProbe: ActiveNetworkProbe,
    private val statsCollector: SystemStatsCollector,
    private val installedAppsProvider: InstalledAppsProvider,
    private val appDao: AppDao
) : ViewModel() {

    private val liveAppTracker = LiveAppActivityTracker()
    private val liveAppRefreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val selectedGraphDateFlow = MutableStateFlow(LocalDate.now())
    private val selectedGraphHourFlow = MutableStateFlow<Int?>(null)

    init {
        viewModelScope.launchSafely(Dispatchers.IO) {
            networkProbe.refreshNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = true)
        }
        // Keep live speed responsive while Home is open even when the foreground service is stopped.
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    if (!liveMonitorCoordinator.liveState.value.isMonitoringServiceRunning) {
                        liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError("Home live speed sampling failed", e)
                }
                delay(1_000L)
            }
        }
    }

    private val filterFlow = preferencesRepository.selectedNetworkFilter

    private val todayTotalsFlow = filterFlow.flatMapLatest { filter ->
        appUsageRepository.observeTotalUsage(filter, TimeRangeFilter.Today)
    }

    private val monthTotalsFlow = filterFlow.flatMapLatest { filter ->
        appUsageRepository.observeTotalUsage(filter, TimeRangeFilter.ThisMonth)
    }

    private val wifiTodayFlow = appUsageRepository.observeTotalUsage(NetworkFilter.AllWifi, TimeRangeFilter.Today)
    private val mobileTodayFlow = appUsageRepository.observeTotalUsage(NetworkFilter.AllMobile, TimeRangeFilter.Today)
    private val wifiMonthFlow = appUsageRepository.observeTotalUsage(NetworkFilter.AllWifi, TimeRangeFilter.ThisMonth)
    private val mobileMonthFlow = appUsageRepository.observeTotalUsage(NetworkFilter.AllMobile, TimeRangeFilter.ThisMonth)

    private val topAppsFlow = filterFlow.flatMapLatest { filter ->
        appUsageRepository.observeAppsUsage(
            networkFilter = filter,
            timeRangeFilter = TimeRangeFilter.Today,
            sortOrder = SortOrder.HIGHEST_USAGE,
            searchQuery = ""
        )
    }

    private val chartFlow = filterFlow.flatMapLatest { filter ->
        appUsageRepository.observeUsageTimeSeries(filter, TimeRangeFilter.Last7Days)
    }

    private val hourlyGraphFlow = combine(filterFlow, selectedGraphDateFlow) { filter, date ->
        filter to date
    }.flatMapLatest { (filter, date) ->
        val (start, end) = LivePinBarMath.dayBoundsMillis(date, ZoneId.systemDefault())
        appUsageRepository.observeUsageTimeSeries(
            networkFilter = filter,
            timeRangeFilter = TimeRangeFilter.Custom(start, end),
            granularity = BucketGranularity.HOUR
        )
    }

    private val selectedHourAppsFlow = combine(
        filterFlow,
        selectedGraphDateFlow,
        selectedGraphHourFlow
    ) { filter, date, hour ->
        Triple(filter, date, hour)
    }.flatMapLatest { (filter, date, hour) ->
        val zone = ZoneId.systemDefault()
        val range = if (hour != null) {
            val h = hour.coerceIn(0, 23)
            val start = date.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
            val end = date.atTime(h, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
            TimeRangeFilter.Custom(start, end)
        } else {
            val (start, end) = LivePinBarMath.dayBoundsMillis(date, zone)
            TimeRangeFilter.Custom(start, end)
        }
        appUsageRepository.observeAppsUsage(
            networkFilter = filter,
            timeRangeFilter = range,
            sortOrder = SortOrder.HIGHEST_USAGE,
            searchQuery = ""
        ).map { it.take(4) }
    }

    private val activeAlertCountFlow = dataLimitRepository.observeAllLimits().map { limits ->
        limits.count { it.enabled && it.limitBytes > 0L && (it.progressRatio * 100f) >= it.warningPercentage }
    }

    private val pinGraphStateFlow = combine(
        selectedGraphDateFlow,
        selectedGraphHourFlow,
        hourlyGraphFlow,
        selectedHourAppsFlow,
        activeAlertCountFlow
    ) { date, hour, points, hourApps, alertCount ->
        PinGraphSnapshot(
            date = date,
            selectedHour = hour,
            points = points,
            hourTopApps = hourApps,
            alertCount = alertCount
        )
    }

    private val todaySplitFlow = combine(
        wifiTodayFlow,
        mobileTodayFlow,
        preferencesRepository.speedUnit,
        preferencesRepository.liveNotificationEnabled
    ) { wifiToday, mobileToday, unit, notifEnabled ->
        Tuple4(wifiToday.first + wifiToday.second, mobileToday.first + mobileToday.second, unit, notifEnabled)
    }

    private val firewallFlow = combine(
        preferencesRepository.vpnFirewallEnabled,
        preferencesRepository.blockedAppPackages,
        NetScopeFirewallVpnService.isTunnelActive
    ) { enabled, blocked, active ->
        Triple(enabled, FirewallPackages.sanitizeBlockedSet(blocked, context.packageName), active)
    }

    private val primaryMetricsFlow = combine(
        filterFlow,
        networkRepository.observeAllNetworks(),
        todayTotalsFlow,
        monthTotalsFlow,
        wifiMonthFlow
    ) { filter, networks, todayTotals, monthTotals, wifiMonth ->
        Tuple5(filter, networks, todayTotals, monthTotals, wifiMonth)
    }

    private val secondaryMetricsFlow = combine(
        mobileMonthFlow,
        liveMonitorCoordinator.liveState,
        topAppsFlow,
        networkRepository.observeRecentSessions(6),
        chartFlow
    ) { mobileMonth, live, topApps, sessions, chart ->
        Tuple5(mobileMonth, live, topApps, sessions, chart)
    }

    private val liveAppsFlow = flow {
        val uidMetaCache = HashMap<Int, CachedUidMeta>()
        runCatching {
            appDao.getAllApps().forEach { entity ->
                uidMetaCache[entity.uid] = CachedUidMeta(
                    appId = entity.id,
                    packageName = entity.packageName,
                    applicationName = entity.applicationName,
                    isSystemApp = entity.isSystemApp
                )
            }
        }
        var lastActiveTransport: TransportKind? = null
        while (currentCoroutineContext().isActive) {
            try {
                if (!statsCollector.hasUsageStatsPermission()) {
                    emit(LiveAppsSnapshot(usageAccessGranted = false))
                } else {
                    val now = System.currentTimeMillis()
                    val activeType = liveMonitorCoordinator.liveState.value.activeNetwork?.networkType
                    val activeTransport = when (activeType) {
                        NetworkType.WIFI -> TransportKind.WIFI
                        NetworkType.MOBILE -> TransportKind.MOBILE
                        else -> null
                    }
                    if (activeTransport == null) {
                        // Both Wi-Fi and Mobile Data are off: never count or display live app speeds.
                        if (lastActiveTransport != null) {
                            liveAppTracker.reset()
                            lastActiveTransport = null
                        }
                        emit(
                            LiveAppsSnapshot(
                                apps = emptyList(),
                                usageAccessGranted = true,
                                lastUpdatedMillis = now
                            )
                        )
                    } else {
                        if (lastActiveTransport != activeTransport) {
                            liveAppTracker.reset()
                            lastActiveTransport = activeTransport
                        }
                        val anchor = liveAppTracker.currentAnchorMillis(now)
                        var latestSamples = liveAppTracker.snapshotActive(now)
                        val query = statsCollector.queryUidSummary(activeTransport, anchor, now)
                        if (query.permissionGranted && query.errorMessage == null) {
                            latestSamples = liveAppTracker.recordSample(activeTransport, now, query.countersByUid)
                        }

                        val liveApps = latestSamples.map { sample ->
                            val cached = uidMetaCache[sample.uid]
                            val meta = if (cached == null || cached.appId == null) {
                                val dbApp = runCatching { appDao.getByUid(sample.uid) }.getOrNull()
                                if (dbApp != null) {
                                    CachedUidMeta(
                                        appId = dbApp.id,
                                        packageName = dbApp.packageName,
                                        applicationName = dbApp.applicationName,
                                        isSystemApp = dbApp.isSystemApp
                                    ).also { uidMetaCache[sample.uid] = it }
                                } else if (cached != null) {
                                    cached
                                } else {
                                    val resolved = installedAppsProvider.resolveUid(sample.uid)
                                    CachedUidMeta(
                                        appId = null,
                                        packageName = resolved.primaryPackageName,
                                        applicationName = resolved.displayName,
                                        isSystemApp = resolved.isSystemApp
                                    ).also { uidMetaCache[sample.uid] = it }
                                }
                            } else {
                                cached
                            }
                            LiveAppTraffic(
                                uid = sample.uid,
                                appId = meta.appId,
                                packageName = meta.packageName,
                                applicationName = meta.applicationName,
                                isSystemApp = meta.isSystemApp,
                                downloadBytesPerSec = sample.downloadBytesPerSec,
                                uploadBytesPerSec = sample.uploadBytesPerSec,
                                momentRxBytes = sample.momentRxBytes,
                                momentTxBytes = sample.momentTxBytes,
                                lastActivityMillis = sample.lastActivityMillis,
                                isCurrentlyActive = sample.isCurrentlyActive
                            )
                        }
                        emit(
                            LiveAppsSnapshot(
                                apps = liveApps,
                                usageAccessGranted = true,
                                lastUpdatedMillis = now
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError("Live app traffic sampling failed", e)
            }
            withTimeoutOrNull(LIVE_APPS_POLL_INTERVAL_MS) {
                liveAppRefreshSignal.first()
            }
        }
    }.flowOn(Dispatchers.IO)

    private val liveAndGraphFlow = combine(liveAppsFlow, pinGraphStateFlow) { liveSnap, pinSnap ->
        liveSnap to pinSnap
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        primaryMetricsFlow,
        secondaryMetricsFlow,
        todaySplitFlow,
        firewallFlow,
        liveAndGraphFlow
    ) { p, s, todaySplit, fw, (liveAppsSnap, pinGraph) ->
        val (filter, networks, todayTotals, monthTotals, wifiMonth) = p
        val (mobileMonth, live, topApps, sessions, chart) = s
        val (wifiTodayBytes, mobileTodayBytes, speedUnit, notifEnabled) = todaySplit
        val (fwEnabled, blockedPkgs, fwActive) = fw
        val currentRec = live.activeNetwork?.let { active ->
            networks.firstOrNull { it.stableIdentity == active.stableIdentity }
        } ?: networks.firstOrNull { it.isActive }

        DashboardUiState(
            selectedFilter = filter,
            speedUnit = speedUnit,
            liveNotificationEnabled = notifEnabled,
            vpnFirewallEnabled = fwEnabled,
            isFirewallTunnelActive = fwActive,
            blockedAppPackages = blockedPkgs,
            networks = networks,
            todayRxBytes = todayTotals.first,
            todayTxBytes = todayTotals.second,
            monthRxBytes = monthTotals.first,
            monthTxBytes = monthTotals.second,
            wifiTodayBytes = wifiTodayBytes,
            mobileTodayBytes = mobileTodayBytes,
            wifiMonthBytes = wifiMonth.first + wifiMonth.second,
            mobileMonthBytes = mobileMonth.first + mobileMonth.second,
            currentNetworkRecord = currentRec,
            liveState = live,
            liveApps = liveAppsSnap.apps,
            liveAppsUsageAccessGranted = liveAppsSnap.usageAccessGranted,
            liveAppsLastUpdatedMillis = liveAppsSnap.lastUpdatedMillis,
            topAppsToday = topApps.take(5),
            recentSessions = sessions,
            last7DaysChart = chart,
            selectedGraphDate = pinGraph.date,
            selectedGraphHour = pinGraph.selectedHour,
            hourlyGraphPoints = pinGraph.points,
            selectedHourTopApps = pinGraph.hourTopApps,
            activeAlertCount = pinGraph.alertCount
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DashboardUiState())

    fun selectFilter(filter: NetworkFilter) {
        viewModelScope.launchSafely {
            preferencesRepository.setSelectedNetworkFilter(filter)
        }
    }

    fun shiftGraphDate(deltaDays: Long) {
        val today = LocalDate.now()
        val next = selectedGraphDateFlow.value.plusDays(deltaDays)
        selectedGraphDateFlow.value = if (next.isAfter(today)) today else next
        selectedGraphHourFlow.value = null
    }

    fun resetGraphDateToToday() {
        selectedGraphDateFlow.value = LocalDate.now()
        selectedGraphHourFlow.value = null
    }

    fun selectGraphHour(hour: Int?) {
        selectedGraphHourFlow.value = hour
    }

    fun setSpeedUnit(unit: SpeedUnit) {
        viewModelScope.launchSafely {
            preferencesRepository.setSpeedUnit(unit)
        }
    }

    fun toggleSpeedUnit() {
        val next = if (uiState.value.speedUnit == SpeedUnit.BYTES) SpeedUnit.BITS else SpeedUnit.BYTES
        setSpeedUnit(next)
    }

    fun setNotificationEnabled(enabled: Boolean) {
        viewModelScope.launchSafely {
            preferencesRepository.setLiveNotificationEnabled(enabled)
            if (enabled) {
                if (PermissionHelper.inspect(context).notificationsGranted) {
                    runCatching { NetworkMonitorService.start(context) }
                }
            } else {
                runCatching { NetworkMonitorService.stop(context) }
            }
        }
    }

    fun toggleForegroundMonitor() {
        if (uiState.value.liveState.isMonitoringServiceRunning) {
            runCatching { NetworkMonitorService.stop(context) }
        } else {
            viewModelScope.launchSafely {
                preferencesRepository.setLiveNotificationEnabled(true)
                runCatching { NetworkMonitorService.start(context) }
            }
        }
    }

    fun refreshNow() {
        liveAppRefreshSignal.tryEmit(Unit)
        viewModelScope.launchSafely(Dispatchers.IO) {
            networkProbe.restartObserving()
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = true)
            liveAppRefreshSignal.tryEmit(Unit)
        }
    }

    private data class CachedUidMeta(
        val appId: Long?,
        val packageName: String,
        val applicationName: String,
        val isSystemApp: Boolean
    )

    private data class LiveAppsSnapshot(
        val apps: List<LiveAppTraffic> = emptyList(),
        val usageAccessGranted: Boolean = true,
        val lastUpdatedMillis: Long = 0L
    )

    private data class PinGraphSnapshot(
        val date: LocalDate = LocalDate.now(),
        val selectedHour: Int? = null,
        val points: List<TimeSeriesUsagePoint> = emptyList(),
        val hourTopApps: List<AppUsageSummary> = emptyList(),
        val alertCount: Int = 0
    )

    private companion object {
        const val LIVE_APPS_POLL_INTERVAL_MS = 2_000L
    }

    private data class Tuple4<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )

    private data class Tuple5<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )
}
