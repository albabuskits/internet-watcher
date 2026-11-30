package com.netscope.watcher.data.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Add hourly resolution & confidence metadata to usage_aggregates without losing historical records
            db.execSQL("ALTER TABLE usage_aggregates ADD COLUMN hourOfDay INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE usage_aggregates ADD COLUMN confidenceLevel TEXT NOT NULL DEFAULT 'EXACT_SESSION'")
            db.execSQL("DROP INDEX IF EXISTS index_usage_aggregates_appId_networkId_dateEpochDay")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_usage_aggregates_appId_networkId_dateEpochDay_hourOfDay " +
                    "ON usage_aggregates(appId, networkId, dateEpochDay, hourOfDay)"
            )
        }
    }

    val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2)
}
