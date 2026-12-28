package com.example.online

import android.content.Context
import android.media.AudioManager
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

class OnlineAudioCallManager(
    private val context: Context,
    private val repo: OnlineRepository,
    private val scope: CoroutineScope,
    private val onMediaReceived: (P2pMediaItem) -> Unit = {},
) {
    private val _state = MutableStateFlow(OnlineAudioCallState())
    val state: StateFlow<OnlineAudioCallState> = _state.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var mediaChannel: DataChannel? = null

    private var activeChatId: String? = null
    private var myUid: String? = null
    private var isRemoteDescriptionSet = false
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private val processedSignalIds = mutableSetOf<String>()
    private var offerSent = false

    // Incoming file reassembly buffers keyed by transferId
    private data class IncomingTransfer(
        val id: String,
        val senderId: String,
        val fileName: String,
        val mimeType: String,
        val isImage: Boolean,
        val out: ByteArrayOutputStream = ByteArrayOutputStream(),
    )
    private val incomingTransfers = mutableMapOf<String, IncomingTransfer>()

    private val mediaDir: File
        get() = File(context.cacheDir, "online_received").apply { mkdirs() }

    fun start(chatId: String, myUid: String, partnerUid: String) {
        if (activeChatId == chatId && peerConnection != null) return
        stop()
        this.activeChatId = chatId
        this.myUid = myUid
        this.isRemoteDescriptionSet = false
        this.pendingRemoteCandidates.clear()
        this.processedSignalIds.clear()
        this.offerSent = false

        _state.value = OnlineAudioCallState(status = "connecting")
        try {
            ensureFactory()
            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            )
            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            }

            val pc = factory?.createPeerConnection(
                rtcConfig,
                object : PeerConnection.Observer {
                    override fun onIceCandidate(candidate: IceCandidate) {
                        val payload = JSONObject().apply {
                            put("sdpMid", candidate.sdpMid ?: "")
                            put("sdpMLineIndex", candidate.sdpMLineIndex)
                            put("sdp", candidate.sdp)
                        }.toString()
                        scope.launch {
                            repo.sendCallSignal(chatId, myUid, "ice", payload)
                        }
                    }

                    override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                        when (newState) {
                            PeerConnection.PeerConnectionState.CONNECTED ->
                                _state.update { it.copy(status = "connected", errorText = null) }
                            PeerConnection.PeerConnectionState.CONNECTING ->
                                _state.update { it.copy(status = "connecting") }
                            PeerConnection.PeerConnectionState.FAILED,
                            PeerConnection.PeerConnectionState.DISCONNECTED ->
                                _state.update { it.copy(status = "error", errorText = "Audio disconnected", isDataChannelOpen = false) }
                            else -> Unit
                        }
                    }

                    override fun onDataChannel(dc: DataChannel?) {
                        if (dc != null && dc.label() == "NT_MEDIA") {
                            attachMediaDataChannel(dc)
                        }
                    }

                    override fun onSignalingChange(s: PeerConnection.SignalingState?) = Unit
                    override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) = Unit
                    override fun onIceConnectionReceivingChange(b: Boolean) = Unit
                    override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) = Unit
                    override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) = Unit
                    override fun onAddStream(stream: MediaStream?) = Unit
                    override fun onRemoveStream(stream: MediaStream?) = Unit
                    override fun onRenegotiationNeeded() = Unit
                    override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) = Unit
                },
            )
            peerConnection = pc

            // Audio-only local track
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            }
            audioSource = factory?.createAudioSource(constraints)
            localAudioTrack = factory?.createAudioTrack("NT_AUDIO_$myUid", audioSource)
            localAudioTrack?.setEnabled(true)
            localAudioTrack?.let { track -> pc?.addTrack(track, listOf("NT_STREAM_$myUid")) }

            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = _state.value.isSpeakerOn

            // Deterministic caller election: smaller UID creates DataChannel + Offer
            if (myUid < partnerUid && !offerSent) {
                offerSent = true
                val init = DataChannel.Init().apply { ordered = true }
                pc?.createDataChannel("NT_MEDIA", init)?.let { attachMediaDataChannel(it) }
                createAndSendOffer(chatId, myUid)
            }
        } catch (e: Exception) {
            Log.e("OnlineAudioCall", "Failed to start WebRTC audio", e)
            _state.value = OnlineAudioCallState(status = "error", errorText = e.message)
        }
    }

    private fun attachMediaDataChannel(dc: DataChannel) {
        mediaChannel = dc
        dc.registerObserver(
            object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit

                override fun onStateChange() {
                    val open = dc.state() == DataChannel.State.OPEN
                    _state.update { it.copy(isDataChannelOpen = open) }
                }

                override fun onMessage(buffer: DataChannel.Buffer) {
                    if (buffer.binary) return
                    val bytes = ByteArray(buffer.data.remaining())
                    buffer.data.get(bytes)
                    handleIncomingMediaJson(String(bytes, Charsets.UTF_8))
                }
            },
        )
        _state.update { it.copy(isDataChannelOpen = dc.state() == DataChannel.State.OPEN) }
    }

    private fun handleIncomingMediaJson(raw: String) {
        runCatching {
            val json = JSONObject(raw)
            val kind = json.optString("kind")
            val id = json.optString("id")
            when (kind) {
                "meta" -> {
                    incomingTransfers[id] = IncomingTransfer(
                        id = id,
                        senderId = json.optString("senderId"),
                        fileName = json.optString("fileName").ifBlank { "file" },
                        mimeType = json.optString("mimeType").ifBlank { "application/octet-stream" },
                        isImage = json.optBoolean("isImage", false),
                    )
                }
                "chunk" -> {
                    val transfer = incomingTransfers[id] ?: return
                    val decoded = Base64.decode(json.optString("data"), Base64.NO_WRAP)
                    transfer.out.write(decoded)
                }
                "eof" -> {
                    val transfer = incomingTransfers.remove(id) ?: return
                    val safeName = transfer.fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
                    val file = File(mediaDir, "${transfer.id}_$safeName")
                    val allBytes = transfer.out.toByteArray()
                    file.writeBytes(allBytes)
                    val item = P2pMediaItem(
                        id = transfer.id,
                        senderId = transfer.senderId,
                        fileName = transfer.fileName,
                        mimeType = transfer.mimeType,
                        localPath = file.absolutePath,
                        sizeBytes = allBytes.size.toLong(),
                        isImage = transfer.isImage,
                        timestampMs = System.currentTimeMillis(),
                    )
                    scope.launch(Dispatchers.Main) { onMediaReceived(item) }
                }
            }
        }
    }

    fun sendMediaFile(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        isImage: Boolean,
        senderId: String,
    ): Result<P2pMediaItem> {
        val dc = mediaChannel
        if (dc == null || dc.state() != DataChannel.State.OPEN) {
            return Result.failure(IllegalStateException("P2P connection not ready yet. Wait for friend connection."))
        }
        if (bytes.size > 5 * 1024 * 1024) {
            return Result.failure(IllegalArgumentException("File too large (max 5 MB)."))
        }
        return runCatching {
            val id = "m_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            val localFile = File(mediaDir, "${id}_$safeName")
            localFile.writeBytes(bytes)

            val meta = JSONObject().apply {
                put("kind", "meta")
                put("id", id)
                put("senderId", senderId)
                put("fileName", fileName)
                put("mimeType", mimeType)
                put("isImage", isImage)
            }.toString()
            sendDcText(dc, meta)

            val chunkSize = 12 * 1024
            var offset = 0
            while (offset < bytes.size) {
                val end = (offset + chunkSize).coerceAtMost(bytes.size)
                val slice = bytes.copyOfRange(offset, end)
                val chunkMsg = JSONObject().apply {
                    put("kind", "chunk")
                    put("id", id)
                    put("data", Base64.encodeToString(slice, Base64.NO_WRAP))
                }.toString()
                sendDcText(dc, chunkMsg)
                offset = end
            }

            val eof = JSONObject().apply {
                put("kind", "eof")
                put("id", id)
            }.toString()
            sendDcText(dc, eof)

            P2pMediaItem(
                id = id,
                senderId = senderId,
                fileName = fileName,
                mimeType = mimeType,
                localPath = localFile.absolutePath,
                sizeBytes = bytes.size.toLong(),
                isImage = isImage,
                timestampMs = System.currentTimeMillis(),
            )
        }
    }

    private fun sendDcText(dc: DataChannel, text: String) {
        val raw = text.toByteArray(Charsets.UTF_8)
        dc.send(DataChannel.Buffer(ByteBuffer.wrap(raw), false))
    }

    fun onPermissionDenied() {
        _state.value = OnlineAudioCallState(status = "permission_denied")
    }

    fun handleIncomingSignals(signals: List<CallSignalDoc>) {
        val currentChatId = activeChatId ?: return
        val uid = myUid ?: return
        val pc = peerConnection ?: return

        for (sig in signals) {
            if (sig.id in processedSignalIds) continue
            processedSignalIds.add(sig.id)
            if (sig.senderId == uid) continue

            when (sig.type) {
                "offer" -> {
                    val sdp = SessionDescription(SessionDescription.Type.OFFER, sig.payload)
                    pc.setRemoteDescription(
                        SimpleSdpObserver(
                            onSetDone = {
                                isRemoteDescriptionSet = true
                                drainPendingCandidates(pc)
                                createAndSendAnswer(currentChatId, uid)
                            },
                        ),
                        sdp,
                    )
                }
                "answer" -> {
                    val sdp = SessionDescription(SessionDescription.Type.ANSWER, sig.payload)
                    pc.setRemoteDescription(
                        SimpleSdpObserver(
                            onSetDone = {
                                isRemoteDescriptionSet = true
                                drainPendingCandidates(pc)
                            },
                        ),
                        sdp,
                    )
                }
                "ice" -> {
                    runCatching {
                        val json = JSONObject(sig.payload)
                        val candidate = IceCandidate(
                            json.optString("sdpMid"),
                            json.optInt("sdpMLineIndex"),
                            json.optString("sdp"),
                        )
                        if (isRemoteDescriptionSet) {
                            pc.addIceCandidate(candidate)
                        } else {
                            pendingRemoteCandidates.add(candidate)
                        }
                    }
                }
            }
        }
    }

    private fun drainPendingCandidates(pc: PeerConnection) {
        val copy = pendingRemoteCandidates.toList()
        pendingRemoteCandidates.clear()
        copy.forEach { pc.addIceCandidate(it) }
    }

    private fun createAndSendOffer(chatId: String, uid: String) {
        val pc = peerConnection ?: return
        val mediaConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        pc.createOffer(
            SimpleSdpObserver(
                onCreateDone = { desc ->
                    pc.setLocalDescription(SimpleSdpObserver(), desc)
                    scope.launch { repo.sendCallSignal(chatId, uid, "offer", desc.description) }
                },
            ),
            mediaConstraints,
        )
    }

    private fun createAndSendAnswer(chatId: String, uid: String) {
        val pc = peerConnection ?: return
        val mediaConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        pc.createAnswer(
            SimpleSdpObserver(
                onCreateDone = { desc ->
                    pc.setLocalDescription(SimpleSdpObserver(), desc)
                    scope.launch { repo.sendCallSignal(chatId, uid, "answer", desc.description) }
                },
            ),
            mediaConstraints,
        )
    }

    fun toggleMute() {
        val next = !_state.value.isMuted
        localAudioTrack?.setEnabled(!next)
        _state.update { it.copy(isMuted = next) }
    }

    fun toggleSpeaker() {
        val next = !_state.value.isSpeakerOn
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = next
        _state.update { it.copy(isSpeakerOn = next) }
    }

    fun stop() {
        val oldChatId = activeChatId
        activeChatId = null
        myUid = null
        isRemoteDescriptionSet = false
        offerSent = false
        pendingRemoteCandidates.clear()
        processedSignalIds.clear()
        incomingTransfers.clear()

        runCatching { mediaChannel?.close() }
        runCatching { mediaChannel?.dispose() }
        mediaChannel = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null

        runCatching {
            audioManager.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
        }

        if (oldChatId != null) {
            scope.launch { repo.deleteCallSignals(oldChatId) }
        }
        _state.value = OnlineAudioCallState(status = "idle")
    }

    private fun ensureFactory() {
        if (factory != null) return
        val initOptions = PeerConnectionFactory.InitializationOptions.builder(context)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(initOptions)
        val adm = JavaAudioDeviceModule.builder(context).createAudioDeviceModule()
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .createPeerConnectionFactory()
        adm.release()
    }

    private class SimpleSdpObserver(
        private val onCreateDone: ((SessionDescription) -> Unit)? = null,
        private val onSetDone: (() -> Unit)? = null,
    ) : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) = onCreateDone?.invoke(sdp) ?: Unit
        override fun onSetSuccess() = onSetDone?.invoke() ?: Unit
        override fun onCreateFailure(error: String?) { Log.w("OnlineAudioCall", "SDP create failed: $error") }
        override fun onSetFailure(error: String?) { Log.w("OnlineAudioCall", "SDP set failed: $error") }
    }
}
