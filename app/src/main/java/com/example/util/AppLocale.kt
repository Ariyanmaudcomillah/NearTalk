package com.example.util

import androidx.compose.runtime.staticCompositionLocalOf

enum class AppLanguage(val code: String, val label: String) {
    ENGLISH("en", "English"),
    BENGALI("bn", "বাংলা"),
}

interface AppStrings {
    // Navigation (4 native mobile tabs: Chats, Nearby, Calls, Settings)
    val navChats: String
    val navNearby: String
    val navCalls: String
    val navSettings: String
    // Welcome & Onboarding
    val welcomeHeadline: String
    val welcomeDesc: String
    val getStarted: String
    val featureOfflineTitle: String
    val featureOfflineDesc: String
    val featureFastShareTitle: String
    val featureFastShareDesc: String
    val featurePrivateTitle: String
    val featurePrivateDesc: String
    // Unified Chats (Messenger / WhatsApp main tab)
    val activeAndFriends: String
    val scanLabel: String
    val groupLabel: String
    val chatsTitle: String
    val searchChatsHint: String
    val newGroup: String
    val createGroupTitle: String
    val createGroupHint: String
    val create: String
    val noChatsTitle: String
    val noChatsSubtitle: String
    val scanNearby: String
    val permissionsNeededTitle: String
    val permissionsNeededSubtitle: String
    val grant: String
    val bluetoothOffTitle: String
    val bluetoothOffSubtitle: String
    val locationOffForScanTitle: String
    val locationOffForScanSubtitle: String
    val openSettingsLabel: String
    val enable: String
    val cancel: String
    val close: String
    val ok: String
    // Nearby
    val nearbyTitle: String
    val stopScan: String
    val groupChat: String
    val openChat: String
    val disconnect: String
    val disconnectAll: String
    val fastWifiMode: String
    val fastWifiSubtitle: String
    val hotspotCardTitle: String
    val wifiDirectTitle: String
    val wifiDirectSubtitle: String
    val wifiDirectScan: String
    val wifiDirectCreateGroup: String
    val wifiDirectDisconnect: String
    val acceptedFriends: String
    val nearbyNewUsers: String
    val connectLabel: String
    val chatLabel: String
    // Calls
    val noCallsTitle: String
    val noCallsSubtitle: String
    val clearAll: String
    // Chat
    val searchMessagesHint: String
    val disappearingMessages: String
    val disappearOff: String
    val disappear1h: String
    val disappear24h: String
    val disappear7d: String
    val walkieTalkieHold: String
    val walkieTalkieTalking: String
    val walkieTalkieMode: String
    val walkieMicPermissionNeeded: String
    val sendPhoto: String
    val sendVideo: String
    val sendFile: String
    val fastShare: String
    val fastShareTitle: String
    val fastShareSubtitle: String
    val fastShareHdPhotos: String
    val fastShareHdPhotosDesc: String
    val fastShareLargeVideos: String
    val fastShareLargeVideosDesc: String
    val fastShareAllFiles: String
    val fastShareAllFilesDesc: String
    val fastShareWifiTurboActive: String
    val fastShareBluetoothActive: String
    val fastShareBoostHotspot: String
    val fastShareHotspotActiveInfo: String
    // Settings
    val settingsTitle: String
    val languageSection: String
    val appLanguageLabel: String
    val appearanceSection: String
    val bluetoothAlertsSection: String
    val proximityAlertTitle: String
    val proximityAlertSubtitle: String
    val fullScreenCallTitle: String
    val fullScreenCallEnabled: String
    val fullScreenCallTapEnable: String
    val privacySecuritySection: String
    val appLockTitle: String
    val appLockSubtitle: String
    val changePinTitle: String
    val biometricUnlockTitle: String
    val biometricUnlockSubtitle: String
    val unlockTitle: String
    val unlockSubtitle: String
    val wrongPinError: String
    val unlockWithDevice: String
    val backupSection: String
    val exportBackupTitle: String
    val exportBackupSubtitle: String
    val restoreBackupTitle: String
    val restoreBackupSubtitle: String
    // New v2.2 Features
    val shareAppOffline: String
    val shareAppOfflineDesc: String
    val pausedLabel: String
    val cancelAndDelete: String
    val sharedMediaTitle: String
    val tabPhotos: String
    val tabVideos: String
    val tabDocs: String
    val pinMessage: String
    val unpinMessage: String
    val editMessage: String
    val forwardMessage: String
    val createPoll: String
    val myStatus: String
    val addStatus: String
    val archivedChats: String
    val muteChat: String
    val unmuteChat: String
    val archiveChat: String
    val unarchiveChat: String
    val qualityHd: String
    val qualityFast: String
    val optionalCaptionHint: String
    // New v2.3 High-Value Features
    val meshViaPrefix: String
    val meshHopsUnit: String
    val meshRelayBadge: String
    val meshReachableFriends: String
    val meshFriendsSubtitle: String
    val compassRadarTitle: String
    val compassRadarSubtitle: String
    val distanceApproxMeters: String
    val viewOnceLabel: String
    val viewOnceOpenedLabel: String
    val viewOnceScreenshotNotice: String
    val hiddenVaultTitle: String
    val hideInVault: String
    val unhideFromVault: String
    val unlockVaultSubtitle: String
    // Radar View (v2.3)
    val radarTitle: String
    val radarScanningStatus: String
    val radarPausedStatus: String
    val radarEmptyTitle: String
    val radarAccuracyNote: String
    val radarPermissionTitle: String
    val radarPermissionDesc: String
    val radarDist1to2m: String
    val radarDist2to5m: String
    val radarDist5to10m: String
    val radarDist10to20m: String
    val radarDist20plusM: String
    val radarSignalStrong: String
    val radarSignalMedium: String
    val radarSignalWeak: String
    val radarUnknownDevice: String
    val radarTrustedFriend: String
    val radarFindLabel: String
    val radarCallLabel: String
    val radarSoundOn: String
    val radarSoundOff: String
    // Find My Friend (v2.3)
    val findTitle: String
    val findWaitingConsent: String
    val findHot: String
    val findWarm: String
    val findCold: String
    val findSignalLost: String
    val findRingMyPhone: String
    val findStopRinging: String
    val findStopButton: String
    val findSharingWith: String
    val findPeerRingingBanner: String
    val findIncomingTitle: String
    val findIncomingDesc: String
    val findAcceptButton: String
    val findDeclineButton: String
    val findAutoAcceptTitle: String
    val findAutoAcceptSubtitle: String
    val findSelectFriendTitle: String
    val findNoTrustedFriends: String
    // Voice Note to Text (v2.3)
    val convertToTextLabel: String
    val transcribingLabel: String
    val transcriptTitle: String
    val missingSpeechPackNote: String
    val openSpeechSettingsLabel: String
    // Voice Changer (v2.3 - v2.6)
    val voiceEffectNormal: String
    val voiceEffectRobot: String
    val voiceEffectChild: String
    val voiceEffectWoman: String
    val voiceEffectSoftGirl: String
    val voiceEffectWarmMale: String
    val voiceEffectDeep: String
    val voiceEffectEcho: String
    val voiceEffectPreviewLabel: String
    val voiceEffectStopPreview: String
    val voiceEffectAlteredTag: String
    val voiceChangerCallLabel: String
    // Watch Together (v2.3)
    val watchTogetherTitle: String
    val watchPickVideoButton: String
    val watchFastWifiRequired: String
    val watchFastWifiRequiredDesc: String
    val watchTransferringVideo: String
    val watchSyncingClock: String
    val watchEndSession: String
    val watchSessionEnded: String
    val watchEmptySubtitle: String
    val watchSyncedChip: String
    val watchGuestJoinedPrompt: String
    // Location Pin & Offline Map (v2.3)
    val locationPinTitle: String
    val offlineMapTitle: String
    val sendLocationLabel: String
    val sendPinButton: String
    val pinLabelHint: String
    val liveLocationToggleLabel: String
    val liveLocationActiveBanner: String
    val liveLocationEndedLabel: String
    val stopLiveLocationButton: String
    val tapMapToDropPinHint: String
    val downloadOfflineRegion: String
    val downloadingRegionProgress: String
    val offlineRegionSavedNote: String
    val offlineRegionNeedInternetNote: String
    val cachedTilesLabel: String
    val navigateToPinLabel: String
    val stopNavigationLabel: String
    val useMyGpsLabel: String
    val locationPermissionTitle: String
    val locationPermissionRationale: String
    val gpsDisabledNotice: String
    val compassUnavailableNotice: String
    val viewOnMapLabel: String
    // Video Filters & Picture-in-Picture Calls (v2.3)
    val videoFiltersLabel: String
    val filterOriginal: String
    val filterBeauty: String
    val filterGlow: String
    val filterVivid: String
    val filterBw: String
    val filterWarm: String
    val filterCool: String
    val minimizeCallLabel: String
    val systemPipLabel: String
    val tapToExpandCall: String
    // Multi-Device Sync (v2.3)
    val multiDeviceSyncTitle: String
    val multiDeviceSyncSubtitle: String
    val syncHostTab: String
    val syncJoinTab: String
    val syncStartHostButton: String
    val syncStopHostButton: String
    val syncHostWifiNeeded: String
    val syncStartHotspotLabel: String
    val syncScanQrButton: String
    val syncConnectAndSyncButton: String
    val syncHostIpHint: String
    val syncPinHint: String
    val syncApplyPrefsToggle: String
    // Encrypted Backup Preview (v2.3)
    val backupPreviewTitle: String
    val backupConfirmRestoreButton: String
    val backupContactsCountLabel: String
    val backupGroupsCountLabel: String
    val backupMessagesCountLabel: String
    val backupTranscriptsCountLabel: String
    val backupCallsCountLabel: String
    val backupContinueInspectButton: String
    // Active Session Pills (v2.3)
    val activeLiveLocationLabel: String
    val activeWatchSessionLabel: String
    // Fast File Share Hub (v2.5 - SHAREit-style)
    val shareHubTitle: String
    val shareHubSubtitle: String
    val shareSendAction: String
    val shareSendDesc: String
    val shareReceiveAction: String
    val shareReceiveDesc: String
    val shareHistoryAction: String
    val shareNearbyTitle: String
    val shareScanningPeers: String
    val shareNoPeersFound: String
    val shareScanAgain: String
    val shareQrPairButton: String
    val shareConnectingTitle: String
    val shareConnectingRetry: String
    val shareSelectFilesTitle: String
    val sharePickPhotosVideos: String
    val sharePickAudio: String
    val sharePickPdfDocs: String
    val sharePickApkArchive: String
    val sharePickAllFiles: String
    val shareAddNearTalkApk: String
    val shareSelectedCountLabel: String
    val shareSendNowButton: String
    val shareProgressTitle: String
    val sharePauseAll: String
    val shareResumeAll: String
    val shareCancelAll: String
    val shareRetryFailed: String
    val shareCompletedTitle: String
    val shareShaVerifiedBadge: String
    val shareSaveDownloads: String
    val shareSendMore: String
    val shareDone: String
    val shareHistoryTitle: String
    val shareHistoryAll: String
    val shareHistorySent: String
    val shareHistoryReceived: String
    val shareHistoryEmpty: String
    val shareReceiveWaiting: String
    val shareReceiveHotspotHint: String
    // Exit confirmation, ordinary chat limit & QR transfer approval
    val exitConfirmTitle: String
    val exitConfirmBody: String
    val exitConfirmActiveOpBody: String
    val exitStayButton: String
    val exitConfirmButton: String
    val chatLargeFileRedirectNotice: String
    val shareIncomingRequestTitle: String
    val shareIncomingFromPrefix: String
    val shareAcceptButton: String
    val shareRejectButton: String
    val shareWaitingApproval: String
    val shareRejectedByReceiver: String
    val shareWifiDisabledTitle: String
    val shareWifiDisabledDesc: String
    val shareOpenWifiSettings: String
    val shareUseAppHotspot: String
    val shareUseWifiDirect: String
    val shareBluetoothSmallOnlyNote: String
    val shareRetryCheck: String
    // Connections Screen (Briar-style Transport Manager)
    val connectionsTitle: String
    val connectionsInfoTitle: String
    val connectionsInfoBody: String
    val connHotspotTitle: String
    val connHotspotDesc: String
    val connSameWifiTitle: String
    val connSameWifiDesc: String
    val connBluetoothTitle: String
    val connBluetoothDesc: String
    val connStatusHeading: String
    val connWifiConnected: String
    val connWifiNotConnected: String
    val connHotspotActive: String
    val connP2pGroupReady: String
    val connWifiHardwareOff: String
    val connWifiReadyIdle: String
    val connBtHardwareOn: String
    val connBtHardwareOff: String
    val connNearTalkActiveSuffix: String
    val connNearTalkConnectedSuffix: String
    val connNearTalkWaitingSuffix: String
    val connDisabledInApp: String
    val connTurnOnBt: String
    val connOpenWifiSettings: String
    val connStartHotspot: String
    val connStartP2p: String
    val settingsConnectionsTitle: String
    val settingsConnectionsSubtitle: String
    val companyName: String
    val fromCompanyLabel: String
}

