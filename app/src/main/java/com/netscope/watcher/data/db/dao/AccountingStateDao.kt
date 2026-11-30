package com.netscope.watcher.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.netscope.watcher.data.db.entity.AccountingStateEntity
import com.netscope.watcher.data.db.entity.DiagnosticEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountingStateDao {

    @Query("SELECT * FROM accounting_state WHERE key = :key LIMIT 1")
    suspend fun getState(key: String): AccountingStateEntity?

    @Query("SELECT * FROM accounting_state WHERE key LIKE :prefix")
    suspend fun getStatesByPrefix(prefix: String): List<AccountingStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(states: List<AccountingStateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: AccountingStateEntity)

    @Query("DELETE FROM accounting_state WHERE key = :key")
    suspend fun deleteState(key: String)

    @Query("DELETE FROM accounting_state WHERE key LIKE :prefix")
    suspend fun deleteStatesByPrefix(prefix: String)

    @Insert
    suspend fun insertDiagnosticEvent(event: DiagnosticEventEntity): Long

    @Query("SELECT * FROM diagnostic_events ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentDiagnostics(limit: Int = 100): Flow<List<DiagnosticEventEntity>>

    @Query("DELETE FROM diagnostic_events WHERE id NOT IN (SELECT id FROM diagnostic_events ORDER BY timestamp DESC LIMIT 500)")
    suspend fun trimOldDiagnostics()
}
