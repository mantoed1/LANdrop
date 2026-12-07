package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "trusted_devices")
data class TrustedDeviceEntity(
    @PrimaryKey val deviceId: String,
    val alias: String,
    val deviceModel: String,
    val deviceType: String,
    val lastKnownIp: String,
    val lastKnownPort: Int,
    val autoAccept: Boolean = true,
    val addedAt: Long = System.currentTimeMillis(),
    val lastSeenAt: Long = System.currentTimeMillis()
)
