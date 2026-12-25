package com.example.messaging

import android.content.Context
import com.example.core.ConnectionManager
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.MessageRepository
import com.example.util.ChatFileUtils
import com.example.util.ConnectionDiagnostics
import com.example.util.Constants
import com.example.util.DiagnosticEvent
import com.example.util.ImageCompressionUtils
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class TransferStats(
    val messageId: String,
    val conversationId: String,
    val fileName: String,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val isWifiTurbo: Boolean,
    val isOutgoing: Boolean,
    val startedAtMs: Long,
    val isPaused: Boolean = false,
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val etaSeconds: Long
        get() = if (!isPaused && speedBytesPerSec > 0L && bytesTransferred < totalBytes) {
            ((totalBytes - bytesTransferred) / speedBytesPerSec).coerceAtLeast(1L)
        } else {
            0L
        }
}

data class WatchVideoReceivedEvent(
    val senderDeviceId: String,
    val sessionId: String,
    val fileName: String,
    val tempFile: File,
)

data class IncomingFastShareCompleted(
    val transferId: String,
    val senderDeviceId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256Hex: String,
    val sha256Verified: Boolean,
    val localPath: String,
    val avgSpeedBytesPerSec: Long,
    val transportLabel: String,
    val completedAt: Long,
)

data class IncomingTransferRequest(
    val transferId: String,
    val senderDeviceId: String,
    val senderName: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val contentKind: Int,
)

sealed class FastShareSendOutcome {
    data class Success(
        val sha256Hex: String,
        val avgSpeedBytesPerSec: Long,
        val resumedFromBytes: Long,
    ) : FastShareSendOutcome()

    data class Failure(
        val reason: String,
        val cancelledByUser: Boolean = false,
        val recoverable: Boolean = true,
    ) : FastShareSendOutcome()
}

/**
 * SHAREit-style encrypted direct TCP streaming engine for 1-to-1 media & large files.
 *
 * - Runs a dedicated server on [Constants.FAST_SHARE_TCP_PORT] using 512 KB AES-256-GCM blocks.
 * - Supports Protocol v2: end-to-end SHA-256 verification and byte-offset resume (`resumeBlock`)
 *   preserving `.part` files on pause or connection drop.
 * - Streams straight between FileInputStream/FileOutputStream so multi-GB files use <2 MB RAM.
 */
