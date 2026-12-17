package com.netscope.watcher.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.domain.model.DiagnosticEvent
import com.netscope.watcher.domain.model.LiveTrafficState
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.service.NetworkMonitorService
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.util.launchSafely
import com.netscope.watcher.util.logError
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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
    val speedUnit: SpeedUnit = SpeedUnit.BYTES,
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
                try {
                    if (!liveMonitorCoordinator.liveState.value.isMonitoringServiceRunning) {
                        liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A transient failure (e.g. the database being swapped during
                    // a restore) must not kill this loop or crash the app.
                    logError("Live traffic sampling failed", e)
                }
                delay(1_000L)
            }
        }
    }

    val uiState: StateFlow<LiveTrafficUiState> = combine(
        liveMonitorCoordinator.liveState,
        preferencesRepository.liveNotificationEnabled,
        preferencesRepository.speedUnit,
        networkRepository.observeDiagnosticEvents(20)
    ) { live, notifEnabled, unit, events ->
        LiveTrafficUiState(
            live = live,
            persistentNotificationEnabled = notifEnabled,
            speedUnit = unit,
            diagnosticEvents = events
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LiveTrafficUiState())

    fun startForegroundMonitor() {
        viewModelScope.launchSafely {
            preferencesRepository.setLiveNotificationEnabled(true)
            runCatching { NetworkMonitorService.start(context) }
        }
    }

    fun stopForegroundMonitor() {
        runCatching { NetworkMonitorService.stop(context) }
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

    fun setSpeedUnit(unit: SpeedUnit) {
        viewModelScope.launchSafely {
            preferencesRepository.setSpeedUnit(unit)
        }
    }
}
