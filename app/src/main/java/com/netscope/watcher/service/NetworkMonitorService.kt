package com.netscope.watcher.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.reconciler.AccountingEngine
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.notification.NetScopeNotificationManager
import com.netscope.watcher.worker.AppUpdateChecker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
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
    @Inject lateinit var appUpdateChecker: AppUpdateChecker

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var transitionJob: Job? = null
    private var updateCheckJob: Job? = null

    companion object {
        const val ACTION_START = "com.netscope.watcher.action.START_MONITOR"
        const val ACTION_STOP = "com.netscope.watcher.action.STOP_MONITOR"
        const val ACTION_TOGGLE_SPEED_UNIT = "com.netscope.watcher.action.TOGGLE_SPEED_UNIT"
        private const val TAG = "NetScope"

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

        if (intent?.action == ACTION_TOGGLE_SPEED_UNIT && monitorJob?.isActive == true) {
            serviceScope.launch {
                runCatching {
                    val current = preferencesRepository.speedUnit.first()
                    val next = if (current == SpeedUnit.BYTES) SpeedUnit.BITS else SpeedUnit.BYTES
                    preferencesRepository.setSpeedUnit(next)
                    postLiveNotification(next)
                }.onFailure { Log.e(TAG, "Failed to toggle speed unit", it) }
            }
            return START_STICKY
        }

        val currentState = liveCoordinator.liveState.value
        val initialNetwork = currentState.activeNetwork ?: networkProbe.activeNetwork.value
        val initialNotification = runCatching {
            notificationManager.buildLiveMonitorNotification(
                networkName = initialNetwork?.displayName ?: "Monitoring...",
                downloadBps = currentState.downloadBytesPerSec,
                uploadBps = currentState.uploadBytesPerSec,
                speedUnit = SpeedUnit.BYTES,
                todayWifiBytes = currentState.todayWifiBytes,
                todayMobileBytes = currentState.todayMobileBytes,
                sessionBytes = currentState.activeNetworkSessionBytes,
                activeNetworkTodayBytes = currentState.activeNetworkTodayBytes,
                activeNetworkTotalBytes = currentState.activeNetworkTotalBytes,
                isConnected = initialNetwork != null
            )
        }.getOrElse { error ->
            Log.e(TAG, "Unable to build foreground notification", error)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!startForegroundSafely(initialNotification)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_TOGGLE_SPEED_UNIT) {
            serviceScope.launch {
                runCatching {
                    val current = preferencesRepository.speedUnit.first()
                    val next = if (current == SpeedUnit.BYTES) SpeedUnit.BITS else SpeedUnit.BYTES
                    preferencesRepository.setSpeedUnit(next)
                    postLiveNotification(next)
                }.onFailure { Log.e(TAG, "Failed to toggle speed unit", it) }
            }
        }

        startMonitoringLoop()
        return START_STICKY
    }

    private fun postLiveNotification(speedUnit: SpeedUnit) {
        val state = liveCoordinator.liveState.value
        val activeNet = state.activeNetwork
        val netName = activeNet?.displayName ?: "Disconnected"
        val notif = notificationManager.buildLiveMonitorNotification(
            networkName = netName,
            downloadBps = state.downloadBytesPerSec,
            uploadBps = state.uploadBytesPerSec,
            speedUnit = speedUnit,
            todayWifiBytes = state.todayWifiBytes,
            todayMobileBytes = state.todayMobileBytes,
            sessionBytes = state.activeNetworkSessionBytes,
            activeNetworkTodayBytes = state.activeNetworkTodayBytes,
            activeNetworkTotalBytes = state.activeNetworkTotalBytes,
            isConnected = activeNet != null
        )
        (getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager)
            ?.notify(NetScopeNotificationManager.LIVE_NOTIFICATION_ID, notif)
    }

    private fun startForegroundSafely(notification: android.app.Notification): Boolean {
        return try {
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
            true
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException (Android 12+) or a revoked
            // permission should stop the service quietly instead of crashing.
            Log.e(TAG, "Unable to start foreground monitoring", e)
            false
        }
    }

    private fun startMonitoringLoop() {
        if (monitorJob?.isActive == true) return
        networkProbe.restartObserving()
        liveCoordinator.setServiceRunning(true)

        transitionJob = serviceScope.launch {
            try {
                accountingEngine.syncInstalledApps()
                accountingEngine.pollNow()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Initial accounting sync failed", e)
            }
            networkProbe.activeNetwork
                .distinctUntilChanged { old, new -> old?.stableIdentity == new?.stableIdentity }
                .collectLatest { descriptor ->
                    try {
                        accountingEngine.onNetworkChanged(descriptor)
                        liveCoordinator.refreshActiveNetworkUsageNow()
                        if (preferencesRepository.liveNotificationEnabled.first()) {
                            postLiveNotification(preferencesRepository.speedUnit.first())
                        }
                        // Delayed flush check to reconcile trailing kernel stats after a rapid SSID handoff
                        delay(4_000L)
                        if (descriptor != null) {
                            accountingEngine.pollNow()
                        }
                        liveCoordinator.refreshActiveNetworkUsageNow()
                        if (preferencesRepository.liveNotificationEnabled.first()) {
                            postLiveNotification(preferencesRepository.speedUnit.first())
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Network transition sync failed", e)
                    }
                }
        }

        monitorJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                try {
                    val pollSeconds = preferencesRepository.pollingIntervalSeconds.first().coerceAtLeast(1)
                    val isAccountingTick = (tickCount % pollSeconds == 0)
                    if (isAccountingTick) {
                        accountingEngine.pollNow()
                    }
                    liveCoordinator.sampleSpeedAndRefreshState(includeAppRefresh = isAccountingTick)

                    val showNotification = preferencesRepository.liveNotificationEnabled.first()
                    if (!showNotification) {
                        ServiceCompat.stopForeground(this@NetworkMonitorService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        break
                    }
                    val speedUnit = preferencesRepository.speedUnit.first()
                    postLiveNotification(speedUnit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Live monitoring tick failed", e)
                }

                tickCount++
                delay(1_000L)
            }
        }

        // Periodic update check inside the live foreground service so Doze-deferred
        // WorkManager jobs never delay update notifications in the status bar.
        if (updateCheckJob?.isActive != true) {
            updateCheckJob = serviceScope.launch {
                while (isActive) {
                    try {
                        appUpdateChecker.checkForUpdate(force = false, repostIfNotActive = false)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Service update check skipped", e)
                    }
                    delay(AppUpdateChecker.UPDATE_CHECK_INTERVAL_MS)
                }
            }
        }
    }

    override fun onDestroy() {
        liveCoordinator.setServiceRunning(false)
        monitorJob?.cancel()
        transitionJob?.cancel()
        updateCheckJob?.cancel()
        runCatching { networkProbe.stopObserving() }
            .onFailure { Log.e(TAG, "Failed to stop network callbacks", it) }
        serviceScope.cancel()
        super.onDestroy()
    }
}
