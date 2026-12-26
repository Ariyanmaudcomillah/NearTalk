package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import com.example.util.Constants
import com.example.util.Logger
import java.util.concurrent.atomic.AtomicBoolean

class AudioPlayer {
    private val isPlaying = AtomicBoolean(false)
    private var playbackThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    fun start(
        jitterBuffer: JitterBuffer,
        opusDecoder: OpusDecoder,
        onError: (Throwable) -> Unit,
    ) {
        if (!isPlaying.compareAndSet(false, true)) return

        playbackThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                val minBuffer = AudioTrack.getMinBufferSize(
                    Constants.AUDIO_SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                val frameBytes = Constants.AUDIO_FRAME_SAMPLES * 2
                val bufferBytes = maxOf(minBuffer, frameBytes * 6)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(Constants.AUDIO_SAMPLE_RATE_HZ)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                audioTrack = track
                track.play()

                val silence = ShortArray(Constants.AUDIO_FRAME_SAMPLES)
                while (isPlaying.get()) {
                    val pcm = when (val result = jitterBuffer.pop()) {
                        is JitterBuffer.PopResult.Frame -> {
                            opusDecoder.decode(result.packet.opusPayload) ?: silence
                        }
                        JitterBuffer.PopResult.PacketLoss -> opusDecoder.concealPacketLoss()
                        JitterBuffer.PopResult.Buffering -> {
                            Thread.sleep(Constants.AUDIO_FRAME_DURATION_MS.toLong())
                            continue
                        }
                    }
                    val written = track.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) {
                        Logger.w("AudioPlayer", "AudioTrack write error=$written")
                        break
                    }
                }
            } catch (_: InterruptedException) {
                // Normal shutdown
            } catch (t: Throwable) {
                Logger.e("AudioPlayer", "Audio playback loop failed", t)
                if (isPlaying.get()) {
                    onError(t)
                }
            } finally {
                releaseTrack()
            }
        }, "NearTalk-AudioPlayer").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        isPlaying.set(false)
        playbackThread?.interrupt()
        playbackThread = null
        releaseTrack()
    }

    private fun releaseTrack() {
        val track = audioTrack
        audioTrack = null
        if (track != null) {
            runCatching { track.stop() }
            runCatching { track.flush() }
            runCatching { track.release() }
        }
    }
}
