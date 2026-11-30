package com.netscope.watcher.data.export

import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object CsvExporter {
    private val isoFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun writeAppsUsageCsv(
        rows: List<AppUsageSummary>,
        filterLabel: String,
        periodLabel: String,
        destination: File
    ): File {
        destination.parentFile?.mkdirs()
        destination.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.appendLine("# NetScope App Usage Export | Network=$filterLabel | Period=$periodLabel")
            writer.appendLine("UID,Application Name,Package Name,Shared UID,Download Bytes,Upload Bytes,Total Bytes,Wi-Fi Bytes,Mobile Bytes,Confidence")
            for (row in rows) {
                writer.appendLine(
                    listOf(
                        row.app.uid.toString(),
                        csvEscape(row.app.applicationName),
                        csvEscape(row.app.packageName),
                        row.app.isSharedUid.toString(),
                        row.receivedBytes.toString(),
                        row.transmittedBytes.toString(),
                        row.totalBytes.toString(),
                        row.wifiBytes.toString(),
                        row.mobileBytes.toString(),
                        row.primaryConfidence.name
                    ).joinToString(",")
                )
            }
        }
        return destination
    }

    fun writeNetworksUsageCsv(
        networks: List<NetworkRecord>,
        destination: File
    ): File {
        destination.parentFile?.mkdirs()
        destination.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.appendLine("# NetScope Per-Network / Per-SSID Usage Export")
            writer.appendLine("Network ID,Network Name,SSID,BSSID Suffix,Type,Security,SIM Slot,Sessions,Download Bytes,Upload Bytes,Total Bytes,First Seen,Last Seen")
            for (net in networks) {
                writer.appendLine(
                    listOf(
                        net.id.toString(),
                        csvEscape(net.networkName),
                        csvEscape(net.rawSsid ?: ""),
                        csvEscape(net.bssidSuffix ?: ""),
                        net.networkType.name,
                        csvEscape(net.securityType ?: ""),
                        net.simSlotIndex?.plus(1)?.toString() ?: "",
                        net.sessionCount.toString(),
                        net.totalRxBytes.toString(),
                        net.totalTxBytes.toString(),
                        net.totalBytes.toString(),
                        formatEpoch(net.firstSeen),
                        formatEpoch(net.lastSeen)
                    ).joinToString(",")
                )
            }
        }
        return destination
    }

    fun writeHistoricalSessionsCsv(
        sessions: List<NetworkSession>,
        periodLabel: String,
        destination: File
    ): File {
        destination.parentFile?.mkdirs()
        destination.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.appendLine("# NetScope Session History Export | Period=$periodLabel")
            writer.appendLine("Session ID,Network ID,Network Name,Type,Start Time,End Time,Duration Seconds,Download Bytes,Upload Bytes,Total Bytes,Measurement Quality")
            for (s in sessions) {
                val endMs = s.endTime ?: System.currentTimeMillis()
                val durationSec = ((endMs - s.startTime) / 1000L).coerceAtLeast(0L)
                writer.appendLine(
                    listOf(
                        s.id.toString(),
                        s.networkId.toString(),
                        csvEscape(s.networkName),
                        s.networkType.name,
                        formatEpoch(s.startTime),
                        if (s.endTime == null) "ACTIVE" else formatEpoch(s.endTime),
                        durationSec.toString(),
                        s.totalRxBytes.toString(),
                        s.totalTxBytes.toString(),
                        s.totalBytes.toString(),
                        s.measurementQuality.name
                    ).joinToString(",")
                )
            }
        }
        return destination
    }

    private fun formatEpoch(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(isoFormatter)

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
