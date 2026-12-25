package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.location.GpsReading
import com.example.location.LiveLocationSessionState
import com.example.location.LocationPinCodec
import com.example.location.LocationPinPayload
import com.example.location.LocationShareManager
import com.example.messaging.Message
import com.example.messaging.toDomain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class LocationViewModel(private val container: AppContainer) : ViewModel() {
    private val peerIdFlow = MutableStateFlow<String?>(null)
    private val messageIdFlow = MutableStateFlow<String?>(null)

    val currentGps: StateFlow<GpsReading?> = container.locationShareManager.currentGps
    val compassAzimuthDeg: StateFlow<Float?> = container.locationShareManager.compassAzimuthDeg
    val hasCompassSensor: StateFlow<Boolean> = container.locationShareManager.hasCompassSensor
    val isGpsEnabled: StateFlow<Boolean> = container.locationShareManager.isGpsEnabled
    val liveSession: StateFlow<LiveLocationSessionState> = container.locationShareManager.liveSession

    val peerName: StateFlow<String> = peerIdFlow
        .filterNotNull()
        .flatMapLatest { id -> container.deviceRepository.observeDevice(id) }
        .map { it?.displayName ?: "Friend" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "Friend")

    val viewedPinMessage: StateFlow<Pair<Message, LocationPinPayload>?> = combineFlows()

    private fun combineFlows(): StateFlow<Pair<Message, LocationPinPayload>?> =
        peerIdFlow
            .filterNotNull()
            .flatMapLatest { convId ->
                container.messageRepository.observeMessages(convId).map { list ->
                    val targetId = messageIdFlow.value
                    val msg = list.firstOrNull { it.id == targetId }?.toDomain() ?: return@map null
                    val pin = LocationPinCodec.decode(msg.content) ?: return@map null
                    msg to pin
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun open(peerId: String, messageId: String?) {
        peerIdFlow.value = peerId
        messageIdFlow.value = messageId?.takeIf { it.isNotBlank() }
        container.locationShareManager.isLocationProviderEnabled()
    }

    fun hasLocationPermission(): Boolean = container.permissionManager.hasLocationPermission()

    fun requiredLocationPermissions(): Array<String> =
        container.permissionManager.requiredLocationPermissions().toTypedArray()

    fun isNetworkConnected(): Boolean = container.locationShareManager.isNetworkConnected()

    fun isLocationProviderEnabled(): Boolean = container.locationShareManager.isLocationProviderEnabled()

    fun getCachedTileBytes(): Long = container.locationShareManager.getCachedTileBytes()

    fun startGpsIfPermitted() {
        if (hasLocationPermission()) {
            container.locationShareManager.startGpsTracking()
        }
    }

    fun stopGpsTracking() {
        container.locationShareManager.stopGpsTracking()
    }

    fun startCompass() {
        container.locationShareManager.startCompass()
    }

    fun stopCompass() {
        container.locationShareManager.stopCompass()
    }

    fun sendLocationPin(
        latitude: Double,
        longitude: Double,
        label: String,
        enableLive15Min: Boolean,
        onSent: () -> Unit,
    ) {
        val convId = peerIdFlow.value ?: return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val messageId = UUID.randomUUID().toString()
            val expiresAt = if (enableLive15Min) now + LocationShareManager.LIVE_DURATION_MS else 0L
            val cleanLabel = label.trim().ifBlank { "Pinned Location" }
            val pin = LocationPinPayload(
                latitude = latitude,
                longitude = longitude,
                label = cleanLabel,
                timestamp = now,
                isLive = enableLive15Min,
                expiresAt = expiresAt,
                liveSessionId = if (enableLive15Min) messageId else "",
            )
            container.messageManager.sendLocationPinMessage(
                conversationId = convId,
                pin = pin,
                messageIdOverride = messageId,
            )
            if (enableLive15Min) {
                container.locationShareManager.startLiveSession(
                    messageId = messageId,
                    conversationId = convId,
                    label = cleanLabel,
                    initialLat = latitude,
                    initialLng = longitude,
                    expiresAtMs = expiresAt,
                )
            }
            onSent()
        }
    }

    fun stopLiveLocation() {
        container.locationShareManager.stopLiveSession(expired = false)
    }

    override fun onCleared() {
        container.locationShareManager.stopGpsTracking()
        container.locationShareManager.stopCompass()
        super.onCleared()
    }
}
