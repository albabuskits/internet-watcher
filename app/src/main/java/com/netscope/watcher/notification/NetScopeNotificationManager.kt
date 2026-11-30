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
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.engine.reconciler.AlertNotifier
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetScopeNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) : AlertNotifier {

    companion object {
        const val CHANNEL_LIVE_MONITOR = "netscope_live_monitor"
        const val CHANNEL_DATA_ALERTS = "netscope_data_alerts"
        const val LIVE_NOTIFICATION_ID = 1001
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

        systemManager.createNotificationChannel(liveChannel)
        systemManager.createNotificationChannel(alertsChannel)
    }

    fun buildLiveMonitorNotification(
        networkName: String,
        downloadBps: Long,
        uploadBps: Long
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

        val dl = ByteFormatter.formatSpeed(downloadBps)
        val ul = ByteFormatter.formatSpeed(uploadBps)

        return NotificationCompat.Builder(context, CHANNEL_LIVE_MONITOR)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("NetScope • $networkName")
            .setContentText("↓ $dl   ↑ $ul")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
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
}
