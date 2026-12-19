package com.netscope.watcher.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.netscope.watcher.data.db.entity.TrafficSnapshotEntity
import com.netscope.watcher.data.db.entity.UsageAggregateEntity
import kotlinx.coroutines.flow.Flow

data class AppUsageQueryRow(
    val appId: Long,
    val uid: Int,
    val packageName: String,
    val applicationName: String,
    val isSystemApp: Boolean,
    val isSharedUid: Boolean,
    val sharedPackagesJson: String,
    val firstSeen: Long,
    val receivedBytes: Long,
    val transmittedBytes: Long,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val worstConfidenceRank: Int
)

data class AppNetworkBreakdownQueryRow(
    val networkId: Long,
    val networkName: String,
    val rawSsid: String?,
    val bssidSuffix: String?,
    val securityType: String?,
    val networkType: String,
    val simSlotIndex: Int?,
    val subscriptionId: Int?,
    val stableIdentity: String,
    val isUnattributedBucket: Boolean,
    val firstSeen: Long,
    val lastSeen: Long,
    val receivedBytes: Long,
    val transmittedBytes: Long,
    val lastUpdated: Long,
    val worstConfidenceRank: Int
)

data class TotalUsageRow(
    val receivedBytes: Long,
    val transmittedBytes: Long
)

data class SnapshotSeriesRow(
    val timestamp: Long,
    val receivedBytes: Long,
    val transmittedBytes: Long
)

data class NetworkUsageQueryRow(
    val networkId: Long,
    val networkName: String,
    val networkType: String,
    val simSlotIndex: Int?,
    val receivedBytes: Long,
    val transmittedBytes: Long
)

@Dao
interface TrafficDao {

    @Insert
    suspend fun insertSnapshots(snapshots: List<TrafficSnapshotEntity>)

    @Query(
        """
        SELECT * FROM usage_aggregates
        WHERE appId = :appId AND networkId = :networkId
          AND dateEpochDay = :dateEpochDay AND hourOfDay = :hourOfDay
        LIMIT 1
        """
    )
    suspend fun getAggregate(
        appId: Long,
        networkId: Long,
        dateEpochDay: Long,
        hourOfDay: Int
    ): UsageAggregateEntity?

    @Insert
    suspend fun insertAggregate(entity: UsageAggregateEntity): Long

    @Query(
        """
        UPDATE usage_aggregates
        SET receivedBytes = receivedBytes + :rxDelta,
            transmittedBytes = transmittedBytes + :txDelta,
            totalBytes = totalBytes + :rxDelta + :txDelta,
            lastUpdated = :updatedAt,
            confidenceLevel = :confidenceLevel
        WHERE id = :id
        """
    )
    suspend fun addToAggregate(
        id: Long,
        rxDelta: Long,
        txDelta: Long,
        updatedAt: Long,
        confidenceLevel: String
    )

