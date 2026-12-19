package com.netscope.watcher.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.LiveTrafficState
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.service.NetworkMonitorService
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.util.launchSafely
import com.netscope.watcher.util.logError
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    val topAppsToday: List<AppUsageSummary> = emptyList(),
    val recentSessions: List<NetworkSession> = emptyList(),
    val last7DaysChart: List<TimeSeriesUsagePoint> = emptyList()
) {
    val todayTotalBytes: Long get() = todayRxBytes + todayTxBytes
    val monthTotalBytes: Long get() = monthRxBytes + monthTxBytes
    val blockedCount: Int get() = blockedAppPackages.size
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val appUsageRepository: AppUsageRepository,
    private val networkRepository: NetworkRepository,
    private val liveMonitorCoordinator: LiveMonitorCoordinator,
    private val accountingEngine: AccountingEngine,
    private val networkProbe: ActiveNetworkProbe
) : ViewModel() {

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

    val uiState: StateFlow<DashboardUiState> = combine(
        primaryMetricsFlow,
        secondaryMetricsFlow,
        todaySplitFlow,
        firewallFlow
    ) { p, s, todaySplit, fw ->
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
            topAppsToday = topApps.take(5),
            recentSessions = sessions,
            last7DaysChart = chart
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DashboardUiState())

    fun selectFilter(filter: NetworkFilter) {
        viewModelScope.launchSafely {
            preferencesRepository.setSelectedNetworkFilter(filter)
        }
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
        viewModelScope.launchSafely(Dispatchers.IO) {
            networkProbe.restartObserving()
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = true)
        }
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
