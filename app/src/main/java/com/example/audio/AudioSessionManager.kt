package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import com.example.util.Logger
import java.util.concurrent.atomic.AtomicBoolean

class AudioSessionManager(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var mediaFocusRequest: AudioFocusRequest? = null
    private var previousMode: Int = AudioManager.MODE_NORMAL
    private val voiceSessionActive = AtomicBoolean(false)
    private val mediaRadioActive = AtomicBoolean(false)

    val isVoiceSessionActive: Boolean get() = voiceSessionActive.get()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        Logger.d("AudioSession", "Audio focus changed: $focusChange")
    }

    fun startVoiceSession(speakerEnabled: Boolean = false) {
        endMediaRadioSession()
        voiceSessionActive.set(true)
        previousMode = audioManager.mode
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .setWillPauseWhenDucked(false)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        }.onFailure {
            Logger.w("AudioSession", "Audio focus request warning", it)
        }

        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (audioManager.isMicrophoneMute) {
                audioManager.isMicrophoneMute = false
            }
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            val floorVol = if (speakerEnabled) (maxVol * 0.65f).toInt().coerceAtLeast(1) else (maxVol * 0.5f).toInt().coerceAtLeast(1)
            if (maxVol > 0 && curVol < floorVol) {
                audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, floorVol, 0)
            }
            setSpeakerphone(speakerEnabled)
        }.onFailure {
            Logger.w("AudioSession", "Failed configuring communication mode", it)
        }
    }

    /**
     * Lightweight transient audio focus for half-duplex Walkie-Talkie playback on USAGE_MEDIA
     * without switching OS audio HAL into MODE_IN_COMMUNICATION.
     * Prevents earpiece-muted playback & prevents mic HAL locks when toggling Talk/Listen.
     */
    fun startMediaRadioSession() {
        if (voiceSessionActive.get()) return
        if (!mediaRadioActive.compareAndSet(false, true)) return
        runCatching {
            if (audioManager.isMicrophoneMute) {
                audioManager.isMicrophoneMute = false
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .setWillPauseWhenDucked(false)
                .build()
            mediaFocusRequest = req
            audioManager.requestAudioFocus(req)
            // Ensure media stream isn't completely silent if user expects loudspeaker walkie audio
            val maxMusic = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val curMusic = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (maxMusic > 0 && curMusic == 0) {
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    (maxMusic * 0.55f).toInt().coerceAtLeast(1),
                    0,
                )
            }
        }.onFailure {
            Logger.w("AudioSession", "Media radio focus warning", it)
        }
    }

    fun endMediaRadioSession() {
        if (!mediaRadioActive.compareAndSet(true, false)) return
        mediaFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        mediaFocusRequest = null
    }

    @Suppress("DEPRECATION")
    fun setSpeakerphone(enabled: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val target: AudioDeviceInfo? = if (enabled) {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    val headsetTypes = listOf(
                        AudioDeviceInfo.TYPE_BLE_HEADSET,
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                        AudioDeviceInfo.TYPE_USB_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    )
                    devices.firstOrNull { it.type in headsetTypes }
                        ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                        ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                }
                if (target != null) {
                    val ok = audioManager.setCommunicationDevice(target)
                    if (!ok) {
                        audioManager.isSpeakerphoneOn = enabled
                    }
                } else {
                    audioManager.clearCommunicationDevice()
                    audioManager.isSpeakerphoneOn = enabled
                }
            } else {
                audioManager.isSpeakerphoneOn = enabled
            }
        }
    }

    @Suppress("DEPRECATION")
    fun endVoiceSession() {
        if (!voiceSessionActive.compareAndSet(true, false)) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        }
        focusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }
}
