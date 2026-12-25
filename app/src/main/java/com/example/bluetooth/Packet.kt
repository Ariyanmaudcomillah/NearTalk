package com.example.bluetooth

import java.util.UUID

enum class PacketType(val code: Byte) {
    HANDSHAKE(0x01),
    AUTH_REQUEST(0x02),
    AUTH_RESPONSE(0x03),
    CONNECTION_READY(0x04),
    TEXT_MESSAGE(0x10),
    MESSAGE_ACK(0x11),
    MESSAGE_READ(0x12),
    IMAGE_CHUNK(0x13),
    VOICE_NOTE_CHUNK(0x14),
    FILE_CHUNK(0x15),
    MESSAGE_REACTION(0x16),
    MESH_GROUP_MESSAGE(0x17),
    MESH_MEDIA_CHUNK(0x18),
    FAST_SHARE_ENDPOINT(0x19),
    MESSAGE_EDIT(0x1A),
    TRANSFER_CANCEL(0x1B),
    POLL_VOTE(0x1C),
    USER_STATUS(0x1D),
    MESH_DIRECTORY(0x1E),
    DIRECT_MESH_ENVELOPE(0x1F),
    CALL_REQUEST(0x20),
    CALL_ACCEPT(0x21),
    CALL_REJECT(0x22),
    CALL_END(0x23),
    DIRECT_MESH_ACK(0x24),
    MESH_CALL_SIGNAL(0x25),
    VIEW_ONCE_OPENED(0x26),
    GAME_MOVE(0x27),
    AUDIO_PACKET(0x30),
    VIDEO_FRAME(0x31),
    WALKIE_TALKIE_AUDIO(0x32),
    MESH_CALL_AUDIO(0x34),
    MESH_CALL_VIDEO(0x35),
    HEARTBEAT(0x40),
    SOS_ALERT(0x41),
    FIND_REQUEST(0x42),
    FIND_ACCEPT(0x43),
    FIND_STOP(0x44),
    WATCH_SYNC(0x45),
    WATCH_REACTION(0x46),
    LOCATION_LIVE_UPDATE(0x47),
    DISCONNECT(0x50);

    companion object {
        private val byCode = entries.associateBy { it.code }
        fun fromCode(code: Byte): PacketType? = byCode[code]
    }
}

data class Packet(
    val version: Byte,
    val type: PacketType,
    val packetId: UUID,
    val senderId: String,
    val receiverId: String,
    val sequenceNumber: Long,
    val encrypted: Boolean,
    val payload: ByteArray,
) {
    fun buildAad(): ByteArray {
        return ("${version}|${type.code}|${packetId}|${senderId}|${receiverId}|${sequenceNumber}")
            .toByteArray(Charsets.UTF_8)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Packet) return false
        return version == other.version &&
            type == other.type &&
            packetId == other.packetId &&
            senderId == other.senderId &&
            receiverId == other.receiverId &&
            sequenceNumber == other.sequenceNumber &&
            encrypted == other.encrypted &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = version.toInt()
        result = 31 * result + type.hashCode()
        result = 31 * result + packetId.hashCode()
        result = 31 * result + senderId.hashCode()
        result = 31 * result + receiverId.hashCode()
        result = 31 * result + sequenceNumber.hashCode()
        result = 31 * result + encrypted.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}
