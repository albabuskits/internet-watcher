package com.netscope.watcher.data.telemetry

import com.netscope.watcher.BuildConfig
import com.netscope.watcher.domain.repository.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight Supabase client for:
 *  1. Sending opt-in, privacy-minimal anonymous install pings via `record_install_ping`.
 *  2. Submitting user-initiated feedback into `user_feedback`.
 *
 * Uses only the public anon key from BuildConfig. Never transmits GPS, Wi-Fi SSIDs,
 * installed/used app lists, browsing history, or hardware identifiers.
 */
@Singleton
class TelemetryClient @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) {
    private val json = Json { encodeDefaults = true }
    private val baseUrl: String get() = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
    private val anonKey: String get() = BuildConfig.SUPABASE_ANON_KEY.trim()

    val isConfigured: Boolean
        get() = TelemetryPayloadBuilder.isConfigured(baseUrl, anonKey)

    suspend fun sendPingIfEligible(
        force: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext false
        val optedIn = preferencesRepository.telemetryOptIn.first()
        if (!optedIn) return@withContext false

        if (!force) {
            val lastPing = preferencesRepository.lastTelemetryPingMillis.first()
            if (lastPing > 0L && nowMillis - lastPing < PING_INTERVAL_MS) {
                return@withContext false
            }
        }

        val installId = preferencesRepository.getOrCreateTelemetryInstallId()
        val payload = TelemetryPayloadBuilder.buildPing(installId = installId)
        val ok = runCatching {
            postJson("$baseUrl/rest/v1/rpc/record_install_ping", json.encodeToString(payload))
            true
        }.getOrDefault(false)

        if (ok) {
            preferencesRepository.setLastTelemetryPingMillis(nowMillis)
        }
        ok
    }

    suspend fun submitFeedback(
        message: String,
        category: FeedbackCategory,
        rating: Int?,
        includeDeviceInfo: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Feedback server is not configured in this build.")
            )
        }
        val clean = message.trim()
        if (clean.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Please enter a feedback message.")
            )
        }
        val installId = if (includeDeviceInfo && preferencesRepository.telemetryOptIn.first()) {
            preferencesRepository.getOrCreateTelemetryInstallId()
        } else {
            null
        }
        val payload = TelemetryPayloadBuilder.buildFeedback(
            message = clean,
            category = category,
            rating = rating,
            includeDeviceInfo = includeDeviceInfo,
            installId = installId
        )
        runCatching {
            postJson("$baseUrl/rest/v1/user_feedback", json.encodeToString(payload))
        }
    }

    private fun postJson(url: String, body: String) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("apikey", anonKey)
            setRequestProperty("Authorization", "Bearer $anonKey")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Prefer", "return=minimal")
            setRequestProperty("User-Agent", "NetScope/${BuildConfig.VERSION_NAME}")
        }
        try {
            connection.outputStream.use { out ->
                out.write(body.toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                val errBody = runCatching {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull().orEmpty()
                throw IOException("HTTP $code ${errBody.take(180)}".trim())
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val PING_INTERVAL_MS = 6 * 60 * 60 * 1000L
    }
}
