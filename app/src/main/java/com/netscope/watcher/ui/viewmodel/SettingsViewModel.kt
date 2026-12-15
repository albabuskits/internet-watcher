package com.netscope.watcher.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.data.backup.RestoreRecoveryRequiredException
import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.DataLimit
import com.netscope.watcher.domain.model.DiagnosticEvent
import com.netscope.watcher.domain.model.FeasibilityStatus
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.BackupRepository
import com.netscope.watcher.domain.repository.DataLimitRepository
import com.netscope.watcher.domain.repository.DiagnosticRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.data.repository.RepositoryMappers.toDomain
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val liveNotificationEnabled: Boolean = true,
    val pollingIntervalSeconds: Int = 30,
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
    private val appDao: AppDao
) : ViewModel() {

    private val appsFlow = MutableStateFlow<List<AppRecord>>(emptyList())
    private val feasibilityFlow = MutableStateFlow<FeasibilityStatus?>(null)
    private val _sideEffects = MutableSharedFlow<SettingsSideEffect>()
    val sideEffects: SharedFlow<SettingsSideEffect> = _sideEffects.asSharedFlow()

    private val _backupOperation = MutableStateFlow<BackupOperation?>(null)
    val backupOperation: StateFlow<BackupOperation?> = _backupOperation.asStateFlow()

    init {
        refreshSystemInfo()
    }

    private val prefsPart = combine(
        preferencesRepository.themeMode,
        preferencesRepository.liveNotificationEnabled,
        preferencesRepository.pollingIntervalSeconds
    ) { t, n, p -> Triple(t, n, p) }

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsPart,
        dataLimitRepository.observeAllLimits(),
        networkRepository.observeAllNetworks(),
        appsFlow,
        feasibilityFlow
    ) { prefs, limits, nets, apps, feas ->
        SettingsUiState(
            themeMode = prefs.first,
            liveNotificationEnabled = prefs.second,
            pollingIntervalSeconds = prefs.third,
            limits = limits,
            networks = nets,
            apps = apps,
            feasibilityStatus = feas
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), SettingsUiState())

    fun refreshSystemInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            appsFlow.value = appDao.getAllApps().map { it.toDomain() }.sortedBy { it.applicationName.lowercase() }
            feasibilityFlow.value = diagnosticRepository.runFeasibilityProbe()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setLiveNotification(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setLiveNotificationEnabled(enabled) }
    }

    fun setPollingInterval(seconds: Int) {
        viewModelScope.launch { preferencesRepository.setPollingIntervalSeconds(seconds) }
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
        viewModelScope.launch(Dispatchers.IO) {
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
        viewModelScope.launch { dataLimitRepository.toggleLimit(limitId, enabled) }
    }

    fun deleteLimit(limitId: Long) {
        viewModelScope.launch { dataLimitRepository.deleteLimit(limitId) }
    }

    fun exportAppsCsv() {
        viewModelScope.launch(Dispatchers.IO) {
            val filter = preferencesRepository.selectedNetworkFilter.first()
            val file = File(context.cacheDir, "exports/netscope_apps_${System.currentTimeMillis()}.csv")
            backupRepository.exportAppsCsv(filter, TimeRangeFilter.Last30Days, file)
            _sideEffects.emit(SettingsSideEffect.ShareFile(file, "text/csv", "Export App Usage CSV"))
        }
    }

    fun exportNetworksCsv() {
        viewModelScope.launch(Dispatchers.IO) {
            val file = File(context.cacheDir, "exports/netscope_networks_${System.currentTimeMillis()}.csv")
            backupRepository.exportNetworksCsv(TimeRangeFilter.Last30Days, file)
            _sideEffects.emit(SettingsSideEffect.ShareFile(file, "text/csv", "Export Per-SSID Usage CSV"))
        }
    }

    fun exportSessionsCsv() {
        viewModelScope.launch(Dispatchers.IO) {
            val file = File(context.cacheDir, "exports/netscope_sessions_${System.currentTimeMillis()}.csv")
            backupRepository.exportHistoricalSessionsCsv(TimeRangeFilter.Last30Days, file)
            _sideEffects.emit(SettingsSideEffect.ShareFile(file, "text/csv", "Export Historical Report CSV"))
        }
    }

    fun createBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            _backupOperation.value = BackupOperation.BACKING_UP
            try {
                val file = File(context.cacheDir, "backups/netscope_backup_${System.currentTimeMillis()}.db")
                backupRepository.createDatabaseBackup(file)
                _sideEffects.emit(SettingsSideEffect.ShareFile(file, "application/octet-stream", "Save NetScope Backup"))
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
        viewModelScope.launch(Dispatchers.IO) {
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
        viewModelScope.launch {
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

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _backupOperation.value = BackupOperation.RESTORING
            val temp = File(context.cacheDir, "backups/restore_candidate.db")
            try {
                temp.parentFile?.mkdirs()
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not open the selected file")

                val res = backupRepository.restoreDatabaseBackup(temp)
                runCatching { temp.delete() }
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
            } catch (e: Exception) {
                runCatching { temp.delete() }
                _sideEffects.emit(SettingsSideEffect.Message("Restore failed: ${e.message ?: "could not read file"}"))
            } finally {
                _backupOperation.value = null
            }
        }
    }
}
