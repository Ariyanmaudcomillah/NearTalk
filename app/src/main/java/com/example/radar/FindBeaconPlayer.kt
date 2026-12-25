package com.example.radar

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates an audible dual-tone beacon beep offline when the friend taps
 * "Ring my phone" during a Find My Friend session.
 */
class FindBeaconPlayer(private val scope: CoroutineScope) {
    private val _isRinging = MutableStateFlow(false)
    val isRinging: StateFlow<Boolean> = _isRinging.asStateFlow()

    private var ringJob: Job? = null

    private val beepSamples: ShortArray by lazy {
        val sampleRate = 22_050
        val durationMs = 260
        val count = (sampleRate * durationMs) / 1000
        ShortArray(count) { i ->
            val t = i.toDouble() / sampleRate
            val env = if (i < 400) i / 400.0 else if (i > count - 600) (count - i) / 600.0 else 1.0
            val wave = sin(2.0 * PI * 1046.5 * t) * 0.6 + sin(2.0 * PI * 1568.0 * t) * 0.4
            (wave * env * Short.MAX_VALUE * 0.85).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }

    fun startRinging() {
        if (_isRinging.value) return
        _isRinging.value = true
        ringJob?.cancel()
        ringJob = scope.launch(Dispatchers.IO) {
            while (isActive && _isRinging.value) {
                playSingleBeep()
                delay(720L)
            }
        }
    }

    fun stopRinging() {
        _isRinging.value = false
        ringJob?.cancel()
        ringJob = null
    }

    private fun playSingleBeep() {
        runCatching {
            val sampleRate = 22_050
            val samples = beepSamples
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(samples.size * 2)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep(290L)
            } finally {
                runCatching { track.stop() }
                track.release()
            }
        }
    }
}
