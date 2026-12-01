package com.netscope.watcher.engine.collector

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.MeasurementQuality
import com.netscope.watcher.domain.model.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidActiveNetworkProbeTest {

    private lateinit var app: Application
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var wifiManager: WifiManager
    private lateinit var locationManager: LocationManager
    private lateinit var probe: AndroidActiveNetworkProbe

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        connectivityManager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        wifiManager = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager

        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        )
        shadowOf(locationManager).setLocationEnabled(true)

        probe = AndroidActiveNetworkProbe(app)
    }

    @Test
    fun `resolves real SSID from WifiManager when getNetworkCapabilities returns redacted WifiInfo`() {
        val redactedWifiInfo = WifiInfo.Builder()
            .setSsid(WifiManager.UNKNOWN_SSID.toByteArray(Charsets.UTF_8))
            .setBssid("02:00:00:00:00:00")
            .build()

        val realWifiInfo = WifiInfo.Builder()
            .setSsid("FFRA2".toByteArray(Charsets.UTF_8))
            .setBssid("aa:11:22:33:44:01")
            .build()

        installActiveWifiCapabilities(redactedWifiInfo)
        shadowOf(wifiManager).setConnectionInfo(realWifiInfo)

        val descriptor = probe.refreshNow()

        assertNotNull(descriptor)
        assertEquals(NetworkType.WIFI, descriptor!!.networkType)
        assertEquals("FFRA2", descriptor.displayName)
        assertEquals("FFRA2", descriptor.rawSsid)
        assertEquals("aa:11:22:33:44:01", descriptor.normalizedBssid)
        assertFalse(descriptor.isIdentityDegraded)
        assertEquals(MeasurementQuality.EXACT, descriptor.measurementQuality)
        assertEquals(ConfidenceLevel.EXACT_SESSION, descriptor.confidenceLevel)
    }

    @Test
    fun `switching between FFRA2 and DUN#2 produces separate stable identities even with redacted NetworkCapabilities`() {
        val redacted = WifiInfo.Builder()
            .setSsid(WifiManager.UNKNOWN_SSID.toByteArray(Charsets.UTF_8))
            .build()
        installActiveWifiCapabilities(redacted)

        shadowOf(wifiManager).setConnectionInfo(
            WifiInfo.Builder()
                .setSsid("FFRA2".toByteArray(Charsets.UTF_8))
                .setBssid("aa:11:22:33:44:01")
                .build()
        )
        val first = probe.refreshNow()!!

        shadowOf(wifiManager).setConnectionInfo(
            WifiInfo.Builder()
                .setSsid("DUN#2".toByteArray(Charsets.UTF_8))
                .setBssid("aa:11:22:33:44:02")
                .build()
        )
        val second = probe.refreshNow()!!

        assertEquals("FFRA2", first.displayName)
        assertEquals("DUN#2", second.displayName)
        assertNotEquals(first.stableIdentity, second.stableIdentity)
    }

    @Test
    fun `reports actionable note when Fine Location permission is missing`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val redacted = WifiInfo.Builder()
            .setSsid(WifiManager.UNKNOWN_SSID.toByteArray(Charsets.UTF_8))
            .build()
        installActiveWifiCapabilities(redacted)
        shadowOf(wifiManager).setConnectionInfo(redacted)

        val descriptor = probe.refreshNow()!!

        assertEquals("Unknown Wi-Fi Network", descriptor.displayName)
        assertTrue(descriptor.isIdentityDegraded)
        assertEquals(MeasurementQuality.REDACTED_SSID, descriptor.measurementQuality)
        assertTrue(descriptor.qualityNotes?.contains("Precise (Fine) Location", ignoreCase = true) == true)
    }

    @Test
    fun `reports actionable note when system Location toggle is disabled`() {
        shadowOf(locationManager).setLocationEnabled(false)
        val redacted = WifiInfo.Builder()
            .setSsid(WifiManager.UNKNOWN_SSID.toByteArray(Charsets.UTF_8))
            .build()
        installActiveWifiCapabilities(redacted)
        shadowOf(wifiManager).setConnectionInfo(redacted)

        val descriptor = probe.refreshNow()!!

        assertEquals("Unknown Wi-Fi Network", descriptor.displayName)
        assertTrue(descriptor.isIdentityDegraded)
        assertTrue(descriptor.qualityNotes?.contains("Location toggle", ignoreCase = true) == true)
    }

    private fun installActiveWifiCapabilities(transportWifiInfo: WifiInfo) {
        val activeNet = connectivityManager.activeNetwork!!
        val caps = ShadowNetworkCapabilities.newInstance()
        val shadowCaps = shadowOf(caps)
        shadowCaps.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadowCaps.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCaps.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        shadowCaps.setTransportInfo(transportWifiInfo)
        shadowOf(connectivityManager).setNetworkCapabilities(activeNet, caps)
    }
}
