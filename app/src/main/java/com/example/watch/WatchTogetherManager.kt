package com.example.watch

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.example.core.ConnectionManager
import com.example.core.DeviceIdentityManager
import com.example.bluetooth.PacketType
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.DeviceRepository
import com.example.messaging.MessageManager
import com.example.util.ChatFileUtils
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class WatchSessionStatus {
    IDLE,
    WIFI_REQUIRED,
    TRANSFERRING,
    SYNCING_CLOCK,
    READY_TO_PLAY,
    ENDED,
}

data class FloatingWatchReaction(
    val id: String = UUID.randomUUID().toString(),
    val emoji: String,
    val senderName: String,
    val xFraction: Float,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class WatchPlaybackCommand(
    val isPlaying: Boolean,
    val seekToPositionMs: Long?,
    val driftCorrected: Boolean,
)

data class WatchSessionState(
    val sessionId: String? = null,
    val peerDeviceId: String = "",
    val peerName: String = "",
    val isHost: Boolean = false,
    val videoTitle: String = "",
    val localVideoPath: String? = null,
    val status: WatchSessionStatus = WatchSessionStatus.IDLE,
    val transferFraction: Float = 0f,
    val isPlaying: Boolean = false,
    val anchorPositionMs: Long = 0L,
    val anchorPeerClockMs: Long = 0L,
    val peerOffsetMs: Long = 0L,
    val lastRttMs: Long? = null,
    val lastDriftMs: Long = 0L,
    val reactions: List<FloatingWatchReaction> = emptyList(),
    val errorMessage: String? = null,
)

class WatchTogetherManager(
    private val context: Context,
    private val connectionManager: ConnectionManager,
    private val messageManager: MessageManager,
    private val deviceRepository: DeviceRepository,
    private val identityManager: DeviceIdentityManager,
    private val scope: CoroutineScope,
) {
    private val _session = MutableStateFlow(WatchSessionState())
    val session: StateFlow<WatchSessionState> = _session.asStateFlow()

    private val _playbackCommands = MutableSharedFlow<WatchPlaybackCommand>(extraBufferCapacity = 16)
    val playbackCommands: SharedFlow<WatchPlaybackCommand> = _playbackCommands.asSharedFlow()

    private val _incomingSessionInvite = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 4)
    val incomingSessionInvite: SharedFlow<Pair<String, String>> = _incomingSessionInvite.asSharedFlow()

    private val clockSamples = mutableListOf<ClockSyncSample>()
    private val random = java.util.Random()

    init {
        // Ensure stale temp files from any prior crash are purged cleanly on startup
        scope.launch(Dispatchers.IO) { deleteAllWatchTempFiles() }

        scope.launch {
            connectionManager.inboundControlAndMessagePackets.collect { packet ->
                when (packet.type) {
                    PacketType.WATCH_SYNC -> handleSyncPacket(packet.senderId, packet.payload)
                    PacketType.WATCH_REACTION -> handleReactionPacket(packet.senderId, packet.payload)
                    else -> Unit
                }
            }
        }

        scope.launch {
            messageManager.fastShareManager.watchVideoEvents.collect { evt ->
                val peerName = resolvePeerName(evt.senderDeviceId)
                _session.update {
                    it.copy(
                        sessionId = evt.sessionId,
                        peerDeviceId = evt.senderDeviceId,
                        peerName = peerName,
                        isHost = false,
                        videoTitle = evt.fileName,
                        localVideoPath = evt.tempFile.absolutePath,
                        status = WatchSessionStatus.READY_TO_PLAY,
                        transferFraction = 1f,
                        errorMessage = null,
                    )
                }
                _incomingSessionInvite.tryEmit(evt.senderDeviceId to evt.sessionId)
            }
        }

        scope.launch {
            messageManager.fastShareManager.transferStats.collect { stats ->
                val activeId = _session.value.sessionId ?: return@collect
                val stat = stats[activeId] ?: return@collect
                _session.update {
                    if (it.sessionId == activeId && it.status == WatchSessionStatus.TRANSFERRING) {
                        it.copy(transferFraction = stat.progressFraction)
                    } else {
                        it
                    }
                }
            }
        }
    }

    fun isWifiTurboReady(peerDeviceId: String): Boolean {
        if (peerDeviceId.isBlank()) return false
        return connectionManager.getPeerFastShareTarget(peerDeviceId) != null
    }

    suspend fun openSessionForPeer(peerDeviceId: String) {
        val current = _session.value
        if (current.sessionId != null && current.peerDeviceId == peerDeviceId && current.status != WatchSessionStatus.ENDED) {
            return
        }
        val peerName = resolvePeerName(peerDeviceId)
        val wifiReady = isWifiTurboReady(peerDeviceId)
        _session.value = WatchSessionState(
            peerDeviceId = peerDeviceId,
            peerName = peerName,
            status = if (wifiReady) WatchSessionStatus.IDLE else WatchSessionStatus.WIFI_REQUIRED,
        )
    }

    fun refreshWifiStatus(peerDeviceId: String) {
        val ready = isWifiTurboReady(peerDeviceId)
        _session.update { state ->
            when {
                !ready && (state.status == WatchSessionStatus.IDLE || state.status == WatchSessionStatus.WIFI_REQUIRED) ->
                    state.copy(status = WatchSessionStatus.WIFI_REQUIRED)
                ready && state.status == WatchSessionStatus.WIFI_REQUIRED ->
                    state.copy(status = WatchSessionStatus.IDLE, errorMessage = null)
                else -> state
            }
        }
    }

    fun startHostingVideo(peerDeviceId: String, videoUri: Uri) {
        scope.launch {
            val peerName = resolvePeerName(peerDeviceId)
            if (!isWifiTurboReady(peerDeviceId)) {
                _session.value = WatchSessionState(
                    peerDeviceId = peerDeviceId,
                    peerName = peerName,
                    status = WatchSessionStatus.WIFI_REQUIRED,
                    errorMessage = "Fast Wi-Fi required",
                )
                return@launch
            }

            deleteAllWatchTempFiles()
            val sessionId = "wt_${UUID.randomUUID().toString().take(8)}"
            val title = withContext(Dispatchers.IO) {
                var resolved = "WatchTogether.mp4"
                runCatching {
                    context.contentResolver.query(
                        videoUri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) {
                                resolved = cursor.getString(idx)?.trim()?.takeIf { it.isNotBlank() } ?: resolved
                            }
                        }
                    }
                }
                resolved
            }

            _session.value = WatchSessionState(
                sessionId = sessionId,
                peerDeviceId = peerDeviceId,
                peerName = peerName,
                isHost = true,
                videoTitle = title,
                status = WatchSessionStatus.TRANSFERRING,
                transferFraction = 0.02f,
            )

            val tempFile = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, WATCH_DIR).apply { mkdirs() }
                val dest = File(dir, "${sessionId}_host.mp4")
                context.contentResolver.openInputStream(videoUri)?.use { input ->
                    FileOutputStream(dest).use { out ->
                        input.copyTo(out, bufferSize = 65_536)
                    }
                } ?: return@withContext null
                dest.takeIf { it.exists() && it.length() > 0L }
            }

            if (tempFile == null) {
                _session.update { it.copy(status = WatchSessionStatus.IDLE, errorMessage = "Unable to read selected video.") }
                return@launch
            }

            val localId = identityManager.ensureDeviceId()
            val transferEntity = MessageEntity(
                id = sessionId,
                conversationId = peerDeviceId,
                senderId = localId,
                receiverId = peerDeviceId,
                content = "WATCH_TOGETHER_VIDEO|$title",
                timestamp = System.currentTimeMillis(),
                status = MessageStatus.PENDING,
                sequenceNumber = 0L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = MessageContentType.VIDEO,
                mediaPath = tempFile.absolutePath,
                attachmentName = title,
                attachmentSizeBytes = tempFile.length(),
                attachmentMimeType = "video/mp4",
            )

            val sent = messageManager.fastShareManager.sendFileOverWifiTurbo(transferEntity, tempFile)
            if (!sent) {
                runCatching { tempFile.delete() }
                _session.update {
                    it.copy(
                        status = if (isWifiTurboReady(peerDeviceId)) WatchSessionStatus.IDLE else WatchSessionStatus.WIFI_REQUIRED,
                        transferFraction = 0f,
                        errorMessage = if (isWifiTurboReady(peerDeviceId)) "Wi-Fi video transfer failed." else "Fast Wi-Fi required",
                    )
                }
                return@launch
            }

            _session.update {
                it.copy(
                    localVideoPath = tempFile.absolutePath,
                    status = WatchSessionStatus.SYNCING_CLOCK,
                    transferFraction = 1f,
                )
            }

            clockSamples.clear()
            repeat(3) {
                val t1 = SystemClock.elapsedRealtime()
                connectionManager.sendEncryptedPacketToPeer(
                    peerDeviceId,
                    PacketType.WATCH_SYNC,
                    "PING|$sessionId|$t1".toByteArray(Charsets.UTF_8),
                )
                delay(140L)
            }

            val nowClock = SystemClock.elapsedRealtime()
            _session.update {
                it.copy(
                    status = WatchSessionStatus.READY_TO_PLAY,
                    isPlaying = true,
                    anchorPositionMs = 0L,
                    anchorPeerClockMs = nowClock,
                )
            }
            connectionManager.sendEncryptedPacketToPeer(
                peerDeviceId,
                PacketType.WATCH_SYNC,
                "SYNC|$sessionId|1|0|$nowClock".toByteArray(Charsets.UTF_8),
            )
            _playbackCommands.emit(WatchPlaybackCommand(isPlaying = true, seekToPositionMs = 0L, driftCorrected = false))
        }
    }

    fun sendPlaybackState(isPlaying: Boolean, positionMs: Long) {
        val current = _session.value
        val sessionId = current.sessionId ?: return
        val peerId = current.peerDeviceId.takeIf { it.isNotBlank() } ?: return
        val nowClock = SystemClock.elapsedRealtime()
        val cleanPos = positionMs.coerceAtLeast(0L)
        _session.update {
            it.copy(
                isPlaying = isPlaying,
                anchorPositionMs = cleanPos,
                anchorPeerClockMs = nowClock,
            )
        }
        scope.launch {
            connectionManager.sendEncryptedPacketToPeer(
                peerId,
                PacketType.WATCH_SYNC,
                "SYNC|$sessionId|${if (isPlaying) 1 else 0}|$cleanPos|$nowClock".toByteArray(Charsets.UTF_8),
            )
        }
    }

    fun evaluateDriftAndReport(currentPlayerPosMs: Long, durationMs: Long): Long? {
        val state = _session.value
        if (state.status != WatchSessionStatus.READY_TO_PLAY || state.anchorPeerClockMs <= 0L) return null
        val offset = if (state.isHost) 0L else state.peerOffsetMs
        val expected = WatchTogetherMath.expectedMediaPositionMs(
            anchorPositionMs = state.anchorPositionMs,
            anchorPeerClockMs = state.anchorPeerClockMs,
            nowLocalMs = SystemClock.elapsedRealtime(),
            peerOffsetMs = offset,
            isPlaying = state.isPlaying,
            durationMs = if (durationMs > 0L) durationMs else Long.MAX_VALUE,
        )
        val drift = kotlin.math.abs(currentPlayerPosMs - expected)
        _session.update { it.copy(lastDriftMs = drift) }
        return if (state.isPlaying) {
            WatchTogetherMath.computeDriftCorrectionTarget(currentPlayerPosMs, expected)
        } else {
            null
        }
    }

    fun sendReaction(emoji: String) {
        val current = _session.value
        val peerId = current.peerDeviceId.takeIf { it.isNotBlank() } ?: return
        val myName = identityManager.cachedProfile.displayName.ifBlank { "You" }
        addReactionBubble(emoji, myName)
        scope.launch {
            connectionManager.sendEncryptedPacketToPeer(
                peerId,
                PacketType.WATCH_REACTION,
                "$emoji|$myName".toByteArray(Charsets.UTF_8),
            )
        }
    }

    fun endSession(notifyPeer: Boolean = true) {
        val current = _session.value
        val peerId = current.peerDeviceId
        val sessionId = current.sessionId
        if (notifyPeer && peerId.isNotBlank() && sessionId != null) {
            scope.launch {
                runCatching {
                    connectionManager.sendEncryptedPacketToPeer(
                        peerId,
                        PacketType.WATCH_SYNC,
                        "END|$sessionId".toByteArray(Charsets.UTF_8),
                    )
                }
            }
        }
        scope.launch(Dispatchers.IO) { deleteAllWatchTempFiles() }
        clockSamples.clear()
        _session.value = WatchSessionState(
            peerDeviceId = peerId,
            peerName = current.peerName,
            status = WatchSessionStatus.ENDED,
        )
    }

    private suspend fun handleSyncPacket(senderId: String, payload: ByteArray) {
        val raw = payload.toString(Charsets.UTF_8)
        val parts = raw.split('|')
        if (parts.size < 2) return
        val cmd = parts[0]
        val sid = parts[1]

        when (cmd) {
            "PING" -> {
                val t1 = parts.getOrNull(2)?.toLongOrNull() ?: return
                val t2 = SystemClock.elapsedRealtime()
                val t3 = SystemClock.elapsedRealtime()
                connectionManager.sendEncryptedPacketToPeer(
                    senderId,
                    PacketType.WATCH_SYNC,
                    "PONG|$sid|$t1|$t2|$t3".toByteArray(Charsets.UTF_8),
                )
            }
            "PONG" -> {
                val t4 = SystemClock.elapsedRealtime()
                val t1 = parts.getOrNull(2)?.toLongOrNull() ?: return
                val t2 = parts.getOrNull(3)?.toLongOrNull() ?: return
                val t3 = parts.getOrNull(4)?.toLongOrNull() ?: return
                val sample = WatchTogetherMath.computeClockSync(t1, t2, t3, t4)
                clockSamples.add(sample)
                val best = WatchTogetherMath.pickBestSample(clockSamples) ?: sample
                _session.update {
                    it.copy(
                        peerOffsetMs = best.offsetMs,
                        lastRttMs = best.rttMs,
                    )
                }
                connectionManager.sendEncryptedPacketToPeer(
                    senderId,
                    PacketType.WATCH_SYNC,
                    "OFFSET|$sid|${best.offsetMs}|${best.rttMs}".toByteArray(Charsets.UTF_8),
                )
            }
            "OFFSET" -> {
                val hostOffsetToGuest = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                val rtt = parts.getOrNull(3)?.toLongOrNull()
                _session.update {
                    it.copy(
                        // Invert sign: peerOffsetMs maps local clock -> remote host clock
                        peerOffsetMs = -hostOffsetToGuest,
                        lastRttMs = rtt,
                    )
                }
            }
            "SYNC" -> {
                val playing = (parts.getOrNull(2)?.toIntOrNull() ?: 0) == 1
                val posMs = parts.getOrNull(3)?.toLongOrNull() ?: 0L
                val senderClockMs = parts.getOrNull(4)?.toLongOrNull() ?: SystemClock.elapsedRealtime()
                val state = _session.value
                if (state.sessionId != null && state.sessionId != sid && state.peerDeviceId != senderId) return

                val effectiveOffset = if (state.isHost) -state.peerOffsetMs else state.peerOffsetMs
                val projected = WatchTogetherMath.expectedMediaPositionMs(
                    anchorPositionMs = posMs,
                    anchorPeerClockMs = senderClockMs,
                    nowLocalMs = SystemClock.elapsedRealtime(),
                    peerOffsetMs = effectiveOffset,
                    isPlaying = playing,
                )
                _session.update {
                    it.copy(
                        isPlaying = playing,
                        anchorPositionMs = posMs,
                        anchorPeerClockMs = senderClockMs,
                    )
                }
                _playbackCommands.emit(
                    WatchPlaybackCommand(
                        isPlaying = playing,
                        seekToPositionMs = projected,
                        driftCorrected = false,
                    ),
                )
            }
            "END" -> {
                val current = _session.value
                if (current.sessionId == sid || current.peerDeviceId == senderId) {
                    withContext(Dispatchers.IO) { deleteAllWatchTempFiles() }
                    _session.update {
                        it.copy(
                            status = WatchSessionStatus.ENDED,
                            isPlaying = false,
                            localVideoPath = null,
                        )
                    }
                }
            }
        }
    }

    private fun handleReactionPacket(senderId: String, payload: ByteArray) {
        val raw = payload.toString(Charsets.UTF_8)
        val sep = raw.indexOf('|')
        val emoji = if (sep > 0) raw.substring(0, sep) else raw
        val sender = if (sep > 0 && sep + 1 < raw.length) raw.substring(sep + 1) else "Friend"
        if (emoji.isNotBlank()) {
            addReactionBubble(emoji, sender)
        }
    }

    private fun addReactionBubble(emoji: String, senderName: String) {
        val bubble = FloatingWatchReaction(
            emoji = emoji,
            senderName = senderName,
            xFraction = 0.14f + random.nextFloat() * 0.72f,
        )
        _session.update { state ->
            state.copy(reactions = (state.reactions + bubble).takeLast(14))
        }
        scope.launch {
            delay(2_600L)
            _session.update { state ->
                state.copy(reactions = state.reactions.filterNot { it.id == bubble.id })
            }
        }
    }

    private suspend fun resolvePeerName(peerDeviceId: String): String {
        return connectionManager.connectedPeers.value.firstOrNull { it.deviceId == peerDeviceId }?.displayName
            ?: deviceRepository.getDevice(peerDeviceId)?.displayName
            ?: "Friend"
    }

    fun deleteAllWatchTempFiles() {
        try {
            val dir = File(context.cacheDir, WATCH_DIR)
            if (dir.exists()) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Logger.w("WatchTogether", "Failed deleting temp watch files", e)
        }
    }

    companion object {
        private const val WATCH_DIR = "watch_together"
    }
}
