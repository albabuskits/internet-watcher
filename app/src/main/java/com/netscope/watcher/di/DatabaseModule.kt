package com.netscope.watcher.di

import android.content.Context
import androidx.room.Room
import com.netscope.watcher.data.db.NetScopeDatabase
import com.netscope.watcher.data.db.dao.AccountingStateDao
import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.data.db.dao.DataLimitDao
import com.netscope.watcher.data.db.dao.NetworkDao
import com.netscope.watcher.data.db.dao.TrafficDao
import com.netscope.watcher.data.db.migrations.DatabaseMigrations
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NetScopeDatabase =
        Room.databaseBuilder(
            context,
            NetScopeDatabase::class.java,
            NetScopeDatabase.DATABASE_NAME
        )
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .build()

    @Provides
    fun provideNetworkDao(db: NetScopeDatabase): NetworkDao = db.networkDao()

    @Provides
    fun provideAppDao(db: NetScopeDatabase): AppDao = db.appDao()

    @Provides
    fun provideTrafficDao(db: NetScopeDatabase): TrafficDao = db.trafficDao()

    @Provides
    fun provideDataLimitDao(db: NetScopeDatabase): DataLimitDao = db.dataLimitDao()

    @Provides
    fun provideAccountingStateDao(db: NetScopeDatabase): AccountingStateDao = db.accountingStateDao()
}
