package com.example.data.repository

import com.example.data.local.ConversationSummaryRow
import com.example.data.local.MessageDao
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import kotlinx.coroutines.flow.Flow

class MessageRepository(private val messageDao: MessageDao) {
    val conversationSummaries: Flow<List<ConversationSummaryRow>> =
        messageDao.observeConversationSummaries()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        messageDao.observeConversationMessages(conversationId)

    suspend fun insertIfAbsent(message: MessageEntity): Boolean {
        return messageDao.insertIgnore(message) != -1L
    }

    suspend fun getMessageById(messageId: String): MessageEntity? =
        messageDao.getMessageById(messageId)

    suspend fun updateMessageStatus(messageId: String, status: MessageStatus) {
        messageDao.updateStatus(messageId, status)
    }

    suspend fun updateReaction(messageId: String, reaction: String?) {
        messageDao.updateReaction(messageId, reaction)
    }

    suspend fun updatePinned(messageId: String, isPinned: Boolean) {
        messageDao.updatePinned(messageId, isPinned)
    }

    suspend fun updateEditedContent(messageId: String, newContent: String) {
        messageDao.updateEditedContent(messageId, newContent)
    }

    suspend fun updatePollContent(messageId: String, newContent: String) {
        messageDao.updateContentOnly(messageId, newContent)
    }

    suspend fun updateGameContent(messageId: String, newContent: String) {
        messageDao.updateContentOnly(messageId, newContent)
    }

    suspend fun updateLocationContent(messageId: String, newContent: String) {
        messageDao.updateContentOnly(messageId, newContent)
    }

    suspend fun markViewOnceOpened(messageId: String) {
        messageDao.markViewOnceOpened(messageId)
    }

    suspend fun deleteMessage(messageId: String) {
        messageDao.deleteMessageById(messageId)
    }

    suspend fun getPendingOutgoing(conversationId: String): List<MessageEntity> =
        messageDao.getPendingOutgoingMessages(conversationId)

    suspend fun getUnreadIncoming(conversationId: String): List<MessageEntity> =
        messageDao.getUnreadIncomingMessages(conversationId)

    suspend fun markConversationReadLocally(conversationId: String) {
        messageDao.markConversationReadLocally(conversationId)
    }

    suspend fun markOutgoingRead(conversationId: String, messageIds: List<String>) {
        if (messageIds.isNotEmpty()) {
            messageDao.markOutgoingMessagesRead(conversationId, messageIds)
        }
    }

    suspend fun nextOutgoingSequence(conversationId: String): Long {
        return messageDao.getMaxOutgoingSequence(conversationId) + 1L
    }

    suspend fun getAllMessages(): List<MessageEntity> = messageDao.getAllMessages()

    suspend fun insertAll(messages: List<MessageEntity>) {
        if (messages.isNotEmpty()) messageDao.insertAll(messages)
    }

    suspend fun deleteExpiredMessages(now: Long = System.currentTimeMillis()): Int =
        messageDao.deleteExpiredMessages(now)

    suspend fun deleteConversation(conversationId: String) {
        messageDao.deleteConversation(conversationId)
    }
}
