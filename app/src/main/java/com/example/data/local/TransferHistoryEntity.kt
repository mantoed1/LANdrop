package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val direction: String, // SENT or RECEIVED
    val transferType: String, // FILE, MEDIA, FOLDER_ITEM, APK, TEXT, WEB_DOWNLOAD, WEB_UPLOAD
    val peerName: String,
    val peerAddress: String,
    val peerDeviceType: String,
    val localUri: String?,
    val localPathDisplay: String,
    val textPreview: String? = null,
    val status: String, // COMPLETED, FAILED, CANCELLED, REJECTED
    val averageSpeedBytesPerSec: Long = 0L,
    val durationMillis: Long = 0L,
    val timestamp: Long = System.currentTimeMillis()
)
