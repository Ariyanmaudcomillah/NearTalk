package com.example.radar

import com.example.bluetooth.BleAdvertiser
import com.example.bluetooth.PacketType
import com.example.core.ConnectionManager
import com.example.core.DeviceIdentityManager
import com.example.data.repository.DeviceRepository
import com.example.util.Logger
import com.example.data.repository.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

enum class FindRole {
    NONE,
    FINDER,
    TARGET,
}

enum class FindSessionStatus {
    IDLE,
    WAITING_CONSENT,
    ACTIVE,
    STOPPED,
    ERROR,
}

data class IncomingFindRequest(
    val sessionId: String,
    val peerId: String,
    val displayName: String,
    val avatarPath: String?,
    val receivedAtMs: Long = System.currentTimeMillis(),
)

data class FindFriendSession(
    val sessionId: String = "",
    val role: FindRole = FindRole.NONE,
    val status: FindSessionStatus = FindSessionStatus.IDLE,
    val peerId: String = "",
    val peerName: String = "",
    val peerAvatarPath: String? = null,
    val smoothedRssi: Float? = null,
    val lastSignalAtMs: Long = 0L,
    val proximityZone: ProximityZone = ProximityZone.SIGNAL_LOST,
    val distanceRange: RadarDistanceRange = RadarDistanceRange.ABOUT_20_PLUS_M,
    val proximityProgress: Float = 0f,
    val isPeerRinging: Boolean = false,
    val isMyPhoneRinging: Boolean = false,
    val statusMessage: String? = null,
)

