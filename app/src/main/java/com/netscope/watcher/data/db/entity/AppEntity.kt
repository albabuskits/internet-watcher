package com.netscope.watcher.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "apps",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["packageName"])
    ]
)
data class AppEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val packageName: String,
    val applicationName: String,
    val uid: Int,
    val iconReference: String,
    val isSystemApp: Boolean = false,
    val isSharedUid: Boolean = false,
    val sharedPackagesJson: String = "[]",
    val firstSeen: Long
)
