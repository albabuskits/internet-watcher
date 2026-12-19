package com.netscope.admin.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BreakdownEntry(
    val label: String = "Unknown",
    val count: Int = 0
)

@Serializable
data class AdminSummary(
    @SerialName("total_installs") val totalInstalls: Int = 0,
    @SerialName("active_24h") val active24h: Int = 0,
    @SerialName("active_7d") val active7d: Int = 0,
    @SerialName("active_30d") val active30d: Int = 0,
    @SerialName("total_feedback") val totalFeedback: Int = 0,
    @SerialName("open_feedback") val openFeedback: Int = 0,
    @SerialName("by_version") val byVersion: List<BreakdownEntry> = emptyList(),
    @SerialName("by_android") val byAndroid: List<BreakdownEntry> = emptyList(),
    @SerialName("by_country") val byCountry: List<BreakdownEntry> = emptyList(),
    @SerialName("by_timezone") val byTimezone: List<BreakdownEntry> = emptyList(),
    @SerialName("by_device") val byDevice: List<BreakdownEntry> = emptyList()
)

@Serializable
data class AppInstallRow(
    @SerialName("install_id") val installId: String,
    @SerialName("app_version") val appVersion: String = "",
    @SerialName("version_code") val versionCode: Int = 0,
    val manufacturer: String = "",
    val model: String = "",
    @SerialName("android_release") val androidRelease: String = "",
    @SerialName("android_sdk") val androidSdk: Int = 0,
    @SerialName("country_code") val countryCode: String = "",
    val timezone: String = "",
    @SerialName("first_seen_at") val firstSeenAt: String = "",
    @SerialName("last_seen_at") val lastSeenAt: String = "",
    @SerialName("ping_count") val pingCount: Int = 0
) {
    val deviceDisplayName: String
        get() = listOf(manufacturer.trim(), model.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifBlank { "Unknown Device" }
}

@Serializable
data class FeedbackRow(
    val id: Long,
    @SerialName("install_id") val installId: String? = null,
    val category: String = "GENERAL",
    val rating: Int? = null,
    val message: String = "",
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("device_model") val deviceModel: String? = null,
    @SerialName("android_release") val androidRelease: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
    val timezone: String? = null,
    val status: String = "OPEN",
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class AuthTokenResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    val user: AuthUserDto? = null
)

@Serializable
data class AuthUserDto(
    val id: String = "",
    val email: String? = null
)

data class AdminSession(
    val supabaseUrl: String = "",
    val anonKey: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val email: String = ""
) {
    val isSignedIn: Boolean
        get() = supabaseUrl.isNotBlank() && anonKey.isNotBlank() && accessToken.isNotBlank()
}
