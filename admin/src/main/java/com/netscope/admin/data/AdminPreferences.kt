package com.netscope.admin.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.netscope.admin.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.adminDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "netscope_admin_prefs"
)

class AdminPreferences(private val context: Context) {

    private object Keys {
        val SUPABASE_URL = stringPreferencesKey("supabase_url")
        val SUPABASE_ANON_KEY = stringPreferencesKey("supabase_anon_key")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val EMAIL = stringPreferencesKey("email")
    }

    val session: Flow<AdminSession> = context.adminDataStore.data.map { prefs ->
        val url = prefs[Keys.SUPABASE_URL]?.ifBlank { null } ?: BuildConfig.SUPABASE_URL
        val anon = prefs[Keys.SUPABASE_ANON_KEY]?.ifBlank { null } ?: BuildConfig.SUPABASE_ANON_KEY
        AdminSession(
            supabaseUrl = url.trim().trimEnd('/'),
            anonKey = anon.trim(),
            accessToken = prefs[Keys.ACCESS_TOKEN].orEmpty(),
            refreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
            email = prefs[Keys.EMAIL].orEmpty()
        )
    }

    suspend fun saveSession(session: AdminSession) {
        context.adminDataStore.edit { prefs ->
            prefs[Keys.SUPABASE_URL] = session.supabaseUrl.trim().trimEnd('/')
            prefs[Keys.SUPABASE_ANON_KEY] = session.anonKey.trim()
            prefs[Keys.ACCESS_TOKEN] = session.accessToken
            prefs[Keys.REFRESH_TOKEN] = session.refreshToken
            prefs[Keys.EMAIL] = session.email
        }
    }

    suspend fun clearAuthTokens() {
        context.adminDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = ""
            prefs[Keys.REFRESH_TOKEN] = ""
        }
    }
}
