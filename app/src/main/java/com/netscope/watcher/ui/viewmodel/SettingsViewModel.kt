package com.netscope.watcher.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.BuildConfig
import com.netscope.watcher.data.backup.RestoreRecoveryRequiredException
import com.netscope.watcher.data.repository.RepositoryMappers.toDomain
import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.data.telemetry.FeedbackCategory
import com.netscope.watcher.data.telemetry.TelemetryClient
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.DataLimit
import com.netscope.watcher.domain.model.DiagnosticEvent
import com.netscope.watcher.domain.model.FeasibilityStatus
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.BackupRepository
import com.netscope.watcher.domain.repository.DataLimitRepository
import com.netscope.watcher.domain.repository.DiagnosticRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.service.NetworkMonitorService
import com.netscope.watcher.worker.AppUpdateChecker
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.util.launchSafely
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val speedUnit: SpeedUnit = SpeedUnit.BYTES,
    val liveNotificationEnabled: Boolean = true,
    val pollingIntervalSeconds: Int = 30,
    val vpnFirewallEnabled: Boolean = false,
    val isFirewallTunnelActive: Boolean = false,
    val blockedCount: Int = 0,
    val telemetryOptIn: Boolean = false,
    val telemetryConfigured: Boolean = false,
    val limits: List<DataLimit> = emptyList(),
    val networks: List<NetworkRecord> = emptyList(),
    val apps: List<AppRecord> = emptyList(),
    val diagnostics: List<DiagnosticEvent> = emptyList(),
    val feasibilityStatus: FeasibilityStatus? = null
)

enum class BackupOperation { BACKING_UP, RESTORING }

