package com.netscope.watcher.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "network_sessions",
    foreignKeys = [
        ForeignKey(
            entity = NetworkEntity::class,
            parentColumns = ["id"],
            childColumns = ["networkId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["networkId"]),
        Index(value = ["startTime"]),
        Index(value = ["endTime"])
    ]
)
data class NetworkSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val networkId: Long,
    val startTime: Long,
    val endTime: Long? = null,
    val connectionType: String,
    val measurementQuality: String
)
