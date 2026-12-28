package com.example.navigation

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.audio.CallState
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.CallHistoryScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ConnectionRequestScreen
import com.example.ui.screens.ConnectionsScreen
import com.example.ui.screens.FindFriendScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.LockScreen
import com.example.ui.screens.NearbyScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RadarScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.viewmodel.CallHistoryViewModel
import com.example.ui.viewmodel.ChatListViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.FindFriendViewModel
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.NearTalkViewModelFactory
import com.example.ui.viewmodel.NearbyViewModel
import com.example.ui.viewmodel.RadarViewModel
import com.example.ui.viewmodel.SettingsViewModel
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import com.example.ui.components.AvatarBadge
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.BrandTealDark
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.DateTimeUtils
import com.example.online.ui.OnlineModeContainer
import com.example.util.LocalAppStrings
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun AppNavigation(
    factory: NearTalkViewModelFactory,
    pendingOpenPeerIdFlow: StateFlow<String?>,
    onConsumedOpenPeerId: () -> Unit,
    onEnsureBluetoothServiceStarted: () -> Unit,
    isAppLocked: Boolean = false,
    onAppUnlocked: () -> Unit = {},
    isInSystemPip: Boolean = false,
    onEnterSystemPip: () -> Boolean = { false },
) {
    val strings = LocalAppStrings.current
    val topLevelDestinations = remember(strings) {
        listOf(
            TopLevelDestination(Screen.ROUTE_HOME, strings.navChats, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chats"),
            TopLevelDestination(Screen.ROUTE_NEARBY, strings.navNearby, Icons.Rounded.Radar, Icons.Rounded.WifiTethering, "nav_nearby"),
            TopLevelDestination(Screen.ROUTE_ONLINE, "Online", Icons.Rounded.Public, Icons.Rounded.Public, "nav_online"),
            TopLevelDestination(Screen.ROUTE_CALLS, strings.navCalls, Icons.Rounded.Call, Icons.Outlined.Call, "nav_calls"),
            TopLevelDestination(Screen.ROUTE_SETTINGS, strings.navSettings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
        )
    }

    val navController: NavHostController = rememberNavController()
    val mainViewModel: MainViewModel = viewModel(factory = factory)
    val chatListViewModel: ChatListViewModel = viewModel(factory = factory)

    val isProfileLoaded by mainViewModel.isProfileLoaded.collectAsStateWithLifecycle()
    val userProfile by mainViewModel.userProfile.collectAsStateWithLifecycle()
    val connectionState by mainViewModel.connectionState.collectAsStateWithLifecycle()
    val connectedPeer by mainViewModel.connectedPeer.collectAsStateWithLifecycle()
    val connectedPeers by mainViewModel.connectedPeers.collectAsStateWithLifecycle()
    val savedDevices by mainViewModel.savedDevices.collectAsStateWithLifecycle()
    val incomingRequest by mainViewModel.incomingRequest.collectAsStateWithLifecycle()
    val connectionError by mainViewModel.connectionError.collectAsStateWithLifecycle()
    val callInfo by mainViewModel.callInfo.collectAsStateWithLifecycle()
    val micLevel by mainViewModel.micLevel.collectAsStateWithLifecycle()
    val remoteVideoFrame by mainViewModel.remoteVideoFrame.collectAsStateWithLifecycle()
    val localFilteredFrame by mainViewModel.localFilteredFrame.collectAsStateWithLifecycle()
    val activeVideoFilter by mainViewModel.activeVideoFilter.collectAsStateWithLifecycle()
    val permissionBreakdown by mainViewModel.permissionBreakdown.collectAsStateWithLifecycle()
    val nearbyArrivalBanner by mainViewModel.nearbyArrivalBanner.collectAsStateWithLifecycle()
    val incomingFindRequest by mainViewModel.incomingFindRequest.collectAsStateWithLifecycle()
    val findSession by mainViewModel.findSession.collectAsStateWithLifecycle()
    val watchSession by mainViewModel.watchSession.collectAsStateWithLifecycle()
    val incomingFastShareRequest by mainViewModel.incomingFastShareRequest.collectAsStateWithLifecycle()
    val liveLocationSession by mainViewModel.liveLocationSession.collectAsStateWithLifecycle()
    val conversations by chatListViewModel.conversations.collectAsStateWithLifecycle()
    val meshReachablePeers by chatListViewModel.meshReachablePeers.collectAsStateWithLifecycle()
    val groupRooms by chatListViewModel.groupRooms.collectAsStateWithLifecycle()
    val statuses by chatListViewModel.statuses.collectAsStateWithLifecycle()
    val pendingOpenPeerId by pendingOpenPeerIdFlow.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context as? Activity
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    var pendingCallAction by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var isCallMinimizedInApp by remember { mutableStateOf(false) }
    var pendingNearbyScanAfterPermission by remember { mutableStateOf(false) }
    var nearbyPermissionScanSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(callInfo.callState, isInSystemPip) {
        if (callInfo.callState == CallState.IDLE ||
            callInfo.callState == CallState.INCOMING ||
            callInfo.callState == CallState.ENDED ||
            callInfo.callState == CallState.FAILED ||
            isInSystemPip
        ) {
            isCallMinimizedInApp = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        mainViewModel.refreshPermissionsAndBluetooth()
        onEnsureBluetoothServiceStarted()
        mainViewModel.startBluetoothAdvertisingAndServer()
        if (pendingNearbyScanAfterPermission) {
            pendingNearbyScanAfterPermission = false
            nearbyPermissionScanSeq++
        }
    }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        mainViewModel.refreshPermissionsAndBluetooth()
        val action = pendingCallAction
        pendingCallAction = null
        when (action?.first) {
            "voice" -> if (mainViewModel.hasAudioPermission()) mainViewModel.startVoiceCall(action.second)
            "video" -> if (mainViewModel.hasAudioPermission() && mainViewModel.hasCameraPermission()) {
                mainViewModel.startVideoCall(action.second)
            }
            "accept" -> if (mainViewModel.hasAudioPermission()) mainViewModel.acceptCall()
        }
    }

    fun requestVoiceCall(targetPeerId: String? = null) {
        if (mainViewModel.hasAudioPermission()) {
            mainViewModel.startVoiceCall(targetPeerId)
        } else {
            pendingCallAction = "voice" to targetPeerId
            callPermissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
    }

    fun requestVideoCall(targetPeerId: String? = null) {
        val needed = buildList {
            if (!mainViewModel.hasAudioPermission()) add(Manifest.permission.RECORD_AUDIO)
            if (!mainViewModel.hasCameraPermission()) add(Manifest.permission.CAMERA)
        }
        if (needed.isEmpty()) {
            mainViewModel.startVideoCall(targetPeerId)
        } else {
            pendingCallAction = "video" to targetPeerId
            callPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    fun requestAcceptCall() {
        val needed = buildList {
            if (!mainViewModel.hasAudioPermission()) add(Manifest.permission.RECORD_AUDIO)
            if (callInfo.isVideoCall && !mainViewModel.hasCameraPermission()) {
                add(Manifest.permission.CAMERA)
            }
        }
        if (needed.isEmpty()) {
            mainViewModel.acceptCall()
        } else {
            pendingCallAction = "accept" to null
            callPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(isProfileLoaded, userProfile.onboardingCompleted, permissionBreakdown) {
        if (isProfileLoaded && userProfile.onboardingCompleted) {
            onEnsureBluetoothServiceStarted()
            mainViewModel.startBluetoothAdvertisingAndServer()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val isTopLevelRoute = currentRoute != Screen.ROUTE_ONLINE && topLevelDestinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }

    val isCallFullScreenOverlay = callInfo.callState != CallState.IDLE && !isCallMinimizedInApp && !isInSystemPip
    BackHandler(
        enabled = !isAppLocked &&
            currentRoute == Screen.ROUTE_HOME &&
            !isCallFullScreenOverlay &&
            incomingRequest == null &&
            incomingFindRequest == null &&
            !showExitConfirmDialog,
    ) {
        showExitConfirmDialog = true
    }

    // Deep-link from message notification directly into peer conversation
    LaunchedEffect(
        pendingOpenPeerId,
        isProfileLoaded,
        userProfile.onboardingCompleted,
        currentRoute,
    ) {
        val targetPeer = pendingOpenPeerId
        if (!targetPeer.isNullOrBlank() &&
            isProfileLoaded &&
            userProfile.onboardingCompleted &&
            currentRoute != null &&
            currentRoute != Screen.ROUTE_SPLASH
        ) {
            mainViewModel.clearMessageNotification(targetPeer)
            navController.navigate(Screen.chatDetailRoute(targetPeer)) {
                launchSingleTop = true
            }
            onConsumedOpenPeerId()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (isTopLevelRoute && !useNavigationRail) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            androidx.compose.material3.HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                            ) {
                                topLevelDestinations.forEach { dest ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(navController, dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label,
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = dest.label,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        },
                                        modifier = Modifier.testTag(dest.testTag),
                                    )
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (isTopLevelRoute && useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            topLevelDestinations.forEach { dest ->
                                val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(navController, dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag),
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = Screen.ROUTE_SPLASH,
                        modifier = Modifier.weight(1f),
                    ) {
                        composable(Screen.ROUTE_SPLASH) {
                            SplashScreen(
                                isProfileLoaded = isProfileLoaded,
                                onboardingCompleted = userProfile.onboardingCompleted,
                                onNavigateNext = { goHome ->
                                    val target = if (goHome) Screen.ROUTE_HOME else Screen.ROUTE_WELCOME
                                    navController.navigate(target) {
                                        popUpTo(Screen.ROUTE_SPLASH) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable(Screen.ROUTE_WELCOME) {
                            WelcomeScreen(
                                currentLanguage = userProfile.appLanguage,
                                onSelectLanguage = { mainViewModel.setAppLanguage(it) },
                                defaultName = userProfile.displayName,
                                onQuickStart = { name, pickedUri ->
                                    mainViewModel.saveProfile(name, "", pickedUri, false) {
                                        onEnsureBluetoothServiceStarted()
                                        mainViewModel.startBluetoothAdvertisingAndServer()
                                        navController.navigate(Screen.ROUTE_HOME) {
                                            popUpTo(Screen.ROUTE_WELCOME) { inclusive = true }
                                        }
                                    }
                                },
                            )
                        }

                        composable(Screen.ROUTE_PROFILE_SETUP) {
                            ProfileScreen(
                                currentProfile = userProfile,
                                isEditingFromSettings = false,
                                permissionBreakdown = permissionBreakdown,
                                missingPermissions = mainViewModel.missingPermissions(),
                                onPermissionsResult = {
                                    mainViewModel.refreshPermissionsAndBluetooth()
                                },
                                onSaveProfile = { name, nick, uri, remove ->
                                    mainViewModel.saveProfile(name, nick, uri, remove) {
                                        onEnsureBluetoothServiceStarted()
                                        mainViewModel.startBluetoothAdvertisingAndServer()
                                        navController.navigate(Screen.ROUTE_HOME) {
                                            popUpTo(Screen.ROUTE_WELCOME) { inclusive = true }
                                        }
                                    }
                                },
                            )
                        }

                        composable(Screen.ROUTE_PROFILE_EDIT) {
                            ProfileScreen(
                                currentProfile = userProfile,
                                isEditingFromSettings = true,
                                permissionBreakdown = permissionBreakdown,
                                missingPermissions = emptyList(),
                                onPermissionsResult = { mainViewModel.refreshPermissionsAndBluetooth() },
                                onSaveProfile = { name, nick, uri, remove ->
                                    mainViewModel.saveProfile(name, nick, uri, remove) {
                                        navController.popBackStack()
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(Screen.ROUTE_HOME) {
                            HomeScreen(
                                userProfile = userProfile,
                                connectedPeers = connectedPeers,
                                savedDevices = savedDevices,
                                connectionError = connectionError,
                                missingPermissions = mainViewModel.missingPermissions(),
                                recentConversations = conversations,
                                groupRooms = groupRooms,
                                statuses = statuses,
                                nearbyArrivalBanner = nearbyArrivalBanner,
                                onDismissError = { mainViewModel.clearError() },
                                onDismissNearbyArrival = { mainViewModel.clearNearbyArrivalBanner() },
                                onRequestPermissions = {
                                    val missing = mainViewModel.missingPermissions()
                                    if (missing.isNotEmpty()) {
                                        permissionLauncher.launch(missing.toTypedArray())
                                    }
                                },
                                onOpenNearby = {
                                    navigateTopLevel(navController, Screen.ROUTE_NEARBY)
                                },
                                onOpenRadar = {
                                    navController.navigate(Screen.ROUTE_RADAR) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenFastShare = {
                                    navController.navigate(Screen.fastShareRoute()) {
                                        launchSingleTop = true
                                    }
                                },
                                onCreateGroupRoom = { name ->
                                    chatListViewModel.createGroupRoom(name) { convId ->
                                        navController.navigate(Screen.chatDetailRoute(convId))
                                    }
                                },
                                onOpenConversation = { peerId ->
                                    navController.navigate(Screen.chatDetailRoute(peerId))
                                },
                                onConnectOfflineFriend = { friend ->
                                    mainViewModel.connectToSavedDevice(friend)
                                    navController.navigate(Screen.chatDetailRoute(friend.id))
                                },
                                onToggleMuteConversation = { convId -> chatListViewModel.toggleMuteConversation(convId) },
                                onToggleArchiveConversation = { convId -> chatListViewModel.toggleArchiveConversation(convId) },
                                onDeleteConversation = { convId -> chatListViewModel.deleteConversation(convId) },
                                meshReachablePeers = meshReachablePeers,
                                liveLocationSession = liveLocationSession,
                                watchSession = watchSession,
                                onStopLiveLocation = { mainViewModel.stopLiveLocationSharing() },
                                onOpenLiveLocationMap = { peerId, messageId ->
                                    navController.navigate(Screen.locationMapRoute(peerId, messageId)) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenWatchTogether = { peerId ->
                                    navController.navigate(Screen.watchTogetherRoute(peerId)) {
                                        launchSingleTop = true
                                    }
                                },
                                onPostMyStatus = { text, colorArgb, uri ->
                                    chatListViewModel.postMyStatus(text, colorArgb, uri)
                                },
                                onDeleteStatus = { statusId -> chatListViewModel.deleteStatus(statusId) },
                                onOpenConnections = {
                                    navController.navigate(Screen.ROUTE_CONNECTIONS) {
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }

                        composable(Screen.ROUTE_ONLINE) {
                            OnlineModeContainer(
                                onSwitchToNearby = {
                                    navigateTopLevel(navController, Screen.ROUTE_HOME)
                                },
                            )
                        }

                        composable(Screen.ROUTE_NEARBY) {
                            val nearbyViewModel: NearbyViewModel = viewModel(factory = factory)
                            val isScanning by nearbyViewModel.isScanning.collectAsStateWithLifecycle()
                            val isAdvertising by nearbyViewModel.isAdvertising.collectAsStateWithLifecycle()
                            val discovered by nearbyViewModel.discoveredDevices.collectAsStateWithLifecycle()
                            val savedDevices by nearbyViewModel.savedDevices.collectAsStateWithLifecycle()
                            val scanMsg by nearbyViewModel.scanStatusMessage.collectAsStateWithLifecycle()
                            val nearbyConnState by nearbyViewModel.connectionState.collectAsStateWithLifecycle()
                            val nearbyPeer by nearbyViewModel.connectedPeer.collectAsStateWithLifecycle()
                            val nearbyPeers by nearbyViewModel.connectedPeers.collectAsStateWithLifecycle()
                            val outgoingTarget by nearbyViewModel.outgoingRequestTarget.collectAsStateWithLifecycle()
                            val outgoingTargetShortId by nearbyViewModel.outgoingRequestTargetShortId.collectAsStateWithLifecycle()
                            val nearbyErr by nearbyViewModel.errorMessage.collectAsStateWithLifecycle()
                            val localDisplayName by nearbyViewModel.localDisplayName.collectAsStateWithLifecycle()
                            val localQrPayload by nearbyViewModel.localQrPayload.collectAsStateWithLifecycle()
                            val qrStatusMsg by nearbyViewModel.qrStatusMessage.collectAsStateWithLifecycle()
                            val wifiDiscoveredPeers by nearbyViewModel.wifiDiscoveredPeers.collectAsStateWithLifecycle()
                            val localWifiIp by nearbyViewModel.localWifiIp.collectAsStateWithLifecycle()
                            val localHotspotInfo by nearbyViewModel.localHotspotInfo.collectAsStateWithLifecycle()
                            val wifiDirectState by nearbyViewModel.wifiDirectState.collectAsStateWithLifecycle()

                            NearbyScreen(
                                isScanning = isScanning,
                                isAdvertising = isAdvertising,
                                connectionState = nearbyConnState,
                                connectedPeer = nearbyPeer,
                                connectedPeers = nearbyPeers,
                                outgoingRequestTarget = outgoingTarget,
                                outgoingRequestTargetShortId = outgoingTargetShortId,
                                discoveredDevices = discovered,
                                savedDevices = savedDevices,
                                scanStatusMessage = scanMsg,
                                errorMessage = nearbyErr,
                                localDisplayName = localDisplayName,
                                localFingerprint = nearbyViewModel.localFingerprint,
                                localQrPayload = localQrPayload,
                                qrStatusMessage = qrStatusMsg,
                                onPairWithQr = { raw -> nearbyViewModel.pairWithScannedQr(raw) },
                                onDismissQrStatus = { nearbyViewModel.clearQrStatus() },
                                onStartScan = { nearbyViewModel.startScan() },
                                onStopScan = { nearbyViewModel.stopScan() },
                                onSendFriendRequest = { nearbyViewModel.sendFriendRequest(it) },
                                onCancelOutgoingRequest = { nearbyViewModel.cancelOutgoingRequest() },
                                onReconnectSaved = { nearbyViewModel.reconnectSaved(it) },
                                onDisconnect = { nearbyViewModel.disconnect() },
                                onDismissError = { mainViewModel.clearError() },
                                onOpenConnectedChat = { peerId ->
                                    navController.navigate(Screen.chatDetailRoute(peerId))
                                },
                                wifiDiscoveredPeers = wifiDiscoveredPeers,
                                localWifiIp = localWifiIp,
                                localHotspotInfo = localHotspotInfo,
                                hasHotspotPermissions = { nearbyViewModel.hasHotspotPermissions() },
                                requiredHotspotPermissions = { nearbyViewModel.requiredHotspotPermissions() },
                                onStartAppHotspot = { nearbyViewModel.startLocalOnlyHotspot() },
                                onStopAppHotspot = { nearbyViewModel.stopLocalOnlyHotspot() },
                                onDismissHotspotError = { nearbyViewModel.clearHotspotError() },
                                onSendWifiFriendRequest = { nearbyViewModel.sendWifiFriendRequest(it) },
                                wifiDirectState = wifiDirectState,
                                onStartWifiDirectScan = { nearbyViewModel.startWifiDirectDiscovery() },
                                onStopWifiDirectScan = { nearbyViewModel.stopWifiDirectDiscovery() },
                                onCreateWifiDirectGroup = { nearbyViewModel.createWifiDirectGroup() },
                                onConnectWifiDirectPeer = { addr -> nearbyViewModel.connectWifiDirectPeer(addr) },
                                onDisconnectWifiDirect = { nearbyViewModel.disconnectWifiDirect() },
                                onDismissWifiDirectError = { nearbyViewModel.clearWifiDirectError() },
                                onOpenRadar = {
                                    navController.navigate(Screen.ROUTE_RADAR) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenFastShare = {
                                    navController.navigate(Screen.fastShareRoute()) {
                                        launchSingleTop = true
                                    }
                                },
                                rescanTrigger = nearbyPermissionScanSeq,
                                onRefreshStatus = {
                                    mainViewModel.refreshPermissionsAndBluetooth()
                                    nearbyViewModel.refreshHardwareAndPermissions()
                                },
                                onOpenConnections = {
                                    navController.navigate(Screen.ROUTE_CONNECTIONS) {
                                        launchSingleTop = true
                                    }
                                },
                                onConnectManualIp = { ip -> nearbyViewModel.connectManualIp(ip) },
                            )
                        }

                        composable(Screen.ROUTE_RADAR) {
                            val radarViewModel: RadarViewModel = viewModel(factory = factory)
                            val radarUiState by radarViewModel.uiState.collectAsStateWithLifecycle()
                            val newDeviceSeq by radarViewModel.newDeviceEventSeq.collectAsStateWithLifecycle()

                            RadarScreen(
                                uiState = radarUiState,
                                newDeviceEventSeq = newDeviceSeq,
                                missingHotspotPermissions = { radarViewModel.missingHotspotPermissions() },
                                onStartRadar = { radarViewModel.startRadar() },
                                onStopRadar = { radarViewModel.stopRadar() },
                                onRefreshPermissions = { radarViewModel.refreshPermissions() },
                                onToggleBlipSound = { radarViewModel.toggleBlipSound() },
                                onStartHotspot = { radarViewModel.startHotspot() },
                                onOpenQrScanner = {
                                    navController.navigate(Screen.fastShareRoute(mode = "send")) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenChat = { dot ->
                                    radarViewModel.openChatForDot(dot) { peerId ->
                                        navController.navigate(Screen.chatDetailRoute(peerId))
                                    }
                                },
                                onShareFiles = { dot ->
                                    val targetId = dot.matchedDeviceId.orEmpty()
                                    navController.navigate(Screen.fastShareRoute(mode = "send", peerId = targetId)) {
                                        launchSingleTop = true
                                    }
                                },
                                onStartCall = { dot ->
                                    val connectedId = radarViewModel.connectForAction(dot)
                                    if (!connectedId.isNullOrBlank()) {
                                        requestVoiceCall(connectedId)
                                    }
                                },
                                onFindFriend = { dot ->
                                    val targetId = dot.matchedDeviceId
                                    if (!targetId.isNullOrBlank()) {
                                        navController.navigate(Screen.findFriendRoute(targetId)) {
                                            launchSingleTop = true
                                        }
                                    } else {
                                        radarViewModel.connectForAction(dot)
                                    }
                                },
                                onDismissBanner = { radarViewModel.clearStatusBanner() },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = Screen.ROUTE_FIND_FRIEND,
                            arguments = listOf(navArgument("peerId") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val peerIdArg = backStackEntry.arguments?.getString("peerId")
                            val findViewModel: FindFriendViewModel = viewModel(factory = factory)
                            val activeFindSession by findViewModel.session.collectAsStateWithLifecycle()
                            val trustedFriends by findViewModel.trustedFriends.collectAsStateWithLifecycle()

                            FindFriendScreen(
                                initialPeerId = peerIdArg,
                                session = activeFindSession,
                                trustedFriends = trustedFriends,
                                onStartFind = { targetId -> findViewModel.startFind(targetId) },
                                onToggleRingMyPhone = { findViewModel.toggleRingMyPhone() },
                                onStopFind = { findViewModel.stopFind() },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = Screen.ROUTE_WATCH_TOGETHER,
                            arguments = listOf(navArgument("peerId") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val peerIdArg = backStackEntry.arguments?.getString("peerId").orEmpty()
                            val watchViewModel: com.example.ui.viewmodel.WatchTogetherViewModel = viewModel(factory = factory)
                            val session by watchViewModel.session.collectAsStateWithLifecycle()

                            LaunchedEffect(peerIdArg) {
                                watchViewModel.openForPeer(peerIdArg)
                            }

                            com.example.ui.screens.WatchTogetherScreen(
                                peerDeviceId = peerIdArg,
                                session = session,
                                playbackCommands = watchViewModel.playbackCommands,
                                hasHotspotPermissions = { watchViewModel.hasHotspotPermissions() },
                                requiredHotspotPermissions = { watchViewModel.requiredHotspotPermissions() },
                                onStartHotspotBoost = { watchViewModel.startHotspotBoost() },
                                onRefreshWifi = { watchViewModel.refreshWifiStatus(peerIdArg) },
                                onPickVideoUri = { uri -> watchViewModel.startHostingVideo(peerIdArg, uri) },
                                onPlaybackStateChange = { playing, posMs ->
                                    watchViewModel.sendPlaybackState(playing, posMs)
                                },
                                onEvaluateDrift = { curPos, dur ->
                                    watchViewModel.evaluateDrift(curPos, dur)
                                },
                                onSendReaction = { emoji -> watchViewModel.sendReaction(emoji) },
                                onEndSession = { watchViewModel.endSession() },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = Screen.ROUTE_LOCATION_MAP,
                            arguments = listOf(
                                navArgument("peerId") { type = NavType.StringType; defaultValue = "" },
                                navArgument("messageId") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { backStackEntry ->
                            val peerIdArg = backStackEntry.arguments?.getString("peerId").orEmpty()
                            val msgIdArg = backStackEntry.arguments?.getString("messageId")?.takeIf { it.isNotBlank() }
                            val locVm: com.example.ui.viewmodel.LocationViewModel = viewModel(factory = factory)

                            LaunchedEffect(peerIdArg, msgIdArg) {
                                locVm.open(peerIdArg, msgIdArg)
                            }

                            val peerName by locVm.peerName.collectAsStateWithLifecycle()
                            val viewedPinPair by locVm.viewedPinMessage.collectAsStateWithLifecycle()
                            val currentGps by locVm.currentGps.collectAsStateWithLifecycle()
                            val compassAzimuth by locVm.compassAzimuthDeg.collectAsStateWithLifecycle()
                            val hasCompass by locVm.hasCompassSensor.collectAsStateWithLifecycle()
                            val isGpsEnabled by locVm.isGpsEnabled.collectAsStateWithLifecycle()
                            val liveSession by locVm.liveSession.collectAsStateWithLifecycle()

                            com.example.ui.screens.LocationMapScreen(
                                peerId = peerIdArg,
                                peerName = peerName,
                                viewedPinPair = viewedPinPair,
                                currentGps = currentGps,
                                compassAzimuthDeg = compassAzimuth,
                                hasCompassSensor = hasCompass,
                                isGpsEnabled = isGpsEnabled,
                                liveSession = liveSession,
                                hasLocationPermission = { locVm.hasLocationPermission() },
                                requiredLocationPermissions = { locVm.requiredLocationPermissions() },
                                isNetworkConnected = { locVm.isNetworkConnected() },
                                isLocationProviderEnabled = { locVm.isLocationProviderEnabled() },
                                cachedTileBytesProvider = { locVm.getCachedTileBytes() },
                                onStartGps = { locVm.startGpsIfPermitted() },
                                onStopGps = { locVm.stopGpsTracking() },
                                onStartCompass = { locVm.startCompass() },
                                onStopCompass = { locVm.stopCompass() },
                                onSendLocationPin = { lat, lng, label, isLive ->
                                    locVm.sendLocationPin(lat, lng, label, isLive) {
                                        navController.popBackStack()
                                    }
                                },
                                onStopLiveLocation = { locVm.stopLiveLocation() },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = Screen.ROUTE_FAST_SHARE,
                            arguments = listOf(
                                navArgument("mode") { type = NavType.StringType; defaultValue = "hub" },
                                navArgument("peerId") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { backStackEntry ->
                            val modeArg = backStackEntry.arguments?.getString("mode")
                            val peerIdArg = backStackEntry.arguments?.getString("peerId")
                            val fastShareVm: com.example.ui.viewmodel.FastShareViewModel = viewModel(factory = factory)

                            LaunchedEffect(modeArg, peerIdArg) {
                                fastShareVm.initEntry(modeArg, peerIdArg)
                            }

                            val hubState by fastShareVm.hubState.collectAsStateWithLifecycle()
                            val nearbyTargets by fastShareVm.nearbyTargets.collectAsStateWithLifecycle()
                            val historyItems by fastShareVm.historyItems.collectAsStateWithLifecycle()
                            val fsScanning by fastShareVm.isScanning.collectAsStateWithLifecycle()
                            val fsDisplayName by fastShareVm.localDisplayName.collectAsStateWithLifecycle()
                            val fsQrPayload by fastShareVm.localQrPayload.collectAsStateWithLifecycle()
                            val fsWifiIp by fastShareVm.localWifiIp.collectAsStateWithLifecycle()
                            val fsHotspot by fastShareVm.localHotspotInfo.collectAsStateWithLifecycle()
                            val fsP2p by fastShareVm.wifiDirectState.collectAsStateWithLifecycle()
                            val fsFeedback by fastShareVm.feedbackMessage.collectAsStateWithLifecycle()
                            val fsWifiEnabled by fastShareVm.isWifiEnabled.collectAsStateWithLifecycle()
                            val fsIncomingReq by fastShareVm.incomingTransferRequest.collectAsStateWithLifecycle()

                            com.example.ui.screens.FastShareScreen(
                                hubState = hubState,
                                nearbyTargets = nearbyTargets,
                                historyItems = historyItems,
                                isScanning = fsScanning,
                                localDisplayName = fsDisplayName,
                                localFingerprint = fastShareVm.localFingerprint,
                                localQrPayload = fsQrPayload,
                                localWifiIp = fsWifiIp,
                                localHotspotInfo = fsHotspot,
                                wifiDirectState = fsP2p,
                                feedbackMessage = fsFeedback,
                                hasHotspotPermissions = { fastShareVm.hasHotspotPermissions() },
                                requiredHotspotPermissions = { fastShareVm.requiredHotspotPermissions() },
                                onStartScan = { fastShareVm.startScanNearby() },
                                onStopScan = { fastShareVm.stopScanNearby() },
                                onOpenStep = { fastShareVm.openStep(it) },
                                onPairWithQr = { fastShareVm.pairWithQr(it) },
                                onStartAppHotspot = { fastShareVm.startAppHotspot() },
                                onStopAppHotspot = { fastShareVm.stopAppHotspot() },
                                onCreateWifiDirectGroup = { fastShareVm.createWifiDirectGroup() },
                                onConnectPeer = { fastShareVm.connectToPeer(it) },
                                onRetryConnect = { fastShareVm.retryConnect() },
                                onCancelConnecting = { fastShareVm.cancelConnecting() },
                                onAddPickedUris = { fastShareVm.addPickedUris(it) },
                                onAddNearTalkApk = { fastShareVm.addNearTalkApk() },
                                onRemoveSelectedFile = { fastShareVm.removeSelectedFile(it) },
                                onClearSelectedFiles = { fastShareVm.clearSelectedFiles() },
                                onStartSending = { fastShareVm.startSending() },
                                onPauseItem = { fastShareVm.pauseItem(it) },
                                onResumeItem = { fastShareVm.resumeItem(it) },
                                onCancelItem = { fastShareVm.cancelItem(it) },
                                onPauseAll = { fastShareVm.pauseAll() },
                                onResumeAll = { fastShareVm.resumeAll() },
                                onCancelAll = { fastShareVm.cancelAll() },
                                onRetryFailed = { fastShareVm.retryFailed() },
                                onOpenFile = { path, mime -> fastShareVm.openFile(path, mime) },
                                onSaveToDownloads = { path, name, mime -> fastShareVm.saveToDownloads(path, name, mime) },
                                onDeleteHistoryItem = { fastShareVm.deleteHistoryItem(it) },
                                onClearHistory = { fastShareVm.clearAllHistory() },
                                onDismissFeedback = { fastShareVm.clearFeedback() },
                                onBack = { navController.popBackStack() },
                                isWifiEnabled = fsWifiEnabled,
                                incomingTransferRequest = fsIncomingReq,
                                onRespondIncomingTransfer = { id, accept -> fastShareVm.respondToIncomingTransfer(id, accept) },
                                onRetryWifiCheck = { fastShareVm.refreshWifiState() },
                            )
                        }

                        composable(Screen.ROUTE_CALLS) {
                            val callsViewModel: CallHistoryViewModel = viewModel(factory = factory)
                            val calls by callsViewModel.calls.collectAsStateWithLifecycle()
                            val filter by callsViewModel.filter.collectAsStateWithLifecycle()
                            val callsConnectedPeers by callsViewModel.connectedPeers.collectAsStateWithLifecycle()

                            CallHistoryScreen(
                                calls = calls,
                                selectedFilter = filter,
                                connectedPeer = connectedPeer,
                                connectedPeers = callsConnectedPeers,
                                connectionState = connectionState,
                                onSelectFilter = { callsViewModel.setFilter(it) },
                                onDeleteCall = { callsViewModel.deleteCall(it) },
                                onClearAll = { callsViewModel.clearAll() },
                                onStartVoiceCall = { targetPeerId -> requestVoiceCall(targetPeerId) },
                                onOpenNearby = { navigateTopLevel(navController, Screen.ROUTE_NEARBY) },
                            )
                        }

                        composable(Screen.ROUTE_SETTINGS) {
                            val settingsViewModel: SettingsViewModel = viewModel(factory = factory)
                            val settingsProfile by settingsViewModel.userProfile.collectAsStateWithLifecycle()
                            val trusted by settingsViewModel.trustedDevices.collectAsStateWithLifecycle()
                            val blocked by settingsViewModel.blockedDevices.collectAsStateWithLifecycle()
                            val localQrPayload by settingsViewModel.localQrPayload.collectAsStateWithLifecycle()
                            val qrStatusMsg by settingsViewModel.qrStatusMessage.collectAsStateWithLifecycle()
                            val backupStatusMsg by settingsViewModel.backupStatusMessage.collectAsStateWithLifecycle()
                            val pendingBackupRestore by settingsViewModel.pendingBackupRestore.collectAsStateWithLifecycle()
                            val syncState by settingsViewModel.syncState.collectAsStateWithLifecycle()
                            val localWifiIp by settingsViewModel.localWifiIp.collectAsStateWithLifecycle()
                            val localHotspotInfo by settingsViewModel.localHotspotInfo.collectAsStateWithLifecycle()

                            SettingsScreen(
                                userProfile = settingsProfile,
                                localFingerprint = settingsViewModel.localFingerprint,
                                localQrPayload = localQrPayload,
                                qrStatusMessage = qrStatusMsg,
                                trustedDevices = trusted,
                                blockedDevices = blocked,
                                backupStatusMessage = backupStatusMsg,
                                pendingBackupRestore = pendingBackupRestore,
                                syncState = syncState,
                                localWifiIp = localWifiIp,
                                localHotspotInfo = localHotspotInfo,
                                onDismissBackupStatus = { settingsViewModel.clearBackupStatus() },
                                onEditProfile = { navController.navigate(Screen.ROUTE_PROFILE_EDIT) },
                                onToggleAutoAcceptTrusted = { settingsViewModel.setAutoAcceptTrusted(it) },
                                onToggleAutoReconnectBoost = { settingsViewModel.setAutoReconnectBoost(it) },
                                onToggleNotifications = { settingsViewModel.setNotificationsEnabled(it) },
                                onToggleReadReceipts = { settingsViewModel.setReadReceiptsEnabled(it) },
                                onToggleProximityAlert = { settingsViewModel.setProximityAlertEnabled(it) },
                                onToggleAutoAcceptFindRequests = { settingsViewModel.setAutoAcceptFindRequests(it) },
                                onSelectThemeMode = { settingsViewModel.setThemeMode(it) },
                                onSelectChatWallpaper = { settingsViewModel.setChatWallpaper(it) },
                                onSelectAppLanguage = { settingsViewModel.setAppLanguage(it) },
                                onEnableAppLockPin = { pin -> settingsViewModel.enableAppLockPin(pin) },
                                onDisableAppLockPin = { settingsViewModel.disableAppLockPin() },
                                onToggleUseDeviceBiometric = { settingsViewModel.setUseDeviceBiometric(it) },
                                onExportEncryptedBackup = { uri, pw -> settingsViewModel.exportEncryptedBackup(uri, pw) },
                                onInspectRestoreBackup = { uri, pw -> settingsViewModel.inspectRestoreBackup(uri, pw) },
                                onConfirmPendingRestore = { settingsViewModel.confirmPendingRestore() },
                                onDismissBackupPreview = { settingsViewModel.dismissBackupPreview() },
                                onImportEncryptedBackup = { uri, pw -> settingsViewModel.importEncryptedBackup(uri, pw) },
                                onStartSyncHostSession = { settingsViewModel.startSyncHostSession() },
                                onRefreshSyncHostQr = { settingsViewModel.refreshSyncHostQr() },
                                onStartHotspotForSync = { settingsViewModel.startHotspotForSync() },
                                onConnectAndSync = { ip, port, pin, applyPrefs ->
                                    settingsViewModel.connectAndSync(ip, port, pin, applyPrefs)
                                },
                                onStopSyncSession = { settingsViewModel.stopSyncSession() },
                                onSetCustomRingtone = { uri, title -> settingsViewModel.setCustomRingtone(uri, title) },
                                onPairWithQr = { raw -> settingsViewModel.pairWithScannedQr(raw) },
                                onDismissQrStatus = { settingsViewModel.clearQrStatus() },
                                onRemoveTrust = { settingsViewModel.removeTrust(it) },
                                onUnblockDevice = { settingsViewModel.unblockDevice(it) },
                                onOpenConnections = {
                                    navController.navigate(Screen.ROUTE_CONNECTIONS) {
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }

                        composable(Screen.ROUTE_CONNECTIONS) {
                            val settingsViewModel: SettingsViewModel = viewModel(factory = factory)
                            val connProfile by settingsViewModel.userProfile.collectAsStateWithLifecycle()
                            val connWifiIp by settingsViewModel.localWifiIp.collectAsStateWithLifecycle()
                            val connHotspot by settingsViewModel.localHotspotInfo.collectAsStateWithLifecycle()
                            val connP2p by settingsViewModel.wifiDirectState.collectAsStateWithLifecycle()
                            val connPeers by settingsViewModel.connectedPeers.collectAsStateWithLifecycle()

                            ConnectionsScreen(
                                userProfile = connProfile,
                                localWifiIp = connWifiIp,
                                localHotspotInfo = connHotspot,
                                wifiDirectState = connP2p,
                                connectedPeers = connPeers,
                                hasHotspotPermissions = { settingsViewModel.hasHotspotPermissions() },
                                requiredHotspotPermissions = { settingsViewModel.requiredHotspotPermissions() },
                                onToggleHotspotDirect = { settingsViewModel.setAllowHotspotDirectConnection(it) },
                                onToggleSameWifi = { settingsViewModel.setAllowWifiLanConnection(it) },
                                onStartAppHotspot = { settingsViewModel.startAppHotspot() },
                                onStopAppHotspot = { settingsViewModel.stopAppHotspot() },
                                onCreateWifiDirectGroup = { settingsViewModel.createWifiDirectGroup() },
                                onDisconnectWifiDirect = { settingsViewModel.disconnectWifiDirect() },
                                onRefreshHardware = { settingsViewModel.refreshConnectionHardware() },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = Screen.ROUTE_CHAT_DETAIL,
                            arguments = listOf(navArgument("peerId") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val peerId = backStackEntry.arguments?.getString("peerId").orEmpty()
                            val chatViewModel: ChatViewModel = viewModel(factory = factory)

                            LaunchedEffect(peerId) {
                                chatViewModel.openChat(peerId)
                            }
                            DisposableEffect(peerId) {
                                onDispose { chatViewModel.closeChat() }
                            }

                            val messages by chatViewModel.messages.collectAsStateWithLifecycle()
                            val peerDevice by chatViewModel.peerDevice.collectAsStateWithLifecycle()
                            val groupRoom by chatViewModel.groupRoom.collectAsStateWithLifecycle()
                            val draft by chatViewModel.draftMessage.collectAsStateWithLifecycle()
                            val replyingTo by chatViewModel.replyingTo.collectAsStateWithLifecycle()
                            val chatWallpaper by chatViewModel.chatWallpaper.collectAsStateWithLifecycle()
                            val chatFeedback by chatViewModel.chatFeedback.collectAsStateWithLifecycle()
                            val isRecordingVoice by chatViewModel.isRecordingVoice.collectAsStateWithLifecycle()
                            val recordingDurationMs by chatViewModel.recordingDurationMs.collectAsStateWithLifecycle()
                            val recordingAmplitude by chatViewModel.recordingAmplitude.collectAsStateWithLifecycle()
                            val playingMessageId by chatViewModel.playingMessageId.collectAsStateWithLifecycle()
                            val playbackProgressFraction by chatViewModel.playbackProgressFraction.collectAsStateWithLifecycle()
                            val chatConnectedPeers by chatViewModel.connectedPeers.collectAsStateWithLifecycle()
                            val searchQuery by chatViewModel.searchQuery.collectAsStateWithLifecycle()
                            val disappearSeconds by chatViewModel.disappearSeconds.collectAsStateWithLifecycle()
                            val transferProgress by chatViewModel.transferProgress.collectAsStateWithLifecycle()
                            val transferStats by chatViewModel.transferStats.collectAsStateWithLifecycle()
                            val localHotspotInfo by chatViewModel.localHotspotInfo.collectAsStateWithLifecycle()
                            val localWifiIp by chatViewModel.localWifiIp.collectAsStateWithLifecycle()
                            val isWifiTurboReady = remember(chatConnectedPeers, localWifiIp, localHotspotInfo, peerId) {
                                chatViewModel.isWifiTurboReady()
                            }
                            val isWalkieTransmitting by chatViewModel.isWalkieTransmitting.collectAsStateWithLifecycle()
                            val walkieMicLevel by chatViewModel.walkieMicLevel.collectAsStateWithLifecycle()
                            val activeWalkieSpeaker by chatViewModel.activeWalkieSpeaker.collectAsStateWithLifecycle()
                            val largeFileRedirectName by chatViewModel.largeFileRedirectName.collectAsStateWithLifecycle()
                            val forwardTargets by chatViewModel.forwardTargets.collectAsStateWithLifecycle()
                            val meshHopCount by chatViewModel.meshHopCount.collectAsStateWithLifecycle()
                            val localDeviceId by chatViewModel.localDeviceId.collectAsStateWithLifecycle()
                            val voicePlaybackSpeed by chatViewModel.voicePlaybackSpeed.collectAsStateWithLifecycle()
                            val transcriptsByMessageId by chatViewModel.transcriptsByMessageId.collectAsStateWithLifecycle()
                            val transcribingMessageIds by chatViewModel.transcribingMessageIds.collectAsStateWithLifecycle()
                            val showSpeechPackSettingsPrompt by chatViewModel.showSpeechPackSettingsPrompt.collectAsStateWithLifecycle()
                            val pendingVoiceDraft by chatViewModel.pendingVoiceDraft.collectAsStateWithLifecycle()
                            val isVoicePreviewPlaying by chatViewModel.isVoicePreviewPlaying.collectAsStateWithLifecycle()
                            val liveLocationSession by chatViewModel.liveLocationSession.collectAsStateWithLifecycle()
                            val isPeerWifiNearby by chatViewModel.isPeerWifiNearby.collectAsStateWithLifecycle()
                            val isPeerConnecting by chatViewModel.isPeerConnecting.collectAsStateWithLifecycle()

                            ChatScreen(
                                peerDeviceId = peerId,
                                peerDevice = peerDevice,
                                groupRoom = groupRoom,
                                connectedPeer = connectedPeer,
                                connectedPeers = chatConnectedPeers,
                                connectionState = connectionState,
                                isPeerWifiNearby = isPeerWifiNearby,
                                isPeerConnecting = isPeerConnecting,
                                messages = messages,
                                forwardTargets = forwardTargets,
                                draftText = draft,
                                replyingTo = replyingTo,
                                chatWallpaper = chatWallpaper,
                                chatFeedback = chatFeedback,
                                isRecordingVoice = isRecordingVoice,
                                recordingDurationMs = recordingDurationMs,
                                recordingAmplitude = recordingAmplitude,
                                playingMessageId = playingMessageId,
                                playbackProgressFraction = playbackProgressFraction,
                                searchQuery = searchQuery,
                                disappearSeconds = disappearSeconds,
                                transferProgress = transferProgress,
                                transferStats = transferStats,
                                localHotspotInfo = localHotspotInfo,
                                isWifiTurboReady = isWifiTurboReady,
                                hasHotspotPermissions = { chatViewModel.hasHotspotPermissions() },
                                requiredHotspotPermissions = { chatViewModel.requiredHotspotPermissions() },
                                isWalkieTransmitting = isWalkieTransmitting,
                                walkieMicLevel = walkieMicLevel,
                                activeWalkieSpeaker = activeWalkieSpeaker,
                                meshHopCount = meshHopCount,
                                localDeviceId = localDeviceId,
                                voicePlaybackSpeed = voicePlaybackSpeed,
                                onCycleVoicePlaybackSpeed = { chatViewModel.cycleVoicePlaybackSpeed() },
                                onSearchQueryChange = { chatViewModel.updateSearchQuery(it) },
                                onSetDisappearTimer = { chatViewModel.setDisappearTimer(it) },
                                onDraftChange = { chatViewModel.updateDraft(it) },
                                onSendMessage = { chatViewModel.sendMessage() },
                                onSendImage = { uri, caption, isHd, isViewOnce ->
                                    chatViewModel.sendImageMessage(uri, caption, isHd, isViewOnce)
                                },
                                onConsumeViewOnce = { msgId -> chatViewModel.consumeViewOnceMessage(msgId) },
                                onSendVideo = { uri, caption ->
                                    chatViewModel.sendVideoMessage(uri, caption)
                                },
                                onSendFile = { uri -> chatViewModel.sendFileMessage(uri) },
                                largeFileRedirectName = largeFileRedirectName,
                                onDismissLargeFileRedirect = { chatViewModel.dismissLargeFileRedirect() },
                                onOpenFastShare = {
                                    val fsPeer = if (peerId.startsWith(com.example.util.Constants.GROUP_CONVERSATION_PREFIX)) "" else peerId
                                    navController.navigate(
                                        Screen.fastShareRoute(
                                            mode = if (fsPeer.isBlank()) "send" else "hub",
                                            peerId = fsPeer,
                                        ),
                                    ) {
                                        launchSingleTop = true
                                    }
                                },
                                onPauseTransfer = { msgId -> chatViewModel.pauseTransfer(msgId) },
                                onResumeTransfer = { msgId -> chatViewModel.resumeTransfer(msgId) },
                                onCancelTransfer = { msgId -> chatViewModel.cancelTransfer(msgId) },
                                onStartHotspotBoost = { chatViewModel.startHotspotBoost() },
                                onStopHotspotBoost = { chatViewModel.stopHotspotBoost() },
                                onDownloadImage = { msg, fallback ->
                                    val path = msg.mediaPath
                                    if (!path.isNullOrBlank()) {
                                        chatViewModel.downloadImageToGallery(msg.id, path, fallback)
                                    }
                                },
                                onDownloadFile = { msg, fallback ->
                                    chatViewModel.downloadFileToDownloads(msg, fallback)
                                },
                                onExportMediaToUri = { src, destUri, isImg, label ->
                                    chatViewModel.exportMediaToUri(src, destUri, isImg, label)
                                },
                                onStartVoiceRecording = { chatViewModel.startVoiceRecording() },
                                onStopAndSendVoiceNote = { chatViewModel.stopAndSendVoiceNote() },
                                onCancelVoiceRecording = { chatViewModel.cancelVoiceRecording() },
                                onToggleVoicePlayback = { msgId, path -> chatViewModel.toggleVoicePlayback(msgId, path) },
                                onStartWalkieTalkie = { chatViewModel.startWalkieTalkie() },
                                onStopWalkieTalkie = { chatViewModel.stopWalkieTalkie() },
                                onSetReplyingTo = { chatViewModel.setReplyingTo(it) },
                                onToggleReaction = { msgId, emoji -> chatViewModel.toggleReaction(msgId, emoji) },
                                onEditMessage = { msgId, newText -> chatViewModel.editMessage(msgId, newText) },
                                onTogglePinMessage = { msgId -> chatViewModel.togglePinMessage(msgId) },
                                onForwardMessage = { msg, targetId, targetName ->
                                    chatViewModel.forwardMessage(msg, targetId, targetName)
                                },
                                onSendPoll = { q, opts -> chatViewModel.sendPoll(q, opts) },
                                onVotePoll = { msgId, idx -> chatViewModel.voteOnPoll(msgId, idx) },
                                onDeleteMessage = { msgId -> chatViewModel.deleteMessage(msgId) },
                                onClearFeedback = { chatViewModel.clearFeedback() },
                                onRetryPending = { chatViewModel.retryPending() },
                                onReconnect = { chatViewModel.reconnectToPeer() },
                                onStartVoiceCall = { requestVoiceCall(peerId) },
                                onStartVideoCall = { requestVideoCall(peerId) },
                                onToggleTrust = { chatViewModel.toggleTrust() },
                                onBlockPeer = {
                                    chatViewModel.blockPeer { navController.popBackStack() }
                                },
                                onBack = { navController.popBackStack() },
                                transcriptsByMessageId = transcriptsByMessageId,
                                transcribingMessageIds = transcribingMessageIds,
                                showSpeechPackSettingsPrompt = showSpeechPackSettingsPrompt,
                                onTranscribeVoiceNote = { msg -> chatViewModel.transcribeVoiceNote(msg) },
                                onDismissSpeechPackSettingsPrompt = { chatViewModel.dismissSpeechPackSettingsPrompt() },
                                pendingVoiceDraft = pendingVoiceDraft,
                                isVoicePreviewPlaying = isVoicePreviewPlaying,
                                onToggleVoiceDraftPreview = { chatViewModel.toggleVoiceDraftPreview() },
                                onDiscardVoiceDraft = { chatViewModel.discardVoiceDraft() },
                                onSendVoiceDraft = { chatViewModel.sendVoiceDraft() },
                                onOpenWatchTogether = {
                                    navController.navigate(Screen.watchTogetherRoute(peerId)) {
                                        launchSingleTop = true
                                    }
                                },
                                liveLocationSession = liveLocationSession,
                                onOpenLocationPicker = {
                                    navController.navigate(Screen.locationMapRoute(peerId)) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenLocationPin = { msgId ->
                                    navController.navigate(Screen.locationMapRoute(peerId, msgId)) {
                                        launchSingleTop = true
                                    }
                                },
                                onStopLiveLocation = { chatViewModel.stopLiveLocation() },
                            )
                        }
                    }
                }
            }
        }

        // Local App Lock Overlay (blocks chats/settings until PIN/Biometrics unlock, while allowing calls to ring directly on top)
        if (isAppLocked) {
            LockScreen(
                useDeviceBiometric = userProfile.useDeviceBiometric,
                onVerifyPin = { pin -> mainViewModel.verifyAppPin(pin) },
                onUnlocked = onAppUnlocked,
            )
        }

        // Screen 6: Incoming Friend Request Full-Screen Approval Overlay
        incomingRequest?.let { request ->
            ConnectionRequestScreen(
                request = request,
                onAccept = { mainViewModel.respondToConnectionRequest(true) },
                onReject = { mainViewModel.respondToConnectionRequest(false) },
            )
        }

        // Incoming Find My Friend Consent Dialog
        incomingFindRequest?.let { findReq ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { mainViewModel.respondToFindRequest(false) },
                title = { Text(strings.findIncomingTitle, fontWeight = FontWeight.Bold) },
                text = { Text("${findReq.displayName} ${strings.findIncomingDesc}") },
                confirmButton = {
                    Button(
                        onClick = {
                            mainViewModel.respondToFindRequest(true)
                            navController.navigate(Screen.findFriendRoute(findReq.peerId)) {
                                launchSingleTop = true
                            }
                        },
                        modifier = Modifier.testTag("find_consent_accept"),
                    ) {
                        Text(strings.findAcceptButton)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { mainViewModel.respondToFindRequest(false) },
                        modifier = Modifier.testTag("find_consent_decline"),
                    ) {
                        Text(strings.findDeclineButton)
                    }
                },
            )
        }

        // If auto-accepted while on another screen, surface a crisp top banner to jump to Target Find screen
        if (findSession.role == com.example.radar.FindRole.TARGET &&
            findSession.status == com.example.radar.FindSessionStatus.ACTIVE &&
            currentRoute != Screen.ROUTE_FIND_FRIEND
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .testTag("find_target_active_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${strings.findSharingWith} ${findSession.peerName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            navController.navigate(Screen.findFriendRoute(findSession.peerId)) {
                                launchSingleTop = true
                            }
                        },
                    ) {
                        Text(strings.findRingMyPhone)
                    }
                }
            }
        }

        // Guest Watch Together Banner when peer streams a synchronized video over Fast Share Wi-Fi
        if (!watchSession.isHost &&
            watchSession.status == com.example.watch.WatchSessionStatus.READY_TO_PLAY &&
            watchSession.peerDeviceId.isNotBlank() &&
            currentRoute != Screen.ROUTE_WATCH_TOGETHER
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .testTag("watch_guest_ready_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${watchSession.peerName} ${strings.watchGuestJoinedPrompt}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            navController.navigate(Screen.watchTogetherRoute(watchSession.peerDeviceId)) {
                                launchSingleTop = true
                            }
                        },
                    ) {
                        Text(strings.watchTogetherTitle)
                    }
                }
            }
        }

        // Screen 9 & 10: Incoming Call & Active Call Full-Screen Overlays (always top-most even when locked)
        when (callInfo.callState) {
            CallState.INCOMING -> {
                IncomingCallScreen(
                    callInfo = callInfo,
                    onAccept = { requestAcceptCall() },
                    onReject = { mainViewModel.rejectCall() },
                )
            }
            CallState.OUTGOING,
            CallState.CONNECTING,
            CallState.ACTIVE,
            CallState.MUTED,
            CallState.ENDING,
            CallState.ENDED,
            CallState.FAILED -> {
                val showFloatingMiniCall = isCallMinimizedInApp && !isInSystemPip &&
                    callInfo.callState != CallState.ENDED && callInfo.callState != CallState.FAILED
                if (showFloatingMiniCall) {
                    var miniOffsetX by remember { mutableFloatStateOf(24f) }
                    var miniOffsetY by remember { mutableFloatStateOf(160f) }
                    val isMiniVideo = callInfo.isVideoCall
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.72f)),
                        shadowElevation = 12.dp,
                        color = BrandTealDark,
                        modifier = Modifier
                            .offset { IntOffset(miniOffsetX.roundToInt(), miniOffsetY.roundToInt()) }
                            .size(width = if (isMiniVideo) 138.dp else 212.dp, height = if (isMiniVideo) 182.dp else 72.dp)
                            .pointerInput(isMiniVideo) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    miniOffsetX = (miniOffsetX + dragAmount.x).coerceAtLeast(8f)
                                    miniOffsetY = (miniOffsetY + dragAmount.y).coerceAtLeast(32f)
                                }
                            }
                            .clickable { isCallMinimizedInApp = false }
                            .testTag("inapp_minimized_call_bubble"),
                    ) {
                        if (isMiniVideo) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                val activeRemoteFrame = remoteVideoFrame
                                if (activeRemoteFrame != null) {
                                    Image(
                                        bitmap = activeRemoteFrame.asImageBitmap(),
                                        contentDescription = strings.tapToExpandCall,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Brush.verticalGradient(listOf(BrandTeal, BrandTealDark))),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        AvatarBadge(
                                            name = callInfo.remoteDisplayName.ifBlank { "NEAR TALK" },
                                            imagePath = null,
                                            size = 56.dp,
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .fillMaxWidth()
                                        .padding(6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = Color.Black.copy(alpha = 0.6f),
                                    ) {
                                        Text(
                                            text = DateTimeUtils.formatCallDuration(callInfo.durationSeconds),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                    Surface(
                                        onClick = { isCallMinimizedInApp = false },
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.6f),
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.OpenInFull,
                                                contentDescription = strings.tapToExpandCall,
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.5f))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    Surface(
                                        onClick = { mainViewModel.toggleMute() },
                                        shape = CircleShape,
                                        color = if (callInfo.isMuted) Color.White else Color.White.copy(alpha = 0.25f),
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (callInfo.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                                contentDescription = null,
                                                tint = if (callInfo.isMuted) BrandTealDark else Color.White,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = { mainViewModel.endCall() },
                                        shape = CircleShape,
                                        color = CrimsonError,
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.CallEnd,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AvatarBadge(
                                    name = callInfo.remoteDisplayName.ifBlank { "NEAR TALK" },
                                    imagePath = null,
                                    size = 38.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = callInfo.remoteDisplayName.ifBlank { "Call" },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = DateTimeUtils.formatCallDuration(callInfo.durationSeconds),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = Color.White.copy(alpha = 0.85f),
                                    )
                                }
                                Surface(
                                    onClick = { mainViewModel.endCall() },
                                    shape = CircleShape,
                                    color = CrimsonError,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.CallEnd,
                                            contentDescription = "End call",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    ActiveCallScreen(
                        callInfo = callInfo,
                        micLevel = micLevel,
                        remoteVideoFrame = remoteVideoFrame,
                        localFilteredFrame = localFilteredFrame,
                        activeVideoFilter = activeVideoFilter,
                        isSystemPipMode = isInSystemPip,
                        onSelectVideoFilter = { mode -> mainViewModel.setVideoFilter(mode) },
                        onMinimizeInApp = { isCallMinimizedInApp = true },
                        onEnterSystemPip = {
                            if (!onEnterSystemPip()) {
                                isCallMinimizedInApp = true
                            }
                        },
                        onToggleMute = { mainViewModel.toggleMute() },
                        onToggleSpeaker = { mainViewModel.toggleSpeaker() },
                        onToggleCamera = { mainViewModel.toggleCamera() },
                        onFlipCamera = { mainViewModel.flipCamera() },
                        onAnalyzeFrame = { proxy -> mainViewModel.analyzeCameraFrame(proxy) },
                        onEndCall = { mainViewModel.endCall() },
                        onDismissEnded = { mainViewModel.resetEndedCall() },
                    )
                }
            }
            CallState.IDLE -> Unit
        }

        // Global Incoming File Transfer Request Dialog (when user is outside FastShareScreen)
        if (currentRoute?.startsWith("fast_share") != true) {
            incomingFastShareRequest?.let { req ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { mainViewModel.respondToIncomingFastShare(req.transferId, false) },
                    title = { Text(strings.shareIncomingRequestTitle, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${strings.shareIncomingFromPrefix}: ${req.senderName}")
                            Text(req.fileName, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = com.example.util.ChatFileUtils.formatFileSize(req.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { mainViewModel.respondToIncomingFastShare(req.transferId, true) },
                            modifier = Modifier.testTag("global_fast_share_accept_btn"),
                        ) {
                            Text(strings.shareAcceptButton)
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { mainViewModel.respondToIncomingFastShare(req.transferId, false) },
                            modifier = Modifier.testTag("global_fast_share_reject_btn"),
                        ) {
                            Text(strings.shareRejectButton, color = CrimsonError)
                        }
                    },
                )
            }
        }

        // Root Back-Press Exit Confirmation Dialog
        if (showExitConfirmDialog) {
            val hasOngoingSession =
                (callInfo.callState != CallState.IDLE &&
                    callInfo.callState != CallState.ENDED &&
                    callInfo.callState != CallState.FAILED) ||
                    mainViewModel.hasActiveFastShareTransfer()
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showExitConfirmDialog = false },
                title = { Text(strings.exitConfirmTitle, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        if (hasOngoingSession) strings.exitConfirmActiveOpBody else strings.exitConfirmBody,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showExitConfirmDialog = false
                            activity?.finish()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                        modifier = Modifier.testTag("exit_confirm_button"),
                    ) {
                        Text(strings.exitConfirmButton, color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showExitConfirmDialog = false },
                        modifier = Modifier.testTag("exit_stay_button"),
                    ) {
                        Text(strings.exitStayButton)
                    }
                },
            )
        }
    }
}

private fun navigateTopLevel(navController: NavHostController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
