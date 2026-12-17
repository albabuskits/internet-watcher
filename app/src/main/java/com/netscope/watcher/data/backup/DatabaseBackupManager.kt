package com.netscope.watcher.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import com.netscope.watcher.data.db.DatabaseTransactionGate
import com.netscope.watcher.data.db.NetScopeDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thrown when a restore failed after the live database was closed. The previous
 * database has been put back, but the process must restart before Room can use
 * it again.
 */
class RestoreRecoveryRequiredException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

@Singleton
class DatabaseBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: NetScopeDatabase
) {

    /**
     * Creates a consistent single-file SQLite backup.
     *
     * `VACUUM INTO` snapshots the live database into a standalone file (no
     * -wal/-shm sidecars) even while the app is running. If the device SQLite
     * is too old for `VACUUM INTO`, a verified TRUNCATE checkpoint followed by a
     * main-file copy is used. The checkpoint result is checked so a backup can
     * never silently miss pages that are still sitting in the WAL.
     */
    suspend fun createBackup(destinationFile: File): File =
        DatabaseTransactionGate.withExclusive {
            withContext(Dispatchers.IO) { createBackupInternal(destinationFile) }
        }

    private fun createBackupInternal(destinationFile: File): File {
        destinationFile.parentFile?.mkdirs()
        val tmp = File(
            destinationFile.parentFile,
            "${destinationFile.name}.${System.nanoTime()}.building"
        )
        runCatching { if (tmp.exists()) tmp.delete() }

        try {
            val db = database.openHelper.writableDatabase
            val vacuumed = runCatching {
                val escaped = tmp.absolutePath.replace("'", "''")
                db.execSQL("VACUUM INTO '$escaped'")
                tmp.exists() && tmp.length() > 100L
            }.getOrDefault(false)

            if (!vacuumed) {
                runCatching { if (tmp.exists()) tmp.delete() }
                checkpointOrThrow(db)
                val dbFile = context.getDatabasePath(NetScopeDatabase.DATABASE_NAME)
                if (!dbFile.exists()) {
                    throw IllegalStateException("Database file does not exist yet")
                }
                dbFile.copyTo(tmp, overwrite = true)
            }

            validateBackupFile(tmp).getOrThrow()
            replaceFile(tmp, destinationFile)
            return destinationFile
        } finally {
            runCatching { if (tmp.exists()) tmp.delete() }
        }
    }

    /**
     * Validates [sourceFile] as a NetScope SQLite database, then replaces the
     * live database file. A verified snapshot of the current database is kept
     * until the restored file has been validated; if anything goes wrong, that
     * snapshot is put back.
     *
     * The Room singleton is closed during the swap. The caller must restart the
     * process afterwards. On success this is signalled by a normal [Result];
     * on a post-close failure a [RestoreRecoveryRequiredException] is returned
     * so the UI knows a restart is required even though the old data was kept.
     *
     * Serialized with [DatabaseTransactionGate] so no accounting transaction
     * or backup can still be using Room when the database is closed.
     */
    suspend fun restoreBackup(sourceFile: File): Result<Unit> =
        DatabaseTransactionGate.withExclusive {
            withContext(Dispatchers.IO + NonCancellable) {
                restoreBackupInternal(sourceFile)
            }
        }

    private fun restoreBackupInternal(sourceFile: File): Result<Unit> = runCatching {
        require(sourceFile.exists() && sourceFile.length() > 100L) {
            "Selected backup file is empty or unreadable"
        }

        val liveDb = context.getDatabasePath(NetScopeDatabase.DATABASE_NAME)
        liveDb.parentFile?.mkdirs()
        val wal = File(liveDb.absolutePath + "-wal")
        val shm = File(liveDb.absolutePath + "-shm")
        val journal = File(liveDb.absolutePath + "-journal")
        val staged = File(liveDb.parentFile, "${liveDb.name}.${System.nanoTime()}.restore")
        val rollback = File(liveDb.parentFile, "${liveDb.name}.${System.nanoTime()}.rollback")

        val currentVersion = runCatching {
            database.openHelper.readableDatabase.version
        }.getOrNull()

        try {
            validateBackupFile(sourceFile, maxSchemaVersion = currentVersion).getOrThrow()
            sourceFile.copyTo(staged, overwrite = true)
            // Re-validate the staged copy so a partial copy never replaces the live DB.
            validateBackupFile(staged, maxSchemaVersion = currentVersion).getOrThrow()

            // Keep a verified copy of the current data before closing Room. If
            // this fails, abort while the live database is still open and usable.
            runCatching { createBackupInternal(rollback) }.getOrElse { error ->
                throw IllegalStateException(
                    "Could not prepare a safety copy of the current data. " +
                        "Wait a moment and try the restore again.",
                    error
                )
            }

            // From here on Room is closed, so any failure must restart the app.
            runCatching { database.close() }

            try {
                swapInRestoredDatabase(liveDb, staged, wal, shm, journal)
                validateBackupFile(liveDb).getOrThrow()
                listOf(wal, shm, journal).forEach { runCatching { it.delete() } }
                runCatching { rollback.delete() }
            } catch (error: Throwable) {
                val rollbackRestored = runCatching {
                    swapInRestoredDatabase(liveDb, rollback, wal, shm, journal)
                    validateBackupFile(liveDb).getOrThrow()
                    listOf(wal, shm, journal).forEach { runCatching { it.delete() } }
                }.isSuccess

                val keptMessage = if (rollbackRestored) {
                    "Your previous data was kept."
                } else {
                    "The previous database could not be restored automatically."
                }
                throw RestoreRecoveryRequiredException(
                    "Restore failed: ${error.message ?: "unknown error"}. " +
                        "$keptMessage Restart NetScope to continue.",
                    error
                )
            }
        } finally {
            runCatching { staged.delete() }
            runCatching { rollback.delete() }
        }
    }

    /**
     * Replaces [liveDb] with [replacement] and clears any stale SQLite sidecar
     * files. The replacement is consumed (renamed or copied) but not deleted
     * when a copy is needed, so callers can keep it as a rollback snapshot.
     */
    private fun swapInRestoredDatabase(
        liveDb: File,
        replacement: File,
        wal: File,
        shm: File,
        journal: File
    ) {
        check(replacement.exists() && replacement.length() > 100L) {
            "Replacement database is missing or empty"
        }
        listOf(wal, shm, journal).forEach { runCatching { it.delete() } }

        // On Android/Linux rename(2) atomically replaces the destination, so
        // the common path never leaves a moment where the live DB is missing.
        if (!replacement.renameTo(liveDb)) {
            if (liveDb.exists() && !liveDb.delete()) {
                throw IllegalStateException("Could not replace the current database file")
            }
            if (!replacement.renameTo(liveDb)) {
                replacement.copyTo(liveDb, overwrite = true)
            }
        }
        listOf(wal, shm, journal).forEach { runCatching { it.delete() } }
    }

    private fun replaceFile(source: File, destination: File) {
        if (destination.exists() && !destination.delete()) {
            throw IllegalStateException("Could not replace the existing backup file")
        }
        if (!source.renameTo(destination)) {
            source.copyTo(destination, overwrite = true)
        }
    }

    private fun checkpointOrThrow(db: SupportSQLiteDatabase) {
        db.query(SimpleSQLiteQuery("PRAGMA wal_checkpoint(TRUNCATE)")).use { cursor ->
            if (cursor.moveToFirst()) {
                val busy = runCatching { cursor.getInt(0) }.getOrDefault(0)
                if (busy != 0) {
                    throw IllegalStateException(
                        "Database is busy writing data. Wait a moment and try the backup again."
                    )
                }
            }
        }
    }

    private fun validateBackupFile(
        file: File,
        maxSchemaVersion: Int? = null
    ): Result<Unit> = runCatching {
        require(file.exists() && file.length() > 100L) {
            "Selected backup file is empty or unreadable"
        }

        val testDb = SQLiteDatabase.openDatabase(
            file.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        try {
            testDb.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                    throw IllegalArgumentException("Backup file is damaged (integrity check failed)")
                }
            }

            val requiredTables = setOf(
                "networks",
                "apps",
                "network_sessions",
                "traffic_snapshots"
            )
            val found = mutableSetOf<String>()
            testDb.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
                while (cursor.moveToNext()) {
                    found += cursor.getString(0)
                }
            }
            val missing = requiredTables - found
            if (missing.isNotEmpty()) {
                throw IllegalArgumentException(
                    "This file is not a NetScope backup (missing: ${missing.joinToString()})"
                )
            }

            if (testDb.version <= 0) {
                throw IllegalArgumentException("This file is not a NetScope backup")
            }
            if (maxSchemaVersion != null && testDb.version > maxSchemaVersion) {
                throw IllegalArgumentException(
                    "This backup was made by a newer version of NetScope. " +
                        "Update the app before restoring it."
                )
            }
        } finally {
            testDb.close()
        }
    }
}
