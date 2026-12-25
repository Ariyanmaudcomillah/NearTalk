package com.example.ui.screens

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.bluetooth.ConnectedPeer
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.UserProfile
import com.example.messaging.PeerStatusItem
import com.example.ui.components.AvatarBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.viewmodel.ConversationItemUi
import com.example.ui.viewmodel.GroupRoomUi
import com.example.util.Constants
import com.example.util.DateTimeUtils
import com.example.util.LocalAppStrings
import java.io.File

private val statusBgPalette = listOf(
    0xFF008069L,
    0xFF1E3A8AL,
    0xFF7C3AEDL,
    0xFFB45309L,
    0xFFBE123CL,
)

@Composable
fun HomeScreen(
    userProfile: UserProfile,
    connectedPeers: List<ConnectedPeer>,
    savedDevices: List<DeviceEntity>,
    connectionError: String?,
    missingPermissions: List<String>,
    recentConversations: List<ConversationItemUi>,
    groupRooms: List<GroupRoomUi> = emptyList(),
    statuses: List<PeerStatusItem> = emptyList(),
    nearbyArrivalBanner: String? = null,
    onDismissError: () -> Unit,
    onDismissNearbyArrival: () -> Unit = {},
    onRequestPermissions: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenRadar: () -> Unit = {},
    onOpenFastShare: () -> Unit = {},
    onCreateGroupRoom: (String) -> Unit = {},
    onOpenConversation: (String) -> Unit,
    onConnectOfflineFriend: (DeviceEntity) -> Unit,
    onToggleMuteConversation: (String) -> Unit = {},
    onToggleArchiveConversation: (String) -> Unit = {},
    onDeleteConversation: (String) -> Unit = {},
    onToggleHiddenConversation: (String) -> Unit = {},
    onVerifyPin: (String) -> Boolean = { false },
    meshReachablePeers: Map<String, com.example.core.MeshPeerRoute> = emptyMap(),
    liveLocationSession: com.example.location.LiveLocationSessionState = com.example.location.LiveLocationSessionState(),
    watchSession: com.example.watch.WatchSessionState = com.example.watch.WatchSessionState(),
    onStopLiveLocation: () -> Unit = {},
    onOpenLiveLocationMap: (peerId: String, messageId: String) -> Unit = { _, _ -> },
    onOpenWatchTogether: (peerId: String) -> Unit = {},
    onPostMyStatus: (text: String, bgColorArgb: Long, imageUri: Uri?) -> Unit = { _, _, _ -> },
    onDeleteStatus: (String) -> Unit = {},
    onOpenConnections: () -> Unit = {},
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var showArchivedSection by remember { mutableStateOf(false) }
    var chatMenuTarget by remember { mutableStateOf<ConversationItemUi?>(null) }

    // Hidden Secret Vault state
    var showVaultUnlockDialog by remember { mutableStateOf(false) }
    var showVaultListDialog by remember { mutableStateOf(false) }
    var vaultPinInput by remember { mutableStateOf("") }
    var vaultPinError by remember { mutableStateOf(false) }

    val keyguardManager = remember(context) {
        context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    }
    val hasAppPin = userProfile.appLockPinHash.isNotBlank()
    val canUseDeviceVaultUnlock = (userProfile.useDeviceBiometric || !hasAppPin) &&
        keyguardManager?.isDeviceSecure == true
    val vaultCredentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            showVaultUnlockDialog = false
            vaultPinInput = ""
            vaultPinError = false
            showVaultListDialog = true
        }
    }

    // 24h Offline Status dialogs
    var showCreateStatusDialog by remember { mutableStateOf(false) }
    var statusTextInput by remember { mutableStateOf("") }
    var statusColorArgb by remember { mutableLongStateOf(statusBgPalette.first()) }
    var statusPickedImageUri by remember { mutableStateOf<Uri?>(null) }
    var viewingStatusItem by remember { mutableStateOf<PeerStatusItem?>(null) }

    val statusPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) statusPickedImageUri = uri
    }

    val savedById = remember(savedDevices) { savedDevices.associateBy { it.id } }
    val connectedIdSet = remember(connectedPeers) { connectedPeers.map { it.deviceId }.toSet() }
    val meshPeerList = remember(meshReachablePeers, connectedIdSet) {
        meshReachablePeers.values
            .filter { it.targetDeviceId !in connectedIdSet }
            .distinctBy { it.targetDeviceId }
    }
    val meshIdSet = remember(meshPeerList) { meshPeerList.map { it.targetDeviceId }.toSet() }
    val offlineAcceptedFriends = remember(savedDevices, connectedIdSet, meshIdSet) {
        savedDevices.filter {
            !it.isOnlinePeer && it.isTrusted && !it.isBlocked &&
                it.id !in connectedIdSet && it.id !in meshIdSet
        }
    }

    val unifiedChatItems = remember(
        recentConversations,
        groupRooms,
        connectedPeers,
        userProfile.mutedConversations,
        userProfile.archivedConversations,
        userProfile.hiddenConversations,
    ) {
        val existingIds = recentConversations.map { it.peerDeviceId }.toSet()
        val extraGroups = groupRooms
            .filter { it.conversationId !in existingIds }
            .map { room ->
                ConversationItemUi(
                    peerDeviceId = room.conversationId,
                    displayName = room.roomName,
                    profileImage = null,
                    lastMessage = room.lastMessage,
                    lastTimestamp = room.lastTimestamp,
                    lastStatus = MessageStatus.DELIVERED,
                    lastIsOutgoing = false,
                    unreadCount = room.unreadCount,
                    isConnected = connectedPeers.isNotEmpty(),
                    isTrusted = true,
                    isGroup = true,
                    isMuted = room.conversationId in userProfile.mutedConversations,
                    isArchived = room.conversationId in userProfile.archivedConversations,
                    isHidden = room.conversationId in userProfile.hiddenConversations,
                )
            }
        (recentConversations + extraGroups).sortedByDescending { it.lastTimestamp }
    }

    val hiddenChats = remember(unifiedChatItems) {
        unifiedChatItems.filter { it.isHidden }
    }

    val displayedChats = remember(unifiedChatItems, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            unifiedChatItems.filter { !it.isArchived && !it.isHidden }
        } else {
            unifiedChatItems.filter {
                !it.isHidden && (
                    it.displayName.contains(q, ignoreCase = true) ||
                        it.lastMessage.contains(q, ignoreCase = true)
                    )
            }
        }
    }

    val archivedChats = remember(unifiedChatItems, searchQuery) {
        if (searchQuery.isNotBlank()) emptyList()
        else unifiedChatItems.filter { it.isArchived && !it.isHidden }
    }

    val ownLatestStatus = remember(statuses) { statuses.firstOrNull { it.isOwn } }
    val peerStatuses = remember(statuses) { statuses.filterNot { it.isOwn } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("home_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
        ) {
            // WhatsApp / Messenger Crisp Brand Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "NEAR TALK",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (connectedPeers.isNotEmpty() || meshReachablePeers.isNotEmpty()) {
                            val statusText = buildString {
                                if (connectedPeers.isNotEmpty()) append("${connectedPeers.size} active nearby")
                                if (meshReachablePeers.isNotEmpty()) {
                                    if (isNotEmpty()) append(" • ")
                                    append("${meshReachablePeers.size} via Mesh")
                                }
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSuccess,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenConnections,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_connections_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = strings.connectionsTitle,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = onOpenRadar,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_quick_radar_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Radar,
                                contentDescription = strings.radarTitle,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = {
                                if (hasAppPin || canUseDeviceVaultUnlock) {
                                    vaultPinInput = ""
                                    vaultPinError = false
                                    showVaultUnlockDialog = true
                                } else {
                                    showVaultListDialog = true
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_secret_vault_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = strings.hiddenVaultTitle,
                                    tint = if (hiddenChats.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (hiddenChats.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                onOpenConversation("${Constants.GROUP_CONVERSATION_PREFIX}${Constants.MESH_PUBLIC_ROOM_ID}")
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_strip_mesh_group"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = strings.groupLabel,
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(
                            onClick = { showCreateGroupDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("create_group_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GroupAdd,
                                contentDescription = strings.newGroup,
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // WhatsApp / Messenger Pill Search Bar
            item {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .height(44.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = strings.searchChatsHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_chat_search_input"),
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // SHAREit-style Quick File Share Hub Entry
            item {
                Surface(
                    onClick = onOpenFastShare,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("home_quick_fast_share_button"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.shareHubTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${strings.shareSendAction} • ${strings.shareReceiveAction}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = strings.shareHubTitle,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (liveLocationSession.isActive ||
                (watchSession.status != com.example.watch.WatchSessionStatus.IDLE &&
                    watchSession.status != com.example.watch.WatchSessionStatus.ENDED &&
                    watchSession.peerDeviceId.isNotBlank())
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {

                        if (liveLocationSession.isActive) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmeraldSoft,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (liveLocationSession.conversationId.isNotBlank()) {
                                            onOpenLiveLocationMap(
                                                liveLocationSession.conversationId,
                                                liveLocationSession.messageId,
                                            )
                                        }
                                    }
                                    .testTag("home_active_live_location_pill"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RadioButtonChecked,
                                        contentDescription = null,
                                        tint = EmeraldSuccess,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.activeLiveLocationLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldSuccess,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = onStopLiveLocation,
                                        modifier = Modifier.testTag("home_stop_live_location_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.StopCircle,
                                            contentDescription = null,
                                            tint = CrimsonError,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.stopLiveLocationButton, color = CrimsonError, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (watchSession.status != com.example.watch.WatchSessionStatus.IDLE &&
                            watchSession.status != com.example.watch.WatchSessionStatus.ENDED &&
                            watchSession.peerDeviceId.isNotBlank()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenWatchTogether(watchSession.peerDeviceId) }
                                    .testTag("home_active_watch_pill"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OndemandVideo,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${strings.activeWatchSessionLabel} • ${watchSession.videoTitle.ifBlank { watchSession.peerName }}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!nearbyArrivalBanner.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldSoft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = nearbyArrivalBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldSuccess,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissNearbyArrival) { Text(strings.ok) }
                        }
                    }
                }
            }

            if (!connectionError.isNullOrBlank()) {
                item {
                    ErrorBanner(message = connectionError, onDismiss = onDismissError)
                }
            }

            // Slim 1-line permission bar only when needed
            if (missingPermissions.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AmberSoft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clickable(onClick = onRequestPermissions)
                            .testTag("home_request_permissions_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.permissionsNeededTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWarning,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = strings.grant,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // Compact horizontal strip: "My Status" + 24h Statuses + Active/Saved friends
            if (searchQuery.isBlank()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_friends_horizontal_row"),
                    ) {
                        // My Status tile
                        item(key = "my_status_tile") {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(62.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (ownLatestStatus != null) {
                                            viewingStatusItem = ownLatestStatus
                                        } else {
                                            statusTextInput = ""
                                            statusPickedImageUri = null
                                            showCreateStatusDialog = true
                                        }
                                    }
                                    .padding(vertical = 2.dp)
                                    .testTag("home_my_status_button"),
                            ) {
                                Box(modifier = Modifier.size(54.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .then(
                                                if (ownLatestStatus != null) {
                                                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp)
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        AvatarBadge(
                                            name = userProfile.displayName.ifBlank { "Me" },
                                            imagePath = userProfile.profileImagePath,
                                            size = 48.dp,
                                            isOnline = false,
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .align(Alignment.BottomEnd)
                                            .clickable {
                                                statusTextInput = ""
                                                statusPickedImageUri = null
                                                showCreateStatusDialog = true
                                            },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = strings.addStatus,
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = strings.myStatus,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        // Active Peer 24h Status rings
                        items(peerStatuses.distinctBy { it.statusId }, key = { "status_${it.statusId}" }) { st ->
                            val savedImg = savedById[st.senderId]?.profileImage
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(62.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewingStatusItem = st }
                                    .padding(vertical = 2.dp)
                                    .testTag("home_peer_status_${st.statusId}"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .border(2.5.dp, Color(st.bgColorArgb), CircleShape)
                                        .padding(3.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AvatarBadge(
                                        name = st.senderName,
                                        imagePath = savedImg,
                                        size = 48.dp,
                                        isOnline = st.senderId in connectedIdSet,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = st.senderName,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        // Online connected peers
                        items(connectedPeers.distinctBy { it.deviceId }, key = { "online_${it.deviceId}" }) { peer ->
                            val savedImg = savedById[peer.deviceId]?.profileImage
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenConversation(peer.deviceId) }
                                    .padding(vertical = 2.dp)
                                    .testTag("home_online_peer_${peer.deviceId}"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, EmeraldSuccess, CircleShape)
                                        .padding(3.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AvatarBadge(
                                        name = peer.displayName,
                                        imagePath = savedImg,
                                        size = 48.dp,
                                        isOnline = true,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = peer.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        // Mesh-reachable peers (multi-hop online)
                        items(meshPeerList, key = { "mesh_${it.targetDeviceId}" }) { meshPeer ->
                            val savedImg = savedById[meshPeer.targetDeviceId]?.profileImage
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenConversation(meshPeer.targetDeviceId) }
                                    .padding(vertical = 2.dp)
                                    .testTag("home_mesh_peer_${meshPeer.targetDeviceId}"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, BrandTeal, CircleShape)
                                        .padding(3.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AvatarBadge(
                                        name = meshPeer.displayName,
                                        imagePath = savedImg,
                                        size = 48.dp,
                                        isOnline = true,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = meshPeer.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BrandTeal,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        // Offline saved friends
                        items(offlineAcceptedFriends.distinctBy { it.id }, key = { "saved_${it.id}" }) { friend ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onConnectOfflineFriend(friend) }
                                    .padding(vertical = 2.dp)
                                    .testTag("home_offline_peer_${friend.id}"),
                            ) {
                                AvatarBadge(
                                    name = friend.displayName,
                                    imagePath = friend.profileImage,
                                    size = 54.dp,
                                    isOnline = false,
                                    isTrusted = friend.isTrusted,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = friend.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }

            if (archivedChats.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showArchivedSection = !showArchivedSection }
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .testTag("home_archived_row"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Archive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = "${strings.archivedChats} (${archivedChats.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = if (showArchivedSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    }
                }
                if (showArchivedSection) {
                    items(archivedChats.distinctBy { it.peerDeviceId }, key = { "arch_${it.peerDeviceId}" }) { item ->
                        RecentConversationRow(
                            item = item,
                            onClick = { onOpenConversation(item.peerDeviceId) },
                            onLongPress = { chatMenuTarget = item },
                        )
                    }
                }
            }

            if (displayedChats.isEmpty() && archivedChats.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.ChatBubbleOutline,
                        title = strings.noChatsTitle,
                        subtitle = strings.noChatsSubtitle,
                        actionLabel = if (searchQuery.isBlank()) strings.scanNearby else null,
                        onAction = if (searchQuery.isBlank()) onOpenNearby else null,
                    )
                }
            } else {
                items(displayedChats.distinctBy { it.peerDeviceId }, key = { it.peerDeviceId }) { item ->
                    RecentConversationRow(
                        item = item,
                        onClick = { onOpenConversation(item.peerDeviceId) },
                        onLongPress = { chatMenuTarget = item },
                    )
                }
            }
        }

        // WhatsApp-style Green Floating Action Button at Bottom-Right
        FloatingActionButton(
            onClick = onOpenNearby,
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .testTag("home_find_nearby_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.PersonSearch,
                contentDescription = strings.scanNearby,
            )
        }
    }

    if (showCreateGroupDialog) {
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            title = { Text(strings.createGroupTitle, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    label = { Text(strings.createGroupHint) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_group_name_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newGroupName.trim()
                        if (name.isNotEmpty()) {
                            showCreateGroupDialog = false
                            newGroupName = ""
                            onCreateGroupRoom(name)
                        }
                    },
                    enabled = newGroupName.isNotBlank(),
                    modifier = Modifier.testTag("confirm_create_group_button"),
                ) {
                    Text(strings.create)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    // Long-press Conversation Options (Mute, Archive, Delete)
    chatMenuTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { chatMenuTarget = null },
            title = { Text(target.displayName, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onToggleMuteConversation(target.peerDeviceId)
                                chatMenuTarget = null
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (target.isMuted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (target.isMuted) strings.unmuteChat else strings.muteChat,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onToggleArchiveConversation(target.peerDeviceId)
                                chatMenuTarget = null
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (target.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (target.isArchived) strings.unarchiveChat else strings.archiveChat,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onToggleHiddenConversation(target.peerDeviceId)
                                chatMenuTarget = null
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                            .testTag("chat_menu_hide_vault"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (target.isHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (target.isHidden) strings.unhideFromVault else strings.hideInVault,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onDeleteConversation(target.peerDeviceId)
                                chatMenuTarget = null
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = CrimsonError)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Delete Chat", style = MaterialTheme.typography.bodyLarge, color = CrimsonError)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chatMenuTarget = null }) { Text(strings.close) }
            },
        )
    }

    // Secret Vault Unlock Modal (PIN or System Biometrics/Keyguard)
    if (showVaultUnlockDialog) {
        AlertDialog(
            onDismissRequest = { showVaultUnlockDialog = false },
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(strings.hiddenVaultTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.unlockVaultSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (hasAppPin) {
                        OutlinedTextField(
                            value = vaultPinInput,
                            onValueChange = { input ->
                                if (input.length <= 6 && input.all { it.isDigit() }) {
                                    vaultPinInput = input
                                    vaultPinError = false
                                }
                            },
                            label = { Text("PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            isError = vaultPinError,
                            supportingText = if (vaultPinError) {
                                { Text(strings.wrongPinError, color = CrimsonError) }
                            } else {
                                null
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_pin_input"),
                        )
                    }
                    if (canUseDeviceVaultUnlock) {
                        OutlinedButton(
                            onClick = {
                                @Suppress("DEPRECATION")
                                val intent = keyguardManager?.createConfirmDeviceCredentialIntent(
                                    strings.hiddenVaultTitle,
                                    strings.unlockVaultSubtitle,
                                )
                                if (intent != null) {
                                    runCatching { vaultCredentialLauncher.launch(intent) }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("vault_biometric_button"),
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.unlockWithDevice)
                        }
                    }
                }
            },
            confirmButton = {
                if (hasAppPin) {
                    Button(
                        enabled = vaultPinInput.length >= 4,
                        onClick = {
                            if (onVerifyPin(vaultPinInput)) {
                                showVaultUnlockDialog = false
                                vaultPinInput = ""
                                vaultPinError = false
                                showVaultListDialog = true
                            } else {
                                vaultPinError = true
                            }
                        },
                        modifier = Modifier.testTag("vault_pin_confirm_button"),
                    ) {
                        Text(strings.ok)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showVaultUnlockDialog = false }) { Text(strings.cancel) }
            },
        )
    }

    // Secret Vault Hidden Chats Dialog
    if (showVaultListDialog) {
        AlertDialog(
            onDismissRequest = { showVaultListDialog = false },
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("${strings.hiddenVaultTitle} (${hiddenChats.size})", fontWeight = FontWeight.Bold) },
            text = {
                if (hiddenChats.isEmpty()) {
                    Text(
                        text = "${strings.hideInVault}: Long-press any chat to move it here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        hiddenChats.forEach { hidden ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showVaultListDialog = false
                                        onOpenConversation(hidden.peerDeviceId)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AvatarBadge(
                                        name = hidden.displayName,
                                        imagePath = hidden.profileImage,
                                        size = 40.dp,
                                        isOnline = hidden.isConnected,
                                        isTrusted = hidden.isTrusted,
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = hidden.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = hidden.lastMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onToggleHiddenConversation(hidden.peerDeviceId) },
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Visibility,
                                            contentDescription = strings.unhideFromVault,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVaultListDialog = false }) { Text(strings.close) }
            },
        )
    }

    // Create 24h Offline Status Dialog
    if (showCreateStatusDialog) {
        AlertDialog(
            onDismissRequest = { showCreateStatusDialog = false },
            title = { Text(strings.addStatus, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(statusColorArgb),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
                            if (statusPickedImageUri != null) {
                                AsyncImage(
                                    model = statusPickedImageUri,
                                    contentDescription = "Selected status photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                            }
                            Text(
                                text = statusTextInput.ifBlank { "24h Offline Status" },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        statusBgPalette.forEach { argb ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .then(
                                        if (statusColorArgb == argb) {
                                            Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { statusColorArgb = argb },
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = {
                                statusPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }

                    OutlinedTextField(
                        value = statusTextInput,
                        onValueChange = { statusTextInput = it },
                        placeholder = { Text("Type a short status...") },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("status_text_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = statusTextInput.isNotBlank() || statusPickedImageUri != null,
                    onClick = {
                        onPostMyStatus(statusTextInput, statusColorArgb, statusPickedImageUri)
                        showCreateStatusDialog = false
                    },
                    modifier = Modifier.testTag("publish_status_button"),
                ) {
                    Text(strings.ok)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateStatusDialog = false }) { Text(strings.cancel) }
            },
        )
    }

    // Full-screen 24h Status Viewer
    viewingStatusItem?.let { st ->
        Dialog(
            onDismissRequest = { viewingStatusItem = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(st.bgColorArgb))
                    .safeDrawingPadding()
                    .clickable { viewingStatusItem = null },
            ) {
                if (!st.imagePath.isNullOrBlank()) {
                    AsyncImage(
                        model = File(st.imagePath),
                        contentDescription = "Status photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 72.dp, horizontal = 16.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (st.text.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (st.imagePath != null) Color.Black.copy(alpha = 0.55f) else Color.Transparent,
                        ) {
                            Text(
                                text = st.text,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (st.isOwn) strings.myStatus else st.senderName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = DateTimeUtils.formatConversationTime(st.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                    if (st.isOwn) {
                        IconButton(
                            onClick = {
                                onDeleteStatus(st.statusId)
                                viewingStatusItem = null
                            },
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete status", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                viewingStatusItem = null
                                statusTextInput = ""
                                statusPickedImageUri = null
                                showCreateStatusDialog = true
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = strings.addStatus, tint = Color.White)
                        }
                    }
                    IconButton(onClick = { viewingStatusItem = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.close, tint = Color.White)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentConversationRow(
    item: ConversationItemUi,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .testTag("conversation_card_${item.peerDeviceId}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.isGroup) {
                Box(modifier = Modifier.size(52.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(25.dp),
                            )
                        }
                    }
                    if (item.isConnected) {
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.background)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(EmeraldSuccess),
                        )
                    }
                }
            } else {
                AvatarBadge(
                    name = item.displayName,
                    imagePath = item.profileImage,
                    size = 52.dp,
                    isOnline = item.isConnected || item.meshHops >= 2,
                    isTrusted = item.isTrusted,
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (item.unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.isMuted) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = "Muted chat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    if (item.lastTimestamp > 0L) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = DateTimeUtils.formatConversationTime(item.lastTimestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.unreadCount > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = if (item.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.lastMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (item.unreadCount > 0) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (item.unreadCount > 0) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.unreadCount > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = item.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                if (!item.isConnected && !item.isGroup && item.meshHops >= 2) {
                    val strings = LocalAppStrings.current
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = BrandTeal,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${strings.meshViaPrefix} (${item.meshHops} ${strings.meshHopsUnit})",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandTeal,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else if (!item.isConnected && !item.isGroup && (item.isConnecting || item.isNearbyWifi)) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (item.isConnecting) "Connecting..." else "Wi-Fi Nearby",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandTeal,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = 84.dp, end = 18.dp),
        )
    }
}
