package com.example.ui.viewmodel

import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.audio.PendingVoiceDraft
import com.example.audio.TranscriptionResult
import com.example.audio.WalkieSpeakerInfo
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.LocalHotspotInfo
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.TranscriptEntity
import com.example.data.repository.ChatWallpaper
import com.example.location.LiveLocationSessionState
import com.example.messaging.Message
import com.example.messaging.TransferStats
import com.example.util.AppLanguage
import com.example.util.ChatFileUtils
import com.example.util.Constants
import com.example.util.ImageCompressionUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(private val container: AppContainer) : ViewModel() {
    private val peerIdFlow = MutableStateFlow<String?>(null)

    private val _draftMessage = MutableStateFlow("")
    val draftMessage: StateFlow<String> = _draftMessage.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _replyingTo = MutableStateFlow<Message?>(null)
    val replyingTo: StateFlow<Message?> = _replyingTo.asStateFlow()

    private val _chatFeedback = MutableStateFlow<String?>(null)
    val chatFeedback: StateFlow<String?> = _chatFeedback.asStateFlow()

    private val _transcribingMessageIds = MutableStateFlow<Set<String>>(emptySet())
    val transcribingMessageIds: StateFlow<Set<String>> = _transcribingMessageIds.asStateFlow()

    private val _showSpeechPackSettingsPrompt = MutableStateFlow(false)
    val showSpeechPackSettingsPrompt: StateFlow<Boolean> = _showSpeechPackSettingsPrompt.asStateFlow()

    private val _largeFileRedirectName = MutableStateFlow<String?>(null)
    val largeFileRedirectName: StateFlow<String?> = _largeFileRedirectName.asStateFlow()

    val transcriptsByMessageId: StateFlow<Map<String, TranscriptEntity>> =
        container.database.transcriptDao().observeAll()
            .map { list -> list.associateBy { it.messageId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val messages: StateFlow<List<Message>> = peerIdFlow
        .filterNotNull()
        .flatMapLatest { id -> container.messageManager.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val transferProgress: StateFlow<Map<String, Float>> = container.messageManager.transferProgress
    val transferStats: StateFlow<Map<String, TransferStats>> = container.messageManager.transferStats
    val localHotspotInfo: StateFlow<LocalHotspotInfo> = container.connectionManager.localHotspotInfo
    val localWifiIp: StateFlow<String?> = container.connectionManager.localWifiIp

    val disappearSeconds: StateFlow<Long> = combine(
        peerIdFlow,
        container.identityManager.userProfile,
    ) { peerId, profile ->
        if (peerId.isNullOrBlank()) 0L else profile.disappearSecondsFor(peerId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val peerDevice: StateFlow<DeviceEntity?> = peerIdFlow
        .filterNotNull()
        .flatMapLatest { id -> container.deviceRepository.observeDevice(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val groupRoom: StateFlow<GroupRoomEntity?> = combine(
        peerIdFlow,
        container.messageManager.allGroups,
    ) { peerId, groups ->
        if (peerId != null && peerId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            val roomId = peerId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
            groups.firstOrNull { it.roomId == roomId }
                ?: GroupRoomEntity(
                    roomId = roomId,
                    roomName = if (roomId == Constants.MESH_PUBLIC_ROOM_ID) {
                        Constants.MESH_PUBLIC_ROOM_NAME
                    } else {
                        "Mesh Group"
                    },
                    createdBy = "Nearby",
                    createdAt = 0L,
                    isMeshPublic = roomId == Constants.MESH_PUBLIC_ROOM_ID,
                )
        } else {
            null
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val chatWallpaper: StateFlow<ChatWallpaper> = container.identityManager.userProfile
        .map { it.chatWallpaper }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatWallpaper.DEFAULT)

    val connectionState: StateFlow<ConnectionState> = container.connectionManager.connectionState
    val connectedPeer: StateFlow<ConnectedPeer?> = container.connectionManager.connectedPeer
    val connectedPeers: StateFlow<List<ConnectedPeer>> = container.connectionManager.connectedPeers
    val isPeerWifiNearby: StateFlow<Boolean> = combine(
        peerIdFlow,
        container.connectionManager.wifiDiscoveredPeers,
    ) { peerId, peers ->
        !peerId.isNullOrBlank() && peers.any { it.deviceId == peerId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val isPeerConnecting: StateFlow<Boolean> = combine(
        peerIdFlow,
        container.connectionManager.connectingPeerIds,
    ) { peerId, ids ->
        !peerId.isNullOrBlank() && peerId in ids
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val meshHopCount: StateFlow<Int> = combine(
        peerIdFlow,
        container.connectionManager.connectedPeers,
        container.connectionManager.meshReachablePeers,
    ) { peerId, directPeers, meshMap ->
        if (peerId.isNullOrBlank() || peerId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            0
        } else if (directPeers.any { it.deviceId == peerId }) {
            1
        } else {
            meshMap[peerId]?.hopCount ?: 0
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val localDeviceId: StateFlow<String> = container.identityManager.userProfile
        .map { it.deviceId }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            container.identityManager.cachedProfile.deviceId,
        )

    val isRecordingVoice: StateFlow<Boolean> = container.voiceNoteManager.isRecording
    val recordingDurationMs: StateFlow<Long> = container.voiceNoteManager.recordingDurationMs
    val recordingAmplitude: StateFlow<Float> = container.voiceNoteManager.recordingAmplitude
    val pendingVoiceDraft: StateFlow<PendingVoiceDraft?> = container.voiceNoteManager.pendingDraft
    val isVoicePreviewPlaying: StateFlow<Boolean> = container.voiceNoteManager.isPreviewPlaying
    val playingMessageId: StateFlow<String?> = container.voiceNoteManager.playingMessageId
    val playbackProgressFraction: StateFlow<Float> = container.voiceNoteManager.playbackProgressFraction
    val voicePlaybackSpeed: StateFlow<Float> = container.voiceNoteManager.playbackSpeed

    val isWalkieTransmitting: StateFlow<Boolean> = container.groupAudioEngine.isWalkieTransmitting
    val walkieMicLevel: StateFlow<Float> = container.groupAudioEngine.walkieMicLevel
    val activeWalkieSpeaker: StateFlow<WalkieSpeakerInfo?> = container.groupAudioEngine.activeWalkieSpeaker
    val liveLocationSession: StateFlow<LiveLocationSessionState> = container.locationShareManager.liveSession

    init {
        viewModelScope.launch {
            container.groupAudioEngine.walkieFeedbackMessage.collect { msg ->
                if (!msg.isNullOrBlank()) {
                    _chatFeedback.value = msg
                    container.groupAudioEngine.clearWalkieFeedback()
                }
            }
        }
    }

    val forwardTargets: StateFlow<List<Pair<String, String>>> = combine(
        peerIdFlow,
        container.deviceRepository.allDevices,
        container.messageManager.allGroups,
    ) { currentPeerId, devices, groups ->
        val groupTargets = groups
            .map { "${Constants.GROUP_CONVERSATION_PREFIX}${it.roomId}" to it.roomName }
        val peerTargets = devices
            .filter { !it.isOnlinePeer && !it.isBlocked }
            .map { it.id to it.displayName }
        (groupTargets + peerTargets)
            .distinctBy { it.first }
            .filter { it.first != currentPeerId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun openChat(peerDeviceId: String) {
        peerIdFlow.value = peerDeviceId
        container.messageManager.setActiveChatPeer(peerDeviceId)
        container.notificationHelper.clearMessageNotification(peerDeviceId)
    }

    fun closeChat() {
        container.voiceNoteManager.stopPlayback()
        container.voiceNoteManager.cancelRecording()
        container.voiceNoteManager.discardDraft()
        container.groupAudioEngine.stopWalkieTransmit()
        container.messageManager.setActiveChatPeer(null)
    }

    override fun onCleared() {
        container.voiceNoteManager.stopPlayback()
        container.voiceNoteManager.cancelRecording()
        container.voiceNoteManager.discardDraft()
        container.groupAudioEngine.stopWalkieTransmit()
        super.onCleared()
    }

    fun clearFeedback() {
        _chatFeedback.value = null
    }

    fun updateDraft(text: String) {
        _draftMessage.value = text
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setDisappearTimer(seconds: Long) {
        val convId = peerIdFlow.value ?: return
        viewModelScope.launch {
            container.userPreferencesRepository.setConversationDisappearTimer(convId, seconds)
        }
    }

    fun setReplyingTo(message: Message?) {
        _replyingTo.value = message
    }

    fun sendMessage() {
        val peerId = peerIdFlow.value ?: return
        val text = _draftMessage.value.trim()
        if (text.isEmpty()) return
        val reply = _replyingTo.value
        _draftMessage.value = ""
        _replyingTo.value = null
        viewModelScope.launch {
            container.messageManager.sendMessage(
                peerDeviceId = peerId,
                rawText = text,
                replyToMessageId = reply?.id,
                replyPreview = reply?.let { buildReplyPreview(it) },
            )
        }
    }

    fun sendImageMessage(
        imageUri: Uri,
        caption: String = "",
        preserveHdOriginal: Boolean = true,
        isViewOnce: Boolean = false,
    ) {
        val peerId = peerIdFlow.value ?: return
        val finalCaption = caption.trim().ifBlank { _draftMessage.value.trim() }
        if (finalCaption.isNotEmpty() && caption.isBlank()) {
            _draftMessage.value = ""
        }
        viewModelScope.launch {
            val ok = container.messageManager.sendImageMessage(
                peerDeviceId = peerId,
                imageUri = imageUri,
                caption = finalCaption,
                preserveHdOriginal = preserveHdOriginal,
                isViewOnce = isViewOnce,
            )
            if (!ok && connectionState.value == ConnectionState.CONNECTED) {
                _chatFeedback.value = "Photo queued locally (up to 100 MB HD supported)."
            }
        }
    }

    fun consumeViewOnceMessage(messageId: String) {
        viewModelScope.launch {
            container.messageManager.consumeViewOnceMessage(messageId)
        }
    }

    fun cycleVoicePlaybackSpeed() {
        container.voiceNoteManager.cyclePlaybackSpeed()
    }

    fun dismissLargeFileRedirect() {
        _largeFileRedirectName.value = null
    }

    fun sendFileMessage(fileUri: Uri) {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) {
                ChatFileUtils.inspectUriMeta(container.appContext, fileUri)
            }
            if (meta != null && meta.sizeBytes > Constants.MAX_ORDINARY_CHAT_FILE_BYTES) {
                val isBn = container.identityManager.cachedProfile.appLanguage == AppLanguage.BENGALI
                _largeFileRedirectName.value = meta.fileName
                _chatFeedback.value = if (isBn) {
                    "২৫ MB-এর বড় ফাইল সাধারণ চ্যাটে পাঠানো যাবে না — File Sharing ব্যবহার করুন।"
                } else {
                    "Files larger than 25 MB cannot be sent in chat. Use File Sharing instead."
                }
                return@launch
            }
            val sentOrQueued = container.messageManager.sendFileMessage(peerId, fileUri)
            if (!sentOrQueued && connectionState.value == ConnectionState.CONNECTED) {
                val isBn = container.identityManager.cachedProfile.appLanguage == AppLanguage.BENGALI
                _chatFeedback.value = if (isBn) {
                    "চ্যাটে সর্বোচ্চ ২৫ MB পর্যন্ত ফাইল পাঠানো যাবে।"
                } else {
                    "Could not attach file (chat limit is 25 MB; use File Sharing for large files)."
                }
            }
        }
    }

    fun sendVideoMessage(videoUri: Uri, caption: String = "") {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) {
                ChatFileUtils.inspectUriMeta(container.appContext, videoUri)
            }
            if (meta != null && meta.sizeBytes > Constants.MAX_ORDINARY_CHAT_VIDEO_BYTES) {
                val isBn = container.identityManager.cachedProfile.appLanguage == AppLanguage.BENGALI
                _largeFileRedirectName.value = meta.fileName
                _chatFeedback.value = if (isBn) {
                    "২৫ MB-এর বড় ভিডিও সাধারণ চ্যাটে পাঠানো যাবে না — File Sharing ব্যবহার করুন।"
                } else {
                    "Videos larger than 25 MB cannot be sent in chat. Use File Sharing instead."
                }
                return@launch
            }
            val sentOrQueued = container.messageManager.sendVideoMessage(peerId, videoUri, caption)
            if (!sentOrQueued && connectionState.value == ConnectionState.CONNECTED) {
                val isBn = container.identityManager.cachedProfile.appLanguage == AppLanguage.BENGALI
                _chatFeedback.value = if (isBn) {
                    "চ্যাটে সর্বোচ্চ ২৫ MB পর্যন্ত ভিডিও পাঠানো যাবে।"
                } else {
                    "Could not attach video (chat limit is 25 MB; use File Sharing for large videos)."
                }
            }
        }
    }

    fun pauseTransfer(messageId: String) {
        container.messageManager.pauseTransfer(messageId)
    }

    fun resumeTransfer(messageId: String) {
        container.messageManager.resumeTransfer(messageId)
    }

    fun cancelTransfer(messageId: String) {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            container.messageManager.cancelAndDeleteTransfer(peerId, messageId)
        }
    }

    fun editMessage(messageId: String, newText: String) {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            container.messageManager.editMessage(peerId, messageId, newText)
        }
    }

    fun togglePinMessage(messageId: String) {
        viewModelScope.launch {
            container.messageManager.togglePinMessage(messageId)
        }
    }

    fun forwardMessage(message: Message, targetConversationId: String, targetName: String) {
        viewModelScope.launch {
            val ok = container.messageManager.forwardMessage(message, targetConversationId)
            if (ok) {
                _chatFeedback.value = "Forwarded to $targetName"
            }
        }
    }

    fun sendPoll(question: String, options: List<String>) {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            container.messageManager.sendPollMessage(peerId, question, options)
        }
    }

    fun voteOnPoll(messageId: String, optionIndex: Int) {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            container.messageManager.voteOnPoll(peerId, messageId, optionIndex)
        }
    }

    fun isWifiTurboReady(): Boolean =
        peerIdFlow.value?.let { container.messageManager.hasWifiTurboLink(it) } == true

    fun hasHotspotPermissions(): Boolean = container.permissionManager.hasHotspotPermissions()

    fun requiredHotspotPermissions(): List<String> = container.permissionManager.requiredHotspotPermissions()

    fun startHotspotBoost() {
        container.connectionManager.startHotspotBoost()
    }

    fun stopHotspotBoost() {
        container.connectionManager.stopHotspotBoost()
    }

    fun startVoiceRecording(): Boolean {
        val started = container.voiceNoteManager.startRecording()
        if (!started) {
            _chatFeedback.value = "Unable to access microphone for voice note."
        }
        return started
    }

    fun stopAndSendVoiceNote() {
        val draft = container.voiceNoteManager.finishRecordingToDraft()
        if (draft == null) {
            _chatFeedback.value = "Hold or record at least 1 second for a voice note."
        }
    }

    fun toggleVoiceDraftPreview() {
        container.voiceNoteManager.toggleDraftPreview()
    }

    fun discardVoiceDraft() {
        container.voiceNoteManager.discardDraft()
    }

    fun sendVoiceDraft() {
        val peerId = peerIdFlow.value ?: run {
            container.voiceNoteManager.discardDraft()
            return
        }
        viewModelScope.launch {
            val recorded = container.voiceNoteManager.finalizeDraftToSend()
            if (recorded == null) {
                _chatFeedback.value = "Unable to encode voice note."
                return@launch
            }
            container.messageManager.sendVoiceNoteMessage(peerId, recorded)
        }
    }

    fun cancelVoiceRecording() {
        container.voiceNoteManager.cancelRecording()
    }

    fun startWalkieTalkie(): Boolean {
        val peerId = peerIdFlow.value ?: return false
        if (!container.permissionManager.hasRecordAudioPermission()) {
            _chatFeedback.value = "Microphone permission is required for Walkie-Talkie."
            return false
        }
        if (connectedPeers.value.isEmpty() &&
            meshHopCount.value < 2 &&
            container.connectionManager.meshReachablePeers.value.isEmpty()
        ) {
            _chatFeedback.value = "Connect to a nearby phone first to use Walkie-Talkie."
            return false
        }
        return container.groupAudioEngine.startWalkieTransmit(peerId)
    }

    fun stopWalkieTalkie() {
        container.groupAudioEngine.stopWalkieTransmit()
    }

    fun toggleVoicePlayback(messageId: String, filePath: String) {
        container.voiceNoteManager.togglePlayback(messageId, filePath)
    }

    fun toggleReaction(messageId: String, emoji: String) {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            container.messageManager.toggleReaction(peerId, messageId, emoji)
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            container.messageManager.deleteMessage(messageId)
        }
    }

    fun retryPending() {
        val peerId = peerIdFlow.value ?: return
        viewModelScope.launch {
            container.messageManager.flushPendingMessages(peerId)
        }
    }

    fun toggleTrust() {
        val device = peerDevice.value ?: return
        viewModelScope.launch {
            container.deviceRepository.setTrusted(device.id, !device.isTrusted)
        }
    }

    fun downloadImageToGallery(
        messageId: String,
        sourcePath: String,
        onFallbackExport: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                ImageCompressionUtils.saveImageToGallery(container.appContext, sourcePath, messageId)
            }
            if (saved) {
                _chatFeedback.value = "Photo saved to Gallery (Pictures/NEAR TALK)."
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                onFallbackExport(sourcePath)
            } else {
                _chatFeedback.value = "Could not save photo to Gallery."
            }
        }
    }

    fun downloadFileToDownloads(
        message: Message,
        onFallbackExport: (sourcePath: String, suggestedName: String, mimeType: String) -> Unit,
    ) {
        val sourcePath = message.mediaPath ?: return
        val fileName = message.attachmentName?.takeIf { it.isNotBlank() } ?: "neartalk_file"
        val mime = message.attachmentMimeType?.takeIf { it.isNotBlank() } ?: "*/*"
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                ChatFileUtils.saveFileToDownloads(container.appContext, sourcePath, fileName, mime)
            }
            if (saved) {
                _chatFeedback.value = "Saved '$fileName' to Downloads/NEAR TALK."
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                onFallbackExport(sourcePath, fileName, mime)
            } else {
                _chatFeedback.value = "Could not save file to Downloads."
            }
        }
    }

    fun exportMediaToUri(
        sourcePath: String,
        destUri: Uri,
        isImage: Boolean,
        label: String,
    ) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (isImage) {
                    ImageCompressionUtils.copyLocalImageToUri(container.appContext, sourcePath, destUri)
                } else {
                    ChatFileUtils.copyLocalFileToUri(container.appContext, sourcePath, destUri)
                }
            }
            _chatFeedback.value = if (ok) {
                "$label saved to device."
            } else {
                "Could not save $label."
            }
        }
    }

    fun blockPeer(onBlocked: () -> Unit) {
        val device = peerDevice.value ?: return
        viewModelScope.launch {
            container.deviceRepository.setBlocked(device.id, true)
            if (connectedPeers.value.any { it.deviceId == device.id }) {
                container.connectionManager.disconnect(peerDeviceId = device.id)
            }
            onBlocked()
        }
    }

    fun startVoiceCall(): Boolean {
        val peerId = peerIdFlow.value
        val started = container.callManager.startOutgoingCall(targetPeerId = peerId, isVideo = false)
        if (!started) {
            _chatFeedback.value = container.callManager.callInfo.value.failureReason
                ?: "Could not start voice call."
        }
        return started
    }

    fun startVideoCall(): Boolean {
        val peerId = peerIdFlow.value
        val started = container.callManager.startOutgoingCall(targetPeerId = peerId, isVideo = true)
        if (!started) {
            _chatFeedback.value = container.callManager.callInfo.value.failureReason
                ?: "Could not start video call."
        }
        return started
    }

    fun reconnectToPeer(): Boolean {
        val device = peerDevice.value ?: return false
        return container.connectionManager.connectToSavedDevice(device)
    }

    fun transcribeVoiceNote(message: Message) {
        val path = message.mediaPath ?: return
        if (message.id in _transcribingMessageIds.value) return
        val langTag = if (container.identityManager.cachedProfile.appLanguage == AppLanguage.BENGALI) {
            "bn-BD"
        } else {
            "en-US"
        }
        viewModelScope.launch {
            _transcribingMessageIds.value = _transcribingMessageIds.value + message.id
            try {
                when (val result = container.voiceTranscriptionManager.transcribeVoiceNote(path, langTag)) {
                    is TranscriptionResult.Success -> {
                        val existing = container.database.transcriptDao().getByMessageId(message.id)
                        container.database.transcriptDao().upsert(
                            (existing ?: TranscriptEntity(messageId = message.id)).copy(
                                transcriptText = result.text,
                                transcriptLanguage = result.languageTag,
                                updatedAt = System.currentTimeMillis(),
                            ),
                        )
                    }
                    is TranscriptionResult.MissingOfflinePack -> {
                        _showSpeechPackSettingsPrompt.value = true
                    }
                    is TranscriptionResult.UnsupportedDevice -> {
                        _chatFeedback.value = result.reason
                    }
                    TranscriptionResult.NoSpeechDetected -> {
                        _chatFeedback.value = "No clear speech detected in this voice note."
                    }
                    is TranscriptionResult.Failed -> {
                        _chatFeedback.value = result.reason
                    }
                }
            } finally {
                _transcribingMessageIds.value = _transcribingMessageIds.value - message.id
            }
        }
    }

    fun dismissSpeechPackSettingsPrompt() {
        _showSpeechPackSettingsPrompt.value = false
    }

    fun stopLiveLocation() {
        container.locationShareManager.stopLiveSession(expired = false)
    }

    private fun buildReplyPreview(message: Message): String {
        return when {
            !message.attachmentName.isNullOrBlank() -> "📎 ${message.attachmentName}"
            else -> message.content.take(70)
        }
    }
}
