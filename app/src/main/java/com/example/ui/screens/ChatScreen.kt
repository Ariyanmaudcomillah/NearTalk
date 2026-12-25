package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.audio.PendingVoiceDraft
import com.example.audio.WalkieSpeakerInfo
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.TransportMedium
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageStatus
import com.example.data.local.entities.TranscriptEntity
import com.example.data.repository.ChatWallpaper
import com.example.location.LiveLocationSessionState
import com.example.location.LocationGeoMath
import com.example.location.LocationPinCodec
import com.example.messaging.Message
import com.example.messaging.PollContentCodec
import com.example.messaging.TransferStats
import com.example.ui.components.AvatarBadge
import com.example.ui.components.holdToTalkGesture
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.ChatCanvasLight
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.MintSoft
import com.example.ui.theme.OutgoingBubbleDark
import com.example.ui.theme.OutgoingBubbleLight
import com.example.util.AppStrings
import com.example.util.ChatFileUtils
import com.example.util.Constants
import com.example.util.DateTimeUtils
import com.example.util.LocalAppStrings
import kotlinx.coroutines.launch
import java.io.File

private val quickReactions = listOf("❤️", "👍", "😂", "😮", "🙏")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    peerDeviceId: String,
    peerDevice: DeviceEntity?,
    groupRoom: GroupRoomEntity?,
    connectedPeer: ConnectedPeer?,
    connectedPeers: List<ConnectedPeer>,
    connectionState: ConnectionState,
    messages: List<Message>,
    forwardTargets: List<Pair<String, String>> = emptyList(),
    draftText: String,
    replyingTo: Message?,
    chatWallpaper: ChatWallpaper,
    chatFeedback: String?,
    isRecordingVoice: Boolean,
    recordingDurationMs: Long,
    recordingAmplitude: Float,
    playingMessageId: String?,
    playbackProgressFraction: Float,
    searchQuery: String = "",
    disappearSeconds: Long = 0L,
    transferProgress: Map<String, Float> = emptyMap(),
    transferStats: Map<String, TransferStats> = emptyMap(),
    localHotspotInfo: LocalHotspotInfo = LocalHotspotInfo(),
    isWifiTurboReady: Boolean = false,
    hasHotspotPermissions: () -> Boolean = { true },
    requiredHotspotPermissions: () -> List<String> = { emptyList() },
    isWalkieTransmitting: Boolean = false,
    walkieMicLevel: Float = 0f,
    activeWalkieSpeaker: WalkieSpeakerInfo? = null,
    meshHopCount: Int = 0,
    localDeviceId: String = "",
    voicePlaybackSpeed: Float = 1.0f,
    onCycleVoicePlaybackSpeed: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSetDisappearTimer: (Long) -> Unit = {},
    onDraftChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onSendImage: (Uri, String, Boolean, Boolean) -> Unit,
    onConsumeViewOnce: (String) -> Unit = {},
    onSendVideo: (Uri, String) -> Unit = { _, _ -> },
    onSendFile: (Uri) -> Unit,
    largeFileRedirectName: String? = null,
    onDismissLargeFileRedirect: () -> Unit = {},
    onOpenFastShare: () -> Unit = {},
    onPauseTransfer: (String) -> Unit = {},
    onResumeTransfer: (String) -> Unit = {},
    onCancelTransfer: (String) -> Unit = {},
    onStartHotspotBoost: () -> Unit = {},
    onStopHotspotBoost: () -> Unit = {},
    onDownloadImage: (Message, (String) -> Unit) -> Unit,
    onDownloadFile: (Message, (String, String, String) -> Unit) -> Unit,
    onExportMediaToUri: (sourcePath: String, destUri: Uri, isImage: Boolean, label: String) -> Unit,
    onStartVoiceRecording: () -> Unit,
    onStopAndSendVoiceNote: () -> Unit,
    onCancelVoiceRecording: () -> Unit,
    onToggleVoicePlayback: (String, String) -> Unit,
    onStartWalkieTalkie: () -> Boolean = { true },
    onStopWalkieTalkie: () -> Unit = {},
    onSetReplyingTo: (Message?) -> Unit,
    onToggleReaction: (String, String) -> Unit,
    onEditMessage: (String, String) -> Unit = { _, _ -> },
    onTogglePinMessage: (String) -> Unit = {},
    onForwardMessage: (Message, String, String) -> Unit = { _, _, _ -> },
    onSendPoll: (String, List<String>) -> Unit = { _, _ -> },
    onVotePoll: (String, Int) -> Unit = { _, _ -> },
    onDeleteMessage: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onRetryPending: () -> Unit,
    onReconnect: () -> Unit,
    onStartVoiceCall: () -> Unit,
    onStartVideoCall: () -> Unit,
    onToggleTrust: () -> Unit,
    onBlockPeer: () -> Unit,
    onBack: () -> Unit,
    transcriptsByMessageId: Map<String, TranscriptEntity> = emptyMap(),
    transcribingMessageIds: Set<String> = emptySet(),
    showSpeechPackSettingsPrompt: Boolean = false,
    onTranscribeVoiceNote: (Message) -> Unit = {},
    onDismissSpeechPackSettingsPrompt: () -> Unit = {},
    pendingVoiceDraft: PendingVoiceDraft? = null,
    isVoicePreviewPlaying: Boolean = false,
    onToggleVoiceDraftPreview: () -> Unit = {},
    onDiscardVoiceDraft: () -> Unit = {},
    onSendVoiceDraft: () -> Unit = {},
    onOpenWatchTogether: () -> Unit = {},
    liveLocationSession: LiveLocationSessionState = LiveLocationSessionState(),
    onOpenLocationPicker: () -> Unit = {},
    onOpenLocationPin: (String) -> Unit = {},
    onStopLiveLocation: () -> Unit = {},
    isPeerWifiNearby: Boolean = false,
    isPeerConnecting: Boolean = false,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uiScope = rememberCoroutineScope()
    val isDarkSurface = MaterialTheme.colorScheme.background.red < 0.25f || isSystemInDarkTheme()
    val isGroupChat = groupRoom != null || peerDeviceId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)
    val matchingConnectedPeer = connectedPeers.firstOrNull { it.deviceId == peerDeviceId }
        ?: connectedPeer?.takeIf { it.deviceId == peerDeviceId }
    val isPeerConnected = matchingConnectedPeer != null
    val isReachableByMesh = !isGroupChat && !isPeerConnected && meshHopCount >= 2
    val isActivelyConnecting = !isGroupChat && !isPeerConnected && !isReachableByMesh && (
        isPeerConnecting || connectionState in setOf(
            ConnectionState.REQUESTING,
            ConnectionState.CONNECTING,
            ConnectionState.AUTHENTICATING,
            ConnectionState.RECONNECTING,
        )
    )
    val displayName = when {
        groupRoom != null -> groupRoom.roomName
        isGroupChat -> Constants.MESH_PUBLIC_ROOM_NAME
        else -> peerDevice?.displayName
            ?: matchingConnectedPeer?.displayName
            ?: "NEAR TALK Contact"
    }
    val isTrusted = peerDevice?.isTrusted == true || matchingConnectedPeer?.isTrusted == true

    var showMenu by remember { mutableStateOf(false) }
    var isSearchVisible by remember { mutableStateOf(false) }
    var showDisappearDialog by remember { mutableStateOf(false) }
    var showSharedMediaSheet by remember { mutableStateOf(false) }
    var sharedMediaTab by remember { mutableIntStateOf(0) }
    var walkieModeEnabled by remember { mutableStateOf(false) }
    var fullScreenImageMessage by remember { mutableStateOf<Message?>(null) }
    var actionTargetMessage by remember { mutableStateOf<Message?>(null) }
    var editingTargetMessage by remember { mutableStateOf<Message?>(null) }
    var editMessageInput by remember { mutableStateOf("") }
    var forwardingTargetMessage by remember { mutableStateOf<Message?>(null) }
    var showCreatePollDialog by remember { mutableStateOf(false) }
    var pollQuestionInput by remember { mutableStateOf("") }
    var pollOpt1 by remember { mutableStateOf("") }
    var pollOpt2 by remember { mutableStateOf("") }
    var pollOpt3 by remember { mutableStateOf("") }
    var pollOpt4 by remember { mutableStateOf("") }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingPhotoCaption by remember { mutableStateOf("") }
    var pendingPhotoHd by remember { mutableStateOf(true) }
    var pendingPhotoViewOnce by remember { mutableStateOf(false) }
    var pendingVideoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingVideoCaption by remember { mutableStateOf("") }
    var pendingExportPath by remember { mutableStateOf<String?>(null) }
    var pendingExportLabel by remember { mutableStateOf("Media") }
    var pendingExportIsImage by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    val latestPinnedMessage = remember(messages) {
        messages.lastOrNull { it.isPinned }
    }

    val activeTransfersForChat = remember(transferStats, peerDeviceId) {
        transferStats.values
            .filter { it.conversationId == peerDeviceId && it.totalBytes > 0L }
            .sortedBy { it.startedAtMs }
    }

    val displayedMessages = remember(messages, searchQuery) {
        val visible = messages.filter { it.messageType != MessageContentType.GAME }
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            visible
        } else {
            visible.filter { msg ->
                msg.content.contains(q, ignoreCase = true) ||
                    (msg.attachmentName?.contains(q, ignoreCase = true) == true) ||
                    (msg.senderDisplayName?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    val exportImageDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg"),
    ) { destUri ->
        val src = pendingExportPath
        pendingExportPath = null
        if (destUri != null && !src.isNullOrBlank()) {
            onExportMediaToUri(src, destUri, true, pendingExportLabel)
        }
    }

    val exportFileDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { destUri ->
        val src = pendingExportPath
        pendingExportPath = null
        if (destUri != null && !src.isNullOrBlank()) {
            onExportMediaToUri(src, destUri, false, pendingExportLabel)
        }
    }

    fun triggerImageDownload(msg: Message) {
        onDownloadImage(msg) { fallbackSourcePath ->
            pendingExportPath = fallbackSourcePath
            pendingExportLabel = "Photo"
            pendingExportIsImage = true
            exportImageDocLauncher.launch("NEARTALK_${msg.id.take(8)}.jpg")
        }
    }

    fun triggerFileDownload(msg: Message) {
        onDownloadFile(msg) { fallbackSourcePath, suggestedName, _ ->
            pendingExportPath = fallbackSourcePath
            pendingExportLabel = suggestedName
            pendingExportIsImage = false
            exportFileDocLauncher.launch(suggestedName)
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pendingPhotoCaption = draftText
            pendingPhotoHd = true
            pendingPhotoViewOnce = false
            pendingPhotoUri = uri
        }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pendingVideoCaption = ""
            pendingVideoUri = uri
        }
    }

    val pickFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onSendFile(uri)
    }

    val hotspotPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { perms ->
        if (perms.values.all { it }) {
            onStartHotspotBoost()
        }
    }

    var pendingMicPurpose by remember { mutableStateOf<String?>(null) }
    var showMicSettingsPrompt by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val purpose = pendingMicPurpose
        pendingMicPurpose = null
        if (granted) {
            showMicSettingsPrompt = false
            when (purpose) {
                "walkie" -> Unit
                else -> if (!walkieModeEnabled) onStartVoiceRecording()
            }
        } else {
            showMicSettingsPrompt = true
        }
    }

    fun openAppSettingsForMic() {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    LaunchedEffect(displayedMessages.size) {
        if (displayedMessages.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(displayedMessages.lastIndex)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isGroupChat) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (groupRoom?.isMeshPublic == true) {
                                            Icons.Rounded.Hub
                                        } else {
                                            Icons.Rounded.Groups
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        } else {
                            AvatarBadge(
                                name = displayName,
                                imagePath = peerDevice?.profileImage,
                                size = 40.dp,
                                isOnline = isPeerConnected,
                                isTrusted = isTrusted,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    isGroupChat && connectedPeers.isNotEmpty() ->
                                        "${connectedPeers.size} active: ${connectedPeers.joinToString { it.displayName }}"
                                    isGroupChat ->
                                        "Group Chat"
                                    isPeerConnected && matchingConnectedPeer?.transportMedium == TransportMedium.WIFI_DIRECT ->
                                        "Connected • Wi-Fi Direct"
                                    isPeerConnected && matchingConnectedPeer?.transportMedium == TransportMedium.WIFI_HOTSPOT ->
                                        "Connected • Wi-Fi"
                                    isPeerConnected ->
                                        "Connected • Bluetooth"
                                    isReachableByMesh ->
                                        "${strings.meshViaPrefix} ($meshHopCount ${strings.meshHopsUnit})"
                                    connectionState == ConnectionState.RECONNECTING ->
                                        "Reconnecting..."
                                    isActivelyConnecting ->
                                        "Connecting..."
                                    isPeerWifiNearby ->
                                        "Wi-Fi Nearby • Connecting..."
                                    else ->
                                        "Offline"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    isPeerConnected || (isGroupChat && connectedPeers.isNotEmpty()) -> EmeraldSuccess
                                    isReachableByMesh || isActivelyConnecting || isPeerWifiNearby -> BrandTeal
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            isSearchVisible = !isSearchVisible
                            if (!isSearchVisible) onSearchQueryChange("")
                        },
                        modifier = Modifier.testTag("chat_search_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = strings.searchMessagesHint,
                            tint = if (isSearchVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!isGroupChat) {
                        val canCallPeer = isPeerConnected || isReachableByMesh
                        IconButton(
                            onClick = onStartVoiceCall,
                            enabled = canCallPeer,
                            modifier = Modifier.testTag("chat_voice_call_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Start voice call",
                                tint = if (canCallPeer) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                            )
                        }
                        IconButton(
                            onClick = onStartVideoCall,
                            enabled = canCallPeer,
                            modifier = Modifier.testTag("chat_video_call_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = "Start video call",
                                tint = if (canCallPeer) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("chat_more_menu_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Conversation options",
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.sharedMediaTitle) },
                                leadingIcon = { Icon(Icons.Rounded.PermMedia, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    sharedMediaTab = 0
                                    showSharedMediaSheet = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(strings.createPoll) },
                                leadingIcon = { Icon(Icons.Rounded.Poll, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    pollQuestionInput = ""
                                    pollOpt1 = ""
                                    pollOpt2 = ""
                                    pollOpt3 = ""
                                    pollOpt4 = ""
                                    showCreatePollDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(strings.locationPinTitle) },
                                leadingIcon = { Icon(Icons.Rounded.LocationOn, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onOpenLocationPicker()
                                },
                                modifier = Modifier.testTag("chat_menu_location_pin"),
                            )
                            DropdownMenuItem(
                                text = {
                                    val timerText = when (disappearSeconds) {
                                        3600L -> strings.disappear1h
                                        86400L -> strings.disappear24h
                                        604800L -> strings.disappear7d
                                        else -> strings.disappearOff
                                    }
                                    Text("${strings.disappearingMessages} ($timerText)")
                                },
                                leadingIcon = { Icon(Icons.Rounded.Timer, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    showDisappearDialog = true
                                },
                            )
                            if (!isGroupChat) {
                                DropdownMenuItem(
                                    text = { Text(strings.watchTogetherTitle) },
                                    leadingIcon = { Icon(Icons.Rounded.Movie, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        onOpenWatchTogether()
                                    },
                                    modifier = Modifier.testTag("chat_watch_together_menu_item"),
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isTrusted) "Remove Trust" else "Trust Device") },
                                    leadingIcon = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        onToggleTrust()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Block Device", color = CrimsonError) },
                                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, tint = CrimsonError) },
                                    onClick = {
                                        showMenu = false
                                        onBlockPeer()
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (liveLocationSession.isActive && liveLocationSession.conversationId == peerDeviceId) {
                        Surface(
                            color = EmeraldSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_live_location_banner"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RadioButtonChecked,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "${strings.liveLocationActiveBanner} • ${liveLocationSession.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSuccess,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = onStopLiveLocation,
                                    modifier = Modifier.testTag("chat_stop_live_location_button"),
                                ) {
                                    Text(strings.stopLiveLocationButton, color = CrimsonError, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if (replyingTo != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(28.dp)
                                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Replying to ${if (replyingTo.isOutgoing) "yourself" else replyingTo.senderDisplayName ?: displayName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = replyingTo.attachmentName ?: replyingTo.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { onSetReplyingTo(null) },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cancel reply",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (isRecordingVoice) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onCancelVoiceRecording,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("cancel_voice_recording_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Discard voice recording",
                                    tint = CrimsonError,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = CrimsonError.copy(alpha = 0.12f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = CrimsonError,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Recording ${DateTimeUtils.formatCallDuration(recordingDurationMs / 1000L)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CrimsonError,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    LinearProgressIndicator(
                                        progress = { recordingAmplitude.coerceIn(0.1f, 1f) },
                                        color = CrimsonError,
                                        trackColor = CrimsonError.copy(alpha = 0.2f),
                                        modifier = Modifier
                                            .width(64.dp)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp),
                            ) {
                                IconButton(
                                    onClick = onStopAndSendVoiceNote,
                                    modifier = Modifier.testTag("send_voice_note_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "Finish voice recording",
                                        tint = Color.White,
                                    )
                                }
                            }
                        }
                    } else if (pendingVoiceDraft != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("voice_draft_review_bar"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                IconButton(
                                    onClick = onDiscardVoiceDraft,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("voice_draft_discard_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Discard voice draft",
                                        tint = CrimsonError,
                                    )
                                }
                                OutlinedButton(
                                    onClick = onToggleVoiceDraftPreview,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("voice_draft_preview_button"),
                                ) {
                                    Icon(
                                        imageVector = if (isVoicePreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val previewText = if (isVoicePreviewPlaying) {
                                        strings.voiceEffectStopPreview
                                    } else {
                                        "${strings.voiceEffectPreviewLabel} (${DateTimeUtils.formatCallDuration((pendingVoiceDraft.durationMs / 1000L).coerceAtLeast(1L))})"
                                    }
                                    Text(previewText)
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    IconButton(
                                        onClick = onSendVoiceDraft,
                                        modifier = Modifier.testTag("voice_draft_send_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "Send voice note",
                                            tint = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Media + Short Video + Walkie-Talkie quick bar (Nearby Wi-Fi / Bluetooth + WebRTC P2P Online)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        pickImageLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    label = { Text(strings.sendPhoto) },
                                    modifier = Modifier.testTag("chat_pick_image_button"),
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        pickVideoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    label = { Text(strings.sendVideo) },
                                    modifier = Modifier.testTag("chat_pick_video_button"),
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { pickFileLauncher.launch(arrayOf("*/*")) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    label = { Text(strings.sendFile) },
                                    modifier = Modifier.testTag("chat_pick_file_button"),
                                )
                                FilterChip(
                                    selected = walkieModeEnabled,
                                    onClick = { walkieModeEnabled = !walkieModeEnabled },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    label = { Text(strings.walkieTalkieMode) },
                                    modifier = Modifier.testTag("chat_walkie_mode_button"),
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        pollQuestionInput = ""
                                        pollOpt1 = ""
                                        pollOpt2 = ""
                                        pollOpt3 = ""
                                        pollOpt4 = ""
                                        showCreatePollDialog = true
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Poll, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    label = { Text(strings.createPoll) },
                                    modifier = Modifier.testTag("chat_poll_button"),
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = onOpenLocationPicker,
                                    leadingIcon = {
                                        Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    label = { Text(strings.sendLocationLabel) },
                                    modifier = Modifier.testTag("chat_location_pin_button"),
                                )
                            }

                            if (walkieModeEnabled) {
                                if (showMicSettingsPrompt) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = CrimsonError.copy(alpha = 0.12f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = strings.walkieMicPermissionNeeded,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = CrimsonError,
                                                modifier = Modifier.weight(1f),
                                            )
                                            TextButton(onClick = { openAppSettingsForMic() }) {
                                                Text(strings.navSettings)
                                            }
                                            TextButton(onClick = { showMicSettingsPrompt = false }) {
                                                Text(strings.ok)
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = strings.walkieTalkieMode,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                )
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (isWalkieTransmitting) CrimsonError else MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .height(60.dp)
                                        .holdToTalkGesture(
                                            onPressStart = {
                                                val granted = ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.RECORD_AUDIO,
                                                ) == PackageManager.PERMISSION_GRANTED
                                                if (!granted) {
                                                    pendingMicPurpose = "walkie"
                                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                    false
                                                } else {
                                                    showMicSettingsPrompt = false
                                                    onStartWalkieTalkie()
                                                }
                                            },
                                            onPressEnd = onStopWalkieTalkie,
                                        )
                                        .testTag("walkie_ptt_hold_button"),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.RecordVoiceOver,
                                                contentDescription = null,
                                                tint = if (isWalkieTransmitting) Color.White else MaterialTheme.colorScheme.primary,
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = if (isWalkieTransmitting) strings.walkieTalkieTalking else strings.walkieTalkieHold,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isWalkieTransmitting) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                        if (isWalkieTransmitting) {
                                            LinearProgressIndicator(
                                                progress = { walkieMicLevel.coerceIn(0.1f, 1f) },
                                                color = Color.White,
                                                trackColor = Color.White.copy(alpha = 0.3f),
                                                modifier = Modifier
                                                    .align(Alignment.CenterEnd)
                                                    .width(44.dp)
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(3.dp)),
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = draftText,
                                    onValueChange = onDraftChange,
                                    placeholder = {
                                        Text(
                                            when {
                                                isGroupChat -> "Message group..."
                                                isPeerConnected -> "Message..."
                                                isReachableByMesh -> "${strings.meshViaPrefix} ($meshHopCount ${strings.meshHopsUnit})..."
                                                else -> "Queued until connected..."
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    maxLines = 4,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { onSendMessage() }),
                                    shape = RoundedCornerShape(24.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        unfocusedBorderColor = Color.Transparent,
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("chat_message_input"),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                if (draftText.isNotBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        IconButton(
                                            onClick = onSendMessage,
                                            enabled = draftText.isNotBlank(),
                                            modifier = Modifier.testTag("chat_send_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                                contentDescription = "Send message",
                                                tint = Color.White,
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val granted = ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.RECORD_AUDIO,
                                                ) == PackageManager.PERMISSION_GRANTED
                                                if (granted) {
                                                    onStartVoiceRecording()
                                                } else {
                                                    pendingMicPurpose = "voice"
                                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                }
                                            },
                                            modifier = Modifier.testTag("chat_voice_record_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Mic,
                                                contentDescription = "Record voice note",
                                                tint = Color.White,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(wallpaperBackgroundBrush(chatWallpaper, isDarkSurface))
                .testTag("chat_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (latestPinnedMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val idx = displayedMessages.indexOfFirst { it.id == latestPinnedMessage.id }
                            if (idx >= 0) {
                                uiScope.launch { listState.animateScrollToItem(idx) }
                            }
                        }
                        .testTag("pinned_message_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = latestPinnedMessage.attachmentName ?: latestPinnedMessage.content,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onTogglePinMessage(latestPinnedMessage.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings.unpinMessage,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            if (isSearchVisible) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text(strings.searchMessagesHint) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_search_input"),
                        )
                        if (searchQuery.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${displayedMessages.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            if (activeWalkieSpeaker != null) {
                Surface(
                    color = EmeraldSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${activeWalkieSpeaker.senderName} speaking live (Walkie-Talkie)",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldSuccess,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            if (!chatFeedback.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = chatFeedback,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearFeedback) { Text(strings.ok) }
                    }
                }
            }

            if (!isGroupChat && !isPeerConnected && !isReachableByMesh) {
                Surface(
                    color = if (isActivelyConnecting || isPeerWifiNearby) MintSoft else AmberSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = when {
                                isActivelyConnecting -> "Connecting to nearby device..."
                                isPeerWifiNearby -> "Found over Wi-Fi • Auto-connecting..."
                                else -> "Offline • Messages send when reconnected."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isActivelyConnecting || isPeerWifiNearby) BrandTeal else AmberWarning,
                            modifier = Modifier.weight(1f),
                        )
                        if (peerDevice != null) {
                            TextButton(onClick = onReconnect) {
                                Text("Reconnect")
                            }
                        }
                    }
                }
            } else if (!isGroupChat && messages.any { it.isOutgoing && it.status == MessageStatus.PENDING }) {
                Surface(
                    color = MintSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Pending messages ready to send",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TextButton(onClick = onRetryPending) {
                            Text("Send Now")
                        }
                    }
                }
            }

            if (activeTransfersForChat.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 3.dp,
                    border = BorderStroke(
                        1.dp,
                        if (activeTransfersForChat.any { it.isWifiTurbo }) EmeraldSuccess.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("chat_fast_share_hud"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val anyTurbo = activeTransfersForChat.any { it.isWifiTurbo }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (anyTurbo) Icons.Rounded.Bolt else Icons.Rounded.Speed,
                                    contentDescription = null,
                                    tint = if (anyTurbo) EmeraldSuccess else BrandTeal,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (anyTurbo) "Fast Wi-Fi Transfer" else "Direct Transfer",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (anyTurbo) EmeraldSuccess else BrandTeal,
                                )
                            }
                            if (!anyTurbo && !isGroupChat && !localHotspotInfo.isActive) {
                                TextButton(
                                    onClick = {
                                        if (hasHotspotPermissions()) {
                                            onStartHotspotBoost()
                                        } else {
                                            hotspotPermLauncher.launch(requiredHotspotPermissions().toTypedArray())
                                        }
                                    },
                                    modifier = Modifier.testTag("hud_boost_wifi_button"),
                                ) {
                                    Text(strings.fastShareBoostHotspot, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        activeTransfersForChat.take(3).forEach { stat ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "${if (stat.isOutgoing) "↑" else "↓"} ${stat.fileName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (stat.isPaused) {
                                            "${(stat.progressFraction * 100).toInt()}% • ${strings.pausedLabel}"
                                        } else {
                                            "${(stat.progressFraction * 100).toInt()}% • ${ChatFileUtils.formatSpeed(stat.speedBytesPerSec)}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (stat.isPaused) {
                                            AmberWarning
                                        } else if (stat.isWifiTurbo) {
                                            EmeraldSuccess
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                    )
                                    if (stat.isOutgoing) {
                                        IconButton(
                                            onClick = {
                                                if (stat.isPaused) onResumeTransfer(stat.messageId)
                                                else onPauseTransfer(stat.messageId)
                                            },
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("hud_pause_resume_${stat.messageId}"),
                                        ) {
                                            Icon(
                                                imageVector = if (stat.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                                contentDescription = if (stat.isPaused) "Resume transfer" else "Pause transfer",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onCancelTransfer(stat.messageId) },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .testTag("hud_cancel_${stat.messageId}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = strings.cancelAndDelete,
                                            tint = CrimsonError,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { stat.progressFraction },
                                    color = if (stat.isPaused) AmberWarning else if (stat.isWifiTurbo) EmeraldSuccess else BrandTeal,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                )
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "${ChatFileUtils.formatFileSize(stat.bytesTransferred)} / ${ChatFileUtils.formatFileSize(stat.totalBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (stat.etaSeconds > 0L && !stat.isPaused) {
                                        Text(
                                            text = "${stat.etaSeconds}s left",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(displayedMessages, key = { it.id }) { message ->
                    val isPlayingThis = playingMessageId == message.id
                    MessageBubble(
                        message = message,
                        showSenderName = isGroupChat && !message.isOutgoing,
                        localDeviceId = localDeviceId,
                        isPlayingAudio = isPlayingThis,
                        audioProgress = if (isPlayingThis) playbackProgressFraction else 0f,
                        voicePlaybackSpeed = voicePlaybackSpeed,
                        transferFraction = transferProgress[message.id],
                        transferStat = transferStats[message.id],
                        transcript = transcriptsByMessageId[message.id],
                        isTranscribing = message.id in transcribingMessageIds,
                        onConvertVoiceToText = { onTranscribeVoiceNote(message) },
                        onCycleVoiceSpeed = onCycleVoicePlaybackSpeed,
                        onPauseTransfer = { onPauseTransfer(message.id) },
                        onResumeTransfer = { onResumeTransfer(message.id) },
                        onCancelTransfer = { onCancelTransfer(message.id) },
                        onVotePoll = { optIdx -> onVotePoll(message.id, optIdx) },
                        onOpenLocationPin = { onOpenLocationPin(message.id) },
                        onStopLiveLocation = onStopLiveLocation,
                        onImageClick = {
                            if (!message.isViewOnce || (!message.isViewOnceOpened && !message.isOutgoing)) {
                                fullScreenImageMessage = message
                            }
                        },
                        onDownloadImageClick = { triggerImageDownload(message) },
                        onPlayVoiceClick = { path -> onToggleVoicePlayback(message.id, path) },
                        onOpenFileClick = { path, mime ->
                            ChatFileUtils.openFileWithSystemViewer(context, path, mime)
                        },
                        onDownloadFileClick = { triggerFileDownload(message) },
                        onLongPress = { actionTargetMessage = message },
                    )
                }
            }
        }
    }

    actionTargetMessage?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTargetMessage = null },
            title = { Text("Message Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        quickReactions.forEach { emoji ->
                            Surface(
                                shape = CircleShape,
                                color = if (target.reaction == emoji) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onToggleReaction(target.id, emoji)
                                        actionTargetMessage = null
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(text = emoji, fontSize = 20.sp)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSetReplyingTo(target)
                                actionTargetMessage = null
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Reply", style = MaterialTheme.typography.bodyLarge)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onTogglePinMessage(target.id)
                                actionTargetMessage = null
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (target.isPinned) strings.unpinMessage else strings.pinMessage,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    if (target.isOutgoing && target.messageType == MessageContentType.TEXT) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    editMessageInput = target.content
                                    editingTargetMessage = target
                                    actionTargetMessage = null
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(strings.editMessage, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (forwardTargets.isNotEmpty() && target.messageType != MessageContentType.POLL) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    forwardingTargetMessage = target
                                    actionTargetMessage = null
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(strings.forwardMessage, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (target.content.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    clipboard.setText(AnnotatedString(target.content))
                                    actionTargetMessage = null
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Copy Text", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (target.messageType == MessageContentType.VOICE_NOTE && !target.mediaPath.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onTranscribeVoiceNote(target)
                                    actionTargetMessage = null
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("transcribe_menu_action_${target.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(strings.convertToTextLabel, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (target.messageType == MessageContentType.IMAGE && !target.mediaPath.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    triggerImageDownload(target)
                                    actionTargetMessage = null
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Save Photo to Gallery", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if ((target.messageType == MessageContentType.FILE || target.messageType == MessageContentType.VIDEO) &&
                        !target.mediaPath.isNullOrBlank()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    triggerFileDownload(target)
                                    actionTargetMessage = null
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Save to Downloads", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val frac = transferProgress[target.id]
                                if (frac != null && frac < 1f) {
                                    onCancelTransfer(target.id)
                                } else {
                                    onDeleteMessage(target.id)
                                }
                                actionTargetMessage = null
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = CrimsonError)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Delete Message", style = MaterialTheme.typography.bodyLarge, color = CrimsonError)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTargetMessage = null }) { Text(strings.close) }
            },
        )
    }

    // On-device offline speech pack prompt
    if (showSpeechPackSettingsPrompt) {
        AlertDialog(
            onDismissRequest = onDismissSpeechPackSettingsPrompt,
            icon = { Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(strings.convertToTextLabel, fontWeight = FontWeight.Bold) },
            text = { Text(strings.missingSpeechPackNote, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = {
                        onDismissSpeechPackSettingsPrompt()
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    modifier = Modifier.testTag("open_speech_settings_button"),
                ) {
                    Text(strings.openSpeechSettingsLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSpeechPackSettingsPrompt) { Text(strings.close) }
            },
        )
    }

    // Edit Message Dialog
    editingTargetMessage?.let { target ->
        AlertDialog(
            onDismissRequest = { editingTargetMessage = null },
            title = { Text(strings.editMessage, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editMessageInput,
                    onValueChange = { editMessageInput = it },
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_message_input"),
                )
            },
            confirmButton = {
                Button(
                    enabled = editMessageInput.isNotBlank(),
                    onClick = {
                        onEditMessage(target.id, editMessageInput)
                        editingTargetMessage = null
                    },
                ) {
                    Text(strings.ok)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTargetMessage = null }) { Text(strings.cancel) }
            },
        )
    }

    // Forward Target Picker Dialog
    forwardingTargetMessage?.let { msgToForward ->
        AlertDialog(
            onDismissRequest = { forwardingTargetMessage = null },
            title = { Text(strings.forwardMessage, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    forwardTargets.forEach { (targetId, targetName) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onForwardMessage(msgToForward, targetId, targetName)
                                    forwardingTargetMessage = null
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AvatarBadge(name = targetName, imagePath = null, size = 36.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = targetName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { forwardingTargetMessage = null }) { Text(strings.cancel) }
            },
        )
    }

    // Pre-send Photo Quality + Caption Dialog
    pendingPhotoUri?.let { photoUri ->
        AlertDialog(
            onDismissRequest = { pendingPhotoUri = null },
            title = { Text(strings.sendPhoto, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AsyncImage(
                        model = photoUri,
                        contentDescription = "Selected photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        FilterChip(
                            selected = pendingPhotoHd,
                            onClick = { pendingPhotoHd = true },
                            label = { Text(strings.qualityHd) },
                        )
                        FilterChip(
                            selected = !pendingPhotoHd,
                            onClick = { pendingPhotoHd = false },
                            label = { Text(strings.qualityFast) },
                        )
                        FilterChip(
                            selected = pendingPhotoViewOnce,
                            onClick = { pendingPhotoViewOnce = !pendingPhotoViewOnce },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(strings.viewOnceLabel) },
                            modifier = Modifier.testTag("photo_view_once_chip"),
                        )
                    }
                    OutlinedTextField(
                        value = pendingPhotoCaption,
                        onValueChange = { pendingPhotoCaption = it },
                        placeholder = { Text(strings.optionalCaptionHint) },
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSendImage(photoUri, pendingPhotoCaption, pendingPhotoHd, pendingPhotoViewOnce)
                        pendingPhotoUri = null
                    },
                    modifier = Modifier.testTag("confirm_send_photo_button"),
                ) {
                    Text(strings.ok)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPhotoUri = null }) { Text(strings.cancel) }
            },
        )
    }

    // Pre-send Video Caption Dialog
    pendingVideoUri?.let { videoUri ->
        AlertDialog(
            onDismissRequest = { pendingVideoUri = null },
            title = { Text(strings.sendVideo, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = videoUri.lastPathSegment ?: "Video clip",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = pendingVideoCaption,
                        onValueChange = { pendingVideoCaption = it },
                        placeholder = { Text(strings.optionalCaptionHint) },
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSendVideo(videoUri, pendingVideoCaption)
                        pendingVideoUri = null
                    },
                    modifier = Modifier.testTag("confirm_send_video_button"),
                ) {
                    Text(strings.ok)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingVideoUri = null }) { Text(strings.cancel) }
            },
        )
    }

    // Create Poll Dialog
    if (showCreatePollDialog) {
        val cleanOpts = listOf(pollOpt1, pollOpt2, pollOpt3, pollOpt4).map { it.trim() }.filter { it.isNotBlank() }
        AlertDialog(
            onDismissRequest = { showCreatePollDialog = false },
            title = { Text(strings.createPoll, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pollQuestionInput,
                        onValueChange = { pollQuestionInput = it },
                        label = { Text("Question") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pollOpt1,
                        onValueChange = { pollOpt1 = it },
                        label = { Text("Option 1") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pollOpt2,
                        onValueChange = { pollOpt2 = it },
                        label = { Text("Option 2") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pollOpt3,
                        onValueChange = { pollOpt3 = it },
                        label = { Text("Option 3 (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pollOpt4,
                        onValueChange = { pollOpt4 = it },
                        label = { Text("Option 4 (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pollQuestionInput.isNotBlank() && cleanOpts.size >= 2,
                    onClick = {
                        onSendPoll(pollQuestionInput, cleanOpts)
                        showCreatePollDialog = false
                    },
                    modifier = Modifier.testTag("confirm_create_poll_button"),
                ) {
                    Text(strings.create)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePollDialog = false }) { Text(strings.cancel) }
            },
        )
    }

    // Shared Media, Videos & Docs Bottom Sheet
    if (showSharedMediaSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val photoMsgs = remember(messages) {
            messages.filter { it.messageType == MessageContentType.IMAGE && !it.isViewOnce && !it.mediaPath.isNullOrBlank() }
        }
        val videoMsgs = remember(messages) { messages.filter { it.messageType == MessageContentType.VIDEO && !it.mediaPath.isNullOrBlank() } }
        val docMsgs = remember(messages) { messages.filter { it.messageType == MessageContentType.FILE && !it.mediaPath.isNullOrBlank() } }

        ModalBottomSheet(
            onDismissRequest = { showSharedMediaSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 300.dp, max = 520.dp)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = strings.sharedMediaTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                TabRow(selectedTabIndex = sharedMediaTab) {
                    Tab(
                        selected = sharedMediaTab == 0,
                        onClick = { sharedMediaTab = 0 },
                        text = { Text("${strings.tabPhotos} (${photoMsgs.size})") },
                    )
                    Tab(
                        selected = sharedMediaTab == 1,
                        onClick = { sharedMediaTab = 1 },
                        text = { Text("${strings.tabVideos} (${videoMsgs.size})") },
                    )
                    Tab(
                        selected = sharedMediaTab == 2,
                        onClick = { sharedMediaTab = 2 },
                        text = { Text("${strings.tabDocs} (${docMsgs.size})") },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                when (sharedMediaTab) {
                    0 -> {
                        if (photoMsgs.isEmpty()) {
                            Text("No photos yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                gridItems(photoMsgs.filter { !it.mediaPath.isNullOrBlank() }, key = { it.id }) { img ->
                                    val imgPath = img.mediaPath ?: return@gridItems
                                    AsyncImage(
                                        model = File(imgPath),
                                        contentDescription = "Shared gallery photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                showSharedMediaSheet = false
                                                fullScreenImageMessage = img
                                            },
                                    )
                                }
                            }
                        }
                    }
                    1 -> {
                        if (videoMsgs.isEmpty()) {
                            Text("No videos yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(videoMsgs.filter { !it.mediaPath.isNullOrBlank() }, key = { it.id }) { vid ->
                                    val vidPath = vid.mediaPath ?: return@items
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                ChatFileUtils.openFileWithSystemViewer(context, vidPath, vid.attachmentMimeType ?: "video/*")
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Rounded.PlayCircleFilled, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(vid.attachmentName ?: "Video", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(ChatFileUtils.formatFileSize(vid.attachmentSizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            IconButton(onClick = { triggerFileDownload(vid) }) {
                                                Icon(Icons.Rounded.Download, contentDescription = "Save")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (docMsgs.isEmpty()) {
                            Text("No files yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(docMsgs.filter { !it.mediaPath.isNullOrBlank() }, key = { it.id }) { doc ->
                                    val docPath = doc.mediaPath ?: return@items
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                ChatFileUtils.openFileWithSystemViewer(context, docPath, doc.attachmentMimeType)
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Rounded.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(doc.attachmentName ?: "Document", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(ChatFileUtils.formatFileSize(doc.attachmentSizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            IconButton(onClick = { triggerFileDownload(doc) }) {
                                                Icon(Icons.Rounded.Download, contentDescription = "Save")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDisappearDialog) {
        val options = listOf(
            0L to strings.disappearOff,
            3600L to strings.disappear1h,
            86400L to strings.disappear24h,
            604800L to strings.disappear7d,
        )
        AlertDialog(
            onDismissRequest = { showDisappearDialog = false },
            icon = { Icon(Icons.Rounded.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(strings.disappearingMessages, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    options.forEach { (sec, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSetDisappearTimer(sec)
                                    showDisappearDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = disappearSeconds == sec,
                                onClick = {
                                    onSetDisappearTimer(sec)
                                    showDisappearDialog = false
                                },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDisappearDialog = false }) {
                    Text(strings.close)
                }
            },
        )
    }

    fullScreenImageMessage?.let { imgMsg ->
        val path = imgMsg.mediaPath.orEmpty()
        fun closeFullscreenViewer() {
            if (imgMsg.isViewOnce && !imgMsg.isOutgoing && !imgMsg.isViewOnceOpened) {
                onConsumeViewOnce(imgMsg.id)
            }
            fullScreenImageMessage = null
        }
        Dialog(
            onDismissRequest = { closeFullscreenViewer() },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            if (imgMsg.isViewOnce) {
                val dialogView = LocalView.current
                DisposableEffect(imgMsg.id) {
                    val window = (dialogView.parent as? DialogWindowProvider)?.window
                    runCatching {
                        window?.setFlags(
                            WindowManager.LayoutParams.FLAG_SECURE,
                            WindowManager.LayoutParams.FLAG_SECURE,
                        )
                    }
                    onDispose {
                        runCatching { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .safeDrawingPadding()
                    .clickable { closeFullscreenViewer() },
            ) {
                AsyncImage(
                    model = File(path),
                    contentDescription = "Full screen shared photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                )
                if (imgMsg.isViewOnce) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.viewOnceScreenshotNotice,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!imgMsg.isViewOnce) {
                        IconButton(
                            onClick = { triggerImageDownload(imgMsg) },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                                .testTag("fullscreen_download_image_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Save photo to Gallery",
                                tint = Color.White,
                            )
                        }
                    }
                    IconButton(
                        onClick = { closeFullscreenViewer() },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close photo preview",
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }

    largeFileRedirectName?.let { fileName ->
        AlertDialog(
            onDismissRequest = onDismissLargeFileRedirect,
            title = { Text(strings.shareHubTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(fileName, fontWeight = FontWeight.SemiBold)
                    Text(strings.chatLargeFileRedirectNotice)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDismissLargeFileRedirect()
                        onOpenFastShare()
                    },
                    modifier = Modifier.testTag("chat_redirect_fast_share_btn"),
                ) {
                    Text(strings.shareHubTitle)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissLargeFileRedirect,
                    modifier = Modifier.testTag("chat_redirect_dismiss_btn"),
                ) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

private fun wallpaperBackgroundBrush(wallpaper: ChatWallpaper, isDark: Boolean): Brush =
    when (wallpaper) {
        ChatWallpaper.DEFAULT -> if (isDark) {
            Brush.verticalGradient(listOf(Color(0xFF0B141A), Color(0xFF0E1A22)))
        } else {
            Brush.verticalGradient(listOf(ChatCanvasLight, Color(0xFFE7DFD3)))
        }
        ChatWallpaper.OCEAN -> if (isDark) {
            Brush.verticalGradient(listOf(Color(0xFF081B33), Color(0xFF0C2A4D)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFE7F1FF), Color(0xFFD5E7FF)))
        }
        ChatWallpaper.FOREST -> if (isDark) {
            Brush.verticalGradient(listOf(Color(0xFF092218), Color(0xFF0F3526)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFE8F6EF), Color(0xFFD5EDE1)))
        }
        ChatWallpaper.MIDNIGHT -> Brush.verticalGradient(
            listOf(Color(0xFF0D1321), Color(0xFF1A243B)),
        )
        ChatWallpaper.WARM_SAND -> if (isDark) {
            Brush.verticalGradient(listOf(Color(0xFF231A10), Color(0xFF312416)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFFDF5EA), Color(0xFFF6E7D2)))
        }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: Message,
    showSenderName: Boolean,
    localDeviceId: String = "",
    isPlayingAudio: Boolean,
    audioProgress: Float,
    voicePlaybackSpeed: Float = 1.0f,
    transferFraction: Float? = null,
    transferStat: TransferStats? = null,
    transcript: TranscriptEntity? = null,
    isTranscribing: Boolean = false,
    onConvertVoiceToText: () -> Unit = {},
    onCycleVoiceSpeed: () -> Unit = {},
    onPauseTransfer: () -> Unit = {},
    onResumeTransfer: () -> Unit = {},
    onCancelTransfer: () -> Unit = {},
    onVotePoll: (Int) -> Unit = {},
    onOpenLocationPin: () -> Unit = {},
    onStopLiveLocation: () -> Unit = {},
    onImageClick: () -> Unit,
    onDownloadImageClick: () -> Unit,
    onPlayVoiceClick: (String) -> Unit,
    onOpenFileClick: (String, String?) -> Unit,
    onDownloadFileClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val isOutgoing = message.isOutgoing
    val isDark = MaterialTheme.colorScheme.background.red < 0.25f
    val bubbleColor = if (isOutgoing) {
        if (isDark) OutgoingBubbleDark else OutgoingBubbleLight
    } else {
        MaterialTheme.colorScheme.surface
    }
    val textColor = when {
        isOutgoing && isDark -> Color.White
        isOutgoing -> InkPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val metaColor = if (isOutgoing && isDark) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
    val outgoingSurfaceTint = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f)
    val outgoingAccentTint = if (isDark) Color.White else MaterialTheme.colorScheme.primary
    val isViewOnceImage = message.messageType == MessageContentType.IMAGE && message.isViewOnce
    val isImage = message.messageType == MessageContentType.IMAGE && !message.mediaPath.isNullOrBlank() && !isViewOnceImage
    val isVoice = message.messageType == MessageContentType.VOICE_NOTE && !message.mediaPath.isNullOrBlank()
    val isFile = message.messageType == MessageContentType.FILE && !message.mediaPath.isNullOrBlank()
    val isVideo = message.messageType == MessageContentType.VIDEO && !message.mediaPath.isNullOrBlank()
    val isPoll = message.messageType == MessageContentType.POLL
    val isLocation = message.messageType == MessageContentType.LOCATION

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isOutgoing) 18.dp else 4.dp,
                    bottomEnd = if (isOutgoing) 4.dp else 18.dp,
                ),
                color = bubbleColor,
                border = if (isOutgoing) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                shadowElevation = if (isOutgoing) 1.dp else 0.dp,
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .combinedClickable(
                        onClick = {
                            val path = message.mediaPath
                            when {
                                isViewOnceImage && !message.isViewOnceOpened && !message.isOutgoing && !path.isNullOrBlank() -> onImageClick()
                                isImage -> onImageClick()
                                isVideo && !path.isNullOrBlank() -> onOpenFileClick(path, message.attachmentMimeType ?: "video/*")
                                isFile && !path.isNullOrBlank() -> onOpenFileClick(path, message.attachmentMimeType)
                            }
                        },
                        onLongClick = onLongPress,
                    ),
            ) {
                Column(
                    modifier = if (isImage) {
                        Modifier.padding(6.dp)
                    } else {
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    },
                ) {
                    if (showSenderName && !message.senderDisplayName.isNullOrBlank()) {
                        Text(
                            text = message.senderDisplayName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }

                    if (!message.replyPreview.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                        ) {
                            Text(
                                text = message.replyPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor.copy(alpha = 0.9f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }

                    when {
                        isViewOnceImage -> {
                            val opened = message.isViewOnceOpened || message.mediaPath.isNullOrBlank()
                            val canOpen = !opened && !message.isOutgoing
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (opened) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                } else if (isOutgoing) {
                                    outgoingSurfaceTint
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .then(
                                        if (canOpen) {
                                            Modifier.clickable { onImageClick() }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .testTag("view_once_photo_card_${message.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (opened || isOutgoing) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        tint = if (opened) metaColor else if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (opened) strings.viewOnceOpenedLabel else strings.viewOnceLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (opened) metaColor else textColor,
                                        )
                                        if (!opened) {
                                            Text(
                                                text = if (isOutgoing) strings.viewOnceScreenshotNotice else "Tap to open once",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = metaColor,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        isImage -> {
                            val path = message.mediaPath.orEmpty()
                            Box(modifier = Modifier.fillMaxWidth()) {
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = "Shared photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 150.dp, max = 250.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onImageClick() },
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.58f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(38.dp),
                                ) {
                                    IconButton(
                                        onClick = onDownloadImageClick,
                                        modifier = Modifier.testTag("download_image_${message.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Save photo to Gallery",
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                }
                            }
                            if (message.content.isNotBlank() && message.content != "📷 Photo") {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                        isVideo -> {
                            val path = message.mediaPath.orEmpty()
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenFileClick(path, message.attachmentMimeType ?: "video/*") },
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircleFilled,
                                        contentDescription = "Play short video",
                                        tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = message.attachmentName ?: "Short Video",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = textColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${ChatFileUtils.formatFileSize(message.attachmentSizeBytes)} • Tap to play",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor,
                                        )
                                    }
                                    IconButton(
                                        onClick = onDownloadFileClick,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .testTag("download_video_${message.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Save video to Downloads",
                                            tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                        isVoice -> {
                            val path = message.mediaPath.orEmpty()
                            val speedLabel = when (voicePlaybackSpeed) {
                                1.5f -> "1.5x"
                                2.0f -> "2x"
                                else -> "1x"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.widthIn(min = 210.dp, max = 270.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    IconButton(onClick = { onPlayVoiceClick(path) }) {
                                        Icon(
                                            imageVector = if (isPlayingAudio) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlayingAudio) "Pause voice note" else "Play voice note",
                                            tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    LinearProgressIndicator(
                                        progress = { audioProgress.coerceIn(0f, 1f) },
                                        color = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        trackColor = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = DateTimeUtils.formatCallDuration((message.mediaDurationMs / 1000L).coerceAtLeast(1L)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaColor,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    onClick = onCycleVoiceSpeed,
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.testTag("voice_speed_pill_${message.id}"),
                                ) {
                                    Text(
                                        text = speedLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            if (transcript?.transcriptText.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Surface(
                                    onClick = onConvertVoiceToText,
                                    enabled = !isTranscribing,
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.testTag("voice_convert_to_text_${message.id}"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        if (isTranscribing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                strokeWidth = 2.dp,
                                                color = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Subtitles,
                                                contentDescription = strings.convertToTextLabel,
                                                tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                        Text(
                                            text = if (isTranscribing) strings.transcribingLabel else strings.convertToTextLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            } else {
                                val transcriptBody = transcript?.transcriptText.orEmpty()
                                Spacer(modifier = Modifier.height(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .widthIn(min = 210.dp, max = 270.dp)
                                        .testTag("voice_transcript_card_${message.id}"),
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                        Text(
                                            text = strings.transcriptTitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = metaColor,
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = transcriptBody,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = textColor,
                                        )
                                    }
                                }
                            }
                        }
                        isFile -> {
                            val path = message.mediaPath.orEmpty()
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenFileClick(path, message.attachmentMimeType) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = message.attachmentName ?: "File Attachment",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = textColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${ChatFileUtils.formatFileSize(message.attachmentSizeBytes)} • Tap to open",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor,
                                        )
                                    }
                                    IconButton(
                                        onClick = onDownloadFileClick,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .testTag("download_file_${message.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Save file to Downloads",
                                            tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                        isPoll -> {
                            val poll = PollContentCodec.decode(message.content)
                            if (poll != null) {
                                val totalVotes = poll.options.sumOf { it.voterIds.size }.coerceAtLeast(1)
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.widthIn(min = 210.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.Poll,
                                            contentDescription = null,
                                            tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = poll.question,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = textColor,
                                        )
                                    }
                                    poll.options.forEachIndexed { idx, opt ->
                                        val frac = opt.voterIds.size.toFloat() / totalVotes.toFloat()
                                        Surface(
                                            onClick = { onVotePoll(idx) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = opt.text,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Medium,
                                                        color = textColor,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Text(
                                                        text = "${opt.voterIds.size}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                LinearProgressIndicator(
                                                    progress = { frac.coerceIn(0f, 1f) },
                                                    color = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(2.dp)),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = textColor,
                                )
                            }
                        }
                        isLocation -> {
                            val pin = LocationPinCodec.decode(message.content)
                            if (pin != null) {
                                val isLiveNow = pin.isCurrentlyLive()
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .widthIn(min = 210.dp, max = 260.dp)
                                        .testTag("location_pin_card_${message.id}"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isLiveNow) EmeraldSoft else outgoingSurfaceTint,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.LocationOn,
                                                    contentDescription = null,
                                                    tint = if (isLiveNow) EmeraldSuccess else if (isOutgoing) outgoingAccentTint else BrandTeal,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = pin.label.ifBlank { strings.locationPinTitle },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = textColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (isLiveNow) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = EmeraldSoft,
                                                    ) {
                                                        Text(
                                                            text = "LIVE",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = EmeraldSuccess,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = LocationGeoMath.formatCoords(pin.latitude, pin.longitude),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = metaColor,
                                            )
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Surface(
                                            onClick = onOpenLocationPin,
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("open_location_map_${message.id}"),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Navigation,
                                                    contentDescription = null,
                                                    tint = if (isOutgoing) outgoingAccentTint else BrandTeal,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (isOutgoing) strings.viewOnMapLabel else strings.navigateToPinLabel,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isOutgoing) outgoingAccentTint else BrandTeal,
                                                )
                                            }
                                        }
                                        if (isOutgoing && isLiveNow) {
                                            Surface(
                                                onClick = onStopLiveLocation,
                                                shape = RoundedCornerShape(10.dp),
                                                color = CrimsonError.copy(alpha = 0.14f),
                                                modifier = Modifier.testTag("bubble_stop_live_${message.id}"),
                                            ) {
                                                Text(
                                                    text = strings.stopLiveLocationButton,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = CrimsonError,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = textColor,
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge,
                                color = textColor,
                            )
                        }
                    }

                    if (transferFraction != null && transferFraction in 0.0f..0.999f) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            LinearProgressIndicator(
                                progress = { transferFraction.coerceIn(0f, 1f) },
                                color = if (transferStat?.isPaused == true) AmberWarning else if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                trackColor = if (isOutgoing) outgoingSurfaceTint else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                            )
                            Text(
                                text = if (transferStat?.isPaused == true) {
                                    "${(transferFraction * 100).toInt()}% ⏸"
                                } else if (transferStat != null && transferStat.speedBytesPerSec > 0L) {
                                    val prefix = if (transferStat.isWifiTurbo) "⚡ " else ""
                                    "${(transferFraction * 100).toInt()}% • $prefix${ChatFileUtils.formatSpeed(transferStat.speedBytesPerSec)}"
                                } else {
                                    "${(transferFraction * 100).toInt()}%"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = metaColor,
                                fontWeight = FontWeight.Bold,
                            )
                            if (isOutgoing) {
                                IconButton(
                                    onClick = {
                                        if (transferStat?.isPaused == true) onResumeTransfer()
                                        else onPauseTransfer()
                                    },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("bubble_pause_resume_${message.id}"),
                                ) {
                                    Icon(
                                        imageVector = if (transferStat?.isPaused == true) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                        contentDescription = if (transferStat?.isPaused == true) "Resume transfer" else "Pause transfer",
                                        tint = if (isOutgoing) outgoingAccentTint else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = onCancelTransfer,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("bubble_cancel_${message.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel & Delete",
                                    tint = CrimsonError,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        if (!isOutgoing && message.relayHops >= 2) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = strings.meshRelayBadge,
                                tint = BrandTeal,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "${message.relayHops}h • ",
                                style = MaterialTheme.typography.labelSmall,
                                color = BrandTeal,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (message.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = metaColor,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        if (message.expiresAt != null) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = "Disappearing message",
                                tint = metaColor,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        if (message.isEdited) {
                            Text(
                                text = "edited • ",
                                style = MaterialTheme.typography.labelSmall,
                                color = metaColor,
                            )
                        }
                        Text(
                            text = DateTimeUtils.formatMessageTime(message.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = metaColor,
                        )
                        if (isOutgoing) {
                            Spacer(modifier = Modifier.width(5.dp))
                            MessageStatusIndicator(status = message.status, tint = metaColor)
                        }
                    }
                }
            }

            if (!message.reaction.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp),
                ) {
                    Text(
                        text = message.reaction,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageStatusIndicator(
    status: MessageStatus,
    tint: Color,
) {
    when (status) {
        MessageStatus.PENDING -> Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = "Pending",
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        MessageStatus.SENT -> Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = "Sent",
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        MessageStatus.DELIVERED -> Icon(
            imageVector = Icons.Rounded.DoneAll,
            contentDescription = "Delivered",
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
        MessageStatus.READ -> Icon(
            imageVector = Icons.Rounded.DoneAll,
            contentDescription = "Read",
            tint = Color(0xFF93E2FF),
            modifier = Modifier.size(15.dp),
        )
        MessageStatus.FAILED -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = "Failed",
            tint = Color(0xFFFFB4AB),
            modifier = Modifier.size(14.dp),
        )
    }
}