val LocalAppStrings = staticCompositionLocalOf { appStringsFor(AppLanguage.ENGLISH) }

fun appStringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.ENGLISH -> EnglishStrings
    AppLanguage.BENGALI -> BengaliStrings
}

private object EnglishStrings : AppStrings {
    override val navChats = "Chats"
    override val navNearby = "Nearby"
    override val navCalls = "Calls"
    override val navSettings = "Settings"
    override val welcomeHeadline = "Pure Offline Chat.\nAnytime Nearby."
    override val welcomeDesc = "Message, call, and share large files directly with people nearby — no internet or SIM needed."
    override val getStarted = "Get Started"
    override val featureOfflineTitle = "Offline Messages & HD Calls"
    override val featureOfflineDesc = "Voice, video & walkie-talkie over Hotspot & Wi-Fi."
    override val featureFastShareTitle = "Fast Wi-Fi File Share"
    override val featureFastShareDesc = "Send photos, videos & files up to 4 GB at Wi-Fi speed."
    override val featurePrivateTitle = "Encrypted & Private"
    override val featurePrivateDesc = "End-to-end encrypted chats with PIN & fingerprint lock."
    override val activeAndFriends = "Active Now"
    override val scanLabel = "Scan"
    override val groupLabel = "Mesh Group"
    override val chatsTitle = "Chats"
    override val searchChatsHint = "Search chats or groups..."
    override val newGroup = "New Group"
    override val createGroupTitle = "New Group"
    override val createGroupHint = "Group name"
    override val create = "Create"
    override val noChatsTitle = "No Chats Yet"
    override val noChatsSubtitle = "Tap Scan to find someone nearby."
    override val scanNearby = "Scan Nearby"
    override val permissionsNeededTitle = "Permissions Required"
    override val permissionsNeededSubtitle = "Allow Nearby Wi-Fi, Mic & Camera for chats and calls."
    override val grant = "Allow"
    override val bluetoothOffTitle = "Wi-Fi / Hotspot Is Off"
    override val bluetoothOffSubtitle = "Turn on Wi-Fi or start Hotspot to discover and connect."
    override val locationOffForScanTitle = "Location (GPS) Is Off"
    override val locationOffForScanSubtitle = "Enable Location services if required for Wi-Fi Direct & Hotspot discovery."
    override val openSettingsLabel = "Turn On"
    override val enable = "Turn On"
    override val cancel = "Cancel"
    override val close = "Close"
    override val ok = "OK"
    override val nearbyTitle = "Nearby"
    override val stopScan = "Stop"
    override val groupChat = "Group Chat"
    override val openChat = "Open Chat"
    override val disconnect = "Disconnect"
    override val disconnectAll = "Disconnect All"
    override val fastWifiMode = "Fast Wi-Fi Mode"
    override val fastWifiSubtitle = "Hotspot & Wi-Fi Direct for fast sharing"
    override val hotspotCardTitle = "Wi-Fi Hotspot"
    override val wifiDirectTitle = "Wi-Fi Direct"
    override val wifiDirectSubtitle = "Longer range without router"
    override val wifiDirectScan = "Find Devices"
    override val wifiDirectCreateGroup = "Create Group"
    override val wifiDirectDisconnect = "Leave"
    override val acceptedFriends = "Friends"
    override val nearbyNewUsers = "People Nearby"
    override val connectLabel = "Connect"
    override val chatLabel = "Chat"
    override val noCallsTitle = "No Calls Yet"
    override val noCallsSubtitle = "Your offline voice and video calls appear here."
    override val clearAll = "Clear All"
    override val searchMessagesHint = "Search messages..."
    override val disappearingMessages = "Disappearing Messages"
    override val disappearOff = "Off"
    override val disappear1h = "1 Hour"
    override val disappear24h = "24 Hours"
    override val disappear7d = "7 Days"
    override val walkieTalkieHold = "Hold to Talk"
    override val walkieTalkieTalking = "Speaking..."
    override val walkieTalkieMode = "Walkie-Talkie"
    override val walkieMicPermissionNeeded = "Allow Microphone access to use Walkie-Talkie."
    override val sendPhoto = "Photo"
    override val sendVideo = "Video"
    override val sendFile = "File"
    override val fastShare = "Share"
    override val fastShareTitle = "Fast Share"
    override val fastShareSubtitle = "Direct offline transfer"
    override val fastShareHdPhotos = "Photos"
    override val fastShareHdPhotosDesc = "HD quality up to 100 MB"
    override val fastShareLargeVideos = "Videos"
    override val fastShareLargeVideosDesc = "Full videos up to 4 GB"
    override val fastShareAllFiles = "Files & Docs"
    override val fastShareAllFilesDesc = "PDFs, APKs & ZIPs up to 4 GB"
    override val fastShareWifiTurboActive = "Fast Wi-Fi active"
    override val fastShareBluetoothActive = "Wi-Fi Direct / Hotspot active • Ready for high-speed sharing"
    override val fastShareBoostHotspot = "Boost with Wi-Fi"
    override val fastShareHotspotActiveInfo = "Hotspot ready • Ask friend to join Wi-Fi"
    override val settingsTitle = "Settings"
    override val languageSection = "Language"
    override val appLanguageLabel = "App Language"
    override val appearanceSection = "Appearance & Sound"
    override val bluetoothAlertsSection = "Connections & Alerts"
    override val proximityAlertTitle = "Nearby Friend Alert"
    override val proximityAlertSubtitle = "Notify when a friend is nearby"
    override val fullScreenCallTitle = "Full-Screen Calls"
    override val fullScreenCallEnabled = "Enabled for incoming calls"
    override val fullScreenCallTapEnable = "Tap to allow full-screen calls"
    override val privacySecuritySection = "Privacy & Security"
    override val appLockTitle = "App Lock (PIN)"
    override val appLockSubtitle = "Require PIN to open NEAR TALK"
    override val changePinTitle = "Change PIN"
    override val biometricUnlockTitle = "Fingerprint / Screen Lock"
    override val biometricUnlockSubtitle = "Unlock with fingerprint or device lock"
    override val unlockTitle = "NEAR TALK Locked"
    override val unlockSubtitle = "Enter your PIN to open chats"
    override val wrongPinError = "Incorrect PIN. Please try again."
    override val unlockWithDevice = "Unlock with Fingerprint / Screen Lock"
    override val backupSection = "Chat Backup"
    override val exportBackupTitle = "Export Backup"
    override val exportBackupSubtitle = "Save encrypted .neartalk file on phone"
    override val restoreBackupTitle = "Restore Backup"
    override val restoreBackupSubtitle = "Restore chats from a .neartalk file"
    override val shareAppOffline = "Share NEAR TALK (APK)"
    override val shareAppOfflineDesc = "Send this app offline via Hotspot or Wi-Fi Direct"
    override val pausedLabel = "Paused"
    override val cancelAndDelete = "Cancel & Delete"
    override val sharedMediaTitle = "Media, Videos & Docs"
    override val tabPhotos = "Photos"
    override val tabVideos = "Videos"
    override val tabDocs = "Docs"
    override val pinMessage = "Pin Message"
    override val unpinMessage = "Unpin Message"
    override val editMessage = "Edit"
    override val forwardMessage = "Forward"
    override val createPoll = "Poll"
    override val myStatus = "My Status"
    override val addStatus = "Add 24h Status"
    override val archivedChats = "Archived"
    override val muteChat = "Mute"
    override val unmuteChat = "Unmute"
    override val archiveChat = "Archive"
    override val unarchiveChat = "Unarchive"
    override val qualityHd = "HD Original"
    override val qualityFast = "Fast Compress"
    override val optionalCaptionHint = "Add a caption (optional)..."
    override val meshViaPrefix = "via Mesh"
    override val meshHopsUnit = "hops"
    override val meshRelayBadge = "Mesh Relay"
    override val meshReachableFriends = "Mesh Reachable Friends"
    override val meshFriendsSubtitle = "Connected via intermediate NEAR TALK phones (E2E encrypted)"
    override val compassRadarTitle = "Offline Compass & Radar"
    override val compassRadarSubtitle = "Live heading & Wi-Fi / Hotspot signal estimate"
    override val distanceApproxMeters = "approx. away"
    override val viewOnceLabel = "View Once (1x)"
    override val viewOnceOpenedLabel = "Opened • Self-destructed"
    override val viewOnceScreenshotNotice = "View Once • Screenshot blocked"
    override val hiddenVaultTitle = "Secret Vault"
    override val hideInVault = "Hide in Vault"
    override val unhideFromVault = "Unhide Chat"
    override val unlockVaultSubtitle = "Enter PIN or use device lock to open hidden chats"
    override val radarTitle = "Radar"
    override val radarScanningStatus = "Scanning..."
    override val radarPausedStatus = "Paused"
    override val radarEmptyTitle = "Looking for nearby friends..."
    override val radarAccuracyNote = "Distances are estimates — walls and bodies affect accuracy."
    override val radarPermissionTitle = "Nearby Wi-Fi permission needed"
    override val radarPermissionDesc = "Allow Nearby Wi-Fi / Location permission so NEAR TALK can detect nearby devices on Radar."
    override val radarDist1to2m = "about 1-2 m"
    override val radarDist2to5m = "about 2-5 m"
    override val radarDist5to10m = "about 5-10 m"
    override val radarDist10to20m = "about 10-20 m"
    override val radarDist20plusM = "about 20+ m"
    override val radarSignalStrong = "Strong"
    override val radarSignalMedium = "Medium"
    override val radarSignalWeak = "Weak"
    override val radarUnknownDevice = "Unknown NEAR TALK user"
    override val radarTrustedFriend = "Trusted friend"
    override val radarFindLabel = "Find"
    override val radarCallLabel = "Call"
    override val radarSoundOn = "Radar blip sound on"
    override val radarSoundOff = "Radar blip sound off"
    override val findTitle = "Find My Friend"
    override val findWaitingConsent = "Waiting for friend to accept..."
    override val findHot = "HOT — Right nearby!"
    override val findWarm = "WARM — Getting closer"
    override val findCold = "COLD — Farther away"
    override val findSignalLost = "Searching for signal..."
    override val findRingMyPhone = "Ring my phone"
    override val findStopRinging = "Stop ringing"
    override val findStopButton = "Stop Finding"
    override val findSharingWith = "Sharing proximity with"
    override val findPeerRingingBanner = "Your friend's phone is ringing nearby!"
    override val findIncomingTitle = "Find My Friend Request"
    override val findIncomingDesc = "wants to locate you nearby using Wi-Fi signal strength."
    override val findAcceptButton = "Allow"
    override val findDeclineButton = "Decline"
    override val findAutoAcceptTitle = "Auto-accept Find My Friend"
    override val findAutoAcceptSubtitle = "Allow trusted friends to locate you without asking"
    override val findSelectFriendTitle = "Choose a Trusted Friend"
    override val findNoTrustedFriends = "Mark a friend as Trusted in chat first to use Find My Friend."
    override val convertToTextLabel = "Convert to text"
    override val transcribingLabel = "Converting..."
    override val transcriptTitle = "On-device transcript"
    override val missingSpeechPackNote = "Install an offline speech pack in Android Voice Input settings to convert audio on-device."
    override val openSpeechSettingsLabel = "Open Speech Settings"
    override val voiceEffectNormal = "Normal"
    override val voiceEffectRobot = "Robot"
    override val voiceEffectChild = "Child"
    override val voiceEffectWoman = "Woman"
    override val voiceEffectSoftGirl = "Soft Woman"
    override val voiceEffectWarmMale = "Male Studio"
    override val voiceEffectDeep = "Deep"
    override val voiceEffectEcho = "Echo"
    override val voiceEffectPreviewLabel = "Preview"
    override val voiceEffectStopPreview = "Stop"
    override val voiceEffectAlteredTag = "Voice effect"
    override val voiceChangerCallLabel = "Voice"
    override val watchTogetherTitle = "Watch Together"
    override val watchPickVideoButton = "Pick Local Video"
    override val watchFastWifiRequired = "Fast Wi-Fi required"
    override val watchFastWifiRequiredDesc = "Watch Together needs a direct Wi-Fi or Hotspot link between phones. Connect over Wi-Fi or boost with Hotspot first."
    override val watchTransferringVideo = "Sending encrypted video via Wi-Fi..."
    override val watchSyncingClock = "Syncing clocks..."
    override val watchEndSession = "End Session"
    override val watchSessionEnded = "Session ended & temp files deleted"
    override val watchEmptySubtitle = "Pick a video on your phone to send via Fast Share Wi-Fi and watch in sync."
    override val watchSyncedChip = "Synced"
    override val watchGuestJoinedPrompt = "sent a Watch Together video. Open now?"
    override val locationPinTitle = "Location Pin"
    override val offlineMapTitle = "Offline Map"
    override val sendLocationLabel = "Location"
    override val sendPinButton = "Send Pin"
    override val pinLabelHint = "Pin label (optional, e.g. Main Gate)"
    override val liveLocationToggleLabel = "Live location for 15 minutes"
    override val liveLocationActiveBanner = "Sharing live location (15m)"
    override val liveLocationEndedLabel = "Live location ended"
    override val stopLiveLocationButton = "Stop Sharing"
    override val tapMapToDropPinHint = "Tap anywhere on the map to move the pin."
    override val downloadOfflineRegion = "Download Area"
    override val downloadingRegionProgress = "Caching map tiles..."
    override val offlineRegionSavedNote = "Map area saved for offline viewing."
    override val offlineRegionNeedInternetNote = "Connect once to download a new map area; previously viewed/saved areas work offline."
    override val cachedTilesLabel = "Offline cache"
    override val navigateToPinLabel = "Navigate to pin"
    override val stopNavigationLabel = "Stop Navigation"
    override val useMyGpsLabel = "My GPS"
    override val locationPermissionTitle = "Location Access"
    override val locationPermissionRationale = "NEAR TALK only reads your GPS location when you drop a pin for yourself, share live location, or navigate with compass bearing."
    override val gpsDisabledNotice = "Turn on phone GPS / Location services for live coordinates."
    override val compassUnavailableNotice = "Compass magnetometer sensor unavailable; showing map & distance only."
    override val viewOnMapLabel = "Open Map"
    override val videoFiltersLabel = "Filters"
    override val filterOriginal = "Original"
    override val filterBeauty = "Beauty"
    override val filterGlow = "Glow"
    override val filterVivid = "Vivid"
    override val filterBw = "B&W"
    override val filterWarm = "Warm"
    override val filterCool = "Cool"
    override val minimizeCallLabel = "Minimize"
    override val systemPipLabel = "PiP"
    override val tapToExpandCall = "Tap to return to call"
    override val multiDeviceSyncTitle = "Multi-Device Sync"
    override val multiDeviceSyncSubtitle = "Sync chats, groups & transcripts to tablet or 2nd phone"
    override val syncHostTab = "This Device (Host)"
    override val syncJoinTab = "Join & Receive"
    override val syncStartHostButton = "Show QR & 6-Digit PIN"
    override val syncStopHostButton = "Stop Hosting"
    override val syncHostWifiNeeded = "Connect both devices to the same Wi-Fi or turn on App Hotspot."
    override val syncStartHotspotLabel = "Turn On App Hotspot"
    override val syncScanQrButton = "Scan Sync QR Code"
    override val syncConnectAndSyncButton = "Pair & Sync Now"
    override val syncHostIpHint = "Host IP (e.g. 192.168.43.1)"
    override val syncPinHint = "6-Digit Sync PIN"
    override val syncApplyPrefsToggle = "Apply primary device theme & settings"
    override val backupPreviewTitle = "Backup Ready to Restore"
    override val backupConfirmRestoreButton = "Restore Now"
    override val backupContactsCountLabel = "Contacts"
    override val backupGroupsCountLabel = "Groups"
    override val backupMessagesCountLabel = "Messages"
    override val backupTranscriptsCountLabel = "Transcripts"
    override val backupCallsCountLabel = "Calls"
    override val backupContinueInspectButton = "Unlock & Preview"
    override val activeLiveLocationLabel = "Live Location Active"
    override val activeWatchSessionLabel = "Watch Together Session"
    override val shareHubTitle = "Fast File Share"
    override val shareHubSubtitle = "App Hotspot • Wi-Fi Direct • Same Wi-Fi"
    override val shareSendAction = "Send Files"
    override val shareSendDesc = "Photos, videos, audio, PDFs, APKs, ZIPs & any file"
    override val shareReceiveAction = "Receive Files"
    override val shareReceiveDesc = "Open Hotspot / Wi-Fi Direct QR to receive"
    override val shareHistoryAction = "Transfer History"
    override val shareNearbyTitle = "Nearby Receivers"
    override val shareScanningPeers = "Looking for nearby receivers..."
    override val shareNoPeersFound = "No nearby devices found yet. Keep Receive open on the other phone, or scan its QR code."
    override val shareScanAgain = "Rescan"
    override val shareQrPairButton = "Scan Receiver QR"
    override val shareConnectingTitle = "Connecting"
    override val shareConnectingRetry = "Try Again"
    override val shareSelectFilesTitle = "Choose Files"
    override val sharePickPhotosVideos = "Photos & Videos"
    override val sharePickAudio = "Audio"
    override val sharePickPdfDocs = "PDF & Docs"
    override val sharePickApkArchive = "APK & ZIP"
    override val sharePickAllFiles = "All Files"
    override val shareAddNearTalkApk = "Share App"
    override val shareSelectedCountLabel = "Selected"
    override val shareSendNowButton = "Send Now"
    override val shareProgressTitle = "Sending Files"
    override val sharePauseAll = "Pause All"
    override val shareResumeAll = "Resume All"
    override val shareCancelAll = "Cancel"
    override val shareRetryFailed = "Retry Failed"
    override val shareCompletedTitle = "Transfer Complete"
    override val shareShaVerifiedBadge = "SHA-256 Verified"
    override val shareSaveDownloads = "Save"
    override val shareSendMore = "Send More"
    override val shareDone = "Done"
    override val shareHistoryTitle = "Transfer History"
    override val shareHistoryAll = "All"
    override val shareHistorySent = "Sent"
    override val shareHistoryReceived = "Received"
    override val shareHistoryEmpty = "No file transfers recorded yet."
    override val shareReceiveWaiting = "Ready to Receive"
    override val shareReceiveHotspotHint = "Keep this screen open. Sender can scan this QR or join directly over Wi-Fi."
    override val exitConfirmTitle = "Exit NEAR TALK?"
    override val exitConfirmBody = "Are you sure you want to close NEAR TALK?"
    override val exitConfirmActiveOpBody = "An active call or file transfer is currently running. Exiting may interrupt it."
    override val exitStayButton = "Stay"
    override val exitConfirmButton = "Exit"
    override val chatLargeFileRedirectNotice = "Files or videos over 25 MB must be sent using the dedicated File Sharing section."
    override val shareIncomingRequestTitle = "Incoming File Request"
    override val shareIncomingFromPrefix = "From"
    override val shareAcceptButton = "Accept"
    override val shareRejectButton = "Decline"
    override val shareWaitingApproval = "Waiting for receiver..."
    override val shareRejectedByReceiver = "Receiver declined the file transfer."
    override val shareWifiDisabledTitle = "Wi-Fi Is Off"
    override val shareWifiDisabledDesc = "Turn on Wi-Fi or start App Hotspot to send & receive at full speed."
    override val shareOpenWifiSettings = "Wi-Fi Settings"
    override val shareUseAppHotspot = "App Hotspot"
    override val shareUseWifiDirect = "Wi-Fi Direct"
    override val shareBluetoothSmallOnlyNote = "Instant QR • Multi-GB Wi-Fi transfer"
    override val shareRetryCheck = "Refresh"
    override val connectionsTitle = "Connections"
    override val connectionsInfoTitle = "How Connections Work"
    override val connectionsInfoBody = "Choose which offline Wi-Fi links NEAR TALK uses to discover friends, chat, call, and share files:\n\n• Hotspot / Wi-Fi Direct: Direct high-speed link without a router.\n• Same Wi-Fi network: Fast chat, HD calls & multi-GB file sharing when both phones share a router or hotspot."
    override val connHotspotTitle = "Hotspot / Wi-Fi Direct"
    override val connHotspotDesc = "Connect directly via App Hotspot or Wi-Fi Direct without a router for high-speed chats, calls, and file sharing."
    override val connSameWifiTitle = "Same Wi-Fi network"
    override val connSameWifiDesc = "Connect to contacts on the same Wi-Fi network or router"
    override val connBluetoothTitle = "Wi-Fi Relay"
    override val connBluetoothDesc = "Connect to nearby contacts over Wi-Fi"
    override val connStatusHeading = "Status:"
    override val connWifiConnected = "Your phone is connected to Wi-Fi"
    override val connWifiNotConnected = "Your phone is not connected to a Wi-Fi network"
    override val connHotspotActive = "App Hotspot is active"
    override val connP2pGroupReady = "Wi-Fi Direct link is active"
    override val connWifiHardwareOff = "Your phone's Wi-Fi is turned off"
    override val connWifiReadyIdle = "Wi-Fi Direct is idle and ready"
    override val connBtHardwareOn = "Wi-Fi radio ready"
    override val connBtHardwareOff = "Wi-Fi radio off"
    override val connNearTalkActiveSuffix = "NEAR TALK is active on"
    override val connNearTalkConnectedSuffix = "NEAR TALK is connected to"
    override val connNearTalkWaitingSuffix = "NEAR TALK is listening for nearby devices"
    override val connDisabledInApp = "Turned off in NEAR TALK"
    override val connTurnOnBt = "Open Wi-Fi"
    override val connOpenWifiSettings = "Open Wi-Fi"
    override val connStartHotspot = "Start Hotspot"
    override val connStartP2p = "Wi-Fi Direct"
    override val settingsConnectionsTitle = "Connections"
    override val settingsConnectionsSubtitle = "Control Hotspot / Wi-Fi Direct & Same Wi-Fi"
    override val companyName = "NEAR"
    override val fromCompanyLabel = "from NEAR"
}

