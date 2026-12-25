package com.example.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transfer_history",
    indices = [
        Index(value = ["completedAt"]),
        Index(value = ["isOutgoing"]),
    ],
)
data class TransferHistoryEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val peerDeviceId: String,
    val peerName: String,
    val fileName: String,
    val mimeType: String,
    val category: String,
    val sizeBytes: Long,
    val sha256Hex: String,
    val sha256Verified: Boolean,
    val localPath: String,
    val isOutgoing: Boolean,
    val transportMedium: String,
    val status: String,
    val avgSpeedBytesPerSec: Long,
    val createdAt: Long,
    val completedAt: Long,
)
