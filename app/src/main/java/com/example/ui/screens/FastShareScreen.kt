package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.WifiDirectState
import com.example.data.local.entities.TransferHistoryEntity
import com.example.messaging.ConnectingPeerStatus
import com.example.messaging.FastShareHubState
import com.example.messaging.FastShareQueueItem
import com.example.messaging.FastShareStep
import com.example.messaging.QueueTransferStatus
import com.example.messaging.ReceiveLinkMode
import com.example.messaging.ShareTargetPeer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandEmerald
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.BrandTealDark
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.AppStrings
import com.example.util.ChatFileUtils
import com.example.util.LocalAppStrings
import com.example.util.QrPairingUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FastShareScreen(
    hubState: FastShareHubState,
    nearbyTargets: List<ShareTargetPeer>,
    historyItems: List<TransferHistoryEntity>,
    isScanning: Boolean,
    localDisplayName: String,
    localFingerprint: String = "",
    localQrPayload: String,
    localWifiIp: String?,
    localHotspotInfo: LocalHotspotInfo,
    wifiDirectState: WifiDirectState,
    feedbackMessage: String?,
    hasHotspotPermissions: () -> Boolean,
    requiredHotspotPermissions: () -> List<String>,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onOpenStep: (FastShareStep) -> Unit,
    onPairWithQr: (String) -> Unit,
    onStartAppHotspot: () -> Unit,
    onStopAppHotspot: () -> Unit,
    onCreateWifiDirectGroup: () -> Unit,
    onConnectPeer: (ShareTargetPeer) -> Unit,
    onRetryConnect: () -> Unit,
    onCancelConnecting: () -> Unit,
    onAddPickedUris: (List<android.net.Uri>) -> Unit,
    onAddNearTalkApk: () -> Unit,
    onRemoveSelectedFile: (String) -> Unit,
    onClearSelectedFiles: () -> Unit,
    onStartSending: () -> Unit,
    onPauseItem: (String) -> Unit,
    onResumeItem: (String) -> Unit,
    onCancelItem: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onRetryFailed: () -> Unit,
    onOpenFile: (path: String, mime: String?) -> Unit,
    onSaveToDownloads: (path: String, name: String, mime: String?) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismissFeedback: () -> Unit,
    onBack: () -> Unit,
    isWifiEnabled: Boolean = true,
    incomingTransferRequest: com.example.messaging.IncomingTransferRequest? = null,
    onRespondIncomingTransfer: (String, Boolean) -> Unit = { _, _ -> },
    onRetryWifiCheck: () -> Unit = {},
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var showQrDialog by remember { mutableStateOf(false) }
    var qrInitialTab by remember { mutableIntStateOf(1) }

    val hotspotPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.all { it } || hasHotspotPermissions()) {
            onStartAppHotspot()
        }
    }

    val handleBack = {
        when (hubState.activeStep) {
            FastShareStep.HUB -> onBack()
            FastShareStep.CONNECTING -> onCancelConnecting()
            FastShareStep.FILE_SELECTION -> {
                if (hubState.isBatchRunning) {
                    onOpenStep(FastShareStep.PROGRESS)
                } else {
                    onOpenStep(FastShareStep.NEARBY_DEVICES)
                }
            }
            FastShareStep.PROGRESS,
            FastShareStep.COMPLETED,
            FastShareStep.RECEIVE,
            FastShareStep.NEARBY_DEVICES,
            FastShareStep.HISTORY,
            -> onOpenStep(FastShareStep.HUB)
        }
    }

    BackHandler(enabled = hubState.activeStep != FastShareStep.HUB) {
        handleBack()
    }

    val screenTitle = when (hubState.activeStep) {
        FastShareStep.HUB -> strings.shareHubTitle
        FastShareStep.RECEIVE -> strings.shareReceiveAction
        FastShareStep.NEARBY_DEVICES -> strings.shareNearbyTitle
        FastShareStep.CONNECTING -> strings.shareConnectingTitle
        FastShareStep.FILE_SELECTION -> strings.shareSelectFilesTitle
        FastShareStep.PROGRESS -> strings.shareProgressTitle
        FastShareStep.COMPLETED -> strings.shareCompletedTitle
        FastShareStep.HISTORY -> strings.shareHistoryTitle
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("fast_share_screen"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = screenTitle,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = handleBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("fast_share_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (hubState.activeStep == FastShareStep.HUB) {
                        IconButton(
                            onClick = { onOpenStep(FastShareStep.HISTORY) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("fast_share_history_top_btn"),
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = strings.shareHistoryTitle)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
            ) {
                AnimatedVisibility(visible = !feedbackMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = feedbackMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissFeedback) {
                                Text(strings.ok)
                            }
                        }
                    }
                }

                val showWifiDisabledRecovery = !isWifiEnabled && !localHotspotInfo.isActive && !wifiDirectState.isConnected
                val triggerHotspot = {
                    if (hasHotspotPermissions()) {
                        onStartAppHotspot()
                    } else {
                        hotspotPermLauncher.launch(requiredHotspotPermissions().toTypedArray())
                    }
                }
                val openWifiSettings = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                    Unit
                }

                when (hubState.activeStep) {
                    FastShareStep.HUB -> ShareHubEntryStep(
                        strings = strings,
                        hubState = hubState,
                        localWifiIp = localWifiIp,
                        localHotspotInfo = localHotspotInfo,
                        wifiDirectState = wifiDirectState,
                        historyCount = historyItems.size,
                        showWifiDisabledRecovery = showWifiDisabledRecovery,
                        onOpenWifiSettings = openWifiSettings,
                        onStartAppHotspot = triggerHotspot,
                        onUseWifiDirect = onCreateWifiDirectGroup,
                        onRetryWifiCheck = onRetryWifiCheck,
                        onSendClick = { onOpenStep(FastShareStep.NEARBY_DEVICES) },
                        onReceiveClick = { onOpenStep(FastShareStep.RECEIVE) },
                        onHistoryClick = { onOpenStep(FastShareStep.HISTORY) },
                        onResumeActiveQueue = { onOpenStep(FastShareStep.PROGRESS) },
                    )
                    FastShareStep.RECEIVE -> ReceiveReadyStep(
                        strings = strings,
                        receiveLinkMode = hubState.receiveLinkMode,
                        localDisplayName = localDisplayName,
                        localQrPayload = localQrPayload,
                        localWifiIp = localWifiIp,
                        localHotspotInfo = localHotspotInfo,
                        wifiDirectState = wifiDirectState,
                        showWifiDisabledRecovery = showWifiDisabledRecovery,
                        receivedLiveItems = hubState.receivedLiveItems,
                        onSelectHotspot = {
                            if (hubState.receiveLinkMode == ReceiveLinkMode.HOTSPOT && localHotspotInfo.isActive) {
                                onStopAppHotspot()
                            } else {
                                triggerHotspot()
                            }
                        },
                        onSelectWifiDirect = onCreateWifiDirectGroup,
                        onOpenWifiSettings = openWifiSettings,
                        onRetryWifiCheck = onRetryWifiCheck,
                        onOpenFile = onOpenFile,
                        onSaveToDownloads = onSaveToDownloads,
                    )
                    FastShareStep.NEARBY_DEVICES -> NearbyShareDevicesStep(
                        strings = strings,
                        targets = nearbyTargets,
                        isScanning = isScanning,
                        localWifiIp = localWifiIp,
                        wifiDirectState = wifiDirectState,
                        showWifiDisabledRecovery = showWifiDisabledRecovery,
                        onOpenWifiSettings = openWifiSettings,
                        onStartAppHotspot = triggerHotspot,
                        onUseWifiDirect = onCreateWifiDirectGroup,
                        onRetryWifiCheck = onRetryWifiCheck,
                        onRescan = { if (isScanning) onStopScan() else onStartScan() },
                        onOpenQrScan = {
                            qrInitialTab = 1
                            showQrDialog = true
                        },
                        onConnectPeer = onConnectPeer,
                    )
                    FastShareStep.CONNECTING -> DeviceConnectingStep(
                        strings = strings,
                        peerName = hubState.selectedPeerName ?: "Nearby Phone",
                        transportHint = hubState.selectedPeerTransport,
                        status = hubState.connectingStatus,
                        stepLabel = hubState.connectingStepLabel,
                        errorMessage = hubState.connectingError,
                        onRetry = onRetryConnect,
                        onCancel = onCancelConnecting,
                    )
                    FastShareStep.FILE_SELECTION -> FileSelectionStep(
                        strings = strings,
                        hubState = hubState,
                        onAddPickedUris = onAddPickedUris,
                        onAddNearTalkApk = onAddNearTalkApk,
                        onRemoveSelected = onRemoveSelectedFile,
                        onClearAll = onClearSelectedFiles,
                        onChangePeer = { onOpenStep(FastShareStep.NEARBY_DEVICES) },
                        onSendNow = onStartSending,
                        wifiRecoveryBanner = if (showWifiDisabledRecovery) {
                            {
                                WifiDisabledRecoveryBanner(
                                    strings = strings,
                                    onOpenWifiSettings = openWifiSettings,
                                    onStartAppHotspot = triggerHotspot,
                                    onUseWifiDirect = onCreateWifiDirectGroup,
                                    onRetryWifiCheck = onRetryWifiCheck,
                                )
                            }
                        } else {
                            null
                        },
                    )
                    FastShareStep.PROGRESS -> TransferProgressStep(
                        strings = strings,
                        hubState = hubState,
                        onPauseItem = onPauseItem,
                        onResumeItem = onResumeItem,
                        onCancelItem = onCancelItem,
                        onPauseAll = onPauseAll,
                        onResumeAll = onResumeAll,
                        onCancelAll = onCancelAll,
                        onRetryFailed = onRetryFailed,
                    )
                    FastShareStep.COMPLETED -> TransferCompletedStep(
                        strings = strings,
                        hubState = hubState,
                        onOpenFile = onOpenFile,
                        onSaveToDownloads = onSaveToDownloads,
                        onSendMore = { onOpenStep(FastShareStep.FILE_SELECTION) },
                        onDone = { onOpenStep(FastShareStep.HUB) },
                    )
                    FastShareStep.HISTORY -> TransferHistoryStep(
                        strings = strings,
                        historyItems = historyItems,
                        onOpenFile = onOpenFile,
                        onSaveToDownloads = onSaveToDownloads,
                        onDeleteItem = onDeleteHistoryItem,
                        onClearAll = onClearHistory,
                    )
                }
            }
        }
    }

    if (showQrDialog) {
        QrPairingDialog(
            displayName = localDisplayName,
            fingerprint = localFingerprint,
            qrPayload = localQrPayload,
            initialTab = qrInitialTab,
            onQrScanned = { raw ->
                showQrDialog = false
                onPairWithQr(raw)
            },
            onDismiss = { showQrDialog = false },
        )
    }

    incomingTransferRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { onRespondIncomingTransfer(req.transferId, false) },
            title = { Text(strings.shareIncomingRequestTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${strings.shareIncomingFromPrefix}: ${req.senderName}")
                    Text(req.fileName, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = ChatFileUtils.formatFileSize(req.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onRespondIncomingTransfer(req.transferId, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                    modifier = Modifier.height(48.dp).testTag("fast_share_accept_incoming_btn"),
                ) {
                    Text(strings.shareAcceptButton)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onRespondIncomingTransfer(req.transferId, false) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                    modifier = Modifier.height(48.dp).testTag("fast_share_reject_incoming_btn"),
                ) {
                    Text(strings.shareRejectButton)
                }
            },
        )
    }
}

