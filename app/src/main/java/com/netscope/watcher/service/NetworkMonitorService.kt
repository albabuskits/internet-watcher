package com.netscope.watcher.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.notification.NetScopeNotificationManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class NetworkMonitorService : Service() {

    @Inject lateinit var accountingEngine: AccountingEngine
    @Inject lateinit var networkProbe: ActiveNetworkProbe
    @Inject lateinit var liveCoordinator: LiveMonitorCoordinator
    @Inject lateinit var notificationManager: NetScopeNotificationManager
    @Inject lateinit var preferencesRepository: PreferencesRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var transitionJob: Job? = null

    companion object {
        const val ACTION_START = "com.netscope.watcher.action.START_MONITOR"
        const val ACTION_STOP = "com.netscope.watcher.action.STOP_MONITOR"

        fun start(context: Context) {
            val intent = Intent(context, NetworkMonitorService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, NetworkMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val initialNotification = notificationManager.buildLiveMonitorNotification(
            networkName = networkProbe.activeNetwork.value?.displayName ?: "Monitoring...",
            downloadBps = 0L,
            uploadBps = 0L
        )
        startForegroundSafely(initialNotification)

        startMonitoringLoop()
        return START_STICKY
    }

    private fun startForegroundSafely(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasLoc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val preferredTypes = if (hasLoc) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            try {
                ServiceCompat.startForeground(
                    this,
                    NetScopeNotificationManager.LIVE_NOTIFICATION_ID,
                    notification,
                    preferredTypes
                )
            } catch (_: SecurityException) {
                // e.g. BOOT_COMPLETED start without ACCESS_BACKGROUND_LOCATION on Android 14/15: fall back cleanly
                ServiceCompat.startForeground(
                    this,
                    NetScopeNotificationManager.LIVE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasLoc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val types = if (hasLoc) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            try {
                ServiceCompat.startForeground(
                    this,
                    NetScopeNotificationManager.LIVE_NOTIFICATION_ID,
                    notification,
                    types
                )
            } catch (_: SecurityException) {
                startForeground(NetScopeNotificationManager.LIVE_NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NetScopeNotificationManager.LIVE_NOTIFICATION_ID, notification)
        }
    }

    private fun startMonitoringLoop() {
        if (monitorJob?.isActive == true) return
        networkProbe.restartObserving()
        liveCoordinator.setServiceRunning(true)

        transitionJob = serviceScope.launch {
            accountingEngine.syncInstalledApps()
            accountingEngine.pollNow()
            networkProbe.activeNetwork
                .distinctUntilChanged { old, new -> old?.stableIdentity == new?.stableIdentity }
                .collectLatest { descriptor ->
                    accountingEngine.onNetworkChanged(descriptor)
                    // Delayed flush check to reconcile trailing kernel stats after a rapid SSID handoff
                    delay(4_000L)
                    accountingEngine.pollNow()
                }
        }

        monitorJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                val pollSeconds = preferencesRepository.pollingIntervalSeconds.first()
                val isAccountingTick = (tickCount % pollSeconds == 0)
                if (isAccountingTick) {
                    accountingEngine.pollNow()
                }
                liveCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = isAccountingTick)

                val showNotification = preferencesRepository.liveNotificationEnabled.first()
                if (showNotification) {
                    val state = liveCoordinator.liveState.value
                    val netName = state.activeNetwork?.displayName ?: "Disconnected"
                    val notif = notificationManager.buildLiveMonitorNotification(
                        networkName = netName,
                        downloadBps = state.downloadBytesPerSec,
                        uploadBps = state.uploadBytesPerSec
                    )
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                    nm.notify(NetScopeNotificationManager.LIVE_NOTIFICATION_ID, notif)
                }

                tickCount++
                delay(1_000L)
            }
        }
    }

    override fun onDestroy() {
        liveCoordinator.setServiceRunning(false)
        monitorJob?.cancel()
        transitionJob?.cancel()
        networkProbe.stopObserving()
        serviceScope.cancel()
        super.onDestroy()
    }
}
