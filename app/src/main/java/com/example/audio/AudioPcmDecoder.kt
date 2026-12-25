package com.example.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.example.util.Logger
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Decodes compressed voice note files (.m4a / .aac / .3gp / .ogg) into 16 kHz mono
 * 16-bit little-endian PCM completely offline using Android's MediaExtractor + MediaCodec.
 */
object AudioPcmDecoder {
    const val TARGET_SAMPLE_RATE = 16_000

    fun decodeFileToMono16kPcmBytes(filePath: String): ByteArray? {
        val file = File(filePath)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null

        if (OpusVoiceNoteCodec.isNearTalkOpusFile(file)) {
            val decoded = OpusVoiceNoteCodec.decodeOpusFileToPcm(file) ?: return null
            val resampled = resampleToMono16k(decoded.pcmSamples, decoded.sampleRate, 1)
            return shortArrayToBytesLE(resampled)
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return null

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(trackFormat, null, null, 0)
                start()
            }

            val rawPcmStream = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var safetyCycles = 0

            while (!outputDone && safetyCycles < 20_000) {
                safetyCycles++
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        val pcmEncoding = if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else {
                            AudioFormat.ENCODING_PCM_16BIT
                        }
                        if (pcmEncoding != AudioFormat.ENCODING_PCM_16BIT) {
                            Logger.w("AudioPcmDecoder", "Unexpected PCM encoding=$pcmEncoding")
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            rawPcmStream.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawBytes = rawPcmStream.toByteArray()
            if (rawBytes.size < 2) return null
            val shorts = bytesToShortArrayLE(rawBytes)
            val mono16k = resampleToMono16k(shorts, sampleRate, channelCount)
            shortArrayToBytesLE(mono16k)
        } catch (e: Exception) {
            Logger.w("AudioPcmDecoder", "Failed decoding voice note to PCM", e)
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun bytesToShortArrayLE(bytes: ByteArray): ShortArray {
        val count = bytes.size / 2
        val out = ShortArray(count)
        for (i in 0 until count) {
            val lo = bytes[i * 2].toInt() and 0xFF
            val hi = bytes[i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    fun shortArrayToBytesLE(samples: ShortArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return out
    }

    fun resampleToMono16k(
        interleaved: ShortArray,
        sourceSampleRate: Int,
        channelCount: Int,
    ): ShortArray {
        if (interleaved.isEmpty() || sourceSampleRate <= 0 || channelCount <= 0) return ShortArray(0)
        val totalFrames = interleaved.size / channelCount
        if (totalFrames <= 0) return ShortArray(0)

        val mono = ShortArray(totalFrames) { frame ->
            var sum = 0
            val base = frame * channelCount
            for (ch in 0 until channelCount) {
                sum += interleaved[base + ch].toInt()
            }
            (sum / channelCount).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        if (sourceSampleRate == TARGET_SAMPLE_RATE) return mono

        val ratio = sourceSampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        val outLen = (totalFrames / ratio).roundToInt().coerceAtLeast(1)
        return ShortArray(outLen) { outIdx ->
            val srcPos = outIdx * ratio
            val idx0 = srcPos.toInt().coerceIn(0, mono.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, mono.lastIndex)
            val frac = srcPos - idx0
            val interpolated = mono[idx0] * (1.0 - frac) + mono[idx1] * frac
            interpolated.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }
}
