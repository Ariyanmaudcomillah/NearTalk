package com.example.online

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.net.Uri
import android.provider.OpenableColumns

data class OnlineUiState(
    val step: OnlineScreenStep = OnlineScreenStep.HOME,
    val language: OnlineLanguage = OnlineLanguage.EN,
    val authUser: FirebaseUser? = null,
    val userProfile: OnlineUserDoc? = null,
    val isAdmin: Boolean = false,
    val isAccountExpired: Boolean = false,
    val onlineCount: Int = 0,
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    // Active chat
    val activeChatId: String? = null,
    val activeChat: OnlineChatDoc? = null,
    val messages: List<OnlineMessageDoc> = emptyList(),
    val showPartnerLeftDialog: Boolean = false,
    val partnerLeftReason: String? = null,
    val callState: OnlineAudioCallState = OnlineAudioCallState(),
    val showFriendMilestone: Boolean = false,
    val isCurrentChatFriend: Boolean = false,
    val showUpgradeForFriendDialog: Boolean = false,
    val pendingFriendAction: String? = null, // "send" or "accept"
    val p2pMediaItems: List<P2pMediaItem> = emptyList(),
    // Social
    val directoryProfiles: List<PublicProfileDoc> = emptyList(),
    val friendRequests: List<FriendRequestDoc> = emptyList(),
    val friends: List<FriendEntryDoc> = emptyList(),
    val historyItems: List<OnlineHistoryDoc> = emptyList(),
    val selectedTranscript: LocalTranscript? = null,
)

class OnlineViewModel(application: Application) : AndroidViewModel(application) {

    val repo = OnlineRepository(application)
    val authHelper = OnlineAuthHelper(application)
    private val localStore = OnlineLocalHistoryStore(application)
    private val callManager = OnlineAudioCallManager(
        context = application,
        repo = repo,
        scope = viewModelScope,
        onMediaReceived = { item ->
            _uiState.update { it.copy(p2pMediaItems = it.p2pMediaItems + item) }
        },
    )

    private val _uiState = MutableStateFlow(OnlineUiState(authUser = authHelper.currentUser))
    val uiState: StateFlow<OnlineUiState> = _uiState.asStateFlow()

    private var heartbeatJob: Job? = null
    private var onlineCountJob: Job? = null
    private var userJob: Job? = null
    private var matchListenerJob: Job? = null
    private var chatJob: Job? = null
    private var messagesJob: Job? = null
    private var signalsJob: Job? = null
    private var socialJobs = mutableListOf<Job>()
    private var chatStartMs: Long = 0L
    private var hasDismissedMilestoneForChat: String? = null

    init {
        viewModelScope.launch {
            localStore.languageFlow.collect { lang ->
                _uiState.update { it.copy(language = lang) }
            }
        }
        viewModelScope.launch {
            callManager.state.collect { cState ->
                _uiState.update { it.copy(callState = cState) }
            }
        }
        authHelper.currentUser?.let { user ->
            attachAuthenticatedUser(user, autoOpenChat = true)
        }
    }

    fun setLanguage(lang: OnlineLanguage) {
        viewModelScope.launch { localStore.setLanguage(lang) }
    }

    fun navigateTo(step: OnlineScreenStep) {
        _uiState.update { it.copy(step = step, errorMessage = null) }
        if (step == OnlineScreenStep.DIRECTORY ||
            step == OnlineScreenStep.FRIENDS ||
            step == OnlineScreenStep.REQUESTS ||
            step == OnlineScreenStep.HISTORY
        ) {
            startSocialObserversIfNeeded()
        }
    }

