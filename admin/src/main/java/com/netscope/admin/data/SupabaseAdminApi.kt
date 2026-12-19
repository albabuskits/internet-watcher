package com.netscope.admin.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class SupabaseAdminApi {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class SignInRequest(val email: String, val password: String)

    @Serializable
    private data class RefreshRequest(val refresh_token: String)

    @Serializable
    private data class StatusPatch(val status: String)

    suspend fun signIn(
        supabaseUrl: String,
        anonKey: String,
        email: String,
        password: String
    ): Result<AdminSession> = withContext(Dispatchers.IO) {
        val cleanUrl = supabaseUrl.trim().trimEnd('/')
        val cleanKey = anonKey.trim()
        if (!cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Supabase URL must start with https://"))
        }
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Supabase anon key is required"))
        }
        runCatching {
            val raw = request(
                url = "$cleanUrl/auth/v1/token?grant_type=password",
                method = "POST",
                anonKey = cleanKey,
                bearerToken = cleanKey,
                body = json.encodeToString(SignInRequest(email.trim(), password))
            )
            val parsed = json.decodeFromString<AuthTokenResponse>(raw)
            if (parsed.accessToken.isBlank()) {
                throw IOException("Sign-in response did not include an access token.")
            }
            AdminSession(
                supabaseUrl = cleanUrl,
                anonKey = cleanKey,
                accessToken = parsed.accessToken,
                refreshToken = parsed.refreshToken,
                email = parsed.user?.email ?: email.trim()
            )
        }
    }

    suspend fun refreshSession(session: AdminSession): Result<AdminSession> = withContext(Dispatchers.IO) {
        if (session.refreshToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Session expired — please sign in again."))
        }
        runCatching {
            val raw = request(
                url = "${session.supabaseUrl}/auth/v1/token?grant_type=refresh_token",
                method = "POST",
                anonKey = session.anonKey,
                bearerToken = session.anonKey,
                body = json.encodeToString(RefreshRequest(session.refreshToken))
            )
            val parsed = json.decodeFromString<AuthTokenResponse>(raw)
            if (parsed.accessToken.isBlank()) {
                throw IOException("Could not refresh session.")
            }
            session.copy(
                accessToken = parsed.accessToken,
                refreshToken = parsed.refreshToken.ifBlank { session.refreshToken },
                email = parsed.user?.email ?: session.email
            )
        }
    }

    suspend fun fetchSummary(session: AdminSession): Result<AdminSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = request(
                url = "${session.supabaseUrl}/rest/v1/rpc/get_admin_summary",
                method = "POST",
                anonKey = session.anonKey,
                bearerToken = session.accessToken,
                body = "{}"
            )
            json.decodeFromString<AdminSummary>(raw)
        }
    }

    suspend fun fetchInstalls(session: AdminSession, limit: Int = 200): Result<List<AppInstallRow>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = request(
                    url = "${session.supabaseUrl}/rest/v1/app_installs?select=*&order=last_seen_at.desc&limit=$limit",
                    method = "GET",
                    anonKey = session.anonKey,
                    bearerToken = session.accessToken
                )
                json.decodeFromString<List<AppInstallRow>>(raw)
            }
        }

    suspend fun fetchFeedback(session: AdminSession, limit: Int = 200): Result<List<FeedbackRow>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = request(
                    url = "${session.supabaseUrl}/rest/v1/user_feedback?select=*&order=created_at.desc&limit=$limit",
                    method = "GET",
                    anonKey = session.anonKey,
                    bearerToken = session.accessToken
                )
                json.decodeFromString<List<FeedbackRow>>(raw)
            }
        }

    suspend fun updateFeedbackStatus(
        session: AdminSession,
        feedbackId: Long,
        newStatus: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            request(
                url = "${session.supabaseUrl}/rest/v1/user_feedback?id=eq.$feedbackId",
                method = "PATCH",
                anonKey = session.anonKey,
                bearerToken = session.accessToken,
                body = json.encodeToString(StatusPatch(newStatus)),
                prefer = "return=minimal"
            )
            Unit
        }
    }

    private fun request(
        url: String,
        method: String,
        anonKey: String,
        bearerToken: String,
        body: String? = null,
        prefer: String? = null
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("apikey", anonKey)
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Accept", "application/json")
            if (prefer != null) {
                setRequestProperty("Prefer", prefer)
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val err = if (code == 401) {
                    UnauthorizedException("HTTP 401 Unauthorized: ${text.take(180)}")
                } else {
                    IOException("HTTP $code: ${text.take(220)}".trim())
                }
                throw err
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    class UnauthorizedException(message: String) : IOException(message)
}
