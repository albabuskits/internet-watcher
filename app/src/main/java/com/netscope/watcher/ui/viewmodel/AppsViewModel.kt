package com.netscope.watcher.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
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

data class AppsUiState(
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val networks: List<NetworkRecord> = emptyList(),
    val timeRange: TimeRangeFilter = TimeRangeFilter.ThisMonth,
    val sortOrder: SortOrder = SortOrder.HIGHEST_USAGE,
    val searchQuery: String = "",
    val includeSystemApps: Boolean = true,
    val apps: List<AppUsageSummary> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val appUsageRepository: AppUsageRepository,
    networkRepository: NetworkRepository
) : ViewModel() {

    private val timeRange = MutableStateFlow<TimeRangeFilter>(TimeRangeFilter.ThisMonth)
    private val sortOrder = MutableStateFlow(SortOrder.HIGHEST_USAGE)
    private val searchQuery = MutableStateFlow("")
    private val includeSystemApps = MutableStateFlow(true)

    private val queryParams = combine(
        preferencesRepository.selectedNetworkFilter,
        timeRange,
        sortOrder,
        searchQuery
    ) { filter, range, sort, query ->
        QueryParams(filter, range, sort, query)
    }

    private val appsResultFlow = queryParams.flatMapLatest { p ->
        appUsageRepository.observeAppsUsage(p.filter, p.range, p.sort, p.query)
    }

    val uiState: StateFlow<AppsUiState> = combine(
        queryParams,
        includeSystemApps,
        networkRepository.observeAllNetworks(),
        appsResultFlow
    ) { params, showSystem, networks, apps ->
        val filtered = if (showSystem) apps else apps.filter { !it.app.isSystemApp }
        AppsUiState(
            selectedFilter = params.filter,
            networks = networks,
            timeRange = params.range,
            sortOrder = params.sort,
            searchQuery = params.query,
            includeSystemApps = showSystem,
            apps = filtered
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), AppsUiState())

    fun selectFilter(filter: NetworkFilter) {
        viewModelScope.launchSafely { preferencesRepository.setSelectedNetworkFilter(filter) }
    }

    fun selectTimeRange(range: TimeRangeFilter) {
        timeRange.value = range
    }

    fun selectSortOrder(order: SortOrder) {
        sortOrder.value = order
    }

    fun updateSearch(query: String) {
        searchQuery.value = query
    }

    fun toggleSystemApps() {
        includeSystemApps.value = !includeSystemApps.value
    }

    private data class QueryParams(
        val filter: NetworkFilter,
        val range: TimeRangeFilter,
        val sort: SortOrder,
        val query: String
    )
}
