package com.example.bluetooth

import com.example.util.Constants
import java.nio.ByteBuffer
import java.util.zip.CRC32

/**
 * Binary packet encoder matching [PacketDecoder] frame layout byte-for-byte:
 * [2: magic 'N','T'][1: version][1: type][1: flags][16: UUID]
 * [1: senderLen][senderBytes][1: receiverLen][receiverBytes]
 * [8: sequenceNumber][4: payloadLen][payload][4: CRC32]
 */
object PacketEncoder {
    fun encode(packet: Packet): ByteArray {
        val senderBytes = packet.senderId.toByteArray(Charsets.UTF_8)
        val receiverBytes = packet.receiverId.toByteArray(Charsets.UTF_8)
        require(senderBytes.size <= 48) { "Sender ID exceeds 48 UTF-8 bytes" }
        require(receiverBytes.size <= 48) { "Receiver ID exceeds 48 UTF-8 bytes" }
        require(packet.payload.size <= Constants.MAX_PACKET_PAYLOAD_BYTES) {
            "Payload exceeds ${Constants.MAX_PACKET_PAYLOAD_BYTES} bytes"
        }

        val bodySize = 2 + 1 + 1 + 1 + 16 +
            1 + senderBytes.size +
            1 + receiverBytes.size +
            8 + 4 + packet.payload.size
        val frame = ByteArray(bodySize + 4)
        val bb = ByteBuffer.wrap(frame)

        bb.put(Constants.PACKET_MAGIC_0)
        bb.put(Constants.PACKET_MAGIC_1)
        bb.put(packet.version)
        bb.put(packet.type.code)
        bb.put(if (packet.encrypted) 0x01.toByte() else 0x00.toByte())
        bb.putLong(packet.packetId.mostSignificantBits)
        bb.putLong(packet.packetId.leastSignificantBits)
        bb.put(senderBytes.size.toByte())
        bb.put(senderBytes)
        bb.put(receiverBytes.size.toByte())
        bb.put(receiverBytes)
        bb.putLong(packet.sequenceNumber)
        bb.putInt(packet.payload.size)
        bb.put(packet.payload)

        val crc = CRC32().apply {
            update(frame, 0, bodySize)
        }.value.toInt()
        bb.putInt(crc)

        return frame
    }
}
