package com.netscope.watcher.data.repository

import com.netscope.watcher.data.db.dao.AccountingStateDao
import com.netscope.watcher.data.db.dao.NetworkDao
import com.netscope.watcher.data.repository.RepositoryMappers.toDomain
import com.netscope.watcher.domain.model.DiagnosticEvent
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkSession
import com.netscope.watcher.domain.repository.NetworkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkRepositoryImpl @Inject constructor(
    private val networkDao: NetworkDao,
    private val stateDao: AccountingStateDao
) : NetworkRepository {

    override fun observeAllNetworks(): Flow<List<NetworkRecord>> =
        networkDao.observeAllNetworksWithStats().map { rows -> rows.map { it.toDomain() } }

    override fun observeNetwork(networkId: Long): Flow<NetworkRecord?> =
        networkDao.observeNetworkWithStats(networkId).map { it?.toDomain() }

    override fun observeNetworkSessions(networkId: Long): Flow<List<NetworkSession>> =
        networkDao.observeSessionsForNetwork(networkId).map { rows -> rows.map { it.toDomain() } }

    override fun observeRecentSessions(limit: Int): Flow<List<NetworkSession>> =
        networkDao.observeRecentSessions(limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeDiagnosticEvents(limit: Int): Flow<List<DiagnosticEvent>> =
        stateDao.observeRecentDiagnostics(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun getNetworkById(networkId: Long): NetworkRecord? =
        networkDao.getById(networkId)?.let { entity ->
            NetworkRecord(
                id = entity.id,
                networkName = entity.networkName,
                rawSsid = entity.rawSsid,
                bssidSuffix = entity.bssidSuffix,
                securityType = entity.securityType,
                networkType = RepositoryMappers.toNetworkType(entity.networkType),
                simSlotIndex = entity.simSlotIndex,
                subscriptionId = entity.subscriptionId,
                stableIdentity = entity.stableIdentity,
                isUnattributedBucket = entity.isUnattributedBucket,
                firstSeen = entity.firstSeen,
                lastSeen = entity.lastSeen
            )
        }

    override suspend fun renameOrLabelNetwork(networkId: Long, newDisplayName: String) {
        val clean = newDisplayName.trim()
        if (clean.isNotEmpty()) {
            networkDao.renameNetwork(networkId, clean)
        }
    }
}
