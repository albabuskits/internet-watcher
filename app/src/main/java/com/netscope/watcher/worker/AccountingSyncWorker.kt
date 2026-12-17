package com.netscope.watcher.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.netscope.watcher.BuildConfig
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.repository.UpdateRepository
import com.netscope.watcher.domain.util.VersionComparator
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.notification.NetScopeNotificationManager
import com.netscope.watcher.util.logError
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

@HiltWorker
class AccountingSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val accountingEngine: AccountingEngine,
    private val activeNetworkProbe: ActiveNetworkProbe,
    private val updateRepository: UpdateRepository,
    private val preferencesRepository: PreferencesRepository,
    private val notificationManager: NetScopeNotificationManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            accountingEngine.syncInstalledApps()
            val current = activeNetworkProbe.refreshNow()
            accountingEngine.onNetworkChanged(current)
            accountingEngine.pollNow()
            checkForAppUpdateInBackground()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError("Accounting sync worker failed", e)
            Result.retry()
        }
    }

    private suspend fun checkForAppUpdateInBackground() {
        runCatching {
            val now = System.currentTimeMillis()
            val lastCheck = preferencesRepository.lastUpdateCheckMillis.first()
            if (now - lastCheck < UPDATE_CHECK_INTERVAL_MS) return

            val latest = updateRepository.fetchLatestRelease() ?: return
            preferencesRepository.setLastUpdateCheckMillis(now)

            val installed = BuildConfig.VERSION_NAME.substringBefore("-debug")
            if (!VersionComparator.isNewer(latest.versionName, installed)) return

            val lastNotified = preferencesRepository.lastNotifiedUpdateVersion.first()
            if (lastNotified != latest.versionName) {
                notificationManager.notifyUpdateAvailable(
                    versionName = latest.versionName,
                    apkSizeBytes = latest.apkSizeBytes,
                    notes = latest.notes
                )
                preferencesRepository.setLastNotifiedUpdateVersion(latest.versionName)
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            logError("Background update check skipped", error)
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "netscope_periodic_accounting_sync"
        private const val UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

        fun enqueuePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<AccountingSyncWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
