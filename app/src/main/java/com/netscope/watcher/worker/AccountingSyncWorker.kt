package com.netscope.watcher.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.netscope.watcher.data.telemetry.TelemetryClient
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.util.logError
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

@HiltWorker
class AccountingSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val accountingEngine: AccountingEngine,
    private val activeNetworkProbe: ActiveNetworkProbe,
    private val appUpdateChecker: AppUpdateChecker,
    private val telemetryClient: TelemetryClient
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            accountingEngine.syncInstalledApps()
            val current = activeNetworkProbe.refreshNow()
            accountingEngine.onNetworkChanged(current)
            accountingEngine.pollNow()
            runCatching { appUpdateChecker.checkForUpdate(force = false, repostIfNotActive = false) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    logError("Background update check skipped", error)
                }
            runCatching { telemetryClient.sendPingIfEligible(force = false) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    logError("Optional telemetry ping skipped", error)
                }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError("Accounting sync worker failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "netscope_periodic_accounting_sync"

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
