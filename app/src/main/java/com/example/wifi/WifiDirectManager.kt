package com.example.wifi

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.bluetooth.WifiDirectPeer
import com.example.bluetooth.WifiDirectState
import com.example.core.PermissionManager
import com.example.util.ConnectionDiagnostics
import com.example.util.DiagnosticEvent
import com.example.util.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages Wi-Fi Direct (P2P) peer discovery and direct 50–150m groups without needing mobile data
 * or requiring either phone to toggle Portable Hotspot manually.
 */
class WifiDirectManager(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val onP2pLinkReady: (isGroupOwner: Boolean, groupOwnerAddress: String?) -> Unit,
) {
    private val p2pManager: WifiP2pManager? =
        context.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager

    private var channel: WifiP2pManager.Channel? = null
    private val receiverRegistered = AtomicBoolean(false)

    private val _state = MutableStateFlow(WifiDirectState())
    val state: StateFlow<WifiDirectState> = _state.asStateFlow()

    @Volatile
    var thisDeviceName: String? = null
        private set

    @Volatile
    var thisDeviceAddress: String? = null
        private set

    private val mainHandler = android.os.Handler(Looper.getMainLooper())
    private var pendingGroupRemovalCheck: Runnable? = null

    private val receiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val enabled = intent.getIntExtra(
                        WifiP2pManager.EXTRA_WIFI_STATE,
                        WifiP2pManager.WIFI_P2P_STATE_DISABLED,
                    ) == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    _state.update { it.copy(isP2pEnabled = enabled, isDiscovering = if (enabled) it.isDiscovering else false) }
                    if (!enabled) {
                        clearGroupState(emitRemovedDiagnostic = true)
                    }
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    requestPeersInternal()
                }

                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    val dev = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE, WifiP2pDevice::class.java)
                    } else {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE)
                    }
                    if (!dev?.deviceName.isNullOrBlank()) {
                        thisDeviceName = dev?.deviceName
                    }
                    if (!dev?.deviceAddress.isNullOrBlank() && dev?.deviceAddress != "02:00:00:00:00:00") {
                        thisDeviceAddress = dev?.deviceAddress
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val networkInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java)
                    } else {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO)
                    }
                    if (networkInfo?.isConnected == true) {
                        requestConnectionDetails()
                    } else {
                        // Never blindly wipe active GO/Client state on transient P2P state broadcasts;
                        // always re-query Android WifiP2pManager before declaring group removal.
                        verifyGroupStillFormedOrClear()
                    }
                }
            }
        }
    }

    fun start() {
        val mgr = p2pManager ?: return
        if (channel == null) {
            channel = runCatching {
                mgr.initialize(context.applicationContext, Looper.getMainLooper()) {
                    _state.update { it.copy(isDiscovering = false, isConnected = false) }
                }
            }.getOrNull()
        }
        if (receiverRegistered.compareAndSet(false, true)) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
            }
            runCatching {
                ContextCompat.registerReceiver(
                    context.applicationContext,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED,
                )
            }.onFailure {
                receiverRegistered.set(false)
                Logger.w("WifiDirect", "Failed registering Wi-Fi P2P receiver", it)
            }
        }
        channel?.let { requestDeviceInfoIfSupported(mgr, it) }
        requestConnectionDetails()
    }

    @SuppressLint("MissingPermission")
    private fun requestDeviceInfoIfSupported(mgr: WifiP2pManager, ch: WifiP2pManager.Channel) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && permissionManager.hasHotspotPermissions()) {
            runCatching {
                mgr.requestDeviceInfo(ch) { dev ->
                    if (dev != null) {
                        if (!dev.deviceName.isNullOrBlank()) {
                            thisDeviceName = dev.deviceName
                        }
                        if (!dev.deviceAddress.isNullOrBlank() && dev.deviceAddress != "02:00:00:00:00:00") {
                            thisDeviceAddress = dev.deviceAddress
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        stopPeerDiscovery()
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { context.applicationContext.unregisterReceiver(receiver) }
        }
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers(retryAttempt: Int = 0) {
        start()
        val mgr = p2pManager
        val ch = channel
        if (mgr == null || ch == null) {
            _state.update { it.copy(errorMessage = "Wi-Fi Direct hardware is unavailable on this device.") }
            return
        }
        if (!permissionManager.hasHotspotPermissions()) {
            _state.update { it.copy(errorMessage = "Grant Nearby Wi-Fi permission to use Wi-Fi Direct.") }
            return
        }
        if (permissionManager.needsLocationToggleForWifiDirectScan()) {
            _state.update { it.copy(errorMessage = "Turn on phone Location (GPS) to find Wi-Fi Direct devices.") }
            return
        }
        requestDeviceInfoIfSupported(mgr, ch)
        _state.update { it.copy(errorMessage = null, statusMessage = "Searching Wi-Fi Direct peers...") }
        runCatching {
            mgr.discoverPeers(
                ch,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _state.update {
                            it.copy(
                                isDiscovering = true,
                                isP2pEnabled = true,
                                statusMessage = "Scanning for Wi-Fi Direct devices...",
                            )
                        }
                        requestPeersInternal()
                    }

                    override fun onFailure(reason: Int) {
                        if (reason == WifiP2pManager.BUSY && retryAttempt == 0) {
                            stopDiscoveryAndRetry { discoverPeers(retryAttempt = 1) }
                            return
                        }
                        val msg = mapP2pFailureReason(reason, "Wi-Fi Direct scan failed")
                        _state.update { it.copy(isDiscovering = false, errorMessage = msg, statusMessage = null) }
                    }
                },
            )
        }.onFailure { err ->
            Logger.w("WifiDirect", "discoverPeers threw exception", err)
            _state.update { it.copy(isDiscovering = false, errorMessage = "Wi-Fi Direct unavailable right now.", statusMessage = null) }
        }
    }

    fun stopPeerDiscovery() {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.stopPeerDiscovery(
                ch,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _state.update { it.copy(isDiscovering = false, statusMessage = null) }
                    }

                    override fun onFailure(reason: Int) {
                        _state.update { it.copy(isDiscovering = false) }
                    }
                },
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun createGroup(retryAttempt: Int = 0) {
        start()
        val mgr = p2pManager
        val ch = channel
        if (mgr == null || ch == null) {
            _state.update { it.copy(errorMessage = "Wi-Fi Direct hardware is unavailable on this device.") }
            return
        }
        if (!permissionManager.hasHotspotPermissions()) {
            _state.update { it.copy(errorMessage = "Grant Nearby Wi-Fi permission to host Wi-Fi Direct group.") }
            return
        }
        if (permissionManager.needsLocationToggleForWifiDirectScan()) {
            _state.update { it.copy(errorMessage = "Turn on phone Location (GPS) to start Wi-Fi Direct.") }
            return
        }
        requestDeviceInfoIfSupported(mgr, ch)
        _state.update { it.copy(errorMessage = null, statusMessage = "Starting Wi-Fi Direct group...") }
        runCatching {
            mgr.createGroup(
                ch,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _state.update { it.copy(isP2pEnabled = true, statusMessage = "Wi-Fi Direct Group ready.") }
                        requestConnectionDetails(followUpAttempt = 0)
                        mainHandler.postDelayed({ requestConnectionDetails(followUpAttempt = 1) }, 750L)
                        mainHandler.postDelayed({ requestConnectionDetails(followUpAttempt = 2) }, 1_650L)
                    }

                    override fun onFailure(reason: Int) {
                        if (reason == WifiP2pManager.BUSY && retryAttempt == 0) {
                            resetPendingP2pAndRetry(removeExistingGroup = !_state.value.hasHealthyGroup) {
                                createGroup(retryAttempt = 1)
                            }
                            return
                        }
                        val msg = mapP2pFailureReason(reason, "Could not start Wi-Fi Direct Group")
                        _state.update { it.copy(errorMessage = msg, statusMessage = null) }
                    }
                },
            )
        }.onFailure { err ->
            Logger.w("WifiDirect", "createGroup threw exception", err)
            _state.update { it.copy(errorMessage = "Could not start Wi-Fi Direct Group.", statusMessage = null) }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(deviceAddress: String, retryAttempt: Int = 0): Boolean {
        start()
        val cur = _state.value
        when (decideJoinAction(cur, deviceAddress)) {
            P2pJoinDecision.ALREADY_IN_GROUP -> {
                requestConnectionDetails()
                return true
            }
            P2pJoinDecision.OVERFLOW_USE_FALLBACK -> {
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.P2P_OVERFLOW_FALLBACK,
                    remoteDeviceId = deviceAddress,
                    transport = "WIFI_DIRECT",
                    detail = "Existing healthy P2P group preserved (isGO=${cur.isGroupOwner}, clients=${cur.clientCount}/${cur.maxClientCapacity}); routing 3rd peer to fallback transport",
                )
                _state.update {
                    it.copy(
                        statusMessage = "Active Wi-Fi Direct group preserved • Using fallback link for extra peer",
                    )
                }
                return false
            }
            P2pJoinDecision.ALLOW_GO_INVITE,
            P2pJoinDecision.PROCEED_CONNECT -> Unit
        }

        val mgr = p2pManager ?: return false
        val ch = channel ?: return false
        if (!permissionManager.hasHotspotPermissions()) {
            _state.update { it.copy(errorMessage = "Grant Nearby Wi-Fi permission to connect.") }
            return false
        }
        val targetPeer = cur.peers.firstOrNull { it.deviceAddress.equals(deviceAddress, ignoreCase = true) }
        if (targetPeer?.status == WifiP2pDevice.CONNECTED) {
            requestConnectionDetails()
            return true
        }
        val hasStaleInvite = !cur.isConnected && cur.peers.any { it.status == WifiP2pDevice.INVITED }
        if (hasStaleInvite && retryAttempt == 0) {
            resetPendingP2pAndRetry(removeExistingGroup = false) {
                connectToPeer(deviceAddress, retryAttempt = 1)
            }
            return true
        }

        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            wps.setup = WpsInfo.PBC
            if (targetPeer?.isGroupOwner == true) {
                groupOwnerIntent = 0
            }
        }
        _state.update { it.copy(errorMessage = null, statusMessage = "Connecting over Wi-Fi Direct...") }
        runCatching {
            mgr.connect(
                ch,
                config,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _state.update { it.copy(statusMessage = "Pairing requested over Wi-Fi Direct...") }
                        mainHandler.postDelayed({
                            if (!_state.value.hasHealthyGroup) requestConnectionDetails(followUpAttempt = 1)
                        }, 2_200L)
                        mainHandler.postDelayed({
                            if (!_state.value.hasHealthyGroup) requestConnectionDetails(followUpAttempt = 2)
                        }, 4_500L)
                    }

                    override fun onFailure(reason: Int) {
                        val existingHealthy = _state.value.hasHealthyGroup
                        if (reason == WifiP2pManager.BUSY && retryAttempt == 0 && !existingHealthy) {
                            resetPendingP2pAndRetry(removeExistingGroup = true) {
                                connectToPeer(deviceAddress, retryAttempt = 1)
                            }
                            return
                        }
                        if (existingHealthy) {
                            ConnectionDiagnostics.record(
                                event = DiagnosticEvent.P2P_OVERFLOW_FALLBACK,
                                remoteDeviceId = deviceAddress,
                                transport = "WIFI_DIRECT",
                                detail = "GO connect failure ($reason); kept existing P2P group intact",
                            )
                            _state.update {
                                it.copy(statusMessage = "Existing Wi-Fi Direct link kept intact • Extra peer using fallback")
                            }
                        } else {
                            val msg = mapP2pFailureReason(reason, "Wi-Fi Direct connection failed")
                            _state.update { it.copy(errorMessage = msg, statusMessage = null) }
                        }
                    }
                },
            )
        }.onFailure { err ->
            Logger.w("WifiDirect", "connect threw exception", err)
            if (!_state.value.hasHealthyGroup) {
                _state.update { it.copy(errorMessage = "Wi-Fi Direct connection failed.", statusMessage = null) }
            }
        }
        return true
    }

    /**
     * Direct QR-assisted Wi-Fi Direct Group join (Android 10+):
     * Joins a `DIRECT-xx-...` group directly using its SSID & passphrase without WPS dialog or peer scan lag.
     */
    @SuppressLint("MissingPermission")
    fun connectWithCredentials(networkName: String, passphrase: String, retryAttempt: Int = 0): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (!networkName.startsWith("DIRECT-", ignoreCase = true) || passphrase.length < 8) return false
        start()
        val mgr = p2pManager ?: return false
        val ch = channel ?: return false
        if (!permissionManager.hasHotspotPermissions()) return false

        val config = runCatching {
            WifiP2pConfig.Builder()
                .setNetworkName(networkName)
                .setPassphrase(passphrase)
                .enablePersistentMode(false)
                .build()
        }.getOrNull() ?: return false

        _state.update { it.copy(errorMessage = null, statusMessage = "Joining Wi-Fi Direct Group ($networkName)...") }
        runCatching {
            mgr.connect(
                ch,
                config,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _state.update { it.copy(statusMessage = "Connecting to Wi-Fi Direct Group...") }
                        mainHandler.postDelayed({ requestConnectionDetails(followUpAttempt = 1) }, 1_200L)
                        mainHandler.postDelayed({ requestConnectionDetails(followUpAttempt = 2) }, 2_800L)
                    }

                    override fun onFailure(reason: Int) {
                        if (reason == WifiP2pManager.BUSY && retryAttempt == 0 && !_state.value.hasHealthyGroup) {
                            resetPendingP2pAndRetry(removeExistingGroup = true) {
                                connectWithCredentials(networkName, passphrase, retryAttempt = 1)
                            }
                            return
                        }
                        Logger.w("WifiDirect", "Direct credential connect failed reason=$reason")
                    }
                },
            )
        }.onFailure { err ->
            Logger.w("WifiDirect", "connectWithCredentials failed", err)
            return false
        }
        return true
    }

    private fun stopDiscoveryAndRetry(onReady: () -> Unit) {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.stopPeerDiscovery(
                ch,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        mainHandler.postDelayed({ onReady() }, 350L)
                    }

                    override fun onFailure(reason: Int) {
                        mainHandler.postDelayed({ onReady() }, 450L)
                    }
                },
            )
        }
    }

    private fun resetPendingP2pAndRetry(removeExistingGroup: Boolean, onReady: () -> Unit) {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.cancelConnect(
                ch,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = maybeRemoveGroupThenRetry(mgr, ch, removeExistingGroup, onReady)
                    override fun onFailure(reason: Int) = maybeRemoveGroupThenRetry(mgr, ch, removeExistingGroup, onReady)
                },
            )
        }.onFailure {
            mainHandler.postDelayed({ onReady() }, 450L)
        }
    }

    private fun maybeRemoveGroupThenRetry(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        removeExistingGroup: Boolean,
        onReady: () -> Unit,
    ) {
        if (!removeExistingGroup) {
            mainHandler.postDelayed({ onReady() }, 400L)
            return
        }
        runCatching {
            mgr.removeGroup(
                ch,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        mainHandler.postDelayed({ onReady() }, 450L)
                    }

                    override fun onFailure(reason: Int) {
                        mainHandler.postDelayed({ onReady() }, 450L)
                    }
                },
            )
        }.onFailure {
            mainHandler.postDelayed({ onReady() }, 450L)
        }
    }

    fun disconnect(onDone: (() -> Unit)? = null) {
        val mgr = p2pManager ?: run {
            onDone?.invoke()
            return
        }
        val ch = channel ?: run {
            onDone?.invoke()
            return
        }
        runCatching { mgr.cancelConnect(ch, null) }
        runCatching {
            mgr.removeGroup(
                ch,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        _state.update {
                            it.copy(
                                isConnected = false,
                                isGroupOwner = false,
                                groupOwnerAddress = null,
                                groupOwnerDeviceAddress = null,
                                groupNetworkName = null,
                                groupPassphrase = null,
                                connectedClients = emptyList(),
                                clientCount = 0,
                                statusMessage = null,
                            )
                        }
                        onP2pLinkReady(false, null)
                        onDone?.invoke()
                    }

                    override fun onFailure(reason: Int) {
                        _state.update {
                            it.copy(
                                isConnected = false,
                                isGroupOwner = false,
                                groupOwnerAddress = null,
                                groupOwnerDeviceAddress = null,
                                groupNetworkName = null,
                                groupPassphrase = null,
                                connectedClients = emptyList(),
                                clientCount = 0,
                            )
                        }
                        onDone?.invoke()
                    }
                },
            )
        }.onFailure { onDone?.invoke() }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    @SuppressLint("MissingPermission")
    private fun requestPeersInternal() {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        if (!permissionManager.hasHotspotPermissions()) return
        runCatching {
            mgr.requestPeers(ch) { peerList ->
                runCatching {
                    val mapped = peerList?.deviceList?.map { dev ->
                        WifiDirectPeer(
                            deviceAddress = dev.deviceAddress.orEmpty(),
                            deviceName = dev.deviceName?.ifBlank { "Wi-Fi Direct Device" } ?: "Wi-Fi Direct Device",
                            status = dev.status,
                            isGroupOwner = dev.isGroupOwner,
                        )
                    }?.sortedByDescending { it.status == WifiP2pDevice.CONNECTED }.orEmpty()
                    _state.update { it.copy(peers = mapped) }
                }.onFailure { Logger.w("WifiDirect", "requestPeers callback failed", it) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun verifyGroupStillFormedOrClear() {
        val mgr = p2pManager
        val ch = channel
        if (mgr == null || ch == null) {
            clearGroupState(emitRemovedDiagnostic = true)
            return
        }
        runCatching {
            mgr.requestConnectionInfo(ch) { info ->
                if (info != null && info.groupFormed) {
                    pendingGroupRemovalCheck?.let { mainHandler.removeCallbacks(it) }
                    pendingGroupRemovalCheck = null
                    requestConnectionDetails()
                } else if (_state.value.isConnected) {
                    // Grace re-check avoids tearing down an active P2P link during transient DHCP/power-save blips
                    if (pendingGroupRemovalCheck == null) {
                        val recheck = Runnable {
                            pendingGroupRemovalCheck = null
                            runCatching {
                                mgr.requestConnectionInfo(ch) { confirmInfo ->
                                    if (confirmInfo != null && confirmInfo.groupFormed) {
                                        requestConnectionDetails()
                                    } else {
                                        clearGroupState(emitRemovedDiagnostic = true)
                                    }
                                }
                            }.onFailure {
                                clearGroupState(emitRemovedDiagnostic = true)
                            }
                        }
                        pendingGroupRemovalCheck = recheck
                        mainHandler.postDelayed(recheck, 900L)
                    }
                } else {
                    clearGroupState(emitRemovedDiagnostic = true)
                }
            }
        }.onFailure {
            clearGroupState(emitRemovedDiagnostic = true)
        }
    }

    private fun clearGroupState(emitRemovedDiagnostic: Boolean) {
        val prev = _state.value
        val wasConnected = prev.isConnected
        if (emitRemovedDiagnostic && wasConnected) {
            prev.connectedClients.forEach { client ->
                ConnectionDiagnostics.record(
                    event = DiagnosticEvent.P2P_CLIENT_LEFT,
                    remoteDeviceId = client.deviceAddress,
                    transport = "WIFI_DIRECT",
                    detail = client.deviceName,
                )
            }
            ConnectionDiagnostics.record(
                event = DiagnosticEvent.P2P_GROUP_REMOVED,
                transport = "WIFI_DIRECT",
                detail = prev.groupNetworkName.orEmpty(),
            )
        }
        _state.update {
            it.copy(
                isConnected = false,
                isGroupOwner = false,
                groupOwnerAddress = null,
                groupOwnerDeviceAddress = null,
                groupNetworkName = null,
                groupPassphrase = null,
                connectedClients = emptyList(),
                clientCount = 0,
            )
        }
        if (wasConnected) {
            onP2pLinkReady(false, null)
        }
    }

    @SuppressLint("MissingPermission")
    fun requestConnectionDetails(followUpAttempt: Int = 0) {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.requestConnectionInfo(ch) { info ->
                runCatching {
                    if (info != null && info.groupFormed) {
                        pendingGroupRemovalCheck?.let { mainHandler.removeCallbacks(it) }
                        pendingGroupRemovalCheck = null
                        val wasConnected = _state.value.isConnected
                        val ownerAddr = info.groupOwnerAddress?.hostAddress
                        _state.update {
                            it.copy(
                                isP2pEnabled = true,
                                isConnected = true,
                                isGroupOwner = info.isGroupOwner,
                                groupOwnerAddress = ownerAddr,
                                statusMessage = if (info.isGroupOwner) {
                                    "Wi-Fi Direct Group Owner active"
                                } else {
                                    "Connected to Wi-Fi Direct Group"
                                },
                            )
                        }
                        if (!wasConnected) {
                            ConnectionDiagnostics.record(
                                event = DiagnosticEvent.P2P_GROUP_CREATED,
                                remoteDeviceId = ownerAddr.orEmpty(),
                                transport = "WIFI_DIRECT",
                                detail = "isGroupOwner=${info.isGroupOwner}",
                            )
                        }
                        if (permissionManager.hasHotspotPermissions()) {
                            runCatching {
                                mgr.requestGroupInfo(ch) { group ->
                                    runCatching {
                                        if (group != null) {
                                            val prevClients = _state.value.connectedClients
                                            val newClients = group.clientList.orEmpty().map { dev ->
                                                WifiDirectPeer(
                                                    deviceAddress = dev.deviceAddress.orEmpty(),
                                                    deviceName = dev.deviceName?.ifBlank { "Wi-Fi Direct Client" } ?: "Wi-Fi Direct Client",
                                                    status = dev.status,
                                                    isGroupOwner = dev.isGroupOwner,
                                                )
                                            }
                                            val prevAddrs = prevClients.map { it.deviceAddress }.toSet()
                                            val newAddrs = newClients.map { it.deviceAddress }.toSet()
                                            newClients.filter { it.deviceAddress !in prevAddrs }.forEach { joined ->
                                                ConnectionDiagnostics.record(
                                                    event = DiagnosticEvent.P2P_CLIENT_JOINED,
                                                    remoteDeviceId = joined.deviceAddress,
                                                    transport = "WIFI_DIRECT",
                                                    detail = joined.deviceName,
                                                )
                                            }
                                            prevClients.filter { it.deviceAddress !in newAddrs }.forEach { left ->
                                                ConnectionDiagnostics.record(
                                                    event = DiagnosticEvent.P2P_CLIENT_LEFT,
                                                    remoteDeviceId = left.deviceAddress,
                                                    transport = "WIFI_DIRECT",
                                                    detail = left.deviceName,
                                                )
                                            }
                                            _state.update {
                                                it.copy(
                                                    groupNetworkName = group.networkName,
                                                    groupPassphrase = group.passphrase,
                                                    groupOwnerDeviceAddress = group.owner?.deviceAddress,
                                                    connectedClients = newClients,
                                                    clientCount = newClients.size,
                                                )
                                            }
                                            if (followUpAttempt < 2 &&
                                                (group.networkName.isNullOrBlank() || group.passphrase.isNullOrBlank())
                                            ) {
                                                mainHandler.postDelayed({ requestConnectionDetails(followUpAttempt + 1) }, 750L)
                                            }
                                        } else if (followUpAttempt < 2) {
                                            mainHandler.postDelayed({ requestConnectionDetails(followUpAttempt + 1) }, 750L)
                                        }
                                    }
                                }
                            }
                        }
                        if (ownerAddr.isNullOrBlank() && followUpAttempt < 2) {
                            mainHandler.postDelayed({ requestConnectionDetails(followUpAttempt + 1) }, 750L)
                        } else {
                            onP2pLinkReady(info.isGroupOwner, ownerAddr)
                        }
                    } else if (_state.value.isConnected) {
                        clearGroupState(emitRemovedDiagnostic = true)
                    }
                }.onFailure { Logger.w("WifiDirect", "requestConnectionInfo callback failed", it) }
            }
        }
    }

    private fun mapP2pFailureReason(reason: Int, prefix: String): String = when (reason) {
        WifiP2pManager.P2P_UNSUPPORTED -> "$prefix: Wi-Fi Direct is not supported on this device."
        WifiP2pManager.BUSY -> "$prefix: System Wi-Fi is busy, try again in a moment."
        else -> "$prefix (make sure Wi-Fi is turned ON)."
    }

    enum class P2pJoinDecision {
        PROCEED_CONNECT,
        ALREADY_IN_GROUP,
        ALLOW_GO_INVITE,
        OVERFLOW_USE_FALLBACK,
    }

    companion object {
        @JvmStatic
        fun decideJoinAction(state: WifiDirectState, targetAddress: String): P2pJoinDecision {
            if (!state.hasHealthyGroup) return P2pJoinDecision.PROCEED_CONNECT
            val normalizedTarget = targetAddress.trim()
            if (normalizedTarget.isNotBlank() &&
                (normalizedTarget.equals(state.groupOwnerDeviceAddress, ignoreCase = true) ||
                    state.connectedClients.any { it.deviceAddress.equals(normalizedTarget, ignoreCase = true) })
            ) {
                return P2pJoinDecision.ALREADY_IN_GROUP
            }
            if (state.isGroupOwner && !state.isGroupAtCapacity) {
                return P2pJoinDecision.ALLOW_GO_INVITE
            }
            return P2pJoinDecision.OVERFLOW_USE_FALLBACK
        }
    }
}
