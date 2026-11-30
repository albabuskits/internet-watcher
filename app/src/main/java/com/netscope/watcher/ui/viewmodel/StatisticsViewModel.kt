package com.netscope.watcher.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.FeasibilityStatus
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.model.ValidationComparisonRow
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.DiagnosticRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StatisticsUiState(
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val timeRange: TimeRangeFilter = TimeRangeFilter.Last7Days,
    val networks: List<NetworkRecord> = emptyList(),
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val wifiBytes: Long = 0L,
    val mobileBytes: Long = 0L,
    val chartPoints: List<TimeSeriesUsagePoint> = emptyList(),
    val topApps: List<AppUsageSummary> = emptyList(),
    val validationRows: List<ValidationComparisonRow> = emptyList(),
    val feasibilityStatus: FeasibilityStatus? = null
) {
    val totalBytes: Long get() = rxBytes + txBytes
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val appUsageRepository: AppUsageRepository,
    networkRepository: NetworkRepository,
    private val diagnosticRepository: DiagnosticRepository
) : ViewModel() {

    private val timeRange = MutableStateFlow<TimeRangeFilter>(TimeRangeFilter.Last7Days)
    private val validationRows = MutableStateFlow<List<ValidationComparisonRow>>(emptyList())
    private val feasibility = MutableStateFlow<FeasibilityStatus?>(null)

    init {
        refreshValidationAndDiagnostics()
    }

    private val filterAndRange = combine(preferencesRepository.selectedNetworkFilter, timeRange) { f, r -> f to r }

    private val totalsFlow = filterAndRange.flatMapLatest { (f, r) ->
        appUsageRepository.observeTotalUsage(f, r)
    }

    private val wifiTotalsFlow = timeRange.flatMapLatest { r ->
        appUsageRepository.observeTotalUsage(NetworkFilter.AllWifi, r)
    }

    private val mobileTotalsFlow = timeRange.flatMapLatest { r ->
        appUsageRepository.observeTotalUsage(NetworkFilter.AllMobile, r)
    }

    private val chartFlow = filterAndRange.flatMapLatest { (f, r) ->
        appUsageRepository.observeUsageTimeSeries(f, r)
    }

    private val appsFlow = filterAndRange.flatMapLatest { (f, r) ->
        appUsageRepository.observeAppsUsage(f, r, SortOrder.HIGHEST_USAGE, "")
    }

    private val partA = combine(
        filterAndRange,
        networkRepository.observeAllNetworks(),
        totalsFlow,
        wifiTotalsFlow,
        mobileTotalsFlow
    ) { fr, nets, tot, wifi, mob ->
        PartA(fr.first, fr.second, nets, tot, wifi, mob)
    }

    val uiState: StateFlow<StatisticsUiState> = combine(
        partA,
        chartFlow,
        appsFlow,
        validationRows,
        feasibility
    ) { a, chart, apps, valRows, feas ->
        StatisticsUiState(
            selectedFilter = a.filter,
            timeRange = a.range,
            networks = a.networks,
            rxBytes = a.totals.first,
            txBytes = a.totals.second,
            wifiBytes = a.wifi.first + a.wifi.second,
            mobileBytes = a.mobile.first + a.mobile.second,
            chartPoints = chart,
            topApps = apps.take(10),
            validationRows = valRows,
            feasibilityStatus = feas
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), StatisticsUiState())

    fun selectFilter(filter: NetworkFilter) {
        viewModelScope.launch { preferencesRepository.setSelectedNetworkFilter(filter) }
    }

    fun selectTimeRange(range: TimeRangeFilter) {
        timeRange.value = range
        refreshValidationAndDiagnostics()
    }

    fun refreshValidationAndDiagnostics() {
        viewModelScope.launch {
            validationRows.value = appUsageRepository.getValidationComparison(timeRange.value)
            feasibility.value = diagnosticRepository.runFeasibilityProbe()
        }
    }

    private data class PartA(
        val filter: NetworkFilter,
        val range: TimeRangeFilter,
        val networks: List<NetworkRecord>,
        val totals: Pair<Long, Long>,
        val wifi: Pair<Long, Long>,
        val mobile: Pair<Long, Long>
    )
}
