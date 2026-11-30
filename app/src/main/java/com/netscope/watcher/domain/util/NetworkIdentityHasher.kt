package com.netscope.watcher.domain.util

import java.security.MessageDigest

/**
 * Deterministic, privacy-preserving network identity builder.
 * Never stores Wi-Fi passphrases or sensitive device telephony IDs.
 */
object NetworkIdentityHasher {
    const val UNKNOWN_SSID_SENTINEL = "<unknown ssid>"
    const val REDACTED_BSSID_SENTINEL = "02:00:00:00:00:00"

    fun sanitizeSsid(rawSsid: String?): String? {
        if (rawSsid.isNullOrBlank()) return null
        val trimmed = rawSsid.trim()
        if (trimmed.equals(UNKNOWN_SSID_SENTINEL, ignoreCase = true)) return null
        val unquoted = if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
        return unquoted.takeIf { it.isNotBlank() && !it.equals(UNKNOWN_SSID_SENTINEL, ignoreCase = true) }
    }

    fun normalizeBssid(rawBssid: String?): String? {
        if (rawBssid.isNullOrBlank()) return null
        val lower = rawBssid.trim().lowercase()
        if (lower == REDACTED_BSSID_SENTINEL || lower == "00:00:00:00:00:00") return null
        return lower
    }

    fun shortBssidSuffix(normalizedBssid: String?): String? {
        val clean = normalizeBssid(normalizedBssid) ?: return null
        val parts = clean.split(":")
        return if (parts.size >= 6) "${parts[4]}:${parts[5]}" else clean.takeLast(5)
    }

    fun wifiIdentity(
        ssid: String?,
        bssid: String?,
        securityType: String?
    ): String {
        val cleanSsid = sanitizeSsid(ssid)
        val cleanBssid = normalizeBssid(bssid)
        val cleanSec = securityType?.trim()?.uppercase()?.ifBlank { "UNKNOWN" } ?: "UNKNOWN"
        if (cleanSsid == null) {
            return sha256("wifi|redacted")
        }
        // Include BSSID + security type when available so two physically distinct routers sharing an SSID never collide.
        val canonical = if (cleanBssid != null) {
            "wifi|ssid=$cleanSsid|sec=$cleanSec|bssid=$cleanBssid"
        } else {
            "wifi|ssid=$cleanSsid|sec=$cleanSec|bssid=redacted"
        }
        return sha256(canonical)
    }

    fun mobileIdentity(simSlotIndex: Int?, subscriptionId: Int?): String {
        val canonical = if (simSlotIndex != null && simSlotIndex >= 0) {
            "mobile|slot=$simSlotIndex|sub=${subscriptionId ?: -1}"
        } else {
            "mobile|all"
        }
        return sha256(canonical)
    }

    fun unattributedGapIdentity(isWifi: Boolean): String =
        sha256(if (isWifi) "gap|wifi" else "gap|mobile")

    fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
