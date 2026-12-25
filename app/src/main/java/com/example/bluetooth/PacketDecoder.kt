package com.example.bluetooth

import com.example.util.Constants
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.CRC32

/**
 * Stateful streaming packet decoder that safely handles partial reads,
 * coalesced multiple packets in one read, magic-byte resynchronization,
 * payload length limits, and CRC32 corruption checks.
 */
class PacketDecoder {
    private val accumulator = ByteArrayOutputStream(8192)
    private var buffer = ByteArray(0)

    sealed class DecodeEvent {
        data class ValidPacket(val packet: Packet) : DecodeEvent()
        data class CorruptedPacket(val reason: String) : DecodeEvent()
    }

    @Synchronized
    fun feed(bytes: ByteArray, length: Int): List<DecodeEvent> {
        if (length <= 0) return emptyList()
        accumulator.reset()
        if (buffer.isNotEmpty()) {
            accumulator.write(buffer)
        }
        accumulator.write(bytes, 0, length)
        buffer = accumulator.toByteArray()

        // Guard against unbounded buffer growth on garbage input
        if (buffer.size > MAX_BUFFER_SIZE) {
            buffer = buffer.copyOfRange(buffer.size - MAX_BUFFER_SIZE, buffer.size)
        }

        val events = mutableListOf<DecodeEvent>()
        var cursor = 0

        while (cursor < buffer.size) {
            // Find magic header 'N','T'
            val magicIdx = findMagic(buffer, cursor)
            if (magicIdx == -1) {
                // Keep last byte if it might be first magic byte
                cursor = if (buffer.isNotEmpty() && buffer.last() == Constants.PACKET_MAGIC_0) {
                    buffer.size - 1
                } else {
                    buffer.size
                }
                break
            }
            if (magicIdx > cursor) {
                events += DecodeEvent.CorruptedPacket("Skipped ${magicIdx - cursor} unaligned bytes")
                cursor = magicIdx
            }

            // Minimum frame size without variable IDs or payload:
            // 2+1+1+1+16+1+1+8+4+4 = 39 bytes
            if (buffer.size - cursor < 39) break

            val version = buffer[cursor + 2]
            if (version != Constants.PROTOCOL_VERSION) {
                events += DecodeEvent.CorruptedPacket("Unsupported protocol version: $version")
                cursor += 2
                continue
            }

            val type = PacketType.fromCode(buffer[cursor + 3])
            if (type == null) {
                events += DecodeEvent.CorruptedPacket("Unknown packet type")
                cursor += 2
                continue
            }

            val encrypted = (buffer[cursor + 4].toInt() and 0x01) != 0
            val bb = ByteBuffer.wrap(buffer, cursor + 5, buffer.size - (cursor + 5))
            val msb = bb.long
            val lsb = bb.long
            val senderLen = bb.get().toInt() and 0xFF
            if (senderLen > 48) {
                events += DecodeEvent.CorruptedPacket("Invalid sender length: $senderLen")
                cursor += 2
                continue
            }
            if (bb.remaining() < senderLen + 1) break
            val senderBytes = ByteArray(senderLen)
            bb.get(senderBytes)

            val receiverLen = bb.get().toInt() and 0xFF
            if (receiverLen > 48) {
                events += DecodeEvent.CorruptedPacket("Invalid receiver length: $receiverLen")
                cursor += 2
                continue
            }
            if (bb.remaining() < receiverLen + 8 + 4) break
            val receiverBytes = ByteArray(receiverLen)
            bb.get(receiverBytes)

            val sequenceNumber = bb.long
            val payloadLength = bb.int
            if (payloadLength < 0 || payloadLength > Constants.MAX_PACKET_PAYLOAD_BYTES) {
                events += DecodeEvent.CorruptedPacket("Invalid payload length: $payloadLength")
                cursor += 2
                continue
            }

            if (bb.remaining() < payloadLength + 4) {
                // Wait for remaining bytes in subsequent reads
                break
            }

            val payload = ByteArray(payloadLength)
            bb.get(payload)
            val expectedCrc = bb.int

            val totalFrameSize = bb.position() - cursor
            val bodyEndOffset = cursor + totalFrameSize - 4
            val computedCrc = CRC32().apply {
                update(buffer, cursor, bodyEndOffset - cursor)
            }.value.toInt()

            if (computedCrc != expectedCrc) {
                events += DecodeEvent.CorruptedPacket("CRC32 mismatch on packet type $type")
                cursor += 2
                continue
            }

            events += DecodeEvent.ValidPacket(
                Packet(
                    version = version,
                    type = type,
                    packetId = UUID(msb, lsb),
                    senderId = String(senderBytes, Charsets.UTF_8),
                    receiverId = String(receiverBytes, Charsets.UTF_8),
                    sequenceNumber = sequenceNumber,
                    encrypted = encrypted,
                    payload = payload,
                ),
            )
            cursor += totalFrameSize
        }

        buffer = if (cursor < buffer.size) {
            buffer.copyOfRange(cursor, buffer.size)
        } else {
            ByteArray(0)
        }
        return events
    }

    @Synchronized
    fun reset() {
        buffer = ByteArray(0)
    }

    private fun findMagic(data: ByteArray, start: Int): Int {
        var i = start
        while (i < data.size - 1) {
            if (data[i] == Constants.PACKET_MAGIC_0 && data[i + 1] == Constants.PACKET_MAGIC_1) {
                return i
            }
            i++
        }
        return -1
    }

    companion object {
        private const val MAX_BUFFER_SIZE = 262_144
    }
}
