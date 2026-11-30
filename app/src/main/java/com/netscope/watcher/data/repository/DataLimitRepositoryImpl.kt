package com.netscope.watcher.data.repository

import com.netscope.watcher.data.db.dao.DataLimitDao
import com.netscope.watcher.data.db.dao.TrafficDao
import com.netscope.watcher.data.db.entity.DataLimitEntity
import com.netscope.watcher.domain.model.DataLimit
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.DataLimitRepository
import com.netscope.watcher.engine.reconciler.AccountingEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataLimitRepositoryImpl @Inject constructor(
    private val dataLimitDao: DataLimitDao,
    private val accountingEngine: AccountingEngine
) : DataLimitRepository {

    override fun observeAllLimits(): Flow<List<DataLimit>> =
        dataLimitDao.observeAllLimits().map { entities ->
            val (monthStart, now) = TimeRangeFilter.ThisMonth.resolveRange()
            entities.map { entity ->
                val used = accountingEngine.computeUsedBytesForLimit(entity, monthStart, now)
                DataLimit(
                    id = entity.id,
                    networkId = entity.networkId,
                    appId = entity.appId,
                    targetLabel = entity.targetLabel,
                    limitBytes = entity.limitBytes,
                    warningPercentage = entity.warningPercentage,
                    criticalPercentage = entity.criticalPercentage,
                    enabled = entity.enabled,
                    currentUsedBytes = used
                )
            }
        }

    override suspend fun upsertLimit(limit: DataLimit): Long {
        return dataLimitDao.upsertLimit(
            DataLimitEntity(
                id = limit.id,
                networkId = limit.networkId,
                appId = limit.appId,
                targetLabel = limit.targetLabel,
                limitBytes = limit.limitBytes,
                warningPercentage = limit.warningPercentage.coerceIn(50, 99),
                criticalPercentage = limit.criticalPercentage.coerceIn(60, 100),
                enabled = limit.enabled
            )
        )
    }

    override suspend fun deleteLimit(limitId: Long) {
        dataLimitDao.deleteLimit(limitId)
    }

    override suspend fun toggleLimit(limitId: Long, enabled: Boolean) {
        dataLimitDao.setEnabled(limitId, enabled)
    }
}
