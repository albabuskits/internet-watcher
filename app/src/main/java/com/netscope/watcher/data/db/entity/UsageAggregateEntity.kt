package com.netscope.watcher.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "usage_aggregates",
    foreignKeys = [
        ForeignKey(
            entity = AppEntity::class,
            parentColumns = ["id"],
            childColumns = ["appId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = NetworkEntity::class,
            parentColumns = ["id"],
            childColumns = ["networkId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["appId", "networkId", "dateEpochDay", "hourOfDay"], unique = true),
        Index(value = ["networkId", "dateEpochDay"]),
        Index(value = ["dateEpochDay"])
    ]
)
data class UsageAggregateEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val appId: Long,
    val networkId: Long,
    val dateEpochDay: Long,
    val hourOfDay: Int = 0,
    val receivedBytes: Long,
    val transmittedBytes: Long,
    val totalBytes: Long,
    val lastUpdated: Long,
    val confidenceLevel: String = "EXACT_SESSION"
)