@Composable
private fun NearRadarAnimation(
    primaryColor: Color,
    centerIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "share_radar")
    val ring1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "ring1",
    )
    val ring2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, delayMillis = 1100, easing = LinearEasing)),
        label = "ring2",
    )

    Box(
        modifier = modifier.size(92.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxR = size.minDimension / 2f
            listOf(ring1, ring2).forEach { progress ->
                val radius = (maxR * 0.36f) + (maxR * 0.64f * progress)
                val alpha = (1f - progress).coerceIn(0f, 1f) * 0.48f
                drawCircle(
                    color = primaryColor.copy(alpha = alpha),
                    radius = radius,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = primaryColor.copy(alpha = 0.14f),
            border = BorderStroke(1.5.dp, primaryColor.copy(alpha = 0.55f)),
            modifier = Modifier.size(50.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                centerIcon()
            }
        }
    }
}

@Composable
private fun WifiDisabledRecoveryBanner(
    strings: AppStrings,
    onOpenWifiSettings: () -> Unit,
    onStartAppHotspot: () -> Unit,
    onUseWifiDirect: () -> Unit,
    onRetryWifiCheck: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fast_share_wifi_disabled_banner"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = CircleShape,
                    color = AmberWarning.copy(alpha = 0.16f),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(18.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.shareWifiDisabledTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = strings.shareWifiDisabledDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onStartAppHotspot,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("wifi_recovery_hotspot_btn"),
                ) {
                    Text(strings.shareUseAppHotspot, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenWifiSettings,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("wifi_recovery_settings_btn"),
                ) {
                    Text(strings.shareOpenWifiSettings, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onUseWifiDirect,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("wifi_recovery_p2p_btn"),
                ) {
                    Text(strings.shareUseWifiDirect, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(
                    onClick = onRetryWifiCheck,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("wifi_recovery_retry_btn"),
                ) {
                    Text(strings.shareRetryCheck, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ShareHubEntryStep(
    strings: AppStrings,
    hubState: FastShareHubState,
    localWifiIp: String?,
    localHotspotInfo: LocalHotspotInfo,
    wifiDirectState: WifiDirectState,
    historyCount: Int,
    showWifiDisabledRecovery: Boolean,
    onOpenWifiSettings: () -> Unit,
    onStartAppHotspot: () -> Unit,
    onUseWifiDirect: () -> Unit,
    onRetryWifiCheck: () -> Unit,
    onSendClick: () -> Unit,
    onReceiveClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onResumeActiveQueue: () -> Unit,
) {
    val isLinkLive = localHotspotInfo.isActive || wifiDirectState.isConnected || !localWifiIp.isNullOrBlank()
    val liveStatusText = when {
        localHotspotInfo.isActive -> "App Hotspot Active • ${localHotspotInfo.ssid.orEmpty()}"
        wifiDirectState.isConnected -> "Wi-Fi Direct Active • ${wifiDirectState.groupNetworkName ?: "P2P"}"
        !localWifiIp.isNullOrBlank() -> "Same Wi-Fi Ready • $localWifiIp"
        else -> strings.shareBluetoothSmallOnlyNote
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(
                    1.dp,
                    if (isLinkLive) BrandEmerald.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isLinkLive) BrandEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = if (isLinkLive) BrandEmerald else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.shareHubSubtitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = liveStatusText,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = if (!localWifiIp.isNullOrBlank() || localHotspotInfo.isActive) JetBrainsMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
                            color = if (isLinkLive) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (showWifiDisabledRecovery) {
            item {
                WifiDisabledRecoveryBanner(
                    strings = strings,
                    onOpenWifiSettings = onOpenWifiSettings,
                    onStartAppHotspot = onStartAppHotspot,
                    onUseWifiDirect = onUseWifiDirect,
                    onRetryWifiCheck = onRetryWifiCheck,
                )
            }
        }

        if (hubState.isBatchRunning || hubState.queueItems.any { it.status == QueueTransferStatus.PAUSED }) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onResumeActiveQueue() }
                        .testTag("fast_share_active_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.shareProgressTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "${hubState.completedCount}/${hubState.queueItems.size} • ${ChatFileUtils.formatSpeed(hubState.batchSpeedBytesPerSec)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        // Primary Hero Send Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(BrandTealDark, BrandTeal, BrandEmerald),
                        ),
                    )
                    .clickable { onSendClick() }
                    .testTag("fast_share_send_card"),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width * 0.88f, size.height * 0.5f)
                        listOf(0.28f, 0.52f, 0.78f).forEach { factor ->
                            drawCircle(
                                color = Color.White.copy(alpha = 0.10f),
                                radius = size.height * factor,
                                center = center,
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier.size(56.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Send,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.shareSendAction,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = strings.shareSendDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Secondary Receive Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.5.dp, BrandEmerald.copy(alpha = 0.45f)),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onReceiveClick() }
                    .testTag("fast_share_receive_card"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.shareReceiveAction,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.shareReceiveDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(8.dp).size(22.dp),
                        )
                    }
                }
            }
        }

        // History Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onHistoryClick() }
                    .testTag("fast_share_history_card"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.shareHistoryTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "$historyCount • ${strings.shareShaVerifiedBadge}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReceiveReadyStep(
    strings: AppStrings,
    receiveLinkMode: ReceiveLinkMode,
    localDisplayName: String,
    localQrPayload: String,
    localWifiIp: String?,
    localHotspotInfo: LocalHotspotInfo,
    wifiDirectState: WifiDirectState,
    showWifiDisabledRecovery: Boolean,
    receivedLiveItems: List<FastShareQueueItem>,
    onSelectHotspot: () -> Unit,
    onSelectWifiDirect: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onRetryWifiCheck: () -> Unit,
    onOpenFile: (String, String?) -> Unit,
    onSaveToDownloads: (String, String, String?) -> Unit,
) {
    val qrBitmap = remember(localQrPayload) {
        if (localQrPayload.isBlank()) null else QrPairingUtils.generateQrBitmap(localQrPayload, 440)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // 2-Segment Mode Switcher: App Hotspot vs Wi-Fi Direct
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val hotspotSelected = receiveLinkMode == ReceiveLinkMode.HOTSPOT
                    val p2pSelected = receiveLinkMode == ReceiveLinkMode.WIFI_DIRECT

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (hotspotSelected) BrandTeal else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectHotspot() }
                            .testTag("receive_hotspot_btn"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = if (hotspotSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.shareUseAppHotspot,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (hotspotSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (p2pSelected) BrandTeal else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectWifiDirect() }
                            .testTag("receive_p2p_btn"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = if (p2pSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.shareUseWifiDirect,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (p2pSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (showWifiDisabledRecovery) {
            item {
                WifiDisabledRecoveryBanner(
                    strings = strings,
                    onOpenWifiSettings = onOpenWifiSettings,
                    onStartAppHotspot = onSelectHotspot,
                    onUseWifiDirect = onSelectWifiDirect,
                    onRetryWifiCheck = onRetryWifiCheck,
                )
            }
        }

        val activeError = if (receiveLinkMode == ReceiveLinkMode.WIFI_DIRECT) {
            wifiDirectState.errorMessage
        } else {
            localHotspotInfo.errorMessage
        }
        if (!activeError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = activeError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                if (receiveLinkMode == ReceiveLinkMode.WIFI_DIRECT) onSelectHotspot() else onSelectWifiDirect()
                            },
                        ) {
                            Text(
                                text = if (receiveLinkMode == ReceiveLinkMode.WIFI_DIRECT) strings.shareUseAppHotspot else strings.shareUseWifiDirect,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // QR Studio Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    NearRadarAnimation(
                        primaryColor = BrandEmerald,
                        centerIcon = {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = BrandTeal,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = strings.shareReceiveWaiting,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    val linkBadgeText = when {
                        receiveLinkMode == ReceiveLinkMode.HOTSPOT && localHotspotInfo.isActive ->
                            "App Hotspot Active • ${localHotspotInfo.hostIpAddress.ifBlank { "192.168.43.1" }}"
                        receiveLinkMode == ReceiveLinkMode.WIFI_DIRECT && wifiDirectState.isConnected ->
                            "Wi-Fi Direct Active • ${wifiDirectState.groupOwnerAddress ?: "192.168.49.1"}"
                        !wifiDirectState.groupNetworkName.isNullOrBlank() ->
                            "Wi-Fi Direct Group Formed"
                        !localWifiIp.isNullOrBlank() ->
                            "Same Wi-Fi • $localWifiIp"
                        else -> localDisplayName
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "$localDisplayName • $linkBadgeText",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (qrBitmap != null) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = 2.dp,
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Device Receive QR Code",
                                modifier = Modifier
                                    .size(196.dp)
                                    .padding(10.dp),
                            )
                        }
                    }

                    val credSsid = when {
                        localHotspotInfo.isActive && !localHotspotInfo.ssid.isNullOrBlank() -> localHotspotInfo.ssid
                        wifiDirectState.isConnected && !wifiDirectState.groupNetworkName.isNullOrBlank() -> wifiDirectState.groupNetworkName
                        else -> null
                    }
                    val credPass = when {
                        localHotspotInfo.isActive -> localHotspotInfo.passphrase.orEmpty()
                        wifiDirectState.isConnected -> wifiDirectState.groupPassphrase.orEmpty()
                        else -> ""
                    }
                    if (!credSsid.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "SSID: $credSsid",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (credPass.isNotBlank()) {
                                    Text(
                                        text = "Pass: $credPass",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = strings.shareReceiveHotspotHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        items(receivedLiveItems, key = { "recv_${it.id}" }) { item ->
            IncomingShareCard(
                item = item,
                strings = strings,
                onOpenFile = onOpenFile,
                onSaveToDownloads = onSaveToDownloads,
            )
        }
    }
}

@Composable
private fun IncomingShareCard(
    item: FastShareQueueItem,
    strings: AppStrings,
    onOpenFile: (String, String?) -> Unit,
    onSaveToDownloads: (String, String, String?) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (item.status == QueueTransferStatus.COMPLETED) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                    contentDescription = null,
                    tint = if (item.status == QueueTransferStatus.COMPLETED) EmeraldSuccess else BrandTeal,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${ChatFileUtils.formatFileSize(item.bytesTransferred)} / ${ChatFileUtils.formatFileSize(item.sizeBytes)} • ${ChatFileUtils.formatSpeed(item.speedBytesPerSec)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (item.sha256Verified) {
                    Icon(Icons.Rounded.Shield, contentDescription = strings.shareShaVerifiedBadge, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                }
            }
            if (item.status != QueueTransferStatus.COMPLETED) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    color = BrandEmerald,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                )
            } else if (item.localPath.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onOpenFile(item.localPath, item.mimeType) },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Open", maxLines = 1)
                    }
                    Button(
                        onClick = { onSaveToDownloads(item.localPath, item.fileName, item.mimeType) },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text(strings.shareSaveDownloads, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyShareDevicesStep(
    strings: AppStrings,
    targets: List<ShareTargetPeer>,
    isScanning: Boolean,
    localWifiIp: String?,
    wifiDirectState: WifiDirectState,
    showWifiDisabledRecovery: Boolean,
    onOpenWifiSettings: () -> Unit,
    onStartAppHotspot: () -> Unit,
    onUseWifiDirect: () -> Unit,
    onRetryWifiCheck: () -> Unit,
    onRescan: () -> Unit,
    onOpenQrScan: () -> Unit,
    onConnectPeer: (ShareTargetPeer) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (showWifiDisabledRecovery) {
            item {
                WifiDisabledRecoveryBanner(
                    strings = strings,
                    onOpenWifiSettings = onOpenWifiSettings,
                    onStartAppHotspot = onStartAppHotspot,
                    onUseWifiDirect = onUseWifiDirect,
                    onRetryWifiCheck = onRetryWifiCheck,
                )
            }
        }

        // Unified Emerald Radar & QR Pairing Header Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    NearRadarAnimation(
                        primaryColor = BrandEmerald,
                        centerIcon = {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = BrandTeal,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = strings.shareScanningPeers,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val netSummary = when {
                        wifiDirectState.isConnected -> "Wi-Fi Direct Active"
                        !localWifiIp.isNullOrBlank() -> "Same Wi-Fi: $localWifiIp"
                        else -> strings.shareBluetoothSmallOnlyNote
                    }
                    Text(
                        text = netSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onOpenQrScan,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("fast_share_qr_btn"),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.shareQrPairButton, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            onClick = onRescan,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(0.95f)
                                .height(48.dp)
                                .testTag("fast_share_scan_btn"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isScanning) strings.stopScan else strings.shareScanAgain,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (!wifiDirectState.errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = wifiDirectState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        if (targets.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(34.dp), tint = BrandTeal)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = strings.shareNoPeersFound,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(targets, key = { it.key }) { peer ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (peer.isConnected) BrandEmerald.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onConnectPeer(peer) }
                        .testTag("fast_share_peer_${peer.key}"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (peer.isConnected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (peer is ShareTargetPeer.WifiDirect) Icons.Rounded.WifiTethering else Icons.Rounded.Wifi,
                                    contentDescription = null,
                                    tint = if (peer.isConnected) EmeraldSuccess else BrandTeal,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = peer.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = peer.transportHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (peer.isConnected) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onConnectPeer(peer) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (peer.isConnected) BrandEmerald else BrandTeal,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text(if (peer.isConnected) "Select" else strings.connectLabel, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceConnectingStep(
    strings: AppStrings,
    peerName: String,
    transportHint: String,
    status: ConnectingPeerStatus,
    stepLabel: String,
    errorMessage: String?,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "connecting_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse_alpha",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = if (status == ConnectingPeerStatus.FAILED) {
                CrimsonError.copy(alpha = 0.14f)
            } else {
                BrandEmerald.copy(alpha = 0.16f * pulseAlpha + 0.08f)
            },
            modifier = Modifier.size(96.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (status == ConnectingPeerStatus.FAILED) Icons.Rounded.ErrorOutline else Icons.Rounded.WifiTethering,
                    contentDescription = null,
                    tint = if (status == ConnectingPeerStatus.FAILED) CrimsonError else BrandTeal,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = peerName,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Text(
                text = transportHint,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        if (status == ConnectingPeerStatus.CONNECTING) {
            LinearProgressIndicator(
                color = BrandEmerald,
                strokeCap = StrokeCap.Round,
                modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth().height(7.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stepLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else if (status == ConnectingPeerStatus.FAILED) {
            Text(
                text = errorMessage ?: "Connection timed out.",
                style = MaterialTheme.typography.bodyMedium,
                color = CrimsonError,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 260.dp)
                    .height(48.dp)
                    .testTag("connecting_retry_btn"),
            ) {
                Text(strings.shareConnectingRetry)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 260.dp)
                .height(48.dp)
                .testTag("connecting_cancel_btn"),
        ) {
            Text(strings.cancel)
        }
    }
}
