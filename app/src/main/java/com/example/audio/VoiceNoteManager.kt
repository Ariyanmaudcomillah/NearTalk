package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class RecordedVoiceNote(
    val messageId: String,
    val filePath: String,
    val durationMs: Long,
)

data class PendingVoiceDraft(
    val messageId: String,
    val rawPcmSamples: ShortArray,
    val durationMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PendingVoiceDraft) return false
        return messageId == other.messageId &&
            durationMs == other.durationMs &&
            rawPcmSamples.size == other.rawPcmSamples.size
    }

    override fun hashCode(): Int =
        31 * messageId.hashCode() + durationMs.hashCode()
}

class VoiceNoteManager(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingDurationMs = MutableStateFlow(0L)
    val recordingDurationMs: StateFlow<Long> = _recordingDurationMs.asStateFlow()

    private val _recordingAmplitude = MutableStateFlow(0f)
    val recordingAmplitude: StateFlow<Float> = _recordingAmplitude.asStateFlow()

    private val _pendingDraft = MutableStateFlow<PendingVoiceDraft?>(null)
    val pendingDraft: StateFlow<PendingVoiceDraft?> = _pendingDraft.asStateFlow()

    private val _isPreviewPlaying = MutableStateFlow(false)
    val isPreviewPlaying: StateFlow<Boolean> = _isPreviewPlaying.asStateFlow()

    private val _playingMessageId = MutableStateFlow<String?>(null)
    val playingMessageId: StateFlow<String?> = _playingMessageId.asStateFlow()

    private val _playbackProgressFraction = MutableStateFlow(0f)
    val playbackProgressFraction: StateFlow<Float> = _playbackProgressFraction.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private var pcmRecorder: AudioRecorder? = null
    private val capturedChunks = mutableListOf<ShortArray>()
    private val pcmLock = Any()
    private var recordingMessageId: String? = null
    private var recordingStartedAtMs = 0L
    private var recorderTickerJob: Job? = null

    private var mediaPlayer: MediaPlayer? = null
    private var pcmPlaybackTrack: AudioTrack? = null
    private var pcmPlaybackJob: Job? = null
    private var playbackTickerJob: Job? = null

    fun startRecording(): Boolean {
        if (_isRecording.value) return false
        stopPlayback()
        discardDraft()

        return try {
            val messageId = UUID.randomUUID().toString()
            synchronized(pcmLock) {
                capturedChunks.clear()
            }
            val recorder = AudioRecorder(
                sampleRate = Constants.AUDIO_SAMPLE_RATE_HZ,
                frameSamples = Constants.AUDIO_FRAME_SAMPLES,
                preferVoiceCommunication = false,
            )

            recordingMessageId = messageId
            recordingStartedAtMs = System.currentTimeMillis()
            _isRecording.value = true
            _recordingDurationMs.value = 0L
            _recordingAmplitude.value = 0f

            recorder.start(
                onFrameCaptured = { frame, rms ->
                    synchronized(pcmLock) {
                        // Cap max capture at ~120s (16kHz * 120s / 320 samples = 6000 frames)
                        if (capturedChunks.size < 6_000) {
                            capturedChunks.add(frame.copyOf())
                        }
                    }
                    _recordingAmplitude.value = rms.coerceIn(0f, 1f)
                },
                onError = { err ->
                    Logger.w("VoiceNote", "AudioRecord capture error", err)
                    scope.launch(Dispatchers.Main) {
                        cancelRecording()
                    }
                },
            )
            pcmRecorder = recorder

            recorderTickerJob?.cancel()
            recorderTickerJob = scope.launch(Dispatchers.Main) {
                while (isActive && _isRecording.value) {
                    delay(80L)
                    val elapsed = (System.currentTimeMillis() - recordingStartedAtMs).coerceAtLeast(0L)
                    _recordingDurationMs.value = elapsed
                    if (elapsed >= 120_000L) {
                        finishRecordingToDraft()
                        break
                    }
                }
            }
            true
        } catch (e: Exception) {
            Logger.w("VoiceNote", "Unable to start PCM recording", e)
            cancelRecording()
            false
        }
    }

    fun finishRecordingToDraft(): PendingVoiceDraft? {
        if (!_isRecording.value) return null
        recorderTickerJob?.cancel()
        recorderTickerJob = null
        val elapsed = (System.currentTimeMillis() - recordingStartedAtMs).coerceAtLeast(0L)
        val msgId = recordingMessageId

        runCatching { pcmRecorder?.stop() }
        pcmRecorder = null
        recordingMessageId = null
        _isRecording.value = false
        _recordingDurationMs.value = 0L
        _recordingAmplitude.value = 0f

        val combined = synchronized(pcmLock) {
            val total = capturedChunks.sumOf { it.size }
            val out = ShortArray(total)
            var pos = 0
            for (chunk in capturedChunks) {
                chunk.copyInto(out, pos)
                pos += chunk.size
            }
            capturedChunks.clear()
            out
        }

        if (msgId == null || combined.size < Constants.AUDIO_SAMPLE_RATE_HZ / 3 || elapsed < 350L) {
            return null
        }

        val draft = PendingVoiceDraft(
            messageId = msgId,
            rawPcmSamples = combined,
            durationMs = elapsed,
        )
        _pendingDraft.value = draft
        return draft
    }

    fun toggleDraftPreview() {
        val draft = _pendingDraft.value ?: return
        if (_isPreviewPlaying.value) {
            stopPreviewPlayback()
            return
        }
        stopPlayback()
        pcmPlaybackJob?.cancel()
        pcmPlaybackJob = scope.launch(Dispatchers.Default) {
            _isPreviewPlaying.value = true
            try {
                playPcmSamplesBlocking(
                    samples = draft.rawPcmSamples,
                    sampleRate = Constants.AUDIO_SAMPLE_RATE_HZ,
                    speed = 1.0f,
                    onProgress = {},
                )
            } finally {
                _isPreviewPlaying.value = false
            }
        }
    }

    fun stopPreviewPlayback() {
        pcmPlaybackJob?.cancel()
        pcmPlaybackJob = null
        runCatching { pcmPlaybackTrack?.stop() }
        runCatching { pcmPlaybackTrack?.release() }
        pcmPlaybackTrack = null
        _isPreviewPlaying.value = false
    }

    suspend fun finalizeDraftToSend(): RecordedVoiceNote? = withContext(Dispatchers.Default) {
        val draft = _pendingDraft.value ?: return@withContext null
        stopPreviewPlayback()
        _pendingDraft.value = null

        val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
        val outFile = File(mediaDir, "${draft.messageId}.m4a")
        val encoded = OpusVoiceNoteCodec.encodePcmToOpusFile(
            pcmSamples = draft.rawPcmSamples,
            outputFile = outFile,
            sampleRate = Constants.AUDIO_SAMPLE_RATE_HZ,
        )
        if (!encoded) {
            runCatching { outFile.delete() }
            return@withContext null
        }
        val finalDurationMs = (draft.rawPcmSamples.size * 1000L / Constants.AUDIO_SAMPLE_RATE_HZ).coerceAtLeast(draft.durationMs)
        RecordedVoiceNote(
            messageId = draft.messageId,
            filePath = outFile.absolutePath,
            durationMs = finalDurationMs,
        )
    }

    fun discardDraft() {
        stopPreviewPlayback()
        _pendingDraft.value = null
    }

    fun cancelRecording() {
        recorderTickerJob?.cancel()
        recorderTickerJob = null
        runCatching { pcmRecorder?.stop() }
        pcmRecorder = null
        synchronized(pcmLock) {
            capturedChunks.clear()
        }
        recordingMessageId = null
        _isRecording.value = false
        _recordingDurationMs.value = 0L
        _recordingAmplitude.value = 0f
    }

    fun togglePlayback(messageId: String, filePath: String) {
        if (_playingMessageId.value == messageId) {
            stopPlayback()
            return
        }
        stopPlayback()
        stopPreviewPlayback()
        val file = File(filePath)
        if (!file.exists()) return

        if (OpusVoiceNoteCodec.isNearTalkOpusFile(file)) {
            _playingMessageId.value = messageId
            _playbackProgressFraction.value = 0f
            pcmPlaybackJob = scope.launch(Dispatchers.IO) {
                val decoded = OpusVoiceNoteCodec.decodeOpusFileToPcm(file)
                if (decoded == null || decoded.pcmSamples.isEmpty()) {
                    _playingMessageId.value = null
                    _playbackProgressFraction.value = 0f
                    return@launch
                }
                try {
                    playPcmSamplesBlocking(
                        samples = decoded.pcmSamples,
                        sampleRate = decoded.sampleRate,
                        speed = _playbackSpeed.value,
                        onProgress = { frac -> _playbackProgressFraction.value = frac },
                    )
                } finally {
                    if (_playingMessageId.value == messageId) {
                        _playingMessageId.value = null
                        _playbackProgressFraction.value = 0f
                    }
                }
            }
            return
        }

        // Legacy MPEG-4 / AAC playback path
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stopPlayback() }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    true
                }
                prepare()
                runCatching {
                    playbackParams = playbackParams.setSpeed(_playbackSpeed.value)
                }
                start()
            }
            mediaPlayer = mp
            _playingMessageId.value = messageId
            _playbackProgressFraction.value = 0f

            playbackTickerJob?.cancel()
            playbackTickerJob = scope.launch(Dispatchers.Main) {
                while (isActive && _playingMessageId.value == messageId) {
                    val dur = mp.duration.coerceAtLeast(1)
                    val pos = mp.currentPosition.coerceIn(0, dur)
                    _playbackProgressFraction.value = pos.toFloat() / dur.toFloat()
                    delay(80L)
                }
            }
        }.onFailure {
            Logger.w("VoiceNote", "Playback failed", it)
            stopPlayback()
        }
    }

    private fun playPcmSamplesBlocking(
        samples: ShortArray,
        sampleRate: Int,
        speed: Float,
        onProgress: (Float) -> Unit,
    ) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(3200)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        pcmPlaybackTrack = track
        runCatching {
            track.playbackParams = track.playbackParams.setSpeed(speed.coerceIn(0.5f, 2.5f))
        }
        track.play()
        try {
            val chunk = 640
            var offset = 0
            while (offset < samples.size && pcmPlaybackJob?.isActive == true) {
                val count = minOf(chunk, samples.size - offset)
                val written = track.write(samples, offset, count)
                if (written <= 0) break
                offset += written
                onProgress((offset.toFloat() / samples.size.toFloat()).coerceIn(0f, 1f))
            }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
            if (pcmPlaybackTrack === track) pcmPlaybackTrack = null
        }
    }

    fun cyclePlaybackSpeed() {
        val next = when (_playbackSpeed.value) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _playbackSpeed.value = next
        runCatching {
            pcmPlaybackTrack?.let { tr ->
                if (tr.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    tr.playbackParams = tr.playbackParams.setSpeed(next)
                }
            }
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    mp.playbackParams = mp.playbackParams.setSpeed(next)
                }
            }
        }
    }

    fun stopPlayback() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        pcmPlaybackJob?.cancel()
        pcmPlaybackJob = null
        runCatching { pcmPlaybackTrack?.stop() }
        runCatching { pcmPlaybackTrack?.release() }
        pcmPlaybackTrack = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        _playingMessageId.value = null
        _playbackProgressFraction.value = 0f
    }

    companion object {
        fun saveReceivedVoiceNoteBytes(context: Context, messageId: String, bytes: ByteArray): String? {
            if (bytes.isEmpty() || bytes.size > Constants.MAX_VOICE_NOTE_BYTES) return null
            return try {
                val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
                val outFile = File(mediaDir, "$messageId.m4a")
                outFile.writeBytes(bytes)
                outFile.absolutePath
            } catch (e: Exception) {
                Logger.w("VoiceNote", "Failed saving received voice note", e)
                null
            }
        }
    }
}
