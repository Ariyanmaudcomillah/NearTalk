package com.example.core

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.bluetooth.BleAdvertiser
import com.example.bluetooth.BleScanner
import com.example.bluetooth.BluetoothSocketChannel
import com.example.bluetooth.BluetoothTransport
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.ConnectionQuality
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.DiscoveredDevice
import com.example.bluetooth.FriendDecision
import com.example.bluetooth.GattFriendClient
import com.example.bluetooth.GattFriendRequestPayload
import com.example.bluetooth.GattFriendServer
import com.example.bluetooth.IncomingConnectionRequest
import com.example.bluetooth.L2capClient
import com.example.bluetooth.L2capServer
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.Packet
import com.example.bluetooth.PacketType
import com.example.bluetooth.RfcommClient
import com.example.bluetooth.RfcommServer
import com.example.bluetooth.TransportChannel
import com.example.bluetooth.TransportLifecycleState
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDirectState
import com.example.bluetooth.WifiDiscoveredPeer
import android.util.Base64
import com.example.data.local.entities.DeviceEntity
import com.example.data.repository.DeviceRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.messaging.MeshDirectoryEntry
import com.example.messaging.MessageWireCodec
import com.example.messaging.WireMeshCallSignal
import com.example.messaging.WireMeshMediaFrame
import com.example.util.ConnectionDiagnostics
import com.example.util.Constants
import com.example.util.DiagnosticEvent
import com.example.util.Logger
import com.example.util.QrPeerPayload
import com.example.wifi.WifiDirectManager
import com.example.wifi.WifiLanTransportManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.security.KeyPair
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class MeshPeerRoute(
    val targetDeviceId: String,
    val displayName: String,
    val identityPubB64: String,
    val nextHopPeerId: String,
    val hopCount: Int,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

class ConnectionManager(
    private val context: Context,
    private val bluetoothManager: BluetoothManager,
    private val permissionManager: PermissionManager,
    private val identityManager: DeviceIdentityManager,
    private val securityManager: SecurityManager,
    private val deviceRepository: DeviceRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val wifiLanManager: WifiLanTransportManager,
    private val wifiDirectManager: WifiDirectManager? = null,
    private val notificationHelper: NotificationHelper? = null,
    private val scope: CoroutineScope,
) {
    val bleAdvertiser = BleAdvertiser(bluetoothManager, permissionManager)
    val bleScanner = BleScanner(bluetoothManager, permissionManager, deviceRepository, scope)
    private val rfcommServer = RfcommServer(bluetoothManager, permissionManager, scope)
    private val rfcommClient = RfcommClient(bluetoothManager, permissionManager)
    private val l2capServer = L2capServer(bluetoothManager, permissionManager, scope)
    private val l2capClient = L2capClient(bluetoothManager, permissionManager)
    private val gattFriendClient = GattFriendClient(context, permissionManager, scope)
    private val gattFriendServer = GattFriendServer(context, permissionManager, scope) { btDevice, payload ->
        scope.launch {
            handleIncomingGattFriendRequest(btDevice, payload)
        }
    }

    val wifiDiscoveredPeers: StateFlow<List<WifiDiscoveredPeer>> = wifiLanManager.discoveredPeers
    val localWifiIp: StateFlow<String?> = wifiLanManager.localWifiIp
    val localHotspotInfo: StateFlow<LocalHotspotInfo> = wifiLanManager.localHotspotInfo
    val wifiDirectState: StateFlow<WifiDirectState> =
        wifiDirectManager?.state ?: MutableStateFlow(WifiDirectState())

    private val _connectionState = MutableStateFlow(ConnectionState.IDLE)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _connectedPeer = MutableStateFlow<ConnectedPeer?>(null)
    val connectedPeer: StateFlow<ConnectedPeer?> = _connectedPeer.asStateFlow()

    private val _connectedPeers = MutableStateFlow<List<ConnectedPeer>>(emptyList())
    val connectedPeers: StateFlow<List<ConnectedPeer>> = _connectedPeers.asStateFlow()

    private val _meshReachablePeers = MutableStateFlow<Map<String, MeshPeerRoute>>(emptyMap())
    val meshReachablePeers: StateFlow<Map<String, MeshPeerRoute>> = _meshReachablePeers.asStateFlow()

    private val _peerConnectedEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val peerConnectedEvents: SharedFlow<String> = _peerConnectedEvents.asSharedFlow()

    private val _incomingRequest = MutableStateFlow<IncomingConnectionRequest?>(null)
    val incomingRequest: StateFlow<IncomingConnectionRequest?> = _incomingRequest.asStateFlow()

    private val _outgoingRequestTarget = MutableStateFlow<String?>(null)
    val outgoingRequestTarget: StateFlow<String?> = _outgoingRequestTarget.asStateFlow()

    private val _outgoingRequestTargetShortId = MutableStateFlow<String?>(null)
    val outgoingRequestTargetShortId: StateFlow<String?> = _outgoingRequestTargetShortId.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _inboundControlAndMessagePackets = MutableSharedFlow<Packet>(extraBufferCapacity = 256)
    val inboundControlAndMessagePackets: SharedFlow<Packet> = _inboundControlAndMessagePackets.asSharedFlow()

    private val _inboundAudioPackets = MutableSharedFlow<Packet>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val inboundAudioPackets: SharedFlow<Packet> = _inboundAudioPackets.asSharedFlow()

    private val _inboundVideoPackets = MutableSharedFlow<Packet>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val inboundVideoPackets: SharedFlow<Packet> = _inboundVideoPackets.asSharedFlow()

    private val _nearbyArrivalBanner = MutableStateFlow<String?>(null)
    val nearbyArrivalBanner: StateFlow<String?> = _nearbyArrivalBanner.asStateFlow()

    private val _connectingPeerIds = MutableStateFlow<Set<String>>(emptySet())
    val connectingPeerIds: StateFlow<Set<String>> = _connectingPeerIds.asStateFlow()

    private val _peerLifecycleStates = MutableStateFlow<Map<String, TransportLifecycleState>>(emptyMap())
    val peerLifecycleStates: StateFlow<Map<String, TransportLifecycleState>> = _peerLifecycleStates.asStateFlow()

    @Volatile
    var isProtectedSessionActive: (() -> Boolean)? = null

    private val _isRadarActive = MutableStateFlow(false)
    val isRadarActive: StateFlow<Boolean> = _isRadarActive.asStateFlow()

    val isScanning: StateFlow<Boolean> = combine(
        wifiLanManager.isDiscovering,
        wifiDirectState,
    ) { lanDiscovering, p2p ->
        lanDiscovering || p2p.isDiscovering
    }.stateIn(scope, SharingStarted.Eagerly, false)

    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = bleScanner.discoveredDevices
    val radarDevices: StateFlow<List<DiscoveredDevice>> = bleScanner.radarDevices

    private val _scanStatusMessage = MutableStateFlow<String?>(null)
    val scanStatusMessage: StateFlow<String?> = _scanStatusMessage.asStateFlow()

    private val _requiresLocationEnable = MutableStateFlow(false)
    val requiresLocationEnable: StateFlow<Boolean> = _requiresLocationEnable.asStateFlow()

    val wifiPeerRttMs: StateFlow<Map<String, Long>> = wifiLanManager.peerRttMs
    val isAdvertising: StateFlow<Boolean> = bleAdvertiser.isAdvertising
    val bleAdvertiseError: StateFlow<String?> = bleAdvertiser.lastError

    private class PendingHandshake(
        val transport: BluetoothTransport,
        val security: SecurityManager,
        val isInitiator: Boolean,
        val localDeviceId: String,
        val ephemeralKeyPair: KeyPair,
        val localNonce: ByteArray,
        val bluetoothDevice: BluetoothDevice?,
        val transportMedium: TransportMedium,
        val remoteIpAddress: String?,
        val controlSeq: AtomicLong = AtomicLong(1L),
        var transportObserverJob: Job? = null,
        var audioObserverJob: Job? = null,
        var videoObserverJob: Job? = null,
        @Volatile var lastInboundTimestampMs: Long = System.currentTimeMillis(),
        var remoteDeviceId: String = "",
        var remoteDisplayName: String = "",
        var remoteNickname: String = "",
        var remoteIdentityPub: ByteArray = ByteArray(0),
        var remoteEphemeralPub: ByteArray = ByteArray(0),
        var remoteNonce: ByteArray = ByteArray(0),
        var remoteFingerprint: String = "",
        var remoteBluetoothAddress: String? = null,
        @Volatile var manualClosed: Boolean = false,
    )

    private class PeerSession(
        var peer: ConnectedPeer,
        val transport: BluetoothTransport,
        val security: SecurityManager,
        val bluetoothDevice: BluetoothDevice?,
        val isInitiator: Boolean,
        val controlSeq: AtomicLong,
        val audioSeq: AtomicLong = AtomicLong(1L),
        val videoSeq: AtomicLong = AtomicLong(1L),
        var transportObserverJob: Job?,
        var audioObserverJob: Job?,
        var videoObserverJob: Job?,
        var heartbeatJob: Job? = null,
        @Volatile var lastInboundTimestampMs: Long = System.currentTimeMillis(),
        @Volatile var manualClosed: Boolean = false,
    )

    private val pendingHandshakes = ConcurrentHashMap<BluetoothTransport, PendingHandshake>()
    private val peerSessions = ConcurrentHashMap<String, PeerSession>()
    private val meshRoutes = ConcurrentHashMap<String, MeshPeerRoute>()
    private val peerIdentityPublicKeys = ConcurrentHashMap<String, String>()
    private val seenMeshCallPackets = ConcurrentHashMap.newKeySet<UUID>()
    private val meshCallNextHop = ConcurrentHashMap<String, String>() // "callId|targetPeerId" -> neighborPeerId
    private val activeMeshCallPeerId = ConcurrentHashMap<String, Pair<String, String>>() // remotePeerId -> (callId, originLocal)
    private val meshCallHopCounts = ConcurrentHashMap<String, Int>()
    private val advertisedFastShareTargets = ConcurrentHashMap<String, Pair<String, Int>>()
    private val preApprovedPeers = ConcurrentHashMap<String, Long>()
    private val lastAutoReconnectAttemptMs = ConcurrentHashMap<String, Long>()
    private val lastWifiAttemptMs = ConcurrentHashMap<String, Long>()
    private val lastWifiDirectAttemptMs = ConcurrentHashMap<String, Long>()
    private val lastProximityAlertAt = ConcurrentHashMap<String, Long>()
    private val manualDisconnectedPeersUntil = ConcurrentHashMap<String, Long>()
    private val peerReconnectJobs = ConcurrentHashMap<String, Job>()
    private val p2pTrustPrefs = context.applicationContext.getSharedPreferences("neartalk_p2p_trust", Context.MODE_PRIVATE)

    private var outgoingRequestJob: Job? = null
    private var qrPairingJob: Job? = null
    private var p2pBridgeJob: Job? = null
    private var lastP2pBridgeKey: String? = null
    private var lastTargetBluetoothDevice: BluetoothDevice? = null

    @Volatile
    private var manualDisconnectRequested = false

    @Volatile
    private var manualDisconnectAtMs = 0L

    @Volatile
    private var lastKnownLocalId: String? = identityManager.cachedProfile.deviceId.takeIf { it.isNotBlank() }

    @Volatile
    private var lastWatchdogBleScanAtMs: Long = 0L

    @Volatile
    private var lastWatchdogP2pScanAtMs: Long = 0L

    @Volatile
    private var p2pAutoAcceptUntilMs: Long = 0L

    @Volatile
    private var allowHotspotDirect: Boolean = true

    @Volatile
    private var allowWifiLan: Boolean = true

    @Volatile
    private var allowBluetooth: Boolean = false

    private val listeningMutex = Mutex()

    private var pendingUserDecision: CompletableDeferred<Boolean>? = null
    private var pendingDecisionTransport: BluetoothTransport? = null
    private var pendingGattRequestId: String? = null

    private fun resolveLocalIdSync(): String? =
        lastKnownLocalId ?: identityManager.cachedProfile.deviceId.takeIf { it.isNotBlank() }

    fun localDeviceIdOrNull(): String? = resolveLocalIdSync()

    private fun isPeerManuallyPaused(peerId: String, now: Long = System.currentTimeMillis()): Boolean {
        if (manualDisconnectRequested && now - manualDisconnectAtMs < 60_000L) return true
        val until = manualDisconnectedPeersUntil[peerId] ?: return false
        if (now < until) return true
        manualDisconnectedPeersUntil.remove(peerId)
        return false
    }

    private fun syncConnectingPeerIds() {
        val ids = mutableSetOf<String>()
        ids.addAll(peerReconnectJobs.keys.filter { peerReconnectJobs[it]?.isActive == true })
        pendingHandshakes.values.mapNotNull { it.remoteDeviceId.takeIf { id -> id.isNotBlank() } }.forEach { ids.add(it) }
        _connectingPeerIds.value = ids
    }

    init {
        scope.launch {
            identityManager.userProfile.collect {
                if (it.deviceId.isNotBlank()) lastKnownLocalId = it.deviceId
            }
        }

        // Sync user transport toggles from Connections screen (Bluetooth is permanently disabled)
        scope.launch {
            var firstEmission = true
            var prevHotspotDirect = true
            var prevWifiLan = true
            userPreferencesRepository.userProfile.collect { profile ->
                allowHotspotDirect = profile.allowHotspotDirectConnection
                allowWifiLan = profile.allowWifiLanConnection
                allowBluetooth = false
                wifiLanManager.configureTransportModes(
                    allowSameWifiLan = profile.allowWifiLanConnection,
                    allowHotspotDirect = profile.allowHotspotDirectConnection,
                )
                if (!firstEmission) {
                    if (prevHotspotDirect && !profile.allowHotspotDirectConnection) {
                        Logger.i("Connection", "Hotspot / Wi-Fi Direct disabled — stopping Hotspot & P2P")
                        stopLocalOnlyHotspot()
                        wifiDirectManager?.disconnect()
                        wifiDirectManager?.stop()
                    }
                    if (!profile.allowHotspotDirectConnection && !profile.allowWifiLanConnection) {
                        wifiLanManager.stop()
                        disconnectWifiSessionsOnDisable()
                    } else {
                        if (!profile.allowHotspotDirectConnection || !profile.allowWifiLanConnection) {
                            disconnectDisallowedWifiSessions(
                                allowHotspotDirect = profile.allowHotspotDirectConnection,
                                allowWifiLan = profile.allowWifiLanConnection,
                            )
                        }
                        if ((!prevWifiLan && profile.allowWifiLanConnection) ||
                            (!prevHotspotDirect && profile.allowHotspotDirectConnection)
                        ) {
                            startListeningAndAdvertising()
                            if (!manualDisconnectRequested) {
                                pulseScanForAutoReconnect()
                            }
                        }
                    }
                }
                firstEmission = false
                prevHotspotDirect = profile.allowHotspotDirectConnection
                prevWifiLan = profile.allowWifiLanConnection
            }
        }

        // Hotspot / Local Wi-Fi auto-upgrade & auto-connect for connected or trusted peers
        scope.launch {
            wifiLanManager.discoveredPeers.collect { wifiPeers ->
                try {
                    if (wifiPeers.isEmpty()) return@collect
                    if (manualDisconnectRequested) {
                        if (System.currentTimeMillis() - manualDisconnectAtMs < 60_000L) return@collect
                        manualDisconnectRequested = false
                    }
                    val prefs = userPreferencesRepository.userProfile.first()
                    if (!prefs.allowWifiLanConnection && !prefs.allowHotspotDirectConnection) return@collect
                    val localId = resolveLocalIdSync() ?: identityManager.currentProfile().deviceId
                    val now = System.currentTimeMillis()

                    for (wifiPeer in wifiPeers) {
                        if (!isWifiPeerAllowedByPrefs(wifiPeer.hostAddress, prefs.allowWifiLanConnection, prefs.allowHotspotDirectConnection)) {
                            continue
                        }
                        val existing = peerSessions[wifiPeer.deviceId]
                        if (existing?.peer?.transportMedium?.isWifiBased == true) continue
                        if (isPeerManuallyPaused(wifiPeer.deviceId, now)) continue
                        val hasPendingSamePeer = pendingHandshakes.values.any { it.remoteDeviceId == wifiPeer.deviceId }
                        if (hasPendingSamePeer) continue

                        val isUpgradeFromBluetooth = existing?.peer?.transportMedium == TransportMedium.BLUETOOTH
                        val isActiveWifiDirectSubnet = wifiPeer.hostAddress.startsWith("192.168.49.")
                        val isSameRouterPairingWindow = !isActiveWifiDirectSubnet &&
                            prefs.allowWifiLanConnection &&
                            prefs.autoReconnectBoost &&
                            (isRadarActive.value || isScanning.value || now <= p2pAutoAcceptUntilMs)
                        val isTrusted = runCatching { deviceRepository.isTrusted(wifiPeer.deviceId) }.getOrDefault(false)
                        if (!isUpgradeFromBluetooth &&
                            !isActiveWifiDirectSubnet &&
                            !isSameRouterPairingWindow &&
                            (!isTrusted || !prefs.autoReconnectBoost)
                        ) continue
                        if (!isUpgradeFromBluetooth && peerSessions.size >= Constants.MAX_CONNECTED_PEERS) continue

                        val p2pSt = wifiDirectState.value
                        val isP2pGroupOwnerSeeingClient = isActiveWifiDirectSubnet && p2pSt.isConnected && p2pSt.isGroupOwner
                        val lastTry = lastWifiAttemptMs[wifiPeer.deviceId] ?: 0L
                        val retryInterval = if (localId.isNotBlank() && localId > wifiPeer.deviceId) 14_000L else 10_000L
                        if (now - lastTry < retryInterval) continue

                        // On Wi-Fi Direct, let the Client dial the Group Owner first (eliminates double-dial glare).
                        // On Same Wi-Fi Router / Hotspot, smaller deviceId initiates immediately while larger waits briefly.
                        val shouldWaitForRemote = isP2pGroupOwnerSeeingClient ||
                            (!isActiveWifiDirectSubnet && localId.isNotBlank() && localId > wifiPeer.deviceId)
                        if (shouldWaitForRemote && lastTry == 0L) {
                            lastWifiAttemptMs[wifiPeer.deviceId] = now - (retryInterval - 4_000L)
                            continue
                        }

                        lastWifiAttemptMs[wifiPeer.deviceId] = now
                        Logger.i("Connection", "Hotspot/Wi-Fi ${if (isUpgradeFromBluetooth) "upgrading" else "auto-connecting"} ${wifiPeer.displayName} (${wifiPeer.hostAddress})")
                        sendFriendRequestOverWifi(wifiPeer, fromAutoReconnect = true)
                        break
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("Connection", "Wi-Fi LAN auto-connect loop failed", t)
                }
            }
        }

        // Resilient Multi-Transport Proximity Auto-Reconnect Watchdog (Bluetooth + Hotspot + Wi-Fi LAN + Wi-Fi Direct)
        scope.launch {
            while (isActive) {
                delay(Constants.PROXIMITY_WATCHDOG_INTERVAL_MS)
                runCatching {
                    val now = System.currentTimeMillis()
                    if (manualDisconnectRequested) {
                        if (now - manualDisconnectAtMs >= 60_000L) {
                            manualDisconnectRequested = false
                        } else {
                            return@runCatching
                        }
                    }
                    if (peerSessions.size >= Constants.MAX_CONNECTED_PEERS) return@runCatching
                    val prefs = userPreferencesRepository.userProfile.first()
                    if (!prefs.autoReconnectBoost) return@runCatching

                    val trusted = deviceRepository.trustedDevices.first()
                    val offlineTrusted = trusted.filter { saved ->
                        !saved.isBlocked &&
                            !peerSessions.containsKey(saved.id) &&
                            !isPeerManuallyPaused(saved.id, now)
                    }
                    if (offlineTrusted.isEmpty()) return@runCatching

                    // 1) Wi-Fi / Hotspot LAN beacon pulse if local Wi-Fi or Hotspot is active
                    if ((allowWifiLan || allowHotspotDirect) &&
                        (wifiLanManager.localWifiIp.value != null || localHotspotInfo.value.isActive)
                    ) {
                        wifiLanManager.pulseDiscovery()
                    }

                    // 3) Wi-Fi Direct auto-discovery & auto-pair for known trusted peers (respecting Hotspot coexistence & capacity)
                    val p2pMgr = wifiDirectManager
                    val p2pState = wifiDirectState.value
                    if (allowHotspotDirect &&
                        p2pMgr != null &&
                        p2pState.isP2pEnabled &&
                        !p2pState.isGroupAtCapacity &&
                        !localHotspotInfo.value.isActive &&
                        permissionManager.hasHotspotPermissions()
                    ) {
                        val matchedP2p = p2pState.peers.firstOrNull { p2pPeer ->
                            p2pState.canAcceptAdditionalPeer(p2pPeer.deviceAddress) &&
                                isTrustedWifiDirectPeer(p2pPeer, offlineTrusted)
                        }
                        if (matchedP2p != null) {
                            val lastP2pTry = lastWifiDirectAttemptMs[matchedP2p.deviceAddress] ?: 0L
                            val localP2pName = p2pMgr.thisDeviceName ?: identityManager.cachedProfile.displayName
                            val shouldWaitP2p = localP2pName.isNotBlank() && localP2pName > matchedP2p.deviceName
                            if (now - lastP2pTry >= 36_000L) {
                                if (shouldWaitP2p && lastP2pTry == 0L) {
                                    lastWifiDirectAttemptMs[matchedP2p.deviceAddress] = now - 24_000L
                                } else {
                                    lastWifiDirectAttemptMs[matchedP2p.deviceAddress] = now
                                    Logger.i("Connection", "Wi-Fi Direct auto-connecting trusted peer ${matchedP2p.deviceName}")
                                    if (!p2pMgr.connectToPeer(matchedP2p.deviceAddress)) {
                                        wifiLanManager.pulseDiscovery()
                                    }
                                }
                            }
                        } else if (!p2pState.isConnected && now - lastWatchdogP2pScanAtMs >= Constants.WIFI_DIRECT_AUTO_DISCOVERY_INTERVAL_MS) {
                            lastWatchdogP2pScanAtMs = now
                            p2pMgr.discoverPeers()
                        }
                    }
                }
            }
        }

        // Broadcast local Wi-Fi IP to any already-connected Bluetooth peers so Fast Share can blast over Wi-Fi TCP
        scope.launch {
            wifiLanManager.localWifiIp.collect { ip ->
                if (!ip.isNullOrBlank() && peerSessions.isNotEmpty()) {
                    broadcastFastShareEndpoint(ip)
                }
            }
        }

        // Periodic Mesh Directory gossip + route freshness pruning (multi-hop discovery & keys)
        scope.launch {
            while (isActive) {
                delay(8_000L)
                runCatching {
                    val now = System.currentTimeMillis()
                    meshRoutes.entries.removeIf { (targetId, route) ->
                        now - route.updatedAtMs > 28_000L || !peerSessions.containsKey(route.nextHopPeerId) || peerSessions.containsKey(targetId)
                    }
                    publishMeshRoutes()
                    if (peerSessions.isNotEmpty()) {
                        sendMeshDirectoryToAllPeers()
                    }
                }
            }
        }

        // Proximity Arrival Alerts when trusted friends appear nearby over Wi-Fi Router, Hotspot, or Wi-Fi Direct
        scope.launch {
            wifiLanManager.discoveredPeers.collect { wifiList ->
                try {
                    if (wifiList.isEmpty()) return@collect
                    val prefs = userPreferencesRepository.userProfile.first()
                    if (!prefs.proximityAlertEnabled) return@collect
                    val trusted = deviceRepository.trustedDevices.first()
                    if (trusted.isEmpty()) return@collect
                    val now = System.currentTimeMillis()
                    for (wifiPeer in wifiList) {
                        val match = trusted.firstOrNull { saved ->
                            !saved.isBlocked && saved.id == wifiPeer.deviceId
                        } ?: continue
                        if (peerSessions.containsKey(match.id)) continue
                        val prevAlert = lastProximityAlertAt[match.id] ?: 0L
                        if (now - prevAlert >= Constants.PROXIMITY_ALERT_COOLDOWN_MS) {
                            lastProximityAlertAt[match.id] = now
                            val name = match.nickname.ifBlank { match.displayName }
                            val hint = if (wifiPeer.hostAddress.startsWith("192.168.43.") ||
                                wifiPeer.hostAddress.startsWith("192.168.49.")
                            ) {
                                "Hotspot / Wi-Fi Direct"
                            } else {
                                "Same Wi-Fi"
                            }
                            _nearbyArrivalBanner.value = "$name is nearby ($hint)"
                            notificationHelper?.showFriendNearbyNotification(
                                friendId = match.id,
                                friendName = name,
                                rangeHint = hint,
                            )
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("Connection", "Proximity alert collector failed", t)
                }
            }
        }
    }

    fun startListeningAndAdvertising() {
        if (allowWifiLan || allowHotspotDirect) {
            wifiLanManager.start { channel ->
                handleIncomingChannel(channel)
            }
        }
    }

    fun stopListeningAndAdvertising() {
        bleAdvertiser.stopAdvertising()
        gattFriendServer.stop()
        l2capServer.stop()
        rfcommServer.stop()
        wifiLanManager.stop()
        wifiDirectManager?.stop()
    }

    fun getWifiDirectDeviceAddress(): String? = wifiDirectManager?.thisDeviceAddress

    fun getListeningTcpPort(): Int = wifiLanManager.getListeningTcpPort()

    fun releaseFastShareHotspotBinding() = wifiLanManager.releaseHotspotSpecifier()

    fun bindFastShareSocket(socket: java.net.Socket) =
        wifiLanManager.bindSocketToWifiIfNeeded(socket)

    fun markFastShareWindowActive(durationMs: Long = 180_000L) {
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + durationMs
    }

    fun startLocalOnlyHotspot() {
        if (!allowHotspotDirect) return
        wifiLanManager.start { channel -> handleIncomingChannel(channel) }
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
        val p2pMgr = wifiDirectManager
        val p2pState = wifiDirectState.value
        if (p2pMgr != null && (p2pState.isDiscovering || p2pState.isConnected)) {
            p2pMgr.stopPeerDiscovery()
            if (p2pState.isConnected) {
                p2pMgr.disconnect {
                    scope.launch {
                        delay(350L)
                        wifiLanManager.startLocalOnlyHotspot()
                    }
                }
                return
            }
        }
        wifiLanManager.startLocalOnlyHotspot()
    }

    fun stopLocalOnlyHotspot() = wifiLanManager.stopLocalOnlyHotspot()

    fun clearHotspotError() = wifiLanManager.clearHotspotError()

    fun pulseWifiDiscovery(includeSubnetSweep: Boolean = true) {
        if (allowWifiLan || allowHotspotDirect) {
            wifiLanManager.start { channel -> handleIncomingChannel(channel) }
            wifiLanManager.pulseDiscovery(includeSubnetSweep = includeSubnetSweep)
        }
    }

    private fun clearHotspotBeforeWifiDirect(onReady: () -> Unit) {
        val wasHotspotActive = wifiLanManager.localHotspotInfo.value.isActive
        if (wasHotspotActive) {
            wifiLanManager.stopLocalOnlyHotspot()
        }
        wifiLanManager.releaseHotspotSpecifier()
        if (wasHotspotActive) {
            scope.launch {
                delay(380L)
                onReady()
            }
        } else {
            onReady()
        }
    }

    fun startWifiDirectDiscovery() {
        if (!allowHotspotDirect) return
        wifiLanManager.start { channel -> handleIncomingChannel(channel) }
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
        clearHotspotBeforeWifiDirect {
            wifiDirectManager?.discoverPeers()
        }
    }

    fun stopWifiDirectDiscovery() {
        wifiDirectManager?.stopPeerDiscovery()
    }

    fun createWifiDirectGroup() {
        if (!allowHotspotDirect) return
        wifiLanManager.start { channel -> handleIncomingChannel(channel) }
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
        clearHotspotBeforeWifiDirect {
            wifiDirectManager?.createGroup()
        }
    }

    fun connectWifiDirectPeer(deviceAddress: String): Boolean {
        if (!allowHotspotDirect) return false
        wifiLanManager.start { channel -> handleIncomingChannel(channel) }
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
        if (wifiLanManager.localHotspotInfo.value.isActive) {
            wifiLanManager.stopLocalOnlyHotspot()
            wifiLanManager.releaseHotspotSpecifier()
            scope.launch {
                delay(380L)
                wifiDirectManager?.connectToPeer(deviceAddress)
            }
            return true
        }
        wifiLanManager.releaseHotspotSpecifier()
        val p2pStarted = wifiDirectManager?.connectToPeer(deviceAddress) ?: false
        if (!p2pStarted) {
            // Existing healthy P2P group was preserved or P2P cannot accept another peer -> pulse LAN/BLE fallback
            wifiLanManager.pulseDiscovery()
            if (allowBluetooth) pulseScanForAutoReconnect()
        }
        return p2pStarted
    }

    fun disconnectWifiDirect() {
        wifiDirectManager?.disconnect()
    }

    fun onWifiDirectLinkReady(isGroupOwner: Boolean, groupOwnerAddress: String?) {
        if (groupOwnerAddress.isNullOrBlank()) {
            lastP2pBridgeKey = null
            p2pBridgeJob?.cancel()
            p2pBridgeJob = null
            return
        }
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
        wifiLanManager.start { channel -> handleIncomingChannel(channel) }
        wifiLanManager.onDirectLinkInterfaceUp(hintIp = groupOwnerAddress)

        // Do not cancel an in-flight P2P TCP bridge when Android emits duplicate connection broadcasts
        val bridgeKey = "${isGroupOwner}_$groupOwnerAddress"
        val alreadyConnectedToGo = !isGroupOwner && peerSessions.values.any {
            it.peer.remoteIpAddress == groupOwnerAddress && it.peer.transportMedium.isWifiBased && it.transport.isConnected
        }
        if (alreadyConnectedToGo) {
            return
        }
        if (p2pBridgeJob?.isActive == true && lastP2pBridgeKey == bridgeKey) {
            return
        }
        lastP2pBridgeKey = bridgeKey
        p2pBridgeJob?.cancel()
        p2pBridgeJob = scope.launch(Dispatchers.IO) {
            val retryDelays = longArrayOf(350L, 750L, 1_050L, 1_400L, 1_800L)
            for (waitMs in retryDelays) {
                delay(waitMs)
                wifiLanManager.refreshLocalIp()
                if (isGroupOwner) {
                    runCatching { wifiLanManager.onDirectLinkInterfaceUp(groupOwnerAddress) }
                } else {
                    runCatching { wifiLanManager.sendDirectBeaconNow(groupOwnerAddress) }
                    runCatching { wifiLanManager.sendDirectBeaconNow("192.168.49.255") }
                    val alreadyConnected = peerSessions.values.any {
                        it.peer.remoteIpAddress == groupOwnerAddress && it.peer.transportMedium.isWifiBased && it.transport.isConnected
                    }
                    val hasPendingToGo = pendingHandshakes.values.any {
                        it.remoteIpAddress == groupOwnerAddress && it.transportMedium.isWifiBased
                    }
                    if (alreadyConnected) break
                    if (hasPendingToGo) continue
                    if (!manualDisconnectRequested && peerSessions.size < Constants.MAX_CONNECTED_PEERS) {
                        val connectedNow = runCatching {
                            Logger.i("Connection", "Wi-Fi Direct deterministic TCP handshake to $groupOwnerAddress")
                            val channel = wifiLanManager.connectToPeer(groupOwnerAddress, Constants.WIFI_LAN_TCP_PORT)
                            performInitiatorHandshake(channel, "Wi-Fi Direct Peer")
                            true
                        }.getOrElse { err ->
                            if (err is CancellationException) throw err
                            Logger.w("Connection", "Wi-Fi Direct TCP probe to $groupOwnerAddress pending: ${err.message}")
                            false
                        }
                        if (connectedNow) break
                    }
                }
            }
        }
    }

    private fun isTrustedWifiDirectPeer(p2pPeer: com.example.bluetooth.WifiDirectPeer, offlineTrusted: List<DeviceEntity>): Boolean {
        val mappedDeviceId = p2pTrustPrefs.getString("mac_${p2pPeer.deviceAddress}", null)
        if (mappedDeviceId != null && offlineTrusted.any { it.id == mappedDeviceId }) return true
        val cleanName = p2pPeer.deviceName.trim()
        if (cleanName.isBlank()) return false
        return offlineTrusted.any { saved ->
            saved.displayName.equals(cleanName, ignoreCase = true) ||
                saved.nickname.equals(cleanName, ignoreCase = true)
        }
    }

    private fun rememberWifiDirectTrust(deviceId: String, displayName: String) {
        val p2pPeers = wifiDirectState.value.peers
        val match = p2pPeers.firstOrNull {
            it.deviceName.equals(displayName.trim(), ignoreCase = true)
        } ?: p2pPeers.firstOrNull { it.status == android.net.wifi.p2p.WifiP2pDevice.CONNECTED }
        if (match != null && match.deviceAddress.isNotBlank()) {
            p2pTrustPrefs.edit().putString("mac_${match.deviceAddress}", deviceId).apply()
        }
    }

    fun clearWifiDirectError() {
        wifiDirectManager?.clearError()
    }

    fun clearNearbyArrivalBanner() {
        _nearbyArrivalBanner.value = null
    }

    fun isBluetoothEnabled(): Boolean = bluetoothManager.hardwareStatus.value.isEnabled

    @Suppress("DEPRECATION")
    fun isWifiHardwareEnabled(): Boolean {
        val mgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
        val sysEnabled = runCatching { mgr?.isWifiEnabled == true }.getOrDefault(false)
        return sysEnabled || isHotspotOrLanOperational() || isWifiDirectOperational()
    }

    fun isWifiDirectOperational(): Boolean =
        wifiDirectState.value.isP2pEnabled && wifiDirectState.value.hasHealthyGroup

    fun isHotspotOrLanOperational(): Boolean =
        wifiLanManager.localHotspotInfo.value.isActive || !wifiLanManager.localWifiIp.value.isNullOrBlank()

    fun activeTransportMediumForPeer(peerDeviceId: String): TransportMedium? {
        val session = peerSessions[peerDeviceId] ?: return null
        if (!session.transport.isConnected) return null
        if (session.peer.transportMedium == TransportMedium.BLUETOOTH && !bluetoothManager.hardwareStatus.value.isEnabled) {
            return null
        }
        return session.peer.transportMedium
    }

    fun hasOperationalDirectPeer(peerDeviceId: String): Boolean =
        activeTransportMediumForPeer(peerDeviceId) != null

    fun hasOperationalCallRoute(peerDeviceId: String): Boolean {
        if (hasOperationalDirectPeer(peerDeviceId)) return true
        val nextHopId = meshRoutes[peerDeviceId]?.nextHopPeerId ?: return false
        return hasOperationalDirectPeer(nextHopId)
    }

    fun activeTransportMediumForCallRoute(peerDeviceId: String): TransportMedium? {
        activeTransportMediumForPeer(peerDeviceId)?.let { return it }
        val nextHopId = meshRoutes[peerDeviceId]?.nextHopPeerId ?: return null
        return activeTransportMediumForPeer(nextHopId)
    }

    fun transportMediumForPeer(peerDeviceId: String): TransportMedium? =
        activeTransportMediumForPeer(peerDeviceId)

    private fun updatePeerLifecycle(peerId: String, state: TransportLifecycleState) {
        if (peerId.isBlank()) return
        _peerLifecycleStates.value = _peerLifecycleStates.value + (peerId to state)
    }

    internal fun invalidateBluetoothTransportsOnRadioOff(errorReason: String? = "Bluetooth is turned off.") {
        bleScanner.stopScan()
        bleScanner.stopRadarScanning()
        bleAdvertiser.stopAdvertising()
        gattFriendServer.stop()
        gattFriendClient.close()
        l2capServer.stop()
        rfcommServer.stop()

        outgoingRequestJob?.cancel()
        outgoingRequestJob = null
        qrPairingJob?.cancel()
        qrPairingJob = null
        pendingGattRequestId = null
        if (_incomingRequest.value != null) {
            _incomingRequest.value = null
            cancelFriendRequestNotification()
        }
        _outgoingRequestTarget.value = null
        _outgoingRequestTargetShortId.value = null

        val localId = resolveLocalIdSync().orEmpty()

        // Tear down any pending Bluetooth handshakes immediately
        pendingHandshakes.entries.filter { it.value.transportMedium == TransportMedium.BLUETOOTH }
            .forEach { (transport, ctx) ->
                pendingHandshakes.remove(transport)
                ctx.manualClosed = true
                if (ctx.remoteDeviceId.isNotBlank()) {
                    updatePeerLifecycle(ctx.remoteDeviceId, TransportLifecycleState.RADIO_DISABLED)
                }
                ctx.transportObserverJob?.cancel()
                ctx.audioObserverJob?.cancel()
                ctx.videoObserverJob?.cancel()
                ctx.security.clearSession()
                transport.close(null)
            }

        // Tear down all active Bluetooth peer sessions while preserving healthy Wi-Fi Direct / Hotspot sessions
        val removedPeerIds = mutableListOf<String>()
        peerSessions.entries.filter { it.value.peer.transportMedium == TransportMedium.BLUETOOTH }
            .forEach { (peerId, session) ->
                if (peerSessions.remove(peerId, session)) {
                    session.manualClosed = true
                    advertisedFastShareTargets.remove(peerId)
                    peerReconnectJobs.remove(peerId)?.cancel()
                    closeSessionResources(session)
                    removedPeerIds += peerId
                    updatePeerLifecycle(peerId, TransportLifecycleState.RADIO_DISABLED)
                    ConnectionDiagnostics.record(
                        event = DiagnosticEvent.BLUETOOTH_RADIO_DISABLED,
                        localDeviceId = localId,
                        remoteDeviceId = peerId,
                        transport = TransportMedium.BLUETOOTH.name,
                        detail = errorReason ?: "Bluetooth disabled in NEAR TALK Connections — closed socket",
                        isWarning = true,
                    )
                }
            }

        if (removedPeerIds.isNotEmpty()) {
            val removedSet = removedPeerIds.toSet()
            meshRoutes.entries.removeIf { it.value.nextHopPeerId in removedSet }
            publishMeshRoutes()
            if (peerSessions.isNotEmpty()) {
                scope.launch { sendMeshDirectoryToAllPeers() }
            }
        }

        publishConnectedPeers()
        syncConnectingPeerIds()
        syncOverallConnectionState(ConnectionState.DISCONNECTED)
        if (errorReason != null && peerSessions.isEmpty()) {
            _errorMessage.value = errorReason
        } else if (errorReason == null) {
            _errorMessage.value = null
        }
    }

    private fun disconnectWifiSessionsOnDisable() {
        val removedPeerIds = mutableListOf<String>()
        peerSessions.entries.filter { it.value.peer.transportMedium.isWifiBased }
            .forEach { (peerId, session) ->
                if (peerSessions.remove(peerId, session)) {
                    session.manualClosed = true
                    advertisedFastShareTargets.remove(peerId)
                    peerReconnectJobs.remove(peerId)?.cancel()
                    closeSessionResources(session)
                    removedPeerIds += peerId
                    updatePeerLifecycle(peerId, TransportLifecycleState.DISCONNECTED)
                }
            }
        if (removedPeerIds.isNotEmpty()) {
            val removedSet = removedPeerIds.toSet()
            meshRoutes.entries.removeIf { it.value.nextHopPeerId in removedSet }
            publishMeshRoutes()
            publishConnectedPeers()
            syncConnectingPeerIds()
            syncOverallConnectionState(ConnectionState.DISCONNECTED)
        }
    }

    private fun disconnectDisallowedWifiSessions(allowHotspotDirect: Boolean, allowWifiLan: Boolean) {
        val removedPeerIds = mutableListOf<String>()
        peerSessions.entries.filter { (_, s) ->
            when (s.peer.transportMedium) {
                TransportMedium.WIFI_DIRECT -> !allowHotspotDirect
                TransportMedium.WIFI_HOTSPOT -> {
                    val ip = s.peer.remoteIpAddress.orEmpty()
                    !isWifiPeerAllowedByPrefs(ip, allowWifiLan, allowHotspotDirect)
                }
                TransportMedium.BLUETOOTH -> false
            }
        }.forEach { (peerId, session) ->
            if (peerSessions.remove(peerId, session)) {
                session.manualClosed = true
                advertisedFastShareTargets.remove(peerId)
                peerReconnectJobs.remove(peerId)?.cancel()
                closeSessionResources(session)
                removedPeerIds += peerId
                updatePeerLifecycle(peerId, TransportLifecycleState.DISCONNECTED)
            }
        }
        if (removedPeerIds.isNotEmpty()) {
            val removedSet = removedPeerIds.toSet()
            meshRoutes.entries.removeIf { it.value.nextHopPeerId in removedSet }
            publishMeshRoutes()
            publishConnectedPeers()
            syncConnectingPeerIds()
            syncOverallConnectionState(ConnectionState.DISCONNECTED)
        }
    }

    private fun isWifiPeerAllowedByPrefs(
        hostAddress: String,
        allowWifiLanPref: Boolean,
        allowHotspotDirectPref: Boolean,
    ): Boolean {
        if (allowWifiLanPref && allowHotspotDirectPref) return true
        val isHotspotOrP2p = hostAddress.startsWith("192.168.43.") ||
            hostAddress.startsWith("192.168.49.") ||
            hostAddress.startsWith("172.20.10.") ||
            localHotspotInfo.value.isActive
        return if (isHotspotOrP2p) allowHotspotDirectPref else allowWifiLanPref
    }

    fun startDiscovery() {
        manualDisconnectRequested = false
        _errorMessage.value = null
        if (!allowWifiLan && !allowHotspotDirect) {
            _scanStatusMessage.value = "Enable Wi-Fi or Hotspot in Connections."
            if (peerSessions.isEmpty()) _connectionState.value = ConnectionState.IDLE
            return
        }
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
        wifiLanManager.start { channel ->
            handleIncomingChannel(channel)
        }
        wifiLanManager.startActiveScanWindow(18_000L)
        if (allowHotspotDirect && permissionManager.hasHotspotPermissions() && !wifiLanManager.localHotspotInfo.value.isActive) {
            runCatching { wifiDirectManager?.discoverPeers() }
        }
        val activeIp = wifiLanManager.localWifiIp.value
        _scanStatusMessage.value = when {
            wifiLanManager.localHotspotInfo.value.isActive -> "Searching Hotspot & Wi-Fi peers..."
            !activeIp.isNullOrBlank() -> "Searching Same Wi-Fi ($activeIp)..."
            wifiDirectState.value.isP2pEnabled -> "Searching Wi-Fi Direct nearby..."
            else -> "Turn on Wi-Fi or App Hotspot to discover peers."
        }
        if (peerSessions.isEmpty()) {
            _connectionState.value = ConnectionState.SCANNING
        }
    }

    fun stopDiscovery() {
        bleScanner.stopScan()
        wifiLanManager.stopActiveScanWindow()
        wifiDirectManager?.stopPeerDiscovery()
        _scanStatusMessage.value = null
        if (_connectionState.value == ConnectionState.SCANNING && peerSessions.isEmpty()) {
            _connectionState.value = if (wifiDiscoveredPeers.value.isNotEmpty()) {
                ConnectionState.DEVICE_FOUND
            } else {
                ConnectionState.IDLE
            }
        }
    }

    fun startRadarScanning() {
        _isRadarActive.value = true
        p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
        if (allowWifiLan || allowHotspotDirect) {
            wifiLanManager.start { channel ->
                handleIncomingChannel(channel)
            }
            wifiLanManager.startActiveScanWindow(25_000L)
        }
        if (allowHotspotDirect && permissionManager.hasHotspotPermissions() && !wifiLanManager.localHotspotInfo.value.isActive) {
            runCatching { wifiDirectManager?.discoverPeers() }
        }
    }

    fun stopRadarScanning() {
        _isRadarActive.value = false
        wifiLanManager.stopActiveScanWindow()
        bleScanner.stopRadarScanning()
    }

    fun sendFriendRequest(device: DiscoveredDevice, fromAutoReconnect: Boolean = false) {
        if (peerSessions.size >= Constants.MAX_CONNECTED_PEERS) {
            if (!fromAutoReconnect) {
                _errorMessage.value = "Maximum ${Constants.MAX_CONNECTED_PEERS} group devices already connected."
            }
            return
        }

        // Check if already connected to this exact peer
        val alreadyConnected = peerSessions.values.any { session ->
            BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(session.peer.deviceId)) == device.shortId ||
                session.peer.deviceId == device.shortId
        }
        if (alreadyConnected) return

        outgoingRequestJob?.cancel()
        manualDisconnectRequested = false
        manualDisconnectedPeersUntil.clear()
        bleScanner.stopScan()
        _errorMessage.value = null
        lastTargetBluetoothDevice = device.bluetoothDevice

        outgoingRequestJob = scope.launch {
            if (peerSessions.isEmpty()) {
                _connectionState.value = ConnectionState.REQUESTING
            }
            _outgoingRequestTarget.value = device.displayName
            _outgoingRequestTargetShortId.value = device.shortId

            try {
                delay(280L)
                val profile = identityManager.currentProfile()
                val reqPayload = GattFriendRequestPayload(
                    requestId = UUID.randomUUID().toString(),
                    deviceId = profile.deviceId,
                    displayName = profile.displayName.ifBlank { identityManager.defaultDeviceName() },
                    nickname = profile.deviceNickname,
                    fingerprint = securityManager.getLocalFingerprint(),
                )

                val decision = try {
                    gattFriendClient.sendRequestAndWaitDecision(
                        device = device.bluetoothDevice,
                        payload = reqPayload,
                        timeoutMs = if (fromAutoReconnect) 18_000L else 90_000L,
                    )
                } catch (firstError: IllegalStateException) {
                    if (manualDisconnectRequested) throw firstError
                    Logger.w("Connection", "First GATT attempt failed, retrying after BLE cooldown", firstError)
                    delay(450L)
                    gattFriendClient.sendRequestAndWaitDecision(
                        device = device.bluetoothDevice,
                        payload = reqPayload,
                        timeoutMs = if (fromAutoReconnect) 18_000L else 90_000L,
                    )
                }

                when (decision) {
                    is FriendDecision.Accepted -> {
                        _outgoingRequestTarget.value = null
                        _outgoingRequestTargetShortId.value = null
                        if (peerSessions.isEmpty()) {
                            _connectionState.value = ConnectionState.CONNECTING
                        }
                        delay(300L)
                        val socket = openAcceptedSocket(device.bluetoothDevice, decision.l2capPsm)
                        performInitiatorHandshake(BluetoothSocketChannel(socket), device.displayName)
                    }
                    FriendDecision.Rejected, FriendDecision.Blocked -> {
                        _outgoingRequestTarget.value = null
                        _outgoingRequestTargetShortId.value = null
                        syncOverallConnectionState(ConnectionState.DISCONNECTED)
                        if (!fromAutoReconnect) {
                            _errorMessage.value = "${device.displayName} declined your friend request."
                        }
                    }
                    FriendDecision.Pending -> {
                        _outgoingRequestTarget.value = null
                        _outgoingRequestTargetShortId.value = null
                        syncOverallConnectionState(ConnectionState.ERROR)
                        if (!fromAutoReconnect) {
                            _errorMessage.value = "Request timed out waiting for ${device.displayName}."
                        }
                    }
                }
            } catch (e: SecurityException) {
                _outgoingRequestTarget.value = null
                _outgoingRequestTargetShortId.value = null
                syncOverallConnectionState(ConnectionState.ERROR)
                if (!fromAutoReconnect) {
                    _errorMessage.value = "Bluetooth permission denied while sending request."
                }
            } catch (e: Exception) {
                Logger.w("Connection", "Friend request / connection failed", e)
                _outgoingRequestTarget.value = null
                _outgoingRequestTargetShortId.value = null
                if (!manualDisconnectRequested && !fromAutoReconnect && peerSessions.isEmpty()) {
                    _connectionState.value = ConnectionState.ERROR
                    _errorMessage.value = "Could not reach ${device.displayName}. Make sure Bluetooth is ON and NEAR TALK is open on that phone."
                } else {
                    syncOverallConnectionState(ConnectionState.DISCONNECTED)
                }
            }
        }
    }

    fun sendFriendRequestOverWifi(wifiPeer: WifiDiscoveredPeer, fromAutoReconnect: Boolean = false) {
        val existingSession = peerSessions[wifiPeer.deviceId]
        if (existingSession?.peer?.transportMedium?.isWifiBased == true) return
        val isUpgrade = existingSession != null
        if (!isUpgrade && peerSessions.size >= Constants.MAX_CONNECTED_PEERS) {
            if (!fromAutoReconnect) {
                _errorMessage.value = "Maximum ${Constants.MAX_CONNECTED_PEERS} group devices already connected."
            }
            return
        }

        manualDisconnectRequested = false
        manualDisconnectedPeersUntil.remove(wifiPeer.deviceId)
        peerReconnectJobs.remove(wifiPeer.deviceId)?.cancel()
        syncConnectingPeerIds()
        if (!isUpgrade) {
            outgoingRequestJob?.cancel()
            _errorMessage.value = null
        }

        val job = scope.launch {
            if (!isUpgrade && !fromAutoReconnect) {
                if (peerSessions.isEmpty()) {
                    _connectionState.value = ConnectionState.REQUESTING
                }
                _outgoingRequestTarget.value = wifiPeer.displayName
                _outgoingRequestTargetShortId.value = wifiPeer.shortId
            }

            try {
                val channel = wifiLanManager.connectToPeer(wifiPeer.hostAddress, wifiPeer.tcpPort)
                performInitiatorHandshake(channel, wifiPeer.displayName)
            } catch (e: Exception) {
                Logger.w("Connection", "Wi-Fi/Hotspot connection failed to ${wifiPeer.displayName}", e)
                if (!isUpgrade && !fromAutoReconnect) {
                    _outgoingRequestTarget.value = null
                    _outgoingRequestTargetShortId.value = null
                    if (!manualDisconnectRequested && peerSessions.isEmpty()) {
                        _connectionState.value = ConnectionState.ERROR
                        _errorMessage.value = "Could not reach ${wifiPeer.displayName} over Wi-Fi Hotspot."
                    } else {
                        syncOverallConnectionState(ConnectionState.DISCONNECTED)
                    }
                }
            }
        }
        if (!isUpgrade && !fromAutoReconnect) {
            outgoingRequestJob = job
        }
    }

    fun connectToManualIp(rawIp: String, port: Int = Constants.WIFI_LAN_TCP_PORT): Boolean {
        val cleanIp = rawIp.trim()
        val ipv4Regex = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")
        if (!ipv4Regex.matches(cleanIp)) {
            _errorMessage.value = "Enter a valid IPv4 address (e.g. 192.168.1.105)."
            return false
        }
        if (cleanIp == wifiLanManager.localWifiIp.value) {
            _errorMessage.value = "That is your own phone's IP address."
            return false
        }
        manualDisconnectRequested = false
        _errorMessage.value = null
        wifiLanManager.start { channel -> handleIncomingChannel(channel) }
        outgoingRequestJob?.cancel()
        outgoingRequestJob = scope.launch {
            if (peerSessions.isEmpty()) {
                _connectionState.value = ConnectionState.REQUESTING
            }
            _outgoingRequestTarget.value = cleanIp
            _outgoingRequestTargetShortId.value = null
            try {
                wifiLanManager.sendDirectBeaconNow(cleanIp)
                val channel = wifiLanManager.connectToPeer(cleanIp, port)
                performInitiatorHandshake(channel, cleanIp)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Logger.w("Connection", "Manual IP connect failed ($cleanIp:$port)", e)
                _outgoingRequestTarget.value = null
                _outgoingRequestTargetShortId.value = null
                if (!manualDisconnectRequested && peerSessions.isEmpty()) {
                    _connectionState.value = ConnectionState.ERROR
                    _errorMessage.value = "Could not connect to $cleanIp:$port. Make sure both phones are on the same Wi-Fi/Hotspot and NEAR TALK is open."
                } else {
                    syncOverallConnectionState(ConnectionState.DISCONNECTED)
                }
            }
        }
        return true
    }

    fun cancelOutgoingRequest() {
        manualDisconnectRequested = true
        manualDisconnectAtMs = System.currentTimeMillis()
        outgoingRequestJob?.cancel()
        outgoingRequestJob = null
        gattFriendClient.close()
        pendingHandshakes.keys.toList().forEach { t ->
            cleanupPendingHandshake(t)
        }
        _outgoingRequestTarget.value = null
        _outgoingRequestTargetShortId.value = null
        syncOverallConnectionState(ConnectionState.IDLE)
        _errorMessage.value = null
    }

    fun connectToSavedDevice(deviceEntity: DeviceEntity): Boolean {
        manualDisconnectRequested = false
        manualDisconnectedPeersUntil.remove(deviceEntity.id)

        // Strict transport priority: (1) Wi-Fi Direct -> (2) Local Wi-Fi / Hotspot LAN -> (3) Bluetooth fallback
        val p2pMgr = wifiDirectManager
        val p2pState = wifiDirectState.value
        if (allowHotspotDirect && p2pMgr != null && p2pState.isP2pEnabled && !localHotspotInfo.value.isActive && permissionManager.hasHotspotPermissions()) {
            val matchedP2p = p2pState.peers.firstOrNull { isTrustedWifiDirectPeer(it, listOf(deviceEntity)) }
            if (matchedP2p != null && p2pState.canAcceptAdditionalPeer(matchedP2p.deviceAddress)) {
                if (connectWifiDirectPeer(matchedP2p.deviceAddress)) {
                    ConnectionDiagnostics.record(
                        event = DiagnosticEvent.TRANSPORT_SELECTED,
                        localDeviceId = resolveLocalIdSync().orEmpty(),
                        remoteDeviceId = deviceEntity.id,
                        transport = TransportMedium.WIFI_DIRECT.name,
                        detail = "connectToSavedDevice matched Wi-Fi Direct peer",
                    )
                    return true
                }
            }
        }

        if (allowWifiLan || allowHotspotDirect) {
            wifiLanManager.findPeer(deviceEntity.id)?.let { wifiMatch ->
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.TRANSPORT_SELECTED,
                    localDeviceId = resolveLocalIdSync().orEmpty(),
                    remoteDeviceId = deviceEntity.id,
                    transport = TransportMedium.WIFI_HOTSPOT.name,
                    detail = "connectToSavedDevice selected Local Wi-Fi / Hotspot",
                )
                sendFriendRequestOverWifi(wifiMatch)
                return true
            }
        }
        // Trigger Wi-Fi Direct & Wi-Fi LAN discovery so proximity loops catch the friend
        if (allowHotspotDirect && permissionManager.hasHotspotPermissions() && wifiDirectState.value.isP2pEnabled && !localHotspotInfo.value.isActive) {
            wifiDirectManager?.discoverPeers()
        }
        pulseScanForAutoReconnect()
        return false
    }

    fun pulseScanForAutoReconnect() {
        if (allowWifiLan || allowHotspotDirect) {
            wifiLanManager.start { channel -> handleIncomingChannel(channel) }
            wifiLanManager.pulseDiscovery()
        }
    }

    suspend fun pairAndConnectFromQr(qr: QrPeerPayload): String {
        val localId = identityManager.ensureDeviceId()
        if (qr.deviceId == localId) {
            return "This is your own NEAR TALK QR code."
        }
        val existing = deviceRepository.getDevice(qr.deviceId)
        deviceRepository.upsertDevice(
            DeviceEntity(
                id = qr.deviceId,
                displayName = qr.displayName,
                nickname = existing?.nickname.orEmpty(),
                publicKeyFingerprint = qr.fingerprint,
                bluetoothAddress = existing?.bluetoothAddress,
                profileImage = existing?.profileImage,
                lastConnectedAt = existing?.lastConnectedAt ?: 0L,
                isTrusted = true,
                isBlocked = false,
            ),
        )
        if (existing?.isBlocked == true) {
            deviceRepository.setBlocked(qr.deviceId, false)
        }
        deviceRepository.setTrusted(qr.deviceId, true)

        // Step 1: Preserve already connected Wi-Fi Direct / Local Wi-Fi link
        val currentSession = peerSessions[qr.deviceId]
        if (currentSession?.peer?.transportMedium?.isWifiBased == true) {
            ConnectionDiagnostics.record(
                event = DiagnosticEvent.TRANSPORT_SELECTED,
                localDeviceId = localId,
                remoteDeviceId = qr.deviceId,
                transport = currentSession.peer.transportMedium.name,
                detail = "QR paired: preserved existing healthy Wi-Fi session",
            )
            return "${qr.displayName} is already connected over Wi-Fi!"
        }

        if (allowWifiLan || allowHotspotDirect) {
            // Ensure high-speed listeners & Wi-Fi LAN beacons are active
            wifiLanManager.start { channel -> handleIncomingChannel(channel) }
            wifiLanManager.pulseDiscovery()
        }

        // Step 2: Check Wi-Fi Direct healthy P2P group / immediate P2P peer match if capacity permits
        val p2pMgr = wifiDirectManager
        val p2pState = wifiDirectState.value
        if (allowHotspotDirect && p2pMgr != null && p2pState.isP2pEnabled && !localHotspotInfo.value.isActive && permissionManager.hasHotspotPermissions()) {
            val matchedP2p = p2pState.peers.firstOrNull { peer ->
                (!qr.p2pMac.isNullOrBlank() && peer.deviceAddress.equals(qr.p2pMac, ignoreCase = true)) ||
                    peer.deviceName.equals(qr.displayName.trim(), ignoreCase = true) ||
                    p2pTrustPrefs.getString("mac_${peer.deviceAddress}", null) == qr.deviceId
            }
            if (matchedP2p != null && p2pState.canAcceptAdditionalPeer(matchedP2p.deviceAddress)) {
                if (connectWifiDirectPeer(matchedP2p.deviceAddress)) {
                    ConnectionDiagnostics.record(
                        event = DiagnosticEvent.TRANSPORT_SELECTED,
                        localDeviceId = localId,
                        remoteDeviceId = qr.deviceId,
                        transport = TransportMedium.WIFI_DIRECT.name,
                        detail = "QR pairing selected Wi-Fi Direct peer",
                    )
                    return "Verified & trusted ${qr.displayName}! Connecting over Wi-Fi Direct..."
                }
            }
        }

        // Step 3: Local Wi-Fi / Hotspot LAN check or direct QR Hotspot/IP connect
        if (allowWifiLan || allowHotspotDirect) {
            wifiLanManager.findPeer(qr.deviceId)?.let { wifiMatch ->
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.TRANSPORT_SELECTED,
                    localDeviceId = localId,
                    remoteDeviceId = qr.deviceId,
                    transport = TransportMedium.WIFI_HOTSPOT.name,
                    detail = "QR pairing selected Local Wi-Fi / Hotspot",
                )
                sendFriendRequestOverWifi(wifiMatch)
                return "Verified & trusted ${qr.displayName}! Connecting over Local Wi-Fi / Hotspot..."
            }
        }

        // If already connected via Bluetooth and Wi-Fi isn't available yet, probe upgrades asynchronously
        if (currentSession != null) {
            qrPairingJob?.cancel()
            qrPairingJob = scope.launch {
                tryQrWifiUpgrade(qr)
            }
            return "${qr.displayName} is connected and verified!"
        }

        // Step 4: Unified Wi-Fi pipeline: QR v2 Hotspot -> Wi-Fi Direct P2P -> Local Wi-Fi LAN
        val canUseP2p = allowHotspotDirect && p2pMgr != null && p2pState.isP2pEnabled && !localHotspotInfo.value.isActive &&
            !p2pState.isGroupAtCapacity && permissionManager.hasHotspotPermissions()

        if ((qr.hasHotspotCredentials && allowHotspotDirect) || (!qr.hostIp.isNullOrBlank() && (allowWifiLan || allowHotspotDirect)) || canUseP2p) {
            qrPairingJob?.cancel()
            if (canUseP2p) p2pMgr?.discoverPeers()
            qrPairingJob = scope.launch {
                val fastPeer = pairAndConnectFastShareFromQr(qr).getOrNull()
                if (fastPeer != null || peerSessions.containsKey(qr.deviceId)) return@launch

                if (allowWifiLan || allowHotspotDirect) {
                    val lanMatch = withTimeoutOrNull(8_000L) {
                        wifiLanManager.discoveredPeers
                            .first { list -> list.any { it.deviceId == qr.deviceId } }
                            .firstOrNull { it.deviceId == qr.deviceId }
                    }
                    if (lanMatch != null && !peerSessions.containsKey(qr.deviceId)) {
                        sendFriendRequestOverWifi(lanMatch)
                    }
                }
            }
            return "Verified & trusted ${qr.displayName}! Connecting over Hotspot / Wi-Fi..."
        }
        if (allowWifiLan || allowHotspotDirect) {
            qrPairingJob?.cancel()
            qrPairingJob = scope.launch {
                val lanMatch = withTimeoutOrNull(10_000L) {
                    wifiLanManager.discoveredPeers
                        .first { list -> list.any { it.deviceId == qr.deviceId } }
                        .firstOrNull { it.deviceId == qr.deviceId }
                }
                if (lanMatch != null && !peerSessions.containsKey(qr.deviceId)) {
                    sendFriendRequestOverWifi(lanMatch)
                }
            }
            return "Verified & trusted ${qr.displayName}! Scanning Wi-Fi to connect..."
        }
        return "Verified & trusted ${qr.displayName} via QR."
    }

    /**
     * SHAREit-style zero-Bluetooth high-speed connection from scanned QR:
     * Joins Receiver's App Hotspot (via WifiNetworkSpecifier) OR connects via direct IP / Wi-Fi Direct P2P.
     */
    suspend fun pairAndConnectFastShareFromQr(
        qr: QrPeerPayload,
        onStatus: (String) -> Unit = {},
    ): Result<ConnectedPeer> {
        val localId = identityManager.ensureDeviceId()
        if (qr.deviceId == localId) {
            return Result.failure(IllegalStateException("This is your own NEAR TALK QR code."))
        }
        if (!allowHotspotDirect && !allowWifiLan) {
            return Result.failure(IllegalStateException("Enable Hotspot / Wi-Fi Direct or Same Wi-Fi in Connections to transfer files."))
        }

        val existing = deviceRepository.getDevice(qr.deviceId)
        deviceRepository.upsertDevice(
            DeviceEntity(
                id = qr.deviceId,
                displayName = qr.displayName,
                nickname = existing?.nickname.orEmpty(),
                publicKeyFingerprint = qr.fingerprint,
                bluetoothAddress = existing?.bluetoothAddress,
                profileImage = existing?.profileImage,
                lastConnectedAt = existing?.lastConnectedAt ?: 0L,
                isTrusted = true,
                isBlocked = false,
            ),
        )
        if (existing?.isBlocked == true) {
            deviceRepository.setBlocked(qr.deviceId, false)
        }
        deviceRepository.setTrusted(qr.deviceId, true)

        peerSessions[qr.deviceId]?.peer?.takeIf { it.transportMedium.isWifiBased }?.let {
            return Result.success(it)
        }

        manualDisconnectRequested = false
        manualDisconnectedPeersUntil.remove(qr.deviceId)
        wifiLanManager.start { channel -> handleIncomingChannel(channel) }
        val targetPort = qr.tcpPort ?: Constants.WIFI_LAN_TCP_PORT

        // 1) Check discovered LAN peer first (same Wi-Fi router or already-joined Hotspot)
        wifiLanManager.findPeer(qr.deviceId)?.let { lanPeer ->
            onStatus("Connecting over Wi-Fi (${lanPeer.hostAddress})...")
            val direct = connectDirectIpForQr(qr, lanPeer.hostAddress, lanPeer.tcpPort)
            if (direct != null) return Result.success(direct)
        }

        // 2) If host IP looks like same Wi-Fi LAN (not Hotspot AP), try fast direct TCP before Hotspot prompt
        val remoteIp = qr.hostIp?.trim()?.takeIf { it.isNotBlank() }
        val localIp = wifiLanManager.localWifiIp.value
        val sameSubnet = !remoteIp.isNullOrBlank() && !localIp.isNullOrBlank() &&
            remoteIp.substringBeforeLast('.') == localIp.substringBeforeLast('.')
        if (remoteIp != null && (sameSubnet || (!qr.hasHotspotCredentials && allowWifiLan))) {
            onStatus("Handshaking over Wi-Fi ($remoteIp)...")
            val direct = connectDirectIpForQr(qr, remoteIp, targetPort, timeoutMs = 4_000)
            if (direct != null) return Result.success(direct)
        }

        // 3) SHAREit Direct / Hotspot Join via QR Credentials (zero BT)
        if (qr.hasHotspotCredentials && allowHotspotDirect) {
            val credSsid = qr.hotspotSsid!!
            val credPass = qr.hotspotPassphrase!!
            val isDirectGroupCreds = credSsid.startsWith("DIRECT-", ignoreCase = true)

            if (isDirectGroupCreds && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wifiDirectManager != null) {
                onStatus("Joining ${qr.displayName}'s Wi-Fi Direct Group...")
                p2pAutoAcceptUntilMs = System.currentTimeMillis() + 180_000L
                val directStarted = wifiDirectManager.connectWithCredentials(credSsid, credPass)
                if (directStarted) {
                    val joinedViaP2p = withTimeoutOrNull(9_000L) {
                        connectedPeers
                            .first { list -> list.any { it.deviceId == qr.deviceId && it.transportMedium.isWifiBased } }
                            .firstOrNull { it.deviceId == qr.deviceId && it.transportMedium.isWifiBased }
                    }
                    if (joinedViaP2p != null) return Result.success(joinedViaP2p)
                }
            }

            onStatus("Joining ${qr.displayName}'s Wi-Fi link ($credSsid)...")
            val (network, gwIp) = wifiLanManager.connectViaHotspotSpecifier(
                ssid = credSsid,
                passphrase = credPass,
                timeoutMs = 24_000L,
            )
            if (network != null) {
                onStatus("Wi-Fi linked! Handshaking over TCP...")
                delay(450L)
                val candidates = listOfNotNull(gwIp, remoteIp, "192.168.43.1", "192.168.49.1")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                for (candidateIp in candidates) {
                    val peer = connectDirectIpForQr(qr, candidateIp, targetPort, timeoutMs = 5_500)
                    if (peer != null) return Result.success(peer)
                }
            }
        }

        // 4) Direct IP retry in case Hotspot or tethering was already joined manually
        if (remoteIp != null) {
            onStatus("Connecting directly to $remoteIp...")
            val peer = connectDirectIpForQr(qr, remoteIp, targetPort, timeoutMs = 4_500)
            if (peer != null) return Result.success(peer)
        }

        // 5) Wi-Fi Direct P2P via embedded MAC or name match
        val p2pMgr = wifiDirectManager
        val p2pState = wifiDirectState.value
        if (allowHotspotDirect && p2pMgr != null && p2pState.isP2pEnabled && !localHotspotInfo.value.isActive && permissionManager.hasHotspotPermissions()) {
            onStatus("Forming Wi-Fi Direct P2P link...")
            p2pMgr.discoverPeers()
            val directMac = qr.p2pMac?.trim()?.takeIf { it.isNotBlank() }
            val matchedMac = directMac ?: withTimeoutOrNull(5_000L) {
                wifiDirectState
                    .first { st ->
                        st.peers.any { p ->
                            p.deviceName.equals(qr.displayName.trim(), ignoreCase = true) ||
                                p2pTrustPrefs.getString("mac_${p.deviceAddress}", null) == qr.deviceId
                        }
                    }
                    .peers
                    .firstOrNull { p ->
                        p.deviceName.equals(qr.displayName.trim(), ignoreCase = true) ||
                            p2pTrustPrefs.getString("mac_${p.deviceAddress}", null) == qr.deviceId
                    }?.deviceAddress
            }
            if (!matchedMac.isNullOrBlank() && connectWifiDirectPeer(matchedMac)) {
                val p2pConnected = withTimeoutOrNull(16_000L) {
                    connectedPeers.first { list -> list.any { it.deviceId == qr.deviceId && it.transportMedium.isWifiBased } }
                        .firstOrNull { it.deviceId == qr.deviceId && it.transportMedium.isWifiBased }
                }
                if (p2pConnected != null) return Result.success(p2pConnected)
            }
        }

        // 6) Final check for LAN beacon arrival
        wifiLanManager.pulseDiscovery()
        val lateLanPeer = withTimeoutOrNull(3_000L) {
            wifiLanManager.discoveredPeers
                .first { list -> list.any { it.deviceId == qr.deviceId } }
                .firstOrNull { it.deviceId == qr.deviceId }
        }
        if (lateLanPeer != null) {
            val peer = connectDirectIpForQr(qr, lateLanPeer.hostAddress, lateLanPeer.tcpPort)
            if (peer != null) return Result.success(peer)
        }

        return Result.failure(
            IllegalStateException(
                "Could not connect to ${qr.displayName} over Hotspot or Wi-Fi Direct. Make sure Receiver is open and nearby.",
            ),
        )
    }

    private suspend fun connectDirectIpForQr(
        qr: QrPeerPayload,
        targetIp: String,
        port: Int,
        timeoutMs: Int = Constants.WIFI_LAN_CONNECT_TIMEOUT_MS.toInt(),
    ): ConnectedPeer? {
        peerSessions[qr.deviceId]?.peer?.takeIf { it.transportMedium.isWifiBased }?.let { return it }
        return try {
            val channel = wifiLanManager.connectToPeer(targetIp, port, timeoutMs = timeoutMs)
            performInitiatorHandshake(channel, qr.displayName)
            peerSessions[qr.deviceId]?.peer ?: connectedPeers.value.firstOrNull { it.deviceId == qr.deviceId }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Logger.w("Connection", "Direct QR TCP handshake failed ($targetIp:$port)", e)
            null
        }
    }

    private suspend fun tryQrWifiUpgrade(qr: QrPeerPayload) {
        val p2pMgr = wifiDirectManager
        val p2pState = wifiDirectState.value
        if (p2pMgr != null && p2pState.isP2pEnabled && !localHotspotInfo.value.isActive &&
            !p2pState.isGroupAtCapacity && permissionManager.hasHotspotPermissions()
        ) {
            val matchedP2p = p2pState.peers.firstOrNull {
                it.deviceName.equals(qr.displayName.trim(), ignoreCase = true) ||
                    p2pTrustPrefs.getString("mac_${it.deviceAddress}", null) == qr.deviceId
            }
            if (matchedP2p != null && p2pState.canAcceptAdditionalPeer(matchedP2p.deviceAddress)) {
                connectWifiDirectPeer(matchedP2p.deviceAddress)
                return
            }
        }
        wifiLanManager.pulseDiscovery()
        val lanMatch = withTimeoutOrNull(3_000L) {
            wifiLanManager.discoveredPeers
                .first { list -> list.any { it.deviceId == qr.deviceId } }
                .firstOrNull { it.deviceId == qr.deviceId }
        }
        if (lanMatch != null && peerSessions[qr.deviceId]?.peer?.transportMedium?.isWifiBased != true) {
            sendFriendRequestOverWifi(lanMatch, fromAutoReconnect = true)
        }
    }

    private suspend fun openAcceptedSocket(btDevice: BluetoothDevice, l2capPsm: Int): BluetoothSocket {
        if (l2capPsm > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return l2capClient.connect(btDevice, l2capPsm)
            } catch (e: Exception) {
                Logger.w("Connection", "L2CAP CoC failed, attempting Classic RFCOMM fallback", e)
            }
        }
        return rfcommClient.connect(btDevice)
    }

    @SuppressLint("MissingPermission")
    private suspend fun performInitiatorHandshake(channel: TransportChannel, fallbackName: String) {
        val profile = identityManager.currentProfile()
        if (profile.deviceId.isNotBlank()) lastKnownLocalId = profile.deviceId
        val eph = securityManager.generateEphemeralKeyPair()
        val nonce = securityManager.generateRandomBytes(32)
        val sessionSecurity = securityManager.forkSessionSecurity()
        val transport = createAndAttachPendingTransport(
            channel = channel,
            sessionSecurity = sessionSecurity,
            isInitiator = true,
            localDeviceId = profile.deviceId,
            ephemeralKeyPair = eph,
            localNonce = nonce,
            fallbackDisplayName = fallbackName,
        )

        if (peerSessions.isEmpty()) {
            _connectionState.value = ConnectionState.AUTHENTICATING
        }

        val handshakePayload = encodeHandshakePayload(
            deviceId = profile.deviceId,
            displayName = profile.displayName.ifBlank { identityManager.defaultDeviceName() },
            nickname = profile.deviceNickname,
            identityPub = sessionSecurity.getIdentityPublicKeyBytes(),
            ephemeralPub = eph.public.encoded,
            nonce = nonce,
        )
        val seq = pendingHandshakes[transport]?.controlSeq?.getAndIncrement() ?: 1L
        transport.sendControlOrMessage(
            buildPacket(
                type = PacketType.HANDSHAKE,
                senderId = profile.deviceId,
                receiverId = "",
                sequenceNumber = seq,
                payload = handshakePayload,
            ),
        )

        val timeoutMs = if (channel.transportMedium.isWifiBased &&
            !peerSessions.values.any { it.peer.deviceId.isNotBlank() }
        ) {
            90_000L
        } else {
            Constants.HANDSHAKE_TIMEOUT_MS + 10_000L
        }
        withTimeout(timeoutMs) {
            // Wait until this pending handshake promotes into peerSessions or gets closed
            while (pendingHandshakes.containsKey(transport)) {
                delay(80L)
            }
        }
    }

    private suspend fun handleIncomingGattFriendRequest(
        btDevice: BluetoothDevice,
        payload: GattFriendRequestPayload,
    ) {
        if (deviceRepository.isBlocked(payload.deviceId)) {
            gattFriendServer.sendDecision(payload.requestId, FriendDecision.Blocked)
            return
        }
        if (peerSessions.size >= Constants.MAX_CONNECTED_PEERS && !peerSessions.containsKey(payload.deviceId)) {
            gattFriendServer.sendDecision(payload.requestId, FriendDecision.Rejected)
            return
        }

        val trusted = deviceRepository.isTrusted(payload.deviceId)
        val prefs = userPreferencesRepository.userProfile.first()
        if (trusted && prefs.autoAcceptTrusted) {
            val psm = ensureServersStartedForAccept()
            preApprovedPeers[payload.deviceId] = System.currentTimeMillis() + 60_000L
            gattFriendServer.sendDecision(payload.requestId, FriendDecision.Accepted(psm))
            return
        }

        pendingGattRequestId = payload.requestId
        lastTargetBluetoothDevice = btDevice
        _incomingRequest.value = IncomingConnectionRequest(
            deviceId = payload.deviceId,
            displayName = payload.displayName,
            nickname = payload.nickname,
            fingerprint = payload.fingerprint,
            isTrusted = trusted,
        )
        postFriendRequestNotification(payload.displayName)
    }

    private fun ensureServersStartedForAccept(): Int {
        val psm = l2capServer.start { socket -> handleIncomingChannel(BluetoothSocketChannel(socket)) }
        if (!rfcommServer.isListening) {
            rfcommServer.start { socket -> handleIncomingChannel(BluetoothSocketChannel(socket)) }
        }
        return psm
    }

    fun respondToIncomingRequest(accept: Boolean) {
        val request = _incomingRequest.value
        val gattReqId = pendingGattRequestId
        _incomingRequest.value = null
        cancelFriendRequestNotification()

        if (gattReqId != null && request != null) {
            pendingGattRequestId = null
            if (accept) {
                val psm = ensureServersStartedForAccept()
                preApprovedPeers[request.deviceId] = System.currentTimeMillis() + 60_000L
                if (peerSessions.isEmpty()) {
                    _connectionState.value = ConnectionState.CONNECTING
                }
                gattFriendServer.sendDecision(gattReqId, FriendDecision.Accepted(psm))
            } else {
                gattFriendServer.sendDecision(gattReqId, FriendDecision.Rejected)
                syncOverallConnectionState(ConnectionState.IDLE)
            }
            return
        }

        pendingUserDecision?.complete(accept)
    }

    private suspend fun handleIncomingChannel(channel: TransportChannel) {
        if (peerSessions.size >= Constants.MAX_CONNECTED_PEERS && channel.transportMedium == TransportMedium.BLUETOOTH) {
            Logger.w("Connection", "Rejecting incoming socket; max ${Constants.MAX_CONNECTED_PEERS} peers reached")
            channel.close()
            return
        }
        manualDisconnectRequested = false
        if (peerSessions.isEmpty()) {
            _connectionState.value = ConnectionState.AUTHENTICATING
        }
        val profile = identityManager.currentProfile()
        val eph = securityManager.generateEphemeralKeyPair()
        val nonce = securityManager.generateRandomBytes(32)
        val sessionSecurity = securityManager.forkSessionSecurity()
        channel.remoteBluetoothDevice?.let { lastTargetBluetoothDevice = it }
        createAndAttachPendingTransport(
            channel = channel,
            sessionSecurity = sessionSecurity,
            isInitiator = false,
            localDeviceId = profile.deviceId,
            ephemeralKeyPair = eph,
            localNonce = nonce,
            fallbackDisplayName = "",
        )
    }

    @SuppressLint("MissingPermission")
    private fun createAndAttachPendingTransport(
        channel: TransportChannel,
        sessionSecurity: SecurityManager,
        isInitiator: Boolean,
        localDeviceId: String,
        ephemeralKeyPair: KeyPair,
        localNonce: ByteArray,
        fallbackDisplayName: String,
    ): BluetoothTransport {
        lateinit var transportRef: BluetoothTransport
        val transport = BluetoothTransport(
            channel = channel,
            securityManager = sessionSecurity,
            scope = scope,
            onTransportClosed = { cause -> handleTransportClosed(transportRef, cause) },
        )
        transportRef = transport

        val btDev = channel.remoteBluetoothDevice
        val ctx = PendingHandshake(
            transport = transport,
            security = sessionSecurity,
            isInitiator = isInitiator,
            localDeviceId = localDeviceId,
            ephemeralKeyPair = ephemeralKeyPair,
            localNonce = localNonce,
            bluetoothDevice = btDev,
            transportMedium = channel.transportMedium,
            remoteIpAddress = channel.remoteIpAddress,
            remoteDisplayName = fallbackDisplayName,
            remoteBluetoothAddress = runCatching { btDev?.address }.getOrNull(),
        )
        pendingHandshakes[transport] = ctx

        ctx.transportObserverJob = scope.launch {
            transport.inboundPackets.collect { rawPacket ->
                try {
                    ctx.lastInboundTimestampMs = System.currentTimeMillis()
                    peerSessions[ctx.remoteDeviceId]?.lastInboundTimestampMs = System.currentTimeMillis()
                    val packet = if (ctx.remoteDeviceId.isNotBlank() &&
                        rawPacket.type != PacketType.HANDSHAKE &&
                        rawPacket.type != PacketType.AUTH_REQUEST &&
                        rawPacket.type != PacketType.AUTH_RESPONSE &&
                        rawPacket.senderId != ctx.remoteDeviceId
                    ) {
                        rawPacket.copy(senderId = ctx.remoteDeviceId)
                    } else {
                        rawPacket
                    }
                    when (packet.type) {
                        PacketType.HANDSHAKE -> handleHandshakePacket(transport, packet)
                        PacketType.AUTH_REQUEST -> handleAuthRequestPacket(transport, packet)
                        PacketType.AUTH_RESPONSE -> handleAuthResponsePacket(transport, packet)
                        PacketType.CONNECTION_READY -> handleConnectionReadyPacket(transport)
                        PacketType.FAST_SHARE_ENDPOINT -> handleFastShareEndpointPacket(packet)
                        PacketType.MESH_DIRECTORY -> handleMeshDirectoryPacket(packet.senderId, packet.payload)
                        PacketType.MESH_CALL_SIGNAL -> handleMeshCallSignalPacket(packet.senderId, packet)
                        PacketType.HEARTBEAT -> handleHeartbeatPacket(packet)
                        PacketType.SOS_ALERT -> Unit
                        PacketType.DISCONNECT -> handleDisconnectPacket(transport, packet)
                        else -> _inboundControlAndMessagePackets.emit(packet)
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("Connection", "Failed processing inbound control packet", t)
                }
            }
        }

        ctx.audioObserverJob = scope.launch {
            transport.inboundAudioPackets.collect { rawPacket ->
                try {
                    ctx.lastInboundTimestampMs = System.currentTimeMillis()
                    peerSessions[ctx.remoteDeviceId]?.lastInboundTimestampMs = System.currentTimeMillis()
                    val packet = if (ctx.remoteDeviceId.isNotBlank() && rawPacket.senderId != ctx.remoteDeviceId) {
                        rawPacket.copy(senderId = ctx.remoteDeviceId)
                    } else {
                        rawPacket
                    }
                    if (packet.type == PacketType.MESH_CALL_AUDIO) {
                        handleMeshCallMediaPacket(ctx.remoteDeviceId, packet, isVideo = false)
                    } else {
                        _inboundAudioPackets.emit(packet)
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("Connection", "Failed processing inbound audio packet", t)
                }
            }
        }

        ctx.videoObserverJob = scope.launch {
            transport.inboundVideoPackets.collect { rawPacket ->
                try {
                    ctx.lastInboundTimestampMs = System.currentTimeMillis()
                    peerSessions[ctx.remoteDeviceId]?.lastInboundTimestampMs = System.currentTimeMillis()
                    val packet = if (ctx.remoteDeviceId.isNotBlank() && rawPacket.senderId != ctx.remoteDeviceId) {
                        rawPacket.copy(senderId = ctx.remoteDeviceId)
                    } else {
                        rawPacket
                    }
                    if (packet.type == PacketType.MESH_CALL_VIDEO) {
                        handleMeshCallMediaPacket(ctx.remoteDeviceId, packet, isVideo = true)
                    } else {
                        _inboundVideoPackets.emit(packet)
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("Connection", "Failed processing inbound video packet", t)
                }
            }
        }

        transport.start()
        return transport
    }

    private suspend fun handleHandshakePacket(transport: BluetoothTransport, packet: Packet) {
        val ctx = pendingHandshakes[transport] ?: return
        if (ctx.isInitiator) return
        val parsed = decodeHandshakePayload(packet.payload) ?: run {
            failPendingHandshake(transport, "Invalid handshake packet.")
            return
        }

        if (deviceRepository.isBlocked(parsed.deviceId)) {
            sendDisconnectReasonOnTransport(transport, ctx, "BLOCKED")
            failPendingHandshake(transport, "Blocked device attempted connection.")
            return
        }

        ctx.remoteDeviceId = parsed.deviceId
        ctx.remoteDisplayName = parsed.displayName
        ctx.remoteNickname = parsed.nickname
        ctx.remoteIdentityPub = parsed.identityPub
        ctx.remoteEphemeralPub = parsed.ephemeralPub
        ctx.remoteNonce = parsed.nonce
        ctx.remoteFingerprint = ctx.security.computeFingerprint(parsed.identityPub)

        val profile = identityManager.currentProfile()
        val transcriptB = buildTranscript(
            "AUTH_B",
            parsed.nonce,
            ctx.localNonce,
            parsed.ephemeralPub,
            ctx.ephemeralKeyPair.public.encoded,
        )
        val sigB = ctx.security.signTranscript(transcriptB)

        val authReqPayload = encodeAuthRequestPayload(
            deviceId = profile.deviceId,
            displayName = profile.displayName.ifBlank { identityManager.defaultDeviceName() },
            nickname = profile.deviceNickname,
            identityPub = ctx.security.getIdentityPublicKeyBytes(),
            ephemeralPub = ctx.ephemeralKeyPair.public.encoded,
            nonce = ctx.localNonce,
            signature = sigB,
        )
        transport.sendControlOrMessage(
            buildPacket(
                type = PacketType.AUTH_REQUEST,
                senderId = profile.deviceId,
                receiverId = parsed.deviceId,
                sequenceNumber = ctx.controlSeq.getAndIncrement(),
                payload = authReqPayload,
            ),
        )
    }

    private suspend fun handleAuthRequestPacket(transport: BluetoothTransport, packet: Packet) {
        val ctx = pendingHandshakes[transport] ?: return
        if (!ctx.isInitiator) return
        val parsed = decodeAuthRequestPayload(packet.payload) ?: run {
            failPendingHandshake(transport, "Invalid authentication request.")
            return
        }

        val transcriptB = buildTranscript(
            "AUTH_B",
            ctx.localNonce,
            parsed.nonce,
            ctx.ephemeralKeyPair.public.encoded,
            parsed.ephemeralPub,
        )
        if (!ctx.security.verifySignature(parsed.identityPub, transcriptB, parsed.signature)) {
            failPendingHandshake(transport, "Remote identity signature verification failed.")
            return
        }

        ctx.remoteDeviceId = parsed.deviceId
        ctx.remoteDisplayName = parsed.displayName
        ctx.remoteNickname = parsed.nickname
        ctx.remoteIdentityPub = parsed.identityPub
        ctx.remoteEphemeralPub = parsed.ephemeralPub
        ctx.remoteNonce = parsed.nonce
        ctx.remoteFingerprint = ctx.security.computeFingerprint(parsed.identityPub)

        val transcriptA = buildTranscript(
            "AUTH_A",
            ctx.localNonce,
            parsed.nonce,
            ctx.ephemeralKeyPair.public.encoded,
            parsed.ephemeralPub,
        )
        val sigA = ctx.security.signTranscript(transcriptA)
        transport.sendControlOrMessage(
            buildPacket(
                type = PacketType.AUTH_RESPONSE,
                senderId = ctx.localDeviceId,
                receiverId = parsed.deviceId,
                sequenceNumber = ctx.controlSeq.getAndIncrement(),
                payload = sigA,
            ),
        )

        ctx.security.establishSession(
            localEphemeralPrivate = ctx.ephemeralKeyPair.private,
            remoteEphemeralPublicBytes = parsed.ephemeralPub,
            localNonce = ctx.localNonce,
            remoteNonce = parsed.nonce,
            localDeviceId = ctx.localDeviceId,
            remoteDeviceId = parsed.deviceId,
        )
    }

    private suspend fun handleAuthResponsePacket(transport: BluetoothTransport, packet: Packet) {
        val ctx = pendingHandshakes[transport] ?: return
        if (ctx.isInitiator) return

        val transcriptA = buildTranscript(
            "AUTH_A",
            ctx.remoteNonce,
            ctx.localNonce,
            ctx.remoteEphemeralPub,
            ctx.ephemeralKeyPair.public.encoded,
        )
        if (!ctx.security.verifySignature(ctx.remoteIdentityPub, transcriptA, packet.payload)) {
            failPendingHandshake(transport, "Peer signature verification failed.")
            return
        }

        ctx.security.establishSession(
            localEphemeralPrivate = ctx.ephemeralKeyPair.private,
            remoteEphemeralPublicBytes = ctx.remoteEphemeralPub,
            localNonce = ctx.localNonce,
            remoteNonce = ctx.remoteNonce,
            localDeviceId = ctx.localDeviceId,
            remoteDeviceId = ctx.remoteDeviceId,
        )

        val trusted = deviceRepository.isTrusted(ctx.remoteDeviceId)
        val prefs = userPreferencesRepository.userProfile.first()
        val preExp = preApprovedPeers[ctx.remoteDeviceId] ?: 0L
        val isPreApprovedViaGatt = System.currentTimeMillis() <= preExp
        if (isPreApprovedViaGatt) {
            preApprovedPeers.remove(ctx.remoteDeviceId)
        }

        val accepted: Boolean = when {
            isPreApprovedViaGatt -> true
            peerSessions.containsKey(ctx.remoteDeviceId) -> true // Seamless upgrade from Bluetooth to Wi-Fi Hotspot
            ctx.transportMedium.isWifiBased && System.currentTimeMillis() <= p2pAutoAcceptUntilMs -> true
            trusted && prefs.autoAcceptTrusted -> true
            else -> {
                val decision = CompletableDeferred<Boolean>()
                pendingDecisionTransport = transport
                pendingUserDecision = decision
                _incomingRequest.value = IncomingConnectionRequest(
                    deviceId = ctx.remoteDeviceId,
                    displayName = ctx.remoteDisplayName,
                    nickname = ctx.remoteNickname,
                    fingerprint = ctx.remoteFingerprint,
                    isTrusted = trusted,
                )
                postFriendRequestNotification(ctx.remoteDisplayName)
                if (peerSessions.isEmpty()) {
                    _connectionState.value = ConnectionState.REQUESTING
                }
                try {
                    withTimeout(45_000L) { decision.await() }
                } catch (_: Exception) {
                    false
                } finally {
                    if (pendingDecisionTransport === transport) {
                        _incomingRequest.value = null
                        cancelFriendRequestNotification()
                        pendingUserDecision = null
                        pendingDecisionTransport = null
                    }
                }
            }
        }

        if (accepted) {
            finalizeConnectedPeer(transport, ctx)
            if (peerSessions[ctx.remoteDeviceId]?.transport === transport) {
                transport.sendControlOrMessage(
                    buildPacket(
                        type = PacketType.CONNECTION_READY,
                        senderId = ctx.localDeviceId,
                        receiverId = ctx.remoteDeviceId,
                        sequenceNumber = ctx.controlSeq.getAndIncrement(),
                        payload = byteArrayOf(1),
                    ),
                )
            }
        } else {
            sendDisconnectReasonOnTransport(transport, ctx, "REJECTED")
            cleanupPendingHandshake(transport)
            syncOverallConnectionState(ConnectionState.DISCONNECTED)
        }
    }

    private suspend fun handleConnectionReadyPacket(transport: BluetoothTransport) {
        val ctx = pendingHandshakes[transport] ?: return
        finalizeConnectedPeer(transport, ctx)
    }

    private suspend fun finalizeConnectedPeer(transport: BluetoothTransport, ctx: PendingHandshake) {
        pendingHandshakes.remove(transport)
        if (ctx.localDeviceId.isNotBlank()) lastKnownLocalId = ctx.localDeviceId
        val localId = resolveLocalIdSync() ?: ctx.localDeviceId

        if (ctx.transportMedium == TransportMedium.BLUETOOTH && !bluetoothManager.hardwareStatus.value.isEnabled) {
            ctx.manualClosed = true
            ctx.transportObserverJob?.cancel()
            ctx.audioObserverJob?.cancel()
            ctx.videoObserverJob?.cancel()
            transport.close(null)
            ctx.security.clearSession()
            updatePeerLifecycle(ctx.remoteDeviceId, TransportLifecycleState.RADIO_DISABLED)
            syncConnectingPeerIds()
            syncOverallConnectionState(ConnectionState.DISCONNECTED)
            return
        }

        val existingSession = peerSessions[ctx.remoteDeviceId]
        if (existingSession != null) {
            val existingAgeMs = (System.currentTimeMillis() - existingSession.lastInboundTimestampMs).coerceAtLeast(0L)
            val existingHealthy = existingSession.transport.isConnected &&
                (existingSession.peer.transportMedium != TransportMedium.BLUETOOTH || bluetoothManager.hardwareStatus.value.isEnabled)
            val shouldReplace = shouldIncomingReplaceExisting(
                localId = localId,
                remoteId = ctx.remoteDeviceId,
                existingIsWifi = existingSession.peer.transportMedium.isWifiBased,
                incomingIsWifi = ctx.transportMedium.isWifiBased,
                existingIsInitiator = existingSession.isInitiator,
                incomingIsInitiator = ctx.isInitiator,
                existingAgeMs = existingAgeMs,
                existingMedium = existingSession.peer.transportMedium,
                incomingMedium = ctx.transportMedium,
                existingHealthy = existingHealthy,
                hasActiveProtectedSession = isProtectedSessionActive?.invoke() == true,
            )
            if (!shouldReplace) {
                Logger.i(
                    "Connection",
                    "Keeping existing ${existingSession.peer.transportMedium} session for ${ctx.remoteDisplayName} and closing duplicate ${ctx.transportMedium}",
                )
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.TRANSPORT_SELECTED,
                    localDeviceId = localId,
                    remoteDeviceId = ctx.remoteDeviceId,
                    transport = existingSession.peer.transportMedium.name,
                    detail = "Preserved healthy ${existingSession.peer.transportMedium} over ${ctx.transportMedium}",
                )
                ctx.manualClosed = true
                ctx.transportObserverJob?.cancel()
                ctx.audioObserverJob?.cancel()
                ctx.videoObserverJob?.cancel()
                sendDisconnectReasonOnTransport(transport, ctx, Constants.DUPLICATE_SESSION_REASON)
                transport.close(null)
                ctx.security.clearSession()
                syncConnectingPeerIds()
                return
            }
        }

        val existing = deviceRepository.getDevice(ctx.remoteDeviceId)
        val isTrusted = existing?.isTrusted ?: true
        val remotePubB64 = if (ctx.remoteIdentityPub.isNotEmpty()) {
            Base64.encodeToString(ctx.remoteIdentityPub, Base64.NO_WRAP)
        } else {
            existing?.onlinePublicKeyB64
        }
        if (!remotePubB64.isNullOrBlank()) {
            peerIdentityPublicKeys[ctx.remoteDeviceId] = remotePubB64
        }
        deviceRepository.upsertDevice(
            DeviceEntity(
                id = ctx.remoteDeviceId,
                displayName = ctx.remoteDisplayName,
                nickname = ctx.remoteNickname,
                publicKeyFingerprint = ctx.remoteFingerprint,
                bluetoothAddress = ctx.remoteBluetoothAddress ?: existing?.bluetoothAddress,
                profileImage = existing?.profileImage,
                lastConnectedAt = System.currentTimeMillis(),
                isTrusted = isTrusted,
                isBlocked = false,
                onlinePublicKeyB64 = remotePubB64,
            ),
        )
        if (ctx.transportMedium == TransportMedium.WIFI_DIRECT) {
            rememberWifiDirectTrust(ctx.remoteDeviceId, ctx.remoteDisplayName)
        }
        manualDisconnectedPeersUntil.remove(ctx.remoteDeviceId)
        peerReconnectJobs.remove(ctx.remoteDeviceId)?.cancel()

        val peerObj = ConnectedPeer(
            deviceId = ctx.remoteDeviceId,
            displayName = ctx.remoteDisplayName,
            nickname = ctx.remoteNickname,
            fingerprint = ctx.remoteFingerprint,
            isTrusted = isTrusted,
            quality = ConnectionQuality.GOOD,
            measuredBitrateBps = transport.measuredBitrateBps,
            transportMedium = ctx.transportMedium,
            remoteIpAddress = ctx.remoteIpAddress,
            lifecycleState = TransportLifecycleState.OPERATIONAL,
        )
        val session = PeerSession(
            peer = peerObj,
            transport = transport,
            security = ctx.security,
            bluetoothDevice = ctx.bluetoothDevice ?: existingSession?.bluetoothDevice,
            isInitiator = ctx.isInitiator,
            controlSeq = ctx.controlSeq,
            transportObserverJob = ctx.transportObserverJob,
            audioObserverJob = ctx.audioObserverJob,
            videoObserverJob = ctx.videoObserverJob,
            lastInboundTimestampMs = ctx.lastInboundTimestampMs,
        )

        // Atomically replace session FIRST so active calls stay uninterrupted during transport upgrade
        val previous = peerSessions.put(peerObj.deviceId, session)
        updatePeerLifecycle(peerObj.deviceId, TransportLifecycleState.OPERATIONAL)
        meshRoutes.remove(peerObj.deviceId)
        publishMeshRoutes()
        startHeartbeatLoopForSession(session)

        publishConnectedPeers(preferredPeerId = peerObj.deviceId)
        syncConnectingPeerIds()
        _outgoingRequestTarget.value = null
        _outgoingRequestTargetShortId.value = null
        _connectionState.value = ConnectionState.CONNECTED
        _errorMessage.value = null

        if (previous != null) {
            previous.manualClosed = true
            closeSessionResources(previous)
            ConnectionDiagnostics.record(
                event = DiagnosticEvent.TRANSPORT_CHANGED,
                localDeviceId = localId,
                remoteDeviceId = peerObj.deviceId,
                transport = peerObj.transportMedium.name,
                detail = "Upgraded from ${previous.peer.transportMedium} to ${peerObj.transportMedium}",
            )
        } else {
            _peerConnectedEvents.tryEmit(peerObj.deviceId)
            ConnectionDiagnostics.record(
                event = DiagnosticEvent.TRANSPORT_SELECTED,
                localDeviceId = localId,
                remoteDeviceId = peerObj.deviceId,
                transport = peerObj.transportMedium.name,
                detail = "Session established with ${peerObj.displayName}",
            )
        }
        val localIp = wifiLanManager.localWifiIp.value ?: wifiLanManager.refreshLocalIp()
        if (!localIp.isNullOrBlank()) {
            scope.launch { sendFastShareEndpointToPeer(peerObj.deviceId, localIp) }
        }
        scope.launch { sendMeshDirectoryToAllPeers() }
        Logger.i(
            "Connection",
            "Encrypted ${ctx.transportMedium} session established with ${peerObj.displayName} (total active peers=${peerSessions.size})",
        )
    }

    private fun publishConnectedPeers(preferredPeerId: String? = null) {
        val btEnabled = bluetoothManager.hardwareStatus.value.isEnabled
        val list = peerSessions.values
            .filter { s ->
                s.transport.isConnected &&
                    (s.peer.transportMedium != TransportMedium.BLUETOOTH || btEnabled)
            }
            .map { it.peer }
        _connectedPeers.value = list
        val currentPrimaryId = preferredPeerId ?: _connectedPeer.value?.deviceId
        _connectedPeer.value = list.firstOrNull { it.deviceId == currentPrimaryId } ?: list.firstOrNull()
        if (list.any { it.transportMedium.isWifiBased }) {
            wifiLanManager.acquireWifiPowerLocks(holdWakeLock = false)
        }
    }

    @androidx.annotation.VisibleForTesting
    internal fun setConnectedPeersForTest(peers: List<ConnectedPeer>) {
        _connectedPeers.value = peers
        _connectedPeer.value = peers.firstOrNull()
    }

    private fun syncOverallConnectionState(fallbackWhenEmpty: ConnectionState) {
        _connectionState.value = if (peerSessions.isNotEmpty()) {
            ConnectionState.CONNECTED
        } else {
            fallbackWhenEmpty
        }
    }

    fun disconnect(clearError: Boolean = true, peerDeviceId: String? = null) {
        val now = System.currentTimeMillis()
        if (peerDeviceId == null) {
            manualDisconnectRequested = true
            manualDisconnectAtMs = now
            outgoingRequestJob?.cancel()
            qrPairingJob?.cancel()
            gattFriendClient.close()
            _outgoingRequestTarget.value = null
            _outgoingRequestTargetShortId.value = null
            peerReconnectJobs.values.forEach { it.cancel() }
            peerReconnectJobs.clear()
        } else {
            manualDisconnectedPeersUntil[peerDeviceId] = now + 60_000L
            peerReconnectJobs.remove(peerDeviceId)?.cancel()
        }
        syncConnectingPeerIds()
        if (clearError) _errorMessage.value = null

        scope.launch {
            if (peerDeviceId != null) {
                advertisedFastShareTargets.remove(peerDeviceId)
                val target = peerSessions.remove(peerDeviceId)
                if (target != null) {
                    target.manualClosed = true
                    sendDisconnectReasonOnSession(target, "USER_DISCONNECT")
                    closeSessionResources(target)
                }
            } else {
                advertisedFastShareTargets.clear()
                val all = peerSessions.values.toList()
                peerSessions.clear()
                all.forEach { session ->
                    session.manualClosed = true
                    sendDisconnectReasonOnSession(session, "USER_DISCONNECT")
                    closeSessionResources(session)
                }
                pendingHandshakes.keys.toList().forEach { t ->
                    cleanupPendingHandshake(t)
                }
            }
            publishConnectedPeers()
            syncOverallConnectionState(ConnectionState.DISCONNECTED)
        }
    }

    suspend fun sendEncryptedPacket(type: PacketType, payload: ByteArray): Boolean {
        val targetId = _connectedPeer.value?.deviceId ?: peerSessions.keys.firstOrNull() ?: return false
        return sendEncryptedPacketToPeer(targetId, type, payload)
    }

    suspend fun sendEncryptedPacketToPeer(peerDeviceId: String, type: PacketType, payload: ByteArray): Boolean {
        val session = peerSessions[peerDeviceId] ?: return false
        val profile = identityManager.currentProfile()
        return session.transport.sendControlOrMessage(
            buildPacket(
                type = type,
                senderId = profile.deviceId,
                receiverId = peerDeviceId,
                sequenceNumber = session.controlSeq.getAndIncrement(),
                payload = payload,
            ),
        )
    }

    suspend fun broadcastEncryptedPacket(
        type: PacketType,
        payload: ByteArray,
        excludePeerId: String? = null,
    ): Boolean {
        val targets = peerSessions.values.filter { it.peer.deviceId != excludePeerId }
        if (targets.isEmpty()) return false
        val profile = identityManager.currentProfile()
        var anySent = false
        for (session in targets) {
            val sent = session.transport.sendControlOrMessage(
                buildPacket(
                    type = type,
                    senderId = profile.deviceId,
                    receiverId = session.peer.deviceId,
                    sequenceNumber = session.controlSeq.getAndIncrement(),
                    payload = payload,
                ),
            )
            if (sent) anySent = true
        }
        return anySent
    }

    fun startHotspotBoost() = wifiLanManager.startLocalOnlyHotspot()

    fun stopHotspotBoost() = wifiLanManager.stopLocalOnlyHotspot()

    fun getPeerFastShareTarget(peerDeviceId: String): Pair<String, Int>? {
        val advertised = advertisedFastShareTargets[peerDeviceId]
        if (advertised != null && advertised.first.isNotBlank() && advertised.second in 1..65535) {
            return advertised
        }
        val sessionIp = peerSessions[peerDeviceId]?.peer?.remoteIpAddress
        if (!sessionIp.isNullOrBlank()) {
            return sessionIp to Constants.FAST_SHARE_TCP_PORT
        }
        val lanIp = wifiLanManager.findPeer(peerDeviceId)?.hostAddress
        if (!lanIp.isNullOrBlank()) {
            return lanIp to Constants.FAST_SHARE_TCP_PORT
        }
        return null
    }

    suspend fun recoverFastShareTarget(peerDeviceId: String, waitMs: Long = 3_200L): Pair<String, Int>? {
        getPeerFastShareTarget(peerDeviceId)?.let { return it }
        wifiLanManager.pulseDiscovery()
        wifiDirectState.value.groupOwnerAddress?.takeIf { it.isNotBlank() }?.let { goIp ->
            runCatching { wifiLanManager.sendDirectBeaconNow(goIp) }
        }
        val deadline = System.currentTimeMillis() + waitMs.coerceAtLeast(300L)
        while (System.currentTimeMillis() < deadline) {
            getPeerFastShareTarget(peerDeviceId)?.let { return it }
            delay(300L)
        }
        return getPeerFastShareTarget(peerDeviceId)
    }

    fun acquireTransferPowerLocks() {
        wifiLanManager.acquireWifiPowerLocks(holdWakeLock = true)
    }

    fun releaseTransferPowerLocks() {
        wifiLanManager.releaseTransferWakeLock()
    }

    fun encryptForPeerFastShare(
        peerDeviceId: String,
        aad: ByteArray,
        plain: ByteArray,
        length: Int = plain.size,
    ): ByteArray? = peerSessions[peerDeviceId]?.security?.encryptFastShare(plain, length, aad)

    fun decryptFromPeerFastShare(
        peerDeviceId: String,
        aad: ByteArray,
        ivAndCiphertext: ByteArray,
    ): ByteArray? = peerSessions[peerDeviceId]?.security?.decryptFastShare(ivAndCiphertext, aad)

    private fun handleFastShareEndpointPacket(packet: Packet) {
        if (packet.senderId.isBlank()) return
        val raw = runCatching { String(packet.payload, Charsets.UTF_8) }.getOrNull() ?: return
        val parts = raw.split('|')
        val ip = parts.getOrNull(0)?.trim().orEmpty()
        val port = parts.getOrNull(1)?.toIntOrNull() ?: Constants.FAST_SHARE_TCP_PORT
        if (ip.isNotBlank() && port in 1..65535) {
            advertisedFastShareTargets[packet.senderId] = ip to port
            Logger.i("Connection", "FastShare endpoint updated for ${packet.senderId}: $ip:$port")
        }
    }

    private suspend fun sendFastShareEndpointToPeer(peerDeviceId: String, localIp: String) {
        val payload = "$localIp|${Constants.FAST_SHARE_TCP_PORT}".toByteArray(Charsets.UTF_8)
        sendEncryptedPacketToPeer(peerDeviceId, PacketType.FAST_SHARE_ENDPOINT, payload)
    }

    private suspend fun broadcastFastShareEndpoint(localIp: String) {
        val payload = "$localIp|${Constants.FAST_SHARE_TCP_PORT}".toByteArray(Charsets.UTF_8)
        broadcastEncryptedPacket(PacketType.FAST_SHARE_ENDPOINT, payload)
    }

    fun sendAudioPacket(payload: ByteArray): Boolean {
        val targetId = _connectedPeer.value?.deviceId ?: peerSessions.keys.firstOrNull() ?: return false
        return sendAudioPacketToPeer(targetId, payload)
    }

    fun sendAudioPacketToPeer(peerDeviceId: String, payload: ByteArray): Boolean {
        val localId = resolveLocalIdSync() ?: return false
        val session = peerSessions[peerDeviceId]
        if (session != null) {
            return session.transport.enqueueAudio(
                buildPacket(
                    type = PacketType.AUDIO_PACKET,
                    senderId = localId,
                    receiverId = session.peer.deviceId,
                    sequenceNumber = session.audioSeq.getAndIncrement(),
                    payload = payload,
                ),
            )
        }
        val activeCallId = activeMeshCallPeerId[peerDeviceId]?.first
            ?: meshRoutes[peerDeviceId]?.let { "mesh_$peerDeviceId" }
            ?: return false
        val nextHopId = meshCallNextHop["$activeCallId|$peerDeviceId"]
            ?: meshRoutes[peerDeviceId]?.nextHopPeerId
            ?: return false
        val hopSession = peerSessions[nextHopId] ?: return false
        val wrapped = MessageWireCodec.encodeMeshMediaFrame(
            WireMeshMediaFrame(
                callId = activeCallId,
                originSenderId = localId,
                targetPeerId = peerDeviceId,
                ttl = Constants.MESH_DEFAULT_TTL + 1,
                hopCount = 1,
                frameBytes = payload,
            ),
        )
        return hopSession.transport.enqueueAudio(
            buildPacket(
                type = PacketType.MESH_CALL_AUDIO,
                senderId = localId,
                receiverId = nextHopId,
                sequenceNumber = hopSession.audioSeq.getAndIncrement(),
                payload = wrapped,
            ),
        )
    }

    fun sendVideoPacket(payload: ByteArray): Boolean {
        val targetId = _connectedPeer.value?.deviceId ?: peerSessions.keys.firstOrNull() ?: return false
        return sendVideoPacketToPeer(targetId, payload)
    }

    fun sendVideoPacketToPeer(peerDeviceId: String, payload: ByteArray): Boolean {
        val localId = resolveLocalIdSync() ?: return false
        val session = peerSessions[peerDeviceId]
        if (session != null) {
            return session.transport.enqueueVideo(
                buildPacket(
                    type = PacketType.VIDEO_FRAME,
                    senderId = localId,
                    receiverId = session.peer.deviceId,
                    sequenceNumber = session.videoSeq.getAndIncrement(),
                    payload = payload,
                ),
            )
        }
        val activeCallId = activeMeshCallPeerId[peerDeviceId]?.first ?: return false
        val nextHopId = meshCallNextHop["$activeCallId|$peerDeviceId"]
            ?: meshRoutes[peerDeviceId]?.nextHopPeerId
            ?: return false
        val hopSession = peerSessions[nextHopId] ?: return false
        val wrapped = MessageWireCodec.encodeMeshMediaFrame(
            WireMeshMediaFrame(
                callId = activeCallId,
                originSenderId = localId,
                targetPeerId = peerDeviceId,
                ttl = Constants.MESH_DEFAULT_TTL + 1,
                hopCount = 1,
                frameBytes = payload,
            ),
        )
        return hopSession.transport.enqueueVideo(
            buildPacket(
                type = PacketType.MESH_CALL_VIDEO,
                senderId = localId,
                receiverId = nextHopId,
                sequenceNumber = hopSession.videoSeq.getAndIncrement(),
                payload = wrapped,
            ),
        )
    }

    fun registerActiveMeshCallPeer(remotePeerId: String, callId: String) {
        val localId = resolveLocalIdSync() ?: ""
        activeMeshCallPeerId[remotePeerId] = callId to localId
    }

    fun clearActiveMeshCallPeer(remotePeerId: String) {
        activeMeshCallPeerId.remove(remotePeerId)
    }

    fun isPeerReachableDirectOrMesh(peerId: String): Boolean =
        peerSessions.containsKey(peerId) || meshRoutes.containsKey(peerId)

    fun getMeshRoute(peerId: String): MeshPeerRoute? = meshRoutes[peerId]

    fun meshHopCountForPeer(peerId: String): Int = when {
        peerSessions.containsKey(peerId) -> 1
        else -> meshRoutes[peerId]?.hopCount ?: 0
    }

    fun meshHopCountForCall(callId: String, peerId: String): Int = when {
        peerSessions.containsKey(peerId) -> 1
        else -> meshCallHopCounts[callId] ?: meshRoutes[peerId]?.hopCount ?: 2
    }

    suspend fun getPeerIdentityPubB64(peerId: String): String? {
        peerIdentityPublicKeys[peerId]?.takeIf { it.isNotBlank() }?.let { return it }
        meshRoutes[peerId]?.identityPubB64?.takeIf { it.isNotBlank() }?.let { return it }
        val saved = runCatching { deviceRepository.getDevice(peerId)?.onlinePublicKeyB64 }.getOrNull()
        if (!saved.isNullOrBlank()) {
            peerIdentityPublicKeys[peerId] = saved
            return saved
        }
        return null
    }

    fun cachePeerIdentityPubB64(peerId: String, pubB64: String) {
        if (peerId.isNotBlank() && pubB64.isNotBlank()) {
            peerIdentityPublicKeys[peerId] = pubB64
        }
    }

    suspend fun sendMeshCallSignal(signal: WireMeshCallSignal): Boolean {
        val payload = MessageWireCodec.encodeMeshCallSignal(signal)
        val targetedNextHop = meshCallNextHop["${signal.callId}|${signal.targetPeerId}"]
            ?: meshRoutes[signal.targetPeerId]?.nextHopPeerId
        if (targetedNextHop != null && peerSessions.containsKey(targetedNextHop)) {
            return sendEncryptedPacketToPeer(targetedNextHop, PacketType.MESH_CALL_SIGNAL, payload)
        }
        return broadcastEncryptedPacket(PacketType.MESH_CALL_SIGNAL, payload)
    }

    private fun publishMeshRoutes() {
        _meshReachablePeers.value = HashMap(meshRoutes)
    }

    private suspend fun sendMeshDirectoryToAllPeers() {
        val profile = identityManager.currentProfile()
        val localId = profile.deviceId.ifBlank { return }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val localPubB64 = securityManager.getIdentityPublicKeyBase64()

        val entries = buildList {
            add(MeshDirectoryEntry(localId, localName, localPubB64, hopCount = 0))
            peerSessions.values.forEach { session ->
                val pk = peerIdentityPublicKeys[session.peer.deviceId].orEmpty()
                add(MeshDirectoryEntry(session.peer.deviceId, session.peer.displayName, pk, hopCount = 1))
            }
            meshRoutes.values.filter { it.hopCount <= 4 }.forEach { route ->
                add(MeshDirectoryEntry(route.targetDeviceId, route.displayName, route.identityPubB64, hopCount = route.hopCount))
            }
        }
        val payload = MessageWireCodec.encodeMeshDirectory(entries)
        broadcastEncryptedPacket(PacketType.MESH_DIRECTORY, payload)
    }

    private fun handleMeshDirectoryPacket(fromPeerId: String, payload: ByteArray) {
        val localId = lastKnownLocalId ?: ""
        val entries = MessageWireCodec.decodeMeshDirectory(payload)
        val now = System.currentTimeMillis()
        var changed = false

        val advertisedIds = mutableSetOf<String>()
        for (entry in entries) {
            if (entry.deviceId.isBlank() || entry.deviceId == localId) continue
            if (entry.identityPubB64.isNotBlank()) {
                peerIdentityPublicKeys[entry.deviceId] = entry.identityPubB64
            }
            if (peerSessions.containsKey(entry.deviceId)) continue

            val newHops = (entry.hopCount + 1).coerceAtLeast(2)
            if (newHops > 5) continue
            advertisedIds.add(entry.deviceId)

            val existing = meshRoutes[entry.deviceId]
            if (existing == null || existing.nextHopPeerId == fromPeerId || newHops < existing.hopCount || now - existing.updatedAtMs > 18_000L) {
                meshRoutes[entry.deviceId] = MeshPeerRoute(
                    targetDeviceId = entry.deviceId,
                    displayName = entry.displayName,
                    identityPubB64 = entry.identityPubB64,
                    nextHopPeerId = fromPeerId,
                    hopCount = newHops,
                    updatedAtMs = now,
                )
                changed = true
            }
        }
        val removedStale = meshRoutes.entries.removeIf { (id, route) ->
            route.nextHopPeerId == fromPeerId && id !in advertisedIds
        }
        if (changed || removedStale) {
            publishMeshRoutes()
        }
    }

    private suspend fun handleMeshCallSignalPacket(fromPeerId: String, packet: Packet) {
        if (!seenMeshCallPackets.add(packet.packetId)) return
        if (seenMeshCallPackets.size > 2000) seenMeshCallPackets.clear()

        val sig = MessageWireCodec.decodeMeshCallSignal(packet.payload) ?: return
        val localId = lastKnownLocalId ?: identityManager.ensureDeviceId()
        meshCallNextHop["${sig.callId}|${sig.originSenderId}"] = fromPeerId

        if (sig.targetPeerId == localId) {
            meshCallHopCounts[sig.callId] = sig.hopCount + 1
            if (sig.signalType == MessageWireCodec.CALL_SIGNAL_REQUEST || sig.signalType == MessageWireCodec.CALL_SIGNAL_ACCEPT) {
                activeMeshCallPeerId[sig.originSenderId] = sig.callId to localId
            } else if (sig.signalType == MessageWireCodec.CALL_SIGNAL_END || sig.signalType == MessageWireCodec.CALL_SIGNAL_REJECT) {
                activeMeshCallPeerId.remove(sig.originSenderId)
            }
            val syntheticType = when (sig.signalType) {
                MessageWireCodec.CALL_SIGNAL_REQUEST -> PacketType.CALL_REQUEST
                MessageWireCodec.CALL_SIGNAL_ACCEPT -> PacketType.CALL_ACCEPT
                MessageWireCodec.CALL_SIGNAL_REJECT -> PacketType.CALL_REJECT
                else -> PacketType.CALL_END
            }
            val syntheticPayload = when (sig.signalType) {
                MessageWireCodec.CALL_SIGNAL_REQUEST -> "${sig.callId}|${if (sig.isVideo) "VIDEO" else "AUDIO"}|${sig.originSenderName}|${sig.hopCount + 1}"
                MessageWireCodec.CALL_SIGNAL_REJECT -> if (sig.reason.isNotBlank()) "${sig.callId}|${sig.reason}" else sig.callId
                else -> sig.callId
            }.toByteArray(Charsets.UTF_8)

            _inboundControlAndMessagePackets.emit(
                Packet(
                    version = Constants.PROTOCOL_VERSION,
                    type = syntheticType,
                    packetId = packet.packetId,
                    senderId = sig.originSenderId,
                    receiverId = localId,
                    sequenceNumber = packet.sequenceNumber,
                    encrypted = false,
                    payload = syntheticPayload,
                ),
            )
            return
        }

        if (sig.ttl <= 1) return
        val forwarded = sig.copy(ttl = sig.ttl - 1, hopCount = sig.hopCount + 1)
        val encoded = MessageWireCodec.encodeMeshCallSignal(forwarded)
        val directNext = meshCallNextHop["${sig.callId}|${sig.targetPeerId}"]
            ?: meshRoutes[sig.targetPeerId]?.nextHopPeerId
        if (directNext != null && directNext != fromPeerId && peerSessions.containsKey(directNext)) {
            sendEncryptedPacketToPeer(directNext, PacketType.MESH_CALL_SIGNAL, encoded)
        } else {
            broadcastEncryptedPacket(PacketType.MESH_CALL_SIGNAL, encoded, excludePeerId = fromPeerId)
        }
    }

    private suspend fun handleMeshCallMediaPacket(fromPeerId: String, packet: Packet, isVideo: Boolean) {
        val frame = MessageWireCodec.decodeMeshMediaFrame(packet.payload) ?: return
        val localId = lastKnownLocalId ?: return
        meshCallNextHop["${frame.callId}|${frame.originSenderId}"] = fromPeerId

        if (frame.targetPeerId == localId) {
            val innerPacket = Packet(
                version = Constants.PROTOCOL_VERSION,
                type = if (isVideo) PacketType.VIDEO_FRAME else PacketType.AUDIO_PACKET,
                packetId = packet.packetId,
                senderId = frame.originSenderId,
                receiverId = localId,
                sequenceNumber = packet.sequenceNumber,
                encrypted = false,
                payload = frame.frameBytes,
            )
            if (isVideo) {
                _inboundVideoPackets.emit(innerPacket)
            } else {
                _inboundAudioPackets.emit(innerPacket)
            }
            return
        }

        if (frame.ttl <= 1) return
        val nextHopId = meshCallNextHop["${frame.callId}|${frame.targetPeerId}"]
            ?: meshRoutes[frame.targetPeerId]?.nextHopPeerId
            ?: return
        if (nextHopId == fromPeerId) return
        val hopSession = peerSessions[nextHopId] ?: return
        val forwardedBytes = MessageWireCodec.encodeMeshMediaFrame(
            frame.copy(ttl = frame.ttl - 1, hopCount = frame.hopCount + 1),
        )
        if (isVideo) {
            hopSession.transport.enqueueVideo(
                buildPacket(
                    type = PacketType.MESH_CALL_VIDEO,
                    senderId = localId,
                    receiverId = nextHopId,
                    sequenceNumber = hopSession.videoSeq.getAndIncrement(),
                    payload = forwardedBytes,
                ),
            )
        } else {
            hopSession.transport.enqueueAudio(
                buildPacket(
                    type = PacketType.MESH_CALL_AUDIO,
                    senderId = localId,
                    receiverId = nextHopId,
                    sequenceNumber = hopSession.audioSeq.getAndIncrement(),
                    payload = forwardedBytes,
                ),
            )
        }
    }

    fun sendWalkieAudioPacket(peerDeviceId: String, payload: ByteArray): Boolean {
        val localId = resolveLocalIdSync() ?: "local"
        val directSession = peerSessions[peerDeviceId]
        val session = directSession
            ?: meshRoutes[peerDeviceId]?.nextHopPeerId?.let { peerSessions[it] }
            ?: run {
                Logger.w("Connection", "No active session/route for Walkie target=$peerDeviceId")
                return false
            }
        return session.transport.enqueueAudio(
            buildPacket(
                type = PacketType.WALKIE_TALKIE_AUDIO,
                senderId = localId,
                receiverId = session.peer.deviceId,
                sequenceNumber = session.audioSeq.getAndIncrement(),
                payload = payload,
            ),
        )
    }

    fun broadcastWalkieAudioPacket(payload: ByteArray, excludePeerId: String? = null): Boolean {
        val localId = resolveLocalIdSync() ?: "local"
        var any = false
        for (session in peerSessions.values) {
            if (session.peer.deviceId == excludePeerId) continue
            if (session.transport.enqueueAudio(
                    buildPacket(
                        type = PacketType.WALKIE_TALKIE_AUDIO,
                        senderId = localId,
                        receiverId = session.peer.deviceId,
                        sequenceNumber = session.audioSeq.getAndIncrement(),
                        payload = payload,
                    ),
                )
            ) {
                any = true
            }
        }
        return any
    }

    fun currentMeasuredBitrateBps(): Int {
        val targetId = _connectedPeer.value?.deviceId ?: peerSessions.keys.firstOrNull() ?: return Constants.OPUS_DEFAULT_BITRATE_BPS
        return measuredBitrateBpsForPeer(targetId)
    }

    fun measuredBitrateBpsForPeer(peerDeviceId: String): Int {
        return peerSessions[peerDeviceId]?.transport?.measuredBitrateBps ?: Constants.OPUS_DEFAULT_BITRATE_BPS
    }

    private fun startHeartbeatLoopForSession(session: PeerSession) {
        session.heartbeatJob?.cancel()
        session.heartbeatJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && peerSessions[session.peer.deviceId] === session) {
                    delay(Constants.HEARTBEAT_INTERVAL_MS)
                    val now = System.currentTimeMillis()
                    val latestInbound = maxOf(session.lastInboundTimestampMs, session.transport.lastInboundActivityMs)
                    val localId = resolveLocalIdSync() ?: identityManager.ensureDeviceId()

                    if (now - latestInbound > Constants.HEARTBEAT_TIMEOUT_MS) {
                        // Active Doze / idle recovery probe before tearing down the socket:
                        val probeSentAt = System.currentTimeMillis()
                        ConnectionDiagnostics.record(
                            event = DiagnosticEvent.HEARTBEAT_PROBE_SENT,
                            localDeviceId = localId,
                            remoteDeviceId = session.peer.deviceId,
                            transport = session.peer.transportMedium.name,
                            detail = "Idle ${now - latestInbound}ms > ${Constants.HEARTBEAT_TIMEOUT_MS}ms; probing before disconnect",
                        )
                        val probeBuf = ByteBuffer.allocate(9).put(0).putLong(probeSentAt).array()
                        session.transport.trySendControl(
                            buildPacket(
                                type = PacketType.HEARTBEAT,
                                senderId = localId,
                                receiverId = session.peer.deviceId,
                                sequenceNumber = session.controlSeq.getAndIncrement(),
                                payload = probeBuf,
                            ),
                        )

                        var recovered = false
                        val deadline = System.currentTimeMillis() + Constants.HEARTBEAT_PROBE_GRACE_MS
                        while (isActive && System.currentTimeMillis() < deadline && peerSessions[session.peer.deviceId] === session) {
                            delay(400L)
                            val updatedInbound = maxOf(session.lastInboundTimestampMs, session.transport.lastInboundActivityMs)
                            if (updatedInbound > latestInbound) {
                                recovered = true
                                break
                            }
                        }

                        if (recovered) {
                            ConnectionDiagnostics.record(
                                event = DiagnosticEvent.HEARTBEAT_PROBE_RECOVERED,
                                localDeviceId = localId,
                                remoteDeviceId = session.peer.deviceId,
                                transport = session.peer.transportMedium.name,
                                detail = "Peer responded to wake probe within ${Constants.HEARTBEAT_PROBE_GRACE_MS}ms grace window",
                            )
                            continue
                        }

                        Logger.w("Connection", "Heartbeat timeout exceeded for ${session.peer.displayName}")
                        ConnectionDiagnostics.record(
                            event = DiagnosticEvent.HEARTBEAT_TIMEOUT,
                            localDeviceId = localId,
                            remoteDeviceId = session.peer.deviceId,
                            transport = session.peer.transportMedium.name,
                            detail = "No response after probe + ${Constants.HEARTBEAT_PROBE_GRACE_MS}ms grace",
                            isWarning = true,
                        )
                        handleTransportClosed(session.transport, Exception("Heartbeat timeout"))
                        break
                    }

                    val bb = ByteBuffer.allocate(9).put(0).putLong(now)
                    session.transport.trySendControl(
                        buildPacket(
                            type = PacketType.HEARTBEAT,
                            senderId = localId,
                            receiverId = session.peer.deviceId,
                            sequenceNumber = session.controlSeq.getAndIncrement(),
                            payload = bb.array(),
                        ),
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("Connection", "Heartbeat loop failed for ${session.peer.displayName}", t)
            }
        }
    }

    private fun handleHeartbeatPacket(packet: Packet) {
        if (packet.payload.size < 9) return
        val session = peerSessions[packet.senderId] ?: return
        val bb = ByteBuffer.wrap(packet.payload)
        val isAck = bb.get().toInt() == 1
        val sentAt = bb.long
        if (!isAck) {
            val localId = resolveLocalIdSync() ?: return
            val reply = ByteBuffer.allocate(9).put(1).putLong(sentAt).array()
            session.transport.trySendControl(
                buildPacket(
                    type = PacketType.HEARTBEAT,
                    senderId = localId,
                    receiverId = packet.senderId,
                    sequenceNumber = session.controlSeq.getAndIncrement(),
                    payload = reply,
                ),
            )
        } else {
            val rtt = (System.currentTimeMillis() - sentAt).coerceAtLeast(1L)
            val quality = when {
                rtt < 45L -> ConnectionQuality.EXCELLENT
                rtt < 110L -> ConnectionQuality.GOOD
                rtt < 220L -> ConnectionQuality.FAIR
                else -> ConnectionQuality.POOR
            }
            session.peer = session.peer.copy(
                rttMs = rtt,
                quality = quality,
                measuredBitrateBps = session.transport.measuredBitrateBps,
            )
            publishConnectedPeers()
        }
    }

    private fun handleDisconnectPacket(transport: BluetoothTransport, packet: Packet) {
        val reason = String(packet.payload, Charsets.UTF_8)
        val session = peerSessions.entries.firstOrNull { it.value.transport === transport }
        val peerId = session?.key
        if (session != null) {
            session.value.manualClosed = true
            peerSessions.remove(session.key, session.value)
            closeSessionResources(session.value)
        } else {
            cleanupPendingHandshake(transport)
            _outgoingRequestTarget.value = null
            _outgoingRequestTargetShortId.value = null
        }

        if (reason == Constants.DUPLICATE_SESSION_REASON) {
            publishConnectedPeers()
            syncConnectingPeerIds()
            syncOverallConnectionState(ConnectionState.IDLE)
            return
        }

        val now = System.currentTimeMillis()
        if (!peerId.isNullOrBlank()) {
            manualDisconnectedPeersUntil[peerId] = when (reason) {
                "REJECTED", "BLOCKED" -> now + 60_000L
                else -> now + 20_000L
            }
        }

        if (peerSessions.isEmpty()) {
            _errorMessage.value = when (reason) {
                "REJECTED" -> "Connection request was declined by the remote device."
                "BLOCKED" -> "Connection was declined by the remote device."
                else -> "Remote device disconnected."
            }
        }
        publishConnectedPeers()
        syncConnectingPeerIds()
        syncOverallConnectionState(ConnectionState.DISCONNECTED)
    }

    private fun handleTransportClosed(transport: BluetoothTransport, cause: Throwable?) {
        val pending = pendingHandshakes.remove(transport)
        if (pending != null) {
            pending.transportObserverJob?.cancel()
            pending.audioObserverJob?.cancel()
            pending.videoObserverJob?.cancel()
            syncConnectingPeerIds()
            if (!pending.manualClosed && peerSessions.isEmpty() && _connectionState.value == ConnectionState.AUTHENTICATING) {
                _connectionState.value = ConnectionState.ERROR
                if (_errorMessage.value == null) _errorMessage.value = "Connection handshake interrupted."
            }
            return
        }

        val entry = peerSessions.entries.firstOrNull { it.value.transport === transport } ?: return
        // Only remove if this transport is STILL the active session for this peer (avoid removing an upgraded session)
        val activeForPeer = peerSessions[entry.key]
        if (activeForPeer != null && activeForPeer.transport !== transport) {
            return
        }
        peerSessions.remove(entry.key)
        meshRoutes.entries.removeIf { it.value.nextHopPeerId == entry.key }
        publishMeshRoutes()
        val session = entry.value
        closeSessionResources(session)
        publishConnectedPeers()
        if (peerSessions.isNotEmpty()) {
            scope.launch { sendMeshDirectoryToAllPeers() }
        }

        if (!session.manualClosed && session.peer.transportMedium.isWifiBased) {
            ConnectionDiagnostics.record(
                event = DiagnosticEvent.TCP_DISCONNECTED,
                localDeviceId = resolveLocalIdSync().orEmpty(),
                remoteDeviceId = session.peer.deviceId,
                transport = session.peer.transportMedium.name,
                detail = cause?.message ?: "Transport closed",
            )
        }

        if (session.manualClosed || isPeerManuallyPaused(entry.key)) {
            syncConnectingPeerIds()
            syncOverallConnectionState(ConnectionState.DISCONNECTED)
            return
        }

        val targetBt = (session.bluetoothDevice ?: lastTargetBluetoothDevice)
            ?.takeIf { bluetoothManager.hardwareStatus.value.isEnabled }
        val hasWifiTarget = wifiLanManager.findPeer(session.peer.deviceId) != null ||
            !session.peer.remoteIpAddress.isNullOrBlank() ||
            (wifiDirectState.value.isP2pEnabled && wifiDirectState.value.hasHealthyGroup)
        updatePeerLifecycle(
            entry.key,
            if (session.peer.transportMedium == TransportMedium.BLUETOOTH && !bluetoothManager.hardwareStatus.value.isEnabled) {
                TransportLifecycleState.RADIO_DISABLED
            } else {
                TransportLifecycleState.DISCONNECTED
            },
        )
        if (hasWifiTarget || targetBt != null) {
            if (peerSessions.isEmpty()) {
                _connectionState.value = ConnectionState.RECONNECTING
                _errorMessage.value = when (session.peer.transportMedium) {
                    TransportMedium.WIFI_HOTSPOT -> "Wi-Fi Hotspot link lost. Reconnecting..."
                    TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct link lost. Reconnecting..."
                    TransportMedium.BLUETOOTH -> "Bluetooth connection lost. Attempting to reconnect..."
                }
            }
            attemptAutoReconnect(
                peerId = session.peer.deviceId,
                target = targetBt,
                fallbackName = session.peer.displayName,
                lastRemoteIp = session.peer.remoteIpAddress,
                lastMedium = session.peer.transportMedium,
            )
        } else {
            syncConnectingPeerIds()
            syncOverallConnectionState(ConnectionState.DISCONNECTED)
            if (cause != null && peerSessions.isEmpty() && _errorMessage.value == null) {
                _errorMessage.value = "Connection interrupted."
            }
        }
    }

    private fun attemptAutoReconnect(
        peerId: String,
        target: BluetoothDevice?,
        fallbackName: String,
        lastRemoteIp: String?,
        lastMedium: TransportMedium,
    ) {
        if (peerReconnectJobs[peerId]?.isActive == true) return
        ConnectionDiagnostics.record(
            event = DiagnosticEvent.RECONNECT_STARTED,
            localDeviceId = resolveLocalIdSync().orEmpty(),
            remoteDeviceId = peerId,
            transport = lastMedium.name,
            detail = "Starting prioritized auto-reconnect (Wi-Fi Direct -> Wi-Fi LAN -> Bluetooth)",
        )
        val job = scope.launch {
            try {
                var delayMs = Constants.RECONNECT_INITIAL_DELAY_MS
                for (attempt in 1..Constants.RECONNECT_MAX_ATTEMPTS) {
                    if (isPeerManuallyPaused(peerId)) break
                    delay(delayMs)
                    if (peerSessions.containsKey(peerId)) {
                        ConnectionDiagnostics.record(
                            event = DiagnosticEvent.RECONNECT_SUCCEEDED,
                            localDeviceId = resolveLocalIdSync().orEmpty(),
                            remoteDeviceId = peerId,
                            transport = peerSessions[peerId]?.peer?.transportMedium?.name.orEmpty(),
                            detail = "Peer session restored before retry #$attempt",
                        )
                        return@launch
                    }
                    if (peerSessions.isEmpty()) {
                        _connectionState.value = ConnectionState.RECONNECTING
                    }
                    // 1) Try Wi-Fi Direct group owner / P2P peer first if P2P is healthy & allowed
                    val p2pStateNow = wifiDirectState.value
                    val goIp = p2pStateNow.groupOwnerAddress
                    if (allowHotspotDirect && p2pStateNow.isP2pEnabled && !goIp.isNullOrBlank() && !p2pStateNow.isGroupOwner) {
                        try {
                            wifiLanManager.sendDirectBeaconNow(goIp)
                            val channel = wifiLanManager.connectToPeer(goIp, Constants.WIFI_LAN_TCP_PORT)
                            performInitiatorHandshake(channel, fallbackName)
                            ConnectionDiagnostics.record(
                                event = DiagnosticEvent.RECONNECT_SUCCEEDED,
                                localDeviceId = resolveLocalIdSync().orEmpty(),
                                remoteDeviceId = peerId,
                                transport = TransportMedium.WIFI_DIRECT.name,
                                detail = "Reconnected via Wi-Fi Direct GO ($goIp) on attempt $attempt",
                            )
                            return@launch
                        } catch (c: CancellationException) {
                            throw c
                        } catch (_: Exception) {
                        }
                    }

                    // 2) Try Wi-Fi Hotspot / LAN reconnect if spotted on LAN & allowed
                    val wifiPeer = if (allowWifiLan || allowHotspotDirect) wifiLanManager.findPeer(peerId) else null
                    if (wifiPeer != null && isWifiPeerAllowedByPrefs(wifiPeer.hostAddress, allowWifiLan, allowHotspotDirect)) {
                        try {
                            val channel = wifiLanManager.connectToPeer(wifiPeer.hostAddress, wifiPeer.tcpPort)
                            performInitiatorHandshake(channel, fallbackName)
                            ConnectionDiagnostics.record(
                                event = DiagnosticEvent.RECONNECT_SUCCEEDED,
                                localDeviceId = resolveLocalIdSync().orEmpty(),
                                remoteDeviceId = peerId,
                                transport = TransportMedium.WIFI_HOTSPOT.name,
                                detail = "Reconnected via Wi-Fi LAN beacon (${wifiPeer.hostAddress}) on attempt $attempt",
                            )
                            return@launch
                        } catch (c: CancellationException) {
                            throw c
                        } catch (_: Exception) {
                        }
                    }
                    // 3) Try cached Wi-Fi/P2P IP directly if UDP beacon hasn't refreshed yet
                    if (!lastRemoteIp.isNullOrBlank() && lastMedium.isWifiBased &&
                        isWifiPeerAllowedByPrefs(lastRemoteIp, allowWifiLan, allowHotspotDirect)
                    ) {
                        try {
                            val channel = wifiLanManager.connectToPeer(lastRemoteIp, Constants.WIFI_LAN_TCP_PORT)
                            performInitiatorHandshake(channel, fallbackName)
                            ConnectionDiagnostics.record(
                                event = DiagnosticEvent.RECONNECT_SUCCEEDED,
                                localDeviceId = resolveLocalIdSync().orEmpty(),
                                remoteDeviceId = peerId,
                                transport = lastMedium.name,
                                detail = "Reconnected via cached IP $lastRemoteIp on attempt $attempt",
                            )
                            return@launch
                        } catch (c: CancellationException) {
                            throw c
                        } catch (_: Exception) {
                        }
                    }
                    // On retry 2+, pulse P2P & Wi-Fi LAN discovery in case peer switched IP
                    if (attempt >= 2) {
                        if (allowHotspotDirect && permissionManager.hasHotspotPermissions() && wifiDirectState.value.isP2pEnabled &&
                            !wifiDirectState.value.isGroupAtCapacity && !localHotspotInfo.value.isActive
                        ) {
                            wifiDirectManager?.discoverPeers()
                        }
                        pulseScanForAutoReconnect()
                    }
                    delayMs = (delayMs * 2).coerceAtMost(8_000L)
                }
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.RECONNECT_FAILED,
                    localDeviceId = resolveLocalIdSync().orEmpty(),
                    remoteDeviceId = peerId,
                    transport = lastMedium.name,
                    detail = "Exhausted ${Constants.RECONNECT_MAX_ATTEMPTS} reconnect attempts",
                    isWarning = true,
                )
                syncOverallConnectionState(ConnectionState.DISCONNECTED)
                if (peerSessions.isEmpty()) {
                    _errorMessage.value = "Connection lost. Nearby scan will auto-reconnect when back in range."
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("Connection", "attemptAutoReconnect failed for $peerId", t)
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.RECONNECT_FAILED,
                    localDeviceId = resolveLocalIdSync().orEmpty(),
                    remoteDeviceId = peerId,
                    transport = lastMedium.name,
                    detail = t.message ?: "Reconnect error",
                    isWarning = true,
                )
                syncOverallConnectionState(ConnectionState.DISCONNECTED)
            } finally {
                peerReconnectJobs.remove(peerId)
                syncConnectingPeerIds()
            }
        }
        peerReconnectJobs[peerId] = job
        syncConnectingPeerIds()
    }

    private suspend fun sendDisconnectReasonOnSession(session: PeerSession, reason: String) {
        val localId = lastKnownLocalId ?: ""
        session.transport.trySendControl(
            buildPacket(
                type = PacketType.DISCONNECT,
                senderId = localId,
                receiverId = session.peer.deviceId,
                sequenceNumber = session.controlSeq.getAndIncrement(),
                payload = reason.toByteArray(Charsets.UTF_8),
            ),
        )
        delay(80L)
    }

    private suspend fun sendDisconnectReasonOnTransport(
        transport: BluetoothTransport,
        ctx: PendingHandshake,
        reason: String,
    ) {
        val localId = lastKnownLocalId ?: ""
        transport.trySendControl(
            buildPacket(
                type = PacketType.DISCONNECT,
                senderId = localId,
                receiverId = ctx.remoteDeviceId,
                sequenceNumber = ctx.controlSeq.getAndIncrement(),
                payload = reason.toByteArray(Charsets.UTF_8),
            ),
        )
        delay(80L)
    }

    private fun closeSessionResources(session: PeerSession) {
        session.heartbeatJob?.cancel()
        session.heartbeatJob = null
        session.transportObserverJob?.cancel()
        session.transportObserverJob = null
        session.audioObserverJob?.cancel()
        session.audioObserverJob = null
        session.videoObserverJob?.cancel()
        session.videoObserverJob = null
        session.transport.close(null)
        session.security.clearSession()
    }

    private fun cleanupPendingHandshake(transport: BluetoothTransport) {
        pendingHandshakes.remove(transport)?.let { ctx ->
            ctx.manualClosed = true
            ctx.transportObserverJob?.cancel()
            ctx.audioObserverJob?.cancel()
            ctx.videoObserverJob?.cancel()
            ctx.security.clearSession()
        }
        if (pendingDecisionTransport === transport) {
            pendingUserDecision?.cancel()
            pendingUserDecision = null
            pendingDecisionTransport = null
            _incomingRequest.value = null
            cancelFriendRequestNotification()
        }
        transport.close(null)
    }

    private fun failPendingHandshake(transport: BluetoothTransport, reason: String) {
        _outgoingRequestTarget.value = null
        _outgoingRequestTargetShortId.value = null
        _errorMessage.value = reason
        cleanupPendingHandshake(transport)
        syncOverallConnectionState(ConnectionState.ERROR)
    }

    fun clearError() {
        _errorMessage.value = null
        if (_connectionState.value == ConnectionState.ERROR) {
            syncOverallConnectionState(ConnectionState.IDLE)
        }
    }

    private fun postFriendRequestNotification(senderName: String) {
        if (!permissionManager.hasNotificationPermission()) return
        runCatching {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingOpen = PendingIntent.getActivity(
                context,
                99,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, Constants.CHANNEL_MESSAGES)
                .setSmallIcon(R.drawable.ic_notification_neartalk)
                .setContentTitle("Friend Request from $senderName")
                .setContentText("Open NEAR TALK to accept and start chatting or calling.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingOpen)
                .build()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(Constants.NOTIFICATION_ID_INCOMING_CALL + 1, notification)
        }
    }

    private fun cancelFriendRequestNotification() {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(Constants.NOTIFICATION_ID_INCOMING_CALL + 1)
        }
    }

    private fun buildPacket(
        type: PacketType,
        senderId: String,
        receiverId: String,
        sequenceNumber: Long,
        payload: ByteArray,
    ): Packet = Packet(
        version = Constants.PROTOCOL_VERSION,
        type = type,
        packetId = UUID.randomUUID(),
        senderId = senderId,
        receiverId = receiverId,
        sequenceNumber = sequenceNumber,
        encrypted = false,
        payload = payload,
    )

    private fun buildTranscript(
        label: String,
        nonceA: ByteArray,
        nonceB: ByteArray,
        ephA: ByteArray,
        ephB: ByteArray,
    ): ByteArray {
        val labelBytes = label.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(labelBytes.size + nonceA.size + nonceB.size + ephA.size + ephB.size)
            .put(labelBytes)
            .put(nonceA)
            .put(nonceB)
            .put(ephA)
            .put(ephB)
            .array()
    }

    private data class HandshakeData(
        val deviceId: String,
        val displayName: String,
        val nickname: String,
        val identityPub: ByteArray,
        val ephemeralPub: ByteArray,
        val nonce: ByteArray,
    )

    private data class AuthRequestData(
        val deviceId: String,
        val displayName: String,
        val nickname: String,
        val identityPub: ByteArray,
        val ephemeralPub: ByteArray,
        val nonce: ByteArray,
        val signature: ByteArray,
    )

    private fun encodeHandshakePayload(
        deviceId: String,
        displayName: String,
        nickname: String,
        identityPub: ByteArray,
        ephemeralPub: ByteArray,
        nonce: ByteArray,
    ): ByteArray {
        val idB = deviceId.toByteArray(Charsets.UTF_8)
        val nameB = displayName.toByteArray(Charsets.UTF_8)
        val nickB = nickname.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(24 + idB.size + nameB.size + nickB.size + identityPub.size + ephemeralPub.size + nonce.size)
            .putInt(idB.size).put(idB)
            .putInt(nameB.size).put(nameB)
            .putInt(nickB.size).put(nickB)
            .putInt(identityPub.size).put(identityPub)
            .putInt(ephemeralPub.size).put(ephemeralPub)
            .putInt(nonce.size).put(nonce)
            .array()
    }

    private fun decodeHandshakePayload(data: ByteArray): HandshakeData? = runCatching {
        val bb = ByteBuffer.wrap(data)
        fun readBytes(): ByteArray {
            val len = bb.int
            require(len in 0..4096)
            return ByteArray(len).also { bb.get(it) }
        }
        HandshakeData(
            deviceId = String(readBytes(), Charsets.UTF_8),
            displayName = String(readBytes(), Charsets.UTF_8),
            nickname = String(readBytes(), Charsets.UTF_8),
            identityPub = readBytes(),
            ephemeralPub = readBytes(),
            nonce = readBytes(),
        )
    }.getOrNull()

    private fun encodeAuthRequestPayload(
        deviceId: String,
        displayName: String,
        nickname: String,
        identityPub: ByteArray,
        ephemeralPub: ByteArray,
        nonce: ByteArray,
        signature: ByteArray,
    ): ByteArray {
        val base = encodeHandshakePayload(deviceId, displayName, nickname, identityPub, ephemeralPub, nonce)
        return ByteBuffer.allocate(base.size + 4 + signature.size)
            .put(base)
            .putInt(signature.size)
            .put(signature)
            .array()
    }

    private fun decodeAuthRequestPayload(data: ByteArray): AuthRequestData? = runCatching {
        val bb = ByteBuffer.wrap(data)
        fun readBytes(): ByteArray {
            val len = bb.int
            require(len in 0..4096)
            return ByteArray(len).also { bb.get(it) }
        }
        AuthRequestData(
            deviceId = String(readBytes(), Charsets.UTF_8),
            displayName = String(readBytes(), Charsets.UTF_8),
            nickname = String(readBytes(), Charsets.UTF_8),
            identityPub = readBytes(),
            ephemeralPub = readBytes(),
            nonce = readBytes(),
            signature = readBytes(),
        )
    }.getOrNull()

    companion object {
        /**
         * Transport priority ranking:
         * (1) WIFI_DIRECT = 3 > (2) WIFI_HOTSPOT = 2 > (3) BLUETOOTH = 1
         */
        @JvmStatic
        fun transportPriorityRank(medium: TransportMedium): Int = when (medium) {
            TransportMedium.WIFI_DIRECT -> 3
            TransportMedium.WIFI_HOTSPOT -> 2
            TransportMedium.BLUETOOTH -> 1
        }

        /**
         * Evaluates whether a heartbeat idle duration requires probing vs disconnecting.
         * Returns Pair(shouldProbeBeforeDisconnect, isHardTimeout).
         */
        @JvmStatic
        fun evaluateHeartbeatWindow(
            elapsedSinceInboundMs: Long,
            probeAckReceived: Boolean,
            timeoutMs: Long = Constants.HEARTBEAT_TIMEOUT_MS,
        ): Pair<Boolean, Boolean> {
            if (elapsedSinceInboundMs <= timeoutMs) return false to false
            return true to !probeAckReceived
        }

        /**
         * Deterministic duplicate-connection glare resolver agreed independently by both phones:
         * 1. Higher-priority transport (Wi-Fi Direct > Local Wi-Fi / Hotspot > Bluetooth) always upgrades lower-priority transport.
         * 2. Bluetooth NEVER downgrades an existing healthy Wi-Fi Direct or Local Wi-Fi session, regardless of idle age.
         * 3. When both peers connect concurrently on the same transport tier while the existing link
         *    is fresh (< 15s), the connection initiated by the lexicographically smaller deviceId wins;
         *    same-tier >= 15s replaces cleanly for recovery.
         */
        @JvmStatic
        fun shouldIncomingReplaceExisting(
            localId: String,
            remoteId: String,
            existingIsWifi: Boolean,
            incomingIsWifi: Boolean,
            existingIsInitiator: Boolean,
            incomingIsInitiator: Boolean,
            existingAgeMs: Long,
            existingMedium: TransportMedium? = null,
            incomingMedium: TransportMedium? = null,
            existingHealthy: Boolean = true,
            hasActiveProtectedSession: Boolean = false,
        ): Boolean {
            if (hasActiveProtectedSession && existingHealthy) return false
            val existingRank = existingMedium?.let { transportPriorityRank(it) } ?: if (existingIsWifi) 2 else 1
            val incomingRank = incomingMedium?.let { transportPriorityRank(it) } ?: if (incomingIsWifi) 2 else 1

            if (incomingRank > existingRank) return true
            if (incomingRank < existingRank && existingHealthy) return false
            if (existingIsWifi && !incomingIsWifi && existingHealthy) return false
            if (existingAgeMs >= 15_000L) return true
            if (localId.isBlank() || remoteId.isBlank() || localId == remoteId) return false
            val localShouldBeInitiator = localId < remoteId
            return (incomingIsInitiator == localShouldBeInitiator) && (existingIsInitiator != localShouldBeInitiator)
        }
    }
}
