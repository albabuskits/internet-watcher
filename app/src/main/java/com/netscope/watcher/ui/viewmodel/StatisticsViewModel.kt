package com.netscope.watcher.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.BucketGranularity
import com.netscope.watcher.domain.model.ChartGrouping
import com.netscope.watcher.domain.model.FeasibilityStatus
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkUsageSlice
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.model.ValidationComparisonRow
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.DiagnosticRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.UsageBucketing
import com.netscope.watcher.util.launchSafely
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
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
    val chartGrouping: ChartGrouping = ChartGrouping.BY_TIME,
    val granularity: BucketGranularity = BucketGranularity.AUTO,
    val resolvedGranularity: BucketGranularity = BucketGranularity.AUTO,
    val networkSlices: List<NetworkUsageSlice> = emptyList(),
    val appsInRange: List<AppUsageSummary> = emptyList(),
    val topApps: List<AppUsageSummary> = emptyList(),
    val validationRows: List<ValidationComparisonRow> = emptyList(),
    val feasibilityStatus: FeasibilityStatus? = null
) {
    val totalBytes: Long get() = rxBytes + txBytes

    /** True when the user picked an arbitrary calendar range. */
    val isCustomRange: Boolean get() = timeRange is TimeRangeFilter.Custom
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
    private val granularity = MutableStateFlow(BucketGranularity.AUTO)
    private val chartGrouping = MutableStateFlow(ChartGrouping.BY_TIME)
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

    private val chartFlow = combine(filterAndRange, granularity) { (filter, range), gran ->
        Triple(filter, range, gran)
    }.flatMapLatest { (filter, range, gran) ->
        appUsageRepository.observeUsageTimeSeries(filter, range, appId = null, granularity = gran)
    }

    private val networkSlicesFlow = filterAndRange.flatMapLatest { (f, r) ->
        appUsageRepository.observeNetworkUsageSlices(f, r)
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

    private val partB = combine(
        chartFlow,
        networkSlicesFlow,
        appsFlow,
        chartGrouping,
        granularity
    ) { chart, slices, apps, grouping, gran ->
        PartB(chart, slices, apps, grouping, gran)
    }

    val uiState: StateFlow<StatisticsUiState> = combine(
        partA,
        partB,
        validationRows,
        feasibility
    ) { a, b, valRows, feas ->
        StatisticsUiState(
            selectedFilter = a.filter,
            timeRange = a.range,
            networks = a.networks,
            rxBytes = a.totals.first,
            txBytes = a.totals.second,
            wifiBytes = a.wifi.first + a.wifi.second,
            mobileBytes = a.mobile.first + a.mobile.second,
            chartPoints = b.chart,
            chartGrouping = b.grouping,
            granularity = b.granularity,
            resolvedGranularity = UsageBucketing.resolveGranularity(a.range, b.granularity),
            networkSlices = b.networkSlices,
            appsInRange = b.apps,
            topApps = b.apps.take(10),
            validationRows = valRows,
            feasibilityStatus = feas
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), StatisticsUiState())

    fun selectFilter(filter: NetworkFilter) {
        viewModelScope.launchSafely { preferencesRepository.setSelectedNetworkFilter(filter) }
    }

    fun selectTimeRange(range: TimeRangeFilter) {
        timeRange.value = range
        refreshValidationAndDiagnostics()
    }

    fun selectChartGrouping(grouping: ChartGrouping) {
        chartGrouping.value = grouping
    }

    fun selectGranularity(granularity: BucketGranularity) {
        this.granularity.value = granularity
    }

    fun refreshValidationAndDiagnostics() {
        viewModelScope.launchSafely {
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

    private data class PartB(
        val chart: List<TimeSeriesUsagePoint>,
        val networkSlices: List<NetworkUsageSlice>,
        val apps: List<AppUsageSummary>,
        val grouping: ChartGrouping,
        val granularity: BucketGranularity
    )
}
