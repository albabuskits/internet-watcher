package com.netscope.watcher.domain.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * File names for user-visible backups. The `.db` extension matters: restore
 * validates the SQLite header and NetScope schema, and keeping the extension
 * makes the file recognisable in the system file picker.
 */
object BackupNaming {

    private val timestampFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    fun suggestedBackupFileName(
        epochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val stamp = timestampFormat.format(Instant.ofEpochMilli(epochMillis).atZone(zone))
        return "netscope_backup_$stamp.db"
    }
}
