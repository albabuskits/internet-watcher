package com.netscope.watcher.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.netscope.watcher.data.db.dao.AccountingStateDao
import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.data.db.dao.DataLimitDao
import com.netscope.watcher.data.db.dao.NetworkDao
import com.netscope.watcher.data.db.dao.TrafficDao
import com.netscope.watcher.data.db.entity.AccountingStateEntity
import com.netscope.watcher.data.db.entity.AppEntity
import com.netscope.watcher.data.db.entity.DataLimitEntity
import com.netscope.watcher.data.db.entity.DiagnosticEventEntity
import com.netscope.watcher.data.db.entity.NetworkEntity
import com.netscope.watcher.data.db.entity.NetworkSessionEntity
import com.netscope.watcher.data.db.entity.TrafficSnapshotEntity
import com.netscope.watcher.data.db.entity.UsageAggregateEntity

@Database(
    entities = [
        NetworkEntity::class,
        AppEntity::class,
        NetworkSessionEntity::class,
        TrafficSnapshotEntity::class,
        UsageAggregateEntity::class,
        DataLimitEntity::class,
        AccountingStateEntity::class,
        DiagnosticEventEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class NetScopeDatabase : RoomDatabase() {
    abstract fun networkDao(): NetworkDao
    abstract fun appDao(): AppDao
    abstract fun trafficDao(): TrafficDao
    abstract fun dataLimitDao(): DataLimitDao
    abstract fun accountingStateDao(): AccountingStateDao

    companion object {
        const val DATABASE_NAME = "netscope_watcher.db"
    }
}
