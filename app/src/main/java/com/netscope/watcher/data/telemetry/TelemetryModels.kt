package com.netscope.watcher.data.telemetry

import android.os.Build
import com.netscope.watcher.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.ZoneId
import java.util.Locale

enum class FeedbackCategory(val wireValue: String, val label: String) {
    BUG("BUG", "Bug report"),
    FEATURE("FEATURE", "Feature request"),
    GENERAL("GENERAL", "General feedback")
}

@Serializable
data class TelemetryPingPayload(
    @SerialName("p_install_id") val installId: String,
    @SerialName("p_app_version") val appVersion: String,
    @SerialName("p_version_code") val versionCode: Int,
    @SerialName("p_manufacturer") val manufacturer: String,
    @SerialName("p_model") val model: String,
    @SerialName("p_android_release") val androidRelease: String,
    @SerialName("p_android_sdk") val androidSdk: Int,
    @SerialName("p_country_code") val countryCode: String,
    @SerialName("p_timezone") val timezone: String
)

@Serializable
data class UserFeedbackPayload(
    @SerialName("install_id") val installId: String? = null,
    val category: String,
    val rating: Int? = null,
    val message: String,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("device_model") val deviceModel: String? = null,
    @SerialName("android_release") val androidRelease: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
    val timezone: String? = null,
    val status: String = "OPEN"
)

object TelemetryPayloadBuilder {

    fun buildPing(
        installId: String,
        appVersion: String = BuildConfig.VERSION_NAME.substringBefore("-debug"),
        versionCode: Int = BuildConfig.VERSION_CODE,
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
        androidSdk: Int = Build.VERSION.SDK_INT,
        countryCode: String = Locale.getDefault().country.orEmpty(),
        timezone: String = ZoneId.systemDefault().id.orEmpty()
    ): TelemetryPingPayload = TelemetryPingPayload(
        installId = installId.trim(),
        appVersion = appVersion.trim().take(40),
        versionCode = versionCode,
        manufacturer = manufacturer.trim().take(80),
        model = model.trim().take(100),
        androidRelease = androidRelease.trim().take(32),
        androidSdk = androidSdk,
        countryCode = countryCode.trim().uppercase(Locale.US).take(12),
        timezone = timezone.trim().take(80)
    )

    fun buildFeedback(
        message: String,
        category: FeedbackCategory,
        rating: Int?,
        includeDeviceInfo: Boolean,
        installId: String?,
        appVersion: String = BuildConfig.VERSION_NAME.substringBefore("-debug"),
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
        countryCode: String = Locale.getDefault().country.orEmpty(),
        timezone: String = ZoneId.systemDefault().id.orEmpty()
    ): UserFeedbackPayload {
        val cleanMessage = message.trim().take(2000)
        val cleanRating = rating?.takeIf { it in 1..5 }
        val deviceLabel = listOf(manufacturer.trim(), model.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .take(120)
            .ifBlank { null }

        return if (includeDeviceInfo) {
            UserFeedbackPayload(
                installId = installId?.takeIf { it.isNotBlank() },
                category = category.wireValue,
                rating = cleanRating,
                message = cleanMessage,
                appVersion = appVersion.trim().take(40).ifBlank { null },
                deviceModel = deviceLabel,
                androidRelease = androidRelease.trim().take(32).ifBlank { null },
                countryCode = countryCode.trim().uppercase(Locale.US).take(12).ifBlank { null },
                timezone = timezone.trim().take(80).ifBlank { null },
                status = "OPEN"
            )
        } else {
            UserFeedbackPayload(
                installId = null,
                category = category.wireValue,
                rating = cleanRating,
                message = cleanMessage,
                status = "OPEN"
            )
        }
    }

    fun isConfigured(supabaseUrl: String, anonKey: String): Boolean {
        val cleanUrl = supabaseUrl.trim()
        return cleanUrl.startsWith("https://") && anonKey.trim().isNotEmpty()
    }
}
