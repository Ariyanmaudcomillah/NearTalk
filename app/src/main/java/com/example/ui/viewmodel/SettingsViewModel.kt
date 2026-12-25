package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.WifiDirectState
import com.example.core.BluetoothHardwareStatus
import com.example.data.local.entities.DeviceEntity
import com.example.data.repository.AppThemeMode
import com.example.data.repository.ChatWallpaper
import com.example.data.repository.UserProfile
import com.example.sync.MultiDeviceSyncState
import com.example.sync.SyncProtocolCodec
import com.example.util.AppLanguage
import com.example.util.BackupCryptoUtils
import com.example.util.BackupPreviewSummary
import com.example.util.NearTalkBackupPayload
import com.example.util.PinLockUtils
import com.example.util.QrPairingUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingBackupRestore(
    val sourceUri: Uri,
    val password: String,
    val summary: BackupPreviewSummary,
    val payload: NearTalkBackupPayload,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val userProfile: StateFlow<UserProfile> = container.identityManager.userProfile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserProfile())

    val trustedDevices: StateFlow<List<DeviceEntity>> = container.deviceRepository.trustedDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val blockedDevices: StateFlow<List<DeviceEntity>> = container.deviceRepository.blockedDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val localFingerprint: String = container.securityManager.getLocalFingerprint()

    val localQrPayload: StateFlow<String> = combine(
        container.identityManager.userProfile,
        container.wifiLanManager.localWifiIp,
        container.wifiLanManager.localHotspotInfo,
        container.connectionManager.wifiDirectState,
    ) { profile, wifiIp, hs, p2p ->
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

    val syncState: StateFlow<MultiDeviceSyncState> = container.multiDeviceSyncManager.syncState
    val localWifiIp: StateFlow<String?> = container.wifiLanManager.localWifiIp
    val localHotspotInfo: StateFlow<LocalHotspotInfo> = container.wifiLanManager.localHotspotInfo
    val wifiDirectState: StateFlow<WifiDirectState> = container.connectionManager.wifiDirectState
    val bluetoothHardware: StateFlow<BluetoothHardwareStatus> = container.bluetoothManager.hardwareStatus
    val connectedPeers: StateFlow<List<ConnectedPeer>> = container.connectionManager.connectedPeers

    private val _qrStatusMessage = MutableStateFlow<String?>(null)
    val qrStatusMessage: StateFlow<String?> = _qrStatusMessage.asStateFlow()

    private val _backupStatusMessage = MutableStateFlow<String?>(null)
    val backupStatusMessage: StateFlow<String?> = _backupStatusMessage.asStateFlow()

    private val _pendingBackupRestore = MutableStateFlow<PendingBackupRestore?>(null)
    val pendingBackupRestore: StateFlow<PendingBackupRestore?> = _pendingBackupRestore.asStateFlow()

    fun setAutoAcceptTrusted(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setAutoAcceptTrusted(enabled) }
    }

    fun setAutoReconnectBoost(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setAutoReconnectBoost(enabled) }
    }

    fun setAllowHotspotDirectConnection(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setAllowHotspotDirectConnection(enabled) }
    }

    fun setAllowWifiLanConnection(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setAllowWifiLanConnection(enabled) }
    }

    fun setAllowBluetoothConnection(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setAllowBluetoothConnection(enabled) }
    }

    fun hasHotspotPermissions(): Boolean = container.permissionManager.hasHotspotPermissions()
    fun requiredHotspotPermissions(): List<String> = container.permissionManager.requiredHotspotPermissions()
    fun startAppHotspot() = container.connectionManager.startLocalOnlyHotspot()
    fun stopAppHotspot() = container.connectionManager.stopLocalOnlyHotspot()
    fun createWifiDirectGroup() = container.connectionManager.createWifiDirectGroup()
    fun startWifiDirectDiscovery() = container.connectionManager.startWifiDirectDiscovery()
    fun disconnectWifiDirect() = container.connectionManager.disconnectWifiDirect()

    fun refreshConnectionHardware() {
        container.bluetoothManager.refreshStatus()
        container.wifiLanManager.refreshLocalIp()
        container.connectionManager.startListeningAndAdvertising()
        container.connectionManager.pulseWifiDiscovery(includeSubnetSweep = true)
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setNotificationsEnabled(enabled) }
    }

    fun setReadReceiptsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setReadReceiptsEnabled(enabled) }
    }

    fun setProximityAlertEnabled(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setProximityAlertEnabled(enabled) }
    }

    fun setAutoAcceptFindRequests(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setAutoAcceptFindRequests(enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { container.userPreferencesRepository.setThemeMode(mode) }
    }

    fun setChatWallpaper(wallpaper: ChatWallpaper) {
        viewModelScope.launch { container.userPreferencesRepository.setChatWallpaper(wallpaper) }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch { container.userPreferencesRepository.setAppLanguage(language) }
    }

    fun setCustomRingtone(uri: String?, title: String?) {
        viewModelScope.launch { container.userPreferencesRepository.setCustomRingtone(uri, title) }
    }

    fun enableAppLockPin(pin: String): Boolean {
        if (!PinLockUtils.isValidPinFormat(pin)) return false
        val salt = PinLockUtils.generateSalt()
        val hash = PinLockUtils.hashPin(pin, salt)
        viewModelScope.launch {
            container.userPreferencesRepository.configureAppLockPin(
                enabled = true,
                pinHash = hash,
                pinSalt = salt,
            )
        }
        return true
    }

    fun disableAppLockPin() {
        viewModelScope.launch {
            container.userPreferencesRepository.configureAppLockPin(
                enabled = false,
                pinHash = "",
                pinSalt = "",
            )
        }
    }

    fun setUseDeviceBiometric(enabled: Boolean) {
        viewModelScope.launch { container.userPreferencesRepository.setUseDeviceBiometric(enabled) }
    }

    fun exportEncryptedBackup(destUri: Uri, password: String) {
        if (password.length < 4) {
            _backupStatusMessage.value = "Password must be at least 4 characters."
            return
        }
        viewModelScope.launch {
            runCatching {
                val payload = withContext(Dispatchers.IO) {
                    val profile = container.userPreferencesRepository.userProfile.first()
                    NearTalkBackupPayload(
                        exportedAt = System.currentTimeMillis(),
                        profile = profile,
                        devices = container.deviceRepository.getAllDevicesSnapshot(),
                        groups = container.groupRepository.getAllGroupsSnapshot(),
                        messages = container.messageRepository.getAllMessages(),
                        calls = container.callHistoryRepository.getAllCallsSnapshot(),
                        transcripts = container.database.transcriptDao().getAllTranscripts(),
                    )
                }
                val encrypted = withContext(Dispatchers.Default) {
                    BackupCryptoUtils.encryptBackup(payload, password)
                }
                withContext(Dispatchers.IO) {
                    container.appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        out.write(encrypted)
                    } ?: error("Cannot write to selected file")
                }
                val msgCount = payload.messages.size
                val grpCount = payload.groups.size
                val friendCount = payload.devices.size
                val trCount = payload.transcripts.size
                _backupStatusMessage.value =
                    "Encrypted backup saved ($msgCount messages, $grpCount groups, $trCount transcripts, $friendCount contacts)."
            }.onFailure { err ->
                _backupStatusMessage.value = "Export failed: ${err.message ?: "Unknown error"}"
            }
        }
    }

    fun inspectRestoreBackup(sourceUri: Uri, password: String) {
        if (password.length < 4) {
            _backupStatusMessage.value = "Enter the backup password."
            return
        }
        viewModelScope.launch {
            runCatching {
                val rawBytes = withContext(Dispatchers.IO) {
                    container.appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                        ?: error("Cannot read selected backup file")
                }
                val (summary, payload) = withContext(Dispatchers.Default) {
                    val sum = BackupCryptoUtils.inspectBackup(rawBytes, password)
                    val decrypted = BackupCryptoUtils.decryptBackup(rawBytes, password)
                    sum to decrypted
                }
                _pendingBackupRestore.value = PendingBackupRestore(
                    sourceUri = sourceUri,
                    password = password,
                    summary = summary,
                    payload = payload,
                )
            }.onFailure {
                _backupStatusMessage.value = "Restore failed: wrong password or corrupted .neartalk file."
            }
        }
    }

    fun confirmPendingRestore() {
        val pending = _pendingBackupRestore.value ?: return
        _pendingBackupRestore.value = null
        viewModelScope.launch {
            runCatching {
                applyBackupPayload(pending.payload)
                _backupStatusMessage.value =
                    "Restored ${pending.payload.messages.size} messages, ${pending.payload.groups.size} groups & ${pending.payload.transcripts.size} transcripts offline!"
            }.onFailure { err ->
                _backupStatusMessage.value = "Restore failed: ${err.message ?: "Unknown error"}"
            }
        }
    }

    fun dismissBackupPreview() {
        _pendingBackupRestore.value = null
    }

    fun importEncryptedBackup(sourceUri: Uri, password: String) {
        if (password.length < 4) {
            _backupStatusMessage.value = "Enter the backup password."
            return
        }
        viewModelScope.launch {
            runCatching {
                val rawBytes = withContext(Dispatchers.IO) {
                    container.appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                        ?: error("Cannot read selected backup file")
                }
                val payload = withContext(Dispatchers.Default) {
                    BackupCryptoUtils.decryptBackup(rawBytes, password)
                }
                applyBackupPayload(payload)
                _backupStatusMessage.value =
                    "Restored ${payload.messages.size} messages, ${payload.groups.size} groups & ${payload.devices.size} contacts offline!"
            }.onFailure {
                _backupStatusMessage.value = "Restore failed: wrong password or corrupted .neartalk file."
            }
        }
    }

    private suspend fun applyBackupPayload(payload: NearTalkBackupPayload) {
        withContext(Dispatchers.IO) {
            container.deviceRepository.restoreDevices(payload.devices)
            container.groupRepository.restoreGroups(payload.groups)
            container.messageRepository.insertAll(payload.messages)
            if (payload.transcripts.isNotEmpty()) {
                container.database.transcriptDao().upsertAll(payload.transcripts)
            }
            container.callHistoryRepository.restoreCalls(payload.calls)
            container.userPreferencesRepository.applyRestoredPreferences(
                displayName = payload.profile.displayName,
                deviceNickname = payload.profile.deviceNickname,
                language = payload.profile.appLanguage,
                themeMode = payload.profile.themeMode,
                chatWallpaper = payload.profile.chatWallpaper,
                autoAcceptTrusted = payload.profile.autoAcceptTrusted,
                autoReconnectBoost = payload.profile.autoReconnectBoost,
                notificationsEnabled = payload.profile.notificationsEnabled,
                readReceiptsEnabled = payload.profile.readReceiptsEnabled,
                proximityAlertEnabled = payload.profile.proximityAlertEnabled,
                disappearMap = payload.profile.conversationDisappearTimers,
                autoAcceptFindRequests = payload.profile.autoAcceptFindRequests,
            )
        }
    }

    fun clearBackupStatus() {
        _backupStatusMessage.value = null
    }

    fun startSyncHostSession() {
        container.wifiLanManager.refreshLocalIp()
        container.multiDeviceSyncManager.startHostSession()
    }

    fun refreshSyncHostQr() {
        container.wifiLanManager.refreshLocalIp()
        container.multiDeviceSyncManager.refreshHostedIpAndQr()
    }

    fun startHotspotForSync() {
        container.wifiLanManager.startLocalOnlyHotspot()
    }

    fun connectAndSync(
        hostIp: String,
        port: Int,
        pin: String,
        applyRemotePreferences: Boolean,
    ) {
        container.multiDeviceSyncManager.connectAndSync(
            hostIp = hostIp,
            port = port,
            pin = pin,
            applyRemotePreferences = applyRemotePreferences,
        )
    }

    fun pairAndSyncFromQr(rawQr: String, applyRemotePreferences: Boolean): Boolean {
        val parsed = SyncProtocolCodec.parseQrPayload(rawQr) ?: return false
        container.multiDeviceSyncManager.connectAndSync(
            hostIp = parsed.hostAddress,
            port = parsed.tcpPort,
            pin = parsed.pin,
            applyRemotePreferences = applyRemotePreferences,
        )
        return true
    }

    fun stopSyncSession() {
        container.multiDeviceSyncManager.stopSession()
    }

    fun removeTrust(deviceId: String) {
        viewModelScope.launch { container.deviceRepository.setTrusted(deviceId, false) }
    }

    fun unblockDevice(deviceId: String) {
        viewModelScope.launch { container.deviceRepository.setBlocked(deviceId, false) }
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

    override fun onCleared() {
        container.multiDeviceSyncManager.stopSession()
        super.onCleared()
    }
}
