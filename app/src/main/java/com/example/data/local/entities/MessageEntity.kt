package com.example.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MessageStatus {
    PENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED,
}

enum class MessageContentType {
    TEXT,
    IMAGE,
    VOICE_NOTE,
    FILE,
    VIDEO,
    POLL,
    GAME,
    LOCATION,
}

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["conversationId", "timestamp"]),
        Index(value = ["status"]),
    ],
)
data class MessageEntity(
    @PrimaryKey
    val id: String,
    val conversationId: String,
    val senderId: String,
    val receiverId: String,
    val content: String,
    val timestamp: Long,
    val status: MessageStatus,
    val sequenceNumber: Long,
    val isOutgoing: Boolean,
    val isReadLocally: Boolean = false,
    val messageType: MessageContentType = MessageContentType.TEXT,
    val mediaPath: String? = null,
    val attachmentName: String? = null,
    val attachmentSizeBytes: Long = 0L,
    val attachmentMimeType: String? = null,
    val mediaDurationMs: Long = 0L,
    val replyToMessageId: String? = null,
    val replyPreview: String? = null,
    val reaction: String? = null,
    val senderDisplayName: String? = null,
    val expiresAt: Long? = null,
    val isPinned: Boolean = false,
    val isEdited: Boolean = false,
    val isViewOnce: Boolean = false,
    val isViewOnceOpened: Boolean = false,
    val relayHops: Int = 0,
)
