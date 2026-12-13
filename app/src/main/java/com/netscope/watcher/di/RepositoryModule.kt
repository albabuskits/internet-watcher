package com.netscope.watcher.di

import com.netscope.watcher.data.preferences.PreferencesManager
import com.netscope.watcher.data.repository.AppUsageRepositoryImpl
import com.netscope.watcher.data.repository.BackupRepositoryImpl
import com.netscope.watcher.data.repository.DataLimitRepositoryImpl
import com.netscope.watcher.data.repository.DiagnosticRepositoryImpl
import com.netscope.watcher.data.repository.NetworkRepositoryImpl
import com.netscope.watcher.data.repository.UpdateRepositoryImpl
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.BackupRepository
import com.netscope.watcher.domain.repository.DataLimitRepository
import com.netscope.watcher.domain.repository.DiagnosticRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.repository.UpdateRepository
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.collector.AndroidActiveNetworkProbe
import com.netscope.watcher.engine.collector.AndroidInstalledAppsProvider
import com.netscope.watcher.engine.collector.AndroidSystemStatsCollector
import com.netscope.watcher.engine.collector.InstalledAppsProvider
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.reconciler.AlertNotifier
import com.netscope.watcher.engine.reconciler.AndroidSystemClockSource
import com.netscope.watcher.engine.reconciler.SystemClockSource
import com.netscope.watcher.notification.NetScopeNotificationManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindSystemStatsCollector(impl: AndroidSystemStatsCollector): SystemStatsCollector

    @Binds
    @Singleton
    abstract fun bindActiveNetworkProbe(impl: AndroidActiveNetworkProbe): ActiveNetworkProbe

    @Binds
    @Singleton
    abstract fun bindInstalledAppsProvider(impl: AndroidInstalledAppsProvider): InstalledAppsProvider

    @Binds
    @Singleton
    abstract fun bindClockSource(impl: AndroidSystemClockSource): SystemClockSource

    @Binds
    @Singleton
    abstract fun bindAlertNotifier(impl: NetScopeNotificationManager): AlertNotifier

    @Binds
    @Singleton
    abstract fun bindNetworkRepository(impl: NetworkRepositoryImpl): NetworkRepository

    @Binds
    @Singleton
    abstract fun bindAppUsageRepository(impl: AppUsageRepositoryImpl): AppUsageRepository

    @Binds
    @Singleton
    abstract fun bindDataLimitRepository(impl: DataLimitRepositoryImpl): DataLimitRepository

    @Binds
    @Singleton
    abstract fun bindPreferencesRepository(impl: PreferencesManager): PreferencesRepository

    @Binds
    @Singleton
    abstract fun bindDiagnosticRepository(impl: DiagnosticRepositoryImpl): DiagnosticRepository

    @Binds
    @Singleton
    abstract fun bindBackupRepository(impl: BackupRepositoryImpl): BackupRepository

    @Binds
    @Singleton
    abstract fun bindUpdateRepository(impl: UpdateRepositoryImpl): UpdateRepository
}
