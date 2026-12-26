package com.example.audio

import com.example.util.Constants
import io.github.jaredmdobson.concentus.OpusDecoder as ConcentusDecoder

/**
 * Pure-JVM Opus decoder wrapper backed by Concentus with built-in packet loss concealment (PLC).
 */
class OpusDecoder(
    private val sampleRate: Int = Constants.AUDIO_SAMPLE_RATE_HZ,
    private val channels: Int = Constants.AUDIO_CHANNELS,
    private val frameSizeSamples: Int = Constants.AUDIO_FRAME_SAMPLES,
) {
    private var decoder: ConcentusDecoder = ConcentusDecoder(sampleRate, channels)

    @Synchronized
    fun decode(opusPayload: ByteArray): ShortArray? {
        if (opusPayload.isEmpty()) return null
        return runCatching {
            val out = ShortArray(frameSizeSamples * channels)
            val decoded = decoder.decode(opusPayload, 0, opusPayload.size, out, 0, frameSizeSamples, false)
            if (decoded > 0) out else null
        }.getOrNull()
    }

    @Synchronized
    fun concealPacketLoss(): ShortArray {
        val out = ShortArray(frameSizeSamples * channels)
        runCatching {
            decoder.decode(null, 0, 0, out, 0, frameSizeSamples, false)
        }
        return out
    }

    fun concealLoss(): ShortArray = concealPacketLoss()

    @Synchronized
    fun reset() {
        runCatching { decoder.resetState() }.onFailure {
            decoder = ConcentusDecoder(sampleRate, channels)
        }
    }
}
