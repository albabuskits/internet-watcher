package com.netscope.watcher.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.repository.PreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
}
