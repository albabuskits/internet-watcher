package com.netscope.watcher.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "accounting_state")
data class AccountingStateEntity(
    @PrimaryKey
    val key: String,
    val longValue: Long,
    val stringValue: String? = null,
    val updatedAt: Long
)

@Entity(
    tableName = "diagnostic_events",
    indices = [Index(value = ["timestamp"])]
)
data class DiagnosticEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val category: String,
    val message: String,
    val networkId: Long? = null,
    val severity: String = "INFO"
)
