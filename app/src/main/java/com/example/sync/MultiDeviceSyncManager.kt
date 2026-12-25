package com.example.sync

import com.example.core.DeviceIdentityManager
import com.example.data.local.NearTalkDatabase
import com.example.data.repository.AppThemeMode
import com.example.data.repository.CallHistoryRepository
import com.example.data.repository.ChatWallpaper
import com.example.data.repository.DeviceRepository
import com.example.data.repository.GroupRepository
import com.example.data.repository.MessageRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.util.AppLanguage
import com.example.util.Constants
import com.example.util.Logger
import com.example.wifi.WifiLanTransportManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import javax.crypto.spec.SecretKeySpec

enum class MultiDeviceSyncStage {
    IDLE,
    HOST_WAITING,
    CONNECTING,
    VERIFYING_PIN,
    TRANSFERRING,
    MERGING,
    COMPLETED,
    ERROR,
}

data class MultiDeviceSyncSummary(
    val remoteDeviceName: String,
    val addedMessages: Int,
    val addedDevices: Int,
    val addedGroups: Int,
    val updatedTranscripts: Int,
    val addedCalls: Int,
)

data class MultiDeviceSyncState(
    val stage: MultiDeviceSyncStage = MultiDeviceSyncStage.IDLE,
    val hostIp: String? = null,
    val hostPort: Int = Constants.MULTI_DEVICE_SYNC_TCP_PORT,
    val pin: String = "",
    val qrPayload: String = "",
    val progressFraction: Float = 0f,
    val statusDetail: String = "",
    val summary: MultiDeviceSyncSummary? = null,
    val errorMessage: String? = null,
)

