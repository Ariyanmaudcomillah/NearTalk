package com.example.wifi

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.example.bluetooth.BleAdvertiser
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.TcpSocketChannel
import com.example.bluetooth.TransportChannel
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.core.DeviceIdentityManager
import com.example.core.PermissionManager
import com.example.data.repository.DeviceRepository
import com.example.util.ConnectionDiagnostics
import com.example.util.Constants
import com.example.util.DiagnosticEvent
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Local Wi-Fi & Hotspot LAN transport and discovery manager.
 * Works 100% offline with ZERO mobile data / MB required:
 * - Enumerates active Wi-Fi & Hotspot AP network interfaces directly (works even when mobile data is OFF).
 * - Broadcasts & listens for signed NEAR TALK UDP discovery beacons across subnet broadcast & gateway unicast.
 * - Accepts incoming high-speed TCP connections and opens outbound TCP connections.
 * - Optionally manages Android LocalOnlyHotspot for 1-tap Wi-Fi room hosting.
 */
class WifiLanTransportManager(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val identityManager: DeviceIdentityManager,
    private val deviceRepository: DeviceRepository,
    private val localFingerprint: String,
    private val scope: CoroutineScope,
) {
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val nsdManager: NsdManager? = runCatching {
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }.getOrNull()

    private val _discoveredPeers = MutableStateFlow<List<WifiDiscoveredPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<WifiDiscoveredPeer>> = _discoveredPeers.asStateFlow()

    private val _localWifiIp = MutableStateFlow<String?>(null)
    val localWifiIp: StateFlow<String?> = _localWifiIp.asStateFlow()

    private val _localHotspotInfo = MutableStateFlow(LocalHotspotInfo())
    val localHotspotInfo: StateFlow<LocalHotspotInfo> = _localHotspotInfo.asStateFlow()

    private val _peerRttMs = MutableStateFlow<Map<String, Long>>(emptyMap())
    val peerRttMs: StateFlow<Map<String, Long>> = _peerRttMs.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val peerMap = ConcurrentHashMap<String, WifiDiscoveredPeer>()
    private val rttMap = ConcurrentHashMap<String, Long>()
    private val recentPeerIps = ConcurrentHashMap<String, Long>()
    private val lastBeaconReplyAt = ConcurrentHashMap<String, Long>()
    private val isRunning = AtomicBoolean(false)
    private val networkCallbackRegistered = AtomicBoolean(false)
    private val nsdResolveBusy = AtomicBoolean(false)
    private val nsdResolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val nsdQueuedNames = ConcurrentHashMap.newKeySet<String>()
    private val lastSubnetSweepAtMs = AtomicLong(0L)

    @Volatile
    private var nsdRegisteredServiceName: String? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile
    private var listeningTcpPort: Int = Constants.WIFI_LAN_TCP_PORT

    @Volatile
    private var allowSameWifiLanDiscovery: Boolean = true

    @Volatile
    private var allowHotspotDirectInterfaces: Boolean = true

    @Volatile
    private var boundHotspotNetwork: Network? = null

    private var hotspotSpecifierCallback: ConnectivityManager.NetworkCallback? = null

    private var serverSocket: ServerSocket? = null
    private var udpSocket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var partialWakeLock: PowerManager.WakeLock? = null
    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null

    private var tcpServerJob: Job? = null
    private var udpReceiverJob: Job? = null
    private var udpBeaconJob: Job? = null
    private var scanWindowJob: Job? = null
    private var nsdStartupJob: Job? = null

    fun getListeningTcpPort(): Int = listeningTcpPort

    fun configureTransportModes(allowSameWifiLan: Boolean, allowHotspotDirect: Boolean) {
        allowSameWifiLanDiscovery = allowSameWifiLan
        allowHotspotDirectInterfaces = allowHotspotDirect
        if (!allowHotspotDirect) {
            releaseHotspotSpecifier()
            stopLocalOnlyHotspot()
        }
        val filtered = peerMap.values.filter { isPeerAllowedByInterface(it.hostAddress) }.sortedByDescending { it.lastSeenAt }
        if (filtered.size != peerMap.size) {
            peerMap.entries.removeIf { !isPeerAllowedByInterface(it.value.hostAddress) }
            _discoveredPeers.value = filtered
        }
    }

    private fun isPeerAllowedByInterface(remoteHost: String): Boolean {
        if (allowSameWifiLanDiscovery && allowHotspotDirectInterfaces) return true
        val isHotspotOrP2pSubnet = remoteHost.startsWith("192.168.43.") ||
            remoteHost.startsWith("192.168.49.") ||
            remoteHost.startsWith("172.20.10.") ||
            _localHotspotInfo.value.isActive ||
            boundHotspotNetwork != null
        return if (isHotspotOrP2pSubnet) allowHotspotDirectInterfaces else allowSameWifiLanDiscovery
    }

    suspend fun connectViaHotspotSpecifier(
        ssid: String,
        passphrase: String,
        timeoutMs: Long = 24_000L,
    ): Pair<Network?, String?> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null to null
        val cm = connectivityManager ?: return null to null
        releaseHotspotSpecifier()

        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Pair<Network?, String?>> { cont ->
                val specifier = WifiNetworkSpecifier.Builder()
                    .setSsid(ssid)
                    .apply { if (passphrase.isNotBlank()) setWpa2Passphrase(passphrase) }
                    .build()
                val req = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(specifier)
                    .build()

                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        boundHotspotNetwork = network
                        val gw = detectHotspotGatewayIp(network)
                        if (cont.isActive) cont.resume(network to gw)
                    }

                    override fun onUnavailable() {
                        boundHotspotNetwork = null
                        if (cont.isActive) cont.resume(null to null)
                    }

                    override fun onLost(network: Network) {
                        if (boundHotspotNetwork == network) {
                            boundHotspotNetwork = null
                        }
                    }
                }
                hotspotSpecifierCallback = cb
                runCatching {
                    cm.requestNetwork(req, cb, Handler(Looper.getMainLooper()))
                }.onFailure { err ->
                    Logger.w("WifiLan", "WifiNetworkSpecifier requestNetwork failed", err)
                    hotspotSpecifierCallback = null
                    if (cont.isActive) cont.resume(null to null)
                }
                cont.invokeOnCancellation {
                    // Caller cancelled: clean up specifier callback safely
                    runCatching { cm.unregisterNetworkCallback(cb) }
                    if (hotspotSpecifierCallback === cb) hotspotSpecifierCallback = null
                }
            }
        }
        return result ?: run {
            releaseHotspotSpecifier()
            null to null
        }
    }

    fun releaseHotspotSpecifier() {
        val cb = hotspotSpecifierCallback ?: return
        hotspotSpecifierCallback = null
        boundHotspotNetwork = null
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    fun bindSocketToWifiIfNeeded(socket: Socket) {
        val net = boundHotspotNetwork ?: return
        val remoteIp = socket.inetAddress?.hostAddress.orEmpty()
        if (shouldBindToHotspotSpecifier(net, remoteIp)) {
            runCatching { net.bindSocket(socket) }
        }
    }

    private fun shouldBindToHotspotSpecifier(net: Network, targetHost: String): Boolean {
        if (targetHost.isBlank()) return false
        return runCatching {
            val lp = connectivityManager?.getLinkProperties(net) ?: return false
            val targetPrefix = targetHost.substringBeforeLast('.')
            val matchesLocalSubnet = lp.linkAddresses.any { linkAddr ->
                val addr = linkAddr.address as? Inet4Address ?: return@any false
                addr.hostAddress?.substringBeforeLast('.') == targetPrefix
            }
            matchesLocalSubnet || targetHost.startsWith("192.168.43.") || targetHost.startsWith("172.20.10.")
        }.getOrDefault(false)
    }

    fun detectHotspotGatewayIp(network: Network? = boundHotspotNetwork): String? {
        if (network != null) {
            runCatching {
                val lp = connectivityManager?.getLinkProperties(network)
                val gw = lp?.routes?.firstNotNullOfOrNull { route ->
                    (route.gateway as? Inet4Address)?.takeIf { !it.isAnyLocalAddress && !it.isLoopbackAddress }
                }
                if (gw != null) return gw.hostAddress
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val dhcp = lp?.dhcpServerAddress as? Inet4Address
                    if (dhcp != null && !dhcp.isAnyLocalAddress) return dhcp.hostAddress
                }
            }
        }
        @Suppress("DEPRECATION")
        return runCatching {
            val gwInt = wifiManager?.dhcpInfo?.gateway ?: 0
            if (gwInt != 0) intToInet4Address(gwInt)?.hostAddress else null
        }.getOrNull()
    }

    private val wifiNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onWifiTopologyChanged()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
            onWifiTopologyChanged()
        }

        override fun onLost(network: Network) {
            onWifiTopologyChanged()
        }
    }

    private fun onWifiTopologyChanged() {
        if (!isRunning.get()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                refreshLocalIp()
                udpSocket?.let { joinMulticastGroups(it) }
                if (nsdRegistrationListener == null || nsdDiscoveryListener == null) {
                    startNsdServiceAndDiscovery()
                }
                sendBeaconOnce(includeSubnetSweep = true)
                delay(550L)
                sendBeaconOnce(includeSubnetSweep = false)
            }
        }
    }

    /**
     * Called when a direct Wi-Fi Direct (p2p0) or LocalOnlyHotspot interface comes up.
     * Re-joins multicast on the newly created interface and sends targeted beacons immediately
     * because P2P interfaces frequently do not fire standard ConnectivityManager TRANSPORT_WIFI callbacks.
     */
    fun onDirectLinkInterfaceUp(hintIp: String? = null) {
        if (!isRunning.get()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                refreshLocalIp()
                udpSocket?.let { joinMulticastGroups(it) }
                if (nsdRegistrationListener == null || nsdDiscoveryListener == null) {
                    startNsdServiceAndDiscovery()
                }
                val extras = buildList {
                    hintIp?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
                    add("192.168.49.255")
                }
                sendBeaconOnce(extraTargets = extras, includeSubnetSweep = false)
            }
        }
    }

    fun start(onIncomingChannel: suspend (TransportChannel) -> Unit) {
        if (!isRunning.compareAndSet(false, true)) {
            refreshLocalIp()
            pulseDiscovery(includeSubnetSweep = false)
            return
        }
        Logger.i("WifiLan", "Starting local Wi-Fi/Hotspot LAN discovery & TCP server")

        runCatching {
            val lock = wifiManager?.createMulticastLock("neartalk_wifi_lan")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        }
        acquireWifiPowerLocks(holdWakeLock = false)

        registerWifiNetworkCallback()
        refreshLocalIp()

        tcpServerJob = scope.launch(Dispatchers.IO) {
            runTcpServer(onIncomingChannel)
        }
        udpReceiverJob = scope.launch(Dispatchers.IO) {
            runUdpReceiver()
        }
        udpBeaconJob = scope.launch(Dispatchers.IO) {
            runUdpBeaconLoop()
        }
        nsdStartupJob?.cancel()
        nsdStartupJob = scope.launch(Dispatchers.IO) {
            delay(350L)
            if (isRunning.get()) {
                startNsdServiceAndDiscovery()
            }
        }
    }

    @Suppress("DEPRECATION")
    fun acquireWifiPowerLocks(holdWakeLock: Boolean = true) {
        runCatching {
            if (wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager?.createWifiLock(mode, "NearTalk::WifiKeepAlive")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
        if (holdWakeLock) {
            runCatching {
                if (partialWakeLock == null) {
                    val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    partialWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NearTalk::WifiTransfer")?.apply {
                        setReferenceCounted(false)
                    }
                }
                if (partialWakeLock?.isHeld == false) {
                    partialWakeLock?.acquire(4L * 60L * 60L * 1000L) // Up to 4h transfer/keepalive safety window
                }
            }
        }
    }

    fun releaseTransferWakeLock() {
        runCatching {
            if (partialWakeLock?.isHeld == true) partialWakeLock?.release()
        }
        partialWakeLock = null
    }

    private fun registerWifiNetworkCallback() {
        val cm = connectivityManager ?: return
        if (!networkCallbackRegistered.compareAndSet(false, true)) return
        runCatching {
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            cm.registerNetworkCallback(req, wifiNetworkCallback)
        }.onFailure {
            networkCallbackRegistered.set(false)
            Logger.w("WifiLan", "Could not register Wi-Fi NetworkCallback", it)
        }
    }

    private fun unregisterWifiNetworkCallback() {
        if (!networkCallbackRegistered.compareAndSet(true, false)) return
        runCatching { connectivityManager?.unregisterNetworkCallback(wifiNetworkCallback) }
    }

    fun stop() {
        if (!isRunning.compareAndSet(true, false)) return
        unregisterWifiNetworkCallback()
        stopNsdServiceAndDiscovery()
        scanWindowJob?.cancel()
        scanWindowJob = null
        nsdStartupJob?.cancel()
        nsdStartupJob = null
        _isDiscovering.value = false
        tcpServerJob?.cancel()
        udpReceiverJob?.cancel()
        udpBeaconJob?.cancel()
        tcpServerJob = null
        udpReceiverJob = null
        udpBeaconJob = null
        runCatching { serverSocket?.close() }
        runCatching { udpSocket?.close() }
        serverSocket = null
        udpSocket = null
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
        releaseTransferWakeLock()
        releaseHotspotSpecifier()
        stopLocalOnlyHotspot()
        peerMap.clear()
        rttMap.clear()
        recentPeerIps.clear()
        lastBeaconReplyAt.clear()
        _discoveredPeers.value = emptyList()
        _peerRttMs.value = emptyMap()
        _localWifiIp.value = null
    }

    fun startActiveScanWindow(durationMs: Long = 18_000L) {
        refreshLocalIp()
        _isDiscovering.value = true
        scanWindowJob?.cancel()
        scanWindowJob = scope.launch(Dispatchers.IO) {
            try {
                pulseDiscovery(includeSubnetSweep = true)
                if (nsdRegistrationListener == null || nsdDiscoveryListener == null) {
                    startNsdServiceAndDiscovery()
                }
                delay(1_200L)
                if (isRunning.get()) {
                    sendBeaconOnce(includeSubnetSweep = false)
                }
                delay((durationMs - 1_200L).coerceAtLeast(1_000L))
            } finally {
                _isDiscovering.value = false
            }
        }
    }

    fun stopActiveScanWindow() {
        scanWindowJob?.cancel()
        scanWindowJob = null
        _isDiscovering.value = false
    }

    fun pulseDiscovery(includeSubnetSweep: Boolean = false) {
        refreshLocalIp()
        if (!isRunning.get()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (nsdRegistrationListener == null || nsdDiscoveryListener == null) {
                    startNsdServiceAndDiscovery()
                }
                sendBeaconOnce(includeSubnetSweep = includeSubnetSweep)
            }
        }
    }

    fun sendDirectBeaconTo(hostAddress: String) {
        val clean = hostAddress.trim()
        if (clean.isBlank()) return
        recentPeerIps[clean] = System.currentTimeMillis()
        if (!isRunning.get()) return
        scope.launch(Dispatchers.IO) {
            runCatching { sendBeaconOnce(extraTargets = listOf(clean)) }
        }
    }

    suspend fun sendDirectBeaconNow(hostAddress: String) {
        val clean = hostAddress.trim()
        if (clean.isBlank()) return
        recentPeerIps[clean] = System.currentTimeMillis()
        if (!isRunning.get()) return
        withContext(Dispatchers.IO) {
            runCatching { sendBeaconOnce(extraTargets = listOf(clean)) }
        }
    }

    fun findPeer(deviceId: String): WifiDiscoveredPeer? {
        val now = System.currentTimeMillis()
        val peer = peerMap[deviceId] ?: return null
        return if (now - peer.lastSeenAt <= Constants.WIFI_LAN_PEER_STALE_MS) peer else null
    }

    suspend fun connectToPeer(
        hostAddress: String,
        port: Int,
        timeoutMs: Int = Constants.WIFI_LAN_CONNECT_TIMEOUT_MS.toInt(),
    ): TransportChannel = withContext(Dispatchers.IO) {
        val candidateNet = boundHotspotNetwork?.takeIf { shouldBindToHotspotSpecifier(it, hostAddress) }
        val attemptConnect = { bindNet: Network? ->
            val socket = Socket()
            try {
                socket.tcpNoDelay = true
                socket.keepAlive = true
                if (bindNet != null) {
                    runCatching { bindNet.bindSocket(socket) }
                }
                socket.connect(InetSocketAddress(hostAddress, port), timeoutMs)
                val medium = transportMediumForSocket(socket)
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.TCP_CONNECTED,
                    remoteDeviceId = hostAddress,
                    transport = medium.name,
                    detail = "outbound port=$port",
                )
                TcpSocketChannel(socket, medium)
            } catch (e: java.net.SocketTimeoutException) {
                runCatching { socket.close() }
                throw e
            } catch (e: Exception) {
                runCatching { socket.close() }
                throw e
            }
        }
        try {
            attemptConnect(candidateNet)
        } catch (firstErr: Exception) {
            if (candidateNet != null) {
                // Retry unbound if the old hotspot specifier network is no longer valid for this target
                Logger.w("WifiLan", "Bound specifier TCP connect failed for $hostAddress:$port, retrying unbound")
                attemptConnect(null)
            } else {
                if (firstErr is java.net.SocketTimeoutException) {
                    ConnectionDiagnostics.record(
                        event = DiagnosticEvent.SOCKET_TIMEOUT,
                        remoteDeviceId = hostAddress,
                        transport = "WIFI",
                        detail = "connect timeout port=$port",
                        isWarning = true,
                    )
                }
                throw firstErr
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocalOnlyHotspot() {
        val mgr = wifiManager ?: run {
            _localHotspotInfo.value = LocalHotspotInfo(errorMessage = "Wi-Fi hardware unavailable on this device.")
            return
        }
        if (!permissionManager.hasHotspotPermissions()) {
            _localHotspotInfo.value = LocalHotspotInfo(
                errorMessage = "Grant Nearby Wi-Fi permission to start App Hotspot.",
            )
            return
        }
        if (_localHotspotInfo.value.isActive && hotspotReservation != null) {
            refreshLocalIp()
            pulseDiscovery()
            return
        }
        stopLocalOnlyHotspot()

        runCatching {
            mgr.startLocalOnlyHotspot(
                object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                        runCatching {
                            if (reservation == null) {
                                _localHotspotInfo.value = LocalHotspotInfo(
                                    errorMessage = "Could not start App Hotspot on this phone.",
                                )
                                return
                            }
                            hotspotReservation = reservation
                            val (ssid, pass) = extractCredentials(reservation)
                            val hostIp = refreshLocalIp().orEmpty()
                            _localHotspotInfo.value = LocalHotspotInfo(
                                isActive = true,
                                ssid = ssid,
                                passphrase = pass,
                                hostIpAddress = hostIp,
                                errorMessage = null,
                            )
                            scope.launch(Dispatchers.IO) {
                                delay(900L)
                                runCatching {
                                    val updatedIp = refreshLocalIp().orEmpty()
                                    _localHotspotInfo.value = _localHotspotInfo.value.copy(hostIpAddress = updatedIp)
                                    sendBeaconOnce()
                                }
                            }
                        }.onFailure { err ->
                            Logger.w("WifiLan", "LocalOnlyHotspot onStarted handler failed", err)
                            _localHotspotInfo.value = LocalHotspotInfo(
                                isActive = false,
                                errorMessage = "Could not initialize App Hotspot. Use Phone Personal Hotspot in Settings.",
                            )
                        }
                    }

                    override fun onStopped() {
                        runCatching {
                            hotspotReservation = null
                            _localHotspotInfo.value = LocalHotspotInfo(isActive = false)
                            refreshLocalIp()
                        }
                    }

                    override fun onFailed(reason: Int) {
                        runCatching {
                            hotspotReservation = null
                            val msg = when (reason) {
                                ERROR_INCOMPATIBLE_MODE ->
                                    "Phone Personal Hotspot is already ON — friends can connect to it directly!"
                                ERROR_TETHERING_DISALLOWED ->
                                    "App Hotspot is restricted by system policy. Turn on Phone Personal Hotspot from Settings."
                                else ->
                                    "Could not start App Hotspot (code $reason). You can also use Phone Personal Hotspot."
                            }
                            _localHotspotInfo.value = LocalHotspotInfo(isActive = false, errorMessage = msg)
                        }
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }.onFailure { err ->
            Logger.w("WifiLan", "startLocalOnlyHotspot threw exception", err)
            _localHotspotInfo.value = LocalHotspotInfo(
                isActive = false,
                errorMessage = "Could not start App Hotspot. Use Phone Personal Hotspot in Settings.",
            )
        }
    }

    fun stopLocalOnlyHotspot() {
        runCatching { hotspotReservation?.close() }
        hotspotReservation = null
        if (_localHotspotInfo.value.isActive || _localHotspotInfo.value.errorMessage != null) {
            _localHotspotInfo.value = LocalHotspotInfo(isActive = false)
        }
        refreshLocalIp()
    }

    fun clearHotspotError() {
        if (_localHotspotInfo.value.errorMessage != null) {
            _localHotspotInfo.value = _localHotspotInfo.value.copy(errorMessage = null)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCredentials(reservation: WifiManager.LocalOnlyHotspotReservation): Pair<String, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val softAp = reservation.softApConfiguration
            val ssid = softAp.ssid.orEmpty()
            val pass = softAp.passphrase.orEmpty()
            ssid to pass
        } else {
            val cfg = reservation.wifiConfiguration
            val ssid = cfg?.SSID?.trim('"').orEmpty()
            val pass = cfg?.preSharedKey?.trim('"').orEmpty()
            ssid to pass
        }
    }

    private suspend fun runTcpServer(onIncomingChannel: suspend (TransportChannel) -> Unit) {
        while (scope.isActive && isRunning.get()) {
            var server: ServerSocket? = null
            try {
                server = runCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(Constants.WIFI_LAN_TCP_PORT))
                    }
                }.getOrElse {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(0))
                    }
                }
                serverSocket = server
                listeningTcpPort = server.localPort
                Logger.i("WifiLan", "TCP LAN server listening on port $listeningTcpPort")

                while (scope.isActive && isRunning.get() && !server.isClosed) {
                    val client = server.accept()
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val channel = TcpSocketChannel(client, transportMediumForSocket(client))
                            ConnectionDiagnostics.record(
                                event = DiagnosticEvent.TCP_CONNECTED,
                                remoteDeviceId = channel.remoteIpAddress.orEmpty(),
                                transport = channel.transportMedium.name,
                                detail = "inbound port=$listeningTcpPort",
                            )
                            onIncomingChannel(channel)
                        }.onFailure { err ->
                            Logger.w("WifiLan", "Incoming TCP socket setup failed", err)
                            runCatching { client.close() }
                        }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                if (isRunning.get()) {
                    Logger.w("WifiLan", "TCP server restarted after error", e)
                }
            } finally {
                runCatching { server?.close() }
                if (serverSocket === server) {
                    serverSocket = null
                }
            }
            if (scope.isActive && isRunning.get()) {
                delay(1_500L)
            }
        }
    }

    private fun joinMulticastGroups(sock: MulticastSocket) {
        val group = runCatching { InetAddress.getByName(WIFI_LAN_MULTICAST_GROUP) }.getOrNull() ?: return
        val groupSock = InetSocketAddress(group, Constants.WIFI_LAN_DISCOVERY_PORT)
        runCatching {
            val all = NetworkInterface.getNetworkInterfaces() ?: return
            while (all.hasMoreElements()) {
                val nif = all.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val ifName = nif.name.lowercase()
                if (isExcludedInterfaceName(ifName)) continue
                val hasSiteLocalV4 = nif.interfaceAddresses.any {
                    val a = it.address as? Inet4Address
                    a != null && !a.isLoopbackAddress && a.isSiteLocalAddress
                }
                if (hasSiteLocalV4) {
                    runCatching { sock.joinGroup(groupSock, nif) }
                }
            }
        }
    }

    private suspend fun runUdpReceiver() {
        while (scope.isActive && isRunning.get()) {
            var sock: MulticastSocket? = null
            try {
                sock = MulticastSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 3_000
                    bind(InetSocketAddress(Constants.WIFI_LAN_DISCOVERY_PORT))
                }
                joinMulticastGroups(sock)
                udpSocket = sock
                val buf = ByteArray(1024)

                while (scope.isActive && isRunning.get() && !sock.isClosed) {
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(packet)
                        val senderIp = packet.address?.hostAddress?.substringBefore('%') ?: continue
                        val raw = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                        val localId = identityManager.cachedProfile.deviceId.ifBlank {
                            identityManager.currentProfile().deviceId
                        }
                        if (raw.startsWith("NT_PING|")) {
                            val pingParts = raw.split("|")
                            val remoteId = pingParts.getOrNull(1).orEmpty()
                            val sentNano = pingParts.getOrNull(2)?.toLongOrNull()
                            if (remoteId.isNotBlank() && remoteId != localId && sentNano != null && isPeerAllowedByInterface(senderIp)) {
                                val pong = "NT_PONG|$localId|$sentNano".toByteArray(Charsets.UTF_8)
                                runCatching {
                                    sock.send(DatagramPacket(pong, pong.size, packet.address, Constants.WIFI_LAN_DISCOVERY_PORT))
                                }
                            }
                            continue
                        }
                        if (raw.startsWith("NT_PONG|")) {
                            val pongParts = raw.split("|")
                            val remoteId = pongParts.getOrNull(1).orEmpty()
                            val sentElapsed = pongParts.getOrNull(2)?.toLongOrNull()
                            if (remoteId.isNotBlank() && remoteId != localId && sentElapsed != null) {
                                val rtt = (SystemClock.elapsedRealtime() - sentElapsed).coerceIn(1L, 5_000L)
                                rttMap[remoteId] = rtt
                                _peerRttMs.value = rttMap.toMap()
                            }
                            continue
                        }
                        val beacon = decodeBeacon(raw) ?: continue
                        if (beacon.deviceId == localId || beacon.deviceId.isBlank()) continue
                        if (!isPeerAllowedByInterface(senderIp)) continue

                        val blocked = runCatching { deviceRepository.isBlocked(beacon.deviceId) }.getOrDefault(false)
                        if (blocked) continue
                        val trusted = runCatching { deviceRepository.isTrusted(beacon.deviceId) }.getOrDefault(false)

                        val now = System.currentTimeMillis()
                        val isNewPeer = !peerMap.containsKey(beacon.deviceId)
                        recentPeerIps[senderIp] = now
                        if (recentPeerIps.size > 48) {
                            recentPeerIps.entries.removeIf { now - it.value > 180_000L }
                        }

                        peerMap[beacon.deviceId] = WifiDiscoveredPeer(
                            deviceId = beacon.deviceId,
                            shortId = beacon.shortId,
                            displayName = beacon.displayName,
                            fingerprint = beacon.fingerprint,
                            hostAddress = senderIp,
                            tcpPort = beacon.tcpPort,
                            lastSeenAt = now,
                            isTrusted = trusted,
                        )
                        publishPeers()

                        // Immediate unicast reply so sender discovers us in <50ms even if router filters broadcast
                        val lastReply = lastBeaconReplyAt[senderIp] ?: 0L
                        if (isNewPeer || now - lastReply >= 2_500L) {
                            lastBeaconReplyAt[senderIp] = now
                            scope.launch(Dispatchers.IO) {
                                sendDirectBeaconNow(senderIp)
                            }
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                        pruneStalePeers()
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                if (isRunning.get()) {
                    Logger.w("WifiLan", "UDP receiver restarting after error", e)
                }
            } finally {
                runCatching { sock?.close() }
                if (udpSocket === sock) {
                    udpSocket = null
                }
            }
            if (scope.isActive && isRunning.get()) {
                delay(1_500L)
            }
        }
    }

    private suspend fun runUdpBeaconLoop() {
        var tick = 0
        while (scope.isActive && isRunning.get()) {
            try {
                refreshLocalIp()
                val shouldSweep = peerMap.isEmpty() && (tick % 4 == 0)
                sendBeaconOnce(includeSubnetSweep = shouldSweep)
                pruneStalePeers()
                tick++
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("WifiLan", "UDP beacon loop iteration failed", t)
            }
            delay(Constants.WIFI_LAN_BEACON_INTERVAL_MS)
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun sendBeaconOnce(
        extraTargets: List<String> = emptyList(),
        includeSubnetSweep: Boolean = false,
    ) {
        val sock = udpSocket ?: return
        if (sock.isClosed) return
        val interfaces = getLocalWifiInterfaces().filter { iface ->
            val hostStr = iface.localAddress.hostAddress.orEmpty()
            val isDirectIface = iface.interfaceName.startsWith("p2p") ||
                iface.interfaceName.startsWith("ap") ||
                iface.interfaceName.startsWith("swlan") ||
                hostStr.startsWith("192.168.43.") ||
                hostStr.startsWith("192.168.49.")
            if (isDirectIface) allowHotspotDirectInterfaces else allowSameWifiLanDiscovery
        }
        if (interfaces.isEmpty() && extraTargets.isEmpty()) return

        val profile = identityManager.currentProfile()
        if (profile.deviceId.isBlank()) return
        val name = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val shortId = BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(profile.deviceId))
        val beaconBytes = encodeBeacon(
            deviceId = profile.deviceId,
            shortId = shortId,
            displayName = name,
            fingerprint = localFingerprint,
            tcpPort = listeningTcpPort,
        ).toByteArray(Charsets.UTF_8)

        val targets = linkedSetOf<InetAddress>()
        val localHosts = interfaces.mapNotNull { it.localAddress.hostAddress }.toSet()
        for (iface in interfaces) {
            iface.broadcastAddress?.let { targets += it }
            iface.gatewayFallback?.let { targets += it }
            val hostIp = iface.localAddress.hostAddress.orEmpty()
            if (iface.interfaceName.startsWith("p2p") || hostIp.startsWith("192.168.49.")) {
                runCatching { targets += InetAddress.getByName("192.168.49.255") }
                if (hostIp != "192.168.49.1") {
                    runCatching { targets += InetAddress.getByName("192.168.49.1") }
                }
            }
            if (iface.interfaceName.startsWith("ap") || iface.interfaceName.startsWith("swlan") || hostIp.startsWith("192.168.43.")) {
                runCatching { targets += InetAddress.getByName("192.168.43.255") }
                if (hostIp != "192.168.43.1") {
                    runCatching { targets += InetAddress.getByName("192.168.43.1") }
                }
            }
        }
        // Include OS-reported Wi-Fi gateway (supports non-.1 gateways on Pixel/iPhone/OEM hotspots & routers)
        runCatching {
            connectivityManager?.activeNetwork?.let { activeNet ->
                val caps = connectivityManager.getNetworkCapabilities(activeNet)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                    connectivityManager.getLinkProperties(activeNet)?.routes?.forEach { route ->
                        val gw = route.gateway as? Inet4Address
                        if (gw != null && !gw.isAnyLocalAddress && !gw.isLoopbackAddress && gw.hostAddress !in localHosts) {
                            targets += gw
                        }
                    }
                }
            }
        }
        runCatching {
            val gwInt = wifiManager?.dhcpInfo?.gateway ?: 0
            if (gwInt != 0) {
                intToInet4Address(gwInt)?.takeIf { it.hostAddress !in localHosts }?.let { targets += it }
            }
        }
        val now = System.currentTimeMillis()
        recentPeerIps.entries.removeIf { now - it.value > 180_000L }
        for (recentIp in recentPeerIps.keys) {
            if (recentIp !in localHosts) {
                runCatching { targets += InetAddress.getByName(recentIp) }
            }
        }
        for (extra in extraTargets) {
            if (extra !in localHosts) {
                runCatching { targets += InetAddress.getByName(extra) }
            }
        }
        runCatching { targets += InetAddress.getByName(WIFI_LAN_MULTICAST_GROUP) }
        runCatching { targets += InetAddress.getByName("255.255.255.255") }

        for (target in targets) {
            runCatching {
                val dp = DatagramPacket(beaconBytes, beaconBytes.size, target, Constants.WIFI_LAN_DISCOVERY_PORT)
                sock.send(dp)
            }
        }

        // Fast unicast /24 host sweep punches through Wi-Fi routers that filter UDP broadcast & multicast
        if (includeSubnetSweep && interfaces.isNotEmpty()) {
            val prevSweep = lastSubnetSweepAtMs.get()
            if (now - prevSweep >= 4_000L && lastSubnetSweepAtMs.compareAndSet(prevSweep, now)) {
                var sentCount = 0
                for (iface in interfaces) {
                    val raw = iface.localAddress.address
                    if (raw.size != 4) continue
                    val ownLastOctet = raw[3].toInt() and 0xFF
                    for (hostOctet in 1..254) {
                        if (!isRunning.get() || sock.isClosed) break
                        if (hostOctet == ownLastOctet) continue
                        val candidateBytes = byteArrayOf(raw[0], raw[1], raw[2], hostOctet.toByte())
                        val candidateAddr = runCatching { InetAddress.getByAddress(candidateBytes) }.getOrNull() ?: continue
                        if (candidateAddr in targets) continue
                        runCatching {
                            sock.send(DatagramPacket(beaconBytes, beaconBytes.size, candidateAddr, Constants.WIFI_LAN_DISCOVERY_PORT))
                        }
                        sentCount++
                        if (sentCount % 48 == 0) {
                            delay(2L)
                        }
                    }
                }
            }
        }

        // Lightweight unicast RTT ping to active LAN peers for Wi-Fi Radar & Find signal strength
        val pingBytes = "NT_PING|${profile.deviceId}|${SystemClock.elapsedRealtime()}".toByteArray(Charsets.UTF_8)
        for (peer in peerMap.values) {
            if (isPeerAllowedByInterface(peer.hostAddress)) {
                runCatching {
                    val addr = InetAddress.getByName(peer.hostAddress)
                    sock.send(DatagramPacket(pingBytes, pingBytes.size, addr, Constants.WIFI_LAN_DISCOVERY_PORT))
                }
            }
        }
    }

    private suspend fun startNsdServiceAndDiscovery() {
        val mgr = nsdManager ?: return
        if (!isRunning.get()) return
        runCatching {
            val profile = identityManager.currentProfile()
            val shortId = if (profile.deviceId.isNotBlank()) {
                BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(profile.deviceId))
            } else {
                return
            }
            val displayName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
            val cleanName = displayName
                .replace(Regex("[^A-Za-z0-9_-]"), "")
                .ifBlank { "NearTalk" }
                .take(14)
            val svcName = "NT_${shortId}_$cleanName"
            val tcpPort = listeningTcpPort.takeIf { it > 0 } ?: Constants.WIFI_LAN_TCP_PORT

            // Re-register if previous registration used a placeholder or stale service name
            if (nsdRegistrationListener != null && nsdRegisteredServiceName != null && nsdRegisteredServiceName != svcName) {
                nsdRegistrationListener?.let { old -> runCatching { mgr.unregisterService(old) } }
                nsdRegistrationListener = null
                nsdRegisteredServiceName = null
            }

            if (nsdRegistrationListener == null) {
                val info = NsdServiceInfo().apply {
                    serviceName = svcName
                    serviceType = NSD_SERVICE_TYPE
                    port = tcpPort
                    runCatching {
                        setAttribute("id", profile.deviceId)
                        setAttribute("sid", shortId)
                        setAttribute("name", displayName.take(32))
                        setAttribute("fp", localFingerprint)
                        setAttribute("port", tcpPort.toString())
                    }
                }
                val regListener = object : NsdManager.RegistrationListener {
                    override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                        nsdRegisteredServiceName = serviceInfo.serviceName
                    }

                    override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        nsdRegistrationListener = null
                    }

                    override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                        nsdRegisteredServiceName = null
                    }

                    override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                }
                nsdRegistrationListener = regListener
                mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, regListener)
            }
            if (nsdDiscoveryListener == null) {
                val discListener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String) = Unit

                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        val name = serviceInfo.serviceName.orEmpty()
                        if (!name.startsWith("NT_") || name == nsdRegisteredServiceName) return
                        enqueueNsdResolve(mgr, serviceInfo)
                    }

                    override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                        runCatching { mgr.stopServiceDiscovery(this) }
                        if (nsdDiscoveryListener === this) nsdDiscoveryListener = null
                    }

                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                }
                nsdDiscoveryListener = discListener
                mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discListener)
            }
        }
    }

    private fun enqueueNsdResolve(mgr: NsdManager, serviceInfo: NsdServiceInfo) {
        val svcName = serviceInfo.serviceName.orEmpty()
        if (svcName.isBlank() || !nsdQueuedNames.add(svcName)) return
        nsdResolveQueue.offer(serviceInfo)
        drainNsdResolveQueue(mgr)
    }

    @Suppress("DEPRECATION")
    private fun drainNsdResolveQueue(mgr: NsdManager) {
        if (!isRunning.get()) {
            nsdResolveQueue.clear()
            nsdQueuedNames.clear()
            nsdResolveBusy.set(false)
            return
        }
        if (!nsdResolveBusy.compareAndSet(false, true)) return
        val next = nsdResolveQueue.poll()
        if (next == null) {
            nsdResolveBusy.set(false)
            return
        }
        val nextName = next.serviceName.orEmpty()
        runCatching {
            mgr.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        nsdQueuedNames.remove(nextName)
                        nsdResolveBusy.set(false)
                        drainNsdResolveQueue(mgr)
                    }

                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        nsdQueuedNames.remove(nextName)
                        nsdResolveBusy.set(false)
                        handleResolvedNsdService(resolved)
                        drainNsdResolveQueue(mgr)
                    }
                },
            )
        }.onFailure {
            nsdQueuedNames.remove(nextName)
            nsdResolveBusy.set(false)
            drainNsdResolveQueue(mgr)
        }
    }

    @Suppress("DEPRECATION")
    private fun handleResolvedNsdService(resolved: NsdServiceInfo) {
        val hostIp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            resolved.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
                ?: resolved.hostAddresses.firstOrNull()?.hostAddress?.substringBefore('%')
        } else {
            (resolved.host as? Inet4Address)?.hostAddress
                ?: resolved.host?.hostAddress?.substringBefore('%')
        } ?: return

        val localHosts = getLocalWifiInterfaces().mapNotNull { it.localAddress.hostAddress }.toSet()
        if (hostIp in localHosts || hostIp == "127.0.0.1") return
        if (!isPeerAllowedByInterface(hostIp)) return

        val attrs = runCatching { resolved.attributes }.getOrNull().orEmpty()
        fun attr(key: String): String? = attrs[key]?.let { String(it, Charsets.UTF_8).trim() }?.takeIf { it.isNotBlank() }

        val remoteId = attr("id")
        val localId = identityManager.cachedProfile.deviceId
        if (!remoteId.isNullOrBlank() && remoteId != localId) {
            val shortId = attr("sid") ?: BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(remoteId))
            val peerName = attr("name") ?: resolved.serviceName.removePrefix("NT_").substringAfter('_', "NEAR TALK Peer")
            val fp = attr("fp").orEmpty()
            val port = resolved.port.takeIf { it in 1..65535 }
                ?: attr("port")?.toIntOrNull()?.takeIf { it in 1..65535 }
                ?: Constants.WIFI_LAN_TCP_PORT

            scope.launch(Dispatchers.IO) {
                val blocked = runCatching { deviceRepository.isBlocked(remoteId) }.getOrDefault(false)
                if (!blocked) {
                    val trusted = runCatching { deviceRepository.isTrusted(remoteId) }.getOrDefault(false)
                    val now = System.currentTimeMillis()
                    recentPeerIps[hostIp] = now
                    peerMap[remoteId] = WifiDiscoveredPeer(
                        deviceId = remoteId,
                        shortId = shortId,
                        displayName = peerName,
                        fingerprint = fp,
                        hostAddress = hostIp,
                        tcpPort = port,
                        lastSeenAt = now,
                        isTrusted = trusted,
                    )
                    publishPeers()
                }
                sendDirectBeaconNow(hostIp)
            }
        } else {
            recentPeerIps[hostIp] = System.currentTimeMillis()
            scope.launch(Dispatchers.IO) {
                sendDirectBeaconNow(hostIp)
            }
        }
    }

    private fun stopNsdServiceAndDiscovery() {
        val mgr = nsdManager ?: return
        nsdRegistrationListener?.let { listener ->
            nsdRegistrationListener = null
            runCatching { mgr.unregisterService(listener) }
        }
        nsdDiscoveryListener?.let { listener ->
            nsdDiscoveryListener = null
            runCatching { mgr.stopServiceDiscovery(listener) }
        }
        nsdRegisteredServiceName = null
        nsdResolveQueue.clear()
        nsdQueuedNames.clear()
        nsdResolveBusy.set(false)
    }

    private fun intToInet4Address(ipInt: Int): InetAddress? = runCatching {
        val bytes = byteArrayOf(
            (ipInt and 0xFF).toByte(),
            ((ipInt ushr 8) and 0xFF).toByte(),
            ((ipInt ushr 16) and 0xFF).toByte(),
            ((ipInt ushr 24) and 0xFF).toByte(),
        )
        InetAddress.getByAddress(bytes)
    }.getOrNull()

    private fun pruneStalePeers() {
        val now = System.currentTimeMillis()
        var changed = false
        val iter = peerMap.entries.iterator()
        while (iter.hasNext()) {
            if (now - iter.next().value.lastSeenAt > Constants.WIFI_LAN_PEER_STALE_MS) {
                iter.remove()
                changed = true
            }
        }
        if (changed) publishPeers()
    }

    private fun publishPeers() {
        _discoveredPeers.value = peerMap.values.sortedByDescending { it.lastSeenAt }
    }

    fun refreshLocalIp(): String? {
        val ifaces = getLocalWifiInterfaces()
        val preferred = ifaces.firstOrNull {
            it.interfaceName.startsWith("p2p") ||
                it.interfaceName.startsWith("wlan") ||
                it.interfaceName.startsWith("ap") ||
                it.interfaceName.startsWith("swlan")
        } ?: ifaces.firstOrNull()
        val ip = preferred?.localAddress?.hostAddress
        _localWifiIp.value = ip
        if (_localHotspotInfo.value.isActive && ip != null && _localHotspotInfo.value.hostIpAddress != ip) {
            _localHotspotInfo.value = _localHotspotInfo.value.copy(hostIpAddress = ip)
        }
        return ip
    }

    private fun transportMediumForSocket(socket: Socket): TransportMedium {
        val localIp = socket.localAddress?.hostAddress.orEmpty()
        val remoteIp = socket.inetAddress?.hostAddress.orEmpty()
        if (localIp.startsWith("192.168.49.") || remoteIp.startsWith("192.168.49.")) {
            return TransportMedium.WIFI_DIRECT
        }
        val hasP2pInterface = getLocalWifiInterfaces().any {
            it.interfaceName.startsWith("p2p") && it.localAddress.hostAddress == localIp
        }
        return if (hasP2pInterface) TransportMedium.WIFI_DIRECT else TransportMedium.WIFI_HOTSPOT
    }

    private data class LocalWifiInterface(
        val interfaceName: String,
        val localAddress: InetAddress,
        val broadcastAddress: InetAddress?,
        val gatewayFallback: InetAddress?,
    )

    private fun isExcludedInterfaceName(ifName: String): Boolean {
        return ifName.startsWith("rmnet") ||
            ifName.startsWith("ccmni") ||
            ifName.startsWith("pdp") ||
            ifName.startsWith("v4-") ||
            ifName.startsWith("tun") ||
            ifName.startsWith("ppp") ||
            ifName.startsWith("dummy")
    }

    private fun getLocalWifiInterfaces(): List<LocalWifiInterface> {
        val result = mutableListOf<LocalWifiInterface>()
        runCatching {
            val all = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (all.hasMoreElements()) {
                val nif = all.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val ifName = nif.name.lowercase()
                // Exclude cellular/VPN interfaces strictly so we only use local Wi-Fi / Hotspot LAN
                if (isExcludedInterfaceName(ifName)) continue
                for (ifAddr in nif.interfaceAddresses) {
                    val addr = ifAddr.address as? Inet4Address ?: continue
                    if (addr.isLoopbackAddress || !addr.isSiteLocalAddress) continue
                    val rawBytes = addr.address
                    val gatewayFallback = if ((rawBytes[3].toInt() and 0xFF) != 1) {
                        val gwBytes = rawBytes.copyOf()
                        gwBytes[3] = 1
                        runCatching { InetAddress.getByAddress(gwBytes) }.getOrNull()
                    } else {
                        null
                    }
                    val computedBroadcast = ifAddr.broadcast
                        ?: computeDirectedBroadcastAddress(addr, ifAddr.networkPrefixLength)
                    result += LocalWifiInterface(
                        interfaceName = ifName,
                        localAddress = addr,
                        broadcastAddress = computedBroadcast,
                        gatewayFallback = gatewayFallback,
                    )
                }
            }
        }
        return result
    }

    data class DecodedBeacon(
        val deviceId: String,
        val shortId: String,
        val displayName: String,
        val fingerprint: String,
        val tcpPort: Int,
    )

    companion object {
        private const val NSD_SERVICE_TYPE = "_neartalk._tcp."
        private const val WIFI_LAN_MULTICAST_GROUP = "239.255.77.88"

        internal fun computeDirectedBroadcastAddress(
            address: Inet4Address,
            networkPrefixLength: Short,
        ): InetAddress? {
            val prefix = if (networkPrefixLength in 8..30) networkPrefixLength.toInt() else 24
            val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
            val ipInt = ByteBuffer.wrap(address.address).int
            val bcastInt = ipInt or mask.inv()
            val outBytes = byteArrayOf(
                ((bcastInt ushr 24) and 0xFF).toByte(),
                ((bcastInt ushr 16) and 0xFF).toByte(),
                ((bcastInt ushr 8) and 0xFF).toByte(),
                (bcastInt and 0xFF).toByte(),
            )
            return runCatching { InetAddress.getByAddress(outBytes) }.getOrNull()
        }

        fun encodeBeacon(
            deviceId: String,
            shortId: String,
            displayName: String,
            fingerprint: String,
            tcpPort: Int,
        ): String {
            val encodedName = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(displayName.toByteArray(Charsets.UTF_8))
            return listOf(
                Constants.WIFI_LAN_BEACON_MAGIC,
                deviceId,
                shortId,
                encodedName,
                fingerprint,
                tcpPort.toString(),
            ).joinToString("|")
        }

        fun decodeBeacon(raw: String): DecodedBeacon? {
            val parts = raw.trim().split("|")
            if (parts.size != 6 || parts[0] != Constants.WIFI_LAN_BEACON_MAGIC) return null
            val deviceId = parts[1].trim()
            val shortId = parts[2].trim()
            val decodedName = runCatching {
                String(Base64.getUrlDecoder().decode(parts[3]), Charsets.UTF_8)
            }.getOrNull() ?: return null
            val fingerprint = parts[4].trim()
            val port = parts[5].toIntOrNull() ?: return null
            if (deviceId.isBlank() || port !in 1..65535) return null
            return DecodedBeacon(
                deviceId = deviceId,
                shortId = shortId,
                displayName = decodedName,
                fingerprint = fingerprint,
                tcpPort = port,
            )
        }
    }
}
