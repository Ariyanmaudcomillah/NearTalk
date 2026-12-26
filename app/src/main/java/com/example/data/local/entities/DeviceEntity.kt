package com.example.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val nickname: String = "",
    val publicKeyFingerprint: String = "",
    val bluetoothAddress: String? = null,
    val profileImage: String? = null,
    val lastConnectedAt: Long = 0L,
    val isTrusted: Boolean = false,
    val isBlocked: Boolean = false,
    val onlineUid: String? = null,
    val onlineCode: String? = null,
    val onlinePublicKeyB64: String? = null,
) {
    val isOnlinePeer: Boolean
        get() = id.startsWith(ONLINE_PEER_PREFIX) || !onlineUid.isNullOrBlank()

    companion object {
        const val ONLINE_PEER_PREFIX = "online:"
        fun onlinePeerIdForUid(uid: String): String = "$ONLINE_PEER_PREFIX$uid"
    }
}
