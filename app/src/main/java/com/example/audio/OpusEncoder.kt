package com.example.audio

import com.example.util.Constants
import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusEncoder as ConcentusEncoder
import io.github.jaredmdobson.concentus.OpusSignal

/**
 * Pure-JVM Opus encoder wrapper backed by Concentus for 16 kHz mono 20 ms speech frames.
 */
class OpusEncoder(
    private val sampleRate: Int = Constants.AUDIO_SAMPLE_RATE_HZ,
    private val channels: Int = Constants.AUDIO_CHANNELS,
    private val frameSizeSamples: Int = Constants.AUDIO_FRAME_SAMPLES,
) {
    private var encoder: ConcentusEncoder = createEncoder()
    private val encodeBuffer = ByteArray(1275)

    @Volatile
    private var currentBitrateBps: Int = Constants.OPUS_DEFAULT_BITRATE_BPS

    private fun createEncoder(): ConcentusEncoder {
        return ConcentusEncoder(sampleRate, channels, OpusApplication.OPUS_APPLICATION_VOIP).apply {
            bitrate = Constants.OPUS_DEFAULT_BITRATE_BPS
            signalType = OpusSignal.OPUS_SIGNAL_VOICE
            complexity = 5
            useVBR = true
            useInbandFEC = true
            packetLossPercent = 10
        }
    }

    @Synchronized
    fun setTargetBitrate(measuredLinkBitrateBps: Int) {
        val target = when {
            measuredLinkBitrateBps <= 0 -> Constants.OPUS_DEFAULT_BITRATE_BPS
            measuredLinkBitrateBps >= 200_000 -> Constants.OPUS_WIFI_BITRATE_BPS
            measuredLinkBitrateBps >= 60_000 -> Constants.OPUS_MAX_BITRATE_BPS
            measuredLinkBitrateBps >= 28_000 -> Constants.OPUS_DEFAULT_BITRATE_BPS
            else -> Constants.OPUS_MIN_BITRATE_BPS
        }
        if (target != currentBitrateBps) {
            currentBitrateBps = target
            runCatching { encoder.bitrate = target }
        }
    }

    @Synchronized
    fun encode(pcmSamples: ShortArray): ByteArray? {
        if (pcmSamples.size < frameSizeSamples) return null
        return runCatching {
            val encodedBytes = encoder.encode(
                pcmSamples,
                0,
                frameSizeSamples,
                encodeBuffer,
                0,
                encodeBuffer.size,
            )
            if (encodedBytes > 0) encodeBuffer.copyOf(encodedBytes) else null
        }.getOrNull()
    }

    @Synchronized
    fun reset() {
        runCatching { encoder.resetState() }.onFailure {
            encoder = createEncoder()
        }
        currentBitrateBps = Constants.OPUS_DEFAULT_BITRATE_BPS
        runCatching { encoder.bitrate = currentBitrateBps }
    }
}
