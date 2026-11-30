package com.netscope.watcher.domain.model

enum class NetworkType {
    WIFI,
    MOBILE,
    UNKNOWN
}

enum class ConfidenceLevel {
    /** Measured during an active, continuously observed session with resolved network identity. */
    EXACT_SESSION,

    /** Measured near a rapid network switch where kernel/NetworkStatsService flush lag may exist. */
    BOUNDARY_DELAYED,

    /** Reconciled after app process restart or device reboot; network continuity verified or gap isolated. */
    RECONCILED_GAP,

    /** Aggregate or redacted measurement (e.g., SSID redacted by OS or combined mobile SIM fallback). */
    ESTIMATED_AGGREGATE
}

enum class MeasurementQuality {
    EXACT,
    DELAYED_FLUSH,
    REDACTED_SSID,
    UNATTRIBUTED_GAP,
    AGGREGATE_MOBILE,
    COUNTER_RESET
}

enum class TrafficSource {
    NETWORK_STATS_MANAGER,
    TRAFFIC_STATS_LIVE,
    RECONCILED_ROLLOVER,
    SYSTEM_GAP_FALLBACK
}

/**
 * Normalized descriptor of the currently active underlying physical network.
 * Never stores Wi-Fi credentials or sensitive hardware identifiers in plaintext.
 */
data class ActiveNetworkDescriptor(
    val networkType: NetworkType,
    val displayName: String,
    val rawSsid: String? = null,
    val bssidMaskedOrHashed: String? = null,
    val normalizedBssid: String? = null,
    val securityType: String? = null,
    val simSlotIndex: Int? = null,
    val subscriptionId: Int? = null,
    val carrierName: String? = null,
    val stableIdentity: String,
    val isMetered: Boolean = false,
    val isIdentityDegraded: Boolean = false,
    val measurementQuality: MeasurementQuality = MeasurementQuality.EXACT,
    val confidenceLevel: ConfidenceLevel = ConfidenceLevel.EXACT_SESSION,
    val qualityNotes: String? = null
)
