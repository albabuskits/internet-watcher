package com.netscope.watcher.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.netscope.watcher.data.db.entity.DataLimitEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DataLimitDao {
    @Query("SELECT * FROM data_limits ORDER BY id DESC")
    fun observeAllLimits(): Flow<List<DataLimitEntity>>

    @Query("SELECT * FROM data_limits WHERE enabled = 1")
    suspend fun getEnabledLimits(): List<DataLimitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLimit(limit: DataLimitEntity): Long

    @Update
    suspend fun updateLimit(limit: DataLimitEntity)

    @Query("DELETE FROM data_limits WHERE id = :limitId")
    suspend fun deleteLimit(limitId: Long)

    @Query("UPDATE data_limits SET enabled = :enabled WHERE id = :limitId")
    suspend fun setEnabled(limitId: Long, enabled: Boolean)
}
