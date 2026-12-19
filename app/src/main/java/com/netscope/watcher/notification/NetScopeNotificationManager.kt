package com.netscope.watcher.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.netscope.watcher.MainActivity
import com.netscope.watcher.R
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.engine.reconciler.AlertNotifier
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.service.NetworkMonitorService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetScopeNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val speedIconRenderer: StatusBarSpeedIconRenderer
) : AlertNotifier {

    companion object {
        const val CHANNEL_LIVE_MONITOR = "netscope_live_monitor"
        const val CHANNEL_DATA_ALERTS = "netscope_data_alerts"
        private const val LEGACY_CHANNEL_APP_UPDATES = "netscope_app_updates"
        const val CHANNEL_APP_UPDATES = "netscope_app_updates_v2"
        const val CHANNEL_FIREWALL = "netscope_firewall"
        const val LIVE_NOTIFICATION_ID = 1001
        const val FIREWALL_NOTIFICATION_ID = 1002
        const val UPDATE_NOTIFICATION_ID = 3001
        const val EXTRA_OPEN_UPDATE = "com.netscope.watcher.extra.OPEN_UPDATE"
    }

    private val systemManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        val liveChannel = NotificationChannel(
            CHANNEL_LIVE_MONITOR,
            context.getString(R.string.notification_channel_live_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_live_desc)
            setShowBadge(false)
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_DATA_ALERTS,
            context.getString(R.string.notification_channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_alerts_desc)
        }

        val updatesChannel = NotificationChannel(
            CHANNEL_APP_UPDATES,
            context.getString(R.string.notification_channel_updates_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_updates_desc)
            enableVibration(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val firewallChannel = NotificationChannel(
            CHANNEL_FIREWALL,
            context.getString(R.string.notification_channel_firewall_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_firewall_desc)
            setShowBadge(false)
        }

        runCatching { systemManager.deleteNotificationChannel(LEGACY_CHANNEL_APP_UPDATES) }
        systemManager.createNotificationChannel(liveChannel)
        systemManager.createNotificationChannel(alertsChannel)
        systemManager.createNotificationChannel(updatesChannel)
        systemManager.createNotificationChannel(firewallChannel)
    }

    fun buildLiveMonitorNotification(
        networkName: String,
        downloadBps: Long,
        uploadBps: Long,
        speedUnit: SpeedUnit = SpeedUnit.BYTES,
        todayWifiBytes: Long = 0L,
        todayMobileBytes: Long = 0L,
        sessionBytes: Long = 0L,
        activeNetworkTodayBytes: Long = 0L,
        activeNetworkTotalBytes: Long = 0L,
        isConnected: Boolean = true
    ): Notification {
        ensureChannels()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleUnitIntent = Intent(context, NetworkMonitorService::class.java).apply {
            action = NetworkMonitorService.ACTION_TOGGLE_SPEED_UNIT
        }
        val toggleUnitPendingIntent = PendingIntent.getService(
            context,
            1,
            toggleUnitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dl = ByteFormatter.formatSpeed(downloadBps, speedUnit)
        val ul = ByteFormatter.formatSpeed(uploadBps, speedUnit)
        val wifiToday = ByteFormatter.formatBytes(todayWifiBytes)
        val mobileToday = ByteFormatter.formatBytes(todayMobileBytes)
        val sessionFmt = ByteFormatter.formatBytes(sessionBytes)
        val activeTodayFmt = ByteFormatter.formatBytes(activeNetworkTodayBytes)
        val activeTotalFmt = ByteFormatter.formatBytes(activeNetworkTotalBytes)

        val compactNetworkLabel = if (networkName.length > 16) {
            networkName.take(15) + "…"
        } else {
            networkName
        }

        val compactText = if (isConnected) {
            "↓ $dl  ↑ $ul  •  $compactNetworkLabel: $activeTodayFmt"
        } else {
            "↓ $dl  ↑ $ul  •  Wi-Fi $wifiToday | Mob $mobileToday"
        }
        val expandedText = buildString {
            appendLine("Speed (${speedUnit.shortLabel}): ↓ $dl   ↑ $ul")
            if (isConnected) {
                appendLine("$networkName — Today: $activeTodayFmt   •   All-time: $activeTotalFmt")
                appendLine("Session: $sessionFmt")
            } else {
                appendLine("No active network")
            }
            append("All Today — Wi-Fi: $wifiToday   •   Mobile: $mobileToday")
        }
        val toggleLabel = if (speedUnit == SpeedUnit.BYTES) "Switch to Bits/s" else "Switch to Bytes/s"

        val totalBps = (downloadBps + uploadBps).coerceAtLeast(0L)
        val statusIcon = speedIconRenderer.render(totalBps, speedUnit)

        return NotificationCompat.Builder(context, CHANNEL_LIVE_MONITOR)
            .setSmallIcon(statusIcon)
            .setContentTitle("NetScope • $networkName")
            .setContentText(compactText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .addAction(0, toggleLabel, toggleUnitPendingIntent)
            .build()
    }

    override fun notifyDataLimit(
        limitId: Long,
        targetLabel: String,
        alertLevel: String,
        usedBytes: Long,
        limitBytes: Long
    ) {
        ensureChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val usedFmt = ByteFormatter.formatBytes(usedBytes)
        val limitFmt = ByteFormatter.formatBytes(limitBytes)
        val title = when (alertLevel) {
            "EXCEEDED" -> "Data Limit Exceeded: $targetLabel"
            "CRITICAL" -> "Critical Data Warning (95%+): $targetLabel"
            else -> "Data Usage Warning: $targetLabel"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_DATA_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText("Consumed $usedFmt of $limitFmt limit")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(2000 + limitId.toInt(), notification)
    }

    fun canPostUpdateNotification(): Boolean {
        ensureChannels()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        val channel = systemManager.getNotificationChannel(CHANNEL_APP_UPDATES)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun isUpdateNotificationActive(): Boolean = runCatching {
        systemManager.activeNotifications.any { it.id == UPDATE_NOTIFICATION_ID }
    }.getOrDefault(false)

    fun notifyUpdateAvailable(
        versionName: String,
        apkSizeBytes: Long? = null,
        notes: String = ""
    ): Boolean {
        if (!canPostUpdateNotification()) return false

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sizeSuffix = apkSizeBytes?.takeIf { it > 0L }
            ?.let { " (${ByteFormatter.formatBytes(it)})" }
            .orEmpty()
        val summary = "New version ready$sizeSuffix. Tap to view & install."
        val expanded = if (notes.isNotBlank()) "$summary\n\n$notes" else summary

        val notification = NotificationCompat.Builder(context, CHANNEL_APP_UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("NetScope v$versionName available")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(0, "Update now", pendingIntent)
            .build()

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                false
            } else {
                NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, notification)
                true
            }
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun buildFirewallNotification(blockedCount: Int): Notification {
        ensureChannels()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            FIREWALL_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, NetScopeFirewallVpnService::class.java).apply {
            action = NetScopeFirewallVpnService.ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            FIREWALL_NOTIFICATION_ID + 1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val label = if (blockedCount == 1) "1 app blocked" else "$blockedCount apps blocked"
        return NotificationCompat.Builder(context, CHANNEL_FIREWALL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("NetScope Firewall • Active")
            .setContentText("$label from internet (local VPN)")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Turn Off", stopPendingIntent)
            .build()
    }

    fun cancelUpdateNotification() {
        NotificationManagerCompat.from(context).cancel(UPDATE_NOTIFICATION_ID)
    }
}
