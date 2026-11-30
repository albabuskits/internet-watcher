package com.netscope.watcher.engine.collector

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.Build
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidSystemStatsCollector @Inject constructor(
    @ApplicationContext private val context: Context
) : SystemStatsCollector {

    private val networkStatsManager: NetworkStatsManager? =
        context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager

    private val appOpsManager: AppOpsManager? =
        context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager

    override fun hasUsageStatsPermission(): Boolean {
        val manager = appOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            manager.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            manager.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    override fun queryUidSummary(
        transportKind: TransportKind,
        startMillis: Long,
        endMillis: Long
    ): StatsQueryResult {
        if (!hasUsageStatsPermission()) {
            return StatsQueryResult(
                transportKind = transportKind,
                startMillis = startMillis,
                endMillis = endMillis,
                countersByUid = emptyMap(),
                permissionGranted = false,
                errorMessage = "PACKAGE_USAGE_STATS permission not granted"
            )
        }

        val manager = networkStatsManager ?: return StatsQueryResult(
            transportKind = transportKind,
            startMillis = startMillis,
            endMillis = endMillis,
            countersByUid = emptyMap(),
            permissionGranted = true,
            errorMessage = "NetworkStatsManager unavailable"
        )

        @Suppress("DEPRECATION")
        val networkType = when (transportKind) {
            TransportKind.WIFI -> ConnectivityManager.TYPE_WIFI
            TransportKind.MOBILE -> ConnectivityManager.TYPE_MOBILE
        }

        val map = LinkedHashMap<Int, UidTrafficCounter>()
        var stats: NetworkStats? = null
        return try {
            // Pass subscriberId = null so Android aggregates across all Wi-Fi / Mobile interfaces
            // without triggering API 29+ READ_PRIVILEGED_PHONE_STATE restrictions.
            stats = manager.querySummary(networkType, null, startMillis, endMillis)
            if (stats != null) {
                val bucket = NetworkStats.Bucket()
                while (stats.hasNextBucket()) {
                    if (stats.getNextBucket(bucket)) {
                        val uid = bucket.uid
                        val rx = bucket.rxBytes.coerceAtLeast(0L)
                        val tx = bucket.txBytes.coerceAtLeast(0L)
                        val existing = map[uid]
                        map[uid] = if (existing == null) {
                            UidTrafficCounter(uid = uid, rxBytes = rx, txBytes = tx)
                        } else {
                            UidTrafficCounter(
                                uid = uid,
                                rxBytes = existing.rxBytes + rx,
                                txBytes = existing.txBytes + tx
                            )
                        }
                    }
                }
            }
            StatsQueryResult(
                transportKind = transportKind,
                startMillis = startMillis,
                endMillis = endMillis,
                countersByUid = map,
                permissionGranted = true
            )
        } catch (se: SecurityException) {
            StatsQueryResult(
                transportKind = transportKind,
                startMillis = startMillis,
                endMillis = endMillis,
                countersByUid = emptyMap(),
                permissionGranted = false,
                errorMessage = se.message ?: "SecurityException querying NetworkStatsManager"
            )
        } catch (e: Exception) {
            StatsQueryResult(
                transportKind = transportKind,
                startMillis = startMillis,
                endMillis = endMillis,
                countersByUid = emptyMap(),
                permissionGranted = true,
                errorMessage = e.message ?: e::class.java.simpleName
            )
        } finally {
            try {
                stats?.close()
            } catch (_: Exception) {
            }
        }
    }

    override fun queryDeviceSummaryTotal(
        transportKind: TransportKind,
        startMillis: Long,
        endMillis: Long
    ): Pair<Long, Long>? {
        if (!hasUsageStatsPermission()) return null
        val manager = networkStatsManager ?: return null
        @Suppress("DEPRECATION")
        val networkType = when (transportKind) {
            TransportKind.WIFI -> ConnectivityManager.TYPE_WIFI
            TransportKind.MOBILE -> ConnectivityManager.TYPE_MOBILE
        }
        return try {
            val bucket = manager.querySummaryForDevice(networkType, null, startMillis, endMillis)
            if (bucket != null) {
                bucket.rxBytes.coerceAtLeast(0L) to bucket.txBytes.coerceAtLeast(0L)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun readGlobalInterfaceSnapshot(nowMillis: Long): GlobalInterfaceSnapshot {
        val totalRx = TrafficStats.getTotalRxBytes().let { if (it == TrafficStats.UNSUPPORTED.toLong()) 0L else it.coerceAtLeast(0L) }
        val totalTx = TrafficStats.getTotalTxBytes().let { if (it == TrafficStats.UNSUPPORTED.toLong()) 0L else it.coerceAtLeast(0L) }
        val mobileRx = TrafficStats.getMobileRxBytes().let { if (it == TrafficStats.UNSUPPORTED.toLong()) 0L else it.coerceAtLeast(0L) }
        val mobileTx = TrafficStats.getMobileTxBytes().let { if (it == TrafficStats.UNSUPPORTED.toLong()) 0L else it.coerceAtLeast(0L) }
        return GlobalInterfaceSnapshot(
            totalRxBytes = totalRx,
            totalTxBytes = totalTx,
            mobileRxBytes = mobileRx,
            mobileTxBytes = mobileTx,
            timestampMillis = nowMillis
        )
    }
}
