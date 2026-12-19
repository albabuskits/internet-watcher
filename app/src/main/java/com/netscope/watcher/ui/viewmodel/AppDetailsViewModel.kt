package com.netscope.watcher.ui.viewmodel

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.AppNetworkBreakdownRow
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.util.launchSafely
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

enum class AppGraphPeriod(val label: String, val range: TimeRangeFilter) {
    DAILY("Daily", TimeRangeFilter.Today),
    WEEKLY("Weekly", TimeRangeFilter.Last7Days),
    MONTHLY("Monthly", TimeRangeFilter.Last30Days)
}

data class AppDetailsUiState(
    val app: AppRecord? = null,
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val networks: List<NetworkRecord> = emptyList(),
    val graphPeriod: AppGraphPeriod = AppGraphPeriod.WEEKLY,
    val filteredRxBytes: Long = 0L,
    val filteredTxBytes: Long = 0L,
    val overallWifiBytes: Long = 0L,
    val overallMobileBytes: Long = 0L,
    val networkBreakdown: List<AppNetworkBreakdownRow> = emptyList(),
    val chartPoints: List<TimeSeriesUsagePoint> = emptyList(),
    val isBlocked: Boolean = false,
    val canBlock: Boolean = false,
    val vpnFirewallEnabled: Boolean = false
) {
    val filteredTotalBytes: Long get() = filteredRxBytes + filteredTxBytes
    val overallTotalBytes: Long get() = overallWifiBytes + overallMobileBytes
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppDetailsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val appUsageRepository: AppUsageRepository,
    networkRepository: NetworkRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val appId: Long = savedStateHandle.get<Long>("appId") ?: -1L
    private val localFilter = MutableStateFlow<NetworkFilter>(NetworkFilter.AllNetworks)
    private val graphPeriod = MutableStateFlow(AppGraphPeriod.WEEKLY)

    init {
        viewModelScope.launchSafely {
            localFilter.value = preferencesRepository.selectedNetworkFilter.first()
        }
    }

    private val filteredTotalsFlow = combine(localFilter, graphPeriod) { f, p -> f to p }
        .flatMapLatest { (filter, period) ->
            appUsageRepository.observeAppFilteredTotals(appId, filter, period.range)
        }

    private val chartPointsFlow = combine(localFilter, graphPeriod) { f, p -> f to p }
        .flatMapLatest { (filter, period) ->
            appUsageRepository.observeUsageTimeSeries(filter, period.range, appId = appId)
        }

    private val breakdownFlow = graphPeriod.flatMapLatest { period ->
        appUsageRepository.observeAppNetworkBreakdown(appId, period.range)
    }

    private val partA = combine(
        appUsageRepository.observeAppDetails(appId),
        localFilter,
        graphPeriod,
        networkRepository.observeAllNetworks()
    ) { app, filter, period, nets ->
        Quad(app, filter, period, nets)
    }

    private val firewallFlow = combine(
        preferencesRepository.vpnFirewallEnabled,
        preferencesRepository.blockedAppPackages
    ) { enabled, blocked ->
        enabled to FirewallPackages.sanitizeBlockedSet(blocked, context.packageName)
    }

    val uiState: StateFlow<AppDetailsUiState> = combine(
        partA,
        filteredTotalsFlow,
        breakdownFlow,
        chartPointsFlow,
        firewallFlow
    ) { a, totals, breakdown, chart, fw ->
        val app = a.first
        val (fwEnabled, blockedPkgs) = fw
        val wifiBytes = breakdown.filter { it.network.networkType == NetworkType.WIFI }.sumOf { it.totalBytes }
        val mobileBytes = breakdown.filter { it.network.networkType == NetworkType.MOBILE }.sumOf { it.totalBytes }
        AppDetailsUiState(
            app = app,
            selectedFilter = a.second,
            graphPeriod = a.third,
            networks = a.fourth,
            filteredRxBytes = totals.first,
            filteredTxBytes = totals.second,
            overallWifiBytes = wifiBytes,
            overallMobileBytes = mobileBytes,
            networkBreakdown = breakdown,
            chartPoints = chart,
            isBlocked = app != null && FirewallPackages.isAppBlocked(app, blockedPkgs, context.packageName),
            canBlock = app != null && FirewallPackages.blockablePackagesFor(app, context.packageName).isNotEmpty(),
            vpnFirewallEnabled = fwEnabled
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), AppDetailsUiState())

    fun selectFilter(filter: NetworkFilter) {
        localFilter.value = filter
    }

    fun selectGraphPeriod(period: AppGraphPeriod) {
        graphPeriod.value = period
    }

    fun setAppBlocked(blocked: Boolean, enableFirewallIfReady: Boolean = false) {
        val app = uiState.value.app ?: return
        val pkgs = FirewallPackages.blockablePackagesFor(app, context.packageName)
        if (pkgs.isEmpty()) return
        viewModelScope.launchSafely {
            preferencesRepository.setAppsBlocked(pkgs, blocked)
            if (enableFirewallIfReady && NetScopeFirewallVpnService.isPermissionGranted(context)) {
                preferencesRepository.setVpnFirewallEnabled(true)
            }
            if (enableFirewallIfReady || uiState.value.vpnFirewallEnabled) {
                NetScopeFirewallVpnService.sync(context)
            }
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