sealed interface SettingsSideEffect {
    data class ShareFile(val file: File, val mimeType: String, val title: String) : SettingsSideEffect
    data class Message(val text: String) : SettingsSideEffect
    data class ConfirmRestore(val uri: Uri, val fileName: String) : SettingsSideEffect
    data object RestartRequiredAfterRestore : SettingsSideEffect
    data class RestoreRecoveryRequired(val message: String) : SettingsSideEffect
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val dataLimitRepository: DataLimitRepository,
    private val networkRepository: NetworkRepository,
    private val backupRepository: BackupRepository,
    private val diagnosticRepository: DiagnosticRepository,
    private val appDao: AppDao,
    private val appUpdateChecker: AppUpdateChecker,
    private val telemetryClient: TelemetryClient
) : ViewModel() {

    private val appsFlow = MutableStateFlow<List<AppRecord>>(emptyList())
    private val feasibilityFlow = MutableStateFlow<FeasibilityStatus?>(null)
    private val _sideEffects = MutableSharedFlow<SettingsSideEffect>()
    val sideEffects: SharedFlow<SettingsSideEffect> = _sideEffects.asSharedFlow()

    private val _backupOperation = MutableStateFlow<BackupOperation?>(null)
    val backupOperation: StateFlow<BackupOperation?> = _backupOperation.asStateFlow()

    private val _isSubmittingFeedback = MutableStateFlow(false)
    val isSubmittingFeedback: StateFlow<Boolean> = _isSubmittingFeedback.asStateFlow()

    init {
        refreshSystemInfo()
    }

    private data class PrefsSnapshot(
        val themeMode: ThemeMode,
        val speedUnit: SpeedUnit,
        val liveNotificationEnabled: Boolean,
        val pollingIntervalSeconds: Int
    )

    private val prefsPart = combine(
        preferencesRepository.themeMode,
        preferencesRepository.speedUnit,
        preferencesRepository.liveNotificationEnabled,
        preferencesRepository.pollingIntervalSeconds
    ) { theme, unit, notif, poll -> PrefsSnapshot(theme, unit, notif, poll) }

    private val firewallPart = combine(
        preferencesRepository.vpnFirewallEnabled,
        preferencesRepository.blockedAppPackages,
        NetScopeFirewallVpnService.isTunnelActive,
        preferencesRepository.telemetryOptIn
    ) { enabled, blocked, active, telemetryOptIn ->
        FirewallAndTelemetry(
            enabled = enabled,
            blockedCount = FirewallPackages.sanitizeBlockedSet(blocked, context.packageName).size,
            isActive = active,
            telemetryOptIn = telemetryOptIn
        )
    }

    private data class FirewallAndTelemetry(
        val enabled: Boolean,
        val blockedCount: Int,
        val isActive: Boolean,
        val telemetryOptIn: Boolean
    )

    private val prefsWithFirewall = combine(prefsPart, firewallPart) { prefs, fw -> prefs to fw }

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsWithFirewall,
        dataLimitRepository.observeAllLimits(),
        networkRepository.observeAllNetworks(),
        appsFlow,
        feasibilityFlow
    ) { (prefs, fw), limits, nets, apps, feas ->
        SettingsUiState(
            themeMode = prefs.themeMode,
            speedUnit = prefs.speedUnit,
            liveNotificationEnabled = prefs.liveNotificationEnabled,
            pollingIntervalSeconds = prefs.pollingIntervalSeconds,
            vpnFirewallEnabled = fw.enabled,
            isFirewallTunnelActive = fw.isActive,
            blockedCount = fw.blockedCount,
            telemetryOptIn = fw.telemetryOptIn,
            telemetryConfigured = telemetryClient.isConfigured,
            limits = limits,
            networks = nets,
            apps = apps,
            feasibilityStatus = feas
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), SettingsUiState())

    fun refreshSystemInfo() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            appsFlow.value = appDao.getAllApps().map { it.toDomain() }.sortedBy { it.applicationName.lowercase() }
            feasibilityFlow.value = diagnosticRepository.runFeasibilityProbe()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launchSafely { preferencesRepository.setThemeMode(mode) }
    }

    fun setSpeedUnit(unit: SpeedUnit) {
        viewModelScope.launchSafely { preferencesRepository.setSpeedUnit(unit) }
    }

    fun setLiveNotification(enabled: Boolean) {
        viewModelScope.launchSafely {
            preferencesRepository.setLiveNotificationEnabled(enabled)
            if (enabled) {
                if (PermissionHelper.inspect(context).notificationsGranted) {
                    runCatching { NetworkMonitorService.start(context) }
                } else {
                    _sideEffects.emit(SettingsSideEffect.Message("Grant Notifications permission to show the top speed bar."))
                }
            } else {
                runCatching { NetworkMonitorService.stop(context) }
            }
        }
    }

    fun setPollingInterval(seconds: Int) {
        viewModelScope.launchSafely { preferencesRepository.setPollingIntervalSeconds(seconds) }
    }

    fun setVpnFirewallEnabled(enabled: Boolean) {
        viewModelScope.launchSafely {
            preferencesRepository.setVpnFirewallEnabled(enabled)
            if (enabled) {
                NetScopeFirewallVpnService.sync(context)
            } else {
                NetScopeFirewallVpnService.stop(context)
            }
        }
    }

    fun clearBlockedApps() {
        viewModelScope.launchSafely {
            preferencesRepository.clearBlockedApps()
            NetScopeFirewallVpnService.sync(context)
            _sideEffects.emit(SettingsSideEffect.Message("Unblocked all apps"))
        }
    }

    fun setTelemetryOptIn(enabled: Boolean) {
        viewModelScope.launchSafely(Dispatchers.IO) {
            preferencesRepository.setTelemetryOptIn(enabled)
            if (enabled) {
                val sent = telemetryClient.sendPingIfEligible(force = true)
                val msg = when {
                    !telemetryClient.isConfigured -> "Preference saved (backend URL not configured in this build)."
                    sent -> "Thank you! Anonymous diagnostics enabled."
                    else -> "Enabled — will sync when online."
                }
                _sideEffects.emit(SettingsSideEffect.Message(msg))
            } else {
                _sideEffects.emit(SettingsSideEffect.Message("Anonymous diagnostics disabled."))
            }
        }
    }

    fun submitFeedback(
        message: String,
        category: FeedbackCategory,
        rating: Int?,
        includeDeviceInfo: Boolean,
        onDone: (Boolean) -> Unit
    ) {
        if (_isSubmittingFeedback.value) return
        _isSubmittingFeedback.value = true
        viewModelScope.launchSafely(Dispatchers.IO) {
            try {
                val result = telemetryClient.submitFeedback(
                    message = message,
                    category = category,
                    rating = rating,
                    includeDeviceInfo = includeDeviceInfo
                )
                if (result.isSuccess) {
                    _sideEffects.emit(SettingsSideEffect.Message("Feedback sent — thank you!"))
                    withContext(Dispatchers.Main) { onDone(true) }
                } else {
                    val err = result.exceptionOrNull()?.message ?: "Could not send feedback."
                    _sideEffects.emit(SettingsSideEffect.Message(err))
                    withContext(Dispatchers.Main) { onDone(false) }
                }
            } finally {
                _isSubmittingFeedback.value = false
            }
        }
    }

    fun checkForUpdatesNow() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            val installed = BuildConfig.VERSION_NAME.substringBefore("-debug")
            val result = appUpdateChecker.checkForUpdate(
                force = true,
                repostIfNotActive = true,
                installedVersion = installed
            )
            val message = when {
                result == null -> "Could not reach GitHub Releases. Check your internet connection."
                result.updateInfo == null -> "You're up to date (v$installed)."
                result.notificationsBlocked -> "Update v${result.updateInfo.versionName} available — enable Notifications to receive alerts."
                result.notificationPosted -> "Update v${result.updateInfo.versionName} found — alert sent to notification bar."
                else -> "Update v${result.updateInfo.versionName} is already available."
            }
            _sideEffects.emit(SettingsSideEffect.Message(message))
        }
    }

    fun saveLimit(
        networkId: Long?,
        appId: Long?,
        targetLabel: String,
        limitGb: Double,
        warningPct: Int,
        criticalPct: Int
    ) {
        if (limitGb <= 0.0) return
        viewModelScope.launchSafely(Dispatchers.IO) {
            val bytes = (limitGb * 1_073_741_824.0).toLong()
            dataLimitRepository.upsertLimit(
                DataLimit(
                    id = 0L,
                    networkId = networkId,
                    appId = appId,
                    targetLabel = targetLabel,
                    limitBytes = bytes,
                    warningPercentage = warningPct,
                    criticalPercentage = criticalPct,
                    enabled = true
                )
            )
            _sideEffects.emit(SettingsSideEffect.Message("Saved limit for $targetLabel"))
        }
    }

    fun toggleLimit(limitId: Long, enabled: Boolean) {
        viewModelScope.launchSafely { dataLimitRepository.toggleLimit(limitId, enabled) }
    }

    fun deleteLimit(limitId: Long) {
        viewModelScope.launchSafely { dataLimitRepository.deleteLimit(limitId) }
    }

    fun exportAppsCsv() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            val filter = preferencesRepository.selectedNetworkFilter.first()
            val file = File(context.cacheDir, "exports/netscope_apps_${System.currentTimeMillis()}.csv")
            backupRepository.exportAppsCsv(filter, TimeRangeFilter.Last30Days, file)
            _sideEffects.emit(SettingsSideEffect.ShareFile(file, "text/csv", "Export App Usage CSV"))
        }
    }

    fun exportNetworksCsv() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            val file = File(context.cacheDir, "exports/netscope_networks_${System.currentTimeMillis()}.csv")
            backupRepository.exportNetworksCsv(TimeRangeFilter.Last30Days, file)
            _sideEffects.emit(SettingsSideEffect.ShareFile(file, "text/csv", "Export Per-SSID Usage CSV"))
        }
    }

    fun exportSessionsCsv() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            val file = File(context.cacheDir, "exports/netscope_sessions_${System.currentTimeMillis()}.csv")
            backupRepository.exportHistoricalSessionsCsv(TimeRangeFilter.Last30Days, file)
            _sideEffects.emit(SettingsSideEffect.ShareFile(file, "text/csv", "Export Historical Report CSV"))
        }
    }

    fun createBackup() {
        viewModelScope.launchSafely(Dispatchers.IO) {
            _backupOperation.value = BackupOperation.BACKING_UP
            try {
                val file = File(context.cacheDir, "backups/netscope_backup_${System.currentTimeMillis()}.db")
                backupRepository.createDatabaseBackup(file)
                _sideEffects.emit(SettingsSideEffect.ShareFile(file, "application/octet-stream", "Save NetScope Backup"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _sideEffects.emit(SettingsSideEffect.Message("Backup failed: ${e.message ?: "unknown error"}"))
            } finally {
                _backupOperation.value = null
            }
        }
    }

    /**
     * Writes a fresh database backup into a document the user picked through the
     * system storage picker (internal storage, SD card, or any DocumentsProvider).
     */
    fun createBackupToUri(uri: Uri) {
        viewModelScope.launchSafely(Dispatchers.IO) {
            _backupOperation.value = BackupOperation.BACKING_UP
            var temp: File? = null
            try {
                temp = File(context.cacheDir, "backups/netscope_backup_${System.currentTimeMillis()}.db")
                backupRepository.createDatabaseBackup(temp)

                val output = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                    ?: context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open the selected destination")
                output.use { stream ->
                    temp.inputStream().use { input -> input.copyTo(stream) }
                }
                val savedBytes = temp.length()
                temp.delete()
                temp = null

                if (savedBytes <= 0L) throw IllegalStateException("Backup file was empty")
                val name = displayNameFor(uri)
                _sideEffects.emit(
                    SettingsSideEffect.Message("Backup saved to $name (${ByteFormatter.formatBytes(savedBytes)}). Keep this .db file safe.")
                )
            } catch (e: CancellationException) {
                temp?.delete()
                throw e
            } catch (e: Exception) {
                temp?.delete()
                _sideEffects.emit(SettingsSideEffect.Message("Backup failed: ${e.message ?: "unknown error"}"))
            } finally {
                _backupOperation.value = null
            }
        }
    }

    /** User picked a file; ask for confirmation before overwriting local data. */
    fun requestRestoreFromUri(uri: Uri) {
        val name = displayNameFor(uri)
        viewModelScope.launchSafely {
            _sideEffects.emit(SettingsSideEffect.ConfirmRestore(uri = uri, fileName = name))
        }
    }

    private fun displayNameFor(uri: Uri): String = runCatching {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()
        ?: uri.lastPathSegment
        ?: "NetScope backup"

    /**
     * Restore closes the Room singleton, so the process must restart afterwards
     * even if the ViewModel or Activity goes away mid-restore (for example on
     * rotation or when the user leaves the screen). The UI normally restarts
     * within a few seconds; this app-level fallback guarantees it still happens.
     */
    private fun scheduleRestartFallback(delayMillis: Long = 10_000L) {
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    context.startActivity(launchIntent)
                }
            }
            Process.killProcess(Process.myPid())
        }, delayMillis)
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launchSafely(Dispatchers.IO) {
            _backupOperation.value = BackupOperation.RESTORING
            val temp = File(context.cacheDir, "backups/restore_candidate.db")
            try {
                temp.parentFile?.mkdirs()
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not open the selected file")

                // Swapping the database closes the Room singleton, so from the
                // moment restore starts it must run to completion and arm the
                // restart fallback even if the ViewModel is cleared meanwhile.
                // NonCancellable also prevents withContext's prompt-cancellation
                // check from discarding the completed result on the way out.
                val res = withContext(NonCancellable) {
                    val result = backupRepository.restoreDatabaseBackup(temp)
                    runCatching { temp.delete() }
                    if (result.isSuccess || result.exceptionOrNull() is RestoreRecoveryRequiredException) {
                        // The database has been closed/swapped: make sure the app
                        // restarts even if this coroutine is cancelled right now.
                        scheduleRestartFallback()
                    }
                    result
                }
                if (res.isSuccess) {
                    _sideEffects.emit(SettingsSideEffect.RestartRequiredAfterRestore)
                } else {
                    val error = res.exceptionOrNull()
                    if (error is RestoreRecoveryRequiredException) {
                        _sideEffects.emit(
                            SettingsSideEffect.RestoreRecoveryRequired(
                                error.message ?: "Restore failed. Restart NetScope to continue."
                            )
                        )
                    } else {
                        _sideEffects.emit(
                            SettingsSideEffect.Message(
                                "Restore failed: ${error?.message ?: "invalid backup"}"
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                runCatching { temp.delete() }
                throw e
            } catch (e: Exception) {
                runCatching { temp.delete() }
                _sideEffects.emit(SettingsSideEffect.Message("Restore failed: ${e.message ?: "could not read file"}"))
            } finally {
                _backupOperation.value = null
            }
        }
    }
}
