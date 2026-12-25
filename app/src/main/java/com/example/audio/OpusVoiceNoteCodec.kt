package com.example.audio

import com.example.util.Constants
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class DecodedOpusVoiceNote(
    val sampleRate: Int,
    val pcmSamples: ShortArray,
)

/**
 * Self-contained Opus-framed container ("NTOPUS1") for encrypted offline voice notes.
 */
object OpusVoiceNoteCodec {
    private val MAGIC = byteArrayOf('N'.code.toByte(), 'T'.code.toByte(), 'O'.code.toByte(), 'P'.code.toByte(), 'U'.code.toByte(), 'S'.code.toByte(), '1'.code.toByte(), '\n'.code.toByte())
    private const val HEADER_BYTES = 8 + 1 + 4 + 4 // magic + reservedByte + sampleRate + frameCount

    fun isNearTalkOpusFile(file: File): Boolean {
        if (!file.exists() || file.length() < HEADER_BYTES) return false
        return runCatching {
            file.inputStream().use { ins ->
                val head = ByteArray(MAGIC.size)
                val read = ins.read(head)
                read == MAGIC.size && head.contentEquals(MAGIC)
            }
        }.getOrDefault(false)
    }

    fun encodePcmToOpusFile(
        pcmSamples: ShortArray,
        outputFile: File,
        sampleRate: Int = Constants.AUDIO_SAMPLE_RATE_HZ,
    ): Boolean {
        if (pcmSamples.isEmpty()) return false
        val frameSize = Constants.AUDIO_FRAME_SAMPLES // 320 samples (20 ms @ 16kHz)
        val encoder = OpusEncoder(
            sampleRate = sampleRate,
            channels = Constants.AUDIO_CHANNELS,
            frameSizeSamples = frameSize,
        )

        val encodedFrames = ArrayList<ByteArray>(pcmSamples.size / frameSize + 1)
        val frameBuf = ShortArray(frameSize)
        var offset = 0
        while (offset < pcmSamples.size) {
            val remaining = pcmSamples.size - offset
            val copyLen = minOf(frameSize, remaining)
            frameBuf.fill(0)
            pcmSamples.copyInto(frameBuf, 0, offset, offset + copyLen)
            val opusPacket = encoder.encode(frameBuf) ?: return false
            encodedFrames.add(opusPacket)
            offset += frameSize
        }

        val body = ByteArrayOutputStream()
        val hdr = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
            .put(MAGIC)
            .put(0.toByte())
            .putInt(sampleRate)
            .putInt(encodedFrames.size)
            .array()
        body.write(hdr)

        val lenBuf = ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN)
        for (pkt in encodedFrames) {
            lenBuf.clear()
            lenBuf.putShort(pkt.size.coerceAtMost(Short.MAX_VALUE.toInt()).toShort())
            body.write(lenBuf.array())
            body.write(pkt)
        }

        outputFile.parentFile?.mkdirs()
        outputFile.writeBytes(body.toByteArray())
        return outputFile.exists() && outputFile.length() > HEADER_BYTES
    }

    fun decodeOpusFileToPcm(file: File): DecodedOpusVoiceNote? {
        if (!isNearTalkOpusFile(file)) return null
        return runCatching {
            val bytes = file.readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val magic = ByteArray(MAGIC.size).also { bb.get(it) }
            if (!magic.contentEquals(MAGIC)) return null
            bb.get() // reserved byte
            val sampleRate = bb.int
            val frameCount = bb.int
            if (sampleRate !in 8_000..48_000 || frameCount !in 1..60_000) return null

            val frameSize = Constants.AUDIO_FRAME_SAMPLES
            val decoder = OpusDecoder(
                sampleRate = sampleRate,
                channels = Constants.AUDIO_CHANNELS,
                frameSizeSamples = frameSize,
            )

            val pcmOut = ShortArray(frameCount * frameSize)
            var outOffset = 0
            for (f in 0 until frameCount) {
                if (bb.remaining() < 2) break
                val pktLen = bb.short.toInt() and 0xFFFF
                if (pktLen <= 0 || pktLen > bb.remaining()) break
                val pkt = ByteArray(pktLen).also { bb.get(it) }
                val decoded = decoder.decode(pkt) ?: ShortArray(frameSize)
                decoded.copyInto(pcmOut, outOffset, 0, minOf(frameSize, pcmOut.size - outOffset))
                outOffset += frameSize
            }
            DecodedOpusVoiceNote(
                sampleRate = sampleRate,
                pcmSamples = if (outOffset == pcmOut.size) pcmOut else pcmOut.copyOf(outOffset),
            )
        }.getOrNull()
    }
}
