package com.example.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "group_rooms")
data class GroupRoomEntity(
    @PrimaryKey val roomId: String,
    val roomName: String,
    val createdBy: String,
    val createdAt: Long,
    val isMeshPublic: Boolean = false,
)