class FindFriendManager(
    private val connectionManager: ConnectionManager,
    private val deviceRepository: DeviceRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val identityManager: DeviceIdentityManager,
    private val scope: CoroutineScope,
) {
    private val _session = MutableStateFlow(FindFriendSession())
    val session: StateFlow<FindFriendSession> = _session.asStateFlow()

    private val _incomingRequest = MutableStateFlow<IncomingFindRequest?>(null)
    val incomingRequest: StateFlow<IncomingFindRequest?> = _incomingRequest.asStateFlow()

    private val beaconPlayer = FindBeaconPlayer(scope)
    private var rssiWatcherJob: Job? = null

    init {
        scope.launch {
            connectionManager.inboundControlAndMessagePackets.collect { packet ->
                try {
                    when (packet.type) {
                        PacketType.FIND_REQUEST -> handleFindRequest(packet.senderId, packet.payload)
                        PacketType.FIND_ACCEPT -> handleFindAccept(packet.senderId, packet.payload)
                        PacketType.FIND_STOP -> handleFindStop(packet.senderId, packet.payload)
                        else -> Unit
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Logger.w("FindFriend", "Failed handling packet ${packet.type}", t)
                }
            }
        }

        scope.launch {
            beaconPlayer.isRinging.collect { ringing ->
                _session.update { cur ->
                    if (cur.role == FindRole.TARGET) cur.copy(isMyPhoneRinging = ringing) else cur
                }
            }
        }
    }

    fun startFindRequest(peerDeviceId: String) {
        scope.launch {
            val saved = deviceRepository.getDevice(peerDeviceId)
            if (saved == null || !saved.isTrusted || saved.isBlocked) {
                _session.value = FindFriendSession(
                    role = FindRole.FINDER,
                    status = FindSessionStatus.ERROR,
                    peerId = peerDeviceId,
                    peerName = saved?.displayName ?: "Friend",
                    statusMessage = "Find My Friend requires a Trusted friend.",
                )
                return@launch
            }
            val displayName = saved.nickname.ifBlank { saved.displayName }
            val isDirectConnected = connectionManager.connectedPeers.value.any { it.deviceId == peerDeviceId }
            if (!isDirectConnected) {
                connectionManager.connectToSavedDevice(saved)
                _session.value = FindFriendSession(
                    role = FindRole.FINDER,
                    status = FindSessionStatus.ERROR,
                    peerId = peerDeviceId,
                    peerName = displayName,
                    peerAvatarPath = saved.profileImage,
                    statusMessage = "Connect to $displayName over Wi-Fi or Hotspot first so they can accept your Find request.",
                )
                return@launch
            }

            beaconPlayer.stopRinging()
            val sessionId = UUID.randomUUID().toString()
            val localName = identityManager.cachedProfile.displayName.ifBlank {
                identityManager.defaultDeviceName()
            }
            _session.value = FindFriendSession(
                sessionId = sessionId,
                role = FindRole.FINDER,
                status = FindSessionStatus.WAITING_CONSENT,
                peerId = peerDeviceId,
                peerName = displayName,
                peerAvatarPath = saved.profileImage,
                statusMessage = null,
            )

            val payload = JSONObject().apply {
                put("sessionId", sessionId)
                put("senderName", localName)
            }.toString().toByteArray(Charsets.UTF_8)

            val sent = connectionManager.sendEncryptedPacketToPeer(
                peerDeviceId = peerDeviceId,
                type = PacketType.FIND_REQUEST,
                payload = payload,
            )
            if (!sent) {
                _session.update {
                    it.copy(
                        status = FindSessionStatus.ERROR,
                        statusMessage = "Could not reach $displayName right now.",
                    )
                }
            }
        }
    }

    fun respondToIncomingRequest(accept: Boolean) {
        val req = _incomingRequest.value ?: return
        _incomingRequest.value = null
        scope.launch {
            if (accept) {
                val ok = sendFindAccept(req.peerId, req.sessionId, isRinging = false)
                if (ok) {
                    connectionManager.startListeningAndAdvertising()
                    _session.value = FindFriendSession(
                        sessionId = req.sessionId,
                        role = FindRole.TARGET,
                        status = FindSessionStatus.ACTIVE,
                        peerId = req.peerId,
                        peerName = req.displayName,
                        peerAvatarPath = req.avatarPath,
                    )
                }
            } else {
                sendFindStop(req.peerId, req.sessionId, reason = "DECLINED")
            }
        }
    }

    fun toggleRingMyPhone() {
        val cur = _session.value
        if (cur.role != FindRole.TARGET || cur.status != FindSessionStatus.ACTIVE) return
        val nextRinging = !beaconPlayer.isRinging.value
        if (nextRinging) {
            beaconPlayer.startRinging()
        } else {
            beaconPlayer.stopRinging()
        }
        scope.launch {
            sendFindAccept(cur.peerId, cur.sessionId, isRinging = nextRinging)
        }
    }

    fun stopFindSession() {
        val cur = _session.value
        beaconPlayer.stopRinging()
        rssiWatcherJob?.cancel()
        rssiWatcherJob = null
        if (cur.role == FindRole.FINDER) {
            connectionManager.stopRadarScanning()
        }
        if (cur.peerId.isNotBlank() &&
            (cur.status == FindSessionStatus.WAITING_CONSENT || cur.status == FindSessionStatus.ACTIVE)
        ) {
            scope.launch {
                sendFindStop(cur.peerId, cur.sessionId, reason = "STOPPED")
            }
        }
        _session.value = FindFriendSession()
    }

    private suspend fun handleFindRequest(senderId: String, payload: ByteArray) {
        val json = runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull() ?: return
        val sessionId = json.optString("sessionId")
        val remoteName = json.optString("senderName")
        val saved = deviceRepository.getDevice(senderId)
        if (saved == null || saved.isBlocked || !saved.isTrusted) {
            sendFindStop(senderId, sessionId, reason = "NOT_TRUSTED")
            return
        }
        val displayName = saved.nickname.ifBlank { saved.displayName }.ifBlank { remoteName }
        val prefs = userPreferencesRepository.userProfile.first()
        if (prefs.autoAcceptFindRequests) {
            val ok = sendFindAccept(senderId, sessionId, isRinging = false)
            if (ok) {
                connectionManager.startListeningAndAdvertising()
                _session.value = FindFriendSession(
                    sessionId = sessionId,
                    role = FindRole.TARGET,
                    status = FindSessionStatus.ACTIVE,
                    peerId = senderId,
                    peerName = displayName,
                    peerAvatarPath = saved.profileImage,
                )
            }
        } else {
            _incomingRequest.value = IncomingFindRequest(
                sessionId = sessionId,
                peerId = senderId,
                displayName = displayName,
                avatarPath = saved.profileImage,
            )
        }
    }

    private fun handleFindAccept(senderId: String, payload: ByteArray) {
        val json = runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull() ?: return
        val sessionId = json.optString("sessionId")
        val isRinging = json.optBoolean("isRinging", false)
        val cur = _session.value
        if (cur.role != FindRole.FINDER || cur.peerId != senderId) return
        if (cur.sessionId.isNotBlank() && sessionId.isNotBlank() && cur.sessionId != sessionId) return

        val wasWaiting = cur.status == FindSessionStatus.WAITING_CONSENT
        _session.update {
            it.copy(
                status = FindSessionStatus.ACTIVE,
                isPeerRinging = isRinging,
                statusMessage = null,
            )
        }
        if (wasWaiting || rssiWatcherJob?.isActive != true) {
            startFinderRssiTracking(senderId)
        }
    }

    private fun handleFindStop(senderId: String, payload: ByteArray) {
        val json = runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull()
        val reason = json?.optString("reason").orEmpty()
        val pendingReq = _incomingRequest.value
        if (pendingReq != null && pendingReq.peerId == senderId) {
            _incomingRequest.value = null
        }
        val cur = _session.value
        if (cur.peerId != senderId || cur.status == FindSessionStatus.IDLE) return

        beaconPlayer.stopRinging()
        rssiWatcherJob?.cancel()
        rssiWatcherJob = null
        if (cur.role == FindRole.FINDER) {
            connectionManager.stopRadarScanning()
        }
        val msg = when (reason) {
            "DECLINED" -> "${cur.peerName} declined the find request."
            "NOT_TRUSTED" -> "Both phones must trust each other for Find My Friend."
            else -> "${cur.peerName} stopped the Find session."
        }
        _session.update {
            it.copy(
                status = FindSessionStatus.STOPPED,
                isPeerRinging = false,
                isMyPhoneRinging = false,
                statusMessage = msg,
            )
        }
    }

    private fun startFinderRssiTracking(targetPeerId: String) {
        connectionManager.startRadarScanning()
        rssiWatcherJob?.cancel()
        val targetShortId = BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(targetPeerId))

        rssiWatcherJob = scope.launch {
            while (isActive && _session.value.status == FindSessionStatus.ACTIVE && _session.value.role == FindRole.FINDER) {
                val now = System.currentTimeMillis()
                val connected = connectionManager.connectedPeers.value.firstOrNull { it.deviceId == targetPeerId }
                val wifiPeer = connectionManager.wifiDiscoveredPeers.value.firstOrNull {
                    it.deviceId == targetPeerId || it.shortId == targetShortId
                }
                val rttMs = connectionManager.wifiPeerRttMs.value[targetPeerId]
                val ageMs = wifiPeer?.let { now - it.lastSeenAt } ?: if (connected != null) 0L else Long.MAX_VALUE
                val hasRecent = connected != null || (wifiPeer != null && ageMs <= FindFriendMath.SIGNAL_STALE_MS)
                val smoothed: Float? = if (hasRecent) {
                    rttToSignalDbm(rttMs, isDirectOrHotspot = connected?.transportMedium?.isWifiBased == true).toFloat()
                } else {
                    null
                }
                val zone = FindFriendMath.zoneForRssi(smoothed, hasRecent)
                val progress = FindFriendMath.proximityProgress(smoothed)
                val range = if (smoothed != null) {
                    RadarMath.distanceRangeFor(smoothed)
                } else {
                    RadarDistanceRange.ABOUT_20_PLUS_M
                }
                _session.update { cur ->
                    if (cur.role != FindRole.FINDER || cur.status != FindSessionStatus.ACTIVE) cur
                    else cur.copy(
                        smoothedRssi = smoothed,
                        lastSignalAtMs = wifiPeer?.lastSeenAt ?: if (connected != null) now else cur.lastSignalAtMs,
                        proximityZone = zone,
                        distanceRange = range,
                        proximityProgress = progress,
                    )
                }
                connectionManager.pulseScanForAutoReconnect()
                delay(650L)
            }
        }
    }

    private fun rttToSignalDbm(rttMs: Long?, isDirectOrHotspot: Boolean): Int {
        return when {
            rttMs == null -> if (isDirectOrHotspot) -48 else -56
            rttMs <= 12L -> -45
            rttMs <= 35L -> -54
            rttMs <= 80L -> -66
            else -> -76
        }
    }

    private suspend fun sendFindAccept(peerId: String, sessionId: String, isRinging: Boolean): Boolean {
        val payload = JSONObject().apply {
            put("sessionId", sessionId)
            put("isRinging", isRinging)
        }.toString().toByteArray(Charsets.UTF_8)
        return connectionManager.sendEncryptedPacketToPeer(
            peerDeviceId = peerId,
            type = PacketType.FIND_ACCEPT,
            payload = payload,
        )
    }

    private suspend fun sendFindStop(peerId: String, sessionId: String, reason: String) {
        val payload = JSONObject().apply {
            put("sessionId", sessionId)
            put("reason", reason)
        }.toString().toByteArray(Charsets.UTF_8)
        connectionManager.sendEncryptedPacketToPeer(
            peerDeviceId = peerId,
            type = PacketType.FIND_STOP,
            payload = payload,
        )
    }
}
