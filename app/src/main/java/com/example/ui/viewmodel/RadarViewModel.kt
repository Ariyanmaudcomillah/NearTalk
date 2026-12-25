package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bluetooth.BleAdvertiser
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.DiscoveredDevice
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.WifiDirectState
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.data.local.entities.DeviceEntity
import com.example.radar.RadarBlipPlayer
import com.example.radar.RadarDistanceRange
import com.example.radar.RadarMath
import com.example.radar.RadarSignalTier
import com.example.util.Constants
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RadarTransportSource {
    BLE,
    WIFI_LAN,
    WIFI_DIRECT,
    CONNECTED,
}

data class RadarPeerDot(
    val shortId: String,
    val matchedDeviceId: String?,
    val displayName: String,
    val avatarPath: String?,
    val rssi: Int,
    val estimatedMeters: Float,
    val distanceRange: RadarDistanceRange,
    val signalTier: RadarSignalTier,
    val angleDeg: Float,
    val ringFraction: Float,
    val alpha: Float,
    val lastSeenAt: Long,
    val isTrusted: Boolean,
    val isKnownDevice: Boolean,
    val isConnected: Boolean,
    val transportSource: RadarTransportSource = RadarTransportSource.WIFI_LAN,
    val wifiHostAddress: String? = null,
    val wifiPort: Int = 0,
    val wifiDirectAddress: String? = null,
)

data class RadarUiState(
    val isScanning: Boolean = false,
    val isWifiReady: Boolean = false,
    val localHotspotActive: Boolean = false,
    val localWifiIp: String? = null,
    val hasHotspotPermission: Boolean = true,
    val blipSoundEnabled: Boolean = true,
    val dots: List<RadarPeerDot> = emptyList(),
    val statusBanner: String? = null,
)

class RadarViewModel(private val container: AppContainer) : ViewModel() {

    private val _blipSoundEnabled = MutableStateFlow(true)
    private val _hasHotspotPermission = MutableStateFlow(container.permissionManager.hasHotspotPermissions())
    private val _statusBanner = MutableStateFlow<String?>(null)
    private val _newDeviceEventSeq = MutableStateFlow(0L)
    val newDeviceEventSeq: StateFlow<Long> = _newDeviceEventSeq.asStateFlow()

