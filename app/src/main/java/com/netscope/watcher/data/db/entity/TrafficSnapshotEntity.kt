package com.netscope.watcher.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "traffic_snapshots",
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
        ),
        ForeignKey(
            entity = NetworkSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["appId"]),
        Index(value = ["networkId"]),
        Index(value = ["sessionId"]),
        Index(value = ["timestamp"]),
        Index(value = ["networkId", "timestamp"]),
        Index(value = ["appId", "networkId", "timestamp"])
    ]
)
data class TrafficSnapshotEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val appId: Long,
    val networkId: Long,
    val sessionId: Long?,
    val timestamp: Long,
    val receivedBytes: Long,
    val transmittedBytes: Long,
    val source: String,
    val confidenceLevel: String
)
