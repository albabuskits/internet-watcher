package com.netscope.watcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.service.NetworkMonitorService
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.util.logError
import com.netscope.watcher.worker.AccountingSyncWorker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != ACTION_QUICKBOOT_POWERON
        ) {
            return
        }

        runCatching { AccountingSyncWorker.enqueuePeriodic(context) }
            .onFailure { logError("Unable to schedule periodic sync after $action", it) }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val onboardingDone = preferencesRepository.onboardingCompleted.first()
                if (!onboardingDone) return@launch

                val liveNotificationEnabled = preferencesRepository.liveNotificationEnabled.first()
                if (liveNotificationEnabled && PermissionHelper.inspect(appContext).notificationsGranted) {
                    runCatching { NetworkMonitorService.start(appContext) }
                        .onFailure { logError("Unable to start live monitor service after $action", it) }
                }

                val firewallEnabled = preferencesRepository.vpnFirewallEnabled.first()
                if (firewallEnabled && NetScopeFirewallVpnService.isPermissionGranted(appContext)) {
                    runCatching { NetScopeFirewallVpnService.sync(appContext) }
                        .onFailure { logError("Unable to restore firewall VPN after $action", it) }
                }
            } catch (e: Exception) {
                logError("BootCompletedReceiver failed handling $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
