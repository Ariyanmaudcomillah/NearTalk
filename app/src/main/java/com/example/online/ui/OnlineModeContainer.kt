package com.example.online.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.online.OnlineAdminViewModel
import com.example.online.OnlineScreenStep
import com.example.online.OnlineViewModel

@Composable
fun OnlineModeContainer(
    onSwitchToNearby: () -> Unit,
) {
    val context = LocalContext.current
    val onlineViewModel: OnlineViewModel = viewModel()
    val uiState by onlineViewModel.uiState.collectAsStateWithLifecycle()

    val uidKey = uiState.authUser?.uid ?: "signed_out"

    // Clean internal back navigation (never exits app from inside Online sub-screens)
    BackHandler(enabled = uiState.step != OnlineScreenStep.HOME && uiState.step != OnlineScreenStep.CHAT) {
        when (uiState.step) {
            OnlineScreenStep.SETUP -> onlineViewModel.navigateTo(OnlineScreenStep.HOME)
            OnlineScreenStep.DIRECTORY,
            OnlineScreenStep.FRIENDS,
            OnlineScreenStep.REQUESTS,
            OnlineScreenStep.HISTORY,
            OnlineScreenStep.ADMIN -> onlineViewModel.navigateTo(OnlineScreenStep.SETUP)
            else -> onSwitchToNearby()
        }
    }

    key(uidKey) {
        when (uiState.step) {
            OnlineScreenStep.HOME -> {
                OnlineHomeScreen(
                    onlineCount = uiState.onlineCount,
                    language = uiState.language,
                    isAdmin = uiState.isAdmin,
                    onToggleLanguage = { onlineViewModel.setLanguage(it) },
                    onStart = { onlineViewModel.navigateTo(OnlineScreenStep.SETUP) },
                    onOpenAdmin = { onlineViewModel.navigateTo(OnlineScreenStep.ADMIN) },
                    onSwitchToNearby = onSwitchToNearby,
                )
            }
            OnlineScreenStep.SETUP -> {
                OnlineSetupScreen(
                    uiState = uiState,
                    onBack = { onlineViewModel.navigateTo(OnlineScreenStep.HOME) },
                    onSignInGoogle = { onlineViewModel.signInWithGoogle(context) },
                    onSignOut = { onlineViewModel.signOut() },
                    onSaveAndSearch = { nick, gender, authType ->
                        onlineViewModel.saveSetupProfile(nick, gender, authType = authType, startSearchingAfter = true)
                    },
                    onCancelSearch = { onlineViewModel.cancelSearch() },
                    onRenewAccount = { onlineViewModel.renewAccount() },
                    onDeleteAccount = { onlineViewModel.deleteAccount(context) },
                    onOpenStep = { onlineViewModel.navigateTo(it) },
                    onClearMessages = { onlineViewModel.clearBannerMessages() },
                )
            }
            OnlineScreenStep.DIRECTORY -> {
                OnlineDirectoryScreen(
                    language = uiState.language,
                    profiles = uiState.directoryProfiles,
                    onBack = { onlineViewModel.navigateTo(OnlineScreenStep.SETUP) },
                    onAddFriend = { p -> onlineViewModel.sendFriendRequest(p.userId, p.displayName, p.gender) },
                    onReport = { p -> onlineViewModel.reportPartner("inappropriate_content", "Reported from directory", targetUidOverride = p.userId, chatIdOverride = "directory") },
                    onBlock = { p -> onlineViewModel.blockPartnerAndExit(targetUidOverride = p.userId) },
                )
            }
            OnlineScreenStep.FRIENDS -> {
                OnlineFriendsScreen(
                    language = uiState.language,
                    friends = uiState.friends,
                    onBack = { onlineViewModel.navigateTo(OnlineScreenStep.SETUP) },
                    onOpenDirectChat = { f -> onlineViewModel.openDirectFriendChat(f) },
                )
            }
            OnlineScreenStep.REQUESTS -> {
                OnlineFriendRequestsScreen(
                    language = uiState.language,
                    requests = uiState.friendRequests,
                    onBack = { onlineViewModel.navigateTo(OnlineScreenStep.SETUP) },
                    onRespond = { req, accept -> onlineViewModel.respondFriendRequest(req, accept) },
                )
            }
            OnlineScreenStep.HISTORY -> {
                OnlineHistoryScreen(
                    language = uiState.language,
                    historyItems = uiState.historyItems,
                    selectedTranscript = uiState.selectedTranscript,
                    onBack = { onlineViewModel.navigateTo(OnlineScreenStep.SETUP) },
                    onOpenTranscript = { chatId -> onlineViewModel.openLocalTranscript(chatId) },
                    onCloseTranscript = { onlineViewModel.closeLocalTranscript() },
                )
            }
            OnlineScreenStep.CHAT -> {
                OnlineChatScreen(
                    uiState = uiState,
                    onExitToSetup = { onlineViewModel.exitChat(findNextAfter = false) },
                    onFindNext = { onlineViewModel.exitChat(findNextAfter = true) },
                    onSendMessage = { text, whisper, reply -> onlineViewModel.sendChatMessage(text, whisper, reply) },
                    onTypingChange = { onlineViewModel.setTyping(it) },
                    onReactMessage = { msg, emoji -> onlineViewModel.reactToMessage(msg, emoji) },
                    onEditMessage = { id, text -> onlineViewModel.editMessage(id, text) },
                    onUnsendMessage = { id -> onlineViewModel.unsendMessage(id) },
                    onExpireWhisper = { id -> onlineViewModel.expireWhisper(id) },
                    onStartAudioCall = { onlineViewModel.startAudioCallIfPermitted() },
                    onMicDenied = { onlineViewModel.onMicPermissionDenied() },
                    onToggleMute = { onlineViewModel.toggleMute() },
                    onToggleSpeaker = { onlineViewModel.toggleSpeaker() },
                    onAddFriend = { onlineViewModel.sendFriendRequestToPartner() },
                    onAcceptFriendRequest = { onlineViewModel.acceptInChatFriendRequest() },
                    onDeclineFriendRequest = { onlineViewModel.declineInChatFriendRequest() },
                    onConfirmUpgradeFriend = { onlineViewModel.confirmUpgradeGuestToAccountAndProceed() },
                    onDismissUpgradeFriend = { onlineViewModel.dismissUpgradeForFriendDialog() },
                    onSendPhoto = { uri -> onlineViewModel.sendP2pMediaFromUri(context, uri, isImage = true) },
                    onSendFile = { uri -> onlineViewModel.sendP2pMediaFromUri(context, uri, isImage = false) },
                    onDismissMilestone = { onlineViewModel.dismissFriendMilestone() },
                    onStartMiniGame = { onlineViewModel.startWouldYouRatherGame() },
                    onVoteMiniGame = { onlineViewModel.voteWouldYouRather(it) },
                    onCloseMiniGame = { onlineViewModel.closeMiniGame() },
                    onReport = { r, d -> onlineViewModel.reportPartner(r, d) },
                    onBlock = { onlineViewModel.blockPartnerAndExit() },
                    onClearError = { onlineViewModel.clearBannerMessages() },
                )
            }
            OnlineScreenStep.ADMIN -> {
                if (uiState.isAdmin && uiState.authUser != null) {
                    val adminVm = remember(uidKey) { OnlineAdminViewModel(onlineViewModel.repo) }
                    val adminState by adminVm.uiState.collectAsStateWithLifecycle()
                    OnlineAdminScreen(
                        adminUid = uiState.authUser!!.uid,
                        uiState = adminState,
                        onBack = { onlineViewModel.navigateTo(OnlineScreenStep.SETUP) },
                        onRefresh = { adminVm.refresh() },
                        onCleanExpired = { adminVm.cleanExpired(uiState.authUser!!.uid) },
                        onWipeLegacy = { adminVm.wipeLegacyData(uiState.authUser!!.uid) },
                        onUpdateReportStatus = { id, st -> adminVm.updateReportStatus(id, st) },
                        onUpdateUserStatus = { id, st -> adminVm.updateUserStatus(id, st) },
                        onDeleteModerationEvent = { id -> adminVm.deleteModerationEvent(id) },
                        onSaveSettings = { r, m, q, rate ->
                            adminVm.saveSettings(uiState.authUser!!.uid, r, m, q, rate)
                        },
                        onClearMessages = { adminVm.clearMessages() },
                    )
                } else {
                    onlineViewModel.navigateTo(OnlineScreenStep.HOME)
                }
            }
        }
    }
}
