package com.example.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class AudioPacket(
    val sequence: Int,
    val timestampMs: Long,
    val opusPayload: ByteArray,
) {
    fun encode(): ByteArray {
        val bb = ByteBuffer.allocate(4 + 8 + 2 + opusPayload.size).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(sequence)
        bb.putLong(timestampMs)
        bb.putShort(opusPayload.size.toShort())
        bb.put(opusPayload)
        return bb.array()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioPacket) return false
        return sequence == other.sequence &&
            timestampMs == other.timestampMs &&
            opusPayload.contentEquals(other.opusPayload)
    }

    override fun hashCode(): Int {
        var result = sequence
        result = 31 * result + timestampMs.hashCode()
        result = 31 * result + opusPayload.contentHashCode()
        return result
    }

    companion object {
        private const val HEADER_SIZE = 4 + 8 + 2

        fun decode(bytes: ByteArray): AudioPacket? {
            if (bytes.size < HEADER_SIZE) return null
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val seq = bb.int
            val ts = bb.long
            val len = bb.short.toInt() and 0xFFFF
            if (len <= 0 || len > bb.remaining()) return null
            val payload = ByteArray(len)
            bb.get(payload)
            return AudioPacket(sequence = seq, timestampMs = ts, opusPayload = payload)
        }
    }
}
