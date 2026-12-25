package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.WifiDirectState
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.TransferHistoryEntity
import com.example.messaging.FastShareHubState
import com.example.messaging.FastShareStep
import com.example.messaging.ReceiveLinkMode
import com.example.messaging.ShareTargetPeer
import com.example.util.ChatFileUtils
import com.example.util.QrPairingUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FastShareViewModel(private val container: AppContainer) : ViewModel() {

    val hubState: StateFlow<FastShareHubState> = container.fastShareOrchestrator.state
    val isScanning: StateFlow<Boolean> = container.connectionManager.isScanning
    val localHotspotInfo: StateFlow<LocalHotspotInfo> = container.connectionManager.localHotspotInfo
    val localWifiIp: StateFlow<String?> = container.connectionManager.localWifiIp
    val wifiDirectState: StateFlow<WifiDirectState> = container.connectionManager.wifiDirectState
    val incomingTransferRequest: StateFlow<com.example.messaging.IncomingTransferRequest?> =
        container.messageManager.fastShareManager.incomingTransferRequest
    val localFingerprint: String get() = container.securityManager.getLocalFingerprint()

    private val _isWifiEnabled = MutableStateFlow(container.connectionManager.isWifiHardwareEnabled())
    val isWifiEnabled: StateFlow<Boolean> = _isWifiEnabled.asStateFlow()

    val localDisplayName: StateFlow<String> = container.identityManager.userProfile
        .map { it.displayName.ifBlank { container.identityManager.defaultDeviceName() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), container.identityManager.defaultDeviceName())

    val localQrPayload: StateFlow<String> = combine(
        container.identityManager.userProfile,
        container.connectionManager.localWifiIp,
        container.connectionManager.localHotspotInfo,
        container.connectionManager.wifiDirectState,
    ) { profile, wifiIp, hs, p2p ->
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
            deviceId = profile.deviceId.ifBlank { "pending" },
            displayName = profile.displayName.ifBlank { container.identityManager.defaultDeviceName() },
            fingerprint = container.securityManager.getLocalFingerprint(),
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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val historyItems: StateFlow<List<TransferHistoryEntity>> =
        container.transferHistoryRepository.allTransfers
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val rawDiscoveryFlow = combine(
        container.connectionManager.connectedPeers,
        container.connectionManager.wifiDiscoveredPeers,
        container.connectionManager.wifiDirectState,
        container.deviceRepository.allDevices,
    ) { connected, wifiPeers, p2pState, savedDevices ->
        buildDeduplicatedTargets(connected, wifiPeers, p2pState, savedDevices)
    }

    val nearbyTargets: StateFlow<List<ShareTargetPeer>> = rawDiscoveryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun initEntry(mode: String?, peerId: String?) {
        _isWifiEnabled.value = container.connectionManager.isWifiHardwareEnabled()
        if (!peerId.isNullOrBlank()) {
            val connPeer = container.connectionManager.connectedPeers.value.firstOrNull { it.deviceId == peerId }
            val name = connPeer?.displayName ?: "Nearby Friend"
            container.fastShareOrchestrator.selectPreconnectedPeer(peerId, name)
            container.fastShareOrchestrator.openStep(FastShareStep.FILE_SELECTION)
            return
        }
        when (mode) {
            "send" -> {
                container.fastShareOrchestrator.startDiscoveryForSend()
                container.fastShareOrchestrator.openStep(FastShareStep.NEARBY_DEVICES)
            }
            "receive" -> container.fastShareOrchestrator.enterReceiveMode()
            "history" -> container.fastShareOrchestrator.openStep(FastShareStep.HISTORY)
            else -> container.fastShareOrchestrator.openStep(FastShareStep.HUB)
        }
    }

    fun openStep(step: FastShareStep) {
        _isWifiEnabled.value = container.connectionManager.isWifiHardwareEnabled()
        when (step) {
            FastShareStep.NEARBY_DEVICES -> container.fastShareOrchestrator.startDiscoveryForSend()
            FastShareStep.RECEIVE -> container.fastShareOrchestrator.enterReceiveMode()
            else -> Unit
        }
        container.fastShareOrchestrator.openStep(step)
    }

    fun refreshWifiState() {
        _isWifiEnabled.value = container.connectionManager.isWifiHardwareEnabled()
        container.connectionManager.pulseWifiDiscovery()
    }

    fun respondToIncomingTransfer(transferId: String, accept: Boolean) {
        container.messageManager.fastShareManager.respondToIncomingTransfer(transferId, accept)
    }

    fun startScanNearby() {
        container.fastShareOrchestrator.startDiscoveryForSend()
    }

    fun stopScanNearby() {
        container.connectionManager.stopWifiDirectDiscovery()
    }

    fun pairWithQr(raw: String) {
        val parsed = QrPairingUtils.parsePayloadString(raw)
        if (parsed == null) {
            _feedbackMessage.value = "Invalid NEAR TALK QR code."
            return
        }
        container.fastShareOrchestrator.connectViaQrForShare(parsed)
    }

    fun hasHotspotPermissions(): Boolean = container.permissionManager.hasHotspotPermissions()
    fun requiredHotspotPermissions(): List<String> = container.permissionManager.requiredHotspotPermissions()

    fun startAppHotspot() = container.fastShareOrchestrator.setReceiveLinkMode(ReceiveLinkMode.HOTSPOT)
    fun stopAppHotspot() = container.connectionManager.stopLocalOnlyHotspot()
    fun createWifiDirectGroup() = container.fastShareOrchestrator.setReceiveLinkMode(ReceiveLinkMode.WIFI_DIRECT)
    fun setReceiveLinkMode(mode: ReceiveLinkMode) = container.fastShareOrchestrator.setReceiveLinkMode(mode)

    fun connectToPeer(target: ShareTargetPeer) {
        container.fastShareOrchestrator.connectToTargetPeer(target)
    }

    fun retryConnect() = container.fastShareOrchestrator.retryLastConnect()
    fun cancelConnecting() = container.fastShareOrchestrator.cancelConnecting()

    fun addPickedUris(uris: List<Uri>) = container.fastShareOrchestrator.addUrisToBasket(uris)
    fun addNearTalkApk() = container.fastShareOrchestrator.addApkSelfToBasket()
    fun removeSelectedFile(id: String) = container.fastShareOrchestrator.removeFromBasket(id)
    fun clearSelectedFiles() = container.fastShareOrchestrator.clearBasket()

    fun startSending() = container.fastShareOrchestrator.startSendingBasket(alsoPostInChat = false)

    fun pauseItem(id: String) = container.fastShareOrchestrator.pauseItem(id)
    fun resumeItem(id: String) = container.fastShareOrchestrator.resumeItem(id)
    fun cancelItem(id: String) = container.fastShareOrchestrator.cancelItem(id)
    fun pauseAll() = container.fastShareOrchestrator.pauseAll()
    fun resumeAll() = container.fastShareOrchestrator.resumeAll()
    fun cancelAll() = container.fastShareOrchestrator.cancelAll()
    fun retryFailed() = container.fastShareOrchestrator.retryFailedItems(alsoPostInChat = false)

    fun openFile(filePath: String, mimeType: String?) {
        val ok = ChatFileUtils.openFileWithSystemViewer(container.appContext, filePath, mimeType)
        if (!ok) {
            _feedbackMessage.value = "No viewer app found or file no longer exists."
        }
    }

    fun saveToDownloads(filePath: String, fileName: String, mimeType: String?) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                ChatFileUtils.saveFileToDownloads(container.appContext, filePath, fileName, mimeType)
            }
            _feedbackMessage.value = if (saved) {
                "Saved '$fileName' to Downloads/NEAR TALK."
            } else {
                "Could not save '$fileName' to Downloads."
            }
        }
    }

    fun deleteHistoryItem(id: String) {
        viewModelScope.launch {
            container.transferHistoryRepository.deleteById(id)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            container.transferHistoryRepository.clearAll()
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    private fun buildDeduplicatedTargets(
        connected: List<ConnectedPeer>,
        wifiPeers: List<WifiDiscoveredPeer>,
        p2pState: WifiDirectState,
        savedDevices: List<DeviceEntity>,
    ): List<ShareTargetPeer> {
        val list = mutableListOf<ShareTargetPeer>()
        val seenIds = mutableSetOf<String>()
        val seenNamesLower = mutableSetOf<String>()

        connected
            .filter { it.transportMedium.isWifiBased }
            .forEach { peer ->
                list.add(ShareTargetPeer.Connected(peer))
                seenIds.add(peer.deviceId)
                seenNamesLower.add(peer.displayName.trim().lowercase())
            }

        wifiPeers.forEach { wifi ->
            if (wifi.deviceId !in seenIds) {
                list.add(ShareTargetPeer.WifiLan(wifi))
                seenIds.add(wifi.deviceId)
                seenNamesLower.add(wifi.displayName.trim().lowercase())
            }
        }

        p2pState.peers.forEach { p2p ->
            val cleanName = p2p.deviceName.trim().lowercase()
            if (cleanName.isBlank() || cleanName !in seenNamesLower) {
                list.add(ShareTargetPeer.WifiDirect(p2p))
                if (cleanName.isNotBlank()) seenNamesLower.add(cleanName)
            }
        }

        savedDevices
            .filter { !it.isBlocked && it.isTrusted && it.id !in seenIds }
            .forEach { saved ->
                list.add(ShareTargetPeer.Saved(saved))
                seenIds.add(saved.id)
            }

        return list
    }
}
