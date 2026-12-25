package com.example.audio

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.coroutines.resume

sealed class TranscriptionResult {
    data class Success(val text: String, val languageTag: String) : TranscriptionResult()
    data class MissingOfflinePack(val languageTag: String) : TranscriptionResult()
    data class UnsupportedDevice(val reason: String) : TranscriptionResult()
    data object NoSpeechDetected : TranscriptionResult()
    data class Failed(val reason: String) : TranscriptionResult()
}

/**
 * 100% on-device speech-to-text for saved voice notes.
 * Never sends audio over the network; uses Android 13+ on-device SpeechRecognizer
 * with EXTRA_AUDIO_SOURCE fed from a decoded local PCM pipe.
 */
class VoiceTranscriptionManager(private val context: Context) {

    suspend fun transcribeVoiceNote(
        filePath: String,
        languageTag: String = "en-US",
    ): TranscriptionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return TranscriptionResult.UnsupportedDevice(
                "On-device voice note transcription requires Android 12+ (Android 13+ for audio files). No audio was sent online.",
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return TranscriptionResult.UnsupportedDevice(
                "Transcribing recorded voice files offline requires Android 13 or newer. No audio was sent online.",
            )
        }
        val onDeviceAvailable = runCatching {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        }.getOrDefault(false)
        if (!onDeviceAvailable) {
            return TranscriptionResult.MissingOfflinePack(languageTag)
        }

        val pcmBytes = withContext(Dispatchers.IO) {
            AudioPcmDecoder.decodeFileToMono16kPcmBytes(filePath)
        } ?: return TranscriptionResult.Failed("Could not read voice note audio.")

        if (pcmBytes.size < 320) {
            return TranscriptionResult.NoSpeechDetected
        }

        val result = withTimeoutOrNull(25_000L) {
            runOnDeviceRecognizerWithPipe(pcmBytes, languageTag)
        }
        return result ?: TranscriptionResult.Failed("On-device transcription timed out.")
    }

    private suspend fun runOnDeviceRecognizerWithPipe(
        pcmBytes: ByteArray,
        languageTag: String,
    ): TranscriptionResult = withContext(Dispatchers.Main) {
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
            ?: return@withContext TranscriptionResult.Failed("Unable to open audio stream pipe.")
        val readEnd = pipe[0]
        val writeEnd = pipe[1]

        suspendCancellableCoroutine<TranscriptionResult> { cont ->
            val recognizer = runCatching {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            }.getOrNull()

            if (recognizer == null) {
                runCatching { readEnd.close() }
                runCatching { writeEnd.close() }
                if (cont.isActive) {
                    cont.resume(TranscriptionResult.MissingOfflinePack(languageTag))
                }
                return@suspendCancellableCoroutine
            }

            fun finishOnce(outcome: TranscriptionResult) {
                runCatching { recognizer.destroy() }
                runCatching { readEnd.close() }
                runCatching { writeEnd.close() }
                if (cont.isActive) cont.resume(outcome)
            }

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isBlank()) {
                        finishOnce(TranscriptionResult.NoSpeechDetected)
                    } else {
                        finishOnce(TranscriptionResult.Success(best, languageTag))
                    }
                }

                override fun onError(error: Int) {
                    val outcome = when (error) {
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                            TranscriptionResult.MissingOfflinePack(languageTag)
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            TranscriptionResult.NoSpeechDetected
                        else ->
                            TranscriptionResult.Failed("On-device recognizer error ($error).")
                    }
                    finishOnce(outcome)
                }
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readEnd)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioPcmDecoder.TARGET_SAMPLE_RATE)
                }
            }

            recognizer.startListening(intent)

            // Stream decoded PCM bytes into writeEnd on a background thread then close writeEnd to signal EOF.
            Thread {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                        var offset = 0
                        val chunkSize = 1024 // ~32ms of 16kHz 16-bit mono PCM
                        while (offset < pcmBytes.size && cont.isActive) {
                            val len = minOf(chunkSize, pcmBytes.size - offset)
                            out.write(pcmBytes, offset, len)
                            offset += len
                            Thread.sleep(16L)
                        }
                        out.flush()
                    }
                } catch (e: IOException) {
                    Logger.d("VoiceTranscript", "Pipe closed early: ${e.message}")
                } catch (t: Throwable) {
                    Logger.w("VoiceTranscript", "PCM streaming interrupted", t)
                }
            }.start()

            cont.invokeOnCancellation {
                runCatching { recognizer.cancel() }
                runCatching { recognizer.destroy() }
                runCatching { readEnd.close() }
                runCatching { writeEnd.close() }
            }
        }
    }
}
