package com.example.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class CallType {
    OUTGOING,
    INCOMING,
}

enum class CallHistoryStatus {
    COMPLETED,
    MISSED,
    REJECTED,
    FAILED,
}

@Entity(
    tableName = "call_history",
    indices = [Index(value = ["startTime"])],
)
data class CallHistoryEntity(
    @PrimaryKey val id: String,
    val remoteDeviceId: String,
    val remoteDisplayName: String,
    val callType: CallType,
    val startTime: Long,
    val endTime: Long,
    val duration: Long,
    val callStatus: CallHistoryStatus,
)
