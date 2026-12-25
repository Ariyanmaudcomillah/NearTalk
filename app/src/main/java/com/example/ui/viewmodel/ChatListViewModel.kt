package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bluetooth.ConnectionState
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.MessageStatus
import com.example.messaging.PeerStatusItem
import com.example.util.Constants
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ConversationItemUi(
    val peerDeviceId: String,
    val displayName: String,
    val profileImage: String?,
    val lastMessage: String,
    val lastTimestamp: Long,
    val lastStatus: MessageStatus,
    val lastIsOutgoing: Boolean,
    val unreadCount: Int,
    val isConnected: Boolean,
    val isTrusted: Boolean,
    val isGroup: Boolean = false,
    val isMuted: Boolean = false,
    val isArchived: Boolean = false,
    val isHidden: Boolean = false,
    val meshHops: Int = 0,
    val isConnecting: Boolean = false,
    val isNearbyWifi: Boolean = false,
)

data class GroupRoomUi(
    val roomId: String,
    val conversationId: String,
    val roomName: String,
    val isMeshPublic: Boolean,
    val lastMessage: String,
    val lastTimestamp: Long,
    val unreadCount: Int,
)

class ChatListViewModel(private val container: AppContainer) : ViewModel() {
    val connectedPeers: StateFlow<List<com.example.bluetooth.ConnectedPeer>> =
        container.connectionManager.connectedPeers

    val meshReachablePeers: StateFlow<Map<String, com.example.core.MeshPeerRoute>> =
        container.connectionManager.meshReachablePeers

    val statuses: StateFlow<List<PeerStatusItem>> = container.messageManager.statuses

    val conversations: StateFlow<List<ConversationItemUi>> = combine(
        container.messageManager.conversationSummaries,
        container.deviceRepository.allDevices,
        container.messageManager.allGroups,
        container.connectionManager.connectedPeers,
        container.connectionManager.connectionState,
        container.identityManager.userProfile,
        container.connectionManager.meshReachablePeers,
        container.connectionManager.wifiDiscoveredPeers,
        container.connectionManager.connectingPeerIds,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val summaries = arr[0] as List<com.example.data.local.ConversationSummaryRow>
        @Suppress("UNCHECKED_CAST")
        val devices = arr[1] as List<DeviceEntity>
        @Suppress("UNCHECKED_CAST")
        val groups = arr[2] as List<com.example.data.local.entities.GroupRoomEntity>
        @Suppress("UNCHECKED_CAST")
        val activePeers = arr[3] as List<com.example.bluetooth.ConnectedPeer>
        val connState = arr[4] as ConnectionState
        val profile = arr[5] as com.example.data.repository.UserProfile
        @Suppress("UNCHECKED_CAST")
        val meshMap = arr[6] as Map<String, com.example.core.MeshPeerRoute>
        @Suppress("UNCHECKED_CAST")
        val wifiPeers = arr[7] as List<com.example.bluetooth.WifiDiscoveredPeer>
        @Suppress("UNCHECKED_CAST")
        val connectingIds = arr[8] as Set<String>

        val deviceMap = devices.associateBy { it.id }
        val activePeerMap = activePeers.associateBy { it.deviceId }
        val wifiPeerIds = wifiPeers.map { it.deviceId }.toSet()
        val groupMap = groups.associateBy { "${Constants.GROUP_CONVERSATION_PREFIX}${it.roomId}" }
        summaries.mapNotNull { row ->
            val group = groupMap[row.conversationId]
            val isGroup = group != null || row.conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
            val device = if (isGroup) null else deviceMap[row.conversationId]
            val isLegacyOnline = row.conversationId.startsWith(DeviceEntity.ONLINE_PEER_PREFIX) || device?.isOnlinePeer == true
            if (isLegacyOnline) return@mapNotNull null

            val activePeer = activePeerMap[row.conversationId]
            val meshRoute = if (isGroup || activePeer != null) null else meshMap[row.conversationId]
            val isConnected = if (isGroup) {
                activePeers.isNotEmpty() || connState == ConnectionState.CONNECTED
            } else {
                activePeer != null
            }
            ConversationItemUi(
                peerDeviceId = row.conversationId,
                displayName = group?.roomName
                    ?: device?.displayName
                    ?: activePeer?.displayName
                    ?: meshRoute?.displayName
                    ?: if (isGroup) Constants.MESH_PUBLIC_ROOM_NAME else "NEAR TALK User",
                profileImage = device?.profileImage,
                lastMessage = row.lastMessage,
                lastTimestamp = row.lastTimestamp,
                lastStatus = row.lastStatus,
                lastIsOutgoing = row.lastIsOutgoing,
                unreadCount = row.unreadCount,
                isConnected = isConnected,
                isTrusted = device?.isTrusted == true,
                isGroup = isGroup,
                isMuted = row.conversationId in profile.mutedConversations,
                isArchived = row.conversationId in profile.archivedConversations,
                isHidden = row.conversationId in profile.hiddenConversations,
                meshHops = meshRoute?.hopCount ?: 0,
                isConnecting = !isGroup && !isConnected && row.conversationId in connectingIds,
                isNearbyWifi = !isGroup && !isConnected && row.conversationId in wifiPeerIds,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val groupRooms: StateFlow<List<GroupRoomUi>> = combine(
        container.messageManager.allGroups,
        container.messageManager.conversationSummaries,
    ) { groups, summaries ->
        val summaryMap = summaries.associateBy { it.conversationId }
        groups.map { group ->
            val convId = "${Constants.GROUP_CONVERSATION_PREFIX}${group.roomId}"
            val summary = summaryMap[convId]
            GroupRoomUi(
                roomId = group.roomId,
                conversationId = convId,
                roomName = group.roomName,
                isMeshPublic = group.isMeshPublic,
                lastMessage = summary?.lastMessage ?: if (group.isMeshPublic) {
                    "Nearby mesh group"
                } else {
                    "Group chat • ${group.createdBy}"
                },
                lastTimestamp = summary?.lastTimestamp ?: group.createdAt,
                unreadCount = summary?.unreadCount ?: 0,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun createGroupRoom(name: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val convId = container.messageManager.createGroupRoom(name)
            onCreated(convId)
        }
    }

    fun deleteConversation(peerDeviceId: String) {
        viewModelScope.launch {
            container.messageManager.deleteConversation(peerDeviceId)
        }
    }

    fun toggleMuteConversation(conversationId: String) {
        viewModelScope.launch {
            container.userPreferencesRepository.toggleConversationMuted(conversationId)
        }
    }

    fun toggleArchiveConversation(conversationId: String) {
        viewModelScope.launch {
            container.userPreferencesRepository.toggleConversationArchived(conversationId)
        }
    }

    fun toggleHiddenConversation(conversationId: String) {
        viewModelScope.launch {
            container.userPreferencesRepository.toggleConversationHidden(conversationId)
        }
    }

    fun postMyStatus(text: String, bgColorArgb: Long, imageUri: Uri? = null) {
        viewModelScope.launch {
            container.messageManager.postMyStatus(text, bgColorArgb, imageUri)
        }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            container.messageManager.deleteStatus(statusId)
        }
    }
}
