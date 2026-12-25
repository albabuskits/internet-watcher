package com.netscope.watcher.engine.reconciler

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.data.db.NetScopeDatabase
import com.netscope.watcher.data.db.entity.DataLimitEntity
import com.netscope.watcher.data.repository.AppUsageRepositoryImpl
import com.netscope.watcher.data.repository.NetworkRepositoryImpl
import com.netscope.watcher.domain.model.ActiveNetworkDescriptor
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.MeasurementQuality
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.util.NetworkIdentityHasher
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.collector.DiscoveredUidApp
import com.netscope.watcher.engine.collector.GlobalInterfaceSnapshot
import com.netscope.watcher.engine.collector.InstalledAppsProvider
import com.netscope.watcher.engine.collector.StatsQueryResult
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.collector.UidTrafficCounter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AccountingEngineIntegrationTest {

    private lateinit var db: NetScopeDatabase
    private lateinit var fakeStats: FakeSystemStatsCollector
    private lateinit var fakeProbe: FakeActiveNetworkProbe
    private lateinit var fakeApps: FakeInstalledAppsProvider
    private lateinit var fakeClock: FakeClockSource
    private lateinit var fakeAlerts: FakeAlertNotifier
    private lateinit var engine: AccountingEngine
    private lateinit var networkRepo: NetworkRepositoryImpl
    private lateinit var usageRepo: AppUsageRepositoryImpl

    private val uidYouTube = 10150
    private val uidChrome = 10151
    private val uidSharedGoogle = 10152

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, NetScopeDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        fakeStats = FakeSystemStatsCollector()
        fakeProbe = FakeActiveNetworkProbe()
        fakeApps = FakeInstalledAppsProvider(
            mapOf(
                uidYouTube to DiscoveredUidApp(uidYouTube, "com.google.android.youtube", "YouTube", false, false, listOf("com.google.android.youtube")),
                uidChrome to DiscoveredUidApp(uidChrome, "com.android.chrome", "Chrome", false, false, listOf("com.android.chrome")),
                uidSharedGoogle to DiscoveredUidApp(
                    uidSharedGoogle,
                    "com.google.android.gms",
                    "Google Play services (+1 shared)",
                    true,
                    true,
                    listOf("com.google.android.gms", "com.google.android.gsf")
                )
            )
        )
        fakeClock = FakeClockSource(1_764_500_000_000L) // Fixed deterministic timestamp
        fakeAlerts = FakeAlertNotifier()

        engine = AccountingEngine(
            database = db,
            statsCollector = fakeStats,
            networkProbe = fakeProbe,
            appsProvider = fakeApps,
            clock = fakeClock,
            alertNotifier = fakeAlerts
        )
        networkRepo = NetworkRepositoryImpl(db.networkDao(), db.accountingStateDao())
        usageRepo = AppUsageRepositoryImpl(db.appDao(), db.trafficDao(), fakeStats)
    }

    @After
    fun tearDown() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        db.close()
    }

    private fun wifiDescriptor(ssid: String, bssid: String, security: String = "WPA3-SAE"): ActiveNetworkDescriptor {
        return ActiveNetworkDescriptor(
            networkType = NetworkType.WIFI,
            displayName = ssid,
            rawSsid = ssid,
            bssidMaskedOrHashed = NetworkIdentityHasher.shortBssidSuffix(bssid),
            normalizedBssid = bssid.lowercase(),
            securityType = security,
            stableIdentity = NetworkIdentityHasher.wifiIdentity(ssid, bssid, security),
            isMetered = false,
            isIdentityDegraded = false,
            measurementQuality = MeasurementQuality.EXACT,
            confidenceLevel = ConfidenceLevel.EXACT_SESSION
        )
    }

    private fun mobileDescriptor(slotIndex: Int, subId: Int, carrier: String): ActiveNetworkDescriptor {
        return ActiveNetworkDescriptor(
            networkType = NetworkType.MOBILE,
            displayName = "SIM ${slotIndex + 1} ($carrier)",
            simSlotIndex = slotIndex,
            subscriptionId = subId,
            carrierName = carrier,
            stableIdentity = NetworkIdentityHasher.mobileIdentity(slotIndex, subId),
            isMetered = true,
            isIdentityDegraded = false,
            measurementQuality = MeasurementQuality.EXACT,
            confidenceLevel = ConfidenceLevel.EXACT_SESSION
        )
    }

    @Test
    fun `master acceptance scenario keeps FFRA2, DUN#2, Home_5G, and Mobile SIMs strictly isolated`() = runTest {
        // Pre-install existing system counters (must NOT be assigned to FFRA2!)
        fakeStats.wifiCounters[uidYouTube] = UidTrafficCounter(uidYouTube, 500_000_000L, 20_000_000L)
        fakeStats.wifiCounters[uidChrome] = UidTrafficCounter(uidChrome, 100_000_000L, 10_000_000L)
        fakeStats.mobileCounters[uidYouTube] = UidTrafficCounter(uidYouTube, 50_000_000L, 5_000_000L)

        val ffra2 = wifiDescriptor("FFRA2", "aa:11:22:33:44:01")
        val dun2 = wifiDescriptor("DUN#2", "aa:11:22:33:44:02")
        val home5g = wifiDescriptor("Home_5G", "aa:11:22:33:44:03")
        val sim1 = mobileDescriptor(slotIndex = 0, subId = 1, carrier = "AlphaTel")
        val sim2 = mobileDescriptor(slotIndex = 1, subId = 2, carrier = "BetaMobile")

        // 1. Connect to FFRA2 and seed initial baseline
        fakeProbe.setNetwork(ffra2)
        engine.syncInstalledApps(fakeClock.currentTimeMillis())
        engine.pollNow()

        // Use YouTube (+2 GB DL, +100 MB UL) and Chrome (+300 MB DL, +30 MB UL) on FFRA2
        fakeClock.advanceSeconds(120)
        fakeStats.addWifiTraffic(uidYouTube, rx = 2_000_000_000L, tx = 100_000_000L)
        fakeStats.addWifiTraffic(uidChrome, rx = 300_000_000L, tx = 30_000_000L)
        engine.pollNow()

        // 2. Disconnect FFRA2 -> Connect DUN#2
        fakeClock.advanceSeconds(10)
        fakeProbe.setNetwork(null)
        engine.onNetworkChanged(null)
        fakeClock.advanceSeconds(5)
        fakeProbe.setNetwork(dun2)
        engine.onNetworkChanged(dun2)

        // Use YouTube (+1 GB DL, +50 MB UL) and Chrome (+150 MB DL, +15 MB UL) on DUN#2
        fakeClock.advanceSeconds(180)
        fakeStats.addWifiTraffic(uidYouTube, rx = 1_000_000_000L, tx = 50_000_000L)
        fakeStats.addWifiTraffic(uidChrome, rx = 150_000_000L, tx = 15_000_000L)
        engine.pollNow()

        // 3. Switch to Home_5G -> YouTube (+500 MB DL, +20 MB UL)
        fakeClock.advanceSeconds(15)
        fakeProbe.setNetwork(home5g)
        engine.onNetworkChanged(home5g)
        fakeClock.advanceSeconds(120)
        fakeStats.addWifiTraffic(uidYouTube, rx = 500_000_000L, tx = 20_000_000L)
        engine.pollNow()

        // 4. Switch Wi-Fi -> SIM 1 -> YouTube (+400 MB DL, +30 MB UL)
        fakeClock.advanceSeconds(10)
        fakeProbe.setNetwork(sim1)
        engine.onNetworkChanged(sim1)
        fakeClock.advanceSeconds(90)
        fakeStats.addMobileTraffic(uidYouTube, rx = 400_000_000L, tx = 30_000_000L)
        engine.pollNow()

        // 5. Switch SIM 1 -> SIM 2 -> Chrome (+80 MB DL, +10 MB UL)
        fakeClock.advanceSeconds(10)
        fakeProbe.setNetwork(sim2)
        engine.onNetworkChanged(sim2)
        fakeClock.advanceSeconds(60)
        fakeStats.addMobileTraffic(uidChrome, rx = 80_000_000L, tx = 10_000_000L)
        engine.pollNow()

        // 6. Switch back to FFRA2 -> YouTube (+250 MB DL, +10 MB UL)
        fakeClock.advanceSeconds(10)
        fakeProbe.setNetwork(ffra2)
        engine.onNetworkChanged(ffra2)
        fakeClock.advanceSeconds(60)
        fakeStats.addWifiTraffic(uidYouTube, rx = 250_000_000L, tx = 10_000_000L)
        engine.pollNow()

        // Verify distinct persisted network records
        val allNetworks = networkRepo.observeAllNetworks().first()
        val ffra2Rec = allNetworks.first { it.networkName == "FFRA2" }
        val dun2Rec = allNetworks.first { it.networkName == "DUN#2" }
        val homeRec = allNetworks.first { it.networkName == "Home_5G" }
        val sim1Rec = allNetworks.first { it.simSlotIndex == 0 }
        val sim2Rec = allNetworks.first { it.simSlotIndex == 1 }

        // Check YouTube totals strictly per network filter
        val window = TimeRangeFilter.Custom(0L, fakeClock.currentTimeMillis() + 1000L)

        val ffra2Apps = usageRepo.observeAppsUsage(NetworkFilter.SingleNetwork(ffra2Rec.id), window, SortOrder.HIGHEST_USAGE, "").first()
        val ytFfra2 = ffra2Apps.first { it.app.uid == uidYouTube }
        val chromeFfra2 = ffra2Apps.first { it.app.uid == uidChrome }
        assertEquals(2_250_000_000L, ytFfra2.receivedBytes)
        assertEquals(110_000_000L, ytFfra2.transmittedBytes)
        assertEquals(300_000_000L, chromeFfra2.receivedBytes)

        val dun2Apps = usageRepo.observeAppsUsage(NetworkFilter.SingleNetwork(dun2Rec.id), window, SortOrder.HIGHEST_USAGE, "").first()
        val ytDun2 = dun2Apps.first { it.app.uid == uidYouTube }
        assertEquals(1_000_000_000L, ytDun2.receivedBytes)
        assertEquals(50_000_000L, ytDun2.transmittedBytes)

        val homeApps = usageRepo.observeAppsUsage(NetworkFilter.SingleNetwork(homeRec.id), window, SortOrder.HIGHEST_USAGE, "").first()
        assertEquals(520_000_000L, homeApps.first { it.app.uid == uidYouTube }.totalBytes)

        val sim1Apps = usageRepo.observeAppsUsage(NetworkFilter.SimSlot(0), window, SortOrder.HIGHEST_USAGE, "").first()
        assertEquals(430_000_000L, sim1Apps.first { it.app.uid == uidYouTube }.totalBytes)

        val sim2Apps = usageRepo.observeAppsUsage(NetworkFilter.SimSlot(1), window, SortOrder.HIGHEST_USAGE, "").first()
        assertEquals(90_000_000L, sim2Apps.first { it.app.uid == uidChrome }.totalBytes)

        // Verify FFRA2 had 2 sessions (connected twice without losing history)
        assertEquals(2, ffra2Rec.sessionCount)

        // Verify per-app breakdown lists all networks independently
        val ytApp = ytFfra2.app
        val ytBreakdown = usageRepo.observeAppNetworkBreakdown(ytApp.id, window).first()
        assertEquals(4, ytBreakdown.size) // FFRA2, DUN#2, Home_5G, SIM 1
    }

    @Test
    fun `two networks sharing identical SSID with different BSSIDs stay separate and disambiguate`() = runTest {
        val router1 = wifiDescriptor("CafeWiFi", "10:20:30:40:50:01")
        val router2 = wifiDescriptor("CafeWiFi", "aa:bb:cc:dd:ee:02")

        fakeProbe.setNetwork(router1)
        engine.pollNow()
        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 100_000L, tx = 10_000L)
        engine.pollNow()

        fakeClock.advanceSeconds(5)
        fakeProbe.setNetwork(router2)
        engine.onNetworkChanged(router2)
        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 200_000L, tx = 20_000L)
        engine.pollNow()

        val networks = networkRepo.observeAllNetworks().first().filter { it.rawSsid == "CafeWiFi" }
        assertEquals(2, networks.size)
        assertTrue(networks.any { it.networkName == "CafeWiFi" && it.totalBytes == 110_000L })
        assertTrue(networks.any { it.networkName == "CafeWiFi (ee:02)" && it.totalBytes == 220_000L })
    }

    @Test
    fun `device reboot isolates unattributed gap traffic instead of blaming new SSID`() = runTest {
        val ffra2 = wifiDescriptor("FFRA2", "aa:11:22:33:44:01")
        val dun2 = wifiDescriptor("DUN#2", "aa:11:22:33:44:02")

        fakeProbe.setNetwork(ffra2)
        engine.pollNow()

        // Simulate reboot: elapsedRealtime drops from 500_000ms to 20_000ms while user switched to DUN#2
        fakeClock.simulateReboot(wallAdvanceMs = 600_000L, newElapsedMs = 20_000L)
        fakeStats.addWifiTraffic(uidChrome, rx = 50_000_000L, tx = 2_000_000L)
        fakeProbe.setNetwork(dun2)
        engine.pollNow()

        val networks = networkRepo.observeAllNetworks().first()
        val gapBucket = networks.firstOrNull { it.isUnattributedBucket && it.networkType == NetworkType.WIFI }
        assertNotNull(gapBucket)
        assertEquals(52_000_000L, gapBucket!!.totalBytes)

        // DUN#2 itself must have 0 bytes until actual traffic occurs on DUN#2 post-reboot!
        val dun2Record = networks.first { it.networkName == "DUN#2" }
        assertEquals(0L, dun2Record.totalBytes)
    }

    @Test
    fun `counter reset and missing permission never corrupt or fabricate totals`() = runTest {
        val ffra2 = wifiDescriptor("FFRA2", "aa:11:22:33:44:01")
        fakeProbe.setNetwork(ffra2)
        engine.pollNow()

        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 10_000_000L, tx = 1_000_000L)
        engine.pollNow()

        // Counter drops abruptly (OS bucket reset/expiration)
        fakeClock.advanceSeconds(30)
        fakeStats.wifiCounters[uidYouTube] = UidTrafficCounter(uidYouTube, rxBytes = 500L, txBytes = 100L)
        engine.pollNow()

        // Subsequent real traffic resumes cleanly from 500/100
        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 2_000_000L, tx = 500_000L)
        engine.pollNow()

        val networks = networkRepo.observeAllNetworks().first()
        val ffra2Rec = networks.first { it.networkName == "FFRA2" }
        assertEquals(13_500_000L, ffra2Rec.totalBytes)

        // Revoking usage permission yields no crashes or phantom usage
        fakeStats.usageGranted = false
        fakeClock.advanceSeconds(30)
        engine.pollNow()
        assertEquals(13_500_000L, networkRepo.getNetworkById(ffra2Rec.id)?.id?.let {
            networkRepo.observeNetwork(it).first()?.totalBytes
        })
    }

    @Test
    fun `shared UID attribution and data limit alerts work accurately without spam`() = runTest {
        val ffra2 = wifiDescriptor("FFRA2", "aa:11:22:33:44:01")
        fakeProbe.setNetwork(ffra2)
        engine.syncInstalledApps(fakeClock.currentTimeMillis())
        engine.pollNow()

        val ffra2Id = networkRepo.observeAllNetworks().first().first { it.networkName == "FFRA2" }.id
        db.dataLimitDao().upsertLimit(
            DataLimitEntity(
                networkId = ffra2Id,
                appId = null,
                targetLabel = "FFRA2 Limit",
                limitBytes = 100_000_000L,
                warningPercentage = 80,
                criticalPercentage = 95,
                enabled = true
            )
        )

        // 85 MB -> triggers WARNING once
        fakeClock.advanceSeconds(60)
        fakeStats.addWifiTraffic(uidSharedGoogle, rx = 80_000_000L, tx = 5_000_000L)
        engine.pollNow()
        assertEquals(1, fakeAlerts.alerts.size)
        assertEquals("WARNING", fakeAlerts.alerts.last().second)

        // 88 MB -> still WARNING, no duplicate notification
        fakeClock.advanceSeconds(60)
        fakeStats.addWifiTraffic(uidSharedGoogle, rx = 3_000_000L, tx = 0L)
        engine.pollNow()
        assertEquals(1, fakeAlerts.alerts.size)

        // 97 MB -> crosses CRITICAL
        fakeClock.advanceSeconds(60)
        fakeStats.addWifiTraffic(uidSharedGoogle, rx = 9_000_000L, tx = 0L)
        engine.pollNow()
        assertEquals(2, fakeAlerts.alerts.size)
        assertEquals("CRITICAL", fakeAlerts.alerts.last().second)

        // Verify shared UID metadata
        val apps = usageRepo.observeAppsUsage(
            NetworkFilter.SingleNetwork(ffra2Id),
            TimeRangeFilter.Custom(0L, fakeClock.currentTimeMillis() + 1000L),
            SortOrder.HIGHEST_USAGE,
            ""
        ).first()
        val gms = apps.first { it.app.uid == uidSharedGoogle }
        assertTrue(gms.app.isSharedUid)
        assertEquals(listOf("com.google.android.gms", "com.google.android.gsf"), gms.app.sharedPackages)
        assertFalse(apps.isEmpty())
    }

    @Test
    fun `offline polls count zero bytes and absorb counter drift before reconnecting`() = runTest {
        val ffra2 = wifiDescriptor("FFRA2", "aa:11:22:33:44:01")
        fakeProbe.setNetwork(ffra2)
        engine.pollNow()

        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 500_000L, tx = 50_000L)
        engine.pollNow()

        // Turn Wi-Fi and Mobile Data OFF
        fakeClock.advanceSeconds(5)
        fakeProbe.setNetwork(null)
        engine.onNetworkChanged(null)

        // Simulate stray OS / control-plane / local counter ticks while completely offline
        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 250_000L, tx = 25_000L)
        fakeStats.addMobileTraffic(uidChrome, rx = 100_000L, tx = 10_000L)
        engine.pollNow()

        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidChrome, rx = 80_000L, tx = 5_000L)
        engine.pollNow()

        // Total must remain strictly 550_000 and no Unattributed bucket should be created!
        val offlineNetworks = networkRepo.observeAllNetworks().first()
        assertEquals(550_000L, offlineNetworks.sumOf { it.totalBytes })
        assertTrue(offlineNetworks.none { it.isUnattributedBucket })

        // Reconnect to Wi-Fi: stray offline drift must NOT be dumped onto FFRA2
        fakeClock.advanceSeconds(10)
        fakeProbe.setNetwork(ffra2)
        engine.onNetworkChanged(ffra2)
        engine.pollNow()
        assertEquals(550_000L, networkRepo.observeAllNetworks().first().sumOf { it.totalBytes })

        // Only genuinely new online traffic should be counted
        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 200_000L, tx = 0L)
        engine.pollNow()
        assertEquals(750_000L, networkRepo.observeAllNetworks().first().first { it.networkName == "FFRA2" }.totalBytes)
    }

    @Test
    fun `inactive transport ticks while connected to wifi are not counted`() = runTest {
        val ffra2 = wifiDescriptor("FFRA2", "aa:11:22:33:44:01")
        fakeProbe.setNetwork(ffra2)
        engine.pollNow()

        // Mobile Data is off; simulate stray mobile IMS/carrier tick while on Wi-Fi
        fakeClock.advanceSeconds(30)
        fakeStats.addWifiTraffic(uidYouTube, rx = 300_000L, tx = 0L)
        fakeStats.addMobileTraffic(uidChrome, rx = 120_000L, tx = 20_000L)
        engine.pollNow()

        val networks = networkRepo.observeAllNetworks().first()
        assertEquals(300_000L, networks.sumOf { it.totalBytes })
        assertTrue(networks.none { it.networkType == NetworkType.MOBILE })
    }

    private class FakeSystemStatsCollector : SystemStatsCollector {
        var usageGranted = true
        val wifiCounters = LinkedHashMap<Int, UidTrafficCounter>()
        val mobileCounters = LinkedHashMap<Int, UidTrafficCounter>()

        fun addWifiTraffic(uid: Int, rx: Long, tx: Long) {
            val prev = wifiCounters[uid] ?: UidTrafficCounter(uid, 0L, 0L)
            wifiCounters[uid] = UidTrafficCounter(uid, prev.rxBytes + rx, prev.txBytes + tx)
        }

        fun addMobileTraffic(uid: Int, rx: Long, tx: Long) {
            val prev = mobileCounters[uid] ?: UidTrafficCounter(uid, 0L, 0L)
            mobileCounters[uid] = UidTrafficCounter(uid, prev.rxBytes + rx, prev.txBytes + tx)
        }

        override fun hasUsageStatsPermission(): Boolean = usageGranted

        override fun queryUidSummary(transportKind: TransportKind, startMillis: Long, endMillis: Long): StatsQueryResult {
            if (!usageGranted) {
                return StatsQueryResult(transportKind, startMillis, endMillis, emptyMap(), false, "Denied")
            }
            val source = if (transportKind == TransportKind.WIFI) wifiCounters else mobileCounters
            return StatsQueryResult(transportKind, startMillis, endMillis, source.toMap(), true)
        }

        override fun queryDeviceSummaryTotal(transportKind: TransportKind, startMillis: Long, endMillis: Long): Pair<Long, Long>? {
            if (!usageGranted) return null
            val source = if (transportKind == TransportKind.WIFI) wifiCounters else mobileCounters
            return source.values.sumOf { it.rxBytes } to source.values.sumOf { it.txBytes }
        }

        override fun readGlobalInterfaceSnapshot(nowMillis: Long): GlobalInterfaceSnapshot {
            val wRx = wifiCounters.values.sumOf { it.rxBytes }
            val wTx = wifiCounters.values.sumOf { it.txBytes }
            val mRx = mobileCounters.values.sumOf { it.rxBytes }
            val mTx = mobileCounters.values.sumOf { it.txBytes }
            return GlobalInterfaceSnapshot(wRx + mRx, wTx + mTx, mRx, mTx, nowMillis)
        }
    }

    private class FakeActiveNetworkProbe : ActiveNetworkProbe {
        private val state = MutableStateFlow<ActiveNetworkDescriptor?>(null)
        override val activeNetwork: StateFlow<ActiveNetworkDescriptor?> = state
        fun setNetwork(descriptor: ActiveNetworkDescriptor?) { state.value = descriptor }
        override fun startObserving() {}
        override fun stopObserving() {}
        override fun refreshNow(): ActiveNetworkDescriptor? = state.value
        override fun isVpnCurrentlyActive(): Boolean = false
        override fun getActiveSimSlotCount(): Int = 2
    }

    private class FakeInstalledAppsProvider(
        private val map: Map<Int, DiscoveredUidApp>
    ) : InstalledAppsProvider {
        override fun getAllAppsByUid(): Map<Int, DiscoveredUidApp> = map
        override fun resolveUid(uid: Int): DiscoveredUidApp = map[uid] ?: DiscoveredUidApp(
            uid, "uid:$uid", "UID $uid", true, false, emptyList()
        )
    }

    private class FakeClockSource(private var wallMs: Long) : SystemClockSource {
        private var elapsedMs: Long = 100_000L
        fun advanceSeconds(seconds: Long) {
            wallMs += seconds * 1000L
            elapsedMs += seconds * 1000L
        }
        fun simulateReboot(wallAdvanceMs: Long, newElapsedMs: Long) {
            wallMs += wallAdvanceMs
            elapsedMs = newElapsedMs
        }
        override fun currentTimeMillis(): Long = wallMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun zoneId(): ZoneId = ZoneId.of("UTC")
    }

    private class FakeAlertNotifier : AlertNotifier {
        val alerts = mutableListOf<Pair<String, String>>()
        override fun notifyDataLimit(limitId: Long, targetLabel: String, alertLevel: String, usedBytes: Long, limitBytes: Long) {
            alerts += targetLabel to alertLevel
        }
    }
}
