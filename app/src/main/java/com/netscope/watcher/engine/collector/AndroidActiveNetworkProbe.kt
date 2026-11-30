package com.netscope.watcher.engine.collector

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TelephonyNetworkSpecifier
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.netscope.watcher.domain.model.ActiveNetworkDescriptor
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.MeasurementQuality
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.util.NetworkIdentityHasher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidActiveNetworkProbe @Inject constructor(
    @ApplicationContext private val context: Context
) : ActiveNetworkProbe {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val subscriptionManager =
        context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _activeNetwork = MutableStateFlow<ActiveNetworkDescriptor?>(null)
    override val activeNetwork: StateFlow<ActiveNetworkDescriptor?> = _activeNetwork.asStateFlow()

    private val registered = AtomicBoolean(false)

    @Volatile
    private var lastWifiInfoFromCallback: WifiInfo? = null

    @Volatile
    private var lastDefaultNetwork: Network? = null

    private val defaultCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onAvailable(network: Network) {
                lastDefaultNetwork = network
                refreshNow()
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                lastDefaultNetwork = network
                (capabilities.transportInfo as? WifiInfo)?.let { lastWifiInfoFromCallback = it }
                _activeNetwork.value = resolveFromCapabilities(capabilities)
            }

            override fun onLost(network: Network) {
                if (lastDefaultNetwork == network) {
                    lastDefaultNetwork = null
                    lastWifiInfoFromCallback = null
                }
                refreshNow()
            }
        }
    } else {
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                lastDefaultNetwork = network
                refreshNow()
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                lastDefaultNetwork = network
                _activeNetwork.value = resolveFromCapabilities(capabilities)
            }

            override fun onLost(network: Network) {
                if (lastDefaultNetwork == network) {
                    lastDefaultNetwork = null
                }
                refreshNow()
            }
        }
    }

    private val wifiCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                (capabilities.transportInfo as? WifiInfo)?.let {
                    lastWifiInfoFromCallback = it
                }
                refreshNow()
            }

            override fun onLost(network: Network) {
                lastWifiInfoFromCallback = null
                refreshNow()
            }
        }
    } else {
        object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                refreshNow()
            }

            override fun onLost(network: Network) {
                refreshNow()
            }
        }
    }

    override fun startObserving() {
        if (!registered.compareAndSet(false, true)) return
        try {
            connectivityManager.registerDefaultNetworkCallback(defaultCallback)
            val wifiRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            connectivityManager.registerNetworkCallback(wifiRequest, wifiCallback)
        } catch (_: Exception) {
            registered.set(false)
        }
        refreshNow()
    }

    override fun stopObserving() {
        if (!registered.compareAndSet(true, false)) return
        try {
            connectivityManager.unregisterNetworkCallback(defaultCallback)
        } catch (_: Exception) {
        }
        try {
            connectivityManager.unregisterNetworkCallback(wifiCallback)
        } catch (_: Exception) {
        }
    }

    override fun refreshNow(): ActiveNetworkDescriptor? {
        val network = connectivityManager.activeNetwork
        val capabilities = network?.let { connectivityManager.getNetworkCapabilities(it) }
        val resolved = capabilities?.let { resolveFromCapabilities(it) }
        _activeNetwork.value = resolved
        return resolved
    }

    override fun isVpnCurrentlyActive(): Boolean {
        val activeNet = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(activeNet) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    @SuppressLint("MissingPermission")
    override fun getActiveSimSlotCount(): Int {
        if (!hasPhoneStatePermission()) return 0
        return try {
            subscriptionManager?.activeSubscriptionInfoList?.size ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun resolveFromCapabilities(capabilities: NetworkCapabilities): ActiveNetworkDescriptor? {
        // If a VPN is the default active network, inspect underlying networks when available (API 33+)
        // or inspect all connected networks to identify the physical Wi-Fi or Cellular carrier beneath the VPN.
        val physicalCaps = if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            findPhysicalUnderlyingCapabilities() ?: capabilities
        } else {
            capabilities
        }

        val isMetered = !physicalCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return when {
            physicalCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> resolveWifiDescriptor(physicalCaps, isMetered)
            physicalCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> resolveMobileDescriptor(physicalCaps, isMetered)
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun findPhysicalUnderlyingCapabilities(): NetworkCapabilities? {
        val allNetworks = connectivityManager.allNetworks
        var cellularFallback: NetworkCapabilities? = null
        for (net in allNetworks) {
            val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return caps
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) cellularFallback = caps
        }
        return cellularFallback
    }

    @Suppress("DEPRECATION")
    private fun resolveWifiDescriptor(
        capabilities: NetworkCapabilities,
        isMetered: Boolean
    ): ActiveNetworkDescriptor {
        val callbackWifiInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            capabilities.transportInfo as? WifiInfo ?: lastWifiInfoFromCallback
        } else {
            null
        }
        val legacyWifiInfo = if (callbackWifiInfo == null && hasWifiStatePermission()) {
            try {
                wifiManager?.connectionInfo
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val wifiInfo = callbackWifiInfo ?: legacyWifiInfo

        val sanitizedSsid = NetworkIdentityHasher.sanitizeSsid(wifiInfo?.ssid)
        val normalizedBssid = NetworkIdentityHasher.normalizeBssid(wifiInfo?.bssid)
        val securityType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
            securityTypeLabel(wifiInfo.currentSecurityType)
        } else {
            null
        }

        val identity = NetworkIdentityHasher.wifiIdentity(
            ssid = sanitizedSsid,
            bssid = normalizedBssid,
            securityType = securityType
        )
        val bssidSuffix = NetworkIdentityHasher.shortBssidSuffix(normalizedBssid)
        val isRedacted = sanitizedSsid == null
        val displayName = sanitizedSsid ?: "Unknown Wi-Fi Network"
        val qualityNotes = buildString {
            if (isRedacted) {
                append("SSID redacted by Android. ")
                if (!hasLocationPermission()) append("Grant Fine Location permission. ")
                if (!isLocationEnabled()) append("Enable system Location services.")
            } else if (normalizedBssid == null) {
                append("SSID resolved; BSSID redacted.")
            }
        }.trim().ifBlank { null }

        return ActiveNetworkDescriptor(
            networkType = NetworkType.WIFI,
            displayName = displayName,
            rawSsid = sanitizedSsid,
            bssidMaskedOrHashed = bssidSuffix,
            normalizedBssid = normalizedBssid,
            securityType = securityType,
            stableIdentity = identity,
            isMetered = isMetered,
            isIdentityDegraded = isRedacted,
            measurementQuality = if (isRedacted) MeasurementQuality.REDACTED_SSID else MeasurementQuality.EXACT,
            confidenceLevel = if (isRedacted) ConfidenceLevel.ESTIMATED_AGGREGATE else ConfidenceLevel.EXACT_SESSION,
            qualityNotes = qualityNotes
        )
    }

    @SuppressLint("MissingPermission")
    private fun resolveMobileDescriptor(
        capabilities: NetworkCapabilities,
        isMetered: Boolean
    ): ActiveNetworkDescriptor {
        var subscriptionId: Int? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val spec = capabilities.networkSpecifier
            if (spec is TelephonyNetworkSpecifier) {
                subscriptionId = spec.subscriptionId
            }
        }
        if (subscriptionId == null || subscriptionId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            val defaultSubId = SubscriptionManager.getDefaultDataSubscriptionId()
            if (defaultSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                subscriptionId = defaultSubId
            }
        }

        var simSlotIndex: Int? = null
        var carrierName: String? = null
        if (hasPhoneStatePermission() && subscriptionId != null) {
            try {
                val activeSubs: List<SubscriptionInfo>? = subscriptionManager?.activeSubscriptionInfoList
                val match = activeSubs?.firstOrNull { it.subscriptionId == subscriptionId }
                if (match != null) {
                    simSlotIndex = match.simSlotIndex.takeIf { it >= 0 }
                    carrierName = match.displayName?.toString()?.takeIf { it.isNotBlank() }
                        ?: match.carrierName?.toString()?.takeIf { it.isNotBlank() }
                }
            } catch (_: Exception) {
            }
        }

        val displayName = when {
            simSlotIndex != null && carrierName != null -> "SIM ${simSlotIndex + 1} ($carrierName)"
            simSlotIndex != null -> "SIM ${simSlotIndex + 1}"
            else -> "Mobile Data"
        }

        val isSlotResolved = simSlotIndex != null
        return ActiveNetworkDescriptor(
            networkType = NetworkType.MOBILE,
            displayName = displayName,
            simSlotIndex = simSlotIndex,
            subscriptionId = subscriptionId,
            carrierName = carrierName,
            stableIdentity = NetworkIdentityHasher.mobileIdentity(simSlotIndex, subscriptionId),
            isMetered = isMetered,
            isIdentityDegraded = !isSlotResolved,
            measurementQuality = if (isSlotResolved) MeasurementQuality.EXACT else MeasurementQuality.AGGREGATE_MOBILE,
            confidenceLevel = if (isSlotResolved) ConfidenceLevel.EXACT_SESSION else ConfidenceLevel.ESTIMATED_AGGREGATE,
            qualityNotes = if (!isSlotResolved) "Grant Phone State permission to separate SIM 1 / SIM 2 sessions." else null
        )
    }

    private fun securityTypeLabel(type: Int): String = when (type) {
        WifiInfo.SECURITY_TYPE_OPEN -> "OPEN"
        WifiInfo.SECURITY_TYPE_WEP -> "WEP"
        WifiInfo.SECURITY_TYPE_PSK -> "WPA/WPA2-PSK"
        WifiInfo.SECURITY_TYPE_EAP -> "WPA2-Enterprise"
        WifiInfo.SECURITY_TYPE_SAE -> "WPA3-SAE"
        WifiInfo.SECURITY_TYPE_OWE -> "OWE"
        WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE -> "WPA3-Enterprise"
        WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "WPA3-Enterprise-192"
        WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2 -> "Passpoint"
        WifiInfo.SECURITY_TYPE_PASSPOINT_R3 -> "Passpoint-R3"
        else -> "UNKNOWN"
    }

    private fun hasWifiStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_WIFI_STATE) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    private fun isLocationEnabled(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                locationManager?.isLocationEnabled == true
            } else {
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
