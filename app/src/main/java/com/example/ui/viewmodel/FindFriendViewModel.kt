package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entities.DeviceEntity
import com.example.radar.FindFriendSession
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class FindFriendViewModel(private val container: AppContainer) : ViewModel() {

    val session: StateFlow<FindFriendSession> = container.findFriendManager.session

    val trustedFriends: StateFlow<List<DeviceEntity>> = container.deviceRepository.trustedDevices
        .map { list -> list.filter { !it.isBlocked && !it.isOnlinePeer } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun startFind(peerDeviceId: String) {
        container.findFriendManager.startFindRequest(peerDeviceId)
    }

    fun toggleRingMyPhone() {
        container.findFriendManager.toggleRingMyPhone()
    }

    fun stopFind() {
        container.findFriendManager.stopFindSession()
    }
}
