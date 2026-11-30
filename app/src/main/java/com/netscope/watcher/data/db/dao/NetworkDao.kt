package com.netscope.watcher.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.netscope.watcher.data.db.entity.NetworkEntity
import com.netscope.watcher.data.db.entity.NetworkSessionEntity
import kotlinx.coroutines.flow.Flow

data class NetworkWithStatsRow(
    val id: Long,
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
    val sessionCount: Int,
    val totalRxBytes: Long,
    val totalTxBytes: Long,
    val hasOpenSession: Int
)

data class SessionWithNetworkRow(
    val id: Long,
    val networkId: Long,
    val networkName: String,
    val networkType: String,
    val startTime: Long,
    val endTime: Long?,
    val connectionType: String,
    val measurementQuality: String,
    val totalRxBytes: Long,
    val totalTxBytes: Long
)

@Dao
interface NetworkDao {

    @Query("SELECT * FROM networks WHERE stableIdentity = :stableIdentity LIMIT 1")
    suspend fun getByStableIdentity(stableIdentity: String): NetworkEntity?

    @Query("SELECT COUNT(*) FROM networks WHERE rawSsid = :rawSsid AND stableIdentity != :stableIdentity")
    suspend fun countOtherNetworksWithSameSsid(rawSsid: String, stableIdentity: String): Int

    @Query("SELECT * FROM networks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NetworkEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNetwork(entity: NetworkEntity): Long

    @Update
    suspend fun updateNetwork(entity: NetworkEntity)

    @Query("UPDATE networks SET networkName = :newName WHERE id = :networkId")
    suspend fun renameNetwork(networkId: Long, newName: String)

    @Query("UPDATE networks SET lastSeen = :timestamp WHERE id = :networkId")
    suspend fun touchLastSeen(networkId: Long, timestamp: Long)

    @Query(
        """
        SELECT n.*,
               (SELECT COUNT(*) FROM network_sessions s WHERE s.networkId = n.id) AS sessionCount,
               COALESCE((SELECT SUM(ts.receivedBytes) FROM traffic_snapshots ts WHERE ts.networkId = n.id), 0) AS totalRxBytes,
               COALESCE((SELECT SUM(ts.transmittedBytes) FROM traffic_snapshots ts WHERE ts.networkId = n.id), 0) AS totalTxBytes,
               (SELECT COUNT(*) FROM network_sessions s WHERE s.networkId = n.id AND s.endTime IS NULL) AS hasOpenSession
        FROM networks n
        ORDER BY hasOpenSession DESC, n.lastSeen DESC
        """
    )
    fun observeAllNetworksWithStats(): Flow<List<NetworkWithStatsRow>>

    @Query(
        """
        SELECT n.*,
               (SELECT COUNT(*) FROM network_sessions s WHERE s.networkId = n.id) AS sessionCount,
               COALESCE((SELECT SUM(ts.receivedBytes) FROM traffic_snapshots ts WHERE ts.networkId = n.id), 0) AS totalRxBytes,
               COALESCE((SELECT SUM(ts.transmittedBytes) FROM traffic_snapshots ts WHERE ts.networkId = n.id), 0) AS totalTxBytes,
               (SELECT COUNT(*) FROM network_sessions s WHERE s.networkId = n.id AND s.endTime IS NULL) AS hasOpenSession
        FROM networks n
        WHERE n.id = :networkId
        LIMIT 1
        """
    )
    fun observeNetworkWithStats(networkId: Long): Flow<NetworkWithStatsRow?>

    @Insert
    suspend fun insertSession(session: NetworkSessionEntity): Long

    @Query("SELECT * FROM network_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: Long): NetworkSessionEntity?

    @Query("SELECT * FROM network_sessions WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    suspend fun getLatestOpenSession(): NetworkSessionEntity?

    @Query("UPDATE network_sessions SET endTime = :endTime WHERE endTime IS NULL")
    suspend fun closeAllOpenSessions(endTime: Long)

    @Query("UPDATE network_sessions SET endTime = :endTime WHERE id = :sessionId")
    suspend fun closeSession(sessionId: Long, endTime: Long)

    @Query(
        """
        SELECT s.id, s.networkId, n.networkName, n.networkType, s.startTime, s.endTime,
               s.connectionType, s.measurementQuality,
               COALESCE((SELECT SUM(ts.receivedBytes) FROM traffic_snapshots ts WHERE ts.sessionId = s.id), 0) AS totalRxBytes,
               COALESCE((SELECT SUM(ts.transmittedBytes) FROM traffic_snapshots ts WHERE ts.sessionId = s.id), 0) AS totalTxBytes
        FROM network_sessions s
        INNER JOIN networks n ON n.id = s.networkId
        WHERE s.networkId = :networkId
        ORDER BY s.startTime DESC
        LIMIT :limit
        """
    )
    fun observeSessionsForNetwork(networkId: Long, limit: Int = 100): Flow<List<SessionWithNetworkRow>>

    @Query(
        """
        SELECT s.id, s.networkId, n.networkName, n.networkType, s.startTime, s.endTime,
               s.connectionType, s.measurementQuality,
               COALESCE((SELECT SUM(ts.receivedBytes) FROM traffic_snapshots ts WHERE ts.sessionId = s.id), 0) AS totalRxBytes,
               COALESCE((SELECT SUM(ts.transmittedBytes) FROM traffic_snapshots ts WHERE ts.sessionId = s.id), 0) AS totalTxBytes
        FROM network_sessions s
        INNER JOIN networks n ON n.id = s.networkId
        ORDER BY s.startTime DESC
        LIMIT :limit
        """
    )
    fun observeRecentSessions(limit: Int = 25): Flow<List<SessionWithNetworkRow>>

    @Query(
        """
        SELECT s.id, s.networkId, n.networkName, n.networkType, s.startTime, s.endTime,
               s.connectionType, s.measurementQuality,
               COALESCE((SELECT SUM(ts.receivedBytes) FROM traffic_snapshots ts WHERE ts.sessionId = s.id), 0) AS totalRxBytes,
               COALESCE((SELECT SUM(ts.transmittedBytes) FROM traffic_snapshots ts WHERE ts.sessionId = s.id), 0) AS totalTxBytes
        FROM network_sessions s
        INNER JOIN networks n ON n.id = s.networkId
        WHERE s.startTime BETWEEN :startMillis AND :endMillis
        ORDER BY s.startTime DESC
        """
    )
    suspend fun getSessionsInRange(startMillis: Long, endMillis: Long): List<SessionWithNetworkRow>
}
