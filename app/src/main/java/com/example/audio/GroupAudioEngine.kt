package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Process
import com.example.bluetooth.PacketType
import com.example.core.ConnectionManager
import com.example.core.DeviceIdentityManager
import com.example.core.PermissionManager
import com.example.data.repository.DeviceRepository
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

object PcmAudioMixer {
    fun mixPcmFrames(frames: List<ShortArray>, frameSamples: Int = Constants.AUDIO_FRAME_SAMPLES): ShortArray {
        val out = ShortArray(frameSamples)
        if (frames.isEmpty()) return out
        for (i in 0 until frameSamples) {
            var sum = 0
            for (frame in frames) {
                if (i < frame.size) {
                    sum += frame[i].toInt()
                }
            }
            out[i] = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun mixGroupAndWalkieFrames(
        groupFrames: List<ShortArray>,
        walkieFrames: List<ShortArray>,
        frameSamples: Int = Constants.AUDIO_FRAME_SAMPLES,
        groupDuckFactor: Float = 0.55f,
    ): ShortArray {
        if (walkieFrames.isEmpty()) return mixPcmFrames(groupFrames, frameSamples)
        if (groupFrames.isEmpty()) return mixPcmFrames(walkieFrames, frameSamples)
        val out = ShortArray(frameSamples)
        for (i in 0 until frameSamples) {
            var sum = 0f
            for (frame in groupFrames) {
                if (i < frame.size) {
                    sum += frame[i] * groupDuckFactor
                }
            }
            for (frame in walkieFrames) {
                if (i < frame.size) {
                    sum += frame[i]
                }
            }
            out[i] = sum.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}

data class WalkieSpeakerInfo(
    val senderId: String,
    val senderName: String,
    val lastPacketAt: Long,
)

/**
 * Handles Chat-based Push-to-Talk Walkie-Talkie inside 1-to-1 and group text conversations
 * (half-duplex live speaker broadcast over connected BT/Wi-Fi/mesh peers with shared voice effects).
 */
class GroupAudioEngine(
    private val context: Context,
    private val connectionManager: ConnectionManager,
    private val identityManager: DeviceIdentityManager,
    private val permissionManager: PermissionManager,
    private val audioSessionManager: AudioSessionManager,
    private val callManager: CallManager,
    private val scope: CoroutineScope,
    @Suppress("unused")
    private val deviceRepository: DeviceRepository? = null,
) {
    private val _isWalkieTransmitting = MutableStateFlow(false)
    val isWalkieTransmitting: StateFlow<Boolean> = _isWalkieTransmitting.asStateFlow()

    private val _walkieTargetId = MutableStateFlow<String?>(null)
    val walkieTargetId: StateFlow<String?> = _walkieTargetId.asStateFlow()

    private val _activeWalkieSpeaker = MutableStateFlow<WalkieSpeakerInfo?>(null)
    val activeWalkieSpeaker: StateFlow<WalkieSpeakerInfo?> = _activeWalkieSpeaker.asStateFlow()

    private val _walkieMicLevel = MutableStateFlow(0f)
    val walkieMicLevel: StateFlow<Float> = _walkieMicLevel.asStateFlow()

    private val _walkieFeedbackMessage = MutableStateFlow<String?>(null)
    val walkieFeedbackMessage: StateFlow<String?> = _walkieFeedbackMessage.asStateFlow()

    private val walkieEncoder = OpusEncoder()
    private val walkieRecorder = AudioRecorder(preferVoiceCommunication = false)
    private val walkieSeq = AtomicInteger(
        ((System.currentTimeMillis() / 10L) and 0x0FFFFFFF).toInt().coerceAtLeast(1),
    )

    @Volatile
    private var walkieTxFailureStreak: Int = 0

    @Volatile
    private var cachedProfile = identityManager.cachedProfile

    private val mixerRunning = AtomicBoolean(false)
    private val walkieAudioStarted = AtomicBoolean(false)

    @Volatile
    private var mixerThread: Thread? = null

    private data class RemoteAudioStream(
        val senderId: String,
        val senderName: String,
        val decoder: OpusDecoder = OpusDecoder(),
        val jitterBuffer: JitterBuffer = JitterBuffer(),
        @Volatile var lastSeenMs: Long = System.currentTimeMillis(),
    )

    private val walkieRemoteStreams = ConcurrentHashMap<String, RemoteAudioStream>()
    private val seenWalkieAudioKeys = ConcurrentHashMap.newKeySet<String>()

    init {
        scope.launch {
            identityManager.userProfile.collect { cachedProfile = it }
        }

        scope.launch {
            try {
                connectionManager.inboundAudioPackets.collect { packet ->
                    if (packet.type == PacketType.WALKIE_TALKIE_AUDIO) {
                        handleIncomingWalkiePacket(packet.senderId, packet.payload)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Logger.w("GroupAudio", "Walkie audio packet collector stopped", e)
            }
        }

        scope.launch {
            while (isActive) {
                delay(400L)
                runCatching {
                    val now = System.currentTimeMillis()
                    walkieRemoteStreams.entries.removeIf { now - it.value.lastSeenMs > 1_200L }
                    val activeWalkie = _activeWalkieSpeaker.value
                    if (activeWalkie != null && now - activeWalkie.lastPacketAt > 1_050L) {
                        _activeWalkieSpeaker.value = null
                    }
                    if (walkieRemoteStreams.isEmpty() &&
                        (mixerRunning.get() || mixerThread != null || walkieAudioStarted.get())
                    ) {
                        stopMixerPlayback()
                    }
                }
            }
        }
    }

    private fun currentProfileSync() =
        if (cachedProfile.deviceId.isNotBlank()) cachedProfile else identityManager.cachedProfile

    fun clearWalkieFeedback() {
        _walkieFeedbackMessage.value = null
    }

    private fun isPrivateCallBlockingWalkie(): Boolean {
        val st = callManager.callInfo.value.callState
        return st == CallState.ACTIVE ||
            st == CallState.MUTED ||
            st == CallState.CONNECTING ||
            st == CallState.OUTGOING ||
            st == CallState.INCOMING ||
            st == CallState.ENDING
    }

    fun startWalkieTransmit(conversationId: String): Boolean {
        _walkieFeedbackMessage.value = null
        val isBn = currentProfileSync().appLanguage == com.example.util.AppLanguage.BENGALI
        if (!permissionManager.hasRecordAudioPermission()) {
            _walkieFeedbackMessage.value = if (isBn) {
                "ওয়াকি-টকি ব্যবহার করতে মাইক্রোফোন অনুমতি দিন।"
            } else {
                "Microphone permission is required for Walkie-Talkie."
            }
            return false
        }
        if (isPrivateCallBlockingWalkie()) {
            _walkieFeedbackMessage.value = if (isBn) {
                "ওয়াকি-টকি চালাতে আগে ১-টু-১ ভয়েস/ভিডিও কল শেষ করুন।"
            } else {
                "End the active voice/video call first to use Walkie-Talkie."
            }
            return false
        }
        val canReachTarget = if (conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.connectedPeers.value.isNotEmpty() ||
                connectionManager.meshReachablePeers.value.isNotEmpty()
        } else {
            connectionManager.isPeerReachableDirectOrMesh(conversationId) ||
                connectionManager.connectedPeers.value.isNotEmpty()
        }
        if (!canReachTarget) {
            _walkieFeedbackMessage.value = if (isBn) {
                "ওয়াকি-টকি চালাতে আগে এই বন্ধুর সাথে যুক্ত হোন।"
            } else {
                "Connect to this friend nearby first to use Walkie-Talkie."
            }
            return false
        }
        if (_isWalkieTransmitting.value) return true

        walkieRemoteStreams.clear()
        stopMixerPlayback()

        walkieTxFailureStreak = 0
        _walkieTargetId.value = conversationId
        _isWalkieTransmitting.value = true
        walkieEncoder.reset()

        walkieRecorder.setMuted(false)
        walkieRecorder.start(
            onFrameCaptured = { pcm, rms ->
                sendWalkiePcmFrame(pcm, rms)
            },
            onError = { err ->
                Logger.w("GroupAudio", "Walkie-Talkie mic error", err)
                _walkieFeedbackMessage.value = formatWalkieMicErrorMessage(err)
                stopWalkieTransmitInternal(playStopChirp = false)
            },
            onStarted = {
                if (_isWalkieTransmitting.value) {
                    playWalkieChirp(start = true)
                }
            },
        )
        return true
    }

    private fun sendWalkiePcmFrame(pcm: ShortArray, rms: Float) {
        if (!_isWalkieTransmitting.value) return
        _walkieMicLevel.value = rms
        val encoded = walkieEncoder.encode(pcm) ?: return
        val seq = walkieSeq.getAndIncrement()
        val audioPkt = AudioPacket(
            sequence = seq,
            timestampMs = System.currentTimeMillis(),
            opusPayload = encoded,
        ).encode()

        val profile = currentProfileSync()
        val localId = profile.deviceId
            .ifBlank { connectionManager.localDeviceIdOrNull().orEmpty() }
            .ifBlank { "local" }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }

        val targetTag = _walkieTargetId.value ?: return
        val taggedPayload = wrapMeshAudioTag(
            targetTag = targetTag,
            originSenderId = localId,
            originSenderName = localName,
            ttl = Constants.MESH_DEFAULT_TTL,
            hopCount = 0,
            payload = audioPkt,
        )
        val sent = if (targetTag.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            connectionManager.broadcastWalkieAudioPacket(taggedPayload)
        } else {
            connectionManager.sendWalkieAudioPacket(targetTag, taggedPayload)
        }

        if (sent) {
            walkieTxFailureStreak = 0
        } else {
            walkieTxFailureStreak++
            if (walkieTxFailureStreak == 30) {
                val isBn = profile.appLanguage == com.example.util.AppLanguage.BENGALI
                _walkieFeedbackMessage.value = if (isBn) {
                    "অপর ফোনে ওয়াকি-টকি অডিও পাঠানো যাচ্ছে না — সংযোগ পরীক্ষা করুন।"
                } else {
                    "Could not deliver Walkie-Talkie audio — check peer connection."
                }
            }
        }
    }

    fun stopWalkieTransmit() {
        stopWalkieTransmitInternal(playStopChirp = true)
    }

    private fun stopWalkieTransmitInternal(playStopChirp: Boolean) {
        if (!_isWalkieTransmitting.value) return
        _isWalkieTransmitting.value = false
        _walkieMicLevel.value = 0f
        walkieTxFailureStreak = 0
        if (walkieRecorder.isActiveRecording) {
            walkieRecorder.stop(waitForExit = false)
        }
        if (playStopChirp) {
            playWalkieChirp(start = false)
        }
    }

    private fun formatWalkieMicErrorMessage(err: Throwable): String {
        val bn = currentProfileSync().appLanguage == com.example.util.AppLanguage.BENGALI
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
        val sysMuted = runCatching { am?.isMicrophoneMute == true }.getOrDefault(false)
        val detail = err.message?.takeIf { it.isNotBlank() }?.take(120)
        val suffix = buildString {
            if (sysMuted) append(" [Mic muted in OS]")
            if (!detail.isNullOrBlank()) append(" ($detail)")
        }
        return if (bn) {
            "মাইক্রোফোন চালু করা যায়নি; অন্য কোনো অ্যাপ বা সিস্টেম প্রাইভেসি মাইক ব্লক করছে কিনা দেখুন$suffix।"
        } else {
            "Could not access microphone for Walkie-Talkie$suffix."
        }
    }

    fun stopAll() {
        stopWalkieTransmit()
        walkieRemoteStreams.clear()
        stopMixerPlayback()
    }

    internal fun handleIncomingWalkiePacket(lastHopPeerId: String, rawPayload: ByteArray) {
        val callState = callManager.callInfo.value.callState
        if (callState == CallState.ACTIVE ||
            callState == CallState.MUTED ||
            callState == CallState.CONNECTING
        ) {
            return
        }
        val localId = currentProfileSync().deviceId
            .ifBlank { connectionManager.localDeviceIdOrNull().orEmpty() }
        val directPeerName = connectionManager.connectedPeers.value
            .firstOrNull { it.deviceId == lastHopPeerId }?.displayName ?: "Friend"
        val envelope = unwrapMeshAudioTag(rawPayload, lastHopPeerId, directPeerName) ?: return
        if (localId.isNotBlank() && envelope.originSenderId == localId) return

        val pkt = AudioPacket.decode(envelope.payload) ?: return
        val dedupeKey = "${envelope.originSenderId}#${pkt.sequence}#${pkt.timestampMs / 1000L}"
        if (!seenWalkieAudioKeys.add(dedupeKey)) return
        if (seenWalkieAudioKeys.size > 1200) seenWalkieAudioKeys.clear()

        val isGroupTarget = envelope.targetTag.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
        val isForLocalPeer = localId.isNotBlank() && envelope.targetTag == localId
        if (!isForLocalPeer && envelope.ttl > 1 &&
            connectionManager.connectedPeers.value.any { it.deviceId != lastHopPeerId }
        ) {
            val relayed = wrapMeshAudioTag(
                targetTag = envelope.targetTag,
                originSenderId = envelope.originSenderId,
                originSenderName = envelope.originSenderName,
                ttl = envelope.ttl - 1,
                hopCount = envelope.hopCount + 1,
                payload = envelope.payload,
            )
            if (isGroupTarget) {
                connectionManager.broadcastWalkieAudioPacket(relayed, excludePeerId = lastHopPeerId)
            } else {
                connectionManager.sendWalkieAudioPacket(envelope.targetTag, relayed)
            }
        }

        val isDirectOneToOne = !isGroupTarget && envelope.hopCount == 0
        val acceptDirectFallback = isDirectOneToOne &&
            (localId.isBlank() || !connectionManager.isPeerReachableDirectOrMesh(envelope.targetTag))
        if (!isGroupTarget && !isForLocalPeer && envelope.targetTag != lastHopPeerId && !acceptDirectFallback) {
            return
        }

        val nowMs = System.currentTimeMillis()
        val stream = walkieRemoteStreams.getOrPut(envelope.originSenderId) {
            RemoteAudioStream(senderId = envelope.originSenderId, senderName = envelope.originSenderName)
        }
        stream.lastSeenMs = nowMs
        stream.jitterBuffer.push(pkt)
        _activeWalkieSpeaker.value = WalkieSpeakerInfo(
            senderId = envelope.originSenderId,
            senderName = envelope.originSenderName,
            lastPacketAt = nowMs,
        )
        if (!mixerRunning.get()) {
            walkieAudioStarted.set(true)
            audioSessionManager.startMediaRadioSession()
            ensureMixerPlaybackStarted()
        }
    }

    private fun ensureMixerPlaybackStarted() {
        if (!mixerRunning.compareAndSet(false, true)) return
        val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var track: AudioTrack? = null
            try {
                val sampleRate = Constants.AUDIO_SAMPLE_RATE_HZ
                val frameSamples = Constants.AUDIO_FRAME_SAMPLES
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(maxOf(minBuf, frameSamples * 2 * 6))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                if (track.state != AudioTrack.STATE_INITIALIZED) return@Thread
                track.setVolume(AudioTrack.getMaxVolume())
                track.play()

                val silence = ShortArray(frameSamples)
                while (mixerRunning.get()) {
                    val startNs = System.nanoTime()
                    val walkieFrames = mutableListOf<ShortArray>()
                    for (stream in walkieRemoteStreams.values) {
                        when (val res = stream.jitterBuffer.pop()) {
                            is JitterBuffer.PopResult.Frame -> {
                                stream.decoder.decode(res.packet.opusPayload)?.let { walkieFrames += it }
                            }
                            JitterBuffer.PopResult.PacketLoss -> walkieFrames += stream.decoder.concealLoss()
                            JitterBuffer.PopResult.Buffering -> Unit
                        }
                    }

                    val mixed = if (walkieFrames.isEmpty()) {
                        silence
                    } else {
                        PcmAudioMixer.mixPcmFrames(walkieFrames, frameSamples)
                    }
                    track.write(mixed, 0, mixed.size, AudioTrack.WRITE_BLOCKING)
                    if (walkieFrames.isEmpty()) {
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        val sleepMs = Constants.AUDIO_FRAME_DURATION_MS - elapsedMs
                        if (sleepMs > 1L) Thread.sleep(sleepMs)
                    }
                }
            } catch (_: InterruptedException) {
                // Normal shutdown
            } catch (e: Throwable) {
                Logger.w("GroupAudio", "Walkie playback error", e)
            } finally {
                mixerRunning.set(false)
                runCatching {
                    if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                }
                runCatching { track?.release() }
            }
        }, "NearTalk-WalkieAudioMixer")
        mixerThread = thread
        thread.start()
    }

    private fun stopMixerPlayback() {
        val wasRunning = mixerRunning.getAndSet(false)
        val thread = mixerThread
        val wasAudioStarted = walkieAudioStarted.getAndSet(false)
        if (!wasRunning && thread == null && !wasAudioStarted) return
        thread?.interrupt()
        if (thread != null && thread !== Thread.currentThread()) {
            runCatching { thread.join(350L) }
        }
        mixerThread = null
        audioSessionManager.endMediaRadioSession()
    }

    private fun playWalkieChirp(start: Boolean) {
        scope.launch {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
                tg.startTone(
                    if (start) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_ACK,
                    90,
                )
                delay(140L)
                tg.release()
            }
        }
    }

    internal data class MeshAudioEnvelope(
        val targetTag: String,
        val originSenderId: String,
        val originSenderName: String,
        val ttl: Int,
        val hopCount: Int,
        val payload: ByteArray,
    )

    internal fun wrapMeshAudioTag(
        targetTag: String,
        originSenderId: String,
        originSenderName: String,
        ttl: Int,
        hopCount: Int,
        payload: ByteArray,
    ): ByteArray {
        val tagB = targetTag.toByteArray(Charsets.UTF_8)
        val origIdB = originSenderId.toByteArray(Charsets.UTF_8)
        val origNameB = originSenderName.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(24 + tagB.size + origIdB.size + origNameB.size + payload.size)
            .putInt(MESH_AUDIO_MAGIC)
            .putInt(ttl)
            .putInt(hopCount)
            .putInt(tagB.size).put(tagB)
            .putInt(origIdB.size).put(origIdB)
            .putInt(origNameB.size).put(origNameB)
            .put(payload)
            .array()
    }

    internal fun unwrapMeshAudioTag(
        bytes: ByteArray,
        fallbackSenderId: String = "",
        fallbackSenderName: String = "",
    ): MeshAudioEnvelope? = runCatching {
        val bb = ByteBuffer.wrap(bytes)
        if (bb.remaining() >= 4 && bb.int == MESH_AUDIO_MAGIC) {
            val ttl = bb.int
            val hop = bb.int
            val tagLen = bb.int
            require(tagLen in 1..256)
            val tag = ByteArray(tagLen).also { bb.get(it) }.toString(Charsets.UTF_8)
            val idLen = bb.int
            require(idLen in 1..128)
            val origId = ByteArray(idLen).also { bb.get(it) }.toString(Charsets.UTF_8)
            val nameLen = bb.int
            require(nameLen in 0..128)
            val origName = if (nameLen > 0) ByteArray(nameLen).also { bb.get(it) }.toString(Charsets.UTF_8) else fallbackSenderName
            val rest = ByteArray(bb.remaining()).also { bb.get(it) }
            return@runCatching MeshAudioEnvelope(tag, origId, origName, ttl, hop, rest)
        }
        bb.rewind()
        val tagLen = bb.int
        if (tagLen !in 1..256 || bb.remaining() <= tagLen) return@runCatching null
        val tag = ByteArray(tagLen).also { bb.get(it) }.toString(Charsets.UTF_8)
        val rest = ByteArray(bb.remaining()).also { bb.get(it) }
        MeshAudioEnvelope(tag, fallbackSenderId, fallbackSenderName, ttl = 1, hopCount = 1, payload = rest)
    }.getOrNull()

    private companion object {
        const val MESH_AUDIO_MAGIC = 0x4E544D31 // "NTM1"
    }
}
