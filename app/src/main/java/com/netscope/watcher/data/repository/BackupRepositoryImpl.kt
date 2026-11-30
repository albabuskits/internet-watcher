package com.netscope.watcher.data.repository

import com.netscope.watcher.data.backup.DatabaseBackupManager
import com.netscope.watcher.data.db.dao.NetworkDao
import com.netscope.watcher.data.export.CsvExporter
import com.netscope.watcher.data.repository.RepositoryMappers.toDomain
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.BackupRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepositoryImpl @Inject constructor(
    private val appUsageRepository: AppUsageRepository,
    private val networkRepository: NetworkRepository,
    private val networkDao: NetworkDao,
    private val backupManager: DatabaseBackupManager
) : BackupRepository {

    override suspend fun exportAppsCsv(
        networkFilter: NetworkFilter,
        timeRangeFilter: TimeRangeFilter,
        destinationFile: File
    ): File = withContext(Dispatchers.IO) {
        val rows = appUsageRepository.observeAppsUsage(
            networkFilter = networkFilter,
            timeRangeFilter = timeRangeFilter,
            sortOrder = SortOrder.HIGHEST_USAGE,
            searchQuery = ""
        ).first()
        CsvExporter.writeAppsUsageCsv(
            rows = rows,
            filterLabel = networkFilter.displayLabel,
            periodLabel = timeRangeFilter.label,
            destination = destinationFile
        )
    }

    override suspend fun exportNetworksCsv(
        timeRangeFilter: TimeRangeFilter,
        destinationFile: File
    ): File = withContext(Dispatchers.IO) {
        val networks = networkRepository.observeAllNetworks().first()
        CsvExporter.writeNetworksUsageCsv(networks, destinationFile)
    }

    override suspend fun exportHistoricalSessionsCsv(
        timeRangeFilter: TimeRangeFilter,
        destinationFile: File
    ): File = withContext(Dispatchers.IO) {
        val (start, end) = timeRangeFilter.resolveRange()
        val sessions = networkDao.getSessionsInRange(start, end).map { it.toDomain() }
        CsvExporter.writeHistoricalSessionsCsv(sessions, timeRangeFilter.label, destinationFile)
    }

    override suspend fun createDatabaseBackup(destinationFile: File): File = withContext(Dispatchers.IO) {
        backupManager.createBackup(destinationFile)
    }

    override suspend fun restoreDatabaseBackup(sourceFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        backupManager.restoreBackup(sourceFile)
    }
}
