package com.netscope.watcher.domain.util

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupNamingTest {

    private val instant = LocalDateTime.of(2026, 12, 13, 23, 30, 45)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    @Test
    fun `file name carries a sortable local timestamp and db extension`() {
        val name = BackupNaming.suggestedBackupFileName(instant, ZoneId.of("UTC"))
        assertEquals("netscope_backup_2026-12-13_233045.db", name)
    }

    @Test
    fun `timestamp follows the user time zone`() {
        val baghdad = BackupNaming.suggestedBackupFileName(instant, ZoneId.of("Asia/Baghdad"))
        val newYork = BackupNaming.suggestedBackupFileName(instant, ZoneId.of("America/New_York"))
        assertEquals("netscope_backup_2026-12-14_023045.db", baghdad)
        assertEquals("netscope_backup_2026-12-13_183045.db", newYork)
    }

    @Test
    fun `names always end with the db extension`() {
        listOf(0L, instant, instant + 86_400_000L).forEach { millis ->
            assertTrue(BackupNaming.suggestedBackupFileName(millis).endsWith(".db"))
        }
    }

    @Test
    fun `names are unique per second`() {
        val first = BackupNaming.suggestedBackupFileName(instant, ZoneId.of("UTC"))
        val later = BackupNaming.suggestedBackupFileName(instant + 1_000L, ZoneId.of("UTC"))
        assertTrue(first != later)
    }
}