private object BengaliStrings : AppStrings {
    override val navChats = "চ্যাট"
    override val navNearby = "কাছাকাছি"
    override val navCalls = "কল"
    override val navSettings = "সেটিংস"
    override val welcomeHeadline = "ইন্টারনেট ছাড়াই\nসরাসরি চ্যাট ও কল"
    override val welcomeDesc = "আশেপাশের বন্ধুদের সাথে সরাসরি কথা বলুন, ভিডিও কল করুন ও বড় ফাইল পাঠান — কোনো এমবি বা সিম লাগবে না।"
    override val getStarted = "শুরু করুন"
    override val featureOfflineTitle = "অফলাইন চ্যাট ও ভিডিও কল"
    override val featureOfflineDesc = "হটস্পট ও Wi-Fi দিয়ে সরাসরি কথা, ভিডিও ও ওয়াকি-টকি।"
    override val featureFastShareTitle = "সুপারফাস্ট ফাইল শেয়ার"
    override val featureFastShareDesc = "Wi-Fi গতিতে ৪ GB পর্যন্ত ছবি, ভিডিও ও বড় ফাইল পাঠান।"
    override val featurePrivateTitle = "সম্পূর্ণ নিরাপদ ও প্রাইভেট"
    override val featurePrivateDesc = "PIN ও ফিঙ্গারপ্রিন্ট লকসহ এনক্রিপ্টেড অফলাইন চ্যাট।"
    override val activeAndFriends = "সক্রিয় বন্ধু"
    override val scanLabel = "স্ক্যান"
    override val groupLabel = "মেশ গ্রুপ"
    override val chatsTitle = "চ্যাট"
    override val searchChatsHint = "চ্যাট বা গ্রুপ খুঁজুন..."
    override val newGroup = "নতুন গ্রুপ"
    override val createGroupTitle = "নতুন গ্রুপ খুলুন"
    override val createGroupHint = "গ্রুপের নাম লিখুন"
    override val create = "তৈরি করুন"
    override val noChatsTitle = "এখনও কোনো চ্যাট নেই"
    override val noChatsSubtitle = "কাছাকাছি বন্ধুর সাথে যুক্ত হতে স্ক্যান চাপুন।"
    override val scanNearby = "কাছাকাছি খুঁজুন"
    override val permissionsNeededTitle = "পারমিশন প্রয়োজন"
    override val permissionsNeededSubtitle = "চ্যাট ও কলের জন্য কাছাকাছি Wi-Fi, মাইক ও ক্যামেরা অনুমতি দিন।"
    override val grant = "অনুমতি দিন"
    override val bluetoothOffTitle = "Wi-Fi / হটস্পট বন্ধ আছে"
    override val bluetoothOffSubtitle = "যুক্ত হতে Wi-Fi বা হটস্পট চালু করুন।"
    override val locationOffForScanTitle = "লোকেশন (GPS) বন্ধ আছে"
    override val locationOffForScanSubtitle = "Wi-Fi ডাইরেক্ট ও হটস্পট খোঁজার জন্য প্রয়োজনে Location চালু রাখুন।"
    override val openSettingsLabel = "চালু করুন"
    override val enable = "চালু করুন"
    override val cancel = "বাতিল"
    override val close = "বন্ধ করুন"
    override val ok = "ঠিক আছে"
    override val nearbyTitle = "কাছাকাছি"
    override val stopScan = "থামান"
    override val groupChat = "গ্রুপ চ্যাট"
    override val openChat = "চ্যাট খুলুন"
    override val disconnect = "বিচ্ছিন্ন"
    override val disconnectAll = "সব বিচ্ছিন্ন"
    override val fastWifiMode = "দ্রুত Wi-Fi মোড"
    override val fastWifiSubtitle = "দ্রুত ফাইল পাঠাতে হটস্পট ও Wi-Fi ডাইরেক্ট"
    override val hotspotCardTitle = "Wi-Fi হটস্পট"
    override val wifiDirectTitle = "Wi-Fi ডাইরেক্ট"
    override val wifiDirectSubtitle = "রাউটার ছাড়াই বেশি দূরত্বে সংযোগ"
    override val wifiDirectScan = "খুঁজুন"
    override val wifiDirectCreateGroup = "গ্রুপ খুলুন"
    override val wifiDirectDisconnect = "ছেড়ে দিন"
    override val acceptedFriends = "বন্ধুরা"
    override val nearbyNewUsers = "কাছাকাছি মানুষ"
    override val connectLabel = "যুক্ত হন"
    override val chatLabel = "চ্যাট"
    override val noCallsTitle = "এখনও কোনো কল নেই"
    override val noCallsSubtitle = "আপনার ভয়েস ও ভিডিও কল এখানে দেখা যাবে।"
    override val clearAll = "সব মুছুন"
    override val searchMessagesHint = "মেসেজ খুঁজুন..."
    override val disappearingMessages = "স্বয়ংক্রিয় মুছে যাওয়া মেসেজ"
    override val disappearOff = "বন্ধ"
    override val disappear1h = "১ ঘণ্টা"
    override val disappear24h = "২৪ ঘণ্টা"
    override val disappear7d = "৭ দিন"
    override val walkieTalkieHold = "ধরে রেখে কথা বলুন (ওয়াকি-টকি)"
    override val walkieTalkieTalking = "কথা চলছে..."
    override val walkieTalkieMode = "ওয়াকি-টকি"
    override val walkieMicPermissionNeeded = "ওয়াকি-টকি ব্যবহার করতে মাইক্রোফোন অনুমতি দিন।"
    override val sendPhoto = "ছবি"
    override val sendVideo = "ভিডিও"
    override val sendFile = "ফাইল"
    override val fastShare = "শেয়ার"
    override val fastShareTitle = "ফাস্ট শেয়ার"
    override val fastShareSubtitle = "সরাসরি অফলাইনে পাঠান"
    override val fastShareHdPhotos = "ছবি"
    override val fastShareHdPhotosDesc = "হাই-কোয়ালিটি ছবি (১০০ MB পর্যন্ত)"
    override val fastShareLargeVideos = "ভিডিও"
    override val fastShareLargeVideosDesc = "বড় ভিডিও (৪ GB পর্যন্ত)"
    override val fastShareAllFiles = "ফাইল ও ডকুমেন্ট"
    override val fastShareAllFilesDesc = "PDF, APK বা ZIP (৪ GB পর্যন্ত)"
    override val fastShareWifiTurboActive = "দ্রুত Wi-Fi চালু আছে"
    override val fastShareBluetoothActive = "হটস্পট / Wi-Fi চালু • দ্রুত ফাইল আদান-প্রদানের জন্য প্রস্তুত"
    override val fastShareBoostHotspot = "Wi-Fi দিয়ে গতি বাড়ান"
    override val fastShareHotspotActiveInfo = "হটস্পট চালু • বন্ধুকে Wi-Fi-তে যুক্ত হতে বলুন"
    override val settingsTitle = "সেটিংস"
    override val languageSection = "ভাষা"
    override val appLanguageLabel = "অ্যাপের ভাষা"
    override val appearanceSection = "থিম ও সাউন্ড"
    override val bluetoothAlertsSection = "সংযোগ ও এলার্ট"
    override val proximityAlertTitle = "বন্ধু কাছে এলে এলার্ট"
    override val proximityAlertSubtitle = "পরিচিত বন্ধু কাছে এলে নোটিফিকেশন দিবে"
    override val fullScreenCallTitle = "ফুল-স্ক্রিন কল স্ক্রিন"
    override val fullScreenCallEnabled = "চালু আছে"
    override val fullScreenCallTapEnable = "কল স্ক্রিনে দেখাতে ট্যাপ করুন"
    override val privacySecuritySection = "প্রাইভেসি ও নিরাপত্তা"
    override val appLockTitle = "অ্যাপ লক (PIN)"
    override val appLockSubtitle = "অ্যাপ খুলতে PIN চাইবে"
    override val changePinTitle = "PIN পরিবর্তন করুন"
    override val biometricUnlockTitle = "ফিঙ্গারপ্রিন্ট / স্ক্রিন লক"
    override val biometricUnlockSubtitle = "ফিঙ্গারপ্রিন্ট বা স্ক্রিন লক দিয়ে খুলুন"
    override val unlockTitle = "NEAR TALK লক করা"
    override val unlockSubtitle = "চ্যাট খুলতে আপনার PIN দিন"
    override val wrongPinError = "PIN ভুল হয়েছে। আবার চেষ্টা করুন।"
    override val unlockWithDevice = "ফিঙ্গারপ্রিন্ট / স্ক্রিন লক দিয়ে খুলুন"
    override val backupSection = "চ্যাট ব্যাকআপ"
    override val exportBackupTitle = "ব্যাকআপ সেভ করুন"
    override val exportBackupSubtitle = "ফোনে পাসওয়ার্ড-সুরক্ষিত ব্যাকআপ রাখুন"
    override val restoreBackupTitle = "ব্যাকআপ রিস্টোর করুন"
    override val restoreBackupSubtitle = "আগের ব্যাকআপ ফাইল থেকে চ্যাট ফেরান"
    override val shareAppOffline = "অফলাইনে অ্যাপ শেয়ার করুন (APK)"
    override val shareAppOfflineDesc = "ইন্টারনেট ছাড়াই বন্ধুকে NEAR TALK পাঠান"
    override val pausedLabel = "বিরতি"
    override val cancelAndDelete = "বাতিল ও মুছুন"
    override val sharedMediaTitle = "শেয়ার করা ছবি, ভিডিও ও ফাইল"
    override val tabPhotos = "ছবি"
    override val tabVideos = "ভিডিও"
    override val tabDocs = "ডকুমেন্ট"
    override val pinMessage = "পিন করুন"
    override val unpinMessage = "আনপিন করুন"
    override val editMessage = "এডিট"
    override val forwardMessage = "ফরোয়ার্ড"
    override val createPoll = "পোল"
    override val myStatus = "আমার স্ট্যাটাস"
    override val addStatus = "নতুন স্ট্যাটাস দিন"
    override val archivedChats = "আর্কাইভ করা"
    override val muteChat = "মিউট করুন"
    override val unmuteChat = "আনমিউট করুন"
    override val archiveChat = "আর্কাইভ"
    override val unarchiveChat = "আর্কাইভ থেকে সরান"
    override val qualityHd = "HD আসল"
    override val qualityFast = "দ্রুত কমপ্রেস"
    override val optionalCaptionHint = "ক্যাপশন লিখুন (ঐচ্ছিক)..."
    override val meshViaPrefix = "মেশ নেটওয়ার্কে যুক্ত"
    override val meshHopsUnit = "হপ দূরে"
    override val meshRelayBadge = "মেশ রিলে"
    override val meshReachableFriends = "মেশ দিয়ে দূরের বন্ধু"
    override val meshFriendsSubtitle = "মাঝখানের ফোনের মাধ্যমে নিরাপদ এন্ড-টু-এন্ড সংযোগ"
    override val compassRadarTitle = "অফলাইন কম্পাস ও রাডার"
    override val compassRadarSubtitle = "সরাসরি দিকনির্দেশ ও Wi-Fi সিগন্যাল দূরত্ব"
    override val distanceApproxMeters = "মি. দূরে (আনুমানিক)"
    override val viewOnceLabel = "একবার দেখুন (1x)"
    override val viewOnceOpenedLabel = "দেখা হয়েছে • মুছে গেছে"
    override val viewOnceScreenshotNotice = "একবার দেখা যাবে • স্ক্রিনশট ব্লক করা"
    override val hiddenVaultTitle = "গোপন ভল্ট"
    override val hideInVault = "ভল্টে লুকান"
    override val unhideFromVault = "ভল্ট থেকে বের করুন"
    override val unlockVaultSubtitle = "লুকানো চ্যাট দেখতে PIN বা স্ক্রিন লক দিন"
    override val radarTitle = "রাডার"
    override val radarScanningStatus = "স্ক্যান চলছে..."
    override val radarPausedStatus = "বিরতি"
    override val radarEmptyTitle = "আশেপাশের বন্ধুদের খোঁজা হচ্ছে..."
    override val radarAccuracyNote = "দূরত্ব আনুমানিক — দেয়াল ও মানুষের উপস্থিতিতে সিগন্যাল কম-বেশি হতে পারে।"
    override val radarPermissionTitle = "Wi-Fi স্ক্যান অনুমতি প্রয়োজন"
    override val radarPermissionDesc = "ইন্টারনেট ছাড়াই রাডারে কাছাকাছি বন্ধুদের দেখতে Wi-Fi / লোকেশন অনুমতি দিন।"
    override val radarDist1to2m = "প্রায় ১-২ মিটার"
    override val radarDist2to5m = "প্রায় ২-৫ মিটার"
    override val radarDist5to10m = "প্রায় ৫-১০ মিটার"
    override val radarDist10to20m = "প্রায় ১০-২০ মিটার"
    override val radarDist20plusM = "প্রায় ২০+ মিটার"
    override val radarSignalStrong = "শক্তিশালী"
    override val radarSignalMedium = "মাঝারি"
    override val radarSignalWeak = "দুর্বল"
    override val radarUnknownDevice = "অপরিচিত ব্যবহারকারী"
    override val radarTrustedFriend = "বিশ্বস্ত বন্ধু"
    override val radarFindLabel = "খুঁজুন"
    override val radarCallLabel = "কল"
    override val radarSoundOn = "রাডার শব্দ চালু"
    override val radarSoundOff = "রাডার শব্দ বন্ধ"
    override val findTitle = "বন্ধু খুঁজুন"
    override val findWaitingConsent = "বন্ধুর অনুমতির অপেক্ষা করা হচ্ছে..."
    override val findHot = "খুব কাছে! (Hot)"
    override val findWarm = "কাছাকাছি (Warm)"
    override val findCold = "দূরে আছে (Cold)"
    override val findSignalLost = "সিগন্যাল খোঁজা হচ্ছে..."
    override val findRingMyPhone = "আমার ফোন বাজান"
    override val findStopRinging = "রিং বন্ধ করুন"
    override val findStopButton = "খোঁজা বন্ধ করুন"
    override val findSharingWith = "আপনার অবস্থান শেয়ার হচ্ছে:"
    override val findPeerRingingBanner = "আপনার বন্ধুর ফোন আশেপাশেই বাজছে!"
    override val findIncomingTitle = "বন্ধু খোঁজার অনুরোধ"
    override val findIncomingDesc = "Wi-Fi সিগন্যালের মাধ্যমে আপনাকে খুঁজে পেতে চান।"
    override val findAcceptButton = "অনুমতি দিন"
    override val findDeclineButton = "না"
    override val findAutoAcceptTitle = "অটো-এক্সেপ্ট (বন্ধু খোঁজা)"
    override val findAutoAcceptSubtitle = "শুধু বিশ্বস্ত বন্ধুরা জিজ্ঞাসা ছাড়াই খুঁজতে পারবে"
    override val findSelectFriendTitle = "বিশ্বস্ত বন্ধু বাছাই করুন"
    override val findNoTrustedFriends = "বন্ধু খুঁজতে হলে চ্যাট থেকে আগে বন্ধুকে বিশ্বস্ত (Trusted) করুন।"
    override val convertToTextLabel = "লেখায় রূপান্তর"
    override val transcribingLabel = "রূপান্তর হচ্ছে..."
    override val transcriptTitle = "অফলাইন ট্রান্সক্রিপ্ট"
    override val missingSpeechPackNote = "অফলাইনে ভয়েস থেকে লেখা পেতে ফোনের Speech সেটিংস থেকে অফলাইন প্যাক নামান।"
    override val openSpeechSettingsLabel = "স্পিচ সেটিংস খুলুন"
    override val voiceEffectNormal = "সাধারণ"
    override val voiceEffectRobot = "রোবট"
    override val voiceEffectChild = "শিশু"
    override val voiceEffectWoman = "মহিলা"
    override val voiceEffectSoftGirl = "তরুণী (সফট)"
    override val voiceEffectWarmMale = "পুরুষ (ন্যাচারাল)"
    override val voiceEffectDeep = "ভারী গলা"
    override val voiceEffectEcho = "ইকো"
    override val voiceEffectPreviewLabel = "শুনুন"
    override val voiceEffectStopPreview = "থামান"
    override val voiceEffectAlteredTag = "ভয়েস ইফেক্ট"
    override val voiceChangerCallLabel = "ভয়েস"
    override val watchTogetherTitle = "একসাথে দেখুন"
    override val watchPickVideoButton = "ফোন থেকে ভিডিও বাছাই করুন"
    override val watchFastWifiRequired = "দ্রুত Wi-Fi সংযোগ প্রয়োজন"
    override val watchFastWifiRequiredDesc = "একসাথে ভিডিও দেখার জন্য সরাসরি Wi-Fi বা হটস্পট সংযোগ প্রয়োজন।"
    override val watchTransferringVideo = "Wi-Fi-তে এনক্রিপ্টেড ভিডিও পাঠানো হচ্ছে..."
    override val watchSyncingClock = "সময় সিঙ্ক হচ্ছে..."
    override val watchEndSession = "সেশন শেষ করুন"
    override val watchSessionEnded = "সেশন শেষ এবং অস্থায়ী ফাইল মুছে ফেলা হয়েছে"
    override val watchEmptySubtitle = "ফোন থেকে ভিডিও বাছাই করে Wi-Fi দিয়ে পাঠান এবং দুজন একসাথে দেখুন।"
    override val watchSyncedChip = "সিঙ্কড"
    override val watchGuestJoinedPrompt = "একসাথে দেখার ভিডিও পাঠিয়েছেন। এখন খুলবেন?"
    override val locationPinTitle = "লোকেশন পিন"
    override val offlineMapTitle = "অফলাইন ম্যাপ"
    override val sendLocationLabel = "লোকেশন"
    override val sendPinButton = "পিন পাঠান"
    override val pinLabelHint = "জায়গার নাম (ঐচ্ছিক, যেমন: মেইন গেট)"
    override val liveLocationToggleLabel = "১৫ মিনিটের লাইভ লোকেশন"
    override val liveLocationActiveBanner = "লাইভ লোকেশন চালু আছে (১৫ মি.)"
    override val liveLocationEndedLabel = "লাইভ লোকেশন বন্ধ হয়েছে"
    override val stopLiveLocationButton = "শেয়ার বন্ধ"
    override val tapMapToDropPinHint = "পিন বসাতে ম্যাপের যেকোনো জায়গায় ট্যাপ করুন।"
    override val downloadOfflineRegion = "এলাকা সেভ"
    override val downloadingRegionProgress = "ম্যাপ সেভ হচ্ছে..."
    override val offlineRegionSavedNote = "এই ম্যাপ এলাকা অফলাইনের জন্য সেভ হয়েছে।"
    override val offlineRegionNeedInternetNote = "নতুন এলাকা সেভ করতে একবার নেট লাগবে; আগের সেভ করা ম্যাপ অফলাইনেই চলবে।"
    override val cachedTilesLabel = "অফলাইন ক্যাশ"
    override val navigateToPinLabel = "পিন-এ দিকনির্দেশ"
    override val stopNavigationLabel = "নেভিগেশন বন্ধ"
    override val useMyGpsLabel = "আমার GPS"
    override val locationPermissionTitle = "লোকেশন অনুমতি"
    override val locationPermissionRationale = "আপনি নিজে পিন দিতে, লাইভ লোকেশন পাঠাতে বা কম্পাস দিকনির্দেশ দেখতেই কেবল GPS ব্যবহার করা হবে।"
    override val gpsDisabledNotice = "লাইভ অবস্থানের জন্য ফোনের GPS / Location চালু করুন।"
    override val compassUnavailableNotice = "এই ফোনে কম্পাস সেন্সর নেই; শুধু ম্যাপ ও দূরত্ব দেখাচ্ছে।"
    override val viewOnMapLabel = "ম্যাপ খুলুন"
    override val videoFiltersLabel = "ফিল্টার"
    override val filterOriginal = "আসল"
    override val filterBeauty = "বিউটি"
    override val filterGlow = "গ্লো"
    override val filterVivid = "উজ্জ্বল"
    override val filterBw = "সাদাকালো"
    override val filterWarm = "উষ্ণ"
    override val filterCool = "শীতল"
    override val minimizeCallLabel = "ছোট করুন"
    override val systemPipLabel = "PiP"
    override val tapToExpandCall = "কলে ফিরতে ট্যাপ করুন"
    override val multiDeviceSyncTitle = "মাল্টি-ডিভাইস সিঙ্ক"
    override val multiDeviceSyncSubtitle = "ট্যাবলেট বা ২য় ফোনে চ্যাট, গ্রুপ ও ট্রান্সক্রিপ্ট সিঙ্ক করুন"
    override val syncHostTab = "এই ডিভাইস (হোস্ট)"
    override val syncJoinTab = "যুক্ত হয়ে নিন"
    override val syncStartHostButton = "QR ও ৬-ডিজিট PIN দেখান"
    override val syncStopHostButton = "হোস্টিং বন্ধ করুন"
    override val syncHostWifiNeeded = "উভয় ডিভাইস একই Wi-Fi বা হটস্পটে যুক্ত করুন।"
    override val syncStartHotspotLabel = "অ্যাপ হটস্পট চালু করুন"
    override val syncScanQrButton = "সিঙ্ক QR স্ক্যান করুন"
    override val syncConnectAndSyncButton = "যুক্ত হয়ে সিঙ্ক করুন"
    override val syncHostIpHint = "হোস্ট IP (যেমন: 192.168.43.1)"
    override val syncPinHint = "৬-ডিজিট সিঙ্ক PIN"
    override val syncApplyPrefsToggle = "প্রথম ফোনের থিম ও সেটিংস বসান"
    override val backupPreviewTitle = "রিস্টোর করার আগে বিবরণ"
    override val backupConfirmRestoreButton = "রিস্টোর করুন"
    override val backupContactsCountLabel = "কন্টাক্ট"
    override val backupGroupsCountLabel = "গ্রুপ"
    override val backupMessagesCountLabel = "মেসেজ"
    override val backupTranscriptsCountLabel = "ট্রান্সক্রিপ্ট"
    override val backupCallsCountLabel = "কল"
    override val backupContinueInspectButton = "আনলক ও প্রিভিউ"
    override val activeLiveLocationLabel = "লাইভ লোকেশন চালু"
    override val activeWatchSessionLabel = "একসাথে দেখুন সেশন"
    override val shareHubTitle = "দ্রুত ফাইল শেয়ার"
    override val shareHubSubtitle = "হটস্পট • Wi-Fi Direct • একই Wi-Fi"
    override val shareSendAction = "ফাইল পাঠান"
    override val shareSendDesc = "ছবি, ভিডিও, অডিও, PDF, APK ও যেকোনো ফাইল"
    override val shareReceiveAction = "ফাইল গ্রহণ করুন"
    override val shareReceiveDesc = "হটস্পট বা Wi-Fi Direct QR দিয়ে দ্রুত নিন"
    override val shareHistoryAction = "ট্রান্সফার হিস্ট্রি"
    override val shareNearbyTitle = "কাছাকাছি ডিভাইস"
    override val shareScanningPeers = "কাছাকাছি ডিভাইস খোঁজা হচ্ছে..."
    override val shareNoPeersFound = "এখনও কোনো ডিভাইস পাওয়া যায়নি। অন্য ফোনে Receive স্ক্রিন চালু রাখুন অথবা QR স্ক্যান করুন।"
    override val shareScanAgain = "রিস্ক্যান"
    override val shareQrPairButton = "QR স্ক্যান করুন"
    override val shareConnectingTitle = "সংযুক্ত হচ্ছে"
    override val shareConnectingRetry = "আবার চেষ্টা"
    override val shareSelectFilesTitle = "ফাইল বাছাই করুন"
    override val sharePickPhotosVideos = "ছবি ও ভিডিও"
    override val sharePickAudio = "অডিও"
    override val sharePickPdfDocs = "PDF ও ডক"
    override val sharePickApkArchive = "APK ও ZIP"
    override val sharePickAllFiles = "সব ফাইল"
    override val shareAddNearTalkApk = "অ্যাপ পাঠান"
    override val shareSelectedCountLabel = "বাছাইকৃত"
    override val shareSendNowButton = "এখনই পাঠান"
    override val shareProgressTitle = "ফাইল পাঠানো হচ্ছে"
    override val sharePauseAll = "সব থামান"
    override val shareResumeAll = "সব চালু"
    override val shareCancelAll = "বাতিল"
    override val shareRetryFailed = "পুনরায় চেষ্টা"
    override val shareCompletedTitle = "সম্পন্ন হয়েছে"
    override val shareShaVerifiedBadge = "SHA-256 যাচাইকৃত"
    override val shareSaveDownloads = "সেভ করুন"
    override val shareSendMore = "আরও পাঠান"
    override val shareDone = "সম্পন্ন"
    override val shareHistoryTitle = "ট্রান্সফার হিস্ট্রি"
    override val shareHistoryAll = "সব"
    override val shareHistorySent = "পাঠানো"
    override val shareHistoryReceived = "প্রাপ্ত"
    override val shareHistoryEmpty = "এখনও কোনো ফাইল আদান-প্রদান হয়নি।"
    override val shareReceiveWaiting = "গ্রহণের জন্য প্রস্তুত"
    override val shareReceiveHotspotHint = "এই স্ক্রিনটি খোলা রাখুন। অন্য ফোন থেকে এই QR স্ক্যান করলেই সরাসরি উচ্চগতিতে সংযোগ হবে।"
    override val exitConfirmTitle = "NEAR TALK থেকে বের হবেন?"
    override val exitConfirmBody = "আপনি কি নিশ্চিতভাবে NEAR TALK বন্ধ করতে চান?"
    override val exitConfirmActiveOpBody = "বর্তমানে একটি কল বা ফাইল ট্রান্সফার চলছে। বের হলে তা ব্যাহত হতে পারে।"
    override val exitStayButton = "থাকুন"
    override val exitConfirmButton = "বের হোন"
    override val chatLargeFileRedirectNotice = "২৫ MB-এর বড় ফাইল বা ভিডিও পাঠাতে ডেডিকেটেড ফাইল শেয়ারিং অপশন ব্যবহার করুন।"
    override val shareIncomingRequestTitle = "নতুন ফাইল গ্রহণের অনুরোধ"
    override val shareIncomingFromPrefix = "প্রেরক"
    override val shareAcceptButton = "গ্রহণ করুন"
    override val shareRejectButton = "বাতিল"
    override val shareWaitingApproval = "রিসিভারের অনুমতির অপেক্ষা..."
    override val shareRejectedByReceiver = "রিসিভার ফাইলটি গ্রহণ করেননি।"
    override val shareWifiDisabledTitle = "Wi-Fi বন্ধ আছে"
    override val shareWifiDisabledDesc = "ফুল স্পিডে ফাইল আদান-প্রদানের জন্য Wi-Fi বা অ্যাপ হটস্পট চালু করুন।"
    override val shareOpenWifiSettings = "Wi-Fi সেটিংস"
    override val shareUseAppHotspot = "অ্যাপ হটস্পট"
    override val shareUseWifiDirect = "Wi-Fi Direct"
    override val shareBluetoothSmallOnlyNote = "তাৎক্ষণিক QR • মাল্টি-GB Wi-Fi ট্রান্সফার"
    override val shareRetryCheck = "রিফ্রেশ"
    override val connectionsTitle = "কানেকশন"
    override val connectionsInfoTitle = "কানেকশন কীভাবে কাজ করে"
    override val connectionsInfoBody = "NEAR TALK ইন্টারনেট ছাড়াই কোন Wi-Fi মাধ্যম দিয়ে কথা বলবে, কল করবে ও ফাইল শেয়ার করবে তা এখান থেকে নিয়ন্ত্রণ করুন:\n\n• হটস্পট / Wi-Fi Direct: রাউটার ছাড়াই সরাসরি উচ্চগতির সংযোগ।\n• একই Wi-Fi নেটওয়ার্ক: একই রাউটার বা হটস্পটে যুক্ত থাকলে তাৎক্ষণিক অডিও/ভিডিও কল ও দ্রুত ফাইল শেয়ার।"
    override val connHotspotTitle = "হটস্পট / Wi-Fi Direct"
    override val connHotspotDesc = "রাউটার ছাড়াই সরাসরি অ্যাপ হটস্পট বা Wi-Fi Direct দিয়ে দ্রুত ফাইল শেয়ার, চ্যাট ও কল করুন।"
    override val connSameWifiTitle = "একই Wi-Fi নেটওয়ার্ক"
    override val connSameWifiDesc = "একই Wi-Fi রাউটার বা নেটওয়ার্কে থাকা বন্ধুদের সাথে যুক্ত হোন"
    override val connBluetoothTitle = "Wi-Fi রিলে"
    override val connBluetoothDesc = "কাছাকাছি বন্ধুদের সাথে Wi-Fi-এর মাধ্যমে যুক্ত হোন"
    override val connStatusHeading = "অবস্থা:"
    override val connWifiConnected = "আপনার ফোন Wi-Fi-তে যুক্ত আছে"
    override val connWifiNotConnected = "আপনার ফোন কোনো Wi-Fi নেটওয়ার্কে যুক্ত নেই"
    override val connHotspotActive = "অ্যাপ হটস্পট চালু আছে"
    override val connP2pGroupReady = "Wi-Fi Direct সংযোগ চালু আছে"
    override val connWifiHardwareOff = "আপনার ফোনের Wi-Fi বন্ধ আছে"
    override val connWifiReadyIdle = "Wi-Fi Direct প্রস্তুত রয়েছে"
    override val connBtHardwareOn = "Wi-Fi প্রস্তুত"
    override val connBtHardwareOff = "Wi-Fi বন্ধ"
    override val connNearTalkActiveSuffix = "NEAR TALK সক্রিয় আছে:"
    override val connNearTalkConnectedSuffix = "NEAR TALK যুক্ত আছে:"
    override val connNearTalkWaitingSuffix = "NEAR TALK কাছাকাছি সংযোগের অপেক্ষায় আছে"
    override val connDisabledInApp = "NEAR TALK-এ বন্ধ রাখা হয়েছে"
    override val connTurnOnBt = "Wi-Fi খুলুন"
    override val connOpenWifiSettings = "Wi-Fi খুলুন"
    override val connStartHotspot = "হটস্পট চালু"
    override val connStartP2p = "Wi-Fi Direct"
    override val settingsConnectionsTitle = "কানেকশন (Connections)"
    override val settingsConnectionsSubtitle = "হটস্পট / Wi-Fi Direct ও একই Wi-Fi নিয়ন্ত্রণ"
    override val companyName = "NEAR"
    override val fromCompanyLabel = "from NEAR"
}
