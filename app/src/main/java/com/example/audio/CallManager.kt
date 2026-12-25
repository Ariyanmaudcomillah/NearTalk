package com.example.audio

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.camera.core.ImageProxy
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.MainActivity
import com.example.R
import com.example.ui.screens.IncomingCallActivity
import com.example.bluetooth.ConnectionQuality
import com.example.bluetooth.Packet
import com.example.bluetooth.PacketType
import com.example.bluetooth.TransportMedium
import com.example.core.ConnectionManager
import com.example.core.PermissionManager
import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import com.example.data.repository.CallHistoryRepository
import com.example.data.repository.DeviceRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.messaging.MessageWireCodec
import com.example.messaging.WireMeshCallSignal
import com.example.service.ActiveCallService
import com.example.service.CallNotificationReceiver
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class CallState {
    IDLE,
    OUTGOING,
    INCOMING,
    CONNECTING,
    ACTIVE,
    MUTED,
    ENDING,
    ENDED,
    FAILED,
}

data class ActiveCallInfo(
    val callId: String = "",
    val remoteDeviceId: String = "",
    val remoteDisplayName: String = "",
    val callType: CallType = CallType.OUTGOING,
    val callState: CallState = CallState.IDLE,
    val durationSeconds: Long = 0L,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isVideoCall: Boolean = false,
    val isCameraEnabled: Boolean = true,
    val isFrontCamera: Boolean = true,
    val quality: ConnectionQuality = ConnectionQuality.GOOD,
    val transportMedium: TransportMedium = TransportMedium.BLUETOOTH,
    val relayHops: Int = 0,
    val failureReason: String? = null,
)

