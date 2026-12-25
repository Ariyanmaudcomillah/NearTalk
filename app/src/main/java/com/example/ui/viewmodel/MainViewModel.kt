package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.ImageProxy
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.audio.ActiveCallInfo
import com.example.audio.WalkieSpeakerInfo
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.IncomingConnectionRequest
import com.example.core.BluetoothHardwareStatus
import com.example.core.PermissionRequirement
import com.example.data.local.entities.DeviceEntity
import com.example.data.repository.UserProfile
import com.example.util.AppLanguage
import com.example.util.PinLockUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val rawUserProfile: StateFlow<UserProfile?> = container.identityManager.userProfile
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val isProfileLoaded: StateFlow<Boolean> = rawUserProfile
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val userProfile: StateFlow<UserProfile> = rawUserProfile
        .map { it ?: UserProfile() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserProfile())

    val bluetoothHardware: StateFlow<BluetoothHardwareStatus> =
        container.bluetoothManager.hardwareStatus

    val connectionState: StateFlow<ConnectionState> = container.connectionManager.connectionState
    val connectedPeer: StateFlow<ConnectedPeer?> = container.connectionManager.connectedPeer
    val connectedPeers: StateFlow<List<ConnectedPeer>> = container.connectionManager.connectedPeers
    val savedDevices: StateFlow<List<DeviceEntity>> = container.deviceRepository.allDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val incomingRequest: StateFlow<IncomingConnectionRequest?> = container.connectionManager.incomingRequest
    val connectionError: StateFlow<String?> = container.connectionManager.errorMessage
    val callInfo: StateFlow<ActiveCallInfo> = container.callManager.callInfo
    val micLevel: StateFlow<Float> = container.callManager.micLevel
    val remoteVideoFrame: StateFlow<Bitmap?> = container.callManager.remoteVideoFrame
    val localFilteredFrame: StateFlow<Bitmap?> = container.callManager.localFilteredFrame
    val activeVideoFilter: StateFlow<com.example.audio.VideoFilterMode> = container.callManager.activeVideoFilter

    val nearbyArrivalBanner: StateFlow<String?> = container.connectionManager.nearbyArrivalBanner
    val activeWalkieSpeaker: StateFlow<WalkieSpeakerInfo?> = container.groupAudioEngine.activeWalkieSpeaker
    val incomingFindRequest: StateFlow<com.example.radar.IncomingFindRequest?> = container.findFriendManager.incomingRequest
    val findSession: StateFlow<com.example.radar.FindFriendSession> = container.findFriendManager.session
    val watchSession: StateFlow<com.example.watch.WatchSessionState> = container.watchTogetherManager.session
    val incomingWatchInvite = container.watchTogetherManager.incomingSessionInvite
    val incomingFastShareRequest: StateFlow<com.example.messaging.IncomingTransferRequest?> =
        container.messageManager.fastShareManager.incomingTransferRequest
    val liveLocationSession: StateFlow<com.example.location.LiveLocationSessionState> =
        container.locationShareManager.liveSession

    private val _permissionBreakdown = MutableStateFlow(container.permissionManager.getPermissionBreakdown())
    val permissionBreakdown: StateFlow<List<PermissionRequirement>> = _permissionBreakdown.asStateFlow()

    private val _hasAllPermissions = MutableStateFlow(container.permissionManager.missingPermissions().isEmpty())
    val hasAllPermissions: StateFlow<Boolean> = _hasAllPermissions.asStateFlow()

    init {
        viewModelScope.launch {
            container.identityManager.ensureDeviceId()
        }
    }

    fun refreshPermissionsAndBluetooth() {
        container.bluetoothManager.refreshStatus()
        _permissionBreakdown.value = container.permissionManager.getPermissionBreakdown()
        _hasAllPermissions.value = container.permissionManager.missingPermissions().isEmpty()
    }

    fun missingPermissions(): List<String> = container.permissionManager.missingPermissions()

    fun missingBluetoothPermissions(): List<String> = container.permissionManager.missingBluetoothPermissions()

    fun hasBluetoothPermissions(): Boolean = container.permissionManager.hasBluetoothPermissions()

    fun hasAudioPermission(): Boolean = container.permissionManager.hasRecordAudioPermission()

    fun hasCameraPermission(): Boolean = container.permissionManager.hasCameraPermission()

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            container.userPreferencesRepository.setAppLanguage(language)
        }
    }

    fun saveProfile(
        displayName: String,
        deviceNickname: String,
        pickedUri: Uri?,
        removePhoto: Boolean = false,
        onSaved: () -> Unit = {},
    ) {
        viewModelScope.launch {
            container.identityManager.saveProfile(
                displayName = displayName,
                deviceNickname = deviceNickname,
                pickedPhotoUri = pickedUri,
                removeExistingPhoto = removePhoto,
                markOnboardingComplete = true,
            )
            onSaved()
        }
    }

    fun startBluetoothAdvertisingAndServer() {
        container.connectionManager.startListeningAndAdvertising()
    }

    fun respondToConnectionRequest(accept: Boolean) {
        container.connectionManager.respondToIncomingRequest(accept)
    }

    fun respondToFindRequest(accept: Boolean) {
        container.findFriendManager.respondToIncomingRequest(accept)
    }

    fun acceptCall() = container.callManager.acceptIncomingCall()

    fun rejectCall() = container.callManager.rejectIncomingCall()

    fun endCall() = container.callManager.endCall()

    fun toggleMute() = container.callManager.toggleMute()

    fun toggleSpeaker() = container.callManager.toggleSpeaker()

    fun toggleCamera() = container.callManager.toggleCamera()

    fun flipCamera() = container.callManager.flipCamera()

    fun setVideoFilter(mode: com.example.audio.VideoFilterMode) = container.callManager.setVideoFilter(mode)

    fun analyzeCameraFrame(imageProxy: ImageProxy) = container.callManager.analyzeCameraFrame(imageProxy)

    fun resetEndedCall() = container.callManager.resetToIdle()

    fun disconnectPeer(peerDeviceId: String? = null) =
        container.connectionManager.disconnect(peerDeviceId = peerDeviceId)

    fun connectToSavedDevice(device: DeviceEntity): Boolean =
        container.connectionManager.connectToSavedDevice(device)

    fun clearError() = container.connectionManager.clearError()

    fun clearMessageNotification(peerDeviceId: String) =
        container.notificationHelper.clearMessageNotification(peerDeviceId)

    fun startVoiceCall(targetPeerId: String? = null): Boolean =
        container.callManager.startOutgoingCall(targetPeerId = targetPeerId, isVideo = false)

    fun startVideoCall(targetPeerId: String? = null): Boolean =
        container.callManager.startOutgoingCall(targetPeerId = targetPeerId, isVideo = true)

    fun clearNearbyArrivalBanner() = container.connectionManager.clearNearbyArrivalBanner()

    fun respondToIncomingFastShare(transferId: String, accept: Boolean) =
        container.messageManager.fastShareManager.respondToIncomingTransfer(transferId, accept)

    fun hasActiveFastShareTransfer(): Boolean =
        container.fastShareOrchestrator.state.value.isBatchRunning ||
            container.messageManager.fastShareManager.transferStats.value.isNotEmpty()

    fun stopLiveLocationSharing() = container.locationShareManager.stopLiveSession()

    fun verifyAppPin(pin: String): Boolean {
        val profile = userProfile.value
        return PinLockUtils.verifyPin(pin, profile.appLockPinHash, profile.appLockPinSalt)
    }
}
