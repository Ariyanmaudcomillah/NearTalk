package com.example.online.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.online.OnlineConstants
import com.example.online.OnlineLanguage
import com.example.online.OnlineMessageDoc
import com.example.online.OnlineStrings
import com.example.online.OnlineUiState
import com.example.online.P2pMediaItem
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import java.io.File
import kotlinx.coroutines.delay

@Composable
fun OnlineChatScreen(
    uiState: OnlineUiState,
    onExitToSetup: () -> Unit,
    onFindNext: () -> Unit,
    onSendMessage: (text: String, whisper: Boolean, replyTo: OnlineMessageDoc?) -> Unit,
    onTypingChange: (Boolean) -> Unit,
    onReactMessage: (OnlineMessageDoc, String) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onUnsendMessage: (String) -> Unit,
    onExpireWhisper: (String) -> Unit,
    onStartAudioCall: () -> Unit,
    onMicDenied: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onAddFriend: () -> Unit,
    onAcceptFriendRequest: () -> Unit,
    onDeclineFriendRequest: () -> Unit,
    onConfirmUpgradeFriend: () -> Unit,
    onDismissUpgradeFriend: () -> Unit,
    onSendPhoto: (Uri) -> Unit,
    onSendFile: (Uri) -> Unit,
    onDismissMilestone: () -> Unit,
    onStartMiniGame: () -> Unit,
    onVoteMiniGame: (String) -> Unit,
    onCloseMiniGame: () -> Unit,
    onReport: (reason: String, details: String) -> Unit,
    onBlock: () -> Unit,
    onClearError: () -> Unit,
) {
    val context = LocalContext.current
    val strings = remember(uiState.language) { OnlineStrings.forLang(uiState.language) }
    val isBn = uiState.language == OnlineLanguage.BN
    val myUid = uiState.authUser?.uid.orEmpty()
    val chat = uiState.activeChat
    val partnerUid = chat?.participants?.firstOrNull { it != myUid }
    val isActive = chat?.status == "active" && !uiState.showPartnerLeftDialog
    val isPartnerTyping = partnerUid?.let { chat.typing[it] == true } ?: false
    val partnerSeenMs = partnerUid?.let {
        val raw = chat.seenBy?.get(it)
        (raw as? com.google.firebase.Timestamp)?.toDate()?.time ?: 0L
    } ?: 0L

    val friendStatus = chat?.friendState?.get("status") as? String
    val friendReqFromUid = chat?.friendState?.get("fromUid") as? String
    val friendReqFromName = (chat?.friendState?.get("fromName") as? String)
        ?: partnerUid?.let { chat.participantAliases[it] } ?: "Partner"
    val isFriend = uiState.isCurrentChatFriend
    val hasIncomingFriendRequest = !isFriend && friendStatus == "pending" && friendReqFromUid != null && friendReqFromUid != myUid
    val hasSentFriendRequest = !isFriend && friendStatus == "pending" && friendReqFromUid == myUid

    var draft by remember { mutableStateOf("") }
    var whisperMode by remember { mutableStateOf(false) }
    var replyingTo by remember { mutableStateOf<OnlineMessageDoc?>(null) }
    var editingMsg by remember { mutableStateOf<OnlineMessageDoc?>(null) }
    var reactionTarget by remember { mutableStateOf<OnlineMessageDoc?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var reportReason by remember { mutableStateOf("harassment") }
    var reportDetails by remember { mutableStateOf("") }

    val listState = rememberLazyListState()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onStartAudioCall() else onMicDenied()
    }

    // Zero-permission Photo Picker (unlocked ONLY after becoming Friends)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null && isFriend) onSendPhoto(uri)
    }

    // Zero-permission Document Picker (unlocked ONLY after becoming Friends)
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && isFriend) onSendFile(uri)
    }

    // Auto-start P2P audio call once chat becomes active
    LaunchedEffect(uiState.activeChatId, isActive) {
        if (uiState.activeChatId != null && isActive && partnerUid != null) {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                onStartAudioCall()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    // Scroll to newest message or P2P media item
    LaunchedEffect(uiState.messages.size, uiState.p2pMediaItems.size) {
        val total = uiState.messages.size + uiState.p2pMediaItems.size
        if (total > 0) {
            listState.animateScrollToItem(total)
        }
    }

    // Typing debounce
    LaunchedEffect(draft) {
        if (isActive && draft.isNotBlank()) {
            onTypingChange(true)
            delay(2500)
            onTypingChange(false)
        } else {
            onTypingChange(false)
        }
    }

    // Hardware Back exits cleanly inside Online Mode -> returns to Setup screen
    BackHandler {
        onExitToSetup()
    }

    val pulse = rememberInfiniteTransition(label = "status_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "status_alpha",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Minimal Top Bar: pulsing dot + Stranger Online / Offline (no elapsed timer), Add Friend, 3-dot menu
        Surface(
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .alpha(if (isActive) dotAlpha else 1f)
                        .background(if (isActive) EmeraldSuccess else CrimsonError, CircleShape),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (isActive) {
                                if (isFriend) {
                                    partnerUid?.let { chat.participantAliases[it] } ?: "Friend"
                                } else {
                                    strings.strangerOnline
                                }
                            } else {
                                strings.strangerOffline
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        if (isFriend) {
                            Surface(
                                color = EmeraldSuccess.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("online_chat_friend_badge"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldSuccess,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = if (isBn) "বন্ধু" else "Friend",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldSuccess,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                    if (isPartnerTyping && isActive) {
                        Text(
                            text = strings.typing,
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldSuccess,
                        )
                    }
                }

                // Audio call controls (Mute & Speaker)
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.testTag("online_call_mute_btn"),
                ) {
                    Icon(
                        imageVector = if (uiState.callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = "Mute toggle",
                        tint = if (uiState.callState.isMuted) CrimsonError else BrandTeal,
                    )
                }
                IconButton(
                    onClick = onToggleSpeaker,
                    modifier = Modifier.testTag("online_call_speaker_btn"),
                ) {
                    Icon(
                        imageVector = if (uiState.callState.isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                        contentDescription = "Speaker toggle",
                        tint = if (uiState.callState.isSpeakerOn) BrandTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Add Friend (hidden once already friends or request already sent by me)
                if (!isFriend && !hasSentFriendRequest && isActive) {
                    IconButton(
                        onClick = onAddFriend,
                        modifier = Modifier.testTag("online_chat_add_friend_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = strings.addFriend,
                            tint = BrandTeal,
                        )
                    }
                }

                // 3-dot Menu: Mini-Game, Report, Block
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("online_chat_menu_btn"),
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(strings.miniGame) },
                            leadingIcon = { Icon(Icons.Rounded.SportsEsports, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onStartMiniGame()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(strings.report) },
                            leadingIcon = { Icon(Icons.Rounded.Flag, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                showReportDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(strings.block, color = CrimsonError) },
                            leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, tint = CrimsonError) },
                            onClick = {
                                menuExpanded = false
                                onBlock()
                            },
                        )
                    }
                }
            }
        }

        // Mic permission denied retry strip (text chat continues working!)
        if (uiState.callState.status == "permission_denied") {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.micPermissionDenied,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.testTag("online_retry_mic_btn"),
                    ) {
                        Text(strings.retryMic)
                    }
                }
            }
        }

        // Moderation / Error notice
        uiState.errorMessage?.let { err ->
            Surface(
                color = CrimsonError.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(err, color = CrimsonError, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearError) { Text("OK") }
                }
            }
        }

        // Synced "Would You Rather" mini-game card
        val game = chat?.activeGame
        if (game != null && game["type"] == "wyr") {
            val optA = game["optionA"] as? String ?: ""
            val optB = game["optionB"] as? String ?: ""
            val myPick = game["pick_$myUid"] as? String
            val partnerPick = partnerUid?.let { game["pick_$it"] as? String }
            Surface(
                color = BrandTeal.copy(alpha = 0.1f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.miniGame, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), color = BrandTeal)
                        IconButton(onClick = onCloseMiniGame) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close game", modifier = Modifier.size(18.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = myPick == "A",
                            onClick = { onVoteMiniGame("A") },
                            label = { Text(optA, maxLines = 2) },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = myPick == "B",
                            onClick = { onVoteMiniGame("B") },
                            label = { Text(optB, maxLines = 2) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (partnerPick != null) {
                        Text(
                            text = "Partner picked: ${if (partnerPick == "A") optA else optB}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Incoming Friend Request Notification Banner (Accept / Decline)
        if (hasIncomingFriendRequest && isActive) {
            Surface(
                color = BrandTeal.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_incoming_friend_request_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = BrandTeal, modifier = Modifier.size(20.dp))
                    Text(
                        text = if (isBn) {
                            "$friendReqFromName আপনাকে ফ্রেন্ড রিকোয়েস্ট পাঠিয়েছেন!"
                        } else {
                            "$friendReqFromName sent you a Friend Request!"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onDeclineFriendRequest,
                        modifier = Modifier.testTag("online_decline_friend_req_btn"),
                    ) {
                        Text(if (isBn) "না" else "Decline", color = CrimsonError)
                    }
                    Button(
                        onClick = onAcceptFriendRequest,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                        modifier = Modifier.testTag("online_accept_friend_req_btn"),
                    ) {
                        Text(if (isBn) "অ্যাক্সেপ্ট" else "Accept")
                    }
                }
            }
        } else if (hasSentFriendRequest && isActive) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (isBn) {
                        "ফ্রেন্ড রিকোয়েস্ট পাঠানো হয়েছে — পার্টনারের অপেক্ষায়..."
                    } else {
                        "Friend request sent — waiting for partner..."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        // 4+4 Message Friend Milestone Prompt
        if (uiState.showFriendMilestone && !isFriend && !hasIncomingFriendRequest && !hasSentFriendRequest) {
            Surface(
                color = EmeraldSuccess.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(strings.friendMilestone, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onAddFriend) { Text(strings.addFriend) }
                    IconButton(onClick = onDismissMilestone) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Messages & P2P Media List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { Spacer(modifier = Modifier.height(6.dp)) }
            items(uiState.messages, key = { it.id }) { msg ->
                val isMine = msg.senderId == myUid
                val msgTime = msg.timestamp?.toDate()?.time ?: 0L
                val isSeen = isMine && partnerSeenMs > 0L && msgTime <= partnerSeenMs

                OnlineMessageBubble(
                    message = msg,
                    isMine = isMine,
                    isSeen = isSeen,
                    onTap = {
                        if (msg.whisper == true && msg.whisperExpired != true && !isMine) {
                            onExpireWhisper(msg.id)
                        } else {
                            reactionTarget = msg
                        }
                    },
                    onSwipeReply = { replyingTo = msg },
                )
            }
            items(uiState.p2pMediaItems, key = { "media_${it.id}" }) { media ->
                OnlineP2pMediaBubble(
                    item = media,
                    isMine = media.senderId == myUid,
                )
            }
            item { Spacer(modifier = Modifier.height(6.dp)) }
        }

        // Reply / Edit chip strip
        val activeReply = replyingTo
        val activeEdit = editingMsg
        if (activeReply != null || activeEdit != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (activeEdit != null) "Editing: ${activeEdit.text}" else "Replying to ${activeReply?.senderAlias}: ${activeReply?.text}",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            replyingTo = null
                            editingMsg = null
                            draft = ""
                        },
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Subtle P2P media connecting strip (Friends only)
        if (isFriend && isActive && !uiState.callState.isDataChannelOpen) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (isBn) {
                        "ফটো/ফাইল শেয়ারের জন্য P2P কানেকশন হচ্ছে..."
                    } else {
                        "Connecting P2P media channel for photos & files..."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }

        // Clean Composer Area: Exit & Next on the LEFT side of the message input box
        Surface(
            tonalElevation = 4.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(
                    onClick = onExitToSetup,
                    modifier = Modifier.testTag("online_chat_exit_btn"),
                ) {
                    Text(strings.exitBtn, color = CrimsonError, fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = onFindNext,
                    modifier = Modifier.testTag("online_chat_next_btn"),
                ) {
                    Text(strings.nextBtn, color = BrandTeal, fontWeight = FontWeight.Bold)
                }

                // Photo & File buttons are COMPLETELY HIDDEN in Stranger Chat; unlocked ONLY when Friends!
                if (isFriend) {
                    IconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = isActive && uiState.callState.isDataChannelOpen,
                        modifier = Modifier.testTag("online_chat_photo_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = if (isBn) "ফটো পাঠান" else "Send photo",
                            tint = if (isActive && uiState.callState.isDataChannelOpen) BrandTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                        enabled = isActive && uiState.callState.isDataChannelOpen,
                        modifier = Modifier.testTag("online_chat_file_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = if (isBn) "ফাইল পাঠান" else "Send file",
                            tint = if (isActive && uiState.callState.isDataChannelOpen) BrandTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    IconButton(
                        onClick = { whisperMode = !whisperMode },
                        modifier = Modifier.testTag("online_whisper_toggle_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = strings.whisper,
                            tint = if (whisperMode) BrandTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 500) draft = it },
                    enabled = isActive,
                    placeholder = { Text(strings.messageHint, maxLines = 1) },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("online_chat_input"),
                )

                IconButton(
                    onClick = {
                        val text = draft.trim()
                        if (text.isNotEmpty() && isActive) {
                            if (activeEdit != null) {
                                onEditMessage(activeEdit.id, text)
                                editingMsg = null
                            } else {
                                onSendMessage(text, whisperMode, activeReply)
                                replyingTo = null
                                whisperMode = false
                            }
                            draft = ""
                        }
                    },
                    enabled = isActive && draft.isNotBlank(),
                    modifier = Modifier.testTag("online_chat_send_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send",
                        tint = if (isActive && draft.isNotBlank()) BrandTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    // Reaction / Edit / Unsend Dialog
    reactionTarget?.let { target ->
        val isMine = target.senderId == myUid
        AlertDialog(
            onDismissRequest = { reactionTarget = null },
            title = { Text("Message Actions") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        OnlineConstants.ALLOWED_REACTIONS.forEach { emoji ->
                            Text(
                                text = emoji,
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier
                                    .clickable {
                                        onReactMessage(target, emoji)
                                        reactionTarget = null
                                    }
                                    .padding(4.dp),
                            )
                        }
                    }
                    if (isMine && isActive) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    editingMsg = target
                                    draft = target.text
                                    reactionTarget = null
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit")
                            }
                            OutlinedButton(
                                onClick = {
                                    onUnsendMessage(target.id)
                                    reactionTarget = null
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Unsend")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reactionTarget = null }) { Text("Close") }
            },
        )
    }

    // Report Dialog
    if (showReportDialog) {
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text(strings.report, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnlineConstants.REPORT_REASONS.forEach { reason ->
                        FilterChip(
                            selected = reportReason == reason,
                            onClick = { reportReason = reason },
                            label = { Text(reason.replace("_", " ").replaceFirstChar { it.uppercase() }) },
                        )
                    }
                    OutlinedTextField(
                        value = reportDetails,
                        onValueChange = { if (it.length <= 400) reportDetails = it },
                        label = { Text("Details (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReport(reportReason, reportDetails)
                        reportDetails = ""
                        showReportDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                ) {
                    Text(strings.report, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) { Text("Cancel") }
            },
        )
    }

    // In-Chat Guest -> Account Activation Dialog for Friend Requests
    if (uiState.showUpgradeForFriendDialog) {
        val isAcceptAction = uiState.pendingFriendAction == "accept"
        AlertDialog(
            onDismissRequest = onDismissUpgradeFriend,
            title = {
                Text(
                    text = if (isBn) "একাউন্ট চালু করুন" else "Activate Account Mode",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        if (isAcceptAction) {
                            "ফ্রেন্ড রিকোয়েস্ট অ্যাক্সেপ্ট করতে একাউন্ট মোড চালু করতে হবে। এটি সম্পূর্ণ ফ্রি এবং এতে আপনার বন্ধু ও চ্যাট হিস্ট্রি সেভ থাকবে। চালু করার সাথে সাথেই আপনারা বন্ধু হয়ে যাবেন!"
                        } else {
                            "ফ্রেন্ড রিকোয়েস্ট পাঠাতে একাউন্ট মোড চালু করতে হবে। এটি সম্পূর্ণ ফ্রি এবং এতে আপনার বন্ধু ও চ্যাট হিস্ট্রি সেভ থাকবে। চালু করার সাথে সাথেই রিকোয়েস্ট পাঠানো হবে!"
                        }
                    } else {
                        if (isAcceptAction) {
                            "Activate Account mode (free) to accept this friend request and save friends & history. You will automatically become friends right after!"
                        } else {
                            "Activate Account mode (free) to send a friend request and save friends & history. Your request will be sent automatically right after!"
                        }
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmUpgradeFriend,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                    modifier = Modifier.testTag("online_confirm_upgrade_friend_btn"),
                ) {
                    Text(if (isBn) "চালু করে এগিয়ে যান" else "Activate & Continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissUpgradeFriend,
                    modifier = Modifier.testTag("online_cancel_upgrade_friend_btn"),
                ) {
                    Text(strings.cancelSearch)
                }
            },
        )
    }

    // Centered Partner Left Popup
    if (uiState.showPartnerLeftDialog) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text(strings.partnerLeftTitle, fontWeight = FontWeight.Bold) },
            text = { Text(strings.partnerLeftBody) },
            confirmButton = {
                Button(
                    onClick = onFindNext,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                    modifier = Modifier.testTag("partner_left_find_next_btn"),
                ) {
                    Text(strings.findNext)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = onExitToSetup,
                    modifier = Modifier.testTag("partner_left_back_setup_btn"),
                ) {
                    Text(strings.backToSetup)
                }
            },
        )
    }
}

@Composable
private fun OnlineP2pMediaBubble(
    item: P2pMediaItem,
    isMine: Boolean,
) {
    val bgColor = if (isMine) BrandTeal.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    val sizeKb = (item.sizeBytes / 1024L).coerceAtLeast(1L)
    val sizeLabel = if (sizeKb >= 1024L) "%.1f MB".format(sizeKb / 1024f) else "$sizeKb KB"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isMine) 16.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 16.dp,
            ),
            modifier = Modifier.widthIn(max = 260.dp),
        ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.isImage) {
                    AsyncImage(
                        model = File(item.localPath),
                        contentDescription = item.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.InsertDriveFile,
                            contentDescription = item.fileName,
                            tint = BrandTeal,
                            modifier = Modifier.size(28.dp),
                        )
                        Column {
                            Text(item.fileName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(sizeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text(
                    text = if (item.isImage) "${item.fileName} • $sizeLabel" else "P2P file",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OnlineMessageBubble(
    message: OnlineMessageDoc,
    isMine: Boolean,
    isSeen: Boolean,
    onTap: () -> Unit,
    onSwipeReply: () -> Unit,
) {
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val bgColor = if (isMine) BrandTeal.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    val isExpiredWhisper = message.whisper == true && message.whisperExpired == true

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(message.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragAccum > 80f) onSwipeReply()
                        dragAccum = 0f
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (dragAmount > 0f) dragAccum += dragAmount
                    },
                )
            },
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isMine) 16.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 16.dp,
            ),
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clickable(onClick = onTap),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                message.replyTo?.get("text")?.takeIf { it.isNotBlank() }?.let { quoted ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.padding(bottom = 4.dp),
                    ) {
                        Text(
                            text = quoted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = if (isExpiredWhisper) "Whisper expired" else message.text,
                    fontStyle = if (isExpiredWhisper || message.whisper == true) FontStyle.Italic else FontStyle.Normal,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (message.editedAt != null) {
                        Text("edited", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (message.whisper == true) {
                        Text("whisper", style = MaterialTheme.typography.labelSmall, color = BrandTeal)
                    }
                    if (isMine) {
                        Text(
                            text = if (isSeen) "✓✓" else "✓",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSeen) BrandTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val reactionsText = message.reactions?.values?.joinToString(" ").orEmpty()
                    if (reactionsText.isNotBlank()) {
                        Text(reactionsText, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
