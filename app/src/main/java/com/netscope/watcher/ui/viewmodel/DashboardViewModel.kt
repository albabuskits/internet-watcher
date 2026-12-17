package com.netscope.watcher.ui.viewmodel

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
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.util.launchSafely
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class DashboardUiState(
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val speedUnit: SpeedUnit = SpeedUnit.BYTES,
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
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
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
        preferencesRepository.speedUnit
    ) { wifiToday, mobileToday, unit ->
        Triple(wifiToday.first + wifiToday.second, mobileToday.first + mobileToday.second, unit)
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
        networkRepository.observeRecentSessions(8),
        chartFlow
    ) { mobileMonth, live, topApps, sessions, chart ->
        Tuple5(mobileMonth, live, topApps, sessions, chart)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        primaryMetricsFlow,
        secondaryMetricsFlow,
        todaySplitFlow
    ) { p, s, todaySplit ->
        val (filter, networks, todayTotals, monthTotals, wifiMonth) = p
        val (mobileMonth, live, topApps, sessions, chart) = s
        val (wifiTodayBytes, mobileTodayBytes, speedUnit) = todaySplit
        val currentRec = live.activeNetwork?.let { active ->
            networks.firstOrNull { it.stableIdentity == active.stableIdentity }
        } ?: networks.firstOrNull { it.isActive }

        DashboardUiState(
            selectedFilter = filter,
            speedUnit = speedUnit,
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

    fun refreshNow() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            networkProbe.restartObserving()
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = true)
        }
    }

    private data class Tuple5<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )
}
