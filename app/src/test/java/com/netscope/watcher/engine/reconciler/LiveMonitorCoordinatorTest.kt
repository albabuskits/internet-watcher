package com.netscope.watcher.engine.reconciler

import android.app.Notification
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.data.db.NetScopeDatabase
import com.netscope.watcher.data.db.entity.AppEntity
import com.netscope.watcher.data.db.entity.NetworkEntity
import com.netscope.watcher.data.db.entity.NetworkSessionEntity
import com.netscope.watcher.data.db.entity.TrafficSnapshotEntity
import com.netscope.watcher.data.repository.AppUsageRepositoryImpl
import com.netscope.watcher.domain.model.ActiveNetworkDescriptor
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.MeasurementQuality
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TrafficSource
import com.netscope.watcher.domain.util.NetworkIdentityHasher
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.collector.GlobalInterfaceSnapshot
import com.netscope.watcher.engine.collector.StatsQueryResult
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.notification.NetScopeNotificationManager
import com.netscope.watcher.notification.StatusBarSpeedIconRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LiveMonitorCoordinatorTest {

    private lateinit var db: NetScopeDatabase
    private lateinit var fakeProbe: StubActiveNetworkProbe
    private lateinit var fakeStats: StubSystemStatsCollector
    private lateinit var coordinator: LiveMonitorCoordinator
    private lateinit var notificationManager: NetScopeNotificationManager
    private var appId: Long = 0L

    @Before
    fun setup() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, NetScopeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fakeProbe = StubActiveNetworkProbe()
        fakeStats = StubSystemStatsCollector()
        val usageRepo = AppUsageRepositoryImpl(db.appDao(), db.trafficDao(), fakeStats)
        coordinator = LiveMonitorCoordinator(
            statsCollector = fakeStats,
            networkProbe = fakeProbe,
            networkDao = db.networkDao(),
            trafficDao = db.trafficDao(),
            appUsageRepository = usageRepo
        )
        notificationManager = NetScopeNotificationManager(context, StatusBarSpeedIconRenderer())

        appId = db.appDao().insertApp(
            AppEntity(
                packageName = "com.example.app",
                applicationName = "Example",
                uid = 10001,
                iconReference = "com.example.app",
                isSystemApp = false,
                isSharedUid = false,
                sharedPackagesJson = "[]",
                firstSeen = System.currentTimeMillis()
            )
        )
    }

    @After
    fun tearDown() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        db.close()
    }

    private fun wifiDescriptor(
        ssid: String?,
        bssid: String? = null,
        security: String = "WPA2-PSK"
    ): ActiveNetworkDescriptor = ActiveNetworkDescriptor(
        networkType = NetworkType.WIFI,
        displayName = ssid ?: "Unknown Wi-Fi Network",
        rawSsid = ssid,
        bssidMaskedOrHashed = NetworkIdentityHasher.shortBssidSuffix(bssid),
        normalizedBssid = bssid?.lowercase(),
        securityType = security,
        stableIdentity = NetworkIdentityHasher.wifiIdentity(ssid, bssid, security),
        isIdentityDegraded = ssid == null,
        measurementQuality = if (ssid == null) MeasurementQuality.REDACTED_SSID else MeasurementQuality.EXACT,
        confidenceLevel = if (ssid == null) ConfidenceLevel.ESTIMATED_AGGREGATE else ConfidenceLevel.EXACT_SESSION
    )

    private fun mobileDescriptor(simSlotIndex: Int, subId: Int, carrier: String): ActiveNetworkDescriptor =
        ActiveNetworkDescriptor(
            networkType = NetworkType.MOBILE,
            displayName = "SIM ${simSlotIndex + 1} ($carrier)",
            simSlotIndex = simSlotIndex,
            subscriptionId = subId,
            carrierName = carrier,
            stableIdentity = NetworkIdentityHasher.mobileIdentity(simSlotIndex, subId)
        )

    private suspend fun insertNetworkAndSnapshot(
        name: String,
        rawSsid: String?,
        networkType: NetworkType,
        stableIdentity: String,
        simSlotIndex: Int? = null,
        timestamp: Long,
        rxBytes: Long,
        txBytes: Long,
        openSession: Boolean = false
    ): Long {
        val now = System.currentTimeMillis()
        val netId = db.networkDao().insertNetwork(
            NetworkEntity(
                networkName = name,
                rawSsid = rawSsid,
                networkType = networkType.name,
                simSlotIndex = simSlotIndex,
                stableIdentity = stableIdentity,
                firstSeen = timestamp,
                lastSeen = now
            )
        )
        val sessionId = db.networkDao().insertSession(
            NetworkSessionEntity(
                networkId = netId,
                startTime = timestamp,
                endTime = if (openSession) null else timestamp + 60_000L,
                connectionType = networkType.name,
                measurementQuality = MeasurementQuality.EXACT.name
            )
        )
        db.trafficDao().insertSnapshots(
            listOf(
                TrafficSnapshotEntity(
                    appId = appId,
                    networkId = netId,
                    sessionId = sessionId,
                    timestamp = timestamp,
                    receivedBytes = rxBytes,
                    transmittedBytes = txBytes,
                    source = TrafficSource.NETWORK_STATS_MANAGER.name,
                    confidenceLevel = ConfidenceLevel.EXACT_SESSION.name
                )
            )
        )
        return netId
    }

    @Test
    fun `aggregates usage across routers sharing the same SSID and switches immediately on Wi-Fi change`() = runTest {
        val now = System.currentTimeMillis()
        val (todayStart, _) = TimeRangeFilter.Today.resolveRange(now)
        val todayTs = now
        val yesterdayTs = todayStart - 3_600_000L

        val ssha24 = wifiDescriptor("ssha", "aa:bb:cc:dd:ee:01")
        val ssha5g = wifiDescriptor("ssha", "aa:bb:cc:dd:ee:02")
        val office = wifiDescriptor("office", "11:22:33:44:55:01")

        // Two routers with SSID "ssha" (one today + one today + one yesterday)
        val ssha24Id = insertNetworkAndSnapshot(
            name = "ssha",
            rawSsid = "ssha",
            networkType = NetworkType.WIFI,
            stableIdentity = ssha24.stableIdentity,
            timestamp = todayTs,
            rxBytes = 600L,
            txBytes = 400L, // 1000 today
            openSession = true
        )
        insertNetworkAndSnapshot(
            name = "ssha (ee:02)",
            rawSsid = "ssha",
            networkType = NetworkType.WIFI,
            stableIdentity = ssha5g.stableIdentity,
            timestamp = todayTs,
            rxBytes = 300L,
            txBytes = 200L // 500 today
        )
        db.trafficDao().insertSnapshots(
            listOf(
                TrafficSnapshotEntity(
                    appId = appId,
                    networkId = ssha24Id,
                    sessionId = null,
                    timestamp = yesterdayTs,
                    receivedBytes = 2_000L,
                    transmittedBytes = 500L, // 2500 yesterday
                    source = TrafficSource.NETWORK_STATS_MANAGER.name,
                    confidenceLevel = ConfidenceLevel.EXACT_SESSION.name
                )
            )
        )

        // Separate Wi-Fi SSID "office"
        insertNetworkAndSnapshot(
            name = "office",
            rawSsid = "office",
            networkType = NetworkType.WIFI,
            stableIdentity = office.stableIdentity,
            timestamp = todayTs,
            rxBytes = 100L,
            txBytes = 50L // 150 today
        )

        // Connected to ssha (2.4GHz router) -> sees combined usage of BOTH "ssha" routers
        fakeProbe.emit(ssha24)
        coordinator.refreshActiveNetworkUsageNow()
        var state = coordinator.liveState.value
        assertEquals(1_500L, state.activeNetworkTodayBytes)
        assertEquals(4_000L, state.activeNetworkTotalBytes)
        assertEquals(1_000L, state.activeNetworkSessionBytes)
        assertEquals(1_650L, state.todayWifiBytes)

        // Switch to "office" -> immediately reflects office usage and clears stale ssha session bytes
        fakeProbe.emit(office)
        coordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
        state = coordinator.liveState.value
        assertEquals(150L, state.activeNetworkTodayBytes)
        assertEquals(150L, state.activeNetworkTotalBytes)
        assertEquals(0L, state.activeNetworkSessionBytes)
    }

    @Test
    fun `shows per-SIM usage on mobile and clears active usage when disconnected`() = runTest {
        val now = System.currentTimeMillis()
        val (todayStart, _) = TimeRangeFilter.Today.resolveRange(now)
        val todayTs = now
        val yesterdayTs = todayStart - 3_600_000L

        val sim1 = mobileDescriptor(simSlotIndex = 0, subId = 1, carrier = "CarrierA")
        val sim2 = mobileDescriptor(simSlotIndex = 1, subId = 2, carrier = "CarrierB")

        val sim1Id = insertNetworkAndSnapshot(
            name = "SIM 1 (CarrierA)",
            rawSsid = null,
            networkType = NetworkType.MOBILE,
            stableIdentity = sim1.stableIdentity,
            simSlotIndex = 0,
            timestamp = todayTs,
            rxBytes = 400L,
            txBytes = 100L
        )
        db.trafficDao().insertSnapshots(
            listOf(
                TrafficSnapshotEntity(
                    appId = appId,
                    networkId = sim1Id,
                    sessionId = null,
                    timestamp = yesterdayTs,
                    receivedBytes = 1_000L,
                    transmittedBytes = 0L,
                    source = TrafficSource.NETWORK_STATS_MANAGER.name,
                    confidenceLevel = ConfidenceLevel.EXACT_SESSION.name
                )
            )
        )
        insertNetworkAndSnapshot(
            name = "SIM 2 (CarrierB)",
            rawSsid = null,
            networkType = NetworkType.MOBILE,
            stableIdentity = sim2.stableIdentity,
            simSlotIndex = 1,
            timestamp = todayTs,
            rxBytes = 80L,
            txBytes = 20L
        )

        fakeProbe.emit(sim1)
        coordinator.refreshActiveNetworkUsageNow()
        assertEquals(500L, coordinator.liveState.value.activeNetworkTodayBytes)
        assertEquals(1_500L, coordinator.liveState.value.activeNetworkTotalBytes)

        fakeProbe.emit(sim2)
        coordinator.refreshActiveNetworkUsageNow()
        assertEquals(100L, coordinator.liveState.value.activeNetworkTodayBytes)
        assertEquals(100L, coordinator.liveState.value.activeNetworkTotalBytes)

        fakeProbe.emit(null)
        coordinator.refreshActiveNetworkUsageNow()
        assertEquals(0L, coordinator.liveState.value.activeNetworkTodayBytes)
        assertEquals(0L, coordinator.liveState.value.activeNetworkTotalBytes)
        assertEquals(0L, coordinator.liveState.value.activeNetworkSessionBytes)
        assertEquals(600L, coordinator.liveState.value.todayMobileBytes)
    }

    @Test
    fun `notification formats connected SSID today and all-time usage clearly`() {
        val connected = notificationManager.buildLiveMonitorNotification(
            networkName = "ssha",
            downloadBps = 1_024L * 1024L,
            uploadBps = 256L * 1024L,
            speedUnit = SpeedUnit.BYTES,
            todayWifiBytes = 2L * 1024L * 1024L * 1024L,
            todayMobileBytes = 512L * 1024L * 1024L,
            sessionBytes = 256L * 1024L * 1024L,
            activeNetworkTodayBytes = 1_024L * 1024L * 1024L,
            activeNetworkTotalBytes = 5L * 1024L * 1024L * 1024L,
            isConnected = true
        )
        val title = connected.extras.getString(Notification.EXTRA_TITLE).orEmpty()
        val text = connected.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        val bigText = connected.extras.getString(Notification.EXTRA_BIG_TEXT).orEmpty()

        assertTrue(title.contains("ssha"))
        assertTrue(text.contains("ssha: 1.00 GB"))
        assertTrue(bigText.contains("ssha — Today: 1.00 GB"))
        assertTrue(bigText.contains("All-time: 5.00 GB"))
        assertTrue(bigText.contains("Session: 256 MB"))

        val disconnected = notificationManager.buildLiveMonitorNotification(
            networkName = "Disconnected",
            downloadBps = 0L,
            uploadBps = 0L,
            todayWifiBytes = 2L * 1024L * 1024L * 1024L,
            todayMobileBytes = 512L * 1024L * 1024L,
            isConnected = false
        )
        val discText = disconnected.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        val discBigText = disconnected.extras.getString(Notification.EXTRA_BIG_TEXT).orEmpty()
        assertFalse(discText.contains("Disconnected:"))
        assertTrue(discText.contains("Wi-Fi 2.00 GB | Mob 512 MB"))
        assertTrue(discBigText.contains("No active network"))
    }

    @Test
    fun `emits zero speed when disconnected even if global interface counters keep rising`() = runTest {
        fakeProbe.emit(null)
        fakeStats.nextSnapshot = GlobalInterfaceSnapshot(10_000L, 5_000L, 1_000L, 500L, 1_000L)
        coordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
        assertEquals(0L, coordinator.liveState.value.downloadBytesPerSec)
        assertEquals(0L, coordinator.liveState.value.uploadBytesPerSec)

        fakeStats.nextSnapshot = GlobalInterfaceSnapshot(500_000L, 250_000L, 50_000L, 25_000L, 2_000L)
        coordinator.sampleSpeedAndRefreshState(includeAppRefresh = false)
        assertEquals(0L, coordinator.liveState.value.downloadBytesPerSec)
        assertEquals(0L, coordinator.liveState.value.uploadBytesPerSec)
    }

    private class StubActiveNetworkProbe : ActiveNetworkProbe {
        private val flow = MutableStateFlow<ActiveNetworkDescriptor?>(null)
        override val activeNetwork: StateFlow<ActiveNetworkDescriptor?> = flow
        fun emit(descriptor: ActiveNetworkDescriptor?) {
            flow.value = descriptor
        }
        override fun startObserving() {}
        override fun stopObserving() {}
        override fun restartObserving() {}
        override fun refreshNow(): ActiveNetworkDescriptor? = flow.value
        override fun isVpnCurrentlyActive(): Boolean = false
        override fun getActiveSimSlotCount(): Int = 2
    }

    private class StubSystemStatsCollector : SystemStatsCollector {
        var nextSnapshot: GlobalInterfaceSnapshot? = null
        override fun hasUsageStatsPermission(): Boolean = true
        override fun queryUidSummary(
            transportKind: TransportKind,
            startMillis: Long,
            endMillis: Long
        ): StatsQueryResult = StatsQueryResult(
            transportKind = transportKind,
            startMillis = startMillis,
            endMillis = endMillis,
            countersByUid = emptyMap(),
            permissionGranted = true
        )
        override fun queryDeviceSummaryTotal(
            transportKind: TransportKind,
            startMillis: Long,
            endMillis: Long
        ): Pair<Long, Long>? = 0L to 0L
        override fun readGlobalInterfaceSnapshot(nowMillis: Long): GlobalInterfaceSnapshot =
            nextSnapshot ?: GlobalInterfaceSnapshot(
                totalRxBytes = 0L,
                totalTxBytes = 0L,
                mobileRxBytes = 0L,
                mobileTxBytes = 0L,
                timestampMillis = nowMillis
            )
    }
}
