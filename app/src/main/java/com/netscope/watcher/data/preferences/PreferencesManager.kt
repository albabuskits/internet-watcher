package com.netscope.watcher.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.repository.PreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.netScopeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "netscope_preferences"
)

@Singleton
class PreferencesManager @Inject constructor(
    @ApplicationContext private val context: Context
) : PreferencesRepository {

    private object Keys {
        val SELECTED_NETWORK_FILTER = stringPreferencesKey("selected_network_filter")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SPEED_UNIT = stringPreferencesKey("speed_unit")
        val LIVE_NOTIFICATION = booleanPreferencesKey("live_notification_enabled")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val POLLING_INTERVAL_SECONDS = intPreferencesKey("polling_interval_seconds")
        val LAST_NOTIFIED_UPDATE_VERSION = stringPreferencesKey("last_notified_update_version")
        val LAST_UPDATE_CHECK_MILLIS = longPreferencesKey("last_update_check_millis")
        val VPN_FIREWALL_ENABLED = booleanPreferencesKey("vpn_firewall_enabled")
        val BLOCKED_APP_PACKAGES = stringSetPreferencesKey("blocked_app_packages")
        val TELEMETRY_OPT_IN = booleanPreferencesKey("telemetry_opt_in")
        val TELEMETRY_INSTALL_ID = stringPreferencesKey("telemetry_install_id")
        val LAST_TELEMETRY_PING_MILLIS = longPreferencesKey("last_telemetry_ping_millis")
    }

    override val selectedNetworkFilter: Flow<NetworkFilter> =
        context.netScopeDataStore.data.map { prefs ->
            NetworkFilter.fromPersistenceKey(prefs[Keys.SELECTED_NETWORK_FILTER])
        }

    override val themeMode: Flow<ThemeMode> =
        context.netScopeDataStore.data.map { prefs ->
            val raw = prefs[Keys.THEME_MODE]
            ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.DARK
        }

    override val speedUnit: Flow<SpeedUnit> =
        context.netScopeDataStore.data.map { prefs ->
            val raw = prefs[Keys.SPEED_UNIT]
            SpeedUnit.entries.firstOrNull { it.name == raw } ?: SpeedUnit.BYTES
        }

    override val liveNotificationEnabled: Flow<Boolean> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.LIVE_NOTIFICATION] ?: true
        }

    override val onboardingCompleted: Flow<Boolean> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] ?: false
        }

    override val pollingIntervalSeconds: Flow<Int> =
        context.netScopeDataStore.data.map { prefs ->
            (prefs[Keys.POLLING_INTERVAL_SECONDS] ?: 30).coerceIn(10, 300)
        }

    override val lastNotifiedUpdateVersion: Flow<String?> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.LAST_NOTIFIED_UPDATE_VERSION]
        }

    override val lastUpdateCheckMillis: Flow<Long> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_MILLIS] ?: 0L
        }

    override val vpnFirewallEnabled: Flow<Boolean> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.VPN_FIREWALL_ENABLED] ?: false
        }

    override val blockedAppPackages: Flow<Set<String>> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.BLOCKED_APP_PACKAGES] ?: emptySet()
        }

    override val telemetryOptIn: Flow<Boolean> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.TELEMETRY_OPT_IN] ?: false
        }

    override val telemetryInstallId: Flow<String?> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.TELEMETRY_INSTALL_ID]
        }

    override val lastTelemetryPingMillis: Flow<Long> =
        context.netScopeDataStore.data.map { prefs ->
            prefs[Keys.LAST_TELEMETRY_PING_MILLIS] ?: 0L
        }

    override suspend fun setSelectedNetworkFilter(filter: NetworkFilter) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.SELECTED_NETWORK_FILTER] = filter.persistenceKey
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    override suspend fun setSpeedUnit(unit: SpeedUnit) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.SPEED_UNIT] = unit.name
        }
    }

    override suspend fun setLiveNotificationEnabled(enabled: Boolean) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.LIVE_NOTIFICATION] = enabled
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    override suspend fun setPollingIntervalSeconds(seconds: Int) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.POLLING_INTERVAL_SECONDS] = seconds.coerceIn(10, 300)
        }
    }

    override suspend fun setLastNotifiedUpdateVersion(version: String) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.LAST_NOTIFIED_UPDATE_VERSION] = version
        }
    }

    override suspend fun setLastUpdateCheckMillis(timestampMillis: Long) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_MILLIS] = timestampMillis
        }
    }

    override suspend fun setVpnFirewallEnabled(enabled: Boolean) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.VPN_FIREWALL_ENABLED] = enabled
        }
    }

    override suspend fun setAppsBlocked(packageNames: Collection<String>, blocked: Boolean) {
        val clean = packageNames.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (clean.isEmpty()) return
        context.netScopeDataStore.edit { prefs ->
            val current = prefs[Keys.BLOCKED_APP_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            if (blocked) {
                current.addAll(clean)
            } else {
                current.removeAll(clean)
            }
            prefs[Keys.BLOCKED_APP_PACKAGES] = current
        }
    }

    override suspend fun clearBlockedApps() {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.BLOCKED_APP_PACKAGES] = emptySet()
        }
    }

    override suspend fun setTelemetryOptIn(enabled: Boolean) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.TELEMETRY_OPT_IN] = enabled
        }
    }

    override suspend fun getOrCreateTelemetryInstallId(): String {
        var resolved = ""
        context.netScopeDataStore.edit { prefs ->
            val existing = prefs[Keys.TELEMETRY_INSTALL_ID]
            if (!existing.isNullOrBlank()) {
                resolved = existing
            } else {
                val created = UUID.randomUUID().toString()
                prefs[Keys.TELEMETRY_INSTALL_ID] = created
                resolved = created
            }
        }
        return resolved
    }

    override suspend fun setLastTelemetryPingMillis(timestampMillis: Long) {
        context.netScopeDataStore.edit { prefs ->
            prefs[Keys.LAST_TELEMETRY_PING_MILLIS] = timestampMillis
        }
    }
}