class CallManager(
    private val context: Context,
    private val connectionManager: ConnectionManager,
    private val permissionManager: PermissionManager,
    private val audioEngine: AudioEngine,
    private val videoEngine: VideoEngine,
    private val callHistoryRepository: CallHistoryRepository,
    private val deviceRepository: DeviceRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val onBeforeStartCallAudio: () -> Unit = {},
    private val scope: CoroutineScope,
    private val audioSessionManager: AudioSessionManager? = null,
) {
    private val _callInfo = MutableStateFlow(ActiveCallInfo())
    val callInfo: StateFlow<ActiveCallInfo> = _callInfo.asStateFlow()

    val micLevel: StateFlow<Float> = audioEngine.micLevel
    val remoteVideoFrame: StateFlow<Bitmap?> = videoEngine.remoteVideoFrame
    val localFilteredFrame: StateFlow<Bitmap?> = videoEngine.localFilteredFrame
    val activeVideoFilter: StateFlow<VideoFilterMode> = videoEngine.activeFilter

    fun setVideoFilter(mode: VideoFilterMode) = videoEngine.setFilter(mode)

    @Volatile
    var isAppInForeground: Boolean = false

    private var durationJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var ringbackJob: Job? = null
    private var callStartedAtMs: Long = 0L
    private var callConnectedAtMs: Long = 0L
    private var activeRingtone: Ringtone? = null
    private var activeToneGenerator: ToneGenerator? = null
    private var incomingWakeLock: PowerManager.WakeLock? = null

    fun canUseFullScreenCallUi(): Boolean = canUseFullScreenIntent(context)

    init {

        scope.launch {
            connectionManager.inboundControlAndMessagePackets.collect { packet ->
                try {
                    handleCallControlPacket(packet)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("CallManager", "Error handling call control packet", t)
                }
            }
        }

        // Track quality and per-peer disconnects accurately across direct peers AND multi-hop mesh peers
        scope.launch {
            combine(connectionManager.connectedPeers, connectionManager.meshReachablePeers) { peers, meshMap ->
                peers to meshMap
            }.collect { (peers, meshMap) ->
                try {
                    val cur = _callInfo.value
                    val inCall = cur.callState != CallState.IDLE &&
                        cur.callState != CallState.ENDED &&
                        cur.callState != CallState.FAILED
                    if (!inCall || cur.remoteDeviceId.isBlank()) {
                        return@collect
                    }

                    val remotePeer = peers.firstOrNull { it.deviceId == cur.remoteDeviceId }
                    if (remotePeer != null) {
                        if (cur.quality != remotePeer.quality ||
                            cur.transportMedium != remotePeer.transportMedium ||
                            cur.relayHops > 1 ||
                            (remotePeer.displayName.isNotBlank() && cur.remoteDisplayName != remotePeer.displayName)
                        ) {
                            _callInfo.value = cur.copy(
                                quality = remotePeer.quality,
                                transportMedium = remotePeer.transportMedium,
                                relayHops = 1,
                                remoteDisplayName = remotePeer.displayName.ifBlank { cur.remoteDisplayName },
                            )
                        }
                    } else {
                        val meshRoute = meshMap[cur.remoteDeviceId]
                        if (meshRoute != null) {
                            val hops = connectionManager.meshHopCountForCall(cur.callId, cur.remoteDeviceId)
                            if (cur.relayHops != hops || cur.remoteDisplayName != meshRoute.displayName) {
                                _callInfo.value = cur.copy(
                                    relayHops = hops,
                                    remoteDisplayName = meshRoute.displayName.ifBlank { cur.remoteDisplayName },
                                )
                            }
                        } else {
                            Logger.w("CallManager", "Active call peer ${cur.remoteDeviceId} disconnected; stopping call cleanly")
                            val status = if (callConnectedAtMs > 0L) {
                                CallHistoryStatus.FAILED
                            } else if (cur.callType == CallType.INCOMING) {
                                CallHistoryStatus.MISSED
                            } else {
                                CallHistoryStatus.FAILED
                            }
                            terminateCallLocally(
                                finalCallStatus = status,
                                finalUiState = CallState.FAILED,
                                reason = "Mesh / Bluetooth connection with ${cur.remoteDisplayName.ifBlank { "peer" }} lost.",
                            )
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("CallManager", "Error tracking connectedPeers for active call", t)
                }
            }
        }

        scope.launch {
            videoEngine.isCameraEnabled.collect { enabled ->
                runCatching {
                    val cur = _callInfo.value
                    if (cur.isVideoCall && cur.isCameraEnabled != enabled) {
                        _callInfo.value = cur.copy(isCameraEnabled = enabled)
                    }
                }
            }
        }

        scope.launch {
            videoEngine.isFrontCamera.collect { front ->
                runCatching {
                    val cur = _callInfo.value
                    if (cur.isVideoCall && cur.isFrontCamera != front) {
                        _callInfo.value = cur.copy(isFrontCamera = front)
                    }
                }
            }
        }
    }

    fun startOutgoingCall(targetPeerId: String? = null, isVideo: Boolean = false): Boolean {
        if (!permissionManager.hasRecordAudioPermission()) {
            _callInfo.value = ActiveCallInfo(
                callState = CallState.FAILED,
                failureReason = "Microphone permission is required for calls.",
            )
            return false
        }
        if (isVideo && !permissionManager.hasCameraPermission()) {
            _callInfo.value = ActiveCallInfo(
                callState = CallState.FAILED,
                failureReason = "Camera permission is required for video calls.",
            )
            return false
        }
        if (_callInfo.value.callState != CallState.IDLE &&
            _callInfo.value.callState != CallState.ENDED &&
            _callInfo.value.callState != CallState.FAILED
        ) {
            return false
        }

        val peers = connectionManager.connectedPeers.value
        val directPeer = if (!targetPeerId.isNullOrBlank()) {
            peers.firstOrNull { it.deviceId == targetPeerId }
        } else {
            connectionManager.connectedPeer.value ?: peers.firstOrNull()
        }
        val meshRoute = if (directPeer == null && !targetPeerId.isNullOrBlank()) {
            connectionManager.getMeshRoute(targetPeerId)
        } else {
            null
        }
        val candidateRemoteId = directPeer?.deviceId ?: meshRoute?.targetDeviceId
        val operationalMedium = candidateRemoteId?.let { connectionManager.activeTransportMediumForCallRoute(it) }
        if (candidateRemoteId.isNullOrBlank() || operationalMedium == null || !connectionManager.hasOperationalCallRoute(candidateRemoteId)) {
            _callInfo.value = ActiveCallInfo(
                callState = CallState.FAILED,
                failureReason = "No operational voice or video transport is connected right now.",
            )
            return false
        }

        val remoteId = candidateRemoteId
        val remoteName = directPeer?.displayName ?: meshRoute?.displayName ?: "Friend"
        val hops = if (directPeer != null) 1 else (meshRoute?.hopCount ?: 2).coerceAtLeast(2)

        val callId = UUID.randomUUID().toString()
        callStartedAtMs = System.currentTimeMillis()
        callConnectedAtMs = 0L
        if (directPeer == null) {
            connectionManager.registerActiveMeshCallPeer(remoteId, callId)
        }
        _callInfo.value = ActiveCallInfo(
            callId = callId,
            remoteDeviceId = remoteId,
            remoteDisplayName = remoteName,
            callType = CallType.OUTGOING,
            callState = CallState.OUTGOING,
            isSpeakerOn = isVideo,
            isVideoCall = isVideo,
            isCameraEnabled = isVideo,
            isFrontCamera = true,
            quality = directPeer?.quality ?: ConnectionQuality.GOOD,
            transportMedium = operationalMedium,
            relayHops = hops,
        )

        startOutgoingRingback()

        val requestPayload = if (isVideo) "$callId|VIDEO" else "$callId|AUDIO"
        scope.launch {
            val sent = if (directPeer != null) {
                connectionManager.sendEncryptedPacketToPeer(
                    peerDeviceId = remoteId,
                    type = PacketType.CALL_REQUEST,
                    payload = requestPayload.toByteArray(Charsets.UTF_8),
                )
            } else {
                val localProfile = runCatching { userPreferencesRepository.userProfile.first() }.getOrNull()
                val localId = localProfile?.deviceId?.takeIf { it.isNotBlank() } ?: ""
                val localName = localProfile?.displayName?.takeIf { it.isNotBlank() } ?: "NEAR TALK User"
                connectionManager.sendMeshCallSignal(
                    WireMeshCallSignal(
                        callId = callId,
                        signalType = MessageWireCodec.CALL_SIGNAL_REQUEST,
                        originSenderId = localId,
                        originSenderName = localName,
                        targetPeerId = remoteId,
                        isVideo = isVideo,
                        ttl = Constants.MESH_DEFAULT_TTL + 1,
                        hopCount = 0,
                    ),
                )
            }
            if (!sent) {
                terminateCallLocally(
                    finalCallStatus = CallHistoryStatus.FAILED,
                    finalUiState = CallState.FAILED,
                    reason = "Unable to send call request to $remoteName.",
                )
            } else {
                startRingTimeout(callId)
            }
        }
        return true
    }

    fun acceptIncomingCall() {
        val cur = _callInfo.value
        if (cur.callState != CallState.INCOMING) return
        stopRingingAndCancelNotification()
        if (!permissionManager.hasRecordAudioPermission()) {
            rejectIncomingCall("Microphone permission denied.")
            return
        }
        if (!connectionManager.hasOperationalCallRoute(cur.remoteDeviceId)) {
            stopRingingAndCancelNotification()
            ringTimeoutJob?.cancel()
            scope.launch {
                terminateCallLocally(
                    finalCallStatus = CallHistoryStatus.FAILED,
                    finalUiState = CallState.FAILED,
                    reason = "Media transport is no longer available.",
                )
            }
            return
        }
        ringTimeoutJob?.cancel()
        val cameraAllowed = !cur.isVideoCall || permissionManager.hasCameraPermission()
        _callInfo.value = cur.copy(
            callState = CallState.CONNECTING,
            isSpeakerOn = cur.isVideoCall,
            isCameraEnabled = cur.isVideoCall && cameraAllowed,
        )

        scope.launch {
            val sent = sendCallControl(
                peerId = cur.remoteDeviceId,
                callId = cur.callId,
                directType = PacketType.CALL_ACCEPT,
                directPayload = cur.callId.toByteArray(Charsets.UTF_8),
                meshSignalType = MessageWireCodec.CALL_SIGNAL_ACCEPT,
                isVideo = cur.isVideoCall,
            )
            if (sent) {
                beginActiveCall()
            } else {
                terminateCallLocally(
                    finalCallStatus = CallHistoryStatus.FAILED,
                    finalUiState = CallState.FAILED,
                    reason = "Connection lost before call could connect.",
                )
            }
        }
    }

    fun rejectIncomingCall(reason: String = "Call declined") {
        val cur = _callInfo.value
        if (cur.callState != CallState.INCOMING) return
        stopRingingAndCancelNotification()
        ringTimeoutJob?.cancel()
        scope.launch {
            sendCallControl(
                peerId = cur.remoteDeviceId,
                callId = cur.callId,
                directType = PacketType.CALL_REJECT,
                directPayload = cur.callId.toByteArray(Charsets.UTF_8),
                meshSignalType = MessageWireCodec.CALL_SIGNAL_REJECT,
                isVideo = cur.isVideoCall,
            )
            terminateCallLocally(
                finalCallStatus = CallHistoryStatus.REJECTED,
                finalUiState = CallState.ENDED,
                reason = reason,
            )
        }
    }

    fun endCall() {
        val cur = _callInfo.value
        stopRingingAndCancelNotification()
        stopOutgoingRingback()
        if (cur.callState == CallState.IDLE ||
            cur.callState == CallState.ENDED ||
            cur.callState == CallState.FAILED
        ) {
            resetToIdle()
            return
        }
        ringTimeoutJob?.cancel()
        _callInfo.value = cur.copy(callState = CallState.ENDING)

        scope.launch {
            if (cur.remoteDeviceId.isNotBlank()) {
                sendCallControl(
                    peerId = cur.remoteDeviceId,
                    callId = cur.callId,
                    directType = PacketType.CALL_END,
                    directPayload = cur.callId.toByteArray(Charsets.UTF_8),
                    meshSignalType = MessageWireCodec.CALL_SIGNAL_END,
                    isVideo = cur.isVideoCall,
                )
            }
            val status = when {
                callConnectedAtMs > 0L -> CallHistoryStatus.COMPLETED
                cur.callType == CallType.INCOMING -> CallHistoryStatus.MISSED
                else -> CallHistoryStatus.COMPLETED
            }
            terminateCallLocally(
                finalCallStatus = status,
                finalUiState = CallState.ENDED,
                reason = null,
            )
        }
    }

    fun toggleMute() {
        val cur = _callInfo.value
        if (cur.callState != CallState.ACTIVE && cur.callState != CallState.MUTED) return
        val nextMuted = !cur.isMuted
        audioEngine.setMuted(nextMuted)
        _callInfo.value = cur.copy(
            isMuted = nextMuted,
            callState = if (nextMuted) CallState.MUTED else CallState.ACTIVE,
        )
        updateCallServiceNotification()
    }

    fun toggleSpeaker() {
        val cur = _callInfo.value
        if (cur.callState != CallState.ACTIVE &&
            cur.callState != CallState.MUTED &&
            cur.callState != CallState.CONNECTING
        ) {
            return
        }
        val nextSpeaker = !cur.isSpeakerOn
        audioEngine.setSpeakerphone(nextSpeaker)
        _callInfo.value = cur.copy(isSpeakerOn = nextSpeaker)
    }

    fun toggleCamera() {
        val cur = _callInfo.value
        if (!cur.isVideoCall) return
        if (!permissionManager.hasCameraPermission()) return
        videoEngine.setCameraEnabled(!cur.isCameraEnabled)
    }

    fun flipCamera() {
        val cur = _callInfo.value
        if (!cur.isVideoCall) return
        videoEngine.flipCamera()
    }

    fun analyzeCameraFrame(imageProxy: ImageProxy) {
        videoEngine.analyzeCameraFrame(imageProxy)
    }

    fun resetToIdle() {
        stopRingingAndCancelNotification()
        stopOutgoingRingback()
        _callInfo.value = ActiveCallInfo()
    }

    internal suspend fun handleCallControlPacket(packet: Packet) {
        val rawPayload = String(packet.payload, Charsets.UTF_8)
        if (rawPayload.startsWith("GROUP_VOICE|")) {
            return
        }
        when (packet.type) {
            PacketType.CALL_REQUEST -> {
                val parts = rawPayload.split('|')
                val packetCallId = parts.firstOrNull().orEmpty()
                val isVideo = parts.getOrNull(1) == "VIDEO"
                val advertisedName = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                val hops = parts.getOrNull(3)?.toIntOrNull() ?: 1
                if (packetCallId.isBlank() || packet.senderId.isBlank()) return

                val cur = _callInfo.value
                if (cur.callState != CallState.IDLE &&
                    cur.callState != CallState.ENDED &&
                    cur.callState != CallState.FAILED
                ) {
                    // Send BUSY specifically to caller without disturbing active call
                    sendCallControl(
                        peerId = packet.senderId,
                        callId = packetCallId,
                        directType = PacketType.CALL_REJECT,
                        directPayload = "$packetCallId|BUSY".toByteArray(Charsets.UTF_8),
                        meshSignalType = MessageWireCodec.CALL_SIGNAL_REJECT,
                        isVideo = isVideo,
                        reason = "BUSY",
                    )
                    return
                }
                val peerEntry = connectionManager.connectedPeers.value.firstOrNull { it.deviceId == packet.senderId }
                val savedName = runCatching { deviceRepository.getDevice(packet.senderId)?.displayName }.getOrNull()
                val meshName = connectionManager.getMeshRoute(packet.senderId)?.displayName
                val peerName = peerEntry?.displayName?.takeIf { it.isNotBlank() }
                    ?: advertisedName
                    ?: meshName?.takeIf { it.isNotBlank() }
                    ?: savedName?.takeIf { it.isNotBlank() }
                    ?: "NEAR TALK Contact"
                val quality = peerEntry?.quality ?: ConnectionQuality.GOOD
                val medium = peerEntry?.transportMedium
                    ?: connectionManager.activeTransportMediumForCallRoute(packet.senderId)
                    ?: run {
                        sendCallControl(
                            peerId = packet.senderId,
                            callId = packetCallId,
                            directType = PacketType.CALL_REJECT,
                            directPayload = "$packetCallId|UNAVAILABLE".toByteArray(Charsets.UTF_8),
                            meshSignalType = MessageWireCodec.CALL_SIGNAL_REJECT,
                            isVideo = isVideo,
                            reason = "NO_MEDIA_TRANSPORT",
                        )
                        return
                    }
                val resolvedHops = if (peerEntry != null) 1 else hops.coerceAtLeast(2)

                if (peerEntry == null) {
                    connectionManager.registerActiveMeshCallPeer(packet.senderId, packetCallId)
                }
                onBeforeStartCallAudio()
                callStartedAtMs = System.currentTimeMillis()
                callConnectedAtMs = 0L
                _callInfo.value = ActiveCallInfo(
                    callId = packetCallId,
                    remoteDeviceId = packet.senderId,
                    remoteDisplayName = peerName,
                    callType = CallType.INCOMING,
                    callState = CallState.INCOMING,
                    isSpeakerOn = isVideo,
                    isVideoCall = isVideo,
                    isCameraEnabled = isVideo && permissionManager.hasCameraPermission(),
                    isFrontCamera = true,
                    quality = quality,
                    transportMedium = medium,
                    relayHops = resolvedHops,
                )
                startRingingAndPostNotification(packetCallId, peerName, isVideo)
                startRingTimeout(packetCallId)
            }
            PacketType.CALL_ACCEPT -> {
                val acceptedCallId = rawPayload.substringBefore('|')
                val cur = _callInfo.value
                if (cur.callState == CallState.OUTGOING &&
                    cur.callId == acceptedCallId &&
                    packet.senderId == cur.remoteDeviceId
                ) {
                    stopOutgoingRingback()
                    ringTimeoutJob?.cancel()
                    _callInfo.value = cur.copy(callState = CallState.CONNECTING)
                    beginActiveCall()
                }
            }
            PacketType.CALL_REJECT -> {
                val parts = rawPayload.split('|')
                val rejectedCallId = parts.firstOrNull().orEmpty()
                val reasonCode = parts.getOrNull(1)
                val cur = _callInfo.value
                if (cur.callState == CallState.OUTGOING &&
                    cur.callId == rejectedCallId &&
                    packet.senderId == cur.remoteDeviceId
                ) {
                    stopOutgoingRingback()
                    ringTimeoutJob?.cancel()
                    terminateCallLocally(
                        finalCallStatus = CallHistoryStatus.REJECTED,
                        finalUiState = CallState.ENDED,
                        reason = if (reasonCode == "BUSY") {
                            "${cur.remoteDisplayName.ifBlank { "User" }} is busy on another call."
                        } else {
                            "Call was declined."
                        },
                    )
                }
            }
            PacketType.CALL_END -> {
                val endedCallId = rawPayload.substringBefore('|')
                val cur = _callInfo.value
                if (cur.callState != CallState.IDLE &&
                    cur.callState != CallState.ENDED &&
                    cur.callState != CallState.FAILED &&
                    packet.senderId == cur.remoteDeviceId &&
                    (endedCallId.isBlank() || endedCallId == cur.callId)
                ) {
                    stopRingingAndCancelNotification()
                    stopOutgoingRingback()
                    ringTimeoutJob?.cancel()
                    val status = if (callConnectedAtMs > 0L) {
                        CallHistoryStatus.COMPLETED
                    } else if (cur.callType == CallType.INCOMING) {
                        CallHistoryStatus.MISSED
                    } else {
                        CallHistoryStatus.COMPLETED
                    }
                    terminateCallLocally(
                        finalCallStatus = status,
                        finalUiState = CallState.ENDED,
                        reason = if (status == CallHistoryStatus.MISSED) "Missed call" else "Call ended",
                    )
                }
            }
            else -> Unit
        }
    }

    private fun beginActiveCall() {
        val cur = _callInfo.value
        val targetPeerId = cur.remoteDeviceId
        if (targetPeerId.isBlank()) {
            scope.launch {
                terminateCallLocally(
                    finalCallStatus = CallHistoryStatus.FAILED,
                    finalUiState = CallState.FAILED,
                    reason = "Invalid remote peer for call.",
                )
            }
            return
        }

        stopRingingAndCancelNotification()
        stopOutgoingRingback()
        onBeforeStartCallAudio()

        callConnectedAtMs = System.currentTimeMillis()
        _callInfo.value = cur.copy(
            callState = CallState.ACTIVE,
            durationSeconds = 0L,
            isMuted = false,
        )
        startForegroundCallService()
        if (cur.isVideoCall) {
            videoEngine.start(
                targetPeerId = targetPeerId,
                cameraEnabledInitially = cur.isCameraEnabled,
            )
        }
        audioEngine.start(
            targetPeerId = targetPeerId,
            speakerEnabled = cur.isSpeakerOn,
            initiallyMuted = false,
            onAudioFailure = { errMsg ->
                scope.launch {
                    sendCallControl(
                        peerId = targetPeerId,
                        callId = cur.callId,
                        directType = PacketType.CALL_END,
                        directPayload = cur.callId.toByteArray(Charsets.UTF_8),
                        meshSignalType = MessageWireCodec.CALL_SIGNAL_END,
                        isVideo = cur.isVideoCall,
                    )
                    terminateCallLocally(
                        finalCallStatus = CallHistoryStatus.FAILED,
                        finalUiState = CallState.FAILED,
                        reason = errMsg,
                    )
                }
            },
        )
        startDurationTimer()
    }

    private fun startRingTimeout(callId: String) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(35_000L)
            val cur = _callInfo.value
            if (cur.callId == callId &&
                (cur.callState == CallState.OUTGOING || cur.callState == CallState.INCOMING)
            ) {
                stopRingingAndCancelNotification()
                stopOutgoingRingback()
                if (cur.remoteDeviceId.isNotBlank()) {
                    sendCallControl(
                        peerId = cur.remoteDeviceId,
                        callId = callId,
                        directType = PacketType.CALL_END,
                        directPayload = callId.toByteArray(Charsets.UTF_8),
                        meshSignalType = MessageWireCodec.CALL_SIGNAL_END,
                        isVideo = cur.isVideoCall,
                    )
                }
                terminateCallLocally(
                    finalCallStatus = CallHistoryStatus.MISSED,
                    finalUiState = CallState.ENDED,
                    reason = "No answer",
                )
            }
        }
    }

    private fun startDurationTimer() {
        durationJob?.cancel()
        durationJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val cur = _callInfo.value
                if (cur.callState == CallState.ACTIVE || cur.callState == CallState.MUTED) {
                    val elapsed = ((System.currentTimeMillis() - callConnectedAtMs) / 1_000L)
                        .coerceAtLeast(0L)
                    _callInfo.value = cur.copy(durationSeconds = elapsed)
                } else {
                    break
                }
            }
        }
    }

    private suspend fun sendCallControl(
        peerId: String,
        callId: String,
        directType: PacketType,
        directPayload: ByteArray,
        meshSignalType: Int,
        isVideo: Boolean,
        reason: String = "",
    ): Boolean {
        val isDirect = connectionManager.connectedPeers.value.any { it.deviceId == peerId }
        if (isDirect) {
            return connectionManager.sendEncryptedPacketToPeer(peerId, directType, directPayload)
        }
        val profile = runCatching { userPreferencesRepository.userProfile.first() }.getOrNull()
        val localId = profile?.deviceId?.takeIf { it.isNotBlank() } ?: ""
        val localName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "NEAR TALK User"
        return connectionManager.sendMeshCallSignal(
            WireMeshCallSignal(
                callId = callId,
                signalType = meshSignalType,
                originSenderId = localId,
                originSenderName = localName,
                targetPeerId = peerId,
                isVideo = isVideo,
                ttl = Constants.MESH_DEFAULT_TTL + 1,
                hopCount = 0,
                reason = reason,
            ),
        )
    }

    private suspend fun terminateCallLocally(
        finalCallStatus: CallHistoryStatus,
        finalUiState: CallState,
        reason: String?,
    ) {
        stopRingingAndCancelNotification()
        stopOutgoingRingback()
        ringTimeoutJob?.cancel()
        durationJob?.cancel()
        audioEngine.stop()
        videoEngine.stop()
        stopForegroundCallService()

        val cur = _callInfo.value
        if (cur.remoteDeviceId.isNotBlank()) {
            connectionManager.clearActiveMeshCallPeer(cur.remoteDeviceId)
        }
        val endTime = System.currentTimeMillis()
        val durationSec = if (callConnectedAtMs > 0L) {
            ((endTime - callConnectedAtMs) / 1_000L).coerceAtLeast(0L)
        } else {
            0L
        }

        if (cur.callId.isNotBlank() && cur.remoteDeviceId.isNotBlank()) {
            callHistoryRepository.recordCall(
                CallHistoryEntity(
                    id = cur.callId,
                    remoteDeviceId = cur.remoteDeviceId,
                    remoteDisplayName = cur.remoteDisplayName.ifBlank { "NEAR TALK Contact" },
                    callType = cur.callType,
                    startTime = callStartedAtMs,
                    endTime = endTime,
                    duration = durationSec,
                    callStatus = finalCallStatus,
                ),
            )
        }

        _callInfo.value = cur.copy(
            callState = finalUiState,
            durationSeconds = durationSec,
            failureReason = reason,
            isMuted = false,
        )
    }

    private fun startOutgoingRingback() {
        stopOutgoingRingback()
        ringbackJob = scope.launch(Dispatchers.Default) {
            val tg = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 45) }.getOrNull()
                ?: return@launch
            activeToneGenerator = tg
            try {
                while (isActive && _callInfo.value.callState == CallState.OUTGOING) {
                    runCatching { tg.startTone(ToneGenerator.TONE_SUP_RINGTONE, 900) }
                    delay(3_000L)
                }
            } finally {
                runCatching {
                    tg.stopTone()
                    tg.release()
                }
                if (activeToneGenerator === tg) {
                    activeToneGenerator = null
                }
            }
        }
    }

    private fun stopOutgoingRingback() {
        ringbackJob?.cancel()
        ringbackJob = null
        runCatching {
            activeToneGenerator?.stopTone()
            activeToneGenerator?.release()
        }
        activeToneGenerator = null
    }

    private fun startRingingAndPostNotification(callId: String, peerName: String, isVideo: Boolean) {
        scope.launch {
            val profile = runCatching { userPreferencesRepository.userProfile.first() }
                .getOrNull()
            // Guard against race if user already accepted/rejected or caller ended while reading prefs
            val latest = _callInfo.value
            if (latest.callState != CallState.INCOMING || latest.callId != callId) return@launch
            if (profile?.notificationsEnabled == false) return@launch

            startRingtoneAndVibrate(profile?.customRingtoneUri)
            acquireIncomingWakeLock()

            val fullScreenIntent = Intent(context, IncomingCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
            }

            // Launch dedicated full-screen IncomingCallActivity directly over the screen when allowed
            val canPopDirectly = isAppInForeground || canUseFullScreenIntent(context)
            if (canPopDirectly) {
                runCatching {
                    context.startActivity(fullScreenIntent)
                }.onFailure { err ->
                    Logger.w("CallManager", "Direct IncomingCallActivity launch deferred to notification", err)
                }
            }

            if (!permissionManager.hasNotificationPermission()) return@launch
            runCatching {
                val fullScreenPending = PendingIntent.getActivity(
                    context,
                    20,
                    fullScreenIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                // Launch MainActivity directly on Answer to avoid Android 12+ notification trampoline blocking & background mic mutes
                val acceptIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_CALL_ACTION, MainActivity.CALL_ACTION_ACCEPT)
                }
                val acceptPending = PendingIntent.getActivity(
                    context,
                    21,
                    acceptIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val declinePending = PendingIntent.getBroadcast(
                    context,
                    22,
                    Intent(context, CallNotificationReceiver::class.java).apply {
                        action = CallNotificationReceiver.ACTION_DECLINE_CALL
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val callerPerson = Person.Builder()
                    .setName(peerName.ifBlank { "NEAR TALK Contact" })
                    .setImportant(true)
                    .build()
                val callLabel = if (isVideo) "Incoming encrypted video call" else "Incoming encrypted voice call"
                val notification = NotificationCompat.Builder(context, Constants.CHANNEL_CALLS)
                    .setSmallIcon(R.drawable.ic_notification_neartalk)
                    .setContentTitle(peerName)
                    .setContentText(callLabel)
                    .setStyle(
                        NotificationCompat.CallStyle.forIncomingCall(
                            callerPerson,
                            declinePending,
                            acceptPending,
                        ).setIsVideo(isVideo),
                    )
                    .addPerson(callerPerson)
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setContentIntent(fullScreenPending)
                    .setFullScreenIntent(fullScreenPending, true)
                    .build()

                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(Constants.NOTIFICATION_ID_INCOMING_CALL, notification)
            }.onFailure {
                Logger.w("CallManager", "Could not post incoming call notification", it)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireIncomingWakeLock() {
        runCatching {
            releaseIncomingWakeLock()
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "NearTalk:IncomingCallWakeLock",
            )
            wl.acquire(15_000L)
            incomingWakeLock = wl
        }
    }

    private fun releaseIncomingWakeLock() {
        runCatching {
            if (incomingWakeLock?.isHeld == true) {
                incomingWakeLock?.release()
            }
        }
        incomingWakeLock = null
    }

    private fun startRingtoneAndVibrate(customRingtoneUri: String? = null) {
        runCatching {
            val uri = customRingtoneUri
                ?.takeIf { it.isNotBlank() }
                ?.let { android.net.Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            activeRingtone?.stop()
            activeRingtone = RingtoneManager.getRingtone(context, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isLooping = true
                }
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                play()
            }
        }
        runCatching {
            val pattern = longArrayOf(0, 600, 500, 600)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            }
        }
    }

    private fun stopRingingAndCancelNotification() {
        releaseIncomingWakeLock()
        runCatching {
            activeRingtone?.stop()
            activeRingtone = null
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.cancel()
            }
        }
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(Constants.NOTIFICATION_ID_INCOMING_CALL)
        }
    }

    companion object {
        fun canUseFullScreenIntent(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return true
            return runCatching { nm.canUseFullScreenIntent() }.getOrDefault(true)
        }
    }

    private fun startForegroundCallService() {
        if (!permissionManager.hasRecordAudioPermission()) return
        if (ActiveCallService.isRunning) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !isAppInForeground) {
            return
        }
        val intent = Intent(context, ActiveCallService::class.java).apply {
            action = ActiveCallService.ACTION_START_CALL
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }.onFailure {
            Logger.w("CallManager", "Could not start ActiveCallService", it)
        }
    }

    private fun updateCallServiceNotification() {
        if (!ActiveCallService.isRunning) return
        val intent = Intent(context, ActiveCallService::class.java).apply {
            action = ActiveCallService.ACTION_UPDATE_CALL
        }
        runCatching { context.startService(intent) }
    }

    private fun stopForegroundCallService() {
        runCatching {
            context.stopService(Intent(context, ActiveCallService::class.java))
        }
    }
}
