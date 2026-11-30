package com.netscope.watcher.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "data_limits",
    foreignKeys = [
        ForeignKey(
            entity = NetworkEntity::class,
            parentColumns = ["id"],
            childColumns = ["networkId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AppEntity::class,
            parentColumns = ["id"],
            childColumns = ["appId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["networkId"]),
        Index(value = ["appId"])
    ]
)
data class DataLimitEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val networkId: Long? = null,
    val appId: Long? = null,
    val targetLabel: String,
    val limitBytes: Long,
    val warningPercentage: Int = 80,
    val criticalPercentage: Int = 95,
    val enabled: Boolean = true,
    val lastAlertState: String = "NONE",
    val lastAlertYearMonth: Int = 0
)
