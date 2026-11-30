package com.netscope.watcher.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.DiagnosticEvent
import com.netscope.watcher.domain.model.LiveTrafficState
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.service.NetworkMonitorService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveTrafficUiState(
    val live: LiveTrafficState = LiveTrafficState(),
    val persistentNotificationEnabled: Boolean = true,
    val diagnosticEvents: List<DiagnosticEvent> = emptyList()
)

@HiltViewModel
class LiveTrafficViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val liveMonitorCoordinator: LiveMonitorCoordinator,
    private val preferencesRepository: PreferencesRepository,
    networkRepository: NetworkRepository
) : ViewModel() {

    init {
        // Sample live speed locally while screen is open even if background foreground service is paused
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                if (!liveMonitorCoordinator.liveState.value.isMonitoringServiceRunning) {
                    liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
                }
                delay(1_000L)
            }
        }
    }

    val uiState: StateFlow<LiveTrafficUiState> = combine(
        liveMonitorCoordinator.liveState,
        preferencesRepository.liveNotificationEnabled,
        networkRepository.observeDiagnosticEvents(20)
    ) { live, notifEnabled, events ->
        LiveTrafficUiState(
            live = live,
            persistentNotificationEnabled = notifEnabled,
            diagnosticEvents = events
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LiveTrafficUiState())

    fun startForegroundMonitor() {
        NetworkMonitorService.start(context)
    }

    fun stopForegroundMonitor() {
        NetworkMonitorService.stop(context)
    }

    fun setNotificationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setLiveNotificationEnabled(enabled)
        }
    }
}
