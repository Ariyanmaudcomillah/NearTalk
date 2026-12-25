package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.watch.WatchPlaybackCommand
import com.example.watch.WatchSessionState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class WatchTogetherViewModel(private val container: AppContainer) : ViewModel() {
    val session: StateFlow<WatchSessionState> = container.watchTogetherManager.session
    val playbackCommands: SharedFlow<WatchPlaybackCommand> = container.watchTogetherManager.playbackCommands

    fun openForPeer(peerId: String) {
        viewModelScope.launch {
            container.watchTogetherManager.openSessionForPeer(peerId)
        }
    }

    fun refreshWifiStatus(peerId: String) {
        container.watchTogetherManager.refreshWifiStatus(peerId)
    }

    fun startHotspotBoost() {
        container.connectionManager.startHotspotBoost()
    }

    fun hasHotspotPermissions(): Boolean = container.permissionManager.hasHotspotPermissions()

    fun requiredHotspotPermissions(): List<String> = container.permissionManager.requiredHotspotPermissions()

    fun startHostingVideo(peerId: String, videoUri: Uri) {
        container.watchTogetherManager.startHostingVideo(peerId, videoUri)
    }

    fun sendPlaybackState(isPlaying: Boolean, positionMs: Long) {
        container.watchTogetherManager.sendPlaybackState(isPlaying, positionMs)
    }

    fun evaluateDrift(currentPosMs: Long, durationMs: Long): Long? =
        container.watchTogetherManager.evaluateDriftAndReport(currentPosMs, durationMs)

    fun sendReaction(emoji: String) {
        container.watchTogetherManager.sendReaction(emoji)
    }

    fun endSession() {
        container.watchTogetherManager.endSession(notifyPeer = true)
    }
}
