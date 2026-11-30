package com.netscope.watcher.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SimpleSQLiteQuery
import com.netscope.watcher.data.db.NetScopeDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DatabaseBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: NetScopeDatabase
) {
    fun createBackup(destinationFile: File): File {
        destinationFile.parentFile?.mkdirs()
        // Flush WAL into main SQLite database file before copying
        database.openHelper.writableDatabase.query(SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)")).use {
            it.moveToFirst()
        }
        val dbFile = context.getDatabasePath(NetScopeDatabase.DATABASE_NAME)
        if (!dbFile.exists()) {
            throw IllegalStateException("Database file does not exist yet")
        }
        dbFile.copyTo(destinationFile, overwrite = true)
        return destinationFile
    }

    fun restoreBackup(sourceFile: File): Result<Unit> = runCatching {
        require(sourceFile.exists() && sourceFile.length() > 100L) {
            "Selected backup file is empty or unreadable"
        }
        // Validate SQLite integrity & required NetScope schema tables before overwriting live DB
        val testDb = SQLiteDatabase.openDatabase(sourceFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            testDb.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                    throw IllegalArgumentException("Backup SQLite integrity check failed")
                }
            }
            val requiredTables = setOf("networks", "apps", "network_sessions", "traffic_snapshots")
            val found = mutableSetOf<String>()
            testDb.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
                while (cursor.moveToNext()) {
                    found += cursor.getString(0)
                }
            }
            if (!found.containsAll(requiredTables)) {
                throw IllegalArgumentException("Backup file is not a valid NetScope database")
            }
        } finally {
            testDb.close()
        }

        database.close()
        val liveDb = context.getDatabasePath(NetScopeDatabase.DATABASE_NAME)
        val wal = File(liveDb.absolutePath + "-wal")
        val shm = File(liveDb.absolutePath + "-shm")
        wal.delete()
        shm.delete()
        sourceFile.copyTo(liveDb, overwrite = true)
    }
}
