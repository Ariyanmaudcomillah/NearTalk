package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import kotlinx.coroutines.flow.Flow

data class ConversationSummaryRow(
    val conversationId: String,
    val lastMessage: String,
    val lastTimestamp: Long,
    val lastStatus: MessageStatus,
    val lastIsOutgoing: Boolean,
    val unreadCount: Int,
)

@Dao
interface MessageDao {
    @Query(
        """
        SELECT * FROM messages
        WHERE conversationId = :conversationId
        ORDER BY timestamp ASC, sequenceNumber ASC
        """
    )
    fun observeConversationMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT m.conversationId AS conversationId,
               m.content AS lastMessage,
               m.timestamp AS lastTimestamp,
               m.status AS lastStatus,
               m.isOutgoing AS lastIsOutgoing,
               (SELECT COUNT(*) FROM messages u
                WHERE u.conversationId = m.conversationId
                  AND u.isOutgoing = 0
                  AND u.isReadLocally = 0) AS unreadCount
        FROM messages m
        INNER JOIN (
            SELECT conversationId, MAX(timestamp) AS maxTs
            FROM messages
            GROUP BY conversationId
        ) latest ON m.conversationId = latest.conversationId AND m.timestamp = latest.maxTs
        GROUP BY m.conversationId
        ORDER BY m.timestamp DESC
        """
    )
    fun observeConversationSummaries(): Flow<List<ConversationSummaryRow>>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): MessageEntity?

    @Query(
        """
        SELECT * FROM messages
        WHERE conversationId = :conversationId AND isOutgoing = 1 AND status IN ('PENDING', 'FAILED')
        ORDER BY timestamp ASC, sequenceNumber ASC
        """
    )
    suspend fun getPendingOutgoingMessages(conversationId: String): List<MessageEntity>

    @Query(
        """
        SELECT * FROM messages
        WHERE conversationId = :conversationId AND isOutgoing = 0 AND isReadLocally = 0
        """
    )
    suspend fun getUnreadIncomingMessages(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(message: MessageEntity): Long

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: MessageStatus)

    @Query("UPDATE messages SET reaction = :reaction WHERE id = :id")
    suspend fun updateReaction(id: String, reaction: String?)

    @Query("UPDATE messages SET isPinned = :isPinned WHERE id = :id")
    suspend fun updatePinned(id: String, isPinned: Boolean)

    @Query("UPDATE messages SET content = :newContent, isEdited = 1 WHERE id = :id")
    suspend fun updateEditedContent(id: String, newContent: String)

    @Query("UPDATE messages SET content = :newContent WHERE id = :id")
    suspend fun updateContentOnly(id: String, newContent: String)

    @Query("UPDATE messages SET isViewOnceOpened = 1, mediaPath = NULL WHERE id = :id")
    suspend fun markViewOnceOpened(id: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessageById(id: String)

    @Query("UPDATE messages SET isReadLocally = 1 WHERE conversationId = :conversationId AND isOutgoing = 0 AND isReadLocally = 0")
    suspend fun markConversationReadLocally(conversationId: String)

    @Query("UPDATE messages SET status = 'READ' WHERE conversationId = :conversationId AND isOutgoing = 1 AND id IN (:messageIds)")
    suspend fun markOutgoingMessagesRead(conversationId: String, messageIds: List<String>)

    @Query("SELECT COALESCE(MAX(sequenceNumber), 0) FROM messages WHERE conversationId = :conversationId AND isOutgoing = 1")
    suspend fun getMaxOutgoingSequence(conversationId: String): Long

    @Query("SELECT * FROM messages ORDER BY timestamp ASC")
    suspend fun getAllMessages(): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(messages: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun deleteExpiredMessages(now: Long): Int

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteConversation(conversationId: String)
}
