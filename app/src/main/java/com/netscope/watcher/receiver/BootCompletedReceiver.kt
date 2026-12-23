package com.netscope.watcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.netscope.watcher.data.preferences.PreferencesManager
import com.netscope.watcher.service.NetworkMonitorService
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.util.logError
import com.netscope.watcher.worker.AccountingSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching { AccountingSyncWorker.enqueuePeriodic(context) }
                .onFailure { logError("Unable to schedule periodic sync after $action", it) }

            val pendingResult = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                try {
                    val prefs = PreferencesManager(appContext)
                    val onboardingCompleted = prefs.onboardingCompleted.first()
                    val liveEnabled = prefs.liveNotificationEnabled.first()
                    val notificationsGranted = PermissionHelper.inspect(appContext).notificationsGranted
                    if (onboardingCompleted && liveEnabled && notificationsGranted) {
                        NetworkMonitorService.start(appContext)
                    }
                } catch (e: Exception) {
                    logError("Unable to restore live monitor after $action", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
