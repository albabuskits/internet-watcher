package com.netscope.watcher.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.data.db.migrations.DatabaseMigrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DatabaseMigrationTest {

    @Test
    fun `migration 1 to 2 adds hourOfDay and confidenceLevel while preserving historical usage`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "migration_test.db"
        context.deleteDatabase(dbName)

        val v1Callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `networks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `networkName` TEXT NOT NULL,
                        `rawSsid` TEXT,
                        `bssidSuffix` TEXT,
                        `securityType` TEXT,
                        `networkType` TEXT NOT NULL,
                        `simSlotIndex` INTEGER,
                        `subscriptionId` INTEGER,
                        `stableIdentity` TEXT NOT NULL,
                        `isUnattributedBucket` INTEGER NOT NULL,
                        `firstSeen` INTEGER NOT NULL,
                        `lastSeen` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `apps` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `applicationName` TEXT NOT NULL,
                        `uid` INTEGER NOT NULL,
                        `iconReference` TEXT NOT NULL,
                        `isSystemApp` INTEGER NOT NULL,
                        `isSharedUid` INTEGER NOT NULL,
                        `sharedPackagesJson` TEXT NOT NULL,
                        `firstSeen` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `usage_aggregates` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `appId` INTEGER NOT NULL,
                        `networkId` INTEGER NOT NULL,
                        `dateEpochDay` INTEGER NOT NULL,
                        `receivedBytes` INTEGER NOT NULL,
                        `transmittedBytes` INTEGER NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `lastUpdated` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_usage_aggregates_appId_networkId_dateEpochDay` " +
                        "ON `usage_aggregates` (`appId`, `networkId`, `dateEpochDay`)"
                )

                db.insert(
                    "networks",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("id", 1L)
                        put("networkName", "FFRA2")
                        put("networkType", "WIFI")
                        put("stableIdentity", "id_ffra2")
                        put("isUnattributedBucket", 0)
                        put("firstSeen", 1000L)
                        put("lastSeen", 2000L)
                    }
                )
                db.insert(
                    "apps",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("id", 1L)
                        put("packageName", "com.google.android.youtube")
                        put("applicationName", "YouTube")
                        put("uid", 10150)
                        put("iconReference", "com.google.android.youtube")
                        put("isSystemApp", 0)
                        put("isSharedUid", 0)
                        put("sharedPackagesJson", "[]")
                        put("firstSeen", 1000L)
                    }
                )
                db.insert(
                    "usage_aggregates",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("appId", 1L)
                        put("networkId", 1L)
                        put("dateEpochDay", 20000L)
                        put("receivedBytes", 1_500_000L)
                        put("transmittedBytes", 250_000L)
                        put("totalBytes", 1_750_000L)
                        put("lastUpdated", 2000L)
                    }
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(v1Callback)
                .build()
        )
        val sqliteDb = helper.writableDatabase
        DatabaseMigrations.MIGRATION_1_2.migrate(sqliteDb)

        sqliteDb.query("SELECT receivedBytes, transmittedBytes, totalBytes, hourOfDay, confidenceLevel FROM usage_aggregates").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1_500_000L, cursor.getLong(0))
            assertEquals(250_000L, cursor.getLong(1))
            assertEquals(1_750_000L, cursor.getLong(2))
            assertEquals(0, cursor.getInt(3))
            assertEquals("EXACT_SESSION", cursor.getString(4))
        }
        helper.close()
        context.deleteDatabase(dbName)
    }
}
