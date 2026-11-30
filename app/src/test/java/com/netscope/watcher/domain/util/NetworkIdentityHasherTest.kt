package com.netscope.watcher.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetworkIdentityHasherTest {

    @Test
    fun `sanitizeSsid strips quotes and rejects unknown sentinel`() {
        assertEquals("FFRA2", NetworkIdentityHasher.sanitizeSsid("\"FFRA2\""))
        assertEquals("DUN#2", NetworkIdentityHasher.sanitizeSsid("DUN#2"))
        assertNull(NetworkIdentityHasher.sanitizeSsid("<unknown ssid>"))
        assertNull(NetworkIdentityHasher.sanitizeSsid("\"<unknown ssid>\""))
        assertNull(NetworkIdentityHasher.sanitizeSsid("   "))
    }

    @Test
    fun `same SSID with different BSSIDs yields distinct stable identities`() {
        val routerA = NetworkIdentityHasher.wifiIdentity(
            ssid = "\"OfficeWiFi\"",
            bssid = "AA:BB:CC:DD:EE:01",
            securityType = "WPA/WPA2-PSK"
        )
        val routerB = NetworkIdentityHasher.wifiIdentity(
            ssid = "OfficeWiFi",
            bssid = "11:22:33:44:55:02",
            securityType = "WPA/WPA2-PSK"
        )
        assertNotEquals(routerA, routerB)
    }

    @Test
    fun `same SSID and BSSID with varying case or quotes yields identical stable identity`() {
        val id1 = NetworkIdentityHasher.wifiIdentity("\"FFRA2\"", "aa:bb:cc:11:22:33", "WPA3-SAE")
        val id2 = NetworkIdentityHasher.wifiIdentity("FFRA2", "AA:BB:CC:11:22:33", "wpa3-sae")
        assertEquals(id1, id2)
    }

    @Test
    fun `redacted BSSID sentinel is normalized to null`() {
        assertNull(NetworkIdentityHasher.normalizeBssid(NetworkIdentityHasher.REDACTED_BSSID_SENTINEL))
        assertNull(NetworkIdentityHasher.shortBssidSuffix("02:00:00:00:00:00"))
        assertEquals("22:33", NetworkIdentityHasher.shortBssidSuffix("AA:BB:CC:11:22:33"))
    }

    @Test
    fun `SIM 1 and SIM 2 yield distinct mobile identities`() {
        val sim1 = NetworkIdentityHasher.mobileIdentity(simSlotIndex = 0, subscriptionId = 1)
        val sim2 = NetworkIdentityHasher.mobileIdentity(simSlotIndex = 1, subscriptionId = 2)
        val combined = NetworkIdentityHasher.mobileIdentity(simSlotIndex = null, subscriptionId = null)
        assertNotEquals(sim1, sim2)
        assertNotEquals(sim1, combined)
    }
}