class FastShareManager(
    private val context: Context,
    private val connectionManager: ConnectionManager,
    private val messageRepository: MessageRepository,
    private val scope: CoroutineScope,
    private val localDeviceIdProvider: suspend () -> String,
    private val onIncomingFileCompleted: suspend (MessageEntity) -> Unit,
    private val tcpPort: Int = Constants.FAST_SHARE_TCP_PORT,
    private val requireReceiverApproval: Boolean = true,
    private val encryptFastShareFn: (peerDeviceId: String, aad: ByteArray, plain: ByteArray, length: Int) -> ByteArray? = { peerId, aad, plain, len ->
        connectionManager.encryptForPeerFastShare(peerId, aad, plain, len)
    },
    private val decryptFastShareFn: (peerDeviceId: String, aad: ByteArray, ivAndCiphertext: ByteArray) -> ByteArray? = { peerId, aad, ivAndCiphertext ->
        connectionManager.decryptFromPeerFastShare(peerId, aad, ivAndCiphertext)
    },
    private val bindSocketFn: (Socket) -> Unit = { socket ->
        connectionManager.bindFastShareSocket(socket)
    },
) {
    private val _transferStats = MutableStateFlow<Map<String, TransferStats>>(emptyMap())
    val transferStats: StateFlow<Map<String, TransferStats>> = _transferStats.asStateFlow()

    private val _watchVideoEvents = MutableSharedFlow<WatchVideoReceivedEvent>(extraBufferCapacity = 8)
    val watchVideoEvents: SharedFlow<WatchVideoReceivedEvent> = _watchVideoEvents.asSharedFlow()

    private val _incomingTransferEvents = MutableSharedFlow<IncomingFastShareCompleted>(extraBufferCapacity = 24)
    val incomingTransferEvents: SharedFlow<IncomingFastShareCompleted> = _incomingTransferEvents.asSharedFlow()

    private val _incomingTransferRequest = MutableStateFlow<IncomingTransferRequest?>(null)
    val incomingTransferRequest: StateFlow<IncomingTransferRequest?> = _incomingTransferRequest.asStateFlow()

    private val _waitingApprovalTransferIds = MutableStateFlow<Set<String>>(emptySet())
    val waitingApprovalTransferIds: StateFlow<Set<String>> = _waitingApprovalTransferIds.asStateFlow()

    private val pendingApprovalDecisions = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val recentApprovedSenders = ConcurrentHashMap<String, Long>()
    private val pausedTransfers = ConcurrentHashMap.newKeySet<String>()
    private val cancelledTransfers = ConcurrentHashMap.newKeySet<String>()

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var listeningPort: Int = tcpPort
        private set

    fun pauseTransfer(messageId: String) {
        pausedTransfers.add(messageId)
        _transferStats.update { map ->
            val current = map[messageId] ?: return@update map
            map + (messageId to current.copy(isPaused = true, speedBytesPerSec = 0L))
        }
    }

    fun resumeTransfer(messageId: String) {
        pausedTransfers.remove(messageId)
        _transferStats.update { map ->
            val current = map[messageId] ?: return@update map
            map + (messageId to current.copy(isPaused = false))
        }
    }

    fun cancelTransfer(messageId: String) {
        pausedTransfers.remove(messageId)
        cancelledTransfers.add(messageId)
        pendingApprovalDecisions.remove(messageId)?.complete(false)
        if (_incomingTransferRequest.value?.transferId == messageId) {
            _incomingTransferRequest.value = null
        }
        _waitingApprovalTransferIds.update { it - messageId }
        _transferStats.update { it - messageId }
        ChatFileUtils.deleteFastSharePartAndMeta(context, messageId)
    }

    fun respondToIncomingTransfer(transferId: String, accept: Boolean) {
        val deferred = pendingApprovalDecisions.remove(transferId)
        if (_incomingTransferRequest.value?.transferId == transferId) {
            _incomingTransferRequest.value = null
        }
        deferred?.complete(accept)
    }

    fun clearControlFlags(messageId: String) {
        pausedTransfers.remove(messageId)
        cancelledTransfers.remove(messageId)
        _waitingApprovalTransferIds.update { it - messageId }
    }

    fun isPaused(messageId: String): Boolean = messageId in pausedTransfers

    fun isCancelled(messageId: String): Boolean = messageId in cancelledTransfers

    fun start() {
        if (!running.compareAndSet(false, true)) return
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val srv = ServerSocket().apply {
                    reuseAddress = true
                    receiveBufferSize = 2_097_152
                    bind(InetSocketAddress(tcpPort))
                }
                serverSocket = srv
                listeningPort = srv.localPort
                Logger.i("FastShare", "Turbo TCP server listening on port $listeningPort")
                while (isActive && running.get()) {
                    val client = try {
                        srv.accept()
                    } catch (e: Exception) {
                        if (!running.get()) break
                        continue
                    }
                    launch(Dispatchers.IO) {
                        handleIncomingClient(client)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("FastShare", "FastShare TCP server failed to start on port $tcpPort", t)
            }
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun reportExternalProgress(
        messageId: String,
        conversationId: String,
        fileName: String,
        bytesTransferred: Long,
        totalBytes: Long,
        startedAtMs: Long,
        isWifiTurbo: Boolean,
        isOutgoing: Boolean,
        sessionDeltaBytes: Long = bytesTransferred,
    ) {
        if (isCancelled(messageId)) return
        val paused = isPaused(messageId)
        val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(100L)
        val speed = if (paused) 0L else (sessionDeltaBytes.coerceAtLeast(0L) * 1_000L) / elapsedMs
        _transferStats.update { map ->
            map + (
                messageId to TransferStats(
                    messageId = messageId,
                    conversationId = conversationId,
                    fileName = fileName,
                    bytesTransferred = bytesTransferred.coerceAtMost(totalBytes.coerceAtLeast(1L)),
                    totalBytes = totalBytes,
                    speedBytesPerSec = speed,
                    isWifiTurbo = isWifiTurbo,
                    isOutgoing = isOutgoing,
                    startedAtMs = startedAtMs,
                    isPaused = paused,
                )
            )
        }
    }

    fun clearTransfer(messageId: String) {
        _transferStats.update { it - messageId }
    }

    /**
     * Backward-compatible boolean helper used by [MessageSender] & [WatchTogetherManager].
     */
    suspend fun sendFileOverWifiTurbo(
        entity: MessageEntity,
        file: File,
        explicitTarget: Pair<String, Int>? = null,
        precomputedSha256: String = "",
    ): Boolean {
        val result = sendFileWithOutcome(
            entity = entity,
            file = file,
            explicitTarget = explicitTarget,
            precomputedSha256 = precomputedSha256,
        )
        return result is FastShareSendOutcome.Success
    }

    /**
     * Sends with automatic recovery attempts on transient TCP connection drops,
     * negotiating `resumeBlock` with the receiver so previously transmitted blocks are skipped.
     */
    suspend fun sendFileWithRecovery(
        entity: MessageEntity,
        file: File,
        explicitTarget: Pair<String, Int>? = null,
        precomputedSha256: String = "",
        maxRetries: Int = 3,
        onRecovering: (attempt: Int, maxAttempts: Int) -> Unit = { _, _ -> },
        onRecoverTarget: suspend (peerId: String) -> Pair<String, Int>? = { peerId ->
            connectionManager.recoverFastShareTarget(peerId)
        },
    ): FastShareSendOutcome {
        val sha256 = precomputedSha256.ifBlank {
            withContext(Dispatchers.IO) { ChatFileUtils.computeSha256Hex(file) }
        }
        var currentTarget = explicitTarget
        var attempt = 0
        while (true) {
            if (isCancelled(entity.id)) {
                return FastShareSendOutcome.Failure("Cancelled by user", cancelledByUser = true, recoverable = false)
            }
            while (isPaused(entity.id) && !isCancelled(entity.id)) {
                delay(200L)
            }
            if (isCancelled(entity.id)) {
                return FastShareSendOutcome.Failure("Cancelled by user", cancelledByUser = true, recoverable = false)
            }

            val outcome = sendFileWithOutcome(
                entity = entity,
                file = file,
                explicitTarget = currentTarget,
                precomputedSha256 = sha256,
            )
            if (outcome is FastShareSendOutcome.Success) {
                return outcome
            }
            val failure = outcome as FastShareSendOutcome.Failure
            if (failure.cancelledByUser || !failure.recoverable || attempt >= maxRetries) {
                return failure
            }
            attempt++
            onRecovering(attempt, maxRetries)
            val waitMs = attempt * 1_500L
            var waited = 0L
            while (waited < waitMs) {
                if (isCancelled(entity.id)) {
                    return FastShareSendOutcome.Failure("Cancelled by user", cancelledByUser = true, recoverable = false)
                }
                delay(250L)
                waited += 250L
            }
            if (explicitTarget == null) {
                currentTarget = onRecoverTarget(entity.receiverId) ?: currentTarget
            }
        }
    }

    suspend fun sendFileWithOutcome(
        entity: MessageEntity,
        file: File,
        explicitTarget: Pair<String, Int>? = null,
        precomputedSha256: String = "",
    ): FastShareSendOutcome = withContext(Dispatchers.IO) {
        val target = explicitTarget ?: connectionManager.getPeerFastShareTarget(entity.receiverId)
            ?: return@withContext FastShareSendOutcome.Failure("No direct Wi-Fi endpoint for peer", recoverable = true)
        val totalBytes = file.length()
        if (totalBytes <= 0L) {
            return@withContext FastShareSendOutcome.Failure("File is empty or unreadable", recoverable = false)
        }

        val sha256Hex = precomputedSha256.ifBlank { ChatFileUtils.computeSha256Hex(file) }
        val localId = entity.senderId.ifBlank { localDeviceIdProvider() }
        val fileName = entity.attachmentName ?: file.name
        val contentKind = when {
            entity.content.startsWith("WATCH_TOGETHER_VIDEO|") -> KIND_WATCH_VIDEO
            entity.messageType == MessageContentType.IMAGE -> KIND_IMAGE
            entity.messageType == MessageContentType.VIDEO -> KIND_VIDEO
            entity.messageType == MessageContentType.VOICE_NOTE -> KIND_VOICE
            else -> KIND_FILE
        }
        val expiresSec = entity.expiresAt?.let { ((it - entity.timestamp) / 1_000L).coerceAtLeast(1L) } ?: 0L
        val rawHeader = encodeHeaderV2(
            TransferHeader(
                messageId = entity.id,
                contentKind = contentKind,
                timestamp = entity.timestamp,
                sequenceNumber = entity.sequenceNumber,
                totalBytes = totalBytes,
                durationMs = entity.mediaDurationMs,
                expiresInSeconds = expiresSec,
                fileName = fileName,
                mimeType = entity.attachmentMimeType.orEmpty(),
                caption = entity.content,
                sha256Hex = sha256Hex,
            ),
        )
        val encHeader = encryptFastShareFn(
            entity.receiverId,
            "HEADER|$localId".toByteArray(Charsets.UTF_8),
            rawHeader,
            rawHeader.size,
        ) ?: return@withContext FastShareSendOutcome.Failure("Encryption session unavailable", recoverable = true)

        val socket = Socket()
        var startedAtMs = System.currentTimeMillis()
        try {
            socket.tcpNoDelay = true
            socket.sendBufferSize = 2_097_152
            socket.receiveBufferSize = 2_097_152
            socket.soTimeout = 90_000
            bindSocketFn(socket)
            socket.connect(InetSocketAddress(target.first, target.second), 6_000)

            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 1_048_576))
            val input = DataInputStream(socket.getInputStream())

            // Handshake (Protocol v2)
            output.write(MAGIC_BYTES)
            output.writeByte(PROTOCOL_VERSION_V2)
            val idBytes = localId.toByteArray(Charsets.UTF_8)
            output.writeInt(idBytes.size)
            output.write(idBytes)
            output.writeInt(encHeader.size)
            output.write(encHeader)
            output.flush()

            var headerAck: Int
            while (true) {
                headerAck = input.readByte().toInt()
                if (headerAck == ACK_WAITING_APPROVAL) {
                    _waitingApprovalTransferIds.update { it + entity.id }
                    continue
                }
                break
            }
            _waitingApprovalTransferIds.update { it - entity.id }
            if (headerAck == ACK_REJECTED) {
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.FILE_TRANSFER_REJECTED,
                    localDeviceId = localId,
                    remoteDeviceId = entity.receiverId,
                    sessionId = entity.id,
                    transport = "FAST_SHARE_TCP",
                    detail = "Receiver declined transfer for $fileName",
                )
                return@withContext FastShareSendOutcome.Failure(
                    reason = "Receiver declined the file transfer.",
                    cancelledByUser = false,
                    recoverable = false,
                )
            }
            if (headerAck != ACK_READY) {
                return@withContext FastShareSendOutcome.Failure("Peer declined or incompatible header", recoverable = false)
            }
            val resumeBlock = input.readLong().coerceAtLeast(0L)
            val resumeOffsetBytes = (resumeBlock * Constants.FAST_SHARE_CHUNK_BYTES).coerceAtMost(totalBytes)
            startedAtMs = System.currentTimeMillis()

            reportExternalProgress(
                messageId = entity.id,
                conversationId = entity.conversationId,
                fileName = fileName,
                bytesTransferred = resumeOffsetBytes,
                totalBytes = totalBytes,
                startedAtMs = startedAtMs,
                isWifiTurbo = true,
                isOutgoing = true,
                sessionDeltaBytes = 0L,
            )

            val buffer = ByteArray(Constants.FAST_SHARE_CHUNK_BYTES)
            var blockIndex = resumeBlock
            var sentBytes = resumeOffsetBytes
            var sessionBytesSent = 0L
            var lastUiUpdateMs = 0L

            FileInputStream(file).use { fis ->
                if (resumeOffsetBytes > 0L) {
                    fis.channel.position(resumeOffsetBytes)
                    Logger.i("FastShare", "Resuming ${entity.id} from block $resumeBlock ($resumeOffsetBytes/$totalBytes bytes)")
                    ConnectionDiagnostics.record(
                        event = DiagnosticEvent.FILE_TRANSFER_RESUMED,
                        localDeviceId = localId,
                        remoteDeviceId = entity.receiverId,
                        sessionId = entity.id,
                        transport = "FAST_SHARE_TCP",
                        detail = "Sender resumed from block $resumeBlock ($resumeOffsetBytes/$totalBytes bytes)",
                    )
                }
                while (true) {
                    var lastKeepAliveMs = System.currentTimeMillis()
                    while (isPaused(entity.id) && !isCancelled(entity.id)) {
                        val now = System.currentTimeMillis()
                        if (now - lastKeepAliveMs >= 4_000L) {
                            output.writeLong(BLOCK_KEEPALIVE)
                            output.writeInt(0)
                            output.flush()
                            lastKeepAliveMs = now
                        }
                        delay(150L)
                    }
                    if (isCancelled(entity.id)) {
                        runCatching {
                            output.writeLong(BLOCK_CANCEL)
                            output.writeInt(0)
                            output.flush()
                        }
                        return@withContext FastShareSendOutcome.Failure("Cancelled by user", cancelledByUser = true, recoverable = false)
                    }

                    val read = fis.read(buffer)
                    if (read <= 0) break
                    val aad = "${entity.id}|$blockIndex".toByteArray(Charsets.UTF_8)
                    val encBlock = encryptFastShareFn(
                        entity.receiverId,
                        aad,
                        buffer,
                        read,
                    ) ?: return@withContext FastShareSendOutcome.Failure("Block encryption failed", recoverable = true)

                    output.writeLong(blockIndex)
                    output.writeInt(encBlock.size)
                    output.write(encBlock)

                    sentBytes += read
                    sessionBytesSent += read
                    blockIndex++

                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdateMs >= 140L || sentBytes >= totalBytes) {
                        lastUiUpdateMs = now
                        reportExternalProgress(
                            messageId = entity.id,
                            conversationId = entity.conversationId,
                            fileName = fileName,
                            bytesTransferred = sentBytes,
                            totalBytes = totalBytes,
                            startedAtMs = startedAtMs,
                            isWifiTurbo = true,
                            isOutgoing = true,
                            sessionDeltaBytes = sessionBytesSent,
                        )
                    }
                }
            }

            if (isCancelled(entity.id)) {
                runCatching {
                    output.writeLong(BLOCK_CANCEL)
                    output.writeInt(0)
                    output.flush()
                }
                return@withContext FastShareSendOutcome.Failure("Cancelled by user", cancelledByUser = true, recoverable = false)
            }

            // End-of-stream marker
            output.writeLong(BLOCK_EOS)
            output.writeInt(0)
            output.flush()

            val commitAck = input.readByte().toInt()
            when (commitAck) {
                ACK_COMMITTED -> {
                    val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(100L)
                    val avgSpeed = (sessionBytesSent.coerceAtLeast(1L) * 1_000L) / elapsedMs
                    FastShareSendOutcome.Success(
                        sha256Hex = sha256Hex,
                        avgSpeedBytesPerSec = avgSpeed,
                        resumedFromBytes = resumeOffsetBytes,
                    )
                }
                ACK_HASH_MISMATCH -> {
                    FastShareSendOutcome.Failure("SHA-256 verification failed on receiver", recoverable = true)
                }
                else -> {
                    FastShareSendOutcome.Failure("Receiver did not commit file", recoverable = true)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("FastShare", "Turbo TCP send interrupted for ${entity.id}", e)
            if (e is java.net.SocketTimeoutException) {
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.SOCKET_TIMEOUT,
                    localDeviceId = localId,
                    remoteDeviceId = entity.receiverId,
                    sessionId = entity.id,
                    transport = "FAST_SHARE_TCP",
                    detail = e.message ?: "FastShare sender socket timeout",
                    isWarning = true,
                )
            }
            FastShareSendOutcome.Failure(e.message ?: "Connection interrupted", recoverable = true)
        } finally {
            _waitingApprovalTransferIds.update { it - entity.id }
            clearTransfer(entity.id)
            runCatching { socket.close() }
        }
    }

    private suspend fun handleIncomingClient(socket: Socket) {
        var transferId: String? = null
        var shouldDeletePart = false
        try {
            socket.tcpNoDelay = true
            socket.receiveBufferSize = 2_097_152
            socket.sendBufferSize = 2_097_152
            socket.soTimeout = 90_000

            val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 1_048_576))
            val output = DataOutputStream(socket.getOutputStream())

            val magic = ByteArray(4)
            input.readFully(magic)
            if (!magic.contentEquals(MAGIC_BYTES)) return
            val ver = input.readByte().toInt()
            if (ver != PROTOCOL_VERSION && ver != PROTOCOL_VERSION_V2) return

            val senderIdLen = input.readInt()
            if (senderIdLen !in 1..128) return
            val senderDeviceId = ByteArray(senderIdLen).also { input.readFully(it) }.toString(Charsets.UTF_8)

            val encHeaderLen = input.readInt()
            if (encHeaderLen !in 16..32_768) return
            val encHeader = ByteArray(encHeaderLen).also { input.readFully(it) }

            val plainHeader = decryptFastShareFn(
                senderDeviceId,
                "HEADER|$senderDeviceId".toByteArray(Charsets.UTF_8),
                encHeader,
            ) ?: return

            val header = if (ver == PROTOCOL_VERSION_V2) decodeHeaderV2(plainHeader) else decodeHeaderV1(plainHeader)
            if (header == null || header.totalBytes <= 0L || header.totalBytes > Constants.MAX_CHAT_FILE_BYTES_LONG) {
                return
            }

            transferId = header.messageId
            val batchApprovedUntil = recentApprovedSenders[senderDeviceId] ?: 0L
            val isSameBatchPreApproved = System.currentTimeMillis() <= batchApprovedUntil
            if (requireReceiverApproval && header.contentKind != KIND_WATCH_VIDEO && !isSameBatchPreApproved) {
                val senderName = connectionManager.connectedPeers.value
                    .firstOrNull { it.deviceId == senderDeviceId }
                    ?.displayName
                    ?.ifBlank { "Nearby Friend" }
                    ?: "Nearby Friend"
                output.writeByte(ACK_WAITING_APPROVAL)
                output.flush()
                val decisionDeferred = CompletableDeferred<Boolean>()
                pendingApprovalDecisions[header.messageId] = decisionDeferred
                _incomingTransferRequest.value = IncomingTransferRequest(
                    transferId = header.messageId,
                    senderDeviceId = senderDeviceId,
                    senderName = senderName,
                    fileName = header.fileName.ifBlank { "Shared File" },
                    mimeType = header.mimeType.ifBlank { "application/octet-stream" },
                    sizeBytes = header.totalBytes,
                    contentKind = header.contentKind,
                )
                val accepted = try {
                    withTimeoutOrNull(60_000L) { decisionDeferred.await() } ?: false
                } finally {
                    pendingApprovalDecisions.remove(header.messageId)
                    if (_incomingTransferRequest.value?.transferId == header.messageId) {
                        _incomingTransferRequest.value = null
                    }
                }
                if (accepted) {
                    recentApprovedSenders[senderDeviceId] = System.currentTimeMillis() + 120_000L
                }
                if (!accepted) {
                    recentApprovedSenders.remove(senderDeviceId)
                    shouldDeletePart = true
                    ChatFileUtils.deleteFastSharePartAndMeta(context, header.messageId)
                    ConnectionDiagnostics.record(
                        event = DiagnosticEvent.FILE_TRANSFER_REJECTED,
                        remoteDeviceId = senderDeviceId,
                        sessionId = header.messageId,
                        transport = "FAST_SHARE_TCP",
                        detail = "Receiver rejected incoming transfer: ${header.fileName}",
                    )
                    runCatching {
                        output.writeByte(ACK_REJECTED)
                        output.flush()
                    }
                    return
                }
            } else if (isSameBatchPreApproved) {
                recentApprovedSenders[senderDeviceId] = System.currentTimeMillis() + 120_000L
            }

            val tempPartFile = ChatFileUtils.prepareFastSharePartFile(context, header.messageId)

            var resumeBlock = 0L
            var resumeBytes = 0L
            if (ver == PROTOCOL_VERSION_V2) {
                val meta = ChatFileUtils.readFastSharePartMeta(context, header.messageId)
                val metaMatches = meta != null &&
                    meta.totalBytes == header.totalBytes &&
                    meta.chunkBytes == Constants.FAST_SHARE_CHUNK_BYTES &&
                    (header.sha256Hex.isBlank() || meta.sha256Hex.equals(header.sha256Hex, ignoreCase = true))

                if (metaMatches && tempPartFile.exists() && tempPartFile.length() > 0L) {
                    resumeBlock = (tempPartFile.length() / Constants.FAST_SHARE_CHUNK_BYTES).coerceAtLeast(0L)
                    resumeBytes = (resumeBlock * Constants.FAST_SHARE_CHUNK_BYTES).coerceAtMost(header.totalBytes)
                    if (tempPartFile.length() != resumeBytes) {
                        RandomAccessFile(tempPartFile, "rw").use { raf ->
                            raf.setLength(resumeBytes)
                        }
                    }
                    Logger.i("FastShare", "Resuming incoming ${header.messageId} from block $resumeBlock ($resumeBytes/${header.totalBytes})")
                    ConnectionDiagnostics.record(
                        event = DiagnosticEvent.FILE_TRANSFER_RESUMED,
                        remoteDeviceId = senderDeviceId,
                        sessionId = header.messageId,
                        transport = "FAST_SHARE_TCP",
                        detail = "Receiver resumed incoming at block $resumeBlock ($resumeBytes/${header.totalBytes} bytes)",
                    )
                } else {
                    if (tempPartFile.exists()) tempPartFile.delete()
                    ChatFileUtils.writeFastSharePartMeta(
                        context = context,
                        transferId = header.messageId,
                        totalBytes = header.totalBytes,
                        sha256Hex = header.sha256Hex,
                        chunkBytes = Constants.FAST_SHARE_CHUNK_BYTES,
                    )
                }
            } else {
                if (tempPartFile.exists()) tempPartFile.delete()
                shouldDeletePart = true
            }

            output.writeByte(ACK_READY)
            if (ver == PROTOCOL_VERSION_V2) {
                output.writeLong(resumeBlock)
            }
            output.flush()

            val startedAtMs = System.currentTimeMillis()
            var receivedBytes = resumeBytes
            var sessionBytesReceived = 0L
            var expectedBlock = resumeBlock
            var lastUiUpdateMs = 0L

            BufferedOutputStream(FileOutputStream(tempPartFile, resumeBytes > 0L), 1_048_576).use { bos ->
                while (true) {
                    if (isCancelled(header.messageId)) {
                        shouldDeletePart = true
                        return
                    }
                    val blockIndex = input.readLong()
                    val encLen = input.readInt()
                    if (blockIndex == BLOCK_EOS && encLen == 0) break
                    if (blockIndex == BLOCK_KEEPALIVE && encLen == 0) continue
                    if (blockIndex == BLOCK_CANCEL && encLen == 0) {
                        shouldDeletePart = true
                        return
                    }
                    if (encLen !in 13..(Constants.FAST_SHARE_CHUNK_BYTES + 256)) return
                    if (blockIndex != expectedBlock) {
                        Logger.w("FastShare", "Unexpected block $blockIndex (expected $expectedBlock) for ${header.messageId}")
                        return
                    }

                    val encBlock = ByteArray(encLen).also { input.readFully(it) }
                    val aad = "${header.messageId}|$blockIndex".toByteArray(Charsets.UTF_8)
                    val plainBlock = decryptFastShareFn(
                        senderDeviceId,
                        aad,
                        encBlock,
                    ) ?: return

                    bos.write(plainBlock)
                    receivedBytes += plainBlock.size
                    sessionBytesReceived += plainBlock.size
                    expectedBlock++
                    if (receivedBytes > header.totalBytes) {
                        shouldDeletePart = true
                        return
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdateMs >= 140L || receivedBytes >= header.totalBytes) {
                        lastUiUpdateMs = now
                        reportExternalProgress(
                            messageId = header.messageId,
                            conversationId = senderDeviceId,
                            fileName = header.fileName.ifBlank { "Shared Media" },
                            bytesTransferred = receivedBytes,
                            totalBytes = header.totalBytes,
                            startedAtMs = startedAtMs,
                            isWifiTurbo = true,
                            isOutgoing = false,
                            sessionDeltaBytes = sessionBytesReceived,
                        )
                    }
                }
                bos.flush()
            }

            if (receivedBytes != header.totalBytes) return

            // End-to-end SHA-256 verification for v2 transfers
            var shaVerified = false
            val computedSha = ChatFileUtils.computeSha256Hex(tempPartFile)
            if (ver == PROTOCOL_VERSION_V2 && header.sha256Hex.isNotBlank()) {
                if (!computedSha.equals(header.sha256Hex, ignoreCase = true)) {
                    Logger.w("FastShare", "SHA-256 mismatch on ${header.messageId}: expected=${header.sha256Hex}, actual=$computedSha")
                    runCatching {
                        output.writeByte(ACK_HASH_MISMATCH)
                        output.flush()
                    }
                    shouldDeletePart = true
                    return
                }
                shaVerified = true
            }

            val targetFile = when (header.contentKind) {
                KIND_IMAGE -> ImageCompressionUtils.prepareReceivedImageTargetFile(
                    context = context,
                    messageId = header.messageId,
                    fileName = header.fileName,
                )
                KIND_VOICE -> {
                    val dir = File(context.filesDir, "chat_media").apply { mkdirs() }
                    ChatFileUtils.resolveUniqueTargetFile(dir, "${header.messageId}.m4a")
                }
                KIND_WATCH_VIDEO -> {
                    val watchDir = File(context.cacheDir, "watch_together").apply { mkdirs() }
                    File(watchDir, "${header.messageId}_peer.mp4")
                }
                else -> ChatFileUtils.prepareMediaTargetFile(
                    context = context,
                    messageId = header.messageId,
                    fileName = header.fileName.ifBlank { "file.bin" },
                )
            }

            val savedPath = ChatFileUtils.finalizePartFile(tempPartFile, targetFile) ?: return
            shouldDeletePart = true // .meta cleanup

            if (header.contentKind == KIND_WATCH_VIDEO) {
                _watchVideoEvents.tryEmit(
                    WatchVideoReceivedEvent(
                        senderDeviceId = senderDeviceId,
                        sessionId = header.messageId,
                        fileName = header.fileName.ifBlank { "Watch Together.mp4" },
                        tempFile = File(savedPath),
                    ),
                )
                output.writeByte(ACK_COMMITTED)
                output.flush()
                return
            }

            val contentType = when (header.contentKind) {
                KIND_IMAGE -> MessageContentType.IMAGE
                KIND_VOICE -> MessageContentType.VOICE_NOTE
                KIND_VIDEO -> MessageContentType.VIDEO
                else -> if (header.mimeType.startsWith("video/", true)) MessageContentType.VIDEO else MessageContentType.FILE
            }
            val finalName = header.fileName.ifBlank { File(savedPath).name }
            val displayText = when (contentType) {
                MessageContentType.IMAGE -> header.caption.ifBlank { "📷 Photo" }
                MessageContentType.VOICE_NOTE -> "🎤 Voice message"
                MessageContentType.VIDEO -> "🎬 $finalName"
                else -> "📎 $finalName"
            }
            val expiresAt = header.expiresInSeconds
                .takeIf { it > 0L }
                ?.let { System.currentTimeMillis() + it * 1_000L }

            val entity = MessageEntity(
                id = header.messageId,
                conversationId = senderDeviceId,
                senderId = senderDeviceId,
                receiverId = localDeviceIdProvider(),
                content = displayText,
                timestamp = header.timestamp,
                status = MessageStatus.DELIVERED,
                sequenceNumber = header.sequenceNumber,
                isOutgoing = false,
                isReadLocally = false,
                messageType = contentType,
                mediaPath = savedPath,
                attachmentName = if (contentType == MessageContentType.FILE || contentType == MessageContentType.VIDEO) finalName else null,
                attachmentSizeBytes = header.totalBytes,
                attachmentMimeType = header.mimeType.ifBlank { null },
                mediaDurationMs = header.durationMs,
                expiresAt = expiresAt,
            )

            messageRepository.insertIfAbsent(entity)
            onIncomingFileCompleted(entity)

            val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(100L)
            val avgSpeed = (sessionBytesReceived.coerceAtLeast(1L) * 1_000L) / elapsedMs
            val transportLabel = when (connectionManager.transportMediumForPeer(senderDeviceId)) {
                com.example.bluetooth.TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
                com.example.bluetooth.TransportMedium.WIFI_HOTSPOT -> "Hotspot / Wi-Fi"
                else -> "Wi-Fi Turbo"
            }
            _incomingTransferEvents.tryEmit(
                IncomingFastShareCompleted(
                    transferId = header.messageId,
                    senderDeviceId = senderDeviceId,
                    fileName = finalName,
                    mimeType = header.mimeType.ifBlank { "application/octet-stream" },
                    sizeBytes = header.totalBytes,
                    sha256Hex = header.sha256Hex.ifBlank { computedSha },
                    sha256Verified = shaVerified || (header.sha256Hex.isBlank() && computedSha.isNotBlank()),
                    localPath = savedPath,
                    avgSpeedBytesPerSec = avgSpeed,
                    transportLabel = transportLabel,
                    completedAt = System.currentTimeMillis(),
                ),
            )

            output.writeByte(ACK_COMMITTED)
            output.flush()
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Logger.w("FastShare", "Failed handling incoming Turbo transfer", e)
            if (e is java.net.SocketTimeoutException) {
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.SOCKET_TIMEOUT,
                    sessionId = transferId.orEmpty(),
                    transport = "FAST_SHARE_TCP",
                    detail = e.message ?: "FastShare receiver socket timeout",
                    isWarning = true,
                )
            }
        } finally {
            transferId?.let { id ->
                clearTransfer(id)
                if (shouldDeletePart) {
                    ChatFileUtils.deleteFastSharePartAndMeta(context, id)
                }
            }
            runCatching { socket.close() }
        }
    }

    private data class TransferHeader(
        val messageId: String,
        val contentKind: Int,
        val timestamp: Long,
        val sequenceNumber: Long,
        val totalBytes: Long,
        val durationMs: Long,
        val expiresInSeconds: Long,
        val fileName: String,
        val mimeType: String,
        val caption: String,
        val sha256Hex: String = "",
    )

    private fun encodeHeaderV2(h: TransferHeader): ByteArray {
        val idB = h.messageId.toByteArray(Charsets.UTF_8)
        val nameB = h.fileName.toByteArray(Charsets.UTF_8)
        val mimeB = h.mimeType.toByteArray(Charsets.UTF_8)
        val capB = h.caption.toByteArray(Charsets.UTF_8)
        val shaB = h.sha256Hex.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(
            4 + idB.size + 4 + 8 + 8 + 8 + 8 + 8 +
                4 + nameB.size + 4 + mimeB.size + 4 + capB.size + 4 + shaB.size,
        )
            .putInt(idB.size).put(idB)
            .putInt(h.contentKind)
            .putLong(h.timestamp)
            .putLong(h.sequenceNumber)
            .putLong(h.totalBytes)
            .putLong(h.durationMs)
            .putLong(h.expiresInSeconds)
            .putInt(nameB.size).put(nameB)
            .putInt(mimeB.size).put(mimeB)
            .putInt(capB.size).put(capB)
            .putInt(shaB.size).put(shaB)
            .array()
    }

    private fun decodeHeaderV1(bytes: ByteArray): TransferHeader? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val msgId = readStr(128).also { require(it.isNotBlank()) }
        val kind = bb.int
        val ts = bb.long
        val seq = bb.long
        val totalBytes = bb.long
        val durationMs = bb.long
        val expiresSec = bb.long.coerceAtLeast(0L)
        val fileName = readStr(512)
        val mimeType = readStr(256)
        val caption = readStr(2048)
        TransferHeader(
            messageId = msgId,
            contentKind = kind,
            timestamp = ts,
            sequenceNumber = seq,
            totalBytes = totalBytes,
            durationMs = durationMs,
            expiresInSeconds = expiresSec,
            fileName = fileName,
            mimeType = mimeType,
            caption = caption,
            sha256Hex = "",
        )
    }.getOrNull()

    private fun decodeHeaderV2(bytes: ByteArray): TransferHeader? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        fun readStr(max: Int): String {
            val len = bb.int
            require(len in 0..max)
            return if (len == 0) "" else ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
        }
        val msgId = readStr(128).also { require(it.isNotBlank()) }
        val kind = bb.int
        val ts = bb.long
        val seq = bb.long
        val totalBytes = bb.long
        val durationMs = bb.long
        val expiresSec = bb.long.coerceAtLeast(0L)
        val fileName = readStr(512)
        val mimeType = readStr(256)
        val caption = readStr(2048)
        val shaHex = if (bb.remaining() >= 4) readStr(128) else ""
        TransferHeader(
            messageId = msgId,
            contentKind = kind,
            timestamp = ts,
            sequenceNumber = seq,
            totalBytes = totalBytes,
            durationMs = durationMs,
            expiresInSeconds = expiresSec,
            fileName = fileName,
            mimeType = mimeType,
            caption = caption,
            sha256Hex = shaHex,
        )
    }.getOrNull()

    companion object {
        private val MAGIC_BYTES = byteArrayOf('N'.code.toByte(), 'T'.code.toByte(), 'F'.code.toByte(), 'S'.code.toByte())
        private const val PROTOCOL_VERSION = 1
        private const val PROTOCOL_VERSION_V2 = 2
        private const val ACK_READY = 0x01
        private const val ACK_COMMITTED = 0x02
        private const val ACK_HASH_MISMATCH = 0x03
        private const val ACK_WAITING_APPROVAL = 0x04
        private const val ACK_REJECTED = 0x05

        private const val BLOCK_EOS = -1L
        private const val BLOCK_KEEPALIVE = -2L
        private const val BLOCK_CANCEL = -3L

        private const val KIND_IMAGE = 1
        private const val KIND_VOICE = 2
        private const val KIND_FILE = 3
        private const val KIND_VIDEO = 4
        private const val KIND_WATCH_VIDEO = 5
    }
}
