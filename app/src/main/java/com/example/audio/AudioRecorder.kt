package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import com.example.util.Constants
import com.example.util.Logger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

class AudioRecorder(
    private val sampleRate: Int = Constants.AUDIO_SAMPLE_RATE_HZ,
    private val frameSamples: Int = Constants.AUDIO_FRAME_SAMPLES,
    private val preferVoiceCommunication: Boolean = true,
) {
    private val isRecording = AtomicBoolean(false)
    private val isMuted = AtomicBoolean(false)
    private val sessionCounter = AtomicLong(0L)

    @Volatile
    private var captureThread: Thread? = null

    @Volatile
    private var activeRecord: AudioRecord? = null

    val isActiveRecording: Boolean
        get() = isRecording.get()

    fun setMuted(muted: Boolean) {
        isMuted.set(muted)
    }

    @SuppressLint("MissingPermission")
    fun start(
        onFrameCaptured: (pcmFrame: ShortArray, rmsLevel: Float) -> Unit,
        onError: (Throwable) -> Unit,
        onStarted: (() -> Unit)? = null,
    ) {
        val mySession = sessionCounter.incrementAndGet()
        isRecording.set(true)
        // Wake up any previous capture thread blocked in AudioRecord.read() immediately
        runCatching {
            val prevRec = activeRecord
            if (prevRec != null && prevRec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                prevRec.stop()
            }
        }
        val previousThread = captureThread

        val thread = Thread({
            // Wait off the UI thread if the previous AudioRecord handle is still releasing
            if (previousThread != null && previousThread !== Thread.currentThread()) {
                runCatching { previousThread.join(750L) }
            }
            if (!isRecording.get() || sessionCounter.get() != mySession) {
                return@Thread
            }

            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var record: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null
            var agc: AutomaticGainControl? = null

            try {
                val diagnosticErrors = mutableListOf<String>()
                var startedSession = openAndStartWorkingAudioRecord(mySession, diagnosticErrors)

                if (startedSession == null && sleepInterruptibly(140L, mySession)) {
                    startedSession = openAndStartWorkingAudioRecord(mySession, diagnosticErrors)
                }
                if (startedSession == null && sleepInterruptibly(280L, mySession)) {
                    startedSession = openAndStartWorkingAudioRecord(mySession, diagnosticErrors)
                }

                if (startedSession == null) {
                    if (!isRecording.get() || sessionCounter.get() != mySession) return@Thread
                    val summary = diagnosticErrors.distinct().takeLast(3).joinToString("; ")
                    throw IllegalStateException(
                        if (summary.isBlank()) "Microphone initialization failed"
                        else "Microphone init failed ($summary)",
                    )
                }

                record = startedSession.record
                activeRecord = record
                val hwSampleRate = startedSession.hardwareSampleRate
                val hwChannels = startedSession.channelCount
                val hwSource = startedSession.audioSource

                if (hwSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
                    val sessionId = record.audioSessionId
                    if (AcousticEchoCanceler.isAvailable()) {
                        aec = runCatching {
                            AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }
                    if (NoiseSuppressor.isAvailable()) {
                        ns = runCatching {
                            NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }
                    if (AutomaticGainControl.isAvailable()) {
                        agc = runCatching {
                            AutomaticGainControl.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }
                }

                // Notify caller only after AudioRecord opened and passed initial PCM read probe
                runCatching { onStarted?.invoke() }

                val hwFramePerChannel = ((hwSampleRate.toLong() * frameSamples) / sampleRate).toInt()
                    .coerceAtLeast(frameSamples)
                val hwReadSamples = hwFramePerChannel * hwChannels
                val hwBuffer = ShortArray(hwReadSamples)
                val monoBuffer = if (hwChannels > 1) ShortArray(hwFramePerChannel) else hwBuffer
                val outBuffer = if (hwSampleRate != sampleRate) ShortArray(frameSamples) else monoBuffer

                while (isRecording.get() && sessionCounter.get() == mySession) {
                    var offset = 0
                    while (offset < hwReadSamples && isRecording.get() && sessionCounter.get() == mySession) {
                        val read = record.read(hwBuffer, offset, hwReadSamples - offset)
                        if (read < 0) {
                            if (!isRecording.get() || sessionCounter.get() != mySession) {
                                break
                            }
                            throw IllegalStateException("AudioRecord read error: $read")
                        }
                        if (read == 0) {
                            Thread.sleep(2L)
                        } else {
                            offset += read
                        }
                    }
                    if (!isRecording.get() || sessionCounter.get() != mySession || offset < hwReadSamples) break

                    if (hwChannels > 1) {
                        extractMonoFromInterleaved(hwBuffer, hwReadSamples, hwChannels, monoBuffer)
                    }
                    if (hwSampleRate != sampleRate) {
                        resampleLinear(monoBuffer, hwFramePerChannel, outBuffer, frameSamples)
                    }
                    emitCapturedFrame(outBuffer, onFrameCaptured)
                }
            } catch (e: Throwable) {
                if (isRecording.get() && sessionCounter.get() == mySession) {
                    Logger.e("AudioRecorder", "Capture loop error", e)
                    onError(e)
                }
            } finally {
                if (activeRecord === record) {
                    activeRecord = null
                }
                if (sessionCounter.get() == mySession) {
                    isRecording.set(false)
                }
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching { agc?.release() }
                runCatching {
                    if (record?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        record.stop()
                    }
                }
                runCatching { record?.release() }
                Logger.i("AudioRecorder", "Microphone resources released")
            }
        }, "NearTalk-AudioRecorder")

        captureThread = thread
        thread.start()
    }

    private fun sleepInterruptibly(totalMs: Long, mySession: Long): Boolean {
        var remaining = totalMs
        while (remaining > 0L && isRecording.get() && sessionCounter.get() == mySession) {
            val step = minOf(50L, remaining)
            Thread.sleep(step)
            remaining -= step
        }
        return isRecording.get() && sessionCounter.get() == mySession
    }

    private fun emitCapturedFrame(
        pcmBuffer: ShortArray,
        onFrameCaptured: (pcmFrame: ShortArray, rmsLevel: Float) -> Unit,
    ) {
        if (isMuted.get()) {
            pcmBuffer.fill(0)
            runCatching { onFrameCaptured(pcmBuffer, 0f) }
                .onFailure { Logger.w("AudioRecorder", "Frame consumer error while muted", it) }
        } else {
            val rms = computeRmsNormalized(pcmBuffer)
            runCatching { onFrameCaptured(pcmBuffer, rms) }
                .onFailure { Logger.w("AudioRecorder", "Frame consumer error", it) }
        }
    }

    private data class StartedAudioRecord(
        val record: AudioRecord,
        val hardwareSampleRate: Int,
        val channelCount: Int,
        val audioSource: Int,
    )

    @SuppressLint("MissingPermission")
    private fun openAndStartWorkingAudioRecord(
        mySession: Long,
        diagnosticErrors: MutableList<String>,
    ): StartedAudioRecord? {
        val sources = if (preferVoiceCommunication) {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.DEFAULT,
                MediaRecorder.AudioSource.CAMCORDER,
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.DEFAULT,
                MediaRecorder.AudioSource.CAMCORDER,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            )
        }
        val candidateRates = listOf(sampleRate, 48_000, 44_100, 8_000).distinct()
        val candidateChannels = listOf(AudioFormat.CHANNEL_IN_MONO, AudioFormat.CHANNEL_IN_STEREO)

        for (channelMask in candidateChannels) {
            val channelCount = if (channelMask == AudioFormat.CHANNEL_IN_STEREO) 2 else 1
            val chLabel = if (channelCount == 2) "ST" else "MO"

            for (rate in candidateRates) {
                val minBufBytes = AudioRecord.getMinBufferSize(
                    rate,
                    channelMask,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                if (minBufBytes <= 0) {
                    diagnosticErrors += "$rate/$chLabel:minBuf=$minBufBytes"
                    continue
                }
                val scaledFrameSamples = ((rate.toLong() * frameSamples) / sampleRate).toInt()
                    .coerceAtLeast(frameSamples)
                val bufferSize = maxOf(minBufBytes, scaledFrameSamples * channelCount * 2 * 4)

                for (source in sources) {
                    if (!isRecording.get() || sessionCounter.get() != mySession) return null
                    val candidate = try {
                        createAudioRecord(
                            source = source,
                            rate = rate,
                            channelMask = channelMask,
                            bufferSize = bufferSize,
                        )
                    } catch (t: Throwable) {
                        diagnosticErrors += "src$source@$rate/$chLabel:${t.javaClass.simpleName}"
                        null
                    }
                    if (candidate == null) {
                        diagnosticErrors += "src$source@$rate/$chLabel:initFail"
                        continue
                    }

                    val startAttempt = runCatching {
                        candidate.startRecording()
                        candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING
                    }
                    val startedOk = startAttempt.getOrDefault(false)
                    if (!startedOk) {
                        val reason = startAttempt.exceptionOrNull()?.javaClass?.simpleName
                            ?: "recState=${candidate.recordingState}"
                        diagnosticErrors += "src$source@$rate/$chLabel:$reason"
                        runCatching { candidate.release() }
                        continue
                    }

                    // Probe initial PCM read across EVERY (source, rate, channel) combination
                    val probeLen = minOf(64, scaledFrameSamples * channelCount)
                    val probe = ShortArray(probeLen)
                    val firstRead = runCatching { candidate.read(probe, 0, probeLen) }.getOrElse { -99 }
                    if (firstRead < 0) {
                        diagnosticErrors += "src$source@$rate/$chLabel:read=$firstRead"
                        Logger.w("AudioRecorder", "Source $source at $rate Hz ($chLabel) failed initial read ($firstRead); trying fallback")
                        runCatching {
                            if (candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING) candidate.stop()
                        }
                        runCatching { candidate.release() }
                        continue
                    }

                    Logger.i("AudioRecorder", "Started AudioRecord src=$source rate=$rate ch=$channelCount buf=$bufferSize")
                    return StartedAudioRecord(
                        record = candidate,
                        hardwareSampleRate = rate,
                        channelCount = channelCount,
                        audioSource = source,
                    )
                }
            }
        }
        return null
    }

    fun stop(waitForExit: Boolean = false) {
        sessionCounter.incrementAndGet()
        isRecording.set(false)
        runCatching {
            val rec = activeRecord
            if (rec != null && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        }
        if (waitForExit) {
            runCatching { captureThread?.join(650L) }
            captureThread = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(
        source: Int,
        rate: Int,
        channelMask: Int,
        bufferSize: Int,
    ): AudioRecord? {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(channelMask)
            .build()
        val record = AudioRecord.Builder()
            .setAudioSource(source)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSize)
            .build()
        return if (record.state == AudioRecord.STATE_INITIALIZED) {
            record
        } else {
            runCatching { record.release() }
            null
        }
    }

    companion object {
        internal fun extractMonoFromInterleaved(
            interleaved: ShortArray,
            totalSamples: Int,
            channels: Int,
            dstMono: ShortArray,
        ) {
            if (channels <= 1) {
                val count = minOf(totalSamples, dstMono.size)
                System.arraycopy(interleaved, 0, dstMono, 0, count)
                return
            }
            val frames = minOf(totalSamples / channels, dstMono.size)
            for (i in 0 until frames) {
                dstMono[i] = interleaved[i * channels]
            }
        }

        internal fun resampleLinear(
            src: ShortArray,
            srcLen: Int,
            dst: ShortArray,
            dstLen: Int,
        ) {
            if (srcLen <= 0 || dstLen <= 0) return
            if (srcLen == dstLen) {
                System.arraycopy(src, 0, dst, 0, dstLen)
                return
            }
            val ratio = srcLen.toFloat() / dstLen.toFloat()
            for (i in 0 until dstLen) {
                val pos = i * ratio
                val idx = pos.toInt().coerceIn(0, srcLen - 1)
                val nextIdx = (idx + 1).coerceAtMost(srcLen - 1)
                val frac = pos - idx
                val sample = src[idx] * (1f - frac) + src[nextIdx] * frac
                dst[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        private fun computeRmsNormalized(samples: ShortArray): Float {
            var sumSq = 0.0
            for (s in samples) {
                val v = s.toDouble()
                sumSq += v * v
            }
            val rms = sqrt(sumSq / samples.size.coerceAtLeast(1))
            return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
        }
    }
}
