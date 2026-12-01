package com.netscope.watcher.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MainShellState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val onboardingCompleted: Boolean? = null,
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val networks: List<NetworkRecord> = emptyList()
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    networkRepository: NetworkRepository,
    private val accountingEngine: AccountingEngine,
    private val networkProbe: ActiveNetworkProbe,
    private val liveMonitorCoordinator: LiveMonitorCoordinator
) : ViewModel() {

    val shellState: StateFlow<MainShellState> = combine(
        preferencesRepository.themeMode,
        preferencesRepository.onboardingCompleted,
        preferencesRepository.selectedNetworkFilter,
        networkRepository.observeAllNetworks()
    ) { theme, onboarded, filter, networks ->
        MainShellState(
            themeMode = theme,
            onboardingCompleted = onboarded,
            selectedFilter = filter,
            networks = networks
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), MainShellState())

    fun selectNetworkFilter(filter: NetworkFilter) {
        viewModelScope.launch {
            preferencesRepository.setSelectedNetworkFilter(filter)
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch(Dispatchers.IO) {
            preferencesRepository.setOnboardingCompleted(true)
            accountingEngine.syncInstalledApps()
            networkProbe.restartObserving()
            val net = networkProbe.refreshNow()
            accountingEngine.onNetworkChanged(net)
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = true)
        }
    }

    fun triggerSyncNow() {
        viewModelScope.launch(Dispatchers.IO) {
            accountingEngine.syncInstalledApps()
            networkProbe.restartObserving()
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = true)
        }
    }

    fun onAppResumed() {
        viewModelScope.launch(Dispatchers.IO) {
            networkProbe.restartObserving()
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
        }
    }
}
