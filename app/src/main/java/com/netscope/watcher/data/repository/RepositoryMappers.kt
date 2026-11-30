package com.netscope.watcher.data.repository

import com.netscope.watcher.data.db.dao.AppNetworkBreakdownQueryRow
import com.netscope.watcher.data.db.dao.AppUsageQueryRow
import com.netscope.watcher.data.db.dao.NetworkWithStatsRow
import com.netscope.watcher.data.db.dao.SessionWithNetworkRow
import com.netscope.watcher.data.db.entity.AppEntity
import com.netscope.watcher.data.db.entity.DiagnosticEventEntity
import com.netscope.watcher.domain.model.AppNetworkBreakdownRow
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.DiagnosticEvent
import com.netscope.watcher.domain.model.MeasurementQuality
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.model.NetworkType
import kotlinx.serialization.json.Json

internal object RepositoryMappers {
    private val json = Json { ignoreUnknownKeys = true }

    fun toNetworkType(raw: String): NetworkType =
        NetworkType.entries.firstOrNull { it.name == raw } ?: NetworkType.UNKNOWN

    fun toQuality(raw: String): MeasurementQuality =
        MeasurementQuality.entries.firstOrNull { it.name == raw } ?: MeasurementQuality.EXACT

    fun rankToConfidence(rank: Int): ConfidenceLevel = when (rank) {
        0 -> ConfidenceLevel.EXACT_SESSION
        1 -> ConfidenceLevel.BOUNDARY_DELAYED
        2 -> ConfidenceLevel.RECONCILED_GAP
        else -> ConfidenceLevel.ESTIMATED_AGGREGATE
    }

    fun parsePackages(rawJson: String): List<String> = try {
        json.decodeFromString<List<String>>(rawJson)
    } catch (_: Exception) {
        emptyList()
    }

    fun NetworkWithStatsRow.toDomain(): NetworkRecord = NetworkRecord(
        id = id,
        networkName = networkName,
        rawSsid = rawSsid,
        bssidSuffix = bssidSuffix,
        securityType = securityType,
        networkType = toNetworkType(networkType),
        simSlotIndex = simSlotIndex,
        subscriptionId = subscriptionId,
        stableIdentity = stableIdentity,
        isUnattributedBucket = isUnattributedBucket,
        firstSeen = firstSeen,
        lastSeen = lastSeen,
        sessionCount = sessionCount,
        totalRxBytes = totalRxBytes,
        totalTxBytes = totalTxBytes,
        isActive = hasOpenSession > 0
    )

    fun SessionWithNetworkRow.toDomain(): NetworkSession = NetworkSession(
        id = id,
        networkId = networkId,
        networkName = networkName,
        networkType = toNetworkType(networkType),
        startTime = startTime,
        endTime = endTime,
        connectionType = connectionType,
        measurementQuality = toQuality(measurementQuality),
        totalRxBytes = totalRxBytes,
        totalTxBytes = totalTxBytes
    )

    fun AppEntity.toDomain(): AppRecord = AppRecord(
        id = id,
        uid = uid,
        packageName = packageName,
        applicationName = applicationName,
        isSystemApp = isSystemApp,
        isSharedUid = isSharedUid,
        sharedPackages = parsePackages(sharedPackagesJson),
        firstSeen = firstSeen
    )

    fun AppUsageQueryRow.toDomain(): AppUsageSummary = AppUsageSummary(
        app = AppRecord(
            id = appId,
            uid = uid,
            packageName = packageName,
            applicationName = applicationName,
            isSystemApp = isSystemApp,
            isSharedUid = isSharedUid,
            sharedPackages = parsePackages(sharedPackagesJson),
            firstSeen = firstSeen
        ),
        receivedBytes = receivedBytes,
        transmittedBytes = transmittedBytes,
        wifiBytes = wifiBytes,
        mobileBytes = mobileBytes,
        primaryConfidence = rankToConfidence(worstConfidenceRank)
    )

    fun AppNetworkBreakdownQueryRow.toDomain(): AppNetworkBreakdownRow = AppNetworkBreakdownRow(
        network = NetworkRecord(
            id = networkId,
            networkName = networkName,
            rawSsid = rawSsid,
            bssidSuffix = bssidSuffix,
            securityType = securityType,
            networkType = toNetworkType(networkType),
            simSlotIndex = simSlotIndex,
            subscriptionId = subscriptionId,
            stableIdentity = stableIdentity,
            isUnattributedBucket = isUnattributedBucket,
            firstSeen = firstSeen,
            lastSeen = lastSeen
        ),
        receivedBytes = receivedBytes,
        transmittedBytes = transmittedBytes,
        lastUpdated = lastUpdated,
        confidenceLevel = rankToConfidence(worstConfidenceRank)
    )

    fun DiagnosticEventEntity.toDomain(): DiagnosticEvent = DiagnosticEvent(
        id = id,
        timestamp = timestamp,
        category = category,
        message = message,
        networkId = networkId,
        severity = severity
    )

    data class SqlFilterParams(
        val filterType: String,
        val networkId: Long,
        val simSlot: Int
    )

    fun toSqlParams(filter: NetworkFilter): SqlFilterParams = when (filter) {
        NetworkFilter.AllNetworks -> SqlFilterParams("ALL", -1L, -1)
        NetworkFilter.AllWifi -> SqlFilterParams("ALL_WIFI", -1L, -1)
        NetworkFilter.AllMobile -> SqlFilterParams("ALL_MOBILE", -1L, -1)
        is NetworkFilter.SingleNetwork -> SqlFilterParams("SINGLE", filter.networkId, -1)
        is NetworkFilter.SimSlot -> SqlFilterParams("SIM", -1L, filter.slotIndex)
    }
}
