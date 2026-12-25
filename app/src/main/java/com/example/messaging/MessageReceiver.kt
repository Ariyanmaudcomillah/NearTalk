package com.example.messaging

import android.content.Context
import android.util.Base64
import com.example.bluetooth.Packet
import com.example.bluetooth.PacketType
import com.example.core.SecurityManager
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.DeviceRepository
import com.example.data.repository.GroupRepository
import com.example.data.repository.MessageRepository
import com.example.location.LocationPinCodec
import com.example.util.ChatFileUtils
import com.example.util.Constants
import com.example.util.ImageCompressionUtils
import com.example.util.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class MessageReceiver(
    private val context: Context,
    private val messageRepository: MessageRepository,
    private val groupRepository: GroupRepository,
    private val messageSender: MessageSender,
    private val fastShareManager: FastShareManager? = null,
    private val securityManager: SecurityManager? = null,
    private val deviceRepository: DeviceRepository? = null,
) {
    private val _transferProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val transferProgress: StateFlow<Map<String, Float>> = _transferProgress.asStateFlow()

    private fun updateProgress(messageId: String, progress: Float?) {
        _transferProgress.update { current ->
            if (progress == null) current - messageId else current + (messageId to progress.coerceIn(0f, 1f))
        }
    }

    private data class ImageAssembly(
        val senderId: String,
        val timestamp: Long,
        val sequenceNumber: Long,
        val totalChunks: Int,
        val totalBytes: Int,
        var caption: String,
        val partFile: File,
        val receivedFlags: BooleanArray,
        var receivedCount: Int = 0,
        var receivedBytes: Long = 0L,
        val startedAtMs: Long = System.currentTimeMillis(),
    )

    private data class VoiceAssembly(
        val senderId: String,
        val timestamp: Long,
        val sequenceNumber: Long,
        val totalChunks: Int,
        val totalBytes: Int,
        val durationMs: Long,
        val partFile: File,
        val receivedFlags: BooleanArray,
        var receivedCount: Int = 0,
    )

    private data class FileAssembly(
        val senderId: String,
        val timestamp: Long,
        val sequenceNumber: Long,
        val totalChunks: Int,
        val totalBytes: Int,
        var fileName: String,
        var mimeType: String,
        val partFile: File,
        val receivedFlags: BooleanArray,
        var receivedCount: Int = 0,
        var receivedBytes: Long = 0L,
        val startedAtMs: Long = System.currentTimeMillis(),
    )

    private data class MeshMediaAssembly(
        val roomId: String,
        var roomName: String,
        val originSenderId: String,
        val originSenderName: String,
        val mediaKind: Int,
        val timestamp: Long,
        val sequenceNumber: Long,
        val totalChunks: Int,
        val totalBytes: Int,
        val durationMs: Long,
        var fileName: String,
        var mimeType: String,
        val expiresInSeconds: Long,
        val partFile: File,
        val receivedFlags: BooleanArray,
        var receivedCount: Int = 0,
        var receivedBytes: Long = 0L,
        val startedAtMs: Long = System.currentTimeMillis(),
    )

    private val pendingImages = ConcurrentHashMap<String, ImageAssembly>()
    private val pendingVoices = ConcurrentHashMap<String, VoiceAssembly>()
    private val pendingFiles = ConcurrentHashMap<String, FileAssembly>()
    private val pendingMeshMedia = ConcurrentHashMap<String, MeshMediaAssembly>()
    private val seenMeshMediaChunkKeys = ConcurrentHashMap.newKeySet<String>()
    private val seenDirectEnvelopeIds = ConcurrentHashMap.newKeySet<String>()
    private val seenDirectAckIds = ConcurrentHashMap.newKeySet<String>()
    private val directEnvelopeReturnHops = ConcurrentHashMap<String, String>()

    suspend fun handlePacket(
        packet: Packet,
        localDeviceId: String,
        activeChatPeerId: String?,
        readReceiptsEnabled: Boolean,
        isAppInForeground: Boolean,
        onNewIncomingMessage: (MessageEntity) -> Unit,
        onMeshRelayNeeded: (WireGroupMeshMessage, String) -> Unit,
        onMeshMediaRelayNeeded: (WireMeshMediaChunk, String) -> Unit,
        onUserStatusReceived: (WireUserStatus) -> Unit = {},
        onDirectMeshRelayNeeded: (WireDirectMeshEnvelope, String) -> Unit = { _, _ -> },
        onDirectMeshAckRelayNeeded: (WireDirectMeshAck, String) -> Unit = { _, _ -> },
        onPeerIdentityDiscovered: (String, String) -> Unit = { _, _ -> },
    ) {
        when (packet.type) {
            PacketType.TEXT_MESSAGE -> {
                val decoded = MessageWireCodec.decodeTextMessage(packet.payload) ?: return
                val isViewingNow = isAppInForeground && activeChatPeerId == packet.senderId
                val expiresAt = decoded.expiresInSeconds
                    .takeIf { it > 0L }
                    ?.let { System.currentTimeMillis() + it * 1_000L }
                val (msgType, cleanContent) = parseSpecialTextPayload(decoded.content)
                val entity = MessageEntity(
                    id = decoded.messageId,
                    conversationId = packet.senderId,
                    senderId = packet.senderId,
                    receiverId = localDeviceId,
                    content = cleanContent,
                    timestamp = decoded.timestamp,
                    status = MessageStatus.DELIVERED,
                    sequenceNumber = decoded.sequenceNumber,
                    isOutgoing = false,
                    isReadLocally = isViewingNow,
                    messageType = msgType,
                    replyToMessageId = decoded.replyToMessageId,
                    replyPreview = decoded.replyPreview,
                    expiresAt = expiresAt,
                )
                val inserted = messageRepository.insertIfAbsent(entity)
                messageSender.sendDeliveryAck(packet.senderId, decoded.messageId)
                if (inserted) {
                    if (isViewingNow && readReceiptsEnabled) {
                        messageSender.sendReadReceipt(packet.senderId, listOf(decoded.messageId))
                    } else {
                        onNewIncomingMessage(entity)
                    }
                    Logger.d("Messaging", "Received and stored message seq=${decoded.sequenceNumber}")
                }
            }
            PacketType.IMAGE_CHUNK -> {
                val chunk = MessageWireCodec.decodeImageChunk(packet.payload) ?: return
                val assembly = pendingImages.getOrPut(chunk.messageId) {
                    ImageAssembly(
                        senderId = packet.senderId,
                        timestamp = chunk.timestamp,
                        sequenceNumber = chunk.sequenceNumber,
                        totalChunks = chunk.totalChunks,
                        totalBytes = chunk.totalBytes,
                        caption = chunk.caption,
                        partFile = ChatFileUtils.prepareTempPartFile(context, "img_${chunk.messageId}"),
                        receivedFlags = BooleanArray(chunk.totalChunks),
                    )
                }
                if (chunk.caption.isNotBlank()) assembly.caption = chunk.caption
                if (chunk.chunkIndex in assembly.receivedFlags.indices && !assembly.receivedFlags[chunk.chunkIndex]) {
                    val offset = chunkOffset(chunk.chunkIndex, chunk.totalChunks, chunk.totalBytes, chunk.data.size)
                    ChatFileUtils.writeChunkAtOffset(assembly.partFile, offset, chunk.data)
                    assembly.receivedFlags[chunk.chunkIndex] = true
                    assembly.receivedCount++
                    assembly.receivedBytes += chunk.data.size
                }
                val frac = assembly.receivedCount.toFloat() / assembly.totalChunks.toFloat()
                updateProgress(chunk.messageId, frac)
                fastShareManager?.reportExternalProgress(
                    messageId = chunk.messageId,
                    conversationId = packet.senderId,
                    fileName = "HD Photo",
                    bytesTransferred = assembly.receivedBytes,
                    totalBytes = assembly.totalBytes.toLong(),
                    startedAtMs = assembly.startedAtMs,
                    isWifiTurbo = false,
                    isOutgoing = false,
                )
                if (assembly.receivedCount == assembly.totalChunks) {
                    pendingImages.remove(chunk.messageId)
                    updateProgress(chunk.messageId, null)
                    fastShareManager?.clearTransfer(chunk.messageId)
                    val targetFile = ImageCompressionUtils.prepareReceivedImageTargetFile(context, chunk.messageId)
                    val savedPath = ChatFileUtils.finalizePartFile(assembly.partFile, targetFile) ?: return

                    val rawCaption = assembly.caption
                    val isViewOnce = rawCaption.startsWith(MessageWireCodec.VIEW_ONCE_CAPTION_PREFIX)
                    val cleanCaption = if (isViewOnce) {
                        rawCaption.removePrefix(MessageWireCodec.VIEW_ONCE_CAPTION_PREFIX).ifBlank { "📷 View-Once Photo" }
                    } else {
                        rawCaption.ifBlank { "📷 Photo" }
                    }
                    val isViewingNow = isAppInForeground && activeChatPeerId == packet.senderId
                    val entity = MessageEntity(
                        id = chunk.messageId,
                        conversationId = packet.senderId,
                        senderId = packet.senderId,
                        receiverId = localDeviceId,
                        content = cleanCaption,
                        timestamp = assembly.timestamp,
                        status = MessageStatus.DELIVERED,
                        sequenceNumber = assembly.sequenceNumber,
                        isOutgoing = false,
                        isReadLocally = isViewingNow,
                        messageType = MessageContentType.IMAGE,
                        mediaPath = savedPath,
                        isViewOnce = isViewOnce,
                        isViewOnceOpened = false,
                    )
                    val inserted = messageRepository.insertIfAbsent(entity)
                    messageSender.sendDeliveryAck(packet.senderId, chunk.messageId)
                    if (inserted) {
                        if (isViewingNow && readReceiptsEnabled) {
                            messageSender.sendReadReceipt(packet.senderId, listOf(chunk.messageId))
                        } else {
                            onNewIncomingMessage(entity)
                        }
                    }
                }
            }
            PacketType.VOICE_NOTE_CHUNK -> {
                val chunk = MessageWireCodec.decodeVoiceNoteChunk(packet.payload) ?: return
                val assembly = pendingVoices.getOrPut(chunk.messageId) {
                    VoiceAssembly(
                        senderId = packet.senderId,
                        timestamp = chunk.timestamp,
                        sequenceNumber = chunk.sequenceNumber,
                        totalChunks = chunk.totalChunks,
                        totalBytes = chunk.totalBytes,
                        durationMs = chunk.durationMs,
                        partFile = ChatFileUtils.prepareTempPartFile(context, "voice_${chunk.messageId}"),
                        receivedFlags = BooleanArray(chunk.totalChunks),
                    )
                }
                if (chunk.chunkIndex in assembly.receivedFlags.indices && !assembly.receivedFlags[chunk.chunkIndex]) {
                    val offset = chunkOffset(chunk.chunkIndex, chunk.totalChunks, chunk.totalBytes, chunk.data.size)
                    ChatFileUtils.writeChunkAtOffset(assembly.partFile, offset, chunk.data)
                    assembly.receivedFlags[chunk.chunkIndex] = true
                    assembly.receivedCount++
                }
                updateProgress(chunk.messageId, assembly.receivedCount.toFloat() / assembly.totalChunks.toFloat())
                if (assembly.receivedCount == assembly.totalChunks) {
                    pendingVoices.remove(chunk.messageId)
                    updateProgress(chunk.messageId, null)
                    val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
                    val targetFile = File(mediaDir, "${chunk.messageId}.m4a")
                    val savedPath = ChatFileUtils.finalizePartFile(assembly.partFile, targetFile) ?: return

                    val isViewingNow = isAppInForeground && activeChatPeerId == packet.senderId
                    val entity = MessageEntity(
                        id = chunk.messageId,
                        conversationId = packet.senderId,
                        senderId = packet.senderId,
                        receiverId = localDeviceId,
                        content = "🎤 Voice message",
                        timestamp = assembly.timestamp,
                        status = MessageStatus.DELIVERED,
                        sequenceNumber = assembly.sequenceNumber,
                        isOutgoing = false,
                        isReadLocally = isViewingNow,
                        messageType = MessageContentType.VOICE_NOTE,
                        mediaPath = savedPath,
                        mediaDurationMs = assembly.durationMs,
                    )
                    val inserted = messageRepository.insertIfAbsent(entity)
                    messageSender.sendDeliveryAck(packet.senderId, chunk.messageId)
                    if (inserted) {
                        if (isViewingNow && readReceiptsEnabled) {
                            messageSender.sendReadReceipt(packet.senderId, listOf(chunk.messageId))
                        } else {
                            onNewIncomingMessage(entity)
                        }
                    }
                }
            }
            PacketType.FILE_CHUNK -> {
                val chunk = MessageWireCodec.decodeFileChunk(packet.payload) ?: return
                val assembly = pendingFiles.getOrPut(chunk.messageId) {
                    FileAssembly(
                        senderId = packet.senderId,
                        timestamp = chunk.timestamp,
                        sequenceNumber = chunk.sequenceNumber,
                        totalChunks = chunk.totalChunks,
                        totalBytes = chunk.totalBytes,
                        fileName = chunk.fileName,
                        mimeType = chunk.mimeType,
                        partFile = ChatFileUtils.prepareTempPartFile(context, "file_${chunk.messageId}"),
                        receivedFlags = BooleanArray(chunk.totalChunks),
                    )
                }
                if (chunk.fileName.isNotBlank()) assembly.fileName = chunk.fileName
                if (chunk.mimeType.isNotBlank()) assembly.mimeType = chunk.mimeType
                if (chunk.chunkIndex in assembly.receivedFlags.indices && !assembly.receivedFlags[chunk.chunkIndex]) {
                    val offset = chunkOffset(chunk.chunkIndex, chunk.totalChunks, chunk.totalBytes, chunk.data.size)
                    ChatFileUtils.writeChunkAtOffset(assembly.partFile, offset, chunk.data)
                    assembly.receivedFlags[chunk.chunkIndex] = true
                    assembly.receivedCount++
                    assembly.receivedBytes += chunk.data.size
                }
                val frac = assembly.receivedCount.toFloat() / assembly.totalChunks.toFloat()
                updateProgress(chunk.messageId, frac)
                fastShareManager?.reportExternalProgress(
                    messageId = chunk.messageId,
                    conversationId = packet.senderId,
                    fileName = assembly.fileName.ifBlank { "Shared File" },
                    bytesTransferred = assembly.receivedBytes,
                    totalBytes = assembly.totalBytes.toLong(),
                    startedAtMs = assembly.startedAtMs,
                    isWifiTurbo = false,
                    isOutgoing = false,
                )
                if (assembly.receivedCount == assembly.totalChunks) {
                    pendingFiles.remove(chunk.messageId)
                    updateProgress(chunk.messageId, null)
                    fastShareManager?.clearTransfer(chunk.messageId)
                    val finalName = assembly.fileName.ifBlank { "attachment.bin" }
                    val targetFile = ChatFileUtils.prepareMediaTargetFile(context, chunk.messageId, finalName)
                    val savedPath = ChatFileUtils.finalizePartFile(assembly.partFile, targetFile) ?: return

                    val isVideo = assembly.mimeType.startsWith("video/", ignoreCase = true)
                    val contentType = if (isVideo) MessageContentType.VIDEO else MessageContentType.FILE
                    val previewText = if (isVideo) "🎬 $finalName" else "📎 $finalName"

                    val isViewingNow = isAppInForeground && activeChatPeerId == packet.senderId
                    val entity = MessageEntity(
                        id = chunk.messageId,
                        conversationId = packet.senderId,
                        senderId = packet.senderId,
                        receiverId = localDeviceId,
                        content = previewText,
                        timestamp = assembly.timestamp,
                        status = MessageStatus.DELIVERED,
                        sequenceNumber = assembly.sequenceNumber,
                        isOutgoing = false,
                        isReadLocally = isViewingNow,
                        messageType = contentType,
                        mediaPath = savedPath,
                        attachmentName = finalName,
                        attachmentSizeBytes = assembly.totalBytes.toLong(),
                        attachmentMimeType = assembly.mimeType.ifBlank { "application/octet-stream" },
                    )
                    val inserted = messageRepository.insertIfAbsent(entity)
                    messageSender.sendDeliveryAck(packet.senderId, chunk.messageId)
                    if (inserted) {
                        if (isViewingNow && readReceiptsEnabled) {
                            messageSender.sendReadReceipt(packet.senderId, listOf(chunk.messageId))
                        } else {
                            onNewIncomingMessage(entity)
                        }
                    }
                }
            }
            PacketType.MESSAGE_REACTION -> {
                val r = MessageWireCodec.decodeReaction(packet.payload) ?: return
                messageRepository.updateReaction(r.messageId, r.reaction)
            }
            PacketType.MESH_GROUP_MESSAGE -> {
                val mesh = MessageWireCodec.decodeGroupMeshMessage(packet.payload) ?: return
                if (mesh.originSenderId == localDeviceId) return
                val conversationId = "${Constants.GROUP_CONVERSATION_PREFIX}${mesh.roomId}"

                if (groupRepository.getGroup(mesh.roomId) == null) {
                    groupRepository.upsertGroup(
                        GroupRoomEntity(
                            roomId = mesh.roomId,
                            roomName = mesh.roomName,
                            createdBy = mesh.originSenderName,
                            createdAt = mesh.timestamp,
                            isMeshPublic = mesh.roomId == Constants.MESH_PUBLIC_ROOM_ID,
                        ),
                    )
                }

                val expiresAt = mesh.expiresInSeconds
                    .takeIf { it > 0L }
                    ?.let { System.currentTimeMillis() + it * 1_000L }

                val (msgType, cleanContent) = parseSpecialTextPayload(mesh.content)
                val isViewingNow = isAppInForeground && activeChatPeerId == conversationId
                val entity = MessageEntity(
                    id = mesh.messageId,
                    conversationId = conversationId,
                    senderId = mesh.originSenderId,
                    receiverId = conversationId,
                    content = cleanContent,
                    timestamp = mesh.timestamp,
                    status = MessageStatus.DELIVERED,
                    sequenceNumber = mesh.sequenceNumber,
                    isOutgoing = false,
                    isReadLocally = isViewingNow,
                    messageType = msgType,
                    replyToMessageId = mesh.replyToMessageId,
                    replyPreview = mesh.replyPreview,
                    senderDisplayName = mesh.originSenderName,
                    expiresAt = expiresAt,
                    relayHops = mesh.hopCount + 1,
                )
                val inserted = messageRepository.insertIfAbsent(entity)
                if (inserted) {
                    if (!isViewingNow) {
                        onNewIncomingMessage(entity)
                    }
                    if (mesh.ttl > 1) {
                        onMeshRelayNeeded(
                            mesh.copy(ttl = mesh.ttl - 1, hopCount = mesh.hopCount + 1),
                            packet.senderId,
                        )
                    }
                }
            }
            PacketType.MESH_MEDIA_CHUNK -> {
                val chunk = MessageWireCodec.decodeMeshMediaChunk(packet.payload) ?: return
                if (chunk.originSenderId == localDeviceId) return
                val chunkKey = "${chunk.messageId}#${chunk.chunkIndex}"
                if (!seenMeshMediaChunkKeys.add(chunkKey)) return
                if (seenMeshMediaChunkKeys.size > 4000) seenMeshMediaChunkKeys.clear()

                val conversationId = "${Constants.GROUP_CONVERSATION_PREFIX}${chunk.roomId}"
                if (groupRepository.getGroup(chunk.roomId) == null) {
                    groupRepository.upsertGroup(
                        GroupRoomEntity(
                            roomId = chunk.roomId,
                            roomName = chunk.roomName,
                            createdBy = chunk.originSenderName,
                            createdAt = chunk.timestamp,
                            isMeshPublic = chunk.roomId == Constants.MESH_PUBLIC_ROOM_ID,
                        ),
                    )
                }

                if (chunk.ttl > 1) {
                    onMeshMediaRelayNeeded(
                        chunk.copy(ttl = chunk.ttl - 1, hopCount = chunk.hopCount + 1),
                        packet.senderId,
                    )
                }

                val assembly = pendingMeshMedia.getOrPut(chunk.messageId) {
                    MeshMediaAssembly(
                        roomId = chunk.roomId,
                        roomName = chunk.roomName,
                        originSenderId = chunk.originSenderId,
                        originSenderName = chunk.originSenderName,
                        mediaKind = chunk.mediaKind,
                        timestamp = chunk.timestamp,
                        sequenceNumber = chunk.sequenceNumber,
                        totalChunks = chunk.totalChunks,
                        totalBytes = chunk.totalBytes,
                        durationMs = chunk.durationMs,
                        fileName = chunk.fileName,
                        mimeType = chunk.mimeType,
                        expiresInSeconds = chunk.expiresInSeconds,
                        partFile = ChatFileUtils.prepareTempPartFile(context, "mesh_${chunk.messageId}"),
                        receivedFlags = BooleanArray(chunk.totalChunks),
                    )
                }
                if (chunk.fileName.isNotBlank()) assembly.fileName = chunk.fileName
                if (chunk.mimeType.isNotBlank()) assembly.mimeType = chunk.mimeType
                if (chunk.chunkIndex in assembly.receivedFlags.indices && !assembly.receivedFlags[chunk.chunkIndex]) {
                    val offset = chunkOffset(chunk.chunkIndex, chunk.totalChunks, chunk.totalBytes, chunk.data.size)
                    ChatFileUtils.writeChunkAtOffset(assembly.partFile, offset, chunk.data)
                    assembly.receivedFlags[chunk.chunkIndex] = true
                    assembly.receivedCount++
                    assembly.receivedBytes += chunk.data.size
                }
                val frac = assembly.receivedCount.toFloat() / assembly.totalChunks.toFloat()
                updateProgress(chunk.messageId, frac)
                fastShareManager?.reportExternalProgress(
                    messageId = chunk.messageId,
                    conversationId = conversationId,
                    fileName = assembly.fileName.ifBlank { "Group Media" },
                    bytesTransferred = assembly.receivedBytes,
                    totalBytes = assembly.totalBytes.toLong(),
                    startedAtMs = assembly.startedAtMs,
                    isWifiTurbo = false,
                    isOutgoing = false,
                )
                if (assembly.receivedCount == assembly.totalChunks) {
                    pendingMeshMedia.remove(chunk.messageId)
                    updateProgress(chunk.messageId, null)
                    fastShareManager?.clearTransfer(chunk.messageId)

                    val (contentType, savedPath, preview) = when (assembly.mediaKind) {
                        MessageWireCodec.MEDIA_KIND_IMAGE -> {
                            val targetFile = ImageCompressionUtils.prepareReceivedImageTargetFile(context, chunk.messageId)
                            val p = ChatFileUtils.finalizePartFile(assembly.partFile, targetFile) ?: return
                            Triple(MessageContentType.IMAGE, p, "📷 Photo")
                        }
                        MessageWireCodec.MEDIA_KIND_VOICE -> {
                            val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
                            val p = ChatFileUtils.finalizePartFile(assembly.partFile, File(mediaDir, "${chunk.messageId}.m4a"))
                                ?: return
                            Triple(MessageContentType.VOICE_NOTE, p, "🎤 Voice message")
                        }
                        MessageWireCodec.MEDIA_KIND_VIDEO -> {
                            val fn = assembly.fileName.ifBlank { "video.mp4" }
                            val p = ChatFileUtils.finalizePartFile(
                                assembly.partFile,
                                ChatFileUtils.prepareMediaTargetFile(context, chunk.messageId, fn),
                            ) ?: return
                            Triple(MessageContentType.VIDEO, p, "🎬 $fn")
                        }
                        else -> {
                            val fn = assembly.fileName.ifBlank { "file.bin" }
                            val p = ChatFileUtils.finalizePartFile(
                                assembly.partFile,
                                ChatFileUtils.prepareMediaTargetFile(context, chunk.messageId, fn),
                            ) ?: return
                            Triple(MessageContentType.FILE, p, "📎 $fn")
                        }
                    }

                    val expiresAt = assembly.expiresInSeconds
                        .takeIf { it > 0L }
                        ?.let { System.currentTimeMillis() + it * 1_000L }
                    val isViewingNow = isAppInForeground && activeChatPeerId == conversationId
                    val entity = MessageEntity(
                        id = chunk.messageId,
                        conversationId = conversationId,
                        senderId = assembly.originSenderId,
                        receiverId = conversationId,
                        content = preview,
                        timestamp = assembly.timestamp,
                        status = MessageStatus.DELIVERED,
                        sequenceNumber = assembly.sequenceNumber,
                        isOutgoing = false,
                        isReadLocally = isViewingNow,
                        messageType = contentType,
                        mediaPath = savedPath,
                        attachmentName = assembly.fileName.ifBlank { null },
                        attachmentSizeBytes = assembly.totalBytes.toLong(),
                        attachmentMimeType = assembly.mimeType.ifBlank { null },
                        mediaDurationMs = assembly.durationMs,
                        senderDisplayName = assembly.originSenderName,
                        expiresAt = expiresAt,
                    )
                    val inserted = messageRepository.insertIfAbsent(entity)
                    if (inserted && !isViewingNow) {
                        onNewIncomingMessage(entity)
                    }
                }
            }
            PacketType.MESSAGE_ACK -> {
                val ackedId = MessageWireCodec.decodeAck(packet.payload) ?: return
                messageRepository.updateMessageStatus(ackedId, MessageStatus.DELIVERED)
            }
            PacketType.MESSAGE_READ -> {
                val readIds = MessageWireCodec.decodeReadReceipt(packet.payload)
                messageRepository.markOutgoingRead(packet.senderId, readIds)
            }
            PacketType.MESSAGE_EDIT -> {
                val edit = MessageWireCodec.decodeMessageEdit(packet.payload) ?: return
                messageRepository.updateEditedContent(edit.messageId, edit.newContent)
            }
            PacketType.TRANSFER_CANCEL -> {
                val cancel = MessageWireCodec.decodeTransferCancel(packet.payload) ?: return
                abortIncomingAssembly(cancel.messageId)
            }
            PacketType.POLL_VOTE -> {
                val vote = MessageWireCodec.decodePollVote(packet.payload) ?: return
                val existing = messageRepository.getMessageById(vote.messageId) ?: return
                if (existing.messageType == MessageContentType.POLL) {
                    val updated = PollContentCodec.applyVote(existing.content, vote.optionIndex, vote.voterId)
                    messageRepository.updatePollContent(vote.messageId, updated)
                }
            }
            PacketType.USER_STATUS -> {
                val status = MessageWireCodec.decodeUserStatus(packet.payload) ?: return
                onUserStatusReceived(status)
            }
            PacketType.VIEW_ONCE_OPENED -> {
                val opened = MessageWireCodec.decodeViewOnceOpened(packet.payload) ?: return
                handleViewOnceOpenedReceipt(opened.messageId)
            }
            PacketType.GAME_MOVE -> {
                val move = MessageWireCodec.decodeGameMove(packet.payload) ?: return
                val existing = messageRepository.getMessageById(move.messageId) ?: return
                if (existing.messageType == MessageContentType.GAME) {
                    messageRepository.updateGameContent(move.messageId, move.updatedBoardJson)
                }
            }
            PacketType.LOCATION_LIVE_UPDATE -> {
                val update = MessageWireCodec.decodeLocationUpdate(packet.payload) ?: return
                val existing = messageRepository.getMessageById(update.messageId) ?: return
                if (existing.messageType == MessageContentType.LOCATION) {
                    messageRepository.updateLocationContent(update.messageId, update.updatedLocationJson)
                }
            }
            PacketType.DIRECT_MESH_ENVELOPE -> {
                val env = MessageWireCodec.decodeDirectMeshEnvelope(packet.payload) ?: return
                if (env.originSenderId == localDeviceId) return
                val dedupeKey = "${env.messageId}#${env.contentTypeCode}"
                if (!seenDirectEnvelopeIds.add(dedupeKey)) return
                if (seenDirectEnvelopeIds.size > 3000) seenDirectEnvelopeIds.clear()

                directEnvelopeReturnHops["msg|${env.messageId}"] = packet.senderId
                directEnvelopeReturnHops["peer|${env.originSenderId}"] = packet.senderId
                if (env.originIdentityPubB64.isNotBlank()) {
                    onPeerIdentityDiscovered(env.originSenderId, env.originIdentityPubB64)
                }

                if (env.targetPeerId != localDeviceId) {
                    if (env.ttl > 1) {
                        onDirectMeshRelayNeeded(
                            env.copy(ttl = env.ttl - 1, hopCount = env.hopCount + 1),
                            packet.senderId,
                        )
                    }
                    return
                }

                // Final recipient: ensure sender exists locally & cache E2E key
                ensureMeshSenderDeviceSaved(
                    senderId = env.originSenderId,
                    displayName = env.originSenderName,
                    pubB64 = env.originIdentityPubB64,
                )
                val plainBytes = if (env.isEncryptedE2E && env.originIdentityPubB64.isNotBlank() && securityManager != null) {
                    val pubBytes = runCatching { Base64.decode(env.originIdentityPubB64, Base64.DEFAULT) }.getOrNull()
                        ?: return
                    val aad = "${env.messageId}|${env.originSenderId}|${env.targetPeerId}".toByteArray(Charsets.UTF_8)
                    securityManager.decryptEndToEndEnvelope(
                        peerPublicKeyBytes = pubBytes,
                        localDeviceId = localDeviceId,
                        remoteDeviceId = env.originSenderId,
                        ivAndCiphertext = env.payloadBytes,
                        aad = aad,
                    ) ?: return
                } else {
                    env.payloadBytes
                }

                when (env.contentTypeCode) {
                    MessageWireCodec.DIRECT_CONTENT_VIEW_ONCE_OPENED -> {
                        val opened = MessageWireCodec.decodeViewOnceOpened(plainBytes) ?: return
                        handleViewOnceOpenedReceipt(opened.messageId)
                    }
                    MessageWireCodec.DIRECT_CONTENT_GAME_MOVE -> {
                        val move = MessageWireCodec.decodeGameMove(plainBytes) ?: return
                        val existing = messageRepository.getMessageById(move.messageId) ?: return
                        if (existing.messageType == MessageContentType.GAME) {
                            messageRepository.updateGameContent(move.messageId, move.updatedBoardJson)
                        }
                    }
                    MessageWireCodec.DIRECT_CONTENT_LOCATION_UPDATE -> {
                        val update = MessageWireCodec.decodeLocationUpdate(plainBytes) ?: return
                        val existing = messageRepository.getMessageById(update.messageId) ?: return
                        if (existing.messageType == MessageContentType.LOCATION) {
                            messageRepository.updateLocationContent(update.messageId, update.updatedLocationJson)
                        }
                    }
                    else -> {
                        val wireText = MessageWireCodec.decodeTextMessage(plainBytes) ?: return
                        val (msgType, cleanContent) = when (env.contentTypeCode) {
                            MessageWireCodec.DIRECT_CONTENT_POLL -> MessageContentType.POLL to wireText.content.removePrefix(PollContentCodec.MESH_POLL_PREFIX)
                            MessageWireCodec.DIRECT_CONTENT_GAME -> MessageContentType.GAME to wireText.content.removePrefix(GameContentCodec.MESH_GAME_PREFIX)
                            MessageWireCodec.DIRECT_CONTENT_LOCATION -> MessageContentType.LOCATION to wireText.content.removePrefix(LocationPinCodec.MESH_LOCATION_PREFIX)
                            else -> parseSpecialTextPayload(wireText.content)
                        }
                        val isViewingNow = isAppInForeground && activeChatPeerId == env.originSenderId
                        val expiresAt = env.expiresInSeconds
                            .takeIf { it > 0L }
                            ?.let { System.currentTimeMillis() + it * 1_000L }
                        val hops = (env.hopCount + 1).coerceAtLeast(2)
                        val entity = MessageEntity(
                            id = env.messageId,
                            conversationId = env.originSenderId,
                            senderId = env.originSenderId,
                            receiverId = localDeviceId,
                            content = cleanContent,
                            timestamp = wireText.timestamp,
                            status = MessageStatus.DELIVERED,
                            sequenceNumber = wireText.sequenceNumber,
                            isOutgoing = false,
                            isReadLocally = isViewingNow,
                            messageType = msgType,
                            replyToMessageId = wireText.replyToMessageId,
                            replyPreview = wireText.replyPreview,
                            senderDisplayName = env.originSenderName,
                            expiresAt = expiresAt,
                            isViewOnce = env.isViewOnce,
                            relayHops = hops,
                        )
                        val inserted = messageRepository.insertIfAbsent(entity)
                        if (inserted && !isViewingNow) {
                            onNewIncomingMessage(entity)
                        }
                    }
                }
                messageSender.sendDirectMeshAck(
                    ack = WireDirectMeshAck(
                        messageId = env.messageId,
                        originSenderId = env.originSenderId,
                        recipientId = localDeviceId,
                        hopsTaken = env.hopCount + 1,
                        ttl = Constants.MESH_DEFAULT_TTL + 1,
                    ),
                    targetHopPeerId = packet.senderId,
                )
            }
            PacketType.DIRECT_MESH_ACK -> {
                val ack = MessageWireCodec.decodeDirectMeshAck(packet.payload) ?: return
                if (!seenDirectAckIds.add(ack.messageId)) return
                if (seenDirectAckIds.size > 3000) seenDirectAckIds.clear()

                if (ack.originSenderId == localDeviceId) {
                    messageRepository.updateMessageStatus(ack.messageId, MessageStatus.DELIVERED)
                } else if (ack.ttl > 1) {
                    val backHop = directEnvelopeReturnHops.remove("msg|${ack.messageId}")
                        ?: directEnvelopeReturnHops["peer|${ack.originSenderId}"]
                    onDirectMeshAckRelayNeeded(
                        ack.copy(ttl = ack.ttl - 1),
                        backHop ?: packet.senderId,
                    )
                }
            }
            else -> Unit
        }
    }

    private fun parseSpecialTextPayload(raw: String): Pair<MessageContentType, String> = when {
        raw.startsWith(PollContentCodec.MESH_POLL_PREFIX) ->
            MessageContentType.POLL to raw.removePrefix(PollContentCodec.MESH_POLL_PREFIX)
        raw.startsWith(GameContentCodec.MESH_GAME_PREFIX) ->
            MessageContentType.GAME to raw.removePrefix(GameContentCodec.MESH_GAME_PREFIX)
        raw.startsWith(LocationPinCodec.MESH_LOCATION_PREFIX) ->
            MessageContentType.LOCATION to raw.removePrefix(LocationPinCodec.MESH_LOCATION_PREFIX)
        else -> MessageContentType.TEXT to raw
    }

    private suspend fun handleViewOnceOpenedReceipt(messageId: String) {
        val existing = messageRepository.getMessageById(messageId)
        messageRepository.markViewOnceOpened(messageId)
        existing?.mediaPath?.let { path ->
            runCatching {
                val f = File(path)
                if (f.exists()) f.delete()
            }
        }
    }

    private suspend fun ensureMeshSenderDeviceSaved(senderId: String, displayName: String, pubB64: String) {
        val repo = deviceRepository ?: return
        val existing = repo.getDevice(senderId)
        val fp = if (pubB64.isNotBlank() && securityManager != null) {
            runCatching {
                val bytes = Base64.decode(pubB64, Base64.DEFAULT)
                securityManager?.computeFingerprint(bytes)
            }.getOrNull() ?: existing?.publicKeyFingerprint ?: "MESH"
        } else {
            existing?.publicKeyFingerprint ?: "MESH"
        }
        repo.upsertDevice(
            DeviceEntity(
                id = senderId,
                displayName = displayName.ifBlank { existing?.displayName ?: "Mesh Friend" },
                nickname = existing?.nickname.orEmpty(),
                publicKeyFingerprint = fp,
                bluetoothAddress = existing?.bluetoothAddress,
                profileImage = existing?.profileImage,
                lastConnectedAt = System.currentTimeMillis(),
                isTrusted = existing?.isTrusted ?: false,
                isBlocked = existing?.isBlocked ?: false,
                onlinePublicKeyB64 = pubB64.ifBlank { existing?.onlinePublicKeyB64 },
            ),
        )
    }

    fun abortIncomingAssembly(messageId: String) {
        fastShareManager?.cancelTransfer(messageId)
        updateProgress(messageId, null)
        pendingImages.remove(messageId)?.let { runCatching { it.partFile.delete() } }
        pendingVoices.remove(messageId)?.let { runCatching { it.partFile.delete() } }
        pendingFiles.remove(messageId)?.let { runCatching { it.partFile.delete() } }
        pendingMeshMedia.remove(messageId)?.let { runCatching { it.partFile.delete() } }
    }

    /**
     * Computes byte offset of chunkIndex dynamically regardless of uniform block size:
     * for indices < totalChunks - 1 the sender slice size matches Constants or chunk.data.size;
     * for the final chunk (totalBytes - lastChunkLen) places it cleanly at the exact tail.
     */
    private fun chunkOffset(chunkIndex: Int, totalChunks: Int, totalBytes: Int, dataLen: Int): Long {
        if (chunkIndex == totalChunks - 1) {
            return (totalBytes - dataLen).coerceAtLeast(0).toLong()
        }
        return chunkIndex.toLong() * dataLen.toLong()
    }
}

