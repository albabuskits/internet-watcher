package com.netscope.watcher.data.export

import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.MeasurementQuality
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.NetworkType
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CsvExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `writes well-formed CSV files for apps, networks, and sessions`() {
        val appRow = AppUsageSummary(
            app = AppRecord(1L, 10150, "com.google.android.youtube", "YouTube", false, false, emptyList(), 1_000L),
            receivedBytes = 2_000_000L,
            transmittedBytes = 100_000L,
            wifiBytes = 2_100_000L,
            mobileBytes = 0L,
            primaryConfidence = ConfidenceLevel.EXACT_SESSION
        )
        val appsCsv = CsvExporter.writeAppsUsageCsv(
            rows = listOf(appRow),
            filterLabel = "FFRA2",
            periodLabel = "Today",
            destination = tempFolder.newFile("apps.csv")
        )
        val appsText = appsCsv.readText()
        assertTrue(appsText.contains("Network=FFRA2"))
        assertTrue(appsText.contains("\"YouTube\""))
        assertTrue(appsText.contains("2100000"))

        val net = NetworkRecord(
            id = 1L,
            networkName = "DUN#2",
            rawSsid = "DUN#2",
            bssidSuffix = "44:02",
            securityType = "WPA3-SAE",
            networkType = NetworkType.WIFI,
            simSlotIndex = null,
            subscriptionId = null,
            stableIdentity = "abc",
            isUnattributedBucket = false,
            firstSeen = 1_000L,
            lastSeen = 5_000L,
            sessionCount = 3,
            totalRxBytes = 500L,
            totalTxBytes = 100L
        )
        val netsCsv = CsvExporter.writeNetworksUsageCsv(listOf(net), tempFolder.newFile("nets.csv"))
        assertTrue(netsCsv.readText().contains("\"DUN#2\""))

        val session = NetworkSession(
            id = 7L,
            networkId = 1L,
            networkName = "FFRA2",
            networkType = NetworkType.WIFI,
            startTime = 1_000L,
            endTime = 61_000L,
            connectionType = "WIFI",
            measurementQuality = MeasurementQuality.EXACT,
            totalRxBytes = 10_000L,
            totalTxBytes = 2_000L
        )
        val sessionsCsv = CsvExporter.writeHistoricalSessionsCsv(listOf(session), "Today", tempFolder.newFile("sessions.csv"))
        assertTrue(sessionsCsv.readText().contains("60"))
    }
}
