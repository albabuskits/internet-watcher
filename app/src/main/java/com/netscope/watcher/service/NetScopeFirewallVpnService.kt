package com.netscope.watcher.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.notification.NetScopeNotificationManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.io.IOException
import javax.inject.Inject

/**
 * Local on-device blackhole VpnService that disconnects ONLY user-selected apps
 * from the internet via [VpnService.Builder.addAllowedApplication].
 *
 * Unblocked apps bypass the VPN completely at native speed with zero overhead.
 * No traffic leaves the device through any remote server.
 */
@AndroidEntryPoint
class NetScopeFirewallVpnService : VpnService() {

    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var notificationManager: NetScopeNotificationManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunnelMutex = Mutex()
    private var vpnInterface: ParcelFileDescriptor? = null
    private var drainJob: Job? = null

    companion object {
        const val ACTION_SYNC = "com.netscope.watcher.action.FIREWALL_SYNC"
        const val ACTION_STOP = "com.netscope.watcher.action.FIREWALL_STOP"
        private const val TAG = "NetScopeFirewall"
        private const val DRAIN_BUFFER_BYTES = 32 * 1024

        private val _isTunnelActive = MutableStateFlow(false)
        val isTunnelActive: StateFlow<Boolean> = _isTunnelActive.asStateFlow()

        private val _activeBlockedCount = MutableStateFlow(0)
        val activeBlockedCount: StateFlow<Int> = _activeBlockedCount.asStateFlow()

        fun isPermissionGranted(context: Context): Boolean =
            prepare(context) == null

        fun sync(context: Context) {
            if (!isPermissionGranted(context)) return
            val intent = Intent(context, NetScopeFirewallVpnService::class.java).apply {
                action = ACTION_SYNC
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                Log.e(TAG, "Unable to start firewall VPN service", it)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, NetScopeFirewallVpnService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.startService(intent)
            }.onFailure {
                // Service may not be running; safe to ignore.
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            serviceScope.launch {
                runCatching { preferencesRepository.setVpnFirewallEnabled(false) }
                tearDownAndStop()
            }
            return START_NOT_STICKY
        }

        // Immediately promote to foreground to satisfy Android 8-15 foreground service rules.
        if (!startForegroundSafely(0)) {
            stopSelf()
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                rebuildTunnel()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to configure firewall tunnel", e)
                tearDownAndStop()
            }
        }
        return START_STICKY
    }

    private suspend fun rebuildTunnel() = tunnelMutex.withLock {
        val enabled = preferencesRepository.vpnFirewallEnabled.first()
        val blocked = FirewallPackages.sanitizeBlockedSet(
            blockedPackages = preferencesRepository.blockedAppPackages.first(),
            selfPackageName = packageName
        )

        if (!enabled || blocked.isEmpty() || !isPermissionGranted(this)) {
            closeTunnelLocked()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return@withLock
        }

        val builder = Builder()
            .setSession("NetScope Firewall")
            .setMtu(1500)
            .addAddress("10.111.222.1", 32)
            .addRoute("0.0.0.0", 0)
            .setBlocking(true)

        // Also sink IPv6 traffic for blocked apps when supported by the kernel.
        runCatching {
            builder.addAddress("fd00:1:fd00:1::1", 128)
            builder.addRoute("::", 0)
        }

        var appliedCount = 0
        for (pkg in blocked) {
            try {
                builder.addAllowedApplication(pkg)
                appliedCount++
            } catch (_: PackageManager.NameNotFoundException) {
                // App was uninstalled; skip safely without failing other rules.
            } catch (e: Exception) {
                Log.w(TAG, "Skipping package $pkg in firewall tunnel", e)
            }
        }

        if (appliedCount == 0) {
            closeTunnelLocked()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return@withLock
        }

        val newInterface = builder.establish()
        if (newInterface == null) {
            Log.w(TAG, "VpnService.Builder.establish() returned null")
            closeTunnelLocked()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return@withLock
        }

        // Swap out the previous TUN interface without flickering tunnel state.
        val oldJob = drainJob
        val oldInterface = vpnInterface
        vpnInterface = newInterface
        _isTunnelActive.value = true
        _activeBlockedCount.value = appliedCount
        startForegroundSafely(appliedCount)

        drainJob = serviceScope.launch {
            drainPackets(newInterface)
        }
        oldJob?.cancel()
        if (oldInterface != null && oldInterface !== newInterface) {
            runCatching { oldInterface.close() }
        }
    }

    private fun drainPackets(pfd: ParcelFileDescriptor) {
        val buffer = ByteArray(DRAIN_BUFFER_BYTES)
        try {
            FileInputStream(pfd.fileDescriptor).use { input ->
                while (serviceScope.isActive && vpnInterface === pfd) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    // Intentionally discarded: packets from blocked apps never leave the device.
                }
            }
        } catch (_: IOException) {
            // Normal when the TUN interface is closed during rebuild/stop.
        } catch (e: Exception) {
            Log.d(TAG, "Firewall drain loop stopped", e)
        }
    }

    private suspend fun tearDownAndStop() {
        tunnelMutex.withLock {
            closeTunnelLocked()
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeTunnelLocked() {
        drainJob?.cancel()
        drainJob = null
        val old = vpnInterface
        vpnInterface = null
        if (old != null) {
            runCatching { old.close() }
        }
        _isTunnelActive.value = false
        _activeBlockedCount.value = 0
    }

    private fun startForegroundSafely(blockedCount: Int): Boolean {
        return try {
            val notification = notificationManager.buildFirewallNotification(blockedCount)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NetScopeNotificationManager.FIREWALL_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NetScopeNotificationManager.FIREWALL_NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Unable to promote firewall service to foreground", e)
            false
        }
    }

    override fun onRevoke() {
        // User revoked VPN consent or started another VPN in Android Settings.
        serviceScope.launch {
            runCatching { preferencesRepository.setVpnFirewallEnabled(false) }
            tearDownAndStop()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        drainJob?.cancel()
        drainJob = null
        val old = vpnInterface
        vpnInterface = null
        if (old != null) {
            runCatching { old.close() }
        }
        _isTunnelActive.value = false
        _activeBlockedCount.value = 0
        serviceScope.cancel()
        super.onDestroy()
    }
}
