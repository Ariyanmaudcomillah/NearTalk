package com.example.radar

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates a soft synthesized 48 ms sonar blip offline using AudioTrack
 * whenever a new nearby peer appears on the Radar screen.
 */
object RadarBlipPlayer {
    private const val SAMPLE_RATE = 22_050
    private const val DURATION_MS = 48

    private val blipSamples: ShortArray by lazy {
        val count = (SAMPLE_RATE * DURATION_MS) / 1000
        ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 58.0) * (1.0 - exp(-t * 600.0))
            val tone = sin(2.0 * PI * 1320.0 * t) * 0.72 + sin(2.0 * PI * 1980.0 * t) * 0.28
            (tone * env * Short.MAX_VALUE * 0.22).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }

    fun playBlip(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val samples = blipSamples
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(samples.size * 2)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                try {
                    track.write(samples, 0, samples.size)
                    track.play()
                    Thread.sleep(65L)
                } finally {
                    runCatching { track.stop() }
                    track.release()
                }
            }
        }
    }
}