class MultiDeviceSyncManager(
    private val database: NearTalkDatabase,
    private val identityManager: DeviceIdentityManager,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val deviceRepository: DeviceRepository,
    private val groupRepository: GroupRepository,
    private val messageRepository: MessageRepository,
    private val callHistoryRepository: CallHistoryRepository,
    private val wifiLanManager: WifiLanTransportManager,
    private val scope: CoroutineScope,
) {
    private val _syncState = MutableStateFlow(MultiDeviceSyncState())
    val syncState: StateFlow<MultiDeviceSyncState> = _syncState.asStateFlow()

    private var activeServerSocket: ServerSocket? = null
    private var activeClientSocket: Socket? = null
    private var activeJob: Job? = null

    fun startHostSession() {
        stopSessionInternal(resetToIdle = false)
        activeJob = scope.launch(Dispatchers.IO) {
            try {
                val profile = identityManager.currentProfile()
                val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
                val localIp = wifiLanManager.refreshLocalIp()
                val pin = SyncProtocolCodec.generateSixDigitPin()
                val salt = SyncProtocolCodec.generateSessionSalt()
                val nonceB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(salt)

                val server = runCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(Constants.MULTI_DEVICE_SYNC_TCP_PORT))
                    }
                }.getOrElse {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(0))
                    }
                }
                activeServerSocket = server
                val boundPort = server.localPort
                val advertisedHost = localIp ?: "0.0.0.0"
                val qrPayload = if (localIp != null) {
                    SyncProtocolCodec.encodeQrPayload(
                        SyncQrPairingInfo(
                            deviceId = profile.deviceId,
                            deviceName = localName,
                            hostAddress = advertisedHost,
                            tcpPort = boundPort,
                            pin = pin,
                            sessionNonce = nonceB64,
                        ),
                    )
                } else {
                    ""
                }

                _syncState.value = MultiDeviceSyncState(
                    stage = MultiDeviceSyncStage.HOST_WAITING,
                    hostIp = localIp,
                    hostPort = boundPort,
                    pin = pin,
                    qrPayload = qrPayload,
                    progressFraction = 0.1f,
                    statusDetail = if (localIp != null) {
                        "Listening on $localIp:$boundPort"
                    } else {
                        "Connect both devices to the same Wi-Fi or turn on Hotspot."
                    },
                )

                server.soTimeout = 180_000
                val client = server.accept()
                activeClientSocket = client
                handleIncomingHostClient(client, profile.deviceId, localName, pin, salt)
            } catch (e: Exception) {
                if (_syncState.value.stage != MultiDeviceSyncStage.COMPLETED &&
                    _syncState.value.stage != MultiDeviceSyncStage.IDLE
                ) {
                    Logger.w("MultiSync", "Host sync session ended", e)
                    _syncState.value = _syncState.value.copy(
                        stage = MultiDeviceSyncStage.ERROR,
                        errorMessage = e.message ?: "Host sync timed out or cancelled.",
                    )
                }
            } finally {
                runCatching { activeClientSocket?.close() }
                runCatching { activeServerSocket?.close() }
                activeClientSocket = null
                activeServerSocket = null
            }
        }
    }

    fun refreshHostedIpAndQr() {
        val current = _syncState.value
        if (current.stage != MultiDeviceSyncStage.HOST_WAITING) return
        val localIp = wifiLanManager.refreshLocalIp() ?: return
        val profile = identityManager.cachedProfile
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        val qrPayload = if (profile.deviceId.isNotBlank() && current.pin.isNotBlank()) {
            SyncProtocolCodec.encodeQrPayload(
                SyncQrPairingInfo(
                    deviceId = profile.deviceId,
                    deviceName = localName,
                    hostAddress = localIp,
                    tcpPort = current.hostPort,
                    pin = current.pin,
                    sessionNonce = "refresh",
                ),
            )
        } else {
            current.qrPayload
        }
        _syncState.value = current.copy(
            hostIp = localIp,
            qrPayload = qrPayload,
            statusDetail = "Listening on $localIp:${current.hostPort}",
        )
    }

    fun connectAndSync(
        hostIp: String,
        port: Int = Constants.MULTI_DEVICE_SYNC_TCP_PORT,
        pin: String,
        applyRemotePreferences: Boolean = true,
    ) {
        val cleanIp = hostIp.trim()
        val cleanPin = pin.trim()
        if (cleanIp.isBlank() || cleanIp == "0.0.0.0") {
            _syncState.value = MultiDeviceSyncState(
                stage = MultiDeviceSyncStage.ERROR,
                errorMessage = "Enter a valid Wi-Fi IP address for your primary device.",
            )
            return
        }
        if (!SyncProtocolCodec.isValidPin(cleanPin)) {
            _syncState.value = MultiDeviceSyncState(
                stage = MultiDeviceSyncStage.ERROR,
                errorMessage = "Enter the 6-digit sync PIN shown on your other device.",
            )
            return
        }

        stopSessionInternal(resetToIdle = false)
        activeJob = scope.launch(Dispatchers.IO) {
            val socket = Socket()
            activeClientSocket = socket
            try {
                _syncState.value = MultiDeviceSyncState(
                    stage = MultiDeviceSyncStage.CONNECTING,
                    hostIp = cleanIp,
                    hostPort = port,
                    pin = cleanPin,
                    progressFraction = 0.15f,
                    statusDetail = "Connecting to $cleanIp:$port over Wi-Fi...",
                )
                socket.tcpNoDelay = true
                socket.soTimeout = 30_000
                socket.connect(
                    InetSocketAddress(cleanIp, port),
                    Constants.WIFI_LAN_CONNECT_TIMEOUT_MS.toInt(),
                )

                val inp = DataInputStream(BufferedInputStream(socket.getInputStream()))
                val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

                val magicBytes = ByteArray(MAGIC_HEADER.size)
                inp.readFully(magicBytes)
                require(magicBytes.contentEquals(MAGIC_HEADER)) { "Target device is not running NEAR TALK sync." }

                val saltLen = inp.readUnsignedByte()
                require(saltLen in 8..64) { "Invalid sync handshake salt" }
                val salt = ByteArray(saltLen)
                inp.readFully(salt)
                val remoteDeviceId = inp.readUTF()
                val remoteDeviceName = inp.readUTF().ifBlank { "NEAR TALK Device" }

                _syncState.value = _syncState.value.copy(
                    stage = MultiDeviceSyncStage.VERIFYING_PIN,
                    progressFraction = 0.30f,
                    statusDetail = "Verifying encrypted PIN with $remoteDeviceName...",
                )

                val localProfile = identityManager.currentProfile()
                val key: SecretKeySpec = SyncProtocolCodec.deriveSessionKey(cleanPin, salt)
                val proof = SyncProtocolCodec.createAuthChallengeProof(
                    key = key,
                    clientDeviceId = localProfile.deviceId,
                    salt = salt,
                )
                out.writeInt(proof.size)
                out.write(proof)
                out.flush()

                val authStatus = inp.readUnsignedByte()
                if (authStatus != AUTH_STATUS_OK) {
                    error("Incorrect 6-digit PIN or rejected by host device.")
                }

                _syncState.value = _syncState.value.copy(
                    stage = MultiDeviceSyncStage.TRANSFERRING,
                    progressFraction = 0.50f,
                    statusDetail = "Receiving encrypted chats & backups from $remoteDeviceName...",
                )

                val hostBundleLen = inp.readInt()
                require(hostBundleLen in 17..MAX_SYNC_PAYLOAD_BYTES) { "Invalid incoming sync size" }
                val hostEncBytes = ByteArray(hostBundleLen)
                inp.readFully(hostEncBytes)
                val hostBundle = SyncProtocolCodec.decryptBundle(hostEncBytes, key)

                val localBundle = buildLocalBundle()
                val clientEncBytes = SyncProtocolCodec.encryptBundle(localBundle, key)
                out.writeInt(clientEncBytes.size)
                out.write(clientEncBytes)
                out.flush()

                _syncState.value = _syncState.value.copy(
                    stage = MultiDeviceSyncStage.MERGING,
                    progressFraction = 0.85f,
                    statusDetail = "Merging contacts, groups, messages & transcripts...",
                )

                val summary = applyIncomingBundle(
                    remoteBundle = hostBundle,
                    remoteNameFallback = remoteDeviceName,
                    applyPreferences = applyRemotePreferences,
                )

                out.writeByte(SYNC_DONE_BYTE)
                out.flush()
                runCatching { inp.readUnsignedByte() }

                _syncState.value = MultiDeviceSyncState(
                    stage = MultiDeviceSyncStage.COMPLETED,
                    hostIp = cleanIp,
                    hostPort = port,
                    progressFraction = 1f,
                    summary = summary,
                    statusDetail = "Sync complete with $remoteDeviceName",
                )
                Logger.i("MultiSync", "Client sync completed with $remoteDeviceName ($remoteDeviceId)")
            } catch (e: Exception) {
                Logger.w("MultiSync", "Client sync failed", e)
                _syncState.value = _syncState.value.copy(
                    stage = MultiDeviceSyncStage.ERROR,
                    errorMessage = e.message ?: "Could not reach second device over Wi-Fi.",
                )
            } finally {
                runCatching { socket.close() }
                activeClientSocket = null
            }
        }
    }

    fun stopSession() {
        stopSessionInternal(resetToIdle = true)
    }

    private fun stopSessionInternal(resetToIdle: Boolean) {
        activeJob?.cancel()
        activeJob = null
        runCatching { activeClientSocket?.close() }
        runCatching { activeServerSocket?.close() }
        activeClientSocket = null
        activeServerSocket = null
        if (resetToIdle) {
            _syncState.value = MultiDeviceSyncState()
        }
    }

    private suspend fun handleIncomingHostClient(
        client: Socket,
        localDeviceId: String,
        localName: String,
        pin: String,
        salt: ByteArray,
    ) {
        client.tcpNoDelay = true
        client.soTimeout = 30_000
        val inp = DataInputStream(BufferedInputStream(client.getInputStream()))
        val out = DataOutputStream(BufferedOutputStream(client.getOutputStream()))

        out.write(MAGIC_HEADER)
        out.writeByte(salt.size)
        out.write(salt)
        out.writeUTF(localDeviceId)
        out.writeUTF(localName)
        out.flush()

        _syncState.value = _syncState.value.copy(
            stage = MultiDeviceSyncStage.VERIFYING_PIN,
            progressFraction = 0.25f,
            statusDetail = "Verifying PIN from incoming device...",
        )

        val proofLen = inp.readInt()
        require(proofLen in 17..4096) { "Invalid auth proof size" }
        val proof = ByteArray(proofLen)
        inp.readFully(proof)

        val key = SyncProtocolCodec.deriveSessionKey(pin, salt)
        val verifiedClientId = SyncProtocolCodec.verifyAuthChallengeProof(key, proof, salt)
        if (verifiedClientId == null) {
            out.writeByte(AUTH_STATUS_FAIL)
            out.flush()
            error("Connected device entered an incorrect 6-digit PIN.")
        }
        out.writeByte(AUTH_STATUS_OK)
        out.flush()

        _syncState.value = _syncState.value.copy(
            stage = MultiDeviceSyncStage.TRANSFERRING,
            progressFraction = 0.50f,
            statusDetail = "Transferring encrypted history...",
        )

        val localBundle = buildLocalBundle()
        val hostEnc = SyncProtocolCodec.encryptBundle(localBundle, key)
        out.writeInt(hostEnc.size)
        out.write(hostEnc)
        out.flush()

        val clientLen = inp.readInt()
        require(clientLen in 17..MAX_SYNC_PAYLOAD_BYTES) { "Invalid incoming client bundle size" }
        val clientEnc = ByteArray(clientLen)
        inp.readFully(clientEnc)
        val clientBundle = SyncProtocolCodec.decryptBundle(clientEnc, key)

        _syncState.value = _syncState.value.copy(
            stage = MultiDeviceSyncStage.MERGING,
            progressFraction = 0.85f,
            statusDetail = "Merging records from ${clientBundle.sourceDeviceName}...",
        )

        val summary = applyIncomingBundle(
            remoteBundle = clientBundle,
            remoteNameFallback = clientBundle.sourceDeviceName.ifBlank { "Second Device" },
            applyPreferences = false,
        )

        runCatching { inp.readUnsignedByte() }
        out.writeByte(SYNC_DONE_BYTE)
        out.flush()

        _syncState.value = MultiDeviceSyncState(
            stage = MultiDeviceSyncStage.COMPLETED,
            hostIp = _syncState.value.hostIp,
            hostPort = _syncState.value.hostPort,
            progressFraction = 1f,
            summary = summary,
            statusDetail = "Synced with ${summary.remoteDeviceName}",
        )
    }

    private suspend fun buildLocalBundle(): MultiDeviceSyncBundle = withContext(Dispatchers.IO) {
        val profile = userPreferencesRepository.userProfile.first()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }
        val localName = profile.displayName.ifBlank { identityManager.defaultDeviceName() }
        MultiDeviceSyncBundle(
            exportedAt = System.currentTimeMillis(),
            sourceDeviceId = localId,
            sourceDeviceName = localName,
            displayName = profile.displayName,
            deviceNickname = profile.deviceNickname,
            languageCode = profile.appLanguage.name,
            themeModeName = profile.themeMode.name,
            chatWallpaperName = profile.chatWallpaper.name,
            autoAcceptTrusted = profile.autoAcceptTrusted,
            autoReconnectBoost = profile.autoReconnectBoost,
            notificationsEnabled = profile.notificationsEnabled,
            readReceiptsEnabled = profile.readReceiptsEnabled,
            proximityAlertEnabled = profile.proximityAlertEnabled,
            autoAcceptFindRequests = profile.autoAcceptFindRequests,
            disappearTimers = profile.conversationDisappearTimers,
            devices = deviceRepository.getAllDevicesSnapshot(),
            groups = groupRepository.getAllGroupsSnapshot(),
            messages = messageRepository.getAllMessages(),
            transcripts = database.transcriptDao().getAllTranscripts(),
            calls = callHistoryRepository.getAllCallsSnapshot(),
        )
    }

    private suspend fun applyIncomingBundle(
        remoteBundle: MultiDeviceSyncBundle,
        remoteNameFallback: String,
        applyPreferences: Boolean,
    ): MultiDeviceSyncSummary = withContext(Dispatchers.IO) {
        val profile = userPreferencesRepository.userProfile.first()
        val localId = profile.deviceId.ifBlank { identityManager.ensureDeviceId() }

        val plan = SyncMergePlanner.planMerge(
            localDevices = deviceRepository.getAllDevicesSnapshot(),
            localGroups = groupRepository.getAllGroupsSnapshot(),
            localMessages = messageRepository.getAllMessages(),
            localTranscripts = database.transcriptDao().getAllTranscripts(),
            localCalls = callHistoryRepository.getAllCallsSnapshot(),
            remoteBundle = remoteBundle,
            localDeviceId = localId,
        )

        if (plan.mergedDevices.isNotEmpty()) {
            deviceRepository.restoreDevices(plan.mergedDevices)
        }
        if (plan.mergedGroups.isNotEmpty()) {
            groupRepository.restoreGroups(plan.mergedGroups)
        }
        if (plan.newOrUpdatedMessages.isNotEmpty()) {
            messageRepository.insertAll(plan.newOrUpdatedMessages)
        }
        if (plan.mergedTranscripts.isNotEmpty()) {
            database.transcriptDao().upsertAll(plan.mergedTranscripts)
        }
        if (plan.newCalls.isNotEmpty()) {
            callHistoryRepository.restoreCalls(plan.newCalls)
        }

        if (applyPreferences) {
            val lang = runCatching { AppLanguage.valueOf(remoteBundle.languageCode) }
                .getOrDefault(profile.appLanguage)
            val theme = runCatching { AppThemeMode.valueOf(remoteBundle.themeModeName) }
                .getOrDefault(profile.themeMode)
            val wall = runCatching { ChatWallpaper.valueOf(remoteBundle.chatWallpaperName) }
                .getOrDefault(profile.chatWallpaper)
            val mergedDisappear = profile.conversationDisappearTimers + remoteBundle.disappearTimers
            userPreferencesRepository.applyRestoredPreferences(
                displayName = remoteBundle.displayName,
                deviceNickname = remoteBundle.deviceNickname,
                language = lang,
                themeMode = theme,
                chatWallpaper = wall,
                autoAcceptTrusted = remoteBundle.autoAcceptTrusted,
                autoReconnectBoost = remoteBundle.autoReconnectBoost,
                notificationsEnabled = remoteBundle.notificationsEnabled,
                readReceiptsEnabled = remoteBundle.readReceiptsEnabled,
                proximityAlertEnabled = remoteBundle.proximityAlertEnabled,
                disappearMap = mergedDisappear,
                autoAcceptFindRequests = remoteBundle.autoAcceptFindRequests,
            )
        }

        MultiDeviceSyncSummary(
            remoteDeviceName = remoteBundle.sourceDeviceName.ifBlank { remoteNameFallback },
            addedMessages = plan.addedMessagesCount,
            addedDevices = plan.addedDevicesCount,
            addedGroups = plan.addedGroupsCount,
            updatedTranscripts = plan.updatedTranscriptsCount,
            addedCalls = plan.addedCallsCount,
        )
    }

    companion object {
        private val MAGIC_HEADER = "NTSYNC1".toByteArray(Charsets.US_ASCII)
        private const val AUTH_STATUS_FAIL = 0
        private const val AUTH_STATUS_OK = 1
        private const val SYNC_DONE_BYTE = 1
        private const val MAX_SYNC_PAYLOAD_BYTES = 64 * 1024 * 1024
    }
}
