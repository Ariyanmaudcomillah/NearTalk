package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.DiscoveredDevice
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.WifiDirectState
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.core.BluetoothHardwareStatus
import com.example.data.local.entities.DeviceEntity
import com.example.data.repository.UserProfile
import com.example.util.QrPairingUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NearbyViewModel(private val container: AppContainer) : ViewModel() {
    val bluetoothHardware: StateFlow<BluetoothHardwareStatus> = container.bluetoothManager.hardwareStatus
    val isScanning: StateFlow<Boolean> = container.connectionManager.isScanning
    val isAdvertising: StateFlow<Boolean> = container.connectionManager.isAdvertising
    val bleAdvertiseError: StateFlow<String?> = container.connectionManager.bleAdvertiseError
    val requiresLocationEnable: StateFlow<Boolean> = container.connectionManager.requiresLocationEnable
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = container.connectionManager.discoveredDevices
    val scanStatusMessage: StateFlow<String?> = container.connectionManager.scanStatusMessage
    val connectionState: StateFlow<ConnectionState> = container.connectionManager.connectionState
    val connectedPeer: StateFlow<ConnectedPeer?> = container.connectionManager.connectedPeer
    val connectedPeers: StateFlow<List<ConnectedPeer>> = container.connectionManager.connectedPeers
    val meshReachablePeers: StateFlow<Map<String, com.example.core.MeshPeerRoute>> =
        container.connectionManager.meshReachablePeers
    val outgoingRequestTarget: StateFlow<String?> = container.connectionManager.outgoingRequestTarget
    val outgoingRequestTargetShortId: StateFlow<String?> = container.connectionManager.outgoingRequestTargetShortId
    val errorMessage: StateFlow<String?> = container.connectionManager.errorMessage
    val wifiDiscoveredPeers: StateFlow<List<WifiDiscoveredPeer>> = container.connectionManager.wifiDiscoveredPeers
    val localWifiIp: StateFlow<String?> = container.connectionManager.localWifiIp
    val localHotspotInfo: StateFlow<LocalHotspotInfo> = container.connectionManager.localHotspotInfo
    val wifiDirectState: StateFlow<WifiDirectState> = container.connectionManager.wifiDirectState

    val savedDevices: StateFlow<List<DeviceEntity>> = container.deviceRepository.allDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val localFingerprint: String = container.securityManager.getLocalFingerprint()

    val localQrPayload: StateFlow<String> = combine(
        container.identityManager.userProfile,
        container.connectionManager.localWifiIp,
        container.connectionManager.localHotspotInfo,
        container.connectionManager.wifiDirectState,
    ) { profile: UserProfile, wifiIp: String?, hs: LocalHotspotInfo, p2p: WifiDirectState ->
        if (profile.deviceId.isBlank()) {
            ""
        } else {
            val useHotspotCreds = hs.isActive && hs.ssid.isNotBlank() && hs.passphrase.isNotBlank()
            val useP2pCreds = !useHotspotCreds && p2p.isConnected && p2p.isGroupOwner &&
                !p2p.groupNetworkName.isNullOrBlank() && !p2p.groupPassphrase.isNullOrBlank()
            val resolvedIp = when {
                hs.isActive && hs.hostIpAddress.isNotBlank() -> hs.hostIpAddress
                p2p.isConnected && !p2p.groupOwnerAddress.isNullOrBlank() -> p2p.groupOwnerAddress
                !wifiIp.isNullOrBlank() -> wifiIp
                else -> null
            }
            QrPairingUtils.buildPayloadString(
                deviceId = profile.deviceId,
                displayName = profile.displayName.ifBlank { container.identityManager.defaultDeviceName() },
                fingerprint = localFingerprint,
                hostIp = resolvedIp,
                tcpPort = container.connectionManager.getListeningTcpPort(),
                hotspotSsid = when {
                    useHotspotCreds -> hs.ssid
                    useP2pCreds -> p2p.groupNetworkName
                    else -> null
                },
                hotspotPassphrase = when {
                    useHotspotCreds -> hs.passphrase
                    useP2pCreds -> p2p.groupPassphrase
                    else -> null
                },
                p2pMac = container.connectionManager.getWifiDirectDeviceAddress()?.takeIf { it.isNotBlank() },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val localDisplayName: StateFlow<String> = container.identityManager.userProfile
        .combine(MutableStateFlow(Unit)) { profile, _ ->
            profile.displayName.ifBlank { container.identityManager.defaultDeviceName() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "NEAR TALK User")

    private val _qrStatusMessage = MutableStateFlow<String?>(null)
    val qrStatusMessage: StateFlow<String?> = _qrStatusMessage.asStateFlow()

    fun hasBluetoothPermissions(): Boolean = container.permissionManager.hasBluetoothPermissions()

    fun missingBluetoothPermissions(): List<String> = container.permissionManager.missingBluetoothPermissions()

    fun needsLocationToggle(): Boolean = container.permissionManager.needsLocationToggleForBleScan()

    fun refreshHardwareAndPermissions() {
        container.bluetoothManager.refreshStatus()
        container.wifiLanManager.refreshLocalIp()
        container.connectionManager.startListeningAndAdvertising()
    }

    fun connectManualIp(ipAddress: String): Boolean =
        container.connectionManager.connectToManualIp(ipAddress)

    fun startScan() {
        container.bluetoothManager.refreshStatus()
        container.connectionManager.startListeningAndAdvertising()
        container.connectionManager.startDiscovery()
    }

    fun stopScan() {
        container.connectionManager.stopDiscovery()
    }

    fun sendFriendRequest(device: DiscoveredDevice) {
        container.connectionManager.sendFriendRequest(device)
    }

    fun sendWifiFriendRequest(wifiPeer: WifiDiscoveredPeer) {
        container.connectionManager.sendFriendRequestOverWifi(wifiPeer)
    }

    fun hasHotspotPermissions(): Boolean = container.permissionManager.hasHotspotPermissions()

    fun requiredHotspotPermissions(): List<String> = container.permissionManager.requiredHotspotPermissions()

    fun startLocalOnlyHotspot() {
        container.connectionManager.startLocalOnlyHotspot()
    }

    fun stopLocalOnlyHotspot() {
        container.connectionManager.stopLocalOnlyHotspot()
    }

    fun clearHotspotError() {
        container.connectionManager.clearHotspotError()
    }

    fun startWifiDirectDiscovery() {
        container.connectionManager.startWifiDirectDiscovery()
    }

    fun stopWifiDirectDiscovery() {
        container.connectionManager.stopWifiDirectDiscovery()
    }

    fun createWifiDirectGroup() {
        container.connectionManager.createWifiDirectGroup()
    }

    fun connectWifiDirectPeer(deviceAddress: String) {
        container.connectionManager.connectWifiDirectPeer(deviceAddress)
    }

    fun disconnectWifiDirect() {
        container.connectionManager.disconnectWifiDirect()
    }

    fun clearWifiDirectError() {
        container.connectionManager.clearWifiDirectError()
    }

    fun cancelOutgoingRequest() {
        container.connectionManager.cancelOutgoingRequest()
    }

    fun reconnectSaved(device: DeviceEntity): Boolean {
        return container.connectionManager.connectToSavedDevice(device)
    }

    fun disconnect() {
        container.connectionManager.disconnect()
    }

    fun disconnectPeer(peerDeviceId: String) {
        container.connectionManager.disconnect(peerDeviceId = peerDeviceId)
    }

    fun pairWithScannedQr(rawPayload: String) {
        val parsed = QrPairingUtils.parsePayloadString(rawPayload)
        if (parsed == null) {
            _qrStatusMessage.value = "Invalid NEAR TALK QR code."
            return
        }
        viewModelScope.launch {
            _qrStatusMessage.value = container.connectionManager.pairAndConnectFromQr(parsed)
        }
    }

    fun clearQrStatus() {
        _qrStatusMessage.value = null
    }
}
