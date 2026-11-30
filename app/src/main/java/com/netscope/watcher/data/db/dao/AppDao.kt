package com.netscope.watcher.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.netscope.watcher.data.db.entity.AppEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM apps WHERE uid = :uid LIMIT 1")
    suspend fun getByUid(uid: Int): AppEntity?

    @Query("SELECT * FROM apps WHERE id = :appId LIMIT 1")
    fun observeById(appId: Long): Flow<AppEntity?>

    @Query("SELECT * FROM apps")
    suspend fun getAllApps(): List<AppEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertApp(app: AppEntity): Long

    @Update
    suspend fun updateApp(app: AppEntity)
}
