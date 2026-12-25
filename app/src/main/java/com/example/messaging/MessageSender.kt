package com.example.messaging

import com.example.bluetooth.PacketType
import com.example.core.ConnectionManager
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.GroupRepository
import com.example.data.repository.MessageRepository
import com.example.location.LocationPinCodec
import com.example.util.Constants
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.FileInputStream
import kotlin.math.ceil

class MessageSender(
    private val connectionManager: ConnectionManager,
    private val messageRepository: MessageRepository,
    private val groupRepository: GroupRepository,
    private val fastShareManager: FastShareManager? = null,
) {
    private val _transferProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val transferProgress: StateFlow<Map<String, Float>> = _transferProgress.asStateFlow()

    private fun updateProgress(messageId: String, progress: Float?) {
        _transferProgress.update { current ->
            if (progress == null) current - messageId else current + (messageId to progress.coerceIn(0f, 1f))
        }
    }

    private suspend fun waitIfPausedOrCancelled(messageId: String): Boolean {
        val fsm = fastShareManager ?: return true
        while (fsm.isPaused(messageId) && !fsm.isCancelled(messageId)) {
            delay(150L)
        }
        return !fsm.isCancelled(messageId)
    }

    suspend fun sendEntity(entity: MessageEntity): Boolean {
        fastShareManager?.clearControlFlags(entity.id)
        val written = when {
            entity.conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX) -> {
                if (entity.messageType == MessageContentType.TEXT ||
                    entity.messageType == MessageContentType.POLL ||
                    entity.messageType == MessageContentType.GAME ||
                    entity.messageType == MessageContentType.LOCATION
                ) {
                    sendGroupMeshMessage(entity)
                } else {
                    sendGroupMeshMediaChunks(entity)
                }
            }
            entity.messageType == MessageContentType.IMAGE -> sendImageChunks(entity)
            entity.messageType == MessageContentType.VOICE_NOTE -> sendVoiceNoteChunks(entity)
            entity.messageType == MessageContentType.FILE ||
                entity.messageType == MessageContentType.VIDEO -> sendFileChunks(entity)
            else -> {
                val wireText = when (entity.messageType) {
                    MessageContentType.POLL -> "${PollContentCodec.MESH_POLL_PREFIX}${entity.content}"
                    MessageContentType.GAME -> "${GameContentCodec.MESH_GAME_PREFIX}${entity.content}"
                    MessageContentType.LOCATION -> "${LocationPinCodec.MESH_LOCATION_PREFIX}${entity.content}"
                    else -> entity.content
                }
                val expiresSec = computeExpiresInSeconds(entity)
                val payload = MessageWireCodec.encodeTextMessage(
                    WireTextMessage(
                        messageId = entity.id,
                        timestamp = entity.timestamp,
                        sequenceNumber = entity.sequenceNumber,
                        content = wireText,
                        replyToMessageId = entity.replyToMessageId,
                        replyPreview = entity.replyPreview,
                        expiresInSeconds = expiresSec,
                    ),
                )
                connectionManager.sendEncryptedPacketToPeer(
                    peerDeviceId = entity.receiverId,
                    type = PacketType.TEXT_MESSAGE,
                    payload = payload,
                )
            }
        }

        if (fastShareManager?.isCancelled(entity.id) == true) {
            fastShareManager.clearControlFlags(entity.id)
            return false
        }
        if (written) {
            messageRepository.updateMessageStatus(entity.id, MessageStatus.SENT)
        } else {
            messageRepository.updateMessageStatus(entity.id, MessageStatus.PENDING)
        }
        return written
    }

    private fun computeExpiresInSeconds(entity: MessageEntity): Long {
        val exp = entity.expiresAt ?: return 0L
        return ((exp - entity.timestamp) / 1_000L).coerceAtLeast(1L)
    }

    private suspend fun sendGroupMeshMessage(entity: MessageEntity): Boolean {
        val roomId = entity.conversationId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
        val roomName = groupRepository.getGroup(roomId)?.roomName ?: Constants.MESH_PUBLIC_ROOM_NAME
        val wireContent = when {
            entity.messageType == MessageContentType.POLL &&
                !entity.content.startsWith(PollContentCodec.MESH_POLL_PREFIX) ->
                "${PollContentCodec.MESH_POLL_PREFIX}${entity.content}"
            entity.messageType == MessageContentType.GAME &&
                !entity.content.startsWith(GameContentCodec.MESH_GAME_PREFIX) ->
                "${GameContentCodec.MESH_GAME_PREFIX}${entity.content}"
            entity.messageType == MessageContentType.LOCATION &&
                !entity.content.startsWith(LocationPinCodec.MESH_LOCATION_PREFIX) ->
                "${LocationPinCodec.MESH_LOCATION_PREFIX}${entity.content}"
            else -> entity.content
        }
        val mesh = WireGroupMeshMessage(
            messageId = entity.id,
            roomId = roomId,
            roomName = roomName,
            originSenderId = entity.senderId,
            originSenderName = entity.senderDisplayName ?: "NEAR TALK User",
            timestamp = entity.timestamp,
            sequenceNumber = entity.sequenceNumber,
            content = wireContent,
            ttl = Constants.MESH_DEFAULT_TTL,
            hopCount = 0,
            replyToMessageId = entity.replyToMessageId,
            replyPreview = entity.replyPreview,
            expiresInSeconds = computeExpiresInSeconds(entity),
        )
        return relayMeshMessage(mesh)
    }

    private suspend fun sendGroupMeshMediaChunks(entity: MessageEntity): Boolean {
        val file = entity.mediaPath?.let { File(it) } ?: return false
        val totalBytesLong = file.length()
        if (!file.exists() || totalBytesLong <= 0L || totalBytesLong > Constants.MAX_CHAT_FILE_BYTES.toLong()) return false
        val totalBytes = totalBytesLong.toInt()
        val roomId = entity.conversationId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
        val roomName = groupRepository.getGroup(roomId)?.roomName ?: Constants.MESH_PUBLIC_ROOM_NAME
        val mediaKind = when (entity.messageType) {
            MessageContentType.IMAGE -> MessageWireCodec.MEDIA_KIND_IMAGE
            MessageContentType.VOICE_NOTE -> MessageWireCodec.MEDIA_KIND_VOICE
            MessageContentType.VIDEO -> MessageWireCodec.MEDIA_KIND_VIDEO
            else -> MessageWireCodec.MEDIA_KIND_FILE
        }
        val chunkSize = Constants.FILE_CHUNK_SIZE_BYTES
        val totalChunks = ceil(totalBytes.toDouble() / chunkSize).toInt().coerceAtLeast(1)
        val expiresSec = computeExpiresInSeconds(entity)
        val displayName = entity.attachmentName ?: file.name
        val startedAtMs = System.currentTimeMillis()
        var bytesSent = 0L

        updateProgress(entity.id, 0.01f)
        try {
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(chunkSize)
                for (index in 0 until totalChunks) {
                    if (!waitIfPausedOrCancelled(entity.id)) {
                        sendTransferCancel(entity.conversationId, entity.id)
                        return false
                    }
                    val read = readFullChunk(fis, buffer, chunkSize)
                    if (read <= 0) return false
                    val slice = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                    val chunk = WireMeshMediaChunk(
                        messageId = entity.id,
                        roomId = roomId,
                        roomName = roomName,
                        originSenderId = entity.senderId,
                        originSenderName = entity.senderDisplayName ?: "NEAR TALK User",
                        mediaKind = mediaKind,
                        timestamp = entity.timestamp,
                        sequenceNumber = entity.sequenceNumber,
                        chunkIndex = index,
                        totalChunks = totalChunks,
                        totalBytes = totalBytes,
                        durationMs = entity.mediaDurationMs,
                        fileName = if (index == 0) (entity.attachmentName ?: entity.content) else "",
                        mimeType = if (index == 0) (entity.attachmentMimeType ?: "") else "",
                        ttl = Constants.MESH_DEFAULT_TTL,
                        hopCount = 0,
                        expiresInSeconds = expiresSec,
                        data = slice,
                    )
                    if (!relayMeshMediaChunk(chunk)) {
                        return false
                    }
                    bytesSent += read
                    val frac = (index + 1).toFloat() / totalChunks.toFloat()
                    updateProgress(entity.id, frac)
                    fastShareManager?.reportExternalProgress(
                        messageId = entity.id,
                        conversationId = entity.conversationId,
                        fileName = displayName,
                        bytesTransferred = bytesSent,
                        totalBytes = totalBytesLong,
                        startedAtMs = startedAtMs,
                        isWifiTurbo = false,
                        isOutgoing = true,
                    )
                }
            }
            return true
        } finally {
            updateProgress(entity.id, null)
            fastShareManager?.clearTransfer(entity.id)
        }
    }

    suspend fun relayMeshMessage(
        msg: WireGroupMeshMessage,
        excludePeerId: String? = null,
        targetPeerId: String? = null,
    ): Boolean {
        val encoded = MessageWireCodec.encodeGroupMeshMessage(msg)
        return if (targetPeerId != null) {
            connectionManager.sendEncryptedPacketToPeer(
                peerDeviceId = targetPeerId,
                type = PacketType.MESH_GROUP_MESSAGE,
                payload = encoded,
            )
        } else {
            connectionManager.broadcastEncryptedPacket(
                type = PacketType.MESH_GROUP_MESSAGE,
                payload = encoded,
                excludePeerId = excludePeerId,
            )
        }
    }

    suspend fun relayMeshMediaChunk(
        chunk: WireMeshMediaChunk,
        excludePeerId: String? = null,
        targetPeerId: String? = null,
    ): Boolean {
        val encoded = MessageWireCodec.encodeMeshMediaChunk(chunk)
        return if (targetPeerId != null) {
            connectionManager.sendEncryptedPacketToPeer(
                peerDeviceId = targetPeerId,
                type = PacketType.MESH_MEDIA_CHUNK,
                payload = encoded,
            )
        } else {
            connectionManager.broadcastEncryptedPacket(
                type = PacketType.MESH_MEDIA_CHUNK,
                payload = encoded,
                excludePeerId = excludePeerId,
            )
        }
    }

    private suspend fun sendImageChunks(entity: MessageEntity): Boolean {
        val file = entity.mediaPath?.let { File(it) } ?: return false
        val totalBytesLong = file.length()
        if (!file.exists() || totalBytesLong <= 0L || totalBytesLong > Constants.MAX_CHAT_IMAGE_BYTES.toLong()) return false

        // Standard non-ViewOnce HD photos >2MB can use Fast Share Wi-Fi Turbo TCP path;
        // View-Once photos use chunked protocol so VIEW_ONCE_CAPTION_PREFIX is guaranteed preserved.
        if (!entity.isViewOnce && fastShareManager?.sendFileOverWifiTurbo(entity, file) == true) {
            return true
        }

        val totalBytes = totalBytesLong.toInt()
        val chunkSize = Constants.IMAGE_CHUNK_SIZE_BYTES
        val totalChunks = ceil(totalBytes.toDouble() / chunkSize).toInt().coerceAtLeast(1)
        val displayName = entity.attachmentName ?: "Photo"
        val wireCaption = if (entity.isViewOnce) {
            "${MessageWireCodec.VIEW_ONCE_CAPTION_PREFIX}${entity.content}"
        } else {
            entity.content
        }
        val startedAtMs = System.currentTimeMillis()
        var bytesSent = 0L

        updateProgress(entity.id, 0.01f)
        try {
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(chunkSize)
                for (index in 0 until totalChunks) {
                    if (!waitIfPausedOrCancelled(entity.id)) {
                        sendTransferCancel(entity.receiverId, entity.id)
                        return false
                    }
                    val read = readFullChunk(fis, buffer, chunkSize)
                    if (read <= 0) return false
                    val slice = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                    val payload = MessageWireCodec.encodeImageChunk(
                        WireImageChunk(
                            messageId = entity.id,
                            timestamp = entity.timestamp,
                            sequenceNumber = entity.sequenceNumber,
                            chunkIndex = index,
                            totalChunks = totalChunks,
                            totalBytes = totalBytes,
                            caption = if (index == 0) wireCaption else "",
                            data = slice,
                        ),
                    )
                    if (!connectionManager.sendEncryptedPacketToPeer(entity.receiverId, PacketType.IMAGE_CHUNK, payload)) {
                        return false
                    }
                    bytesSent += read
                    val frac = (index + 1).toFloat() / totalChunks.toFloat()
                    updateProgress(entity.id, frac)
                    fastShareManager?.reportExternalProgress(
                        messageId = entity.id,
                        conversationId = entity.conversationId,
                        fileName = displayName,
                        bytesTransferred = bytesSent,
                        totalBytes = totalBytesLong,
                        startedAtMs = startedAtMs,
                        isWifiTurbo = false,
                        isOutgoing = true,
                    )
                }
            }
            return true
        } finally {
            updateProgress(entity.id, null)
            fastShareManager?.clearTransfer(entity.id)
        }
    }

    private suspend fun sendVoiceNoteChunks(entity: MessageEntity): Boolean {
        val file = entity.mediaPath?.let { File(it) } ?: return false
        val totalBytesLong = file.length()
        if (!file.exists() || totalBytesLong <= 0L || totalBytesLong > Constants.MAX_VOICE_NOTE_BYTES.toLong()) return false

        if (fastShareManager?.sendFileOverWifiTurbo(entity, file) == true) {
            return true
        }
        if (fastShareManager?.isCancelled(entity.id) == true) {
            sendTransferCancel(entity.receiverId, entity.id)
            return false
        }

        val totalBytes = totalBytesLong.toInt()
        val chunkSize = Constants.FILE_CHUNK_SIZE_BYTES
        val totalChunks = ceil(totalBytes.toDouble() / chunkSize).toInt().coerceAtLeast(1)
        val startedAtMs = System.currentTimeMillis()
        var bytesSent = 0L

        updateProgress(entity.id, 0.01f)
        try {
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(chunkSize)
                for (index in 0 until totalChunks) {
                    if (!waitIfPausedOrCancelled(entity.id)) {
                        sendTransferCancel(entity.receiverId, entity.id)
                        return false
                    }
                    val read = readFullChunk(fis, buffer, chunkSize)
                    if (read <= 0) return false
                    val slice = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                    val payload = MessageWireCodec.encodeVoiceNoteChunk(
                        WireVoiceNoteChunk(
                            messageId = entity.id,
                            timestamp = entity.timestamp,
                            sequenceNumber = entity.sequenceNumber,
                            chunkIndex = index,
                            totalChunks = totalChunks,
                            totalBytes = totalBytes,
                            durationMs = entity.mediaDurationMs,
                            data = slice,
                        ),
                    )
                    if (!connectionManager.sendEncryptedPacketToPeer(entity.receiverId, PacketType.VOICE_NOTE_CHUNK, payload)) {
                        return false
                    }
                    bytesSent += read
                    val frac = (index + 1).toFloat() / totalChunks.toFloat()
                    updateProgress(entity.id, frac)
                    fastShareManager?.reportExternalProgress(
                        messageId = entity.id,
                        conversationId = entity.conversationId,
                        fileName = "Voice note",
                        bytesTransferred = bytesSent,
                        totalBytes = totalBytesLong,
                        startedAtMs = startedAtMs,
                        isWifiTurbo = false,
                        isOutgoing = true,
                    )
                }
            }
            return true
        } finally {
            updateProgress(entity.id, null)
            fastShareManager?.clearTransfer(entity.id)
        }
    }

    private suspend fun sendFileChunks(entity: MessageEntity): Boolean {
        val file = entity.mediaPath?.let { File(it) } ?: return false
        val totalBytesLong = file.length()
        if (!file.exists() || totalBytesLong <= 0L || totalBytesLong > Constants.MAX_CHAT_FILE_BYTES_LONG) return false

        // SHAREit-style Wi-Fi Turbo TCP fast path first (streams up to 4 GB at 20–60+ MB/s!)
        if (fastShareManager?.sendFileOverWifiTurbo(entity, file) == true) {
            return true
        }
        if (fastShareManager?.isCancelled(entity.id) == true) {
            sendTransferCancel(entity.receiverId, entity.id)
            return false
        }
        if (totalBytesLong > Constants.MAX_CHAT_FILE_BYTES.toLong()) {
            return false
        }

        // Disk-streamed Bluetooth chunk fallback (never loads full file into RAM)
        val totalBytes = totalBytesLong.toInt()
        val chunkSize = Constants.FILE_CHUNK_SIZE_BYTES
        val totalChunks = ceil(totalBytes.toDouble() / chunkSize).toInt().coerceAtLeast(1)
        val displayName = entity.attachmentName ?: file.name
        val startedAtMs = System.currentTimeMillis()
        var bytesSent = 0L

        updateProgress(entity.id, 0.01f)
        try {
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(chunkSize)
                for (index in 0 until totalChunks) {
                    if (!waitIfPausedOrCancelled(entity.id)) {
                        sendTransferCancel(entity.receiverId, entity.id)
                        return false
                    }
                    val read = readFullChunk(fis, buffer, chunkSize)
                    if (read <= 0) return false
                    val slice = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                    val payload = MessageWireCodec.encodeFileChunk(
                        WireFileChunk(
                            messageId = entity.id,
                            timestamp = entity.timestamp,
                            sequenceNumber = entity.sequenceNumber,
                            chunkIndex = index,
                            totalChunks = totalChunks,
                            totalBytes = totalBytes,
                            fileName = if (index == 0) (entity.attachmentName ?: "file") else "",
                            mimeType = if (index == 0) (entity.attachmentMimeType ?: "*/*") else "",
                            data = slice,
                        ),
                    )
                    if (!connectionManager.sendEncryptedPacketToPeer(entity.receiverId, PacketType.FILE_CHUNK, payload)) {
                        return false
                    }
                    bytesSent += read
                    val frac = (index + 1).toFloat() / totalChunks.toFloat()
                    updateProgress(entity.id, frac)
                    fastShareManager?.reportExternalProgress(
                        messageId = entity.id,
                        conversationId = entity.conversationId,
                        fileName = displayName,
                        bytesTransferred = bytesSent,
                        totalBytes = totalBytesLong,
                        startedAtMs = startedAtMs,
                        isWifiTurbo = false,
                        isOutgoing = true,
                    )
                }
            }
            return true
        } finally {
            updateProgress(entity.id, null)
            fastShareManager?.clearTransfer(entity.id)
        }
    }

    private fun readFullChunk(fis: FileInputStream, buffer: ByteArray, targetSize: Int): Int {
        var totalRead = 0
        while (totalRead < targetSize) {
            val count = fis.read(buffer, totalRead, targetSize - totalRead)
            if (count <= 0) break
            totalRead += count
        }
        return totalRead
    }

    suspend fun sendReaction(peerDeviceId: String, messageId: String, reaction: String?): Boolean {
        return connectionManager.sendEncryptedPacketToPeer(
            peerDeviceId = peerDeviceId,
            type = PacketType.MESSAGE_REACTION,
            payload = MessageWireCodec.encodeReaction(WireReaction(messageId, reaction)),
        )
    }

    suspend fun sendDeliveryAck(peerDeviceId: String, messageId: String) {
        connectionManager.sendEncryptedPacketToPeer(
            peerDeviceId = peerDeviceId,
            type = PacketType.MESSAGE_ACK,
            payload = MessageWireCodec.encodeAck(messageId),
        )
    }

    suspend fun sendReadReceipt(peerDeviceId: String, messageIds: List<String>) {
        if (messageIds.isEmpty()) return
        connectionManager.sendEncryptedPacketToPeer(
            peerDeviceId = peerDeviceId,
            type = PacketType.MESSAGE_READ,
            payload = MessageWireCodec.encodeReadReceipt(messageIds),
        )
    }

    suspend fun sendMessageEdit(conversationId: String, messageId: String, newContent: String): Boolean {
        val payload = MessageWireCodec.encodeMessageEdit(WireMessageEdit(messageId, newContent))
        return if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.broadcastEncryptedPacket(PacketType.MESSAGE_EDIT, payload)
        } else {
            connectionManager.sendEncryptedPacketToPeer(conversationId, PacketType.MESSAGE_EDIT, payload)
        }
    }

    suspend fun sendTransferCancel(conversationId: String, messageId: String): Boolean {
        val payload = MessageWireCodec.encodeTransferCancel(WireTransferCancel(messageId))
        return if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.broadcastEncryptedPacket(PacketType.TRANSFER_CANCEL, payload)
        } else {
            connectionManager.sendEncryptedPacketToPeer(conversationId, PacketType.TRANSFER_CANCEL, payload)
        }
    }

    suspend fun sendPollVote(
        conversationId: String,
        messageId: String,
        optionIndex: Int,
        voterId: String,
        voterName: String,
    ): Boolean {
        val payload = MessageWireCodec.encodePollVote(WirePollVote(messageId, optionIndex, voterId, voterName))
        return if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.broadcastEncryptedPacket(PacketType.POLL_VOTE, payload)
        } else {
            connectionManager.sendEncryptedPacketToPeer(conversationId, PacketType.POLL_VOTE, payload)
        }
    }

    suspend fun sendUserStatus(targetPeerId: String?, status: WireUserStatus): Boolean {
        val payload = MessageWireCodec.encodeUserStatus(status)
        return if (targetPeerId != null) {
            connectionManager.sendEncryptedPacketToPeer(targetPeerId, PacketType.USER_STATUS, payload)
        } else {
            connectionManager.broadcastEncryptedPacket(PacketType.USER_STATUS, payload)
        }
    }

    suspend fun sendDirectMeshEnvelope(
        envelope: WireDirectMeshEnvelope,
        excludePeerId: String? = null,
        targetHopPeerId: String? = null,
    ): Boolean {
        val payload = MessageWireCodec.encodeDirectMeshEnvelope(envelope)
        if (targetHopPeerId != null) {
            return connectionManager.sendEncryptedPacketToPeer(
                peerDeviceId = targetHopPeerId,
                type = PacketType.DIRECT_MESH_ENVELOPE,
                payload = payload,
            )
        }
        val routeHop = connectionManager.getMeshRoute(envelope.targetPeerId)?.nextHopPeerId
        if (routeHop != null && routeHop != excludePeerId) {
            if (connectionManager.sendEncryptedPacketToPeer(routeHop, PacketType.DIRECT_MESH_ENVELOPE, payload)) {
                return true
            }
        }
        return connectionManager.broadcastEncryptedPacket(
            type = PacketType.DIRECT_MESH_ENVELOPE,
            payload = payload,
            excludePeerId = excludePeerId,
        )
    }

    suspend fun sendDirectMeshAck(
        ack: WireDirectMeshAck,
        excludePeerId: String? = null,
        targetHopPeerId: String? = null,
    ): Boolean {
        val payload = MessageWireCodec.encodeDirectMeshAck(ack)
        if (targetHopPeerId != null) {
            return connectionManager.sendEncryptedPacketToPeer(
                peerDeviceId = targetHopPeerId,
                type = PacketType.DIRECT_MESH_ACK,
                payload = payload,
            )
        }
        val routeHop = connectionManager.getMeshRoute(ack.originSenderId)?.nextHopPeerId
        if (routeHop != null && routeHop != excludePeerId) {
            if (connectionManager.sendEncryptedPacketToPeer(routeHop, PacketType.DIRECT_MESH_ACK, payload)) {
                return true
            }
        }
        return connectionManager.broadcastEncryptedPacket(
            type = PacketType.DIRECT_MESH_ACK,
            payload = payload,
            excludePeerId = excludePeerId,
        )
    }

    suspend fun sendViewOnceOpened(conversationId: String, messageId: String): Boolean {
        val payload = MessageWireCodec.encodeViewOnceOpened(WireViewOnceOpened(messageId))
        return if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.broadcastEncryptedPacket(PacketType.VIEW_ONCE_OPENED, payload)
        } else {
            connectionManager.sendEncryptedPacketToPeer(conversationId, PacketType.VIEW_ONCE_OPENED, payload)
        }
    }

    suspend fun sendGameMove(conversationId: String, messageId: String, updatedBoardJson: String): Boolean {
        val payload = MessageWireCodec.encodeGameMove(WireGameMove(messageId, updatedBoardJson))
        return if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.broadcastEncryptedPacket(PacketType.GAME_MOVE, payload)
        } else {
            connectionManager.sendEncryptedPacketToPeer(conversationId, PacketType.GAME_MOVE, payload)
        }
    }

    suspend fun sendLocationLiveUpdate(
        conversationId: String,
        messageId: String,
        updatedLocationJson: String,
    ): Boolean {
        val payload = MessageWireCodec.encodeLocationUpdate(WireLocationUpdate(messageId, updatedLocationJson))
        return if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.broadcastEncryptedPacket(PacketType.LOCATION_LIVE_UPDATE, payload)
        } else {
            connectionManager.sendEncryptedPacketToPeer(conversationId, PacketType.LOCATION_LIVE_UPDATE, payload)
        }
    }
}

