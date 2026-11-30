package com.netscope.watcher.data.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.data.db.NetScopeDatabase
import com.netscope.watcher.data.db.entity.NetworkEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DatabaseBackupManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `backup creates valid SQLite copy and restore rejects corrupt files`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(NetScopeDatabase.DATABASE_NAME)

        val db = Room.databaseBuilder(context, NetScopeDatabase::class.java, NetScopeDatabase.DATABASE_NAME)
            .allowMainThreadQueries()
            .build()

        db.networkDao().insertNetwork(
            NetworkEntity(
                networkName = "Home_5G",
                rawSsid = "Home_5G",
                networkType = "WIFI",
                stableIdentity = "home5g_id",
                firstSeen = 100L,
                lastSeen = 200L
            )
        )

        val backupFile = tempFolder.newFile("netscope_backup.db")
        val manager = DatabaseBackupManager(context, db)
        manager.createBackup(backupFile)
        assertTrue(backupFile.exists() && backupFile.length() > 100L)

        // Reject invalid non-SQLite file
        val badFile = tempFolder.newFile("corrupt.db").apply { writeText("not a database") }
        val badResult = manager.restoreBackup(badFile)
        assertTrue(badResult.isFailure)

        // Accept valid backup copy
        val restoreOk = manager.restoreBackup(backupFile)
        assertTrue(restoreOk.isSuccess)

        val reopened = Room.databaseBuilder(context, NetScopeDatabase::class.java, NetScopeDatabase.DATABASE_NAME)
            .allowMainThreadQueries()
            .build()
        assertEquals("Home_5G", reopened.networkDao().getByStableIdentity("home5g_id")?.networkName)
        reopened.close()
        context.deleteDatabase(NetScopeDatabase.DATABASE_NAME)
    }
}
