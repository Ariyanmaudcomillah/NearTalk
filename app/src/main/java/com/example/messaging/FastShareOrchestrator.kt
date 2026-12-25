package com.example.messaging

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDirectPeer
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.core.ConnectionManager
import com.example.core.DeviceIdentityManager
import com.example.core.PermissionManager
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.local.entities.TransferHistoryEntity
import com.example.data.repository.DeviceRepository
import com.example.data.repository.MessageRepository
import com.example.data.repository.TransferHistoryRepository
import com.example.service.BluetoothService
import com.example.util.ChatFileUtils
import com.example.util.Constants
import com.example.util.Logger
import com.example.util.ShareFileCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class FastShareStep {
    HUB,
    RECEIVE,
    NEARBY_DEVICES,
    CONNECTING,
    FILE_SELECTION,
    PROGRESS,
    COMPLETED,
    HISTORY,
}

enum class ReceiveLinkMode {
    HOTSPOT,
    WIFI_DIRECT,
}

enum class ConnectingPeerStatus {
    IDLE,
    CONNECTING,
    CONNECTED,
    FAILED,
}

enum class QueueTransferStatus {
    QUEUED,
    PREPARING,
    TRANSFERRING,
    PAUSED,
    RECOVERING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class SelectedShareFile(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: ShareFileCategory,
)

data class FastShareQueueItem(
    val id: String,
    val batchId: String,
    val fileName: String,
    val mimeType: String,
    val category: ShareFileCategory,
    val sizeBytes: Long,
    val bytesTransferred: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = 0L,
    val status: QueueTransferStatus = QueueTransferStatus.QUEUED,
    val sha256Hex: String = "",
    val sha256Verified: Boolean = false,
    val localPath: String = "",
    val transportLabel: String = "Wi-Fi",
    val recoveryNote: String? = null,
    val errorReason: String? = null,
    val isWaitingApproval: Boolean = false,
    val isOutgoing: Boolean = true,
    val startedAtMs: Long = 0L,
    val completedAtMs: Long = 0L,
) {
    val progressFraction: Float
        get() = when {
            status == QueueTransferStatus.COMPLETED -> 1f
            sizeBytes > 0L -> (bytesTransferred.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

sealed class ShareTargetPeer {
    abstract val key: String
    abstract val displayName: String
    abstract val transportHint: String
    abstract val isConnected: Boolean

    data class Connected(val peer: ConnectedPeer) : ShareTargetPeer() {
        override val key: String = "conn_${peer.deviceId}"
        override val displayName: String = peer.displayName
        override val transportHint: String = when (peer.transportMedium) {
            TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct P2P"
            TransportMedium.WIFI_HOTSPOT -> "Hotspot / Wi-Fi (${peer.remoteIpAddress ?: "High-Speed"})"
            else -> "Wi-Fi Ready"
        }
        override val isConnected: Boolean = true
    }

    data class WifiLan(val peer: WifiDiscoveredPeer) : ShareTargetPeer() {
        override val key: String = "wifi_${peer.deviceId}"
        override val displayName: String = peer.displayName
        override val transportHint: String = "Wi-Fi LAN (${peer.hostAddress})"
        override val isConnected: Boolean = false
    }

    data class WifiDirect(val peer: WifiDirectPeer) : ShareTargetPeer() {
        override val key: String = "p2p_${peer.deviceAddress}"
        override val displayName: String = peer.deviceName.ifBlank { "Wi-Fi Direct Device" }
        override val transportHint: String = "Wi-Fi Direct P2P"
        override val isConnected: Boolean = false
    }

    data class Saved(val entity: DeviceEntity) : ShareTargetPeer() {
        override val key: String = "saved_${entity.id}"
        override val displayName: String = entity.nickname.ifBlank { entity.displayName }
        override val transportHint: String = "Saved Friend (Wi-Fi)"
        override val isConnected: Boolean = false
    }
}

data class FastShareHubState(
    val activeStep: FastShareStep = FastShareStep.HUB,
    val receiveLinkMode: ReceiveLinkMode = ReceiveLinkMode.HOTSPOT,
    val selectedPeerId: String? = null,
    val selectedPeerName: String? = null,
    val selectedPeerTransport: String = "",
    val connectingStatus: ConnectingPeerStatus = ConnectingPeerStatus.IDLE,
    val connectingStepLabel: String = "",
    val connectingError: String? = null,
    val selectedBasket: List<SelectedShareFile> = emptyList(),
    val queueItems: List<FastShareQueueItem> = emptyList(),
    val receivedLiveItems: List<FastShareQueueItem> = emptyList(),
    val batchStartedAtMs: Long = 0L,
    val batchCompletedAtMs: Long = 0L,
    val isBatchPaused: Boolean = false,
    val isBatchRunning: Boolean = false,
    val currentBatchId: String = "",
) {
    val totalSelectedBytes: Long get() = selectedBasket.sumOf { it.sizeBytes }
    val batchTotalBytes: Long get() = queueItems.sumOf { it.sizeBytes }
    val batchTransferredBytes: Long
        get() = queueItems.sumOf { item ->
            if (item.status == QueueTransferStatus.COMPLETED) item.sizeBytes else item.bytesTransferred
        }
    val batchSpeedBytesPerSec: Long
        get() = queueItems.firstOrNull { it.status == QueueTransferStatus.TRANSFERRING }?.speedBytesPerSec ?: 0L
    val batchEtaSeconds: Long
        get() {
            val remaining = (batchTotalBytes - batchTransferredBytes).coerceAtLeast(0L)
            val spd = batchSpeedBytesPerSec
            return if (spd > 0L && remaining > 0L) (remaining / spd).coerceAtLeast(1L) else 0L
        }
    val completedCount: Int get() = queueItems.count { it.status == QueueTransferStatus.COMPLETED }
    val failedCount: Int get() = queueItems.count { it.status == QueueTransferStatus.FAILED }
}

class FastShareOrchestrator(
    private val context: Context,
    private val connectionManager: ConnectionManager,
    private val messageManager: MessageManager,
    private val messageRepository: MessageRepository,
    private val deviceRepository: DeviceRepository,
    private val transferHistoryRepository: TransferHistoryRepository,
    private val identityManager: DeviceIdentityManager,
    private val permissionManager: PermissionManager,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(FastShareHubState())
    val state: StateFlow<FastShareHubState> = _state.asStateFlow()

    private val localFilesByItemId = mutableMapOf<String, File>()
    private val uriByItemId = mutableMapOf<String, Uri>()

    private var connectJob: Job? = null
    private var batchJob: Job? = null
    private var lastConnectTarget: ShareTargetPeer? = null
    private var lastConnectQr: com.example.util.QrPeerPayload? = null

    init {
        // Persist incoming FastShare TCP transfers automatically into Room transfer_history
        scope.launch {
            messageManager.fastShareManager.incomingTransferEvents.collect { event ->
                val peerName = runCatching {
                    connectionManager.connectedPeers.value.firstOrNull { it.deviceId == event.senderDeviceId }?.displayName
                        ?: deviceRepository.getDevice(event.senderDeviceId)?.let { it.nickname.ifBlank { it.displayName } }
                }.getOrNull() ?: "Nearby Friend"

                val category = ChatFileUtils.classifyCategory(event.fileName, event.mimeType)
                transferHistoryRepository.recordTransfer(
                    TransferHistoryEntity(
                        id = event.transferId,
                        batchId = "in_${event.completedAt / 10_000L}",
                        peerDeviceId = event.senderDeviceId,
                        peerName = peerName,
                        fileName = event.fileName,
                        mimeType = event.mimeType,
                        category = category.name,
                        sizeBytes = event.sizeBytes,
                        sha256Hex = event.sha256Hex,
                        sha256Verified = event.sha256Verified,
                        localPath = event.localPath,
                        isOutgoing = false,
                        transportMedium = event.transportLabel,
                        status = "COMPLETED",
                        avgSpeedBytesPerSec = event.avgSpeedBytesPerSec,
                        createdAt = event.completedAt,
                        completedAt = event.completedAt,
                    ),
                )

                val item = FastShareQueueItem(
                    id = event.transferId,
                    batchId = "incoming",
                    fileName = event.fileName,
                    mimeType = event.mimeType,
                    category = category,
                    sizeBytes = event.sizeBytes,
                    bytesTransferred = event.sizeBytes,
                    speedBytesPerSec = event.avgSpeedBytesPerSec,
                    status = QueueTransferStatus.COMPLETED,
                    sha256Hex = event.sha256Hex,
                    sha256Verified = event.sha256Verified,
                    localPath = event.localPath,
                    transportLabel = event.transportLabel,
                    isOutgoing = false,
                    completedAtMs = event.completedAt,
                )
                _state.update { st ->
                    st.copy(
                        receivedLiveItems = (listOf(item) + st.receivedLiveItems.filterNot { it.id == item.id }).take(25),
                    )
                }
            }
        }

        // Mirror live outgoing & incoming TransferStats onto queue items for smooth MB/s + ETA updates
        scope.launch {
            combine(
                messageManager.fastShareManager.transferStats,
                messageManager.fastShareManager.waitingApprovalTransferIds,
            ) { statsMap, waitingIds -> statsMap to waitingIds }.collect { (statsMap, waitingIds) ->
                _state.update { st ->
                    if (st.queueItems.isEmpty() && statsMap.values.none { !it.isOutgoing } && waitingIds.isEmpty()) {
                        return@update st
                    }

                    val updatedQueue = st.queueItems.map { item ->
                        val live = statsMap[item.id]
                        val waiting = item.id in waitingIds
                        if (live != null && item.isOutgoing &&
                            (item.status == QueueTransferStatus.TRANSFERRING || item.status == QueueTransferStatus.PAUSED || item.status == QueueTransferStatus.RECOVERING)
                        ) {
                            item.copy(
                                bytesTransferred = live.bytesTransferred,
                                speedBytesPerSec = if (live.isPaused || waiting) 0L else live.speedBytesPerSec,
                                etaSeconds = if (waiting) 0L else live.etaSeconds,
                                status = if (live.isPaused) QueueTransferStatus.PAUSED else item.status,
                                isWaitingApproval = waiting,
                            )
                        } else if (item.isOutgoing && item.isWaitingApproval != waiting) {
                            item.copy(isWaitingApproval = waiting)
                        } else {
                            item
                        }
                    }

                    val liveIncoming = statsMap.values
                        .filter { !it.isOutgoing }
                        .map { stat ->
                            FastShareQueueItem(
                                id = stat.messageId,
                                batchId = "incoming_live",
                                fileName = stat.fileName,
                                mimeType = "application/octet-stream",
                                category = ChatFileUtils.classifyCategory(stat.fileName, null),
                                sizeBytes = stat.totalBytes,
                                bytesTransferred = stat.bytesTransferred,
                                speedBytesPerSec = stat.speedBytesPerSec,
                                etaSeconds = stat.etaSeconds,
                                status = if (stat.isPaused) QueueTransferStatus.PAUSED else QueueTransferStatus.TRANSFERRING,
                                transportLabel = if (stat.isWifiTurbo) "Wi-Fi Turbo" else "Wi-Fi LAN",
                                isOutgoing = false,
                                startedAtMs = stat.startedAtMs,
                            )
                        }

                    val completedIn = st.receivedLiveItems.filter { it.status == QueueTransferStatus.COMPLETED && it.id !in statsMap.keys }
                    st.copy(
                        queueItems = updatedQueue,
                        receivedLiveItems = (liveIncoming + completedIn).take(25),
                    )
                }
            }
        }
    }

    fun openStep(step: FastShareStep) {
        _state.update { it.copy(activeStep = step) }
    }

    fun selectPreconnectedPeer(peerId: String, peerName: String) {
        val medium = connectionManager.transportMediumForPeer(peerId)
        val label = when (medium) {
            TransportMedium.WIFI_HOTSPOT -> "App Hotspot"
            TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
            else -> "Wi-Fi Turbo"
        }
        _state.update {
            it.copy(
                selectedPeerId = peerId,
                selectedPeerName = peerName,
                selectedPeerTransport = label,
                connectingStatus = ConnectingPeerStatus.CONNECTED,
                connectingError = null,
            )
        }
    }

    fun startDiscoveryForSend() {
        connectionManager.markFastShareWindowActive()
        connectionManager.startDiscovery()
    }

    fun enterReceiveMode() {
        connectionManager.markFastShareWindowActive()
        connectionManager.startListeningAndAdvertising()
        connectionManager.pulseWifiDiscovery()
        val effectiveMode = if (connectionManager.wifiDirectState.value.isConnected && !connectionManager.localHotspotInfo.value.isActive) {
            ReceiveLinkMode.WIFI_DIRECT
        } else {
            _state.value.receiveLinkMode
        }
        _state.update { it.copy(activeStep = FastShareStep.RECEIVE, receiveLinkMode = effectiveMode) }
        if (!permissionManager.hasHotspotPermissions()) return
        when (effectiveMode) {
            ReceiveLinkMode.HOTSPOT -> {
                if (!connectionManager.localHotspotInfo.value.isActive) {
                    connectionManager.startLocalOnlyHotspot()
                }
            }
            ReceiveLinkMode.WIFI_DIRECT -> {
                if (!connectionManager.wifiDirectState.value.isConnected) {
                    connectionManager.createWifiDirectGroup()
                }
            }
        }
    }

    fun setReceiveLinkMode(mode: ReceiveLinkMode) {
        connectionManager.markFastShareWindowActive()
        _state.update { it.copy(receiveLinkMode = mode) }
        if (!permissionManager.hasHotspotPermissions()) return
        when (mode) {
            ReceiveLinkMode.HOTSPOT -> connectionManager.startLocalOnlyHotspot()
            ReceiveLinkMode.WIFI_DIRECT -> connectionManager.createWifiDirectGroup()
        }
    }

    fun connectViaQrForShare(qr: com.example.util.QrPeerPayload) {
        lastConnectTarget = null
        lastConnectQr = qr
        connectJob?.cancel()
        val transportLabel = when {
            qr.hasHotspotCredentials -> "Hotspot QR (${qr.hotspotSsid})"
            !qr.p2pMac.isNullOrBlank() -> "Wi-Fi Direct QR"
            else -> "Wi-Fi QR"
        }
        _state.update {
            it.copy(
                activeStep = FastShareStep.CONNECTING,
                selectedPeerName = qr.displayName,
                selectedPeerTransport = transportLabel,
                connectingStatus = ConnectingPeerStatus.CONNECTING,
                connectingStepLabel = "Connecting to ${qr.displayName} over $transportLabel...",
                connectingError = null,
            )
        }

        connectJob = scope.launch {
            try {
                val res = connectionManager.pairAndConnectFastShareFromQr(qr) { msg ->
                    _state.update { it.copy(connectingStepLabel = msg) }
                }
                val peer = res.getOrNull()
                if (peer == null) {
                    _state.update {
                        it.copy(
                            connectingStatus = ConnectingPeerStatus.FAILED,
                            connectingError = res.exceptionOrNull()?.message
                                ?: "Could not connect to ${qr.displayName}. Keep Receive open on the other phone.",
                        )
                    }
                    return@launch
                }

                delay(350L)
                val usedLabel = when (peer.transportMedium) {
                    TransportMedium.WIFI_HOTSPOT -> "Hotspot Wi-Fi"
                    TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
                    else -> "Wi-Fi Turbo"
                }
                _state.update {
                    it.copy(
                        selectedPeerId = peer.deviceId,
                        selectedPeerName = peer.displayName,
                        selectedPeerTransport = usedLabel,
                        connectingStatus = ConnectingPeerStatus.CONNECTED,
                        connectingStepLabel = "Connected at Wi-Fi speed!",
                        activeStep = FastShareStep.FILE_SELECTION,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        connectingStatus = ConnectingPeerStatus.FAILED,
                        connectingError = e.message ?: "QR Wi-Fi connection failed",
                    )
                }
            }
        }
    }

    fun connectToTargetPeer(target: ShareTargetPeer) {
        lastConnectQr = null
        lastConnectTarget = target
        connectJob?.cancel()
        _state.update {
            it.copy(
                activeStep = FastShareStep.CONNECTING,
                selectedPeerName = target.displayName,
                selectedPeerTransport = target.transportHint,
                connectingStatus = ConnectingPeerStatus.CONNECTING,
                connectingStepLabel = "Establishing high-speed Wi-Fi link with ${target.displayName}...",
                connectingError = null,
            )
        }

        connectJob = scope.launch {
            try {
                if (target is ShareTargetPeer.Connected) {
                    val peerId = target.peer.deviceId
                    val hasWifi = connectionManager.getPeerFastShareTarget(peerId) != null ||
                        connectionManager.recoverFastShareTarget(peerId, 2_500L) != null
                    if (hasWifi || target.peer.transportMedium.isWifiBased) {
                        _state.update { st ->
                            st.copy(
                                selectedPeerId = peerId,
                                selectedPeerName = target.displayName,
                                selectedPeerTransport = when (target.peer.transportMedium) {
                                    TransportMedium.WIFI_HOTSPOT -> "App Hotspot"
                                    TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
                                    else -> "Wi-Fi Turbo"
                                },
                                connectingStatus = ConnectingPeerStatus.CONNECTED,
                                connectingStepLabel = "Ready for transfer",
                                activeStep = FastShareStep.FILE_SELECTION,
                            )
                        }
                        return@launch
                    } else {
                        _state.update {
                            it.copy(connectingStepLabel = "Upgrading ${target.displayName} to high-speed Wi-Fi...")
                        }
                    }
                }

                when (target) {
                    is ShareTargetPeer.WifiLan -> {
                        _state.update { it.copy(connectingStepLabel = "Handshaking over Wi-Fi (${target.peer.hostAddress})...") }
                        connectionManager.sendFriendRequestOverWifi(target.peer)
                    }
                    is ShareTargetPeer.WifiDirect -> {
                        _state.update { it.copy(connectingStepLabel = "Forming Wi-Fi Direct P2P group...") }
                        val p2pInitiated = connectionManager.connectWifiDirectPeer(target.peer.deviceAddress)
                        if (!p2pInitiated) {
                            val lanImmediate = connectionManager.wifiDiscoveredPeers.value.firstOrNull { wifi ->
                                wifi.displayName.equals(target.displayName, ignoreCase = true)
                            }
                            if (lanImmediate != null) {
                                _state.update { it.copy(connectingStepLabel = "Connecting via Same Wi-Fi (${lanImmediate.hostAddress})...") }
                                connectionManager.sendFriendRequestOverWifi(lanImmediate)
                            }
                        }
                    }
                    is ShareTargetPeer.Saved -> {
                        val wifiMatch = connectionManager.wifiDiscoveredPeers.value.firstOrNull { wifi ->
                            wifi.deviceId == target.entity.id
                        }
                        if (wifiMatch != null) {
                            _state.update { it.copy(connectingStepLabel = "Connecting over Wi-Fi (${wifiMatch.hostAddress})...") }
                            connectionManager.sendFriendRequestOverWifi(wifiMatch)
                        } else {
                            _state.update { it.copy(connectingStepLabel = "Reconnecting via Hotspot / Wi-Fi Direct...") }
                            connectionManager.pulseWifiDiscovery()
                            connectionManager.connectToSavedDevice(target.entity)
                        }
                    }
                    is ShareTargetPeer.Connected -> {
                        val wifiMatch = connectionManager.wifiDiscoveredPeers.value.firstOrNull { wifi ->
                            wifi.deviceId == target.peer.deviceId
                        }
                        if (wifiMatch != null) {
                            connectionManager.sendFriendRequestOverWifi(wifiMatch)
                        } else {
                            connectionManager.pulseWifiDiscovery()
                        }
                    }
                }

                // Wait up to 20s for a Wi-Fi-based link to be established
                val deadlineMs = System.currentTimeMillis() + 20_000L
                var matchedPeer: ConnectedPeer? = null
                while (isActive && System.currentTimeMillis() < deadlineMs) {
                    val peers = connectionManager.connectedPeers.value
                    matchedPeer = findMatchingConnectedPeer(target, peers)?.takeIf {
                        it.transportMedium.isWifiBased || connectionManager.getPeerFastShareTarget(it.deviceId) != null
                    }
                    if (matchedPeer != null) break

                    if (System.currentTimeMillis() + 13_000L < deadlineMs) {
                        val wifiFallback = connectionManager.wifiDiscoveredPeers.value.firstOrNull { wifi ->
                            wifi.displayName.equals(target.displayName, ignoreCase = true) ||
                                (target is ShareTargetPeer.Saved && wifi.deviceId == target.entity.id) ||
                                (target is ShareTargetPeer.Connected && wifi.deviceId == target.peer.deviceId)
                        }
                        if (wifiFallback != null) {
                            _state.update { it.copy(connectingStepLabel = "Joining Wi-Fi channel (${wifiFallback.hostAddress})...") }
                            connectionManager.sendFriendRequestOverWifi(wifiFallback)
                        }
                    }
                    delay(350L)
                }

                if (matchedPeer == null) {
                    _state.update {
                        it.copy(
                            connectingStatus = ConnectingPeerStatus.FAILED,
                            connectingError = "Could not connect to ${target.displayName} over Wi-Fi. Tap Scan Receiver QR on Sender while Receive is open on the other phone.",
                        )
                    }
                    return@launch
                }

                delay(400L)
                val finalLabel = when (matchedPeer.transportMedium) {
                    TransportMedium.WIFI_HOTSPOT -> "App Hotspot"
                    TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
                    else -> "Wi-Fi Turbo"
                }
                _state.update { st ->
                    st.copy(
                        selectedPeerId = matchedPeer.deviceId,
                        selectedPeerName = matchedPeer.displayName,
                        selectedPeerTransport = finalLabel,
                        connectingStatus = ConnectingPeerStatus.CONNECTED,
                        connectingStepLabel = "Connected cleanly!",
                        activeStep = FastShareStep.FILE_SELECTION,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        connectingStatus = ConnectingPeerStatus.FAILED,
                        connectingError = e.message ?: "Connection failed",
                    )
                }
            }
        }
    }

    fun retryLastConnect() {
        val qr = lastConnectQr
        if (qr != null) {
            connectViaQrForShare(qr)
            return
        }
        val target = lastConnectTarget ?: return
        connectToTargetPeer(target)
    }

    fun cancelConnecting() {
        connectJob?.cancel()
        connectionManager.cancelOutgoingRequest()
        _state.update {
            it.copy(
                connectingStatus = ConnectingPeerStatus.IDLE,
                connectingError = null,
                activeStep = FastShareStep.NEARBY_DEVICES,
            )
        }
    }

    fun addUrisToBasket(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val inspected = uris.mapNotNull { uri ->
                val meta = ChatFileUtils.inspectUriMeta(context, uri) ?: return@mapNotNull null
                SelectedShareFile(
                    uri = meta.uri,
                    fileName = meta.fileName,
                    mimeType = meta.mimeType,
                    sizeBytes = meta.sizeBytes,
                    category = meta.category,
                )
            }
            if (inspected.isEmpty()) return@launch
            _state.update { st ->
                val existingUris = st.selectedBasket.map { it.uri.toString() }.toSet()
                val uniqueNew = inspected.filter { it.uri.toString() !in existingUris }
                st.copy(selectedBasket = st.selectedBasket + uniqueNew)
            }
        }
    }

    fun addApkSelfToBasket() {
        scope.launch(Dispatchers.IO) {
            val apk = com.example.util.ShareAppUtils.prepareApkFile(context) ?: return@launch
            val uri = Uri.fromFile(apk)
            val entry = SelectedShareFile(
                uri = uri,
                fileName = apk.name,
                mimeType = "application/vnd.android.package-archive",
                sizeBytes = apk.length(),
                category = ShareFileCategory.APK,
            )
            _state.update { st ->
                if (st.selectedBasket.any { it.fileName == entry.fileName }) st
                else st.copy(selectedBasket = st.selectedBasket + entry)
            }
        }
    }

    fun removeFromBasket(id: String) {
        _state.update { st -> st.copy(selectedBasket = st.selectedBasket.filterNot { it.id == id }) }
    }

    fun clearBasket() {
        _state.update { it.copy(selectedBasket = emptyList()) }
    }

    fun startSendingBasket(alsoPostInChat: Boolean = true) {
        val st = _state.value
        val peerId = st.selectedPeerId
        val peerName = st.selectedPeerName ?: "Nearby Friend"
        if (peerId.isNullOrBlank()) {
            _state.update { it.copy(activeStep = FastShareStep.NEARBY_DEVICES) }
            return
        }
        val itemsToSend = st.selectedBasket
        if (itemsToSend.isEmpty()) return

        batchJob?.cancel()
        val batchId = UUID.randomUUID().toString().take(8)
        val queue = itemsToSend.map { sel ->
            val qId = UUID.randomUUID().toString()
            uriByItemId[qId] = sel.uri
            FastShareQueueItem(
                id = qId,
                batchId = batchId,
                fileName = sel.fileName,
                mimeType = sel.mimeType,
                category = sel.category,
                sizeBytes = sel.sizeBytes,
                status = QueueTransferStatus.QUEUED,
                transportLabel = st.selectedPeerTransport.ifBlank { "Wi-Fi Turbo" },
                isOutgoing = true,
            )
        }

        _state.update {
            it.copy(
                activeStep = FastShareStep.PROGRESS,
                selectedBasket = emptyList(),
                queueItems = queue,
                currentBatchId = batchId,
                batchStartedAtMs = System.currentTimeMillis(),
                batchCompletedAtMs = 0L,
                isBatchPaused = false,
                isBatchRunning = true,
            )
        }

        ensureForegroundKeepAlive()
        batchJob = scope.launch(Dispatchers.IO) {
            runQueueBatch(peerId = peerId, peerName = peerName, batchId = batchId, alsoPostInChat = alsoPostInChat)
        }
    }

    fun pauseItem(itemId: String) {
        messageManager.fastShareManager.pauseTransfer(itemId)
        updateQueueItem(itemId) { it.copy(status = QueueTransferStatus.PAUSED, speedBytesPerSec = 0L) }
    }

    fun resumeItem(itemId: String) {
        messageManager.fastShareManager.resumeTransfer(itemId)
        updateQueueItem(itemId) {
            if (it.status == QueueTransferStatus.PAUSED) it.copy(status = QueueTransferStatus.TRANSFERRING) else it
        }
    }

    fun cancelItem(itemId: String) {
        messageManager.fastShareManager.cancelTransfer(itemId)
        updateQueueItem(itemId) {
            it.copy(
                status = QueueTransferStatus.CANCELLED,
                speedBytesPerSec = 0L,
                errorReason = "Cancelled",
            )
        }
    }

    fun pauseAll() {
        _state.update { it.copy(isBatchPaused = true) }
        _state.value.queueItems.forEach { item ->
            if (item.status == QueueTransferStatus.QUEUED ||
                item.status == QueueTransferStatus.TRANSFERRING ||
                item.status == QueueTransferStatus.RECOVERING
            ) {
                messageManager.fastShareManager.pauseTransfer(item.id)
                updateQueueItem(item.id) { it.copy(status = QueueTransferStatus.PAUSED, speedBytesPerSec = 0L) }
            }
        }
    }

    fun resumeAll() {
        _state.update { it.copy(isBatchPaused = false) }
        _state.value.queueItems.forEach { item ->
            if (item.status == QueueTransferStatus.PAUSED) {
                messageManager.fastShareManager.resumeTransfer(item.id)
                updateQueueItem(item.id) { it.copy(status = QueueTransferStatus.QUEUED) }
            }
        }
    }

    fun cancelAll() {
        _state.value.queueItems.forEach { item ->
            if (item.status != QueueTransferStatus.COMPLETED) {
                messageManager.fastShareManager.cancelTransfer(item.id)
            }
        }
        batchJob?.cancel()
        _state.update { st ->
            st.copy(
                isBatchRunning = false,
                isBatchPaused = false,
                queueItems = st.queueItems.map { item ->
                    if (item.status == QueueTransferStatus.COMPLETED) item
                    else item.copy(status = QueueTransferStatus.CANCELLED, speedBytesPerSec = 0L)
                },
            )
        }
    }

    fun retryFailedItems(alsoPostInChat: Boolean = true) {
        val st = _state.value
        val peerId = st.selectedPeerId ?: return
        val peerName = st.selectedPeerName ?: "Nearby Friend"
        if (st.isBatchRunning) return

        val hasRetryable = st.queueItems.any { it.status == QueueTransferStatus.FAILED || it.status == QueueTransferStatus.CANCELLED }
        if (!hasRetryable) return

        _state.update { state ->
            state.copy(
                isBatchRunning = true,
                queueItems = state.queueItems.map { item ->
                    if (item.status == QueueTransferStatus.FAILED || item.status == QueueTransferStatus.CANCELLED) {
                        messageManager.fastShareManager.clearControlFlags(item.id)
                        item.copy(status = QueueTransferStatus.QUEUED, errorReason = null, recoveryNote = null)
                    } else {
                        item
                    }
                },
            )
        }
        batchJob = scope.launch(Dispatchers.IO) {
            runQueueBatch(peerId = peerId, peerName = peerName, batchId = st.currentBatchId, alsoPostInChat = alsoPostInChat)
        }
    }

    private suspend fun runQueueBatch(
        peerId: String,
        peerName: String,
        batchId: String,
        alsoPostInChat: Boolean,
    ) {
        connectionManager.acquireTransferPowerLocks()
        try {
            val localProfile = identityManager.currentProfile()
            val localId = localProfile.deviceId.ifBlank { identityManager.ensureDeviceId() }

        for (initialItem in _state.value.queueItems) {
            val currentItem = _state.value.queueItems.firstOrNull { it.id == initialItem.id } ?: continue
            if (currentItem.status == QueueTransferStatus.COMPLETED) continue
            if (currentItem.status == QueueTransferStatus.CANCELLED || messageManager.fastShareManager.isCancelled(currentItem.id)) {
                continue
            }

            while ((_state.value.isBatchPaused || messageManager.fastShareManager.isPaused(currentItem.id)) &&
                !messageManager.fastShareManager.isCancelled(currentItem.id)
            ) {
                delay(200L)
            }
            if (messageManager.fastShareManager.isCancelled(currentItem.id)) continue

            val startedMs = System.currentTimeMillis()
            updateQueueItem(currentItem.id) {
                it.copy(status = QueueTransferStatus.PREPARING, startedAtMs = startedMs, errorReason = null)
            }

            // Prepare local copy (if picked via SAF content:// URI) or resolve direct File URI
            val preparedFile = localFilesByItemId[currentItem.id] ?: prepareLocalFile(currentItem.id, uriByItemId[currentItem.id])
            if (preparedFile == null || !preparedFile.exists() || preparedFile.length() <= 0L) {
                markItemFailed(currentItem.id, peerId, peerName, batchId, "Could not read selected file")
                continue
            }
            localFilesByItemId[currentItem.id] = preparedFile

            val totalSize = preparedFile.length()
            val sha256 = ChatFileUtils.computeSha256Hex(preparedFile)
            val seq = messageRepository.nextOutgoingSequence(peerId)
            val msgType = when (currentItem.category) {
                ShareFileCategory.IMAGE -> MessageContentType.IMAGE
                ShareFileCategory.VIDEO -> MessageContentType.VIDEO
                else -> MessageContentType.FILE
            }
            val displayText = when (msgType) {
                MessageContentType.IMAGE -> "📷 ${currentItem.fileName}"
                MessageContentType.VIDEO -> "🎬 ${currentItem.fileName}"
                else -> "📎 ${currentItem.fileName}"
            }

            val messageEntity = MessageEntity(
                id = currentItem.id,
                conversationId = peerId,
                senderId = localId,
                receiverId = peerId,
                content = displayText,
                timestamp = startedMs,
                status = MessageStatus.PENDING,
                sequenceNumber = seq,
                isOutgoing = true,
                isReadLocally = true,
                messageType = msgType,
                mediaPath = preparedFile.absolutePath,
                attachmentName = if (msgType == MessageContentType.IMAGE) null else currentItem.fileName,
                attachmentSizeBytes = totalSize,
                attachmentMimeType = currentItem.mimeType,
            )

            updateQueueItem(currentItem.id) {
                it.copy(
                    sizeBytes = totalSize,
                    sha256Hex = sha256,
                    localPath = preparedFile.absolutePath,
                    status = QueueTransferStatus.TRANSFERRING,
                )
            }

            val hasWifiTarget = connectionManager.getPeerFastShareTarget(peerId) != null ||
                connectionManager.recoverFastShareTarget(peerId, waitMs = 4_000L) != null
            val transportUsed = when (connectionManager.transportMediumForPeer(peerId)) {
                TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
                TransportMedium.WIFI_HOTSPOT -> "App Hotspot"
                else -> "Wi-Fi Turbo"
            }

            if (hasWifiTarget) {
                val outcome = messageManager.fastShareManager.sendFileWithRecovery(
                    entity = messageEntity,
                    file = preparedFile,
                    precomputedSha256 = sha256,
                    maxRetries = 3,
                    onRecovering = { attempt, maxAttempts ->
                        updateQueueItem(currentItem.id) {
                            it.copy(
                                status = QueueTransferStatus.RECOVERING,
                                recoveryNote = "Reconnecting & resuming ($attempt/$maxAttempts)...",
                            )
                        }
                    },
                )
                when (outcome) {
                    is FastShareSendOutcome.Success -> {
                        val finishedAt = System.currentTimeMillis()
                        if (alsoPostInChat) {
                            messageRepository.insertIfAbsent(messageEntity.copy(status = MessageStatus.DELIVERED))
                        }
                        updateQueueItem(currentItem.id) {
                            it.copy(
                                bytesTransferred = totalSize,
                                speedBytesPerSec = outcome.avgSpeedBytesPerSec,
                                etaSeconds = 0L,
                                status = QueueTransferStatus.COMPLETED,
                                sha256Hex = outcome.sha256Hex,
                                sha256Verified = true,
                                transportLabel = transportUsed,
                                recoveryNote = null,
                                completedAtMs = finishedAt,
                            )
                        }
                        recordHistory(
                            itemId = currentItem.id,
                            batchId = batchId,
                            peerId = peerId,
                            peerName = peerName,
                            fileName = currentItem.fileName,
                            mimeType = currentItem.mimeType,
                            category = currentItem.category.name,
                            sizeBytes = totalSize,
                            sha256Hex = outcome.sha256Hex,
                            sha256Verified = true,
                            localPath = preparedFile.absolutePath,
                            transportMedium = transportUsed,
                            status = "COMPLETED",
                            avgSpeed = outcome.avgSpeedBytesPerSec,
                            createdAt = startedMs,
                            completedAt = finishedAt,
                        )
                    }
                    is FastShareSendOutcome.Failure -> {
                        if (outcome.cancelledByUser) {
                            updateQueueItem(currentItem.id) {
                                it.copy(status = QueueTransferStatus.CANCELLED, speedBytesPerSec = 0L, recoveryNote = null)
                            }
                        } else {
                            markItemFailed(currentItem.id, peerId, peerName, batchId, outcome.reason)
                        }
                    }
                }
            } else {
                markItemFailed(
                    currentItem.id,
                    peerId,
                    peerName,
                    batchId,
                    "High-speed Wi-Fi link unavailable. Connect via App Hotspot, Wi-Fi Direct, or Same Wi-Fi.",
                )
            }
        }

        val doneMs = System.currentTimeMillis()
        _state.update { st ->
            val anyCompleted = st.queueItems.any { it.status == QueueTransferStatus.COMPLETED }
            val nextStep = if (anyCompleted && st.activeStep == FastShareStep.PROGRESS) {
                FastShareStep.COMPLETED
            } else {
                st.activeStep
            }
            st.copy(
                isBatchRunning = false,
                isBatchPaused = false,
                batchCompletedAtMs = doneMs,
                activeStep = nextStep,
            )
        }
        } finally {
            connectionManager.releaseTransferPowerLocks()
        }
    }

    private suspend fun prepareLocalFile(itemId: String, uri: Uri?): File? {
        if (uri == null) return null
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            return File(uri.path!!)
        }
        val copied = ChatFileUtils.copyDocumentForChat(
            context = context,
            uri = uri,
            messageId = itemId,
            maxBytes = Constants.MAX_CHAT_FILE_BYTES_LONG,
        ) ?: return null
        return File(copied.localPath)
    }

    private suspend fun markItemFailed(
        itemId: String,
        peerId: String,
        peerName: String,
        batchId: String,
        reason: String,
    ) {
        val now = System.currentTimeMillis()
        val item = _state.value.queueItems.firstOrNull { it.id == itemId }
        updateQueueItem(itemId) {
            it.copy(
                status = QueueTransferStatus.FAILED,
                speedBytesPerSec = 0L,
                recoveryNote = null,
                errorReason = reason,
                completedAtMs = now,
            )
        }
        if (item != null) {
            recordHistory(
                itemId = item.id,
                batchId = batchId,
                peerId = peerId,
                peerName = peerName,
                fileName = item.fileName,
                mimeType = item.mimeType,
                category = item.category.name,
                sizeBytes = item.sizeBytes,
                sha256Hex = item.sha256Hex,
                sha256Verified = false,
                localPath = item.localPath,
                transportMedium = item.transportLabel,
                status = "FAILED",
                avgSpeed = 0L,
                createdAt = item.startedAtMs.takeIf { it > 0L } ?: now,
                completedAt = now,
            )
        }
    }

    private suspend fun recordHistory(
        itemId: String,
        batchId: String,
        peerId: String,
        peerName: String,
        fileName: String,
        mimeType: String,
        category: String,
        sizeBytes: Long,
        sha256Hex: String,
        sha256Verified: Boolean,
        localPath: String,
        transportMedium: String,
        status: String,
        avgSpeed: Long,
        createdAt: Long,
        completedAt: Long,
    ) {
        runCatching {
            transferHistoryRepository.recordTransfer(
                TransferHistoryEntity(
                    id = itemId,
                    batchId = batchId,
                    peerDeviceId = peerId,
                    peerName = peerName,
                    fileName = fileName,
                    mimeType = mimeType,
                    category = category,
                    sizeBytes = sizeBytes,
                    sha256Hex = sha256Hex,
                    sha256Verified = sha256Verified,
                    localPath = localPath,
                    isOutgoing = true,
                    transportMedium = transportMedium,
                    status = status,
                    avgSpeedBytesPerSec = avgSpeed,
                    createdAt = createdAt,
                    completedAt = completedAt,
                ),
            )
        }.onFailure { Logger.w("FastShare", "Failed saving transfer history", it) }
    }

    private fun updateQueueItem(id: String, transform: (FastShareQueueItem) -> FastShareQueueItem) {
        _state.update { st ->
            st.copy(queueItems = st.queueItems.map { if (it.id == id) transform(it) else it })
        }
    }

    private fun findMatchingConnectedPeer(target: ShareTargetPeer, peers: List<ConnectedPeer>): ConnectedPeer? {
        return when (target) {
            is ShareTargetPeer.Connected -> peers.firstOrNull { it.deviceId == target.peer.deviceId }
            is ShareTargetPeer.WifiLan -> peers.firstOrNull { it.deviceId == target.peer.deviceId }
            is ShareTargetPeer.Saved -> peers.firstOrNull { it.deviceId == target.entity.id }
            is ShareTargetPeer.WifiDirect -> peers.firstOrNull {
                it.displayName.equals(target.peer.deviceName, ignoreCase = true) ||
                    it.transportMedium == TransportMedium.WIFI_DIRECT
            }
        }
    }

    private fun ensureForegroundKeepAlive() {
        runCatching {
            val intent = Intent(context, BluetoothService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
