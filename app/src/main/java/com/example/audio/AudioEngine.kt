package com.example.audio

import com.example.bluetooth.PacketType
import com.example.core.ConnectionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Coordinates the full-duplex voice pipeline:
 * Mic -> AudioRecord -> OpusEncoder -> AudioPacketizer -> BluetoothTransport
 * Remote BluetoothTransport -> AudioDepacketizer -> JitterBuffer -> OpusDecoder -> AudioTrack -> Speaker
 */
class AudioEngine(
    private val connectionManager: ConnectionManager,
    private val audioSessionManager: AudioSessionManager,
    private val scope: CoroutineScope,
) {
    private val opusEncoder = OpusEncoder()
    private val opusDecoder = OpusDecoder()
    private val jitterBuffer = JitterBuffer()
    private val audioRecorder = AudioRecorder()
    private val audioPlayer = AudioPlayer()

    private val isRunning = AtomicBoolean(false)
    private val frameSequence = AtomicInteger(0)
    private var inboundJob: Job? = null

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    fun start(
        targetPeerId: String,
        speakerEnabled: Boolean,
        initiallyMuted: Boolean,
        onAudioFailure: (String) -> Unit,
    ) {
        if (targetPeerId.isBlank()) {
            onAudioFailure("Invalid call peer.")
            return
        }
        if (!isRunning.compareAndSet(false, true)) return
        Logger.i("AudioEngine", "Starting full-duplex Opus audio engine for peer=$targetPeerId")

        frameSequence.set(0)
        opusEncoder.reset()
        opusDecoder.reset()
        jitterBuffer.clear()
        audioRecorder.setMuted(initiallyMuted)

        audioSessionManager.startVoiceSession(speakerEnabled)

        inboundJob = scope.launch {
            connectionManager.inboundAudioPackets.collect { packet ->
                if (packet.type != PacketType.AUDIO_PACKET || packet.senderId != targetPeerId) return@collect
                val audioPacket = AudioPacket.decode(packet.payload) ?: return@collect
                jitterBuffer.push(audioPacket)
            }
        }

        audioPlayer.start(
            jitterBuffer = jitterBuffer,
            opusDecoder = opusDecoder,
            onError = { err ->
                if (isRunning.get()) {
                    stop()
                    onAudioFailure(err.message ?: "Audio playback failed.")
                }
            },
        )

        audioRecorder.start(
            onFrameCaptured = { pcm, rms ->
                _micLevel.value = rms
                // Adapt Opus bitrate dynamically to this peer's measured link throughput
                opusEncoder.setTargetBitrate(connectionManager.measuredBitrateBpsForPeer(targetPeerId))
                val opusBytes = opusEncoder.encode(pcm) ?: return@start
                val packet = AudioPacket(
                    sequence = frameSequence.getAndIncrement(),
                    timestampMs = System.currentTimeMillis(),
                    opusPayload = opusBytes,
                )
                connectionManager.sendAudioPacketToPeer(targetPeerId, packet.encode())
            },
            onError = { err ->
                if (isRunning.get()) {
                    stop()
                    onAudioFailure(err.message ?: "Microphone capture failed.")
                }
            },
        )
    }

    fun setMuted(muted: Boolean) {
        audioRecorder.setMuted(muted)
        if (muted) _micLevel.value = 0f
    }

    fun setSpeakerphone(enabled: Boolean) {
        audioSessionManager.setSpeakerphone(enabled)
    }

    fun stop() {
        if (!isRunning.compareAndSet(true, false)) return
        Logger.i("AudioEngine", "Stopping audio engine and releasing all resources")
        inboundJob?.cancel()
        inboundJob = null
        audioRecorder.stop()
        audioPlayer.stop()
        jitterBuffer.clear()
        audioSessionManager.endVoiceSession()
        _micLevel.value = 0f
    }
}
