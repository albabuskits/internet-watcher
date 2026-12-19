package com.netscope.watcher.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.BuildConfig
import com.netscope.watcher.domain.model.DownloadProgress
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.model.UpdateInfo
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.repository.UpdateRepository
import com.netscope.watcher.domain.util.VersionComparator
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.notification.NetScopeNotificationManager
import com.netscope.watcher.util.launchSafely
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class MainShellState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val onboardingCompleted: Boolean? = null,
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val networks: List<NetworkRecord> = emptyList(),
    val liveNotificationEnabled: Boolean = true,
    val vpnFirewallEnabled: Boolean = false
)

data class UpdateUiState(
    val available: UpdateInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: DownloadProgress? = null,
    val downloadedApk: File? = null,
    val error: String? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    networkRepository: NetworkRepository,
    private val accountingEngine: AccountingEngine,
    private val networkProbe: ActiveNetworkProbe,
    private val liveMonitorCoordinator: LiveMonitorCoordinator,
    private val updateRepository: UpdateRepository,
    private val notificationManager: NetScopeNotificationManager
) : ViewModel() {

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private var lastUpdateCheckMillis = 0L
    private var isCheckingUpdates = false
    private var dismissedVersion: String? = null
    private var cachedLatestUpdate: UpdateInfo? = null

    init {
        checkForUpdates()
    }

    private val flagsFlow = combine(
        preferencesRepository.liveNotificationEnabled,
        preferencesRepository.vpnFirewallEnabled
    ) { liveNotif, vpnEnabled -> liveNotif to vpnEnabled }

    val shellState: StateFlow<MainShellState> = combine(
        preferencesRepository.themeMode,
        preferencesRepository.onboardingCompleted,
        preferencesRepository.selectedNetworkFilter,
        networkRepository.observeAllNetworks(),
        flagsFlow
    ) { theme, onboarded, filter, networks, (liveNotif, vpnEnabled) ->
        MainShellState(
            themeMode = theme,
            onboardingCompleted = onboarded,
            selectedFilter = filter,
            networks = networks,
            liveNotificationEnabled = liveNotif,
            vpnFirewallEnabled = vpnEnabled
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), MainShellState())

    fun selectNetworkFilter(filter: NetworkFilter) {
        viewModelScope.launchSafely {
            preferencesRepository.setSelectedNetworkFilter(filter)
        }
    }

    fun completeOnboarding() {
        viewModelScope.launchSafely(Dispatchers.IO) {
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
        viewModelScope.launchSafely(Dispatchers.IO) {
            accountingEngine.syncInstalledApps()
            networkProbe.restartObserving()
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = true)
        }
    }

    fun onAppResumed() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            networkProbe.restartObserving()
            accountingEngine.pollNow()
            liveMonitorCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
        }
        checkForUpdates()
    }

    /** Cheap GitHub Releases check, throttled so resumes do not hammer the API. */
    fun checkForUpdates(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastUpdateCheckMillis < UPDATE_CHECK_INTERVAL_MS) return
        if (isCheckingUpdates) return
        isCheckingUpdates = true
        viewModelScope.launchSafely {
            // Only successful lookups count towards the throttle, so an offline
            // launch retries as soon as the app is resumed with connectivity.
            val latest = try {
                updateRepository.fetchLatestRelease()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            isCheckingUpdates = false
            if (latest == null) return@launchSafely
            val checkedAt = System.currentTimeMillis()
            lastUpdateCheckMillis = checkedAt
            runCatching { preferencesRepository.setLastUpdateCheckMillis(checkedAt) }
            if (!VersionComparator.isNewer(latest.versionName, currentVersionName())) return@launchSafely

            cachedLatestUpdate = latest
            val lastNotified = runCatching { preferencesRepository.lastNotifiedUpdateVersion.first() }.getOrNull()
            if (lastNotified != latest.versionName) {
                notificationManager.notifyUpdateAvailable(
                    versionName = latest.versionName,
                    apkSizeBytes = latest.apkSizeBytes,
                    notes = latest.notes
                )
                runCatching { preferencesRepository.setLastNotifiedUpdateVersion(latest.versionName) }
            }

            if (latest.versionName == dismissedVersion) return@launchSafely
            _updateState.update { it.copy(available = latest, error = null) }
        }
    }

    fun openUpdateFromNotification() {
        dismissedVersion = null
        val cached = cachedLatestUpdate
        if (cached != null && VersionComparator.isNewer(cached.versionName, currentVersionName())) {
            _updateState.update { it.copy(available = cached, error = null) }
        } else {
            checkForUpdates(force = true)
        }
    }

    fun dismissUpdate() {
        dismissedVersion = _updateState.value.available?.versionName
        _updateState.update { it.copy(available = null, error = null, downloadProgress = null) }
    }

    fun downloadUpdate() {
        val info = _updateState.value.available ?: return
        if (_updateState.value.isDownloading) return
        _updateState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = DownloadProgress(0L, info.apkSizeBytes ?: -1L, 0L, null),
                error = null
            )
        }
        viewModelScope.launchSafely {
            try {
                val apk = updateRepository.downloadApk(info) { progress ->
                    _updateState.update { it.copy(downloadProgress = progress) }
                }
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        downloadedApk = apk
                    )
                }
            } catch (e: CancellationException) {
                _updateState.update { it.copy(isDownloading = false, downloadProgress = null) }
                throw e
            } catch (e: Exception) {
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        error = e.message ?: "Download failed"
                    )
                }
            }
        }
    }

    /** Clears the downloaded file once the system installer has been launched. */
    fun consumeDownloadedUpdate() {
        notificationManager.cancelUpdateNotification()
        _updateState.update { it.copy(downloadedApk = null) }
    }

    private fun currentVersionName(): String = BuildConfig.VERSION_NAME.substringBefore("-debug")

    private companion object {
        const val UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    }
}
