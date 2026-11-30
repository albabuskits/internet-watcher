package com.netscope.watcher.engine.collector

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.netscope.watcher.domain.model.FeasibilityStatus
import com.netscope.watcher.domain.model.NetworkType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 1 Live Feasibility Probe.
 * Executes real Android API checks and reports observed capabilities and restrictions transparently.
 */
@Singleton
class Phase1FeasibilityProbe @Inject constructor(
    @ApplicationContext private val context: Context,
    private val statsCollector: SystemStatsCollector,
    private val activeNetworkProbe: ActiveNetworkProbe
) {
    fun runProbe(nowMillis: Long = System.currentTimeMillis()): FeasibilityStatus {
        val notes = mutableListOf<String>()
        val usageGranted = statsCollector.hasUsageStatsPermission()
        val fineLocation = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val nearbyWifi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            true
        }
        val phoneState = hasPermission(Manifest.permission.READ_PHONE_STATE)
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }

        val locationEnabled = try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm?.isLocationEnabled == true else true
        } catch (_: Exception) {
            false
        }

        val batteryIgnored = try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (_: Exception) {
            false
        }

        val dayAgo = nowMillis - 86_400_000L
        val wifiQuery = statsCollector.queryUidSummary(TransportKind.WIFI, dayAgo, nowMillis)
        val mobileQuery = statsCollector.queryUidSummary(TransportKind.MOBILE, dayAgo, nowMillis)
        val current = activeNetworkProbe.refreshNow()
        val global = statsCollector.readGlobalInterfaceSnapshot(nowMillis)
        val vpnActive = activeNetworkProbe.isVpnCurrentlyActive()
        val simCount = activeNetworkProbe.getActiveSimSlotCount()

        if (!usageGranted) {
            notes += "PACKAGE_USAGE_STATS is missing: NetworkStatsManager returns empty stats until granted in Usage Access Settings."
        }
        if (!fineLocation || !locationEnabled) {
            notes += "SSID/BSSID may be redacted by Android until Fine Location permission and Location Services toggle are enabled."
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !phoneState) {
            notes += "READ_PHONE_STATE not granted: dual-SIM slots are combined into generic Mobile Data."
        }
        if (vpnActive) {
            notes += "An external VPN is active; NetScope resolves the underlying physical Wi-Fi/Mobile carrier where exposed."
        }
        notes += "Android NetworkStatsManager does not store historical per-SSID buckets natively; NetScope records session-anchored deltas locally."

        return FeasibilityStatus(
            androidSdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            usageAccessGranted = usageGranted,
            locationPermissionGranted = fineLocation,
            nearbyWifiPermissionGranted = nearbyWifi,
            locationServicesEnabled = locationEnabled,
            phoneStatePermissionGranted = phoneState,
            notificationsPermissionGranted = notifications,
            batteryOptimizationIgnored = batteryIgnored,
            wifiStatsQuerySucceeded = wifiQuery.permissionGranted && wifiQuery.errorMessage == null,
            mobileStatsQuerySucceeded = mobileQuery.permissionGranted && mobileQuery.errorMessage == null,
            wifiUidCountObserved = wifiQuery.countersByUid.size,
            mobileUidCountObserved = mobileQuery.countersByUid.size,
            currentSsidDetected = if (current?.networkType == NetworkType.WIFI) current.rawSsid else null,
            ssidRedactedByOs = current?.networkType == NetworkType.WIFI && current.isIdentityDegraded,
            currentSecurityType = current?.securityType,
            activeSimSlotCount = simCount,
            activeDataSimLabel = if (current?.networkType == NetworkType.MOBILE) current.displayName else null,
            vpnActiveOnDevice = vpnActive,
            trafficStatsTotalRxBytes = global.totalRxBytes,
            trafficStatsTotalTxBytes = global.totalTxBytes,
            probeTimestampMillis = nowMillis,
            notes = notes
        )
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
