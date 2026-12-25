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
    private var lastWifiNetwork: Network? = null

    @Volatile
    private var lastDefaultNetwork: Network? = null

    @Volatile
    private var lastObservedHadLocationAccess: Boolean = false

    @Volatile
    private var activeDefaultCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var activeWifiCallback: ConnectivityManager.NetworkCallback? = null

    private fun createDefaultCallback(): ConnectivityManager.NetworkCallback {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onAvailable(network: Network) {
                    lastDefaultNetwork = network
                    updateFromCurrentActiveNetwork()
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    lastDefaultNetwork = network
                    if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        if (lastWifiNetwork != null && lastWifiNetwork != network) {
                            lastWifiInfoFromCallback = null
                        }
                        lastWifiNetwork = network
                        capabilities.validWifiInfoOrNull()?.let { lastWifiInfoFromCallback = it }
                    }
                    _activeNetwork.value = resolveFromCapabilities(capabilities, network)
                }

                override fun onLost(network: Network) {
                    if (lastDefaultNetwork == network) {
                        lastDefaultNetwork = null
                    }
                    if (lastWifiNetwork == network) {
                        lastWifiNetwork = null
                        lastWifiInfoFromCallback = null
                    }
                    updateFromCurrentActiveNetwork()
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    lastDefaultNetwork = network
                    updateFromCurrentActiveNetwork()
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    lastDefaultNetwork = network
                    _activeNetwork.value = resolveFromCapabilities(capabilities, network)
                }

                override fun onLost(network: Network) {
                    if (lastDefaultNetwork == network) {
                        lastDefaultNetwork = null
                    }
                    if (lastWifiNetwork == network) {
                        lastWifiNetwork = null
                        lastWifiInfoFromCallback = null
                    }
                    updateFromCurrentActiveNetwork()
                }
            }
        }
    }

    private fun createWifiCallback(): ConnectivityManager.NetworkCallback {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onAvailable(network: Network) {
                    if (lastWifiNetwork != null && lastWifiNetwork != network) {
                        lastWifiInfoFromCallback = null
                    }
                    lastWifiNetwork = network
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    if (lastWifiNetwork != null && lastWifiNetwork != network) {
                        lastWifiInfoFromCallback = null
                    }
                    lastWifiNetwork = network
                    capabilities.validWifiInfoOrNull()?.let { lastWifiInfoFromCallback = it }
                    publishWifiCallbackIfRelevant(network, capabilities)
                }

                override fun onLost(network: Network) {
                    if (lastWifiNetwork == network) {
                        lastWifiNetwork = null
                        lastWifiInfoFromCallback = null
                    }
                    updateFromCurrentActiveNetwork()
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    lastWifiNetwork = network
                    updateFromCurrentActiveNetwork()
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    lastWifiNetwork = network
                    publishWifiCallbackIfRelevant(network, capabilities)
                }

                override fun onLost(network: Network) {
                    if (lastWifiNetwork == network) {
                        lastWifiNetwork = null
                        lastWifiInfoFromCallback = null
                    }
                    updateFromCurrentActiveNetwork()
                }
            }
        }
    }

    private fun publishWifiCallbackIfRelevant(network: Network, wifiCaps: NetworkCapabilities) {
        if (!wifiCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return
        val activeNet = connectivityManager.activeNetwork ?: return
        val activeCaps = connectivityManager.getNetworkCapabilities(activeNet) ?: return
        val isActiveWifiOrUnderlyingVpn = activeNet == network ||
            activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
            activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        if (isActiveWifiOrUnderlyingVpn) {
            val isMetered = !wifiCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            _activeNetwork.value = resolveWifiDescriptor(wifiCaps, isMetered, network)
        }
    }

    @SuppressLint("MissingPermission")
    override fun startObserving() {
        if (!hasNetworkStatePermission()) return
        if (!registered.compareAndSet(false, true)) return
        val defCb = createDefaultCallback()
        val wifiCb = createWifiCallback()
        activeDefaultCallback = defCb
        activeWifiCallback = wifiCb
        lastObservedHadLocationAccess = canReadSsidNow()
        try {
            connectivityManager.registerDefaultNetworkCallback(defCb)
            val wifiRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            connectivityManager.registerNetworkCallback(wifiRequest, wifiCb)
        } catch (_: Exception) {
            activeDefaultCallback = null
            activeWifiCallback = null
            registered.set(false)
        }
        updateFromCurrentActiveNetwork()
    }

    override fun stopObserving() {
        if (!registered.compareAndSet(true, false)) return
        activeDefaultCallback?.let { cb ->
            try {
                connectivityManager.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
            }
        }
        activeWifiCallback?.let { cb ->
            try {
                connectivityManager.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
            }
        }
        activeDefaultCallback = null
        activeWifiCallback = null
        lastDefaultNetwork = null
        lastWifiNetwork = null
        lastWifiInfoFromCallback = null
    }

    override fun restartObserving() {
        stopObserving()
        startObserving()
    }

    override fun refreshNow(): ActiveNetworkDescriptor? {
        val currentLocationReady = canReadSsidNow()
        if (!registered.get()) {
            startObserving()
        } else if (currentLocationReady && !lastObservedHadLocationAccess) {
            // Re-register callbacks after permissions/Location toggle changed so FLAG_INCLUDE_LOCATION_INFO refreshes cleanly
            restartObserving()
        } else if (!currentLocationReady) {
            lastObservedHadLocationAccess = false
            lastWifiInfoFromCallback = null
        }
        return updateFromCurrentActiveNetwork()
    }

    @SuppressLint("MissingPermission")
    private fun updateFromCurrentActiveNetwork(): ActiveNetworkDescriptor? {
        if (!hasNetworkStatePermission()) {
            _activeNetwork.value = null
            return null
        }
        val network = connectivityManager.activeNetwork
        val capabilities = network?.let { connectivityManager.getNetworkCapabilities(it) }
        val resolved = capabilities?.let { resolveFromCapabilities(it, network) }
        _activeNetwork.value = resolved
        return resolved
    }

    override fun isVpnCurrentlyActive(): Boolean {
        if (!hasNetworkStatePermission()) return false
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

    private fun resolveFromCapabilities(
        capabilities: NetworkCapabilities,
        sourceNetwork: Network? = null
    ): ActiveNetworkDescriptor? {
        // If a VPN is the default active network, inspect physical underlying networks to identify Wi-Fi SSID / SIM.
        val (resolvedNet, physicalCaps) = if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            findPhysicalUnderlyingNetwork() ?: (sourceNetwork to capabilities)
        } else {
            sourceNetwork to capabilities
        }

        // Only count real internet-capable Wi-Fi or cellular networks; ignore local-only / offline transports.
        if (!physicalCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return null
        }

        val isMetered = !physicalCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return when {
            physicalCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                resolveWifiDescriptor(physicalCaps, isMetered, resolvedNet)
            physicalCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                resolveMobileDescriptor(physicalCaps, isMetered)
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun findPhysicalUnderlyingNetwork(): Pair<Network, NetworkCapabilities>? {
        val allNetworks = connectivityManager.allNetworks
        var cellularFallback: Pair<Network, NetworkCapabilities>? = null
        for (net in allNetworks) {
            val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return net to caps
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) cellularFallback = net to caps
        }
        return cellularFallback
    }

    private fun resolveWifiDescriptor(
        capabilities: NetworkCapabilities,
        isMetered: Boolean,
        sourceNetwork: Network?
    ): ActiveNetworkDescriptor {
        val rawDirectWifi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            capabilities.transportInfo as? WifiInfo
        } else {
            null
        }
        val wifiInfo = selectBestWifiInfo(rawDirectWifi, sourceNetwork)

        val sanitizedSsid = NetworkIdentityHasher.sanitizeSsid(wifiInfo?.ssid)
        val normalizedBssid = NetworkIdentityHasher.normalizeBssid(wifiInfo?.bssid)
        val securityType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val bestSec = wifiInfo?.currentSecurityType?.takeIf { it != WifiInfo.SECURITY_TYPE_UNKNOWN }
            val rawSec = rawDirectWifi?.currentSecurityType?.takeIf { it != WifiInfo.SECURITY_TYPE_UNKNOWN }
            (bestSec ?: rawSec)?.let { securityTypeLabel(it) }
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
                when {
                    !hasLocationPermission() -> append("Grant Precise (Fine) Location permission.")
                    !isLocationEnabled() -> append("Enable system Location toggle.")
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBackgroundLocationPermission() ->
                        append("Grant 'Allow all the time' Location or enable Live Service for background SSIDs.")
                    else -> append("Try toggling Wi-Fi or tapping Refresh.")
                }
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

    /**
     * Never trust a non-null redacted WifiInfo (from synchronous ConnectivityManager.getNetworkCapabilities)
     * over a valid unredacted WifiInfo from WifiManager.connectionInfo or NetworkCallback(FLAG_INCLUDE_LOCATION_INFO).
     */
    private fun selectBestWifiInfo(directWifiInfo: WifiInfo?, sourceNetwork: Network?): WifiInfo? {
        if (directWifiInfo.hasValidSsid()) {
            lastWifiInfoFromCallback = directWifiInfo
            if (sourceNetwork != null) {
                lastWifiNetwork = sourceNetwork
            }
            return directWifiInfo
        }

        val legacyWifiInfo = queryWifiManagerConnectionInfo()
        if (legacyWifiInfo.hasValidSsid()) {
            return legacyWifiInfo
        }

        val cached = lastWifiInfoFromCallback
        val matchesNetwork = sourceNetwork == null || lastWifiNetwork == null || sourceNetwork == lastWifiNetwork
        if (canReadSsidNow() && cached.hasValidSsid() && matchesNetwork) {
            return cached
        }

        return directWifiInfo ?: legacyWifiInfo
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun queryWifiManagerConnectionInfo(): WifiInfo? {
        if (!hasWifiStatePermission()) return null
        return try {
            wifiManager?.connectionInfo
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun NetworkCapabilities.validWifiInfoOrNull(): WifiInfo? {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            transportInfo as? WifiInfo
        } else {
            null
        }
        return info?.takeIf { it.hasValidSsid() }
    }

    private fun WifiInfo?.hasValidSsid(): Boolean =
        this != null && NetworkIdentityHasher.sanitizeSsid(ssid) != null

    private fun canReadSsidNow(): Boolean = hasLocationPermission() && isLocationEnabled()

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

    private fun hasNetworkStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_NETWORK_STATE) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasWifiStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_WIFI_STATE) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasBackgroundLocationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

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
