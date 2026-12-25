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
import com.netscope.watcher.worker.AppUpdateChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
    val updateSavedOnDevice: Boolean = false,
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
    private val notificationManager: NetScopeNotificationManager,
    private val appUpdateChecker: AppUpdateChecker
) : ViewModel() {

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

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
        if (isCheckingUpdates) return
        isCheckingUpdates = true
        viewModelScope.launchSafely {
            try {
                val saved = findSavedUpdateInfo()
                if (saved != null && saved.versionName != dismissedVersion) {
                    val currentAvailable = _updateState.value.available
                    if (currentAvailable == null ||
                        VersionComparator.compare(saved.versionName, currentAvailable.versionName) >= 0
                    ) {
                        cachedLatestUpdate = saved
                        _updateState.update {
                            it.copy(
                                available = saved,
                                updateSavedOnDevice = true,
                                error = null
                            )
                        }
                    }
                }
                val result = appUpdateChecker.checkForUpdate(
                    force = force,
                    repostIfNotActive = true,
                    installedVersion = currentVersionName()
                )
                val latest = result?.updateInfo
                if (latest != null) {
                    cachedLatestUpdate = latest
                    val savedForLatest = runCatching {
                        updateRepository.findDownloadedApk(latest.versionName, latest.apkSizeBytes)
                    }.getOrNull() != null
                    if (latest.versionName != dismissedVersion) {
                        _updateState.update {
                            it.copy(
                                available = latest,
                                updateSavedOnDevice = savedForLatest,
                                error = null
                            )
                        }
                    } else if (savedForLatest) {
                        _updateState.update { it.copy(updateSavedOnDevice = true) }
                    }
                } else if (saved != null) {
                    // Offline/throttled release check: still offer a saved newer APK.
                    cachedLatestUpdate = saved
                    if (saved.versionName != dismissedVersion) {
                        _updateState.update {
                            it.copy(
                                available = saved,
                                updateSavedOnDevice = true,
                                error = null
                            )
                        }
                    }
                }
            } finally {
                isCheckingUpdates = false
            }
        }
    }

    private suspend fun findSavedUpdateInfo(): UpdateInfo? {
        val saved = runCatching { updateRepository.findLatestDownloadedApk() }.getOrNull() ?: return null
        if (!VersionComparator.isNewer(saved.versionName, currentVersionName())) return null
        return cachedLatestUpdate?.takeIf { it.versionName == saved.versionName }
            ?: UpdateInfo(
                versionName = saved.versionName,
                downloadUrl = "",
                releaseUrl = "",
                notes = "",
                apkSizeBytes = saved.sizeBytes
            )
    }

    fun openUpdateFromNotification() {
        dismissedVersion = null
        val cached = cachedLatestUpdate
        if (cached != null && VersionComparator.isNewer(cached.versionName, currentVersionName())) {
            viewModelScope.launchSafely {
                val saved = runCatching {
                    updateRepository.findDownloadedApk(cached.versionName, cached.apkSizeBytes)
                }.getOrNull() != null
                _updateState.update {
                    it.copy(available = cached, updateSavedOnDevice = saved, error = null)
                }
            }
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
                // Reuse an already-downloaded APK instead of fetching it again.
                val existing = runCatching {
                    updateRepository.findDownloadedApk(info.versionName, info.apkSizeBytes)
                }.getOrNull()
                if (existing != null) {
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = null,
                            downloadedApk = existing,
                            updateSavedOnDevice = true
                        )
                    }
                    return@launchSafely
                }
                val apk = updateRepository.downloadApk(info) { progress ->
                    _updateState.update { it.copy(downloadProgress = progress) }
                }
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        downloadedApk = apk,
                        updateSavedOnDevice = true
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

    /** Clears the install trigger after the installer launched; the APK stays saved for later. */
    fun consumeDownloadedUpdate() {
        notificationManager.cancelUpdateNotification()
        _updateState.update { it.copy(downloadedApk = null, updateSavedOnDevice = true) }
    }

    private fun currentVersionName(): String = BuildConfig.VERSION_NAME.substringBefore("-debug")
}
