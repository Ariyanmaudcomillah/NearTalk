package com.example.bluetooth

import android.bluetooth.BluetoothDevice

enum class ConnectionState {
    IDLE,
    SCANNING,
    DEVICE_FOUND,
    REQUESTING,
    CONNECTING,
    AUTHENTICATING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTED,
    ERROR,
}

enum class ConnectionQuality {
    EXCELLENT,
    GOOD,
    FAIR,
    POOR,
    UNKNOWN,
}

enum class TransportMedium {
    BLUETOOTH,
    WIFI_HOTSPOT,
    WIFI_DIRECT;

    val isWifiBased: Boolean
        get() = this == WIFI_HOTSPOT || this == WIFI_DIRECT
}

enum class TransportLifecycleState {
    RADIO_DISABLED,
    RADIO_ENABLED,
    DISCOVERED,
    REQUESTED,
    CONNECTING,
    TRANSPORT_CONNECTED,
    HANDSHAKED,
    AUTHENTICATED,
    OPERATIONAL,
    DISCONNECTED,
    FAILED,
}

data class DiscoveredDevice(
    val shortId: String,
    val displayName: String,
    val rssi: Int,
    val lastSeenAt: Long,
    val bluetoothDevice: BluetoothDevice,
    val isTrusted: Boolean = false,
) {
    fun estimatedDistanceLabel(): String = when {
        rssi >= -55 -> "~1–2m (Very Close)"
        rssi >= -70 -> "~3–8m (Near)"
        rssi >= -82 -> "~8–15m (Medium)"
        else -> "~15m+ (Weak)"
    }
}

data class WifiDiscoveredPeer(
    val deviceId: String,
    val shortId: String,
    val displayName: String,
    val fingerprint: String,
    val hostAddress: String,
    val tcpPort: Int,
    val lastSeenAt: Long,
    val isTrusted: Boolean = false,
)

data class WifiDirectPeer(
    val deviceAddress: String,
    val deviceName: String,
    val status: Int,
    val isGroupOwner: Boolean = false,
)

data class WifiDirectState(
    val isP2pEnabled: Boolean = false,
    val isDiscovering: Boolean = false,
    val isConnected: Boolean = false,
    val isGroupOwner: Boolean = false,
    val groupOwnerAddress: String? = null,
    val groupOwnerDeviceAddress: String? = null,
    val groupNetworkName: String? = null,
    val groupPassphrase: String? = null,
    val connectedClients: List<WifiDirectPeer> = emptyList(),
    val clientCount: Int = 0,
    val maxClientCapacity: Int = com.example.util.Constants.WIFI_DIRECT_MAX_CLIENTS,
    val peers: List<WifiDirectPeer> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
) {
    val hasHealthyGroup: Boolean
        get() = isP2pEnabled && isConnected && !groupOwnerAddress.isNullOrBlank()

    val isGroupAtCapacity: Boolean
        get() = isGroupOwner && clientCount >= maxClientCapacity

    fun canAcceptAdditionalPeer(peerAddress: String? = null): Boolean {
        if (!hasHealthyGroup) return true
        if (!peerAddress.isNullOrBlank() &&
            (peerAddress.equals(groupOwnerDeviceAddress, ignoreCase = true) ||
                connectedClients.any { it.deviceAddress.equals(peerAddress, ignoreCase = true) })
        ) {
            return true
        }
        return isGroupOwner && clientCount < maxClientCapacity
    }
}

data class LocalHotspotInfo(
    val isActive: Boolean = false,
    val ssid: String = "",
    val passphrase: String = "",
    val hostIpAddress: String = "",
    val errorMessage: String? = null,
) {
    fun wifiQrPayload(): String =
        if (ssid.isNotBlank() && passphrase.isNotBlank()) "WIFI:T:WPA;S:$ssid;P:$passphrase;;" else ""
}

data class ConnectedPeer(
    val deviceId: String,
    val displayName: String,
    val nickname: String,
    val fingerprint: String,
    val isTrusted: Boolean,
    val quality: ConnectionQuality = ConnectionQuality.GOOD,
    val rttMs: Long = 0L,
    val measuredBitrateBps: Int = 16_000,
    val transportMedium: TransportMedium = TransportMedium.BLUETOOTH,
    val remoteIpAddress: String? = null,
    val lifecycleState: TransportLifecycleState = TransportLifecycleState.OPERATIONAL,
)

data class IncomingConnectionRequest(
    val deviceId: String,
    val displayName: String,
    val nickname: String,
    val fingerprint: String,
    val isTrusted: Boolean,
    val receivedAt: Long = System.currentTimeMillis(),
)

data class SosAlertEvent(
    val alertId: String,
    val senderId: String,
    val senderName: String,
    val note: String,
    val timestamp: Long,
    val isFromSelf: Boolean = false,
)