    fun clearBannerMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun dismissFriendMilestone() {
        hasDismissedMilestoneForChat = _uiState.value.activeChatId
        _uiState.update { it.copy(showFriendMilestone = false) }
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = authHelper.signInWithGoogleInteractive(activityContext)) {
                is OnlineAuthResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, authUser = res.user) }
                    attachAuthenticatedUser(res.user, autoOpenChat = true)
                }
                is OnlineAuthResult.Cancelled -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
                is OnlineAuthResult.Failure -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    private fun attachAuthenticatedUser(user: FirebaseUser, autoOpenChat: Boolean) {
        userJob?.cancel()
        heartbeatJob?.cancel()
        onlineCountJob?.cancel()

        viewModelScope.launch {
            val admin = repo.isUserAdmin(user.uid, user.email, user.isEmailVerified)
            _uiState.update { it.copy(authUser = user, isAdmin = admin) }
        }

        // Observe live online counter (0 -> N)
        onlineCountJob = viewModelScope.launch {
            repo.observeOnlineCount()
                .catch { /* handled in repo */ }
                .collect { count -> _uiState.update { it.copy(onlineCount = count) } }
        }

        // Observe user profile document
        userJob = viewModelScope.launch {
            var checkedReopen = false
            repo.observeUser(user.uid)
                .catch { e ->
                    val real = unwrapFirestoreError(e)
                    _uiState.update { it.copy(errorMessage = real.message) }
                }
                .collect { profile ->
                    val nowMs = System.currentTimeMillis()
                    val isAdmin = _uiState.value.isAdmin
                    val expired = profile != null && !isAdmin &&
                        profile.expiresAt != null &&
                        profile.expiresAt.toDate().time <= nowMs

                    _uiState.update {
                        it.copy(
                            userProfile = profile,
                            isAccountExpired = expired,
                        )
                    }

                    if (profile != null && !checkedReopen && autoOpenChat) {
                        checkedReopen = true
                        startSocialObserversIfNeeded()
                        if (profile.activeChatId.isNotBlank()) {
                            val active = repo.verifyActiveChatOrClear(user.uid, profile.activeChatId)
                            if (active && !expired && profile.accountStatus == "active") {
                                openChatRoom(profile.activeChatId)
                            }
                        }
                    }
                }
        }

        // Presence heartbeat every 25s
        heartbeatJob = viewModelScope.launch {
            while (isActive) {
                repo.sendHeartbeat(user.uid)
                delay(OnlineConstants.HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    fun saveSetupProfile(
        nickname: String,
        gender: String,
        authType: String = "account",
        startSearchingAfter: Boolean,
    ) {
        val user = _uiState.value.authUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = repo.upsertUserProfile(
                uid = user.uid,
                nickname = nickname,
                gender = gender,
                isAdmin = _uiState.value.isAdmin,
                existing = _uiState.value.userProfile,
                authType = authType,
            )
            result.onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        userProfile = saved,
                        isAccountExpired = false,
                        statusMessage = if (saved.authType == "guest") "Guest mode active (no history)" else "Account saved",
                    )
                }
                if (saved.authType == "account") startSocialObserversIfNeeded()
                if (startSearchingAfter) {
                    startFindingPartner()
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Failed to save profile") }
            }
        }
    }

    fun dismissUpgradeForFriendDialog() {
        _uiState.update { it.copy(showUpgradeForFriendDialog = false, pendingFriendAction = null) }
    }

    fun confirmUpgradeGuestToAccountAndProceed() {
        val profile = _uiState.value.userProfile ?: return
        val action = _uiState.value.pendingFriendAction
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, showUpgradeForFriendDialog = false, pendingFriendAction = null) }
            repo.upgradeGuestToAccount(profile, _uiState.value.isAdmin)
                .onSuccess { upgraded ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            userProfile = upgraded,
                            statusMessage = "Account activated!",
                        )
                    }
                    startSocialObserversIfNeeded()
                    val chatId = _uiState.value.activeChatId
                    if (chatId != null) {
                        repo.updateChatParticipantAuthType(chatId, upgraded.userId, "account")
                    }
                    when (action) {
                        "send" -> sendFriendRequestToPartner()
                        "accept" -> acceptInChatFriendRequest()
                    }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = e.message) }
                }
        }
    }

    fun renewAccount() {
        val uid = _uiState.value.authUser?.uid ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repo.renewAccountExpiry(uid)
                .onSuccess {
                    _uiState.update { it.copy(isLoading = false, isAccountExpired = false, statusMessage = "Renewed for 7 days") }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = e.message) }
                }
        }
    }

    fun deleteAccount(activityContext: Context) {
        val uid = _uiState.value.authUser?.uid ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val reauth = authHelper.reauthenticateWithGoogle(activityContext)
            if (reauth !is OnlineAuthResult.Success) {
                val msg = when (reauth) {
                    is OnlineAuthResult.Cancelled -> reauth.message
                    is OnlineAuthResult.Failure -> reauth.message
                    else -> "Re-authentication required"
                }
                _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
                return@launch
            }
            cleanupAllListenersAndCall()
            localStore.clearAllTranscripts()
            repo.deleteAccountData(uid)
            authHelper.deleteFirebaseUser()
            _uiState.value = OnlineUiState(language = _uiState.value.language, statusMessage = "Account deleted")
        }
    }

    fun signOut() {
        val uid = _uiState.value.authUser?.uid
        viewModelScope.launch {
            cleanupAllListenersAndCall()
            if (uid != null) repo.removePresenceOnLeave(uid)
            authHelper.signOut()
            _uiState.value = OnlineUiState(language = _uiState.value.language)
        }
    }

    fun startFindingPartner() {
        val profile = _uiState.value.userProfile
        if (profile == null) {
            _uiState.update { it.copy(errorMessage = "Complete setup first.") }
            return
        }
        if (profile.accountStatus != "active") {
            _uiState.update { it.copy(errorMessage = "Your account is currently ${profile.accountStatus}.") }
            return
        }
        if (_uiState.value.isAccountExpired) {
            _uiState.update { it.copy(errorMessage = "Account expired. Tap Renew 7 Days to continue.") }
            return
        }

        matchListenerJob?.cancel()
        _uiState.update {
            it.copy(
                isSearching = true,
                showPartnerLeftDialog = false,
                errorMessage = null,
                step = OnlineScreenStep.SETUP,
            )
        }

        viewModelScope.launch {
            val result = repo.enterQueueAndTryMatch(profile)
            result.onSuccess { matchedChatId ->
                if (matchedChatId != null) {
                    openChatRoom(matchedChatId)
                } else {
                    // Wait for someone else to match us
                    matchListenerJob = viewModelScope.launch {
                        repo.observeIncomingMatchChat(profile.userId)
                            .catch { /* logged in repo */ }
                            .collect { chatId ->
                                if (chatId != null && _uiState.value.isSearching) {
                                    openChatRoom(chatId)
                                }
                            }
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSearching = false, errorMessage = err.message ?: "Matching failed") }
            }
        }
    }

    fun cancelSearch() {
        val uid = _uiState.value.authUser?.uid ?: return
        matchListenerJob?.cancel()
        _uiState.update { it.copy(isSearching = false) }
        viewModelScope.launch { repo.cancelQueueSearch(uid) }
    }

    fun openDirectFriendChat(friend: FriendEntryDoc) {
        val me = _uiState.value.userProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repo.createDirectFriendChat(me, friend)
                .onSuccess { chatId ->
                    _uiState.update { it.copy(isLoading = false) }
                    openChatRoom(chatId)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
                }
        }
    }

    fun openChatRoom(chatId: String) {
        val uid = _uiState.value.authUser?.uid ?: return
        matchListenerJob?.cancel()
        chatJob?.cancel()
        messagesJob?.cancel()
        signalsJob?.cancel()
        callManager.stop()
        chatStartMs = System.currentTimeMillis()
        hasDismissedMilestoneForChat = null

        _uiState.update {
            it.copy(
                activeChatId = chatId,
                activeChat = null,
                messages = emptyList(),
                p2pMediaItems = emptyList(),
                isCurrentChatFriend = false,
                showUpgradeForFriendDialog = false,
                pendingFriendAction = null,
                isSearching = false,
                showPartnerLeftDialog = false,
                showFriendMilestone = false,
                step = OnlineScreenStep.CHAT,
                errorMessage = null,
            )
        }

        // Sync my authType to the chat document so partner knows live whether I'm Guest or Account
        _uiState.value.userProfile?.let { me ->
            viewModelScope.launch {
                repo.updateChatParticipantAuthType(chatId, me.userId, me.authType)
            }
        }

        chatJob = viewModelScope.launch {
            repo.observeChat(chatId)
                .catch { /* logged */ }
                .collect { chat ->
                    if (chat == null || chat.status != "active") {
                        handlePartnerDisconnected(chatId, chat)
                        return@collect
                    }
                    val partnerUid = chat.participants.firstOrNull { it != uid }
                    val friendByList = partnerUid != null && _uiState.value.friends.any { it.friendUid == partnerUid }
                    val friendByChat = (chat.friendState?.get("status") as? String) == "accepted"
                    val isFriend = friendByList || friendByChat
                    _uiState.update {
                        it.copy(
                            activeChat = chat,
                            isCurrentChatFriend = isFriend,
                            showFriendMilestone = if (isFriend) false else it.showFriendMilestone,
                        )
                    }
                }
        }

        messagesJob = viewModelScope.launch {
            repo.observeMessages(chatId)
                .catch { /* logged */ }
                .collect { list ->
                    _uiState.update { state ->
                        val myCount = list.count { m -> m.senderId == uid }
                        val partnerCount = list.count { m -> m.senderId != uid }
                        val showMilestone = !state.isCurrentChatFriend &&
                            myCount >= 4 && partnerCount >= 4 &&
                            hasDismissedMilestoneForChat != chatId
                        state.copy(
                            messages = list,
                            showFriendMilestone = showMilestone,
                        )
                    }
                    if (list.isNotEmpty()) {
                        repo.markSeen(chatId, uid)
                    }
                }
        }

        signalsJob = viewModelScope.launch {
            repo.observeCallSignals(chatId)
                .catch { /* logged */ }
                .collect { signals ->
                    callManager.handleIncomingSignals(signals)
                }
        }
    }

    fun startAudioCallIfPermitted() {
        val chatId = _uiState.value.activeChatId ?: return
        val uid = _uiState.value.authUser?.uid ?: return
        val partnerUid = _uiState.value.activeChat?.participants?.firstOrNull { it != uid } ?: return
        callManager.start(chatId, uid, partnerUid)
    }

    fun onMicPermissionDenied() {
        callManager.onPermissionDenied()
    }

    fun toggleMute() = callManager.toggleMute()
    fun toggleSpeaker() = callManager.toggleSpeaker()

    private fun handlePartnerDisconnected(chatId: String, chat: OnlineChatDoc?) {
        val currentStep = _uiState.value.step
        val wasActiveChat = _uiState.value.activeChatId == chatId
        if (!wasActiveChat) return

        // Save lightweight history summary & full local transcript
        saveCurrentChatHistory(chatId, chat)

        callManager.stop()
        chatJob?.cancel()
        messagesJob?.cancel()
        signalsJob?.cancel()

        if (currentStep == OnlineScreenStep.CHAT) {
            _uiState.update {
                it.copy(
                    showPartnerLeftDialog = true,
                    activeChat = it.activeChat?.copy(status = "ended"),
                )
            }
        }
    }

    private fun saveCurrentChatHistory(chatId: String, chat: OnlineChatDoc?) {
        val uid = _uiState.value.authUser?.uid ?: return
        val me = _uiState.value.userProfile ?: return
        // Guest mode: NO history saved anywhere (neither Firestore nor device!)
        if (me.authType == "guest") return

        val messages = _uiState.value.messages
        val partnerUid = chat?.participants?.firstOrNull { it != uid }
        val partnerAlias = partnerUid?.let { chat.participantAliases[it] } ?: "Stranger"
        val partnerGender = partnerUid?.let { chat.participantGenders?.get(it) }
        val lastSnippet = messages.lastOrNull()?.text.orEmpty()
        val durationSec = ((System.currentTimeMillis() - chatStartMs) / 1000L).toInt().coerceAtLeast(0)

        viewModelScope.launch {
            localStore.saveTranscript(
                LocalTranscript(
                    chatId = chatId,
                    partnerAlias = partnerAlias,
                    partnerUid = partnerUid,
                    endedAtMs = System.currentTimeMillis(),
                    messages = messages.map {
                        LocalTranscriptMessage(
                            senderId = it.senderId,
                            senderAlias = it.senderAlias,
                            text = it.text,
                            timeMs = it.timestamp?.toDate()?.time ?: System.currentTimeMillis(),
                        )
                    },
                ),
            )
            repo.saveHistorySummary(
                uid = uid,
                chatId = chatId,
                partnerAlias = partnerAlias,
                partnerUid = partnerUid,
                partnerGender = partnerGender,
                lastSnippet = lastSnippet,
                messageCount = messages.size,
                durationSec = durationSec,
            )
        }
    }

    fun sendChatMessage(rawText: String, whisper: Boolean, replyTo: OnlineMessageDoc?) {
        val chatId = _uiState.value.activeChatId ?: return
        val me = _uiState.value.userProfile ?: return
        // Strict contact-sharing / link / number filter applies ONLY in Stranger Chat!
        // Friends are allowed to share phone numbers & contact info freely.
        if (!_uiState.value.isCurrentChatFriend) {
            val mod = ContentModerationFilter.check(rawText)
            if (!mod.isAllowed) {
                _uiState.update {
                    it.copy(errorMessage = mod.reason ?: "Message blocked by safety filter.")
                }
                viewModelScope.launch {
                    repo.logModerationViolation(
                        uid = me.userId,
                        chatId = chatId,
                        violationType = mod.violationType ?: "contact_blocked",
                        reason = mod.reason ?: "Blocked by safety filter",
                        currentWarningCount = me.warningCount,
                    )
                }
                return
            }
        }

        val replyPayload = replyTo?.let {
            ReplyToPayload(messageId = it.id, senderAlias = it.senderAlias, text = it.text.take(160))
        }
        viewModelScope.launch {
            repo.sendMessage(chatId, me, rawText, whisper, replyPayload)
                .onFailure { err ->
                    if (err.message == "CHAT_ENDED") {
                        handlePartnerDisconnected(chatId, _uiState.value.activeChat)
                    } else {
                        _uiState.update { it.copy(errorMessage = err.message ?: "Failed to send") }
                    }
                }
        }
    }

    fun setTyping(isTyping: Boolean) {
        val chatId = _uiState.value.activeChatId ?: return
        val uid = _uiState.value.authUser?.uid ?: return
        viewModelScope.launch { repo.setTyping(chatId, uid, isTyping) }
    }

    fun reactToMessage(msg: OnlineMessageDoc, emoji: String) {
        val chatId = _uiState.value.activeChatId ?: return
        val uid = _uiState.value.authUser?.uid ?: return
        viewModelScope.launch { repo.toggleReaction(chatId, msg.id, uid, emoji, msg.reactions) }
    }

    fun editMessage(msgId: String, newText: String) {
        val chatId = _uiState.value.activeChatId ?: return
        val me = _uiState.value.userProfile ?: return
        if (!_uiState.value.isCurrentChatFriend) {
            val mod = ContentModerationFilter.check(newText)
            if (!mod.isAllowed) {
                _uiState.update { it.copy(errorMessage = mod.reason ?: "Edited message blocked.") }
                viewModelScope.launch {
                    repo.logModerationViolation(me.userId, chatId, mod.violationType ?: "contact_blocked", mod.reason ?: "Blocked", me.warningCount)
                }
                return
            }
        }
        viewModelScope.launch { repo.editMessage(chatId, msgId, newText) }
    }

    fun unsendMessage(msgId: String) {
        val chatId = _uiState.value.activeChatId ?: return
        viewModelScope.launch { repo.deleteMessage(chatId, msgId) }
    }

    fun expireWhisper(msgId: String) {
        val chatId = _uiState.value.activeChatId ?: return
        viewModelScope.launch { repo.markWhisperExpired(chatId, msgId) }
    }

    fun startWouldYouRatherGame() {
        val chatId = _uiState.value.activeChatId ?: return
        val prompts = if (_uiState.value.language == OnlineLanguage.BN) {
            OnlineConstants.WOULD_YOU_RATHER_BN
        } else {
            OnlineConstants.WOULD_YOU_RATHER_EN
        }
        val pair = prompts.random()
        val game = mapOf(
            "type" to "wyr",
            "optionA" to pair.first,
            "optionB" to pair.second,
            "updatedAt" to System.currentTimeMillis(),
        )
        viewModelScope.launch { repo.setActiveGame(chatId, game) }
    }

    fun voteWouldYouRather(choice: String) {
        val chatId = _uiState.value.activeChatId ?: return
        val uid = _uiState.value.authUser?.uid ?: return
        val current = _uiState.value.activeChat?.activeGame?.toMutableMap() ?: return
        current["pick_$uid"] = choice
        viewModelScope.launch { repo.setActiveGame(chatId, current) }
    }

    fun closeMiniGame() {
        val chatId = _uiState.value.activeChatId ?: return
        viewModelScope.launch { repo.setActiveGame(chatId, null) }
    }

    fun exitChat(findNextAfter: Boolean) {
        val chatId = _uiState.value.activeChatId
        val chat = _uiState.value.activeChat
        val uid = _uiState.value.authUser?.uid

        if (chatId != null) {
            saveCurrentChatHistory(chatId, chat)
        }
        callManager.stop()
        chatJob?.cancel()
        messagesJob?.cancel()
        signalsJob?.cancel()

        _uiState.update {
            it.copy(
                activeChatId = null,
                activeChat = null,
                messages = emptyList(),
                p2pMediaItems = emptyList(),
                isCurrentChatFriend = false,
                showUpgradeForFriendDialog = false,
                pendingFriendAction = null,
                showPartnerLeftDialog = false,
                showFriendMilestone = false,
                step = OnlineScreenStep.SETUP,
            )
        }

        viewModelScope.launch {
            if (chatId != null && uid != null) {
                repo.endChat(chatId, uid)
            }
            if (findNextAfter) {
                startFindingPartner()
            }
        }
    }

    fun reportPartner(reason: String, details: String, targetUidOverride: String? = null, chatIdOverride: String? = null) {
        val uid = _uiState.value.authUser?.uid ?: return
        val chat = _uiState.value.activeChat
        val targetUid = targetUidOverride ?: chat?.participants?.firstOrNull { it != uid } ?: return
        val chatId = chatIdOverride ?: _uiState.value.activeChatId ?: "directory"
        viewModelScope.launch {
            repo.submitReport(uid, targetUid, chatId, reason, details)
                .onSuccess { _uiState.update { it.copy(statusMessage = "Report submitted") } }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun blockPartnerAndExit(targetUidOverride: String? = null) {
        val uid = _uiState.value.authUser?.uid ?: return
        val targetUid = targetUidOverride ?: _uiState.value.activeChat?.participants?.firstOrNull { it != uid } ?: return
        viewModelScope.launch {
            repo.blockUser(uid, targetUid)
            _uiState.update { it.copy(statusMessage = "User blocked") }
            if (targetUidOverride == null && _uiState.value.activeChatId != null) {
                exitChat(findNextAfter = false)
            }
        }
    }

    fun sendFriendRequestToPartner() {
        val me = _uiState.value.userProfile ?: return
        val chatId = _uiState.value.activeChatId ?: return
        val chat = _uiState.value.activeChat ?: return
        val partnerUid = chat.participants.firstOrNull { it != me.userId } ?: return
        // If sender is Guest -> prompt Upgrade/Login right inside chat!
        if (me.authType == "guest") {
            _uiState.update {
                it.copy(showUpgradeForFriendDialog = true, pendingFriendAction = "send")
            }
            return
        }
        viewModelScope.launch {
            // Store live pending state on the chat so partner gets instant notification even if Guest!
            repo.sendInChatFriendRequest(chatId, me)
            val partnerName = chat.participantAliases[partnerUid] ?: "User"
            val partnerGender = chat.participantGenders?.get(partnerUid) ?: "unspecified"
            repo.sendFriendRequest(me, partnerUid, partnerName, partnerGender)
            hasDismissedMilestoneForChat = chatId
            _uiState.update {
                it.copy(statusMessage = "Friend request sent!", showFriendMilestone = false)
            }
        }
    }

    fun acceptInChatFriendRequest() {
        val me = _uiState.value.userProfile ?: return
        val chatId = _uiState.value.activeChatId ?: return
        val chat = _uiState.value.activeChat ?: return
        val partnerUid = chat.participants.firstOrNull { it != me.userId } ?: return
        // If acceptor is Guest -> prompt Upgrade/Login right inside chat!
        if (me.authType == "guest") {
            _uiState.update {
                it.copy(showUpgradeForFriendDialog = true, pendingFriendAction = "accept")
            }
            return
        }
        val partnerName = (chat.friendState?.get("fromName") as? String)
            ?: chat.participantAliases[partnerUid] ?: "Friend"
        val partnerGender = (chat.friendState?.get("fromGender") as? String)
            ?: chat.participantGenders?.get(partnerUid) ?: "unspecified"
        viewModelScope.launch {
            repo.acceptInChatFriendRequest(chatId, me, partnerUid, partnerName, partnerGender)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isCurrentChatFriend = true,
                            showFriendMilestone = false,
                            statusMessage = "You are now friends! Photos, files & contact sharing unlocked.",
                        )
                    }
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun declineInChatFriendRequest() {
        val chatId = _uiState.value.activeChatId ?: return
        viewModelScope.launch { repo.declineInChatFriendRequest(chatId) }
    }

    fun sendP2pMediaFromUri(context: Context, uri: Uri, isImage: Boolean) {
        val me = _uiState.value.userProfile ?: return
        if (!_uiState.value.isCurrentChatFriend) {
            _uiState.update { it.copy(errorMessage = "Photos & files are unlocked only after becoming friends.") }
            return
        }
        viewModelScope.launch {
            try {
                val cr = context.contentResolver
                val mime = cr.getType(uri) ?: if (isImage) "image/jpeg" else "application/octet-stream"
                var fileName = if (isImage) "photo.jpg" else "file"
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) fileName = c.getString(idx) ?: fileName
                    }
                }
                val bytes = cr.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected file.")
                callManager.sendMediaFile(fileName, mime, bytes, isImage, me.userId)
                    .onSuccess { item ->
                        _uiState.update { it.copy(p2pMediaItems = it.p2pMediaItems + item) }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(errorMessage = err.message ?: "Transfer failed") }
                    }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message ?: "Could not send media") }
            }
        }
    }

    fun sendFriendRequest(toUid: String, toName: String, toGender: String) {
        val me = _uiState.value.userProfile ?: return
        if (me.authType == "guest") {
            _uiState.update { it.copy(errorMessage = "Activate Account mode to send friend requests.") }
            return
        }
        viewModelScope.launch {
            repo.sendFriendRequest(me, toUid, toName, toGender)
                .onSuccess {
                    hasDismissedMilestoneForChat = _uiState.value.activeChatId
                    _uiState.update {
                        it.copy(statusMessage = "Friend request sent", showFriendMilestone = false)
                    }
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun respondFriendRequest(req: FriendRequestDoc, accept: Boolean) {
        viewModelScope.launch {
            repo.respondFriendRequest(req, accept)
                .onSuccess {
                    _uiState.update {
                        it.copy(statusMessage = if (accept) "Friend added!" else "Request declined")
                    }
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun openLocalTranscript(chatId: String) {
        viewModelScope.launch {
            val loaded = localStore.loadTranscript(chatId)
            _uiState.update { it.copy(selectedTranscript = loaded) }
        }
    }

    fun closeLocalTranscript() {
        _uiState.update { it.copy(selectedTranscript = null) }
    }

    private fun startSocialObserversIfNeeded() {
        val uid = _uiState.value.authUser?.uid ?: return
        if (socialJobs.isNotEmpty()) return
        socialJobs.add(
            viewModelScope.launch {
                repo.observeDirectory(uid).catch { }.collect { list ->
                    _uiState.update { it.copy(directoryProfiles = list) }
                }
            },
        )
        socialJobs.add(
            viewModelScope.launch {
                repo.observeFriendRequests(uid).catch { }.collect { list ->
                    _uiState.update { it.copy(friendRequests = list) }
                }
            },
        )
        socialJobs.add(
            viewModelScope.launch {
                repo.observeFriends(uid).catch { }.collect { list ->
                    _uiState.update { it.copy(friends = list) }
                }
            },
        )
        socialJobs.add(
            viewModelScope.launch {
                repo.observeHistory(uid).catch { }.collect { list ->
                    _uiState.update { it.copy(historyItems = list) }
                }
            },
        )
    }

    private fun cleanupAllListenersAndCall() {
        heartbeatJob?.cancel()
        onlineCountJob?.cancel()
        userJob?.cancel()
        matchListenerJob?.cancel()
        chatJob?.cancel()
        messagesJob?.cancel()
        signalsJob?.cancel()
        socialJobs.forEach { it.cancel() }
        socialJobs.clear()
        callManager.stop()
    }

    override fun onCleared() {
        cleanupAllListenersAndCall()
        super.onCleared()
    }
}