    @Query(
        """
        SELECT a.id AS appId,
               a.uid AS uid,
               a.packageName AS packageName,
               a.applicationName AS applicationName,
               a.isSystemApp AS isSystemApp,
               a.isSharedUid AS isSharedUid,
               a.sharedPackagesJson AS sharedPackagesJson,
               a.firstSeen AS firstSeen,
               COALESCE(SUM(ts.receivedBytes), 0) AS receivedBytes,
               COALESCE(SUM(ts.transmittedBytes), 0) AS transmittedBytes,
               COALESCE(SUM(CASE WHEN n.networkType = 'WIFI' THEN ts.receivedBytes + ts.transmittedBytes ELSE 0 END), 0) AS wifiBytes,
               COALESCE(SUM(CASE WHEN n.networkType = 'MOBILE' THEN ts.receivedBytes + ts.transmittedBytes ELSE 0 END), 0) AS mobileBytes,
               MAX(
                   CASE ts.confidenceLevel
                       WHEN 'EXACT_SESSION' THEN 0
                       WHEN 'BOUNDARY_DELAYED' THEN 1
                       WHEN 'RECONCILED_GAP' THEN 2
                       ELSE 3
                   END
               ) AS worstConfidenceRank
        FROM apps a
        INNER JOIN traffic_snapshots ts ON ts.appId = a.id
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE ts.timestamp BETWEEN :startTime AND :endTime
          AND (
              :filterType = 'ALL'
              OR (:filterType = 'ALL_WIFI' AND n.networkType = 'WIFI')
              OR (:filterType = 'ALL_MOBILE' AND n.networkType = 'MOBILE')
              OR (:filterType = 'SINGLE' AND n.id = :networkId)
              OR (:filterType = 'SIM' AND n.networkType = 'MOBILE' AND n.simSlotIndex = :simSlot)
          )
        GROUP BY a.id
        HAVING (SUM(ts.receivedBytes) + SUM(ts.transmittedBytes)) > 0
        """
    )
    fun observeAppsUsage(
        startTime: Long,
        endTime: Long,
        filterType: String,
        networkId: Long,
        simSlot: Int
    ): Flow<List<AppUsageQueryRow>>

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes), 0) AS receivedBytes,
               COALESCE(SUM(ts.transmittedBytes), 0) AS transmittedBytes
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE ts.timestamp BETWEEN :startTime AND :endTime
          AND (:appId < 0 OR ts.appId = :appId)
          AND (
              :filterType = 'ALL'
              OR (:filterType = 'ALL_WIFI' AND n.networkType = 'WIFI')
              OR (:filterType = 'ALL_MOBILE' AND n.networkType = 'MOBILE')
              OR (:filterType = 'SINGLE' AND n.id = :networkId)
              OR (:filterType = 'SIM' AND n.networkType = 'MOBILE' AND n.simSlotIndex = :simSlot)
          )
        """
    )
    fun observeTotalUsage(
        startTime: Long,
        endTime: Long,
        filterType: String,
        networkId: Long,
        simSlot: Int,
        appId: Long = -1L
    ): Flow<TotalUsageRow>

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE ts.timestamp BETWEEN :startTime AND :endTime
          AND (:appId < 0 OR ts.appId = :appId)
          AND (:networkId < 0 OR ts.networkId = :networkId)
          AND (:networkType = '' OR n.networkType = :networkType)
        """
    )
    suspend fun sumBytesForScope(
        startTime: Long,
        endTime: Long,
        appId: Long,
        networkId: Long,
        networkType: String
    ): Long

    @Query(
        """
        SELECT ts.timestamp AS timestamp,
               ts.receivedBytes AS receivedBytes,
               ts.transmittedBytes AS transmittedBytes
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE ts.timestamp BETWEEN :startTime AND :endTime
          AND (:appId < 0 OR ts.appId = :appId)
          AND (
              :filterType = 'ALL'
              OR (:filterType = 'ALL_WIFI' AND n.networkType = 'WIFI')
              OR (:filterType = 'ALL_MOBILE' AND n.networkType = 'MOBILE')
              OR (:filterType = 'SINGLE' AND n.id = :networkId)
              OR (:filterType = 'SIM' AND n.networkType = 'MOBILE' AND n.simSlotIndex = :simSlot)
          )
        ORDER BY ts.timestamp ASC
        """
    )
    fun observeSnapshotsInRange(
        startTime: Long,
        endTime: Long,
        filterType: String,
        networkId: Long,
        simSlot: Int,
        appId: Long = -1L
    ): Flow<List<SnapshotSeriesRow>>

    @Query(
        """
        SELECT n.id AS networkId,
               n.networkName AS networkName,
               n.networkType AS networkType,
               n.simSlotIndex AS simSlotIndex,
               COALESCE(SUM(ts.receivedBytes), 0) AS receivedBytes,
               COALESCE(SUM(ts.transmittedBytes), 0) AS transmittedBytes
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE ts.timestamp BETWEEN :startTime AND :endTime
          AND (
              :filterType = 'ALL'
              OR (:filterType = 'ALL_WIFI' AND n.networkType = 'WIFI')
              OR (:filterType = 'ALL_MOBILE' AND n.networkType = 'MOBILE')
              OR (:filterType = 'SINGLE' AND n.id = :networkId)
              OR (:filterType = 'SIM' AND n.networkType = 'MOBILE' AND n.simSlotIndex = :simSlot)
          )
        GROUP BY n.id
        HAVING SUM(ts.receivedBytes + ts.transmittedBytes) > 0
        ORDER BY SUM(ts.receivedBytes + ts.transmittedBytes) DESC
        """
    )
    fun observeNetworkUsageInRange(
        startTime: Long,
        endTime: Long,
        filterType: String,
        networkId: Long,
        simSlot: Int
    ): Flow<List<NetworkUsageQueryRow>>

    @Query(
        """
        SELECT n.id AS networkId,
               n.networkName AS networkName,
               n.rawSsid AS rawSsid,
               n.bssidSuffix AS bssidSuffix,
               n.securityType AS securityType,
               n.networkType AS networkType,
               n.simSlotIndex AS simSlotIndex,
               n.subscriptionId AS subscriptionId,
               n.stableIdentity AS stableIdentity,
               n.isUnattributedBucket AS isUnattributedBucket,
               n.firstSeen AS firstSeen,
               n.lastSeen AS lastSeen,
               COALESCE(SUM(ts.receivedBytes), 0) AS receivedBytes,
               COALESCE(SUM(ts.transmittedBytes), 0) AS transmittedBytes,
               MAX(ts.timestamp) AS lastUpdated,
               MAX(
                   CASE ts.confidenceLevel
                       WHEN 'EXACT_SESSION' THEN 0
                       WHEN 'BOUNDARY_DELAYED' THEN 1
                       WHEN 'RECONCILED_GAP' THEN 2
                       ELSE 3
                   END
               ) AS worstConfidenceRank
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE ts.appId = :appId
          AND ts.timestamp BETWEEN :startTime AND :endTime
        GROUP BY n.id
        ORDER BY (SUM(ts.receivedBytes) + SUM(ts.transmittedBytes)) DESC
        """
    )
    fun observeAppNetworkBreakdown(
        appId: Long,
        startTime: Long,
        endTime: Long
    ): Flow<List<AppNetworkBreakdownQueryRow>>

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE ts.timestamp BETWEEN :startTime AND :endTime
          AND n.networkType = :networkType
        """
    )
    suspend fun sumTotalByTransport(networkType: String, startTime: Long, endTime: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE n.networkType = :networkType
        """
    )
    suspend fun sumAllTimeBytesForTransport(networkType: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE n.networkType = 'WIFI'
          AND n.rawSsid = :rawSsid
          AND ts.timestamp BETWEEN :startTime AND :endTime
        """
    )
    suspend fun sumBytesForWifiSsidInRange(rawSsid: String, startTime: Long, endTime: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE n.networkType = 'WIFI'
          AND n.rawSsid = :rawSsid
        """
    )
    suspend fun sumAllTimeBytesForWifiSsid(rawSsid: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE n.networkType = 'MOBILE'
          AND n.simSlotIndex = :simSlotIndex
          AND ts.timestamp BETWEEN :startTime AND :endTime
        """
    )
    suspend fun sumBytesForMobileSimInRange(simSlotIndex: Int, startTime: Long, endTime: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        INNER JOIN networks n ON n.id = ts.networkId
        WHERE n.networkType = 'MOBILE'
          AND n.simSlotIndex = :simSlotIndex
        """
    )
    suspend fun sumAllTimeBytesForMobileSim(simSlotIndex: Int): Long

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        WHERE ts.networkId = :networkId
          AND ts.timestamp BETWEEN :startTime AND :endTime
        """
    )
    suspend fun sumBytesForNetworkInRange(networkId: Long, startTime: Long, endTime: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(ts.receivedBytes + ts.transmittedBytes), 0)
        FROM traffic_snapshots ts
        WHERE ts.networkId = :networkId
        """
    )
    suspend fun sumAllTimeBytesForNetwork(networkId: Long): Long

    @Query("SELECT COUNT(*) FROM traffic_snapshots")
    suspend fun snapshotCount(): Long

    @Query("SELECT COALESCE(SUM(receivedBytes + transmittedBytes), 0) FROM traffic_snapshots WHERE sessionId = :sessionId")
    suspend fun sumBytesForSession(sessionId: Long): Long
}