    private val _tickNowMs = MutableStateFlow(System.currentTimeMillis())
    private val seenShortIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                _tickNowMs.value = System.currentTimeMillis()
            }
        }
    }

    private data class WifiTransportSignals(
        val isRadarActive: Boolean,
        val connectedPeers: List<ConnectedPeer>,
        val wifiPeers: List<WifiDiscoveredPeer>,
        val wifiRttMs: Map<String, Long>,
        val p2pState: WifiDirectState,
        val localWifiIp: String?,
        val localHotspotInfo: LocalHotspotInfo,
    )

    private val networkSignalsFlow = combine(
        container.connectionManager.isRadarActive,
        container.connectionManager.connectedPeers,
        container.connectionManager.wifiDiscoveredPeers,
        container.connectionManager.wifiPeerRttMs,
        container.connectionManager.wifiDirectState,
        container.connectionManager.localWifiIp,
        container.connectionManager.localHotspotInfo,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        WifiTransportSignals(
            isRadarActive = values[0] as Boolean,
            connectedPeers = values[1] as List<ConnectedPeer>,
            wifiPeers = values[2] as List<WifiDiscoveredPeer>,
            wifiRttMs = values[3] as Map<String, Long>,
            p2pState = values[4] as WifiDirectState,
            localWifiIp = values[5] as String?,
            localHotspotInfo = values[6] as LocalHotspotInfo,
        )
    }

    val uiState: StateFlow<RadarUiState> = combine(
        networkSignalsFlow,
        container.deviceRepository.allDevices,
        _blipSoundEnabled,
        _hasHotspotPermission,
        _tickNowMs,
        _statusBanner,
    ) { values ->
        val signals = values[0] as WifiTransportSignals
        @Suppress("UNCHECKED_CAST")
        val savedDevices = values[1] as List<DeviceEntity>
        val soundOn = values[2] as Boolean
        val hasHotspotPerm = values[3] as Boolean
        val nowMs = values[4] as Long
        val banner = values[5] as String?

        val dots = fuseRadarDots(
            bleDevices = emptyList(),
            connectedPeers = signals.connectedPeers,
            wifiPeers = signals.wifiPeers,
            wifiDirectState = signals.p2pState,
            savedDevices = savedDevices,
            nowMs = nowMs,
            wifiRttByPeerId = signals.wifiRttMs,
        )

        val activeIds = dots.map { it.shortId }.toSet()
        val hasNewPeer = activeIds.any { it !in seenShortIds }
        seenShortIds.retainAll(activeIds)
        if (hasNewPeer) {
            seenShortIds.addAll(activeIds)
            _newDeviceEventSeq.update { it + 1L }
            if (soundOn) {
                RadarBlipPlayer.playBlip(viewModelScope)
            }
        }

        val wifiReady = !signals.localWifiIp.isNullOrBlank() ||
            signals.localHotspotInfo.isActive ||
            signals.p2pState.isConnected ||
            signals.p2pState.isP2pEnabled
        val scanningAny = signals.isRadarActive ||
            signals.p2pState.isDiscovering ||
            signals.wifiPeers.isNotEmpty() ||
            signals.localHotspotInfo.isActive

        RadarUiState(
            isScanning = scanningAny,
            isWifiReady = wifiReady,
            localHotspotActive = signals.localHotspotInfo.isActive,
            localWifiIp = signals.localWifiIp,
            hasHotspotPermission = hasHotspotPerm,
            blipSoundEnabled = soundOn,
            dots = dots,
            statusBanner = banner,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        RadarUiState(
            hasHotspotPermission = container.permissionManager.hasHotspotPermissions(),
            localHotspotActive = container.connectionManager.localHotspotInfo.value.isActive,
            localWifiIp = container.connectionManager.localWifiIp.value,
        ),
    )

    fun startRadar() {
        _hasHotspotPermission.value = container.permissionManager.hasHotspotPermissions()
        container.wifiLanManager.refreshLocalIp()
        container.connectionManager.startListeningAndAdvertising()
        container.connectionManager.startRadarScanning()
    }

    fun stopRadar() {
        container.connectionManager.stopRadarScanning()
    }

    fun refreshPermissions() {
        _hasHotspotPermission.value = container.permissionManager.hasHotspotPermissions()
        container.wifiLanManager.refreshLocalIp()
        container.connectionManager.startListeningAndAdvertising()
        container.connectionManager.startRadarScanning()
    }

    fun missingHotspotPermissions(): List<String> =
        container.permissionManager.requiredHotspotPermissions()

    fun startHotspot() {
        container.connectionManager.startLocalOnlyHotspot()
    }

    fun stopHotspot() {
        container.connectionManager.stopLocalOnlyHotspot()
    }

    fun toggleBlipSound() {
        _blipSoundEnabled.value = !_blipSoundEnabled.value
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun openChatForDot(
        dot: RadarPeerDot,
        onOpenChat: (String) -> Unit,
    ) {
        val targetId = dot.matchedDeviceId
        if (!targetId.isNullOrBlank()) {
            if (!dot.isConnected) {
                viewModelScope.launch {
                    val saved = container.deviceRepository.getDevice(targetId)
                    val wifiPeer = container.connectionManager.wifiDiscoveredPeers.value
                        .firstOrNull { it.deviceId == targetId }
                    when {
                        wifiPeer != null -> container.connectionManager.sendFriendRequestOverWifi(wifiPeer)
                        dot.wifiHostAddress != null -> container.connectionManager.sendFriendRequestOverWifi(
                            WifiDiscoveredPeer(
                                deviceId = targetId,
                                shortId = dot.shortId,
                                displayName = dot.displayName,
                                fingerprint = saved?.publicKeyFingerprint.orEmpty(),
                                hostAddress = dot.wifiHostAddress,
                                tcpPort = dot.wifiPort.takeIf { it > 0 } ?: Constants.WIFI_LAN_TCP_PORT,
                                lastSeenAt = dot.lastSeenAt,
                            ),
                        )
                        !dot.wifiDirectAddress.isNullOrBlank() ->
                            container.connectionManager.connectWifiDirectPeer(dot.wifiDirectAddress)
                    }
                }
            }
            onOpenChat(targetId)
        } else if (dot.wifiHostAddress != null) {
            val synthesizedPeer = container.connectionManager.wifiDiscoveredPeers.value
                .firstOrNull { it.hostAddress == dot.wifiHostAddress || it.shortId == dot.shortId }
            if (synthesizedPeer != null) {
                container.connectionManager.sendFriendRequestOverWifi(synthesizedPeer)
                _statusBanner.value = "Wi-Fi connection request sent to ${dot.displayName}."
            }
        } else if (!dot.wifiDirectAddress.isNullOrBlank()) {
            container.connectionManager.connectWifiDirectPeer(dot.wifiDirectAddress)
            _statusBanner.value = "Connecting via Wi-Fi Direct to ${dot.displayName}..."
        }
    }

    fun connectForAction(dot: RadarPeerDot): String? {
        val targetId = dot.matchedDeviceId
        if (!targetId.isNullOrBlank() && dot.isConnected) {
            return targetId
        }
        val wifiPeer = if (!targetId.isNullOrBlank()) {
            container.connectionManager.wifiDiscoveredPeers.value.firstOrNull { it.deviceId == targetId }
        } else {
            container.connectionManager.wifiDiscoveredPeers.value.firstOrNull {
                it.shortId == dot.shortId || it.hostAddress == dot.wifiHostAddress
            }
        }
        when {
            wifiPeer != null -> {
                container.connectionManager.sendFriendRequestOverWifi(wifiPeer)
                _statusBanner.value = "Connecting via Wi-Fi to ${dot.displayName}..."
            }
            !dot.wifiDirectAddress.isNullOrBlank() -> {
                container.connectionManager.connectWifiDirectPeer(dot.wifiDirectAddress)
                _statusBanner.value = "Connecting via Wi-Fi Direct to ${dot.displayName}..."
            }
            else -> {
                _statusBanner.value = "${dot.displayName} is not connected over Wi-Fi yet."
            }
        }
        return null
    }

    override fun onCleared() {
        stopRadar()
        super.onCleared()
    }

    companion object {
        fun rttToRssi(rttMs: Long?): Int = when {
            rttMs == null -> -52
            rttMs <= 12L -> -46
            rttMs <= 35L -> -54
            rttMs <= 75L -> -64
            rttMs <= 140L -> -74
            else -> -82
        }

        fun fuseRadarDots(
            bleDevices: List<DiscoveredDevice>,
            connectedPeers: List<ConnectedPeer>,
            wifiPeers: List<WifiDiscoveredPeer>,
            wifiDirectState: WifiDirectState,
            savedDevices: List<DeviceEntity>,
            nowMs: Long = System.currentTimeMillis(),
            wifiRttByPeerId: Map<String, Long> = emptyMap(),
        ): List<RadarPeerDot> {
            val result = mutableListOf<RadarPeerDot>()
            val seenDeviceIds = mutableSetOf<String>()
            val seenShortIds = mutableSetOf<String>()
            val seenNamesLower = mutableSetOf<String>()
            val wifiByDeviceId = wifiPeers.associateBy { it.deviceId }

            fun resolveSaved(shortId: String, deviceId: String? = null, name: String? = null): DeviceEntity? {
                if (!deviceId.isNullOrBlank()) {
                    savedDevices.firstOrNull { !it.isBlocked && it.id == deviceId }?.let { return it }
                }
                savedDevices.firstOrNull { saved ->
                    !saved.isBlocked && (
                        BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(saved.id)) == shortId ||
                            saved.id == shortId
                        )
                }?.let { return it }
                val clean = name?.trim().orEmpty()
                if (clean.isNotBlank()) {
                    return savedDevices.firstOrNull {
                        !it.isBlocked &&
                            (it.displayName.equals(clean, ignoreCase = true) || it.nickname.equals(clean, ignoreCase = true))
                    }
                }
                return null
            }

            // 1. Optional legacy discovered input (empty in Wi-Fi-only runtime)
            bleDevices.forEach { disc ->
                val ageMs = (nowMs - disc.lastSeenAt).coerceAtLeast(0L)
                val alpha = RadarMath.dotAlphaForAge(ageMs)
                if (alpha <= 0.01f) return@forEach

                val savedMatch = resolveSaved(disc.shortId)
                val connectedMatch = if (savedMatch != null) {
                    connectedPeers.firstOrNull { it.deviceId == savedMatch.id }
                } else {
                    connectedPeers.firstOrNull {
                        BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(it.deviceId)) == disc.shortId
                    }
                }
                val resolvedId = savedMatch?.id ?: connectedMatch?.deviceId
                val wifiMatch = resolvedId?.let { wifiByDeviceId[it] }
                    ?: wifiPeers.firstOrNull { it.shortId == disc.shortId }

                val isTrusted = savedMatch?.isTrusted == true || disc.isTrusted || connectedMatch?.isTrusted == true
                val isKnown = savedMatch != null || connectedMatch != null
                val displayName = savedMatch?.nickname?.takeIf { it.isNotBlank() }
                    ?: savedMatch?.displayName?.takeIf { it.isNotBlank() }
                    ?: connectedMatch?.displayName?.takeIf { it.isNotBlank() }
                    ?: wifiMatch?.displayName?.takeIf { it.isNotBlank() }
                    ?: disc.displayName

                val smoothedRssi = disc.rssi.toFloat()
                val meters = RadarMath.estimateDistanceMeters(smoothedRssi)
                result.add(
                    RadarPeerDot(
                        shortId = disc.shortId,
                        matchedDeviceId = resolvedId ?: wifiMatch?.deviceId,
                        displayName = displayName,
                        avatarPath = savedMatch?.profileImage,
                        rssi = disc.rssi,
                        estimatedMeters = meters,
                        distanceRange = RadarMath.distanceRangeFor(smoothedRssi),
                        signalTier = RadarMath.signalTierFor(smoothedRssi),
                        angleDeg = RadarMath.angleDegreesForDevice(disc.shortId),
                        ringFraction = RadarMath.distanceToRingFraction(meters),
                        alpha = alpha,
                        lastSeenAt = disc.lastSeenAt,
                        isTrusted = isTrusted,
                        isKnownDevice = isKnown,
                        isConnected = connectedMatch != null,
                        transportSource = if (connectedMatch != null) RadarTransportSource.CONNECTED else RadarTransportSource.WIFI_LAN,
                        wifiHostAddress = wifiMatch?.hostAddress,
                        wifiPort = wifiMatch?.tcpPort ?: 0,
                    ),
                )
                resolvedId?.let { seenDeviceIds.add(it) }
                wifiMatch?.deviceId?.let { seenDeviceIds.add(it) }
                seenShortIds.add(disc.shortId)
                seenNamesLower.add(displayName.trim().lowercase())
            }

            // 2. Active Connected Wi-Fi / Hotspot / Direct Peers
            connectedPeers.forEach { peer ->
                if (peer.deviceId in seenDeviceIds) return@forEach
                val derivedShort = BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(peer.deviceId))
                if (derivedShort in seenShortIds) return@forEach

                val savedMatch = resolveSaved(derivedShort, deviceId = peer.deviceId)
                val wifiMatch = wifiByDeviceId[peer.deviceId]
                val syntheticRssi = rttToRssi(wifiRttByPeerId[peer.deviceId])
                val meters = RadarMath.estimateDistanceMeters(syntheticRssi.toFloat())
                val displayName = savedMatch?.nickname?.takeIf { it.isNotBlank() }
                    ?: savedMatch?.displayName?.takeIf { it.isNotBlank() }
                    ?: peer.displayName.ifBlank { "NEAR TALK Peer" }

                result.add(
                    RadarPeerDot(
                        shortId = derivedShort,
                        matchedDeviceId = peer.deviceId,
                        displayName = displayName,
                        avatarPath = savedMatch?.profileImage,
                        rssi = syntheticRssi,
                        estimatedMeters = meters,
                        distanceRange = RadarMath.distanceRangeFor(syntheticRssi.toFloat()),
                        signalTier = RadarMath.signalTierFor(syntheticRssi.toFloat()),
                        angleDeg = RadarMath.angleDegreesForDevice(derivedShort),
                        ringFraction = RadarMath.distanceToRingFraction(meters),
                        alpha = 1f,
                        lastSeenAt = nowMs,
                        isTrusted = savedMatch?.isTrusted == true || peer.isTrusted,
                        isKnownDevice = true,
                        isConnected = true,
                        transportSource = RadarTransportSource.CONNECTED,
                        wifiHostAddress = peer.remoteIpAddress ?: wifiMatch?.hostAddress,
                        wifiPort = wifiMatch?.tcpPort ?: 0,
                    ),
                )
                seenDeviceIds.add(peer.deviceId)
                seenShortIds.add(derivedShort)
                seenNamesLower.add(displayName.trim().lowercase())
            }

            // 3. Wi-Fi LAN / Hotspot / mDNS peers with live RTT-derived signal tier
            wifiPeers.forEach { wifiPeer ->
                if (wifiPeer.deviceId in seenDeviceIds) return@forEach
                val shortId = wifiPeer.shortId.ifBlank {
                    BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(wifiPeer.deviceId))
                }
                if (shortId in seenShortIds) return@forEach

                val savedMatch = resolveSaved(shortId, deviceId = wifiPeer.deviceId, name = wifiPeer.displayName)
                val displayName = savedMatch?.nickname?.takeIf { it.isNotBlank() }
                    ?: savedMatch?.displayName?.takeIf { it.isNotBlank() }
                    ?: wifiPeer.displayName.ifBlank { "Wi-Fi Peer" }
                val syntheticRssi = rttToRssi(wifiRttByPeerId[wifiPeer.deviceId])
                val meters = RadarMath.estimateDistanceMeters(syntheticRssi.toFloat())
                result.add(
                    RadarPeerDot(
                        shortId = shortId,
                        matchedDeviceId = wifiPeer.deviceId,
                        displayName = displayName,
                        avatarPath = savedMatch?.profileImage,
                        rssi = syntheticRssi,
                        estimatedMeters = meters,
                        distanceRange = RadarMath.distanceRangeFor(syntheticRssi.toFloat()),
                        signalTier = RadarMath.signalTierFor(syntheticRssi.toFloat()),
                        angleDeg = RadarMath.angleDegreesForDevice(shortId),
                        ringFraction = RadarMath.distanceToRingFraction(meters),
                        alpha = 0.96f,
                        lastSeenAt = wifiPeer.lastSeenAt,
                        isTrusted = savedMatch?.isTrusted == true,
                        isKnownDevice = savedMatch != null,
                        isConnected = false,
                        transportSource = RadarTransportSource.WIFI_LAN,
                        wifiHostAddress = wifiPeer.hostAddress,
                        wifiPort = wifiPeer.tcpPort,
                    ),
                )
                seenDeviceIds.add(wifiPeer.deviceId)
                seenShortIds.add(shortId)
                seenNamesLower.add(displayName.trim().lowercase())
            }

            // 4. Wi-Fi Direct P2P peers
            wifiDirectState.peers.forEach { p2pPeer ->
                val cleanName = p2pPeer.deviceName.trim()
                if (cleanName.isNotBlank() && cleanName.lowercase() in seenNamesLower) return@forEach
                val shortId = "P2P_${p2pPeer.deviceAddress.replace(":", "").takeLast(8)}"
                if (shortId in seenShortIds) return@forEach
                val savedMatch = resolveSaved(shortId, name = cleanName)
                val syntheticRssi = -56
                val meters = RadarMath.estimateDistanceMeters(syntheticRssi.toFloat())
                result.add(
                    RadarPeerDot(
                        shortId = shortId,
                        matchedDeviceId = savedMatch?.id,
                        displayName = cleanName.ifBlank { "Wi-Fi Direct Device" },
                        avatarPath = savedMatch?.profileImage,
                        rssi = syntheticRssi,
                        estimatedMeters = meters,
                        distanceRange = RadarMath.distanceRangeFor(syntheticRssi.toFloat()),
                        signalTier = RadarSignalTier.MEDIUM,
                        angleDeg = RadarMath.angleDegreesForDevice(shortId),
                        ringFraction = RadarMath.distanceToRingFraction(meters),
                        alpha = 0.9f,
                        lastSeenAt = nowMs,
                        isTrusted = savedMatch?.isTrusted == true,
                        isKnownDevice = savedMatch != null,
                        isConnected = false,
                        transportSource = RadarTransportSource.WIFI_DIRECT,
                        wifiDirectAddress = p2pPeer.deviceAddress,
                    ),
                )
                seenShortIds.add(shortId)
            }

            return result
        }
    }
}
