package com.netscope.watcher.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "networks",
    indices = [
        Index(value = ["stableIdentity"], unique = true),
        Index(value = ["networkType"]),
        Index(value = ["lastSeen"])
    ]
)
data class NetworkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val networkName: String,
    val rawSsid: String? = null,
    val bssidSuffix: String? = null,
    val securityType: String? = null,
    val networkType: String,
    val simSlotIndex: Int? = null,
    val subscriptionId: Int? = null,
    val stableIdentity: String,
    val isUnattributedBucket: Boolean = false,
    val firstSeen: Long,
    val lastSeen: Long
)
