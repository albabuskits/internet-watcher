package com.netscope.watcher.worker

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.domain.model.DownloadProgress
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.model.UpdateInfo
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.repository.UpdateRepository
import com.netscope.watcher.notification.NetScopeNotificationManager
import com.netscope.watcher.notification.StatusBarSpeedIconRenderer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppUpdateCheckerTest {

    private lateinit var context: Context
    private lateinit var app: Application
    private lateinit var notificationManager: NetScopeNotificationManager
    private lateinit var sysManager: NotificationManager
    private lateinit var fakeUpdateRepo: FakeUpdateRepository
    private lateinit var fakePrefs: FakePreferencesRepository
    private lateinit var checker: AppUpdateChecker

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        app = context as Application
        sysManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager = NetScopeNotificationManager(context, StatusBarSpeedIconRenderer())
        fakeUpdateRepo = FakeUpdateRepository()
        fakePrefs = FakePreferencesRepository()
        checker = AppUpdateChecker(fakeUpdateRepo, fakePrefs, notificationManager)
    }

    @Test
    fun `does not persist lastNotifiedUpdateVersion when notification permission is denied`() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        fakeUpdateRepo.nextRelease = UpdateInfo(
            versionName = "1.12.0",
            downloadUrl = "https://example.com/netscope.apk",
            releaseUrl = "https://example.com/release",
            notes = "Release notes",
            apkSizeBytes = 2_500_000L
        )

        val deniedResult = checker.checkForUpdate(
            force = true,
            repostIfNotActive = true,
            nowMillis = 10_000L,
            installedVersion = "1.11.0"
        )
        assertNotNull(deniedResult)
        assertFalse(deniedResult!!.notificationPosted)
        assertTrue(deniedResult.notificationsBlocked)
        assertNull(fakePrefs.lastNotified.value)

        // Once the user grants permission, the exact same version must notify immediately.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val grantedResult = checker.checkForUpdate(
            force = true,
            repostIfNotActive = true,
            nowMillis = 20_000L,
            installedVersion = "1.11.0"
        )
        assertNotNull(grantedResult)
        assertTrue(grantedResult!!.notificationPosted)
        assertFalse(grantedResult.notificationsBlocked)
        assertEquals("1.12.0", fakePrefs.lastNotified.value)

        val channel = sysManager.getNotificationChannel(NetScopeNotificationManager.CHANNEL_APP_UPDATES)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    }

    @Test
    fun `respects 30 minute throttle and retries when fetch fails`() = runTest {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        fakeUpdateRepo.nextRelease = null

        val t0 = 1_764_500_000_000L
        val offlineResult = checker.checkForUpdate(
            force = false,
            nowMillis = t0,
            installedVersion = "1.11.0"
        )
        assertNull(offlineResult)
        assertEquals(0L, fakePrefs.lastCheck.value)

        fakeUpdateRepo.nextRelease = UpdateInfo(
            versionName = "1.12.0",
            downloadUrl = "https://example.com/netscope.apk",
            releaseUrl = "https://example.com/release",
            notes = ""
        )
        val firstOnline = checker.checkForUpdate(
            force = false,
            nowMillis = t0 + 100_000L,
            installedVersion = "1.11.0"
        )
        assertNotNull(firstOnline)
        assertTrue(firstOnline!!.notificationPosted)
        assertEquals(t0 + 100_000L, fakePrefs.lastCheck.value)

        // 10 minutes later: throttled.
        val throttled = checker.checkForUpdate(
            force = false,
            nowMillis = t0 + 100_000L + 10 * 60 * 1000L,
            installedVersion = "1.11.0"
        )
        assertNull(throttled)
    }

    private class FakeUpdateRepository : UpdateRepository {
        var nextRelease: UpdateInfo? = null
        override suspend fun fetchLatestRelease(): UpdateInfo? = nextRelease
        override suspend fun downloadApk(info: UpdateInfo, onProgress: (DownloadProgress) -> Unit): File =
            throw UnsupportedOperationException()
    }

    private class FakePreferencesRepository : PreferencesRepository {
        val lastNotified = MutableStateFlow<String?>(null)
        val lastCheck = MutableStateFlow(0L)

        override val selectedNetworkFilter: Flow<NetworkFilter> = MutableStateFlow(NetworkFilter.AllNetworks)
        override val themeMode: Flow<ThemeMode> = MutableStateFlow(ThemeMode.DARK)
        override val speedUnit: Flow<SpeedUnit> = MutableStateFlow(SpeedUnit.BYTES)
        override val liveNotificationEnabled: Flow<Boolean> = MutableStateFlow(true)
        override val onboardingCompleted: Flow<Boolean> = MutableStateFlow(true)
        override val pollingIntervalSeconds: Flow<Int> = MutableStateFlow(30)
        override val lastNotifiedUpdateVersion: Flow<String?> = lastNotified
        override val lastUpdateCheckMillis: Flow<Long> = lastCheck
        override val vpnFirewallEnabled: Flow<Boolean> = MutableStateFlow(false)
        override val blockedAppPackages: Flow<Set<String>> = MutableStateFlow(emptySet())
        override val telemetryOptIn: Flow<Boolean> = MutableStateFlow(false)
        override val telemetryInstallId: Flow<String?> = MutableStateFlow(null)
        override val lastTelemetryPingMillis: Flow<Long> = MutableStateFlow(0L)

        override suspend fun setSelectedNetworkFilter(filter: NetworkFilter) {}
        override suspend fun setThemeMode(mode: ThemeMode) {}
        override suspend fun setSpeedUnit(unit: SpeedUnit) {}
        override suspend fun setLiveNotificationEnabled(enabled: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setPollingIntervalSeconds(seconds: Int) {}
        override suspend fun setLastNotifiedUpdateVersion(version: String) {
            lastNotified.value = version
        }
        override suspend fun setLastUpdateCheckMillis(timestampMillis: Long) {
            lastCheck.value = timestampMillis
        }
        override suspend fun setVpnFirewallEnabled(enabled: Boolean) {}
        override suspend fun setAppsBlocked(packageNames: Collection<String>, blocked: Boolean) {}
        override suspend fun clearBlockedApps() {}
        override suspend fun setTelemetryOptIn(enabled: Boolean) {}
        override suspend fun getOrCreateTelemetryInstallId(): String = "00000000-0000-0000-0000-000000000001"
        override suspend fun setLastTelemetryPingMillis(timestampMillis: Long) {}
    }
}
