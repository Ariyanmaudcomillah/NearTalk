package com.example.messaging

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.audio.RecordedVoiceNote
import com.example.bluetooth.PacketType
import com.example.core.ConnectionManager
import com.example.core.DeviceIdentityManager
import com.example.core.SecurityManager
import com.example.data.local.ConversationSummaryRow
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.DeviceRepository
import com.example.data.repository.GroupRepository
import com.example.data.repository.MessageRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.location.LocationPinCodec
import com.example.location.LocationPinPayload
import com.example.util.ChatFileUtils
import com.example.util.Constants
import com.example.util.ImageCompressionUtils
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class PeerStatusItem(
    val statusId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val bgColorArgb: Long,
    val createdAt: Long,
    val expiresAt: Long,
    val imagePath: String? = null,
    val isOwn: Boolean = false,
)

class MessageManager(
    private val context: Context,
    private val connectionManager: ConnectionManager,
    private val identityManager: DeviceIdentityManager,
    private val securityManager: SecurityManager,
    private val deviceRepository: DeviceRepository,
    private val messageRepository: MessageRepository,
    private val groupRepository: GroupRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope,
) {
    val fastShareManager = FastShareManager(
        context = context,
        connectionManager = connectionManager,
        messageRepository = messageRepository,
        scope = scope,
        localDeviceIdProvider = { identityManager.ensureDeviceId() },
        onIncomingFileCompleted = { entity -> onIncomingFastShareCompleted(entity) },
    )
    private val sender = MessageSender(connectionManager, messageRepository, groupRepository, fastShareManager)
    private val receiver = MessageReceiver(
        context = context,
        messageRepository = messageRepository,
        groupRepository = groupRepository,
        messageSender = sender,
        fastShareManager = fastShareManager,
        securityManager = securityManager,
        deviceRepository = deviceRepository,
    )

    @Volatile
    private var activeChatPeerId: String? = null

    @Volatile
    var isAppInForeground: Boolean = false

    private val _incomingMessageAlerts = MutableSharedFlow<MessageEntity>(extraBufferCapacity = 16)
    val incomingMessageAlerts: SharedFlow<MessageEntity> = _incomingMessageAlerts.asSharedFlow()

    private val _statuses = MutableStateFlow<List<PeerStatusItem>>(emptyList())
    val statuses: StateFlow<List<PeerStatusItem>> = _statuses.asStateFlow()

    val transferStats: StateFlow<Map<String, TransferStats>> = fastShareManager.transferStats

    val transferProgress: StateFlow<Map<String, Float>> = combine(
        sender.transferProgress,
        receiver.transferProgress,
        transferStats,
    ) { outgoing, incoming, stats ->
        val statsMap = stats.mapValues { it.value.progressFraction }
        incoming + outgoing + statsMap
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val conversationSummaries: Flow<List<ConversationSummaryRow>> =
        messageRepository.conversationSummaries

    val allGroups: Flow<List<GroupRoomEntity>> = groupRepository.allGroups

    // Bounded Multi-Hop Mesh Relay cache (Group + Direct Store-and-Forward Courier persisted to disk)
    private data class RelayEntry(
        val message: WireGroupMeshMessage,
        val receivedFromPeerId: String?,
        val storedAtMs: Long,
    )

    private data class DirectCourierEntry(
        val envelope: WireDirectMeshEnvelope,
        val receivedFromPeerId: String?,
        val storedAtMs: Long,
    )

    private val meshRelayBuffer = ConcurrentHashMap<String, RelayEntry>()
    private val directCourierBuffer = ConcurrentHashMap<String, DirectCourierEntry>()
    private val activeSendJobs = ConcurrentHashMap<String, Job>()
    private val courierQueueFile = File(context.filesDir, "mesh_courier_queue.json")
    private val statusFile = File(context.filesDir, "statuses_24h.json")
    private val statusMediaDir = File(context.filesDir, "status_media")

    init {
        fastShareManager.start()
        scope.launch {
            try {
                groupRepository.ensureDefaultMeshRoom()
                messageRepository.deleteExpiredMessages()
                loadStatusesFromDisk()
                loadCourierQueueFromDisk()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("MessageManager", "Failed initial room/expiry setup", t)
            }
        }

        // Periodic background sweep for disappearing messages & 24h statuses
        scope.launch {
            while (isActive) {
                delay(15_000L)
                runCatching { messageRepository.deleteExpiredMessages() }
                runCatching { pruneExpiredStatuses() }
            }
        }

        scope.launch {
            connectionManager.inboundControlAndMessagePackets.collect { packet ->
                try {
                    if (packet.type == PacketType.TEXT_MESSAGE ||
                        packet.type == PacketType.IMAGE_CHUNK ||
                        packet.type == PacketType.VOICE_NOTE_CHUNK ||
                        packet.type == PacketType.FILE_CHUNK ||
                        packet.type == PacketType.MESSAGE_REACTION ||
                        packet.type == PacketType.MESH_GROUP_MESSAGE ||
                        packet.type == PacketType.MESH_MEDIA_CHUNK ||
                        packet.type == PacketType.MESSAGE_ACK ||
                        packet.type == PacketType.MESSAGE_READ ||
                        packet.type == PacketType.MESSAGE_EDIT ||
                        packet.type == PacketType.TRANSFER_CANCEL ||
                        packet.type == PacketType.POLL_VOTE ||
                        packet.type == PacketType.USER_STATUS ||
                        packet.type == PacketType.DIRECT_MESH_ENVELOPE ||
                        packet.type == PacketType.DIRECT_MESH_ACK ||
                        packet.type == PacketType.VIEW_ONCE_OPENED ||
                        packet.type == PacketType.GAME_MOVE ||
                        packet.type == PacketType.LOCATION_LIVE_UPDATE
                    ) {
                        val localId = identityManager.ensureDeviceId()
                        val readReceiptsEnabled = userPreferencesRepository.userProfile.first().readReceiptsEnabled
                        receiver.handlePacket(
                            packet = packet,
                            localDeviceId = localId,
                            activeChatPeerId = activeChatPeerId,
                            readReceiptsEnabled = readReceiptsEnabled,
                            isAppInForeground = isAppInForeground,
                            onNewIncomingMessage = { _incomingMessageAlerts.tryEmit(it) },
                            onMeshRelayNeeded = { relayMsg, fromPeerId ->
                                enqueueForMeshRelay(relayMsg, fromPeerId)
                            },
                            onMeshMediaRelayNeeded = { relayChunk, fromPeerId ->
                                scope.launch {
                                    runCatching {
                                        sender.relayMeshMediaChunk(relayChunk, excludePeerId = fromPeerId)
                                    }
                                }
                            },
                            onUserStatusReceived = { incomingStatus ->
                                scope.launch {
                                    saveIncomingStatus(incomingStatus)
                                }
                            },
                            onDirectMeshRelayNeeded = { relayEnv, fromPeerId ->
                                enqueueForDirectMeshCourier(relayEnv, fromPeerId)
                            },
                            onDirectMeshAckRelayNeeded = { relayAck, targetHopPeerId ->
                                scope.launch {
                                    runCatching {
                                        sender.sendDirectMeshAck(relayAck, targetHopPeerId = targetHopPeerId)
                                    }
                                    removeDirectCourier(relayAck.messageId)
                                }
                            },
                            onPeerIdentityDiscovered = { peerId, pubB64 ->
                                connectionManager.cachePeerIdentityPubB64(peerId, pubB64)
                            },
                        )
                        if (packet.type == PacketType.DIRECT_MESH_ACK) {
                            MessageWireCodec.decodeDirectMeshAck(packet.payload)?.let { ack ->
                                if (ack.originSenderId == localId) {
                                    removeDirectCourier(ack.messageId)
                                }
                            }
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("MessageManager", "Failed processing inbound packet", t)
                }
            }
        }

        // Flush pending direct messages + buffered mesh messages + active statuses whenever ANY peer joins
        scope.launch {
            connectionManager.peerConnectedEvents.collect { peerId ->
                try {
                    flushPendingMessages(peerId)
                    flushMeshRelayToConnectedPeer(peerId)
                    flushDirectMeshCouriers(peerId)
                    syncOwnStatusesToPeer(peerId)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("MessageManager", "Failed flushing queued messages for $peerId", t)
                }
            }
        }

        // Flush queued direct mesh envelopes whenever a new multi-hop mesh route becomes available
        scope.launch {
            connectionManager.meshReachablePeers.collect { routes ->
                if (routes.isNotEmpty()) {
                    try {
                        flushPendingForMeshRoutes(routes.keys)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        Logger.w("MessageManager", "Failed flushing mesh-routed envelopes", t)
                    }
                }
            }
        }
    }

    private fun isPeerConnected(peerId: String): Boolean =
        connectionManager.connectedPeers.value.any { it.deviceId == peerId }

    private fun isPeerDirectlyOrMeshReachable(peerId: String): Boolean =
        connectionManager.isPeerReachableDirectOrMesh(peerId)

    private fun canDeliverNow(conversationId: String): Boolean =
        if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.connectedPeers.value.isNotEmpty()
        } else {
            isPeerConnected(conversationId)
        }

    private suspend fun computeExpiresAt(conversationId: String, now: Long): Long? {
        val sec = userPreferencesRepository.userProfile.first().disappearSecondsFor(conversationId)
        return if (sec > 0L) now + sec * 1_000L else null
    }

    fun hasWifiTurboLink(peerDeviceId: String): Boolean {
        if (peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) return false
        return connectionManager.getPeerFastShareTarget(peerDeviceId) != null ||
            connectionManager.connectedPeers.value.any { it.deviceId == peerDeviceId && it.transportMedium.isWifiBased }
    }

    private suspend fun onIncomingFastShareCompleted(entity: MessageEntity) {
        val isViewingNow = isAppInForeground && activeChatPeerId == entity.conversationId
        if (isViewingNow) {
            messageRepository.markConversationReadLocally(entity.conversationId)
        }
        sender.sendDeliveryAck(entity.senderId, entity.id)
        val readReceiptsEnabled = runCatching { userPreferencesRepository.userProfile.first().readReceiptsEnabled }.getOrDefault(true)
        if (isViewingNow && readReceiptsEnabled) {
            sender.sendReadReceipt(entity.senderId, listOf(entity.id))
        } else if (!isViewingNow) {
            _incomingMessageAlerts.tryEmit(entity)
        }
    }

    fun observeMessages(peerDeviceId: String): Flow<List<Message>> =
        messageRepository.observeMessages(peerDeviceId).map { list -> list.map { it.toDomain() } }

    fun setActiveChatPeer(peerDeviceId: String?) {
        activeChatPeerId = peerDeviceId
        if (peerDeviceId != null) {
            scope.launch {
                messageRepository.deleteExpiredMessages()
                markConversationAsRead(peerDeviceId)
            }
        }
    }

    suspend fun createGroupRoom(rawName: String): String {
        val cleanName = rawName.trim().ifBlank { "Offline Group" }
        val profile = identityManager.currentProfile()
        val roomId = UUID.randomUUID().toString().take(8)
        groupRepository.upsertGroup(
            GroupRoomEntity(
                roomId = roomId,
                roomName = cleanName,
                createdBy = profile.displayName.ifBlank { "You" },
                createdAt = System.currentTimeMillis(),
                isMeshPublic = false,
            ),
        )
        return "${Constants.GROUP_CONVERSATION_PREFIX}$roomId"
    }

    private fun launchTrackedSend(entity: MessageEntity) {
        activeSendJobs[entity.id]?.cancel()
        val job = scope.launch(Dispatchers.IO) {
            try {
                sender.sendEntity(entity)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("MessageManager", "Tracked send failed for ${entity.id}", t)
            }
        }
        activeSendJobs[entity.id] = job
        job.invokeOnCompletion {
            activeSendJobs.remove(entity.id, job)
        }
    }

    fun pauseTransfer(messageId: String) {
        fastShareManager.pauseTransfer(messageId)
    }

    fun resumeTransfer(messageId: String) {
        fastShareManager.resumeTransfer(messageId)
    }

    suspend fun cancelAndDeleteTransfer(conversationId: String, messageId: String) {
        val existing = messageRepository.getMessageById(messageId)
        fastShareManager.cancelTransfer(messageId)
        activeSendJobs.remove(messageId)?.cancel()
        receiver.abortIncomingAssembly(messageId)
        if (canDeliverNow(conversationId)) {
            runCatching { sender.sendTransferCancel(conversationId, messageId) }
        }
        existing?.mediaPath?.let { path ->
            runCatching {
                val f = File(path)
                val chatMediaDir = File(context.filesDir, "chat_media").canonicalPath
                if (f.exists() && f.canonicalPath.startsWith(chatMediaDir)) {
                    f.delete()
                }
            }
        }
        messageRepository.deleteMessage(messageId)
        fastShareManager.clearTransfer(messageId)
    }

    suspend fun sendMessage(
        peerDeviceId: String,
        rawText: String,
        replyToMessageId: String? = null,
        replyPreview: String? = null,
    ): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(peerDeviceId)
        val isGroup = peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(peerDeviceId, now)
        val expiresSec = expiresAt?.let { ((it - now) / 1_000L).coerceAtLeast(1L) } ?: 0L

        val entity = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = peerDeviceId,
            senderId = localId,
            receiverId = peerDeviceId,
            content = text,
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.TEXT,
            replyToMessageId = replyToMessageId,
            replyPreview = replyPreview,
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        if (isGroup) {
            val roomId = peerDeviceId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
            val roomName = groupRepository.getGroup(roomId)?.roomName ?: Constants.MESH_PUBLIC_ROOM_NAME
            enqueueForMeshRelay(
                WireGroupMeshMessage(
                    messageId = entity.id,
                    roomId = roomId,
                    roomName = roomName,
                    originSenderId = localId,
                    originSenderName = localName,
                    timestamp = entity.timestamp,
                    sequenceNumber = seq,
                    content = text,
                    ttl = Constants.MESH_DEFAULT_TTL,
                    hopCount = 0,
                    replyToMessageId = replyToMessageId,
                    replyPreview = replyPreview,
                    expiresInSeconds = expiresSec,
                ),
                fromPeerId = null,
            )
        }

        return when {
            canDeliverNow(peerDeviceId) -> sender.sendEntity(entity)
            !isGroup -> sendOrQueueDirectMeshEnvelope(
                entity = entity,
                contentTypeCode = MessageWireCodec.DIRECT_CONTENT_TEXT,
                plainBytes = MessageWireCodec.encodeTextMessage(
                    WireTextMessage(
                        messageId = entity.id,
                        timestamp = entity.timestamp,
                        sequenceNumber = seq,
                        content = text,
                        replyToMessageId = replyToMessageId,
                        replyPreview = replyPreview,
                        expiresInSeconds = expiresSec,
                    ),
                ),
            )
            else -> false
        }
    }

    suspend fun sendImageMessage(
        peerDeviceId: String,
        imageUri: Uri,
        caption: String = "",
        preserveHdOriginal: Boolean = true,
        isViewOnce: Boolean = false,
    ): Boolean {
        val messageId = UUID.randomUUID().toString()
        val savedPath = withContext(Dispatchers.IO) {
            ImageCompressionUtils.savePickedImageForChat(
                context = context,
                uri = imageUri,
                messageId = messageId,
                preserveHdOriginal = preserveHdOriginal && !isViewOnce,
            )
        } ?: return false
        val savedFile = File(savedPath)

        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(peerDeviceId)
        val isGroup = peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(peerDeviceId, now)

        val entity = MessageEntity(
            id = messageId,
            conversationId = peerDeviceId,
            senderId = localId,
            receiverId = peerDeviceId,
            content = caption.trim().ifBlank { if (isViewOnce) "📷 View-Once Photo" else "📷 Photo" },
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.IMAGE,
            mediaPath = savedPath,
            attachmentName = savedFile.name,
            attachmentSizeBytes = savedFile.length(),
            attachmentMimeType = "image/jpeg",
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
            isViewOnce = isViewOnce,
            isViewOnceOpened = false,
        )
        messageRepository.insertIfAbsent(entity)

        return if (canDeliverNow(peerDeviceId)) {
            launchTrackedSend(entity)
            true
        } else {
            false
        }
    }

    suspend fun consumeViewOnceMessage(messageId: String) {
        val existing = messageRepository.getMessageById(messageId) ?: return
        if (!existing.isViewOnce || existing.isViewOnceOpened) return
        messageRepository.markViewOnceOpened(messageId)
        existing.mediaPath?.let { path ->
            runCatching {
                val f = File(path)
                val chatMediaDir = File(context.filesDir, "chat_media").canonicalPath
                if (f.exists() && f.canonicalPath.startsWith(chatMediaDir)) {
                    f.delete()
                }
            }
        }
        val convId = existing.conversationId
        if (canDeliverNow(convId)) {
            sender.sendViewOnceOpened(convId, messageId)
        } else if (!convId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            val receiptEntity = existing.copy(
                id = "vo_open_${messageId}",
                receiverId = existing.senderId,
                senderId = identityManager.ensureDeviceId(),
            )
            sendOrQueueDirectMeshEnvelope(
                entity = receiptEntity,
                contentTypeCode = MessageWireCodec.DIRECT_CONTENT_VIEW_ONCE_OPENED,
                plainBytes = MessageWireCodec.encodeViewOnceOpened(WireViewOnceOpened(messageId)),
                updateDbStatus = false,
            )
        }
    }

    suspend fun sendVoiceNoteMessage(peerDeviceId: String, note: RecordedVoiceNote): Boolean {
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(peerDeviceId)
        val isGroup = peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(peerDeviceId, now)
        val noteFile = File(note.filePath)

        val entity = MessageEntity(
            id = note.messageId,
            conversationId = peerDeviceId,
            senderId = localId,
            receiverId = peerDeviceId,
            content = "🎤 Voice message",
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.VOICE_NOTE,
            mediaPath = note.filePath,
            attachmentName = noteFile.name,
            attachmentSizeBytes = noteFile.length(),
            attachmentMimeType = "audio/mp4",
            mediaDurationMs = note.durationMs,
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        return if (canDeliverNow(peerDeviceId)) {
            launchTrackedSend(entity)
            true
        } else {
            false
        }
    }

    suspend fun sendFileMessage(peerDeviceId: String, fileUri: Uri): Boolean {
        val messageId = UUID.randomUUID().toString()
        val copied = withContext(Dispatchers.IO) {
            ChatFileUtils.copyDocumentForChat(
                context = context,
                uri = fileUri,
                messageId = messageId,
                maxBytes = Constants.MAX_ORDINARY_CHAT_FILE_BYTES,
            )
        } ?: return false

        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(peerDeviceId)
        val isGroup = peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(peerDeviceId, now)

        val entity = MessageEntity(
            id = messageId,
            conversationId = peerDeviceId,
            senderId = localId,
            receiverId = peerDeviceId,
            content = "📎 ${copied.fileName}",
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.FILE,
            mediaPath = copied.localPath,
            attachmentName = copied.fileName,
            attachmentSizeBytes = copied.sizeBytes,
            attachmentMimeType = copied.mimeType,
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        return if (canDeliverNow(peerDeviceId)) {
            launchTrackedSend(entity)
            true
        } else {
            false
        }
    }

    suspend fun sendVideoMessage(peerDeviceId: String, videoUri: Uri, caption: String = ""): Boolean {
        val messageId = UUID.randomUUID().toString()
        val copied = withContext(Dispatchers.IO) {
            ChatFileUtils.copyDocumentForChat(
                context = context,
                uri = videoUri,
                messageId = messageId,
                maxBytes = Constants.MAX_ORDINARY_CHAT_VIDEO_BYTES,
            )
        } ?: return false

        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(peerDeviceId)
        val isGroup = peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(peerDeviceId, now)
        val cleanCaption = caption.trim()

        val entity = MessageEntity(
            id = messageId,
            conversationId = peerDeviceId,
            senderId = localId,
            receiverId = peerDeviceId,
            content = if (cleanCaption.isNotBlank()) cleanCaption else "🎬 ${copied.fileName}",
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.VIDEO,
            mediaPath = copied.localPath,
            attachmentName = copied.fileName,
            attachmentSizeBytes = copied.sizeBytes,
            attachmentMimeType = if (copied.mimeType.startsWith("video/", true)) copied.mimeType else "video/mp4",
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        return if (canDeliverNow(peerDeviceId)) {
            launchTrackedSend(entity)
            true
        } else {
            false
        }
    }

    suspend fun sendDirectFile(
        peerDeviceId: String,
        localFile: File,
        displayName: String,
        mimeType: String,
        messageType: MessageContentType,
        caption: String = "",
        durationMs: Long = 0L,
    ): Boolean {
        if (!localFile.exists() || localFile.length() <= 0L) return false
        val messageId = UUID.randomUUID().toString()
        val destFile = withContext(Dispatchers.IO) {
            val target = when (messageType) {
                MessageContentType.IMAGE -> ImageCompressionUtils.prepareReceivedImageTargetFile(context, messageId, displayName)
                MessageContentType.VOICE_NOTE -> File(File(context.filesDir, "chat_media").apply { mkdirs() }, "$messageId.m4a")
                else -> ChatFileUtils.prepareMediaTargetFile(context, messageId, displayName)
            }
            localFile.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output, bufferSize = 524_288) }
            }
            target
        }

        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(peerDeviceId)
        val isGroup = peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(peerDeviceId, now)
        val preview = caption.trim().ifBlank {
            when (messageType) {
                MessageContentType.IMAGE -> "📷 Photo"
                MessageContentType.VIDEO -> "🎬 $displayName"
                MessageContentType.VOICE_NOTE -> "🎤 Voice message"
                else -> "📎 $displayName"
            }
        }

        val entity = MessageEntity(
            id = messageId,
            conversationId = peerDeviceId,
            senderId = localId,
            receiverId = peerDeviceId,
            content = preview,
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = messageType,
            mediaPath = destFile.absolutePath,
            attachmentName = displayName,
            attachmentSizeBytes = destFile.length(),
            attachmentMimeType = mimeType,
            mediaDurationMs = durationMs,
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        return if (canDeliverNow(peerDeviceId)) {
            launchTrackedSend(entity)
            true
        } else {
            false
        }
    }

    suspend fun toggleReaction(peerDeviceId: String, messageId: String, emoji: String) {
        val existing = messageRepository.getMessageById(messageId) ?: return
        val nextReaction = if (existing.reaction == emoji) null else emoji
        messageRepository.updateReaction(messageId, nextReaction)
        if (!peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX) && isPeerConnected(peerDeviceId)) {
            sender.sendReaction(peerDeviceId, messageId, nextReaction)
        }
    }

    suspend fun editMessage(conversationId: String, messageId: String, newText: String): Boolean {
        val clean = newText.trim()
        if (clean.isBlank()) return false
        val existing = messageRepository.getMessageById(messageId) ?: return false
        if (!existing.isOutgoing || existing.messageType != MessageContentType.TEXT) return false
        messageRepository.updateEditedContent(messageId, clean)
        if (canDeliverNow(conversationId)) {
            sender.sendMessageEdit(conversationId, messageId, clean)
        }
        return true
    }

    suspend fun togglePinMessage(messageId: String) {
        val existing = messageRepository.getMessageById(messageId) ?: return
        messageRepository.updatePinned(messageId, !existing.isPinned)
    }

    suspend fun forwardMessage(source: Message, targetConversationId: String): Boolean {
        if (targetConversationId.isBlank()) return false
        if (source.messageType == MessageContentType.TEXT) {
            sendMessage(targetConversationId, source.content)
            return true
        }
        val mediaPath = source.mediaPath
        val mediaFile = if (!mediaPath.isNullOrBlank()) File(mediaPath) else null
        if (mediaFile != null && mediaFile.exists()) {
            return sendDirectFile(
                peerDeviceId = targetConversationId,
                localFile = mediaFile,
                displayName = source.attachmentName ?: mediaFile.name,
                mimeType = source.attachmentMimeType ?: "*/*",
                messageType = source.messageType,
                caption = source.content,
                durationMs = source.mediaDurationMs,
            )
        }
        if (source.content.isNotBlank()) {
            sendMessage(targetConversationId, source.content)
            return true
        }
        return false
    }

    suspend fun sendPollMessage(conversationId: String, question: String, options: List<String>): Boolean {
        val cleanQuestion = question.trim()
        val cleanOptions = options.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(4)
        if (cleanQuestion.isBlank() || cleanOptions.size < 2) return false

        val pollJson = PollContentCodec.encode(
            PollData(
                question = cleanQuestion,
                options = cleanOptions.map { PollOptionData(text = it, voterIds = emptyList()) },
            ),
        )
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(conversationId)
        val isGroup = conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(conversationId, now)
        val expiresSec = expiresAt?.let { ((it - now) / 1_000L).coerceAtLeast(1L) } ?: 0L

        val entity = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            senderId = localId,
            receiverId = conversationId,
            content = pollJson,
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.POLL,
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        if (isGroup) {
            val roomId = conversationId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
            val roomName = groupRepository.getGroup(roomId)?.roomName ?: Constants.MESH_PUBLIC_ROOM_NAME
            enqueueForMeshRelay(
                WireGroupMeshMessage(
                    messageId = entity.id,
                    roomId = roomId,
                    roomName = roomName,
                    originSenderId = localId,
                    originSenderName = localName,
                    timestamp = now,
                    sequenceNumber = seq,
                    content = "${PollContentCodec.MESH_POLL_PREFIX}$pollJson",
                    ttl = Constants.MESH_DEFAULT_TTL,
                    hopCount = 0,
                    expiresInSeconds = expiresSec,
                ),
                fromPeerId = null,
            )
        }

        return when {
            canDeliverNow(conversationId) -> sender.sendEntity(entity)
            !isGroup -> sendOrQueueDirectMeshEnvelope(
                entity = entity,
                contentTypeCode = MessageWireCodec.DIRECT_CONTENT_POLL,
                plainBytes = MessageWireCodec.encodeTextMessage(
                    WireTextMessage(
                        messageId = entity.id,
                        timestamp = now,
                        sequenceNumber = seq,
                        content = "${PollContentCodec.MESH_POLL_PREFIX}$pollJson",
                        expiresInSeconds = expiresSec,
                    ),
                ),
            )
            else -> false
        }
    }

    suspend fun voteOnPoll(conversationId: String, messageId: String, optionIndex: Int) {
        val existing = messageRepository.getMessageById(messageId) ?: return
        if (existing.messageType != MessageContentType.POLL) return
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val updatedJson = PollContentCodec.applyVote(existing.content, optionIndex, localId)
        messageRepository.updatePollContent(messageId, updatedJson)
        if (canDeliverNow(conversationId)) {
            sender.sendPollVote(conversationId, messageId, optionIndex, localId, localName)
        }
    }

    suspend fun sendTicTacToeGame(conversationId: String): Boolean {
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(conversationId)
        val isGroup = conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(conversationId, now)
        val expiresSec = expiresAt?.let { ((it - now) / 1_000L).coerceAtLeast(1L) } ?: 0L
        val gameJson = GameContentCodec.encode(GameContentCodec.initial(localId, localName))

        val entity = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            senderId = localId,
            receiverId = conversationId,
            content = gameJson,
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.GAME,
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        if (isGroup) {
            val roomId = conversationId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
            val roomName = groupRepository.getGroup(roomId)?.roomName ?: Constants.MESH_PUBLIC_ROOM_NAME
            enqueueForMeshRelay(
                WireGroupMeshMessage(
                    messageId = entity.id,
                    roomId = roomId,
                    roomName = roomName,
                    originSenderId = localId,
                    originSenderName = localName,
                    timestamp = now,
                    sequenceNumber = seq,
                    content = "${GameContentCodec.MESH_GAME_PREFIX}$gameJson",
                    ttl = Constants.MESH_DEFAULT_TTL,
                    hopCount = 0,
                    expiresInSeconds = expiresSec,
                ),
                fromPeerId = null,
            )
        }

        return when {
            canDeliverNow(conversationId) -> sender.sendEntity(entity)
            !isGroup -> sendOrQueueDirectMeshEnvelope(
                entity = entity,
                contentTypeCode = MessageWireCodec.DIRECT_CONTENT_GAME,
                plainBytes = MessageWireCodec.encodeTextMessage(
                    WireTextMessage(
                        messageId = entity.id,
                        timestamp = now,
                        sequenceNumber = seq,
                        content = "${GameContentCodec.MESH_GAME_PREFIX}$gameJson",
                        expiresInSeconds = expiresSec,
                    ),
                ),
            )
            else -> false
        }
    }

    suspend fun makeGameMove(conversationId: String, messageId: String, cellIndex: Int, reset: Boolean = false) {
        val existing = messageRepository.getMessageById(messageId) ?: return
        if (existing.messageType != MessageContentType.GAME) return
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val updatedJson = GameContentCodec.applyMove(existing.content, cellIndex, localId, localName, reset)
        if (updatedJson == existing.content) return
        messageRepository.updateGameContent(messageId, updatedJson)

        if (canDeliverNow(conversationId)) {
            sender.sendGameMove(conversationId, messageId, updatedJson)
        } else if (!conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX) &&
            connectionManager.connectedPeers.value.isNotEmpty()
        ) {
            val moveEntity = existing.copy(
                id = "${messageId}_mv_${System.currentTimeMillis()}",
                senderId = localId,
                receiverId = conversationId,
                senderDisplayName = localName,
            )
            sendOrQueueDirectMeshEnvelope(
                entity = moveEntity,
                contentTypeCode = MessageWireCodec.DIRECT_CONTENT_GAME_MOVE,
                plainBytes = MessageWireCodec.encodeGameMove(WireGameMove(messageId, updatedJson)),
                updateDbStatus = false,
            )
        }
    }

    suspend fun sendLocationPinMessage(
        conversationId: String,
        pin: LocationPinPayload,
        messageIdOverride: String? = null,
    ): String {
        val messageId = messageIdOverride ?: UUID.randomUUID().toString()
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val seq = messageRepository.nextOutgoingSequence(conversationId)
        val isGroup = conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val now = System.currentTimeMillis()
        val expiresAt = computeExpiresAt(conversationId, now)
        val expiresSec = expiresAt?.let { ((it - now) / 1_000L).coerceAtLeast(1L) } ?: 0L
        val finalPin = pin.copy(
            liveSessionId = if (pin.isLive) messageId else "",
        )
        val locJson = LocationPinCodec.encode(finalPin)

        val entity = MessageEntity(
            id = messageId,
            conversationId = conversationId,
            senderId = localId,
            receiverId = conversationId,
            content = locJson,
            timestamp = now,
            status = MessageStatus.PENDING,
            sequenceNumber = seq,
            isOutgoing = true,
            isReadLocally = true,
            messageType = MessageContentType.LOCATION,
            senderDisplayName = if (isGroup) localName else null,
            expiresAt = expiresAt,
        )
        messageRepository.insertIfAbsent(entity)

        if (isGroup) {
            val roomId = conversationId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
            val roomName = groupRepository.getGroup(roomId)?.roomName ?: Constants.MESH_PUBLIC_ROOM_NAME
            enqueueForMeshRelay(
                WireGroupMeshMessage(
                    messageId = entity.id,
                    roomId = roomId,
                    roomName = roomName,
                    originSenderId = localId,
                    originSenderName = localName,
                    timestamp = now,
                    sequenceNumber = seq,
                    content = "${LocationPinCodec.MESH_LOCATION_PREFIX}$locJson",
                    ttl = Constants.MESH_DEFAULT_TTL,
                    hopCount = 0,
                    expiresInSeconds = expiresSec,
                ),
                fromPeerId = null,
            )
        }

        when {
            canDeliverNow(conversationId) -> sender.sendEntity(entity)
            !isGroup -> sendOrQueueDirectMeshEnvelope(
                entity = entity,
                contentTypeCode = MessageWireCodec.DIRECT_CONTENT_LOCATION,
                plainBytes = MessageWireCodec.encodeTextMessage(
                    WireTextMessage(
                        messageId = entity.id,
                        timestamp = now,
                        sequenceNumber = seq,
                        content = "${LocationPinCodec.MESH_LOCATION_PREFIX}$locJson",
                        expiresInSeconds = expiresSec,
                    ),
                ),
            )
        }
        return messageId
    }

    suspend fun sendLiveLocationUpdate(
        conversationId: String,
        messageId: String,
        pin: LocationPinPayload,
    ) {
        val updatedJson = LocationPinCodec.encode(pin)
        messageRepository.updateLocationContent(messageId, updatedJson)
        if (canDeliverNow(conversationId)) {
            sender.sendLocationLiveUpdate(conversationId, messageId, updatedJson)
        } else if (!conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX) &&
            connectionManager.connectedPeers.value.isNotEmpty()
        ) {
            val localId = identityManager.ensureDeviceId()
            val existing = messageRepository.getMessageById(messageId)
            val updateEntity = (existing ?: MessageEntity(
                id = messageId,
                conversationId = conversationId,
                senderId = localId,
                receiverId = conversationId,
                content = updatedJson,
                timestamp = System.currentTimeMillis(),
                status = MessageStatus.SENT,
                sequenceNumber = 0L,
                isOutgoing = true,
            )).copy(id = "${messageId}_loc_${System.currentTimeMillis()}", receiverId = conversationId, senderId = localId)
            sendOrQueueDirectMeshEnvelope(
                entity = updateEntity,
                contentTypeCode = MessageWireCodec.DIRECT_CONTENT_LOCATION_UPDATE,
                plainBytes = MessageWireCodec.encodeLocationUpdate(WireLocationUpdate(messageId, updatedJson)),
                updateDbStatus = false,
            )
        }
    }

    suspend fun postMyStatus(text: String, bgColorArgb: Long, imageUri: Uri? = null): Boolean {
        val cleanText = text.trim()
        if (cleanText.isBlank() && imageUri == null) return false
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val statusId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val expiresAt = now + 24L * 3600_000L

        val imageBytes = if (imageUri != null) {
            withContext(Dispatchers.IO) {
                ImageCompressionUtils.encodeStatusThumbnail(context, imageUri)
            }
        } else {
            null
        }
        val imagePath = if (imageBytes != null) {
            withContext(Dispatchers.IO) {
                statusMediaDir.mkdirs()
                val f = File(statusMediaDir, "$statusId.jpg")
                f.writeBytes(imageBytes)
                f.absolutePath
            }
        } else {
            null
        }

        val item = PeerStatusItem(
            statusId = statusId,
            senderId = localId,
            senderName = localName,
            text = cleanText,
            bgColorArgb = bgColorArgb,
            createdAt = now,
            expiresAt = expiresAt,
            imagePath = imagePath,
            isOwn = true,
        )
        upsertStatusItem(item)

        if (connectionManager.connectedPeers.value.isNotEmpty()) {
            val wire = WireUserStatus(
                statusId = statusId,
                senderId = localId,
                senderName = localName,
                text = cleanText,
                bgColorArgb = bgColorArgb.toInt(),
                createdAt = now,
                expiresAt = expiresAt,
                imageBytes = imageBytes,
            )
            sender.sendUserStatus(null, wire)
        }
        return true
    }

    suspend fun deleteStatus(statusId: String) {
        val remaining = _statuses.value.filterNot { it.statusId == statusId }
        val removed = _statuses.value.firstOrNull { it.statusId == statusId }
        removed?.imagePath?.let { path -> runCatching { File(path).delete() } }
        _statuses.value = remaining
        persistStatusesToDisk(remaining)
    }

    private suspend fun saveIncomingStatus(wire: WireUserStatus) {
        if (wire.expiresAt <= System.currentTimeMillis()) return
        val localId = identityManager.ensureDeviceId()
        if (wire.senderId == localId) return
        val imagePath = wire.imageBytes?.let { bytes ->
            withContext(Dispatchers.IO) {
                statusMediaDir.mkdirs()
                val f = File(statusMediaDir, "${wire.statusId}.jpg")
                f.writeBytes(bytes)
                f.absolutePath
            }
        }
        upsertStatusItem(
            PeerStatusItem(
                statusId = wire.statusId,
                senderId = wire.senderId,
                senderName = wire.senderName,
                text = wire.text,
                bgColorArgb = wire.bgColorArgb.toLong() and 0xFFFFFFFFL,
                createdAt = wire.createdAt,
                expiresAt = wire.expiresAt,
                imagePath = imagePath,
                isOwn = false,
            ),
        )
    }

    private suspend fun upsertStatusItem(item: PeerStatusItem) {
        val now = System.currentTimeMillis()
        val updated = (_statuses.value.filter { it.statusId != item.statusId && it.expiresAt > now } + item)
            .sortedByDescending { it.createdAt }
        _statuses.value = updated
        persistStatusesToDisk(updated)
    }

    private suspend fun syncOwnStatusesToPeer(peerId: String) {
        val now = System.currentTimeMillis()
        val ownActive = _statuses.value.filter { it.isOwn && it.expiresAt > now }
        for (st in ownActive) {
            if (!isPeerConnected(peerId)) break
            val imgBytes = st.imagePath?.let { p ->
                runCatching { File(p).takeIf { it.exists() && it.length() <= 450_000L }?.readBytes() }.getOrNull()
            }
            sender.sendUserStatus(
                peerId,
                WireUserStatus(
                    statusId = st.statusId,
                    senderId = st.senderId,
                    senderName = st.senderName,
                    text = st.text,
                    bgColorArgb = st.bgColorArgb.toInt(),
                    createdAt = st.createdAt,
                    expiresAt = st.expiresAt,
                    imageBytes = imgBytes,
                ),
            )
        }
    }

    private suspend fun loadStatusesFromDisk() {
        val now = System.currentTimeMillis()
        val loaded = withContext(Dispatchers.IO) {
            if (!statusFile.exists()) return@withContext emptyList()
            runCatching {
                val arr = JSONArray(statusFile.readText())
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val exp = obj.optLong("expiresAt", 0L)
                        val imgPath = obj.optString("imagePath", "").takeIf { it.isNotBlank() }
                        if (exp > now) {
                            add(
                                PeerStatusItem(
                                    statusId = obj.getString("statusId"),
                                    senderId = obj.getString("senderId"),
                                    senderName = obj.getString("senderName"),
                                    text = obj.optString("text", ""),
                                    bgColorArgb = obj.optLong("bgColorArgb", 0xFF008069L),
                                    createdAt = obj.optLong("createdAt", now),
                                    expiresAt = exp,
                                    imagePath = imgPath?.takeIf { File(it).exists() },
                                    isOwn = obj.optBoolean("isOwn", false),
                                ),
                            )
                        } else if (imgPath != null) {
                            File(imgPath).delete()
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
        _statuses.value = loaded.sortedByDescending { it.createdAt }
    }

    private suspend fun pruneExpiredStatuses() {
        val now = System.currentTimeMillis()
        val current = _statuses.value
        val active = current.filter { it.expiresAt > now }
        if (active.size != current.size) {
            current.filter { it.expiresAt <= now }.forEach { expired ->
                expired.imagePath?.let { path -> runCatching { File(path).delete() } }
            }
            _statuses.value = active
            persistStatusesToDisk(active)
        }
    }

    private suspend fun persistStatusesToDisk(items: List<PeerStatusItem>) {
        withContext(Dispatchers.IO) {
            runCatching {
                val arr = JSONArray()
                items.forEach { item ->
                    arr.put(
                        JSONObject().apply {
                            put("statusId", item.statusId)
                            put("senderId", item.senderId)
                            put("senderName", item.senderName)
                            put("text", item.text)
                            put("bgColorArgb", item.bgColorArgb)
                            put("createdAt", item.createdAt)
                            put("expiresAt", item.expiresAt)
                            if (item.imagePath != null) put("imagePath", item.imagePath)
                            put("isOwn", item.isOwn)
                        },
                    )
                }
                statusFile.writeText(arr.toString())
            }
        }
    }

    suspend fun deleteMessage(messageId: String) {
        messageRepository.deleteMessage(messageId)
    }

    suspend fun flushPendingMessages(peerDeviceId: String) {
        val pending = messageRepository.getPendingOutgoing(peerDeviceId)
        for (msg in pending) {
            if (!isPeerConnected(peerDeviceId)) break
            if (activeSendJobs.containsKey(msg.id)) continue
            if (sender.sendEntity(msg)) {
                removeDirectCourier(msg.id)
            }
        }
    }

    private suspend fun sendOrQueueDirectMeshEnvelope(
        entity: MessageEntity,
        contentTypeCode: Int,
        plainBytes: ByteArray,
        updateDbStatus: Boolean = true,
    ): Boolean {
        val targetPeerId = entity.receiverId
        val localId = entity.senderId.ifBlank { identityManager.ensureDeviceId() }
        val profile = identityManager.currentProfile()
        val localName = entity.senderDisplayName?.takeIf { it.isNotBlank() }
            ?: profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val localPubB64 = securityManager.getIdentityPublicKeyBase64()
        val expiresSec = entity.expiresAt?.let { ((it - entity.timestamp) / 1_000L).coerceAtLeast(1L) } ?: 0L

        val peerPubB64 = connectionManager.getPeerIdentityPubB64(targetPeerId)
        val peerPubBytes = peerPubB64?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() }
        val aad = "${entity.id}|$localId|$targetPeerId".toByteArray(Charsets.UTF_8)
        val encryptedBytes = if (peerPubBytes != null) {
            securityManager.encryptEndToEndEnvelope(
                peerPublicKeyBytes = peerPubBytes,
                localDeviceId = localId,
                remoteDeviceId = targetPeerId,
                plaintext = plainBytes,
                aad = aad,
            )
        } else {
            null
        }

        val envelope = WireDirectMeshEnvelope(
            messageId = entity.id,
            targetPeerId = targetPeerId,
            originSenderId = localId,
            originSenderName = localName,
            originIdentityPubB64 = localPubB64,
            timestamp = entity.timestamp,
            sequenceNumber = entity.sequenceNumber,
            contentTypeCode = contentTypeCode,
            ttl = Constants.MESH_DEFAULT_TTL + 1,
            hopCount = 0,
            isEncryptedE2E = encryptedBytes != null,
            payloadBytes = encryptedBytes ?: plainBytes,
            expiresInSeconds = expiresSec,
            isViewOnce = entity.isViewOnce,
        )
        enqueueForDirectMeshCourier(envelope, fromPeerId = null)

        val anyConnected = connectionManager.connectedPeers.value.isNotEmpty()
        if (!anyConnected) return false
        val relayed = sender.sendDirectMeshEnvelope(envelope)
        if (relayed && updateDbStatus) {
            messageRepository.updateMessageStatus(entity.id, MessageStatus.SENT)
        }
        return relayed
    }

    private suspend fun flushPendingForMeshRoutes(reachableIds: Set<String>) {
        for (peerId in reachableIds) {
            val pending = messageRepository.getPendingOutgoing(peerId)
            for (msg in pending) {
                if (msg.messageType == MessageContentType.TEXT ||
                    msg.messageType == MessageContentType.POLL ||
                    msg.messageType == MessageContentType.GAME ||
                    msg.messageType == MessageContentType.LOCATION
                ) {
                    val existingCourier = directCourierBuffer[msg.id]
                    if (existingCourier != null) {
                        sender.sendDirectMeshEnvelope(existingCourier.envelope)
                    } else {
                        val contentCode = when (msg.messageType) {
                            MessageContentType.POLL -> MessageWireCodec.DIRECT_CONTENT_POLL
                            MessageContentType.GAME -> MessageWireCodec.DIRECT_CONTENT_GAME
                            MessageContentType.LOCATION -> MessageWireCodec.DIRECT_CONTENT_LOCATION
                            else -> MessageWireCodec.DIRECT_CONTENT_TEXT
                        }
                        val wireStr = when (msg.messageType) {
                            MessageContentType.POLL -> "${PollContentCodec.MESH_POLL_PREFIX}${msg.content}"
                            MessageContentType.GAME -> "${GameContentCodec.MESH_GAME_PREFIX}${msg.content}"
                            MessageContentType.LOCATION -> "${LocationPinCodec.MESH_LOCATION_PREFIX}${msg.content}"
                            else -> msg.content
                        }
                        val exp = msg.expiresAt?.let { ((it - msg.timestamp) / 1_000L).coerceAtLeast(1L) } ?: 0L
                        sendOrQueueDirectMeshEnvelope(
                            entity = msg,
                            contentTypeCode = contentCode,
                            plainBytes = MessageWireCodec.encodeTextMessage(
                                WireTextMessage(
                                    messageId = msg.id,
                                    timestamp = msg.timestamp,
                                    sequenceNumber = msg.sequenceNumber,
                                    content = wireStr,
                                    replyToMessageId = msg.replyToMessageId,
                                    replyPreview = msg.replyPreview,
                                    expiresInSeconds = exp,
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun enqueueForDirectMeshCourier(envelope: WireDirectMeshEnvelope, fromPeerId: String?) {
        val now = System.currentTimeMillis()
        val maxAgeMs = 72L * 3600_000L
        directCourierBuffer.entries.removeIf { now - it.value.storedAtMs > maxAgeMs }
        if (directCourierBuffer.size >= 120) {
            val oldestKey = directCourierBuffer.entries.minByOrNull { it.value.storedAtMs }?.key
            if (oldestKey != null) directCourierBuffer.remove(oldestKey)
        }
        val wasInserted = directCourierBuffer.putIfAbsent(
            envelope.messageId,
            DirectCourierEntry(envelope, fromPeerId, now),
        ) == null
        if (wasInserted) {
            scope.launch { persistCourierQueueToDisk() }
            if (fromPeerId != null && envelope.ttl > 0 &&
                connectionManager.connectedPeers.value.any { it.deviceId != fromPeerId }
            ) {
                scope.launch {
                    sender.sendDirectMeshEnvelope(envelope, excludePeerId = fromPeerId)
                }
            }
        }
    }

    private fun removeDirectCourier(messageId: String) {
        if (directCourierBuffer.remove(messageId) != null) {
            scope.launch { persistCourierQueueToDisk() }
        }
    }

    private suspend fun flushDirectMeshCouriers(connectedPeerId: String) {
        val entries = directCourierBuffer.values.sortedBy { it.envelope.timestamp }
        for (entry in entries) {
            if (!isPeerConnected(connectedPeerId)) break
            val env = entry.envelope
            if (env.ttl <= 0 || entry.receivedFromPeerId == connectedPeerId) continue
            val routeHop = connectionManager.getMeshRoute(env.targetPeerId)?.nextHopPeerId
            val shouldSendHere = env.targetPeerId == connectedPeerId ||
                routeHop == connectedPeerId ||
                (routeHop == null && env.originSenderId != connectedPeerId)
            if (shouldSendHere) {
                val ok = sender.sendDirectMeshEnvelope(env, targetHopPeerId = connectedPeerId)
                if (ok && env.targetPeerId == connectedPeerId) {
                    removeDirectCourier(env.messageId)
                }
            }
        }
    }

    private fun enqueueForMeshRelay(msg: WireGroupMeshMessage, fromPeerId: String?) {
        val now = System.currentTimeMillis()
        val maxAgeMs = 72L * 3600_000L
        meshRelayBuffer.entries.removeIf { now - it.value.storedAtMs > maxAgeMs }
        if (meshRelayBuffer.size >= 80) {
            val oldestKey = meshRelayBuffer.entries.minByOrNull { it.value.storedAtMs }?.key
            if (oldestKey != null) meshRelayBuffer.remove(oldestKey)
        }
        val wasInserted = meshRelayBuffer.putIfAbsent(msg.messageId, RelayEntry(msg, fromPeerId, now)) == null
        if (wasInserted) {
            scope.launch { persistCourierQueueToDisk() }
            if (fromPeerId != null && msg.ttl > 0 &&
                connectionManager.connectedPeers.value.any { it.deviceId != fromPeerId }
            ) {
                scope.launch {
                    sender.relayMeshMessage(msg, excludePeerId = fromPeerId)
                }
            }
        }
    }

    private suspend fun flushMeshRelayToConnectedPeer(connectedPeerId: String) {
        val entries = meshRelayBuffer.values.sortedBy { it.message.timestamp }
        for (entry in entries) {
            if (!isPeerConnected(connectedPeerId)) break
            if (entry.receivedFromPeerId != connectedPeerId && entry.message.ttl > 0) {
                sender.relayMeshMessage(entry.message, targetPeerId = connectedPeerId)
            }
        }
    }

    private suspend fun loadCourierQueueFromDisk() {
        val now = System.currentTimeMillis()
        val maxAgeMs = 72L * 3600_000L
        withContext(Dispatchers.IO) {
            if (!courierQueueFile.exists()) return@withContext
            runCatching {
                val root = JSONObject(courierQueueFile.readText())
                val groupArr = root.optJSONArray("group") ?: JSONArray()
                for (i in 0 until groupArr.length()) {
                    val o = groupArr.getJSONObject(i)
                    val storedAt = o.optLong("storedAtMs", now)
                    if (now - storedAt > maxAgeMs) continue
                    val rawBytes = Base64.decode(o.getString("wireB64"), Base64.DEFAULT)
                    val msg = MessageWireCodec.decodeGroupMeshMessage(rawBytes) ?: continue
                    val from = o.optString("from", "").takeIf { it.isNotBlank() }
                    meshRelayBuffer[msg.messageId] = RelayEntry(msg, from, storedAt)
                }
                val directArr = root.optJSONArray("direct") ?: JSONArray()
                for (i in 0 until directArr.length()) {
                    val o = directArr.getJSONObject(i)
                    val storedAt = o.optLong("storedAtMs", now)
                    if (now - storedAt > maxAgeMs) continue
                    val rawBytes = Base64.decode(o.getString("wireB64"), Base64.DEFAULT)
                    val env = MessageWireCodec.decodeDirectMeshEnvelope(rawBytes) ?: continue
                    val from = o.optString("from", "").takeIf { it.isNotBlank() }
                    directCourierBuffer[env.messageId] = DirectCourierEntry(env, from, storedAt)
                }
            }.onFailure {
                Logger.w("MessageManager", "Failed loading persisted courier queue", it)
            }
        }
    }

    private suspend fun persistCourierQueueToDisk() {
        withContext(Dispatchers.IO) {
            runCatching {
                val root = JSONObject()
                val groupArr = JSONArray()
                meshRelayBuffer.values.sortedBy { it.storedAtMs }.takeLast(80).forEach { entry ->
                    val bytes = MessageWireCodec.encodeGroupMeshMessage(entry.message)
                    groupArr.put(
                        JSONObject().apply {
                            put("wireB64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                            put("from", entry.receivedFromPeerId.orEmpty())
                            put("storedAtMs", entry.storedAtMs)
                        },
                    )
                }
                val directArr = JSONArray()
                directCourierBuffer.values.sortedBy { it.storedAtMs }.takeLast(120).forEach { entry ->
                    val bytes = MessageWireCodec.encodeDirectMeshEnvelope(entry.envelope)
                    directArr.put(
                        JSONObject().apply {
                            put("wireB64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                            put("from", entry.receivedFromPeerId.orEmpty())
                            put("storedAtMs", entry.storedAtMs)
                        },
                    )
                }
                root.put("group", groupArr)
                root.put("direct", directArr)
                courierQueueFile.writeText(root.toString())
            }
        }
    }

    suspend fun markConversationAsRead(peerDeviceId: String) {
        val unread = messageRepository.getUnreadIncoming(peerDeviceId)
        if (unread.isEmpty()) return
        messageRepository.markConversationReadLocally(peerDeviceId)
        val prefs = userPreferencesRepository.userProfile.first()
        if (!peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX) &&
            prefs.readReceiptsEnabled &&
            isPeerConnected(peerDeviceId)
        ) {
            sender.sendReadReceipt(peerDeviceId, unread.map { it.id })
        }
    }

    suspend fun deleteConversation(peerDeviceId: String) {
        messageRepository.deleteConversation(peerDeviceId)
    }
}
