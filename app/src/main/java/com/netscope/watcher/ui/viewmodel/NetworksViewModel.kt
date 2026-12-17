package com.netscope.watcher.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.util.launchSafely
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import javax.inject.Inject

@HiltViewModel
class NetworksViewModel @Inject constructor(
    networkRepository: NetworkRepository
) : ViewModel() {
    val networks: StateFlow<List<NetworkRecord>> = networkRepository.observeAllNetworks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
}

data class NetworkDetailUiState(
    val network: NetworkRecord? = null,
    val timeRange: TimeRangeFilter = TimeRangeFilter.Last30Days,
    val sessions: List<NetworkSession> = emptyList(),
    val topApps: List<AppUsageSummary> = emptyList(),
    val dailyHistory: List<TimeSeriesUsagePoint> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NetworkDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val networkRepository: NetworkRepository,
    private val appUsageRepository: AppUsageRepository
) : ViewModel() {

    private val networkId: Long = savedStateHandle.get<Long>("networkId") ?: -1L
    private val timeRange = MutableStateFlow<TimeRangeFilter>(TimeRangeFilter.Last30Days)

    private val appsFlow = timeRange.flatMapLatest { range ->
        appUsageRepository.observeAppsUsage(
            networkFilter = NetworkFilter.SingleNetwork(networkId),
            timeRangeFilter = range,
            sortOrder = SortOrder.HIGHEST_USAGE,
            searchQuery = ""
        )
    }

    private val chartFlow = timeRange.flatMapLatest { range ->
        appUsageRepository.observeUsageTimeSeries(
            networkFilter = NetworkFilter.SingleNetwork(networkId),
            timeRangeFilter = range
        )
    }

    val uiState: StateFlow<NetworkDetailUiState> = combine(
        networkRepository.observeNetwork(networkId),
        timeRange,
        networkRepository.observeNetworkSessions(networkId),
        appsFlow,
        chartFlow
    ) { net, range, sessions, apps, chart ->
        NetworkDetailUiState(
            network = net,
            timeRange = range,
            sessions = sessions,
            topApps = apps,
            dailyHistory = chart
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NetworkDetailUiState())

    fun selectTimeRange(range: TimeRangeFilter) {
        timeRange.value = range
    }

    fun renameNetwork(newName: String) {
        viewModelScope.launchSafely {
            networkRepository.renameOrLabelNetwork(networkId, newName)
        }
    }
}
