package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material.icons.rounded.WifiTetheringOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.bluetooth.BleAdvertiser
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.DiscoveredDevice
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDirectState
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.core.MeshPeerRoute
import com.example.data.local.entities.DeviceEntity
import com.example.ui.components.AvatarBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.RadarScanVisualizer
import com.example.ui.components.RssiSignalBars
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.Constants
import com.example.util.LocalAppStrings
import com.example.util.QrPairingUtils
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private data class NearbyCandidate(
    val shortId: String,
    val displayName: String,
    val isTrusted: Boolean,
    val bleDevice: DiscoveredDevice?,
    val wifiPeer: WifiDiscoveredPeer?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyScreen(
    isScanning: Boolean,
    isAdvertising: Boolean,
    connectionState: ConnectionState,
    connectedPeer: ConnectedPeer?,
    connectedPeers: List<ConnectedPeer>,
    outgoingRequestTarget: String?,
    outgoingRequestTargetShortId: String?,
    discoveredDevices: List<DiscoveredDevice>,
    savedDevices: List<DeviceEntity>,
    scanStatusMessage: String?,
    errorMessage: String?,
    localDisplayName: String,
    localFingerprint: String,
    localQrPayload: String,
    qrStatusMessage: String?,
    onPairWithQr: (String) -> Unit,
    onDismissQrStatus: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSendFriendRequest: (DiscoveredDevice) -> Unit,
    onCancelOutgoingRequest: () -> Unit,
    onReconnectSaved: (DeviceEntity) -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit,
    onOpenConnectedChat: (String) -> Unit,
    wifiDiscoveredPeers: List<WifiDiscoveredPeer> = emptyList(),
    localWifiIp: String? = null,
    localHotspotInfo: LocalHotspotInfo = LocalHotspotInfo(),
    hasHotspotPermissions: () -> Boolean = { true },
    requiredHotspotPermissions: () -> List<String> = { emptyList() },
    onStartAppHotspot: () -> Unit = {},
    onStopAppHotspot: () -> Unit = {},
    onDismissHotspotError: () -> Unit = {},
    onSendWifiFriendRequest: (WifiDiscoveredPeer) -> Unit = {},
    wifiDirectState: WifiDirectState = WifiDirectState(),
    onStartWifiDirectScan: () -> Unit = {},
    onStopWifiDirectScan: () -> Unit = {},
    onCreateWifiDirectGroup: () -> Unit = {},
    onConnectWifiDirectPeer: (String) -> Unit = {},
    onDisconnectWifiDirect: () -> Unit = {},
    onDismissWifiDirectError: () -> Unit = {},
    meshReachablePeers: Map<String, MeshPeerRoute> = emptyMap(),
    onOpenRadar: () -> Unit = {},
    onOpenFastShare: () -> Unit = {},
    rescanTrigger: Int = 0,
    onRefreshStatus: () -> Unit = {},
    onOpenConnections: () -> Unit = {},
    onConnectManualIp: (String) -> Boolean = { false },
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isConnecting = connectionState == ConnectionState.CONNECTING ||
        connectionState == ConnectionState.AUTHENTICATING ||
        connectionState == ConnectionState.REQUESTING

    var showWifiSheet by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showHotspotQrDialog by remember { mutableStateOf(false) }
    var showCompassRadarDialog by remember { mutableStateOf(false) }
    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val hotspotPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val action = pendingPermissionAction
        pendingPermissionAction = null
        if (hasHotspotPermissions()) {
            (action ?: onStartAppHotspot).invoke()
        }
    }

    fun runWithWifiPermissions(action: () -> Unit) {
        if (hasHotspotPermissions()) {
            action()
        } else {
            val missing = requiredHotspotPermissions()
            if (missing.isNotEmpty()) {
                pendingPermissionAction = action
                hotspotPermissionLauncher.launch(missing.toTypedArray())
            } else {
                action()
            }
        }
    }

    fun openWifiSettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun openPhoneHotspotSettings() {
        runCatching {
            context.startActivity(Intent("android.settings.TETHER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    val acceptedOrConnectedShortIds = remember(savedDevices, connectedPeers) {
        buildSet {
            savedDevices.filter { it.isTrusted && !it.isOnlinePeer }.forEach { saved ->
                add(saved.id)
                add(BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(saved.id)))
            }
            connectedPeers.forEach { peer ->
                add(peer.deviceId)
                add(BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(peer.deviceId)))
            }
        }
    }

    val newNearbyCandidates = remember(discoveredDevices, wifiDiscoveredPeers, acceptedOrConnectedShortIds) {
        val bleByShortId = discoveredDevices
            .filterNot { it.shortId in acceptedOrConnectedShortIds }
            .associateBy { it.shortId }
        val wifiByShortId = wifiDiscoveredPeers
            .filterNot { it.deviceId in acceptedOrConnectedShortIds || it.shortId in acceptedOrConnectedShortIds }
            .associateBy { it.shortId }

        val allShortIds = (wifiByShortId.keys + bleByShortId.keys).distinct()
        allShortIds.mapNotNull { shortId ->
            val wifi = wifiByShortId[shortId]
            val ble = bleByShortId[shortId]
            when {
                wifi != null && ble != null -> NearbyCandidate(
                    shortId = shortId,
                    displayName = wifi.displayName.ifBlank { ble.displayName },
                    isTrusted = wifi.isTrusted || ble.isTrusted,
                    bleDevice = ble,
                    wifiPeer = wifi,
                )
                wifi != null -> NearbyCandidate(
                    shortId = shortId,
                    displayName = wifi.displayName,
                    isTrusted = wifi.isTrusted,
                    bleDevice = null,
                    wifiPeer = wifi,
                )
                ble != null -> NearbyCandidate(
                    shortId = shortId,
                    displayName = ble.displayName,
                    isTrusted = ble.isTrusted,
                    bleDevice = ble,
                    wifiPeer = null,
                )
                else -> null
            }
        }.sortedByDescending { it.wifiPeer != null }
    }

    val connectedPeerById = remember(connectedPeers) {
        connectedPeers.associateBy { it.deviceId }
    }

    val wifiPeersByDeviceId = remember(wifiDiscoveredPeers) {
        wifiDiscoveredPeers.associateBy { it.deviceId }
    }

    val sortedOfflineDevices = remember(savedDevices, connectedPeerById) {
        savedDevices
            .filterNot { it.isOnlinePeer }
            .sortedByDescending { it.id in connectedPeerById }
    }

    val indirectMeshPeers = remember(meshReachablePeers, connectedPeerById) {
        meshReachablePeers.values
            .filter { it.targetDeviceId !in connectedPeerById }
            .sortedBy { it.hopCount }
    }

    LaunchedEffect(Unit) {
        onRefreshStatus()
        if (!isScanning && !isConnecting && connectedPeers.size < Constants.MAX_CONNECTED_PEERS) {
            onStartScan()
        }
    }

    LaunchedEffect(rescanTrigger) {
        if (rescanTrigger > 0) {
            onRefreshStatus()
            onStartScan()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshStatus()
                if (!isScanning &&
                    !isConnecting &&
                    connectedPeers.size < Constants.MAX_CONNECTED_PEERS &&
                    newNearbyCandidates.isEmpty()
                ) {
                    onStartScan()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val wifiActive = localHotspotInfo.isActive || wifiDirectState.isConnected || !localWifiIp.isNullOrBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("nearby_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp),
        ) {
            // Native Top Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.nearbyTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = when {
                                wifiDirectState.isConnected -> "Wi-Fi Direct connected"
                                localHotspotInfo.isActive -> "Hotspot active"
                                !localWifiIp.isNullOrBlank() -> "Same Wi-Fi • $localWifiIp"
                                else -> "Hotspot, Wi-Fi Direct & QR"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (wifiActive) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalIconButton(
                            onClick = onOpenRadar,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("nearby_compass_radar_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Radar,
                                contentDescription = strings.radarTitle,
                                tint = BrandTeal,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        FilledTonalIconButton(
                            onClick = { showWifiSheet = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (wifiActive) EmeraldSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("nearby_wifi_sheet_button"),
                        ) {
                            Icon(
                                imageVector = if (localHotspotInfo.isActive) Icons.Rounded.WifiTethering else Icons.Rounded.Wifi,
                                contentDescription = strings.fastWifiMode,
                                tint = if (wifiActive) EmeraldSuccess else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        FilledTonalIconButton(
                            onClick = { showQrDialog = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("nearby_qr_pair_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = "QR Pair",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onOpenConnections,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("nearby_connections_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = strings.connectionsTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                }
            }

            if (!qrStatusMessage.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = qrStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissQrStatus) {
                                Text(strings.ok)
                            }
                        }
                    }
                }
            }

            item {
                ErrorBanner(message = errorMessage, onDismiss = onDismissError)
            }

            if (!hasHotspotPermissions()) {
                item {
                    NearbySetupBannerCard(
                        icon = Icons.Rounded.WifiTethering,
                        title = strings.permissionsNeededTitle,
                        subtitle = strings.permissionsNeededSubtitle,
                        actionLabel = strings.grant,
                        onAction = { runWithWifiPermissions { onStartScan() } },
                        testTag = "nearby_grant_wifi_permissions_card",
                    )
                }
            } else if (!wifiActive) {
                item {
                    NearbySetupBannerCard(
                        icon = Icons.Rounded.WifiTethering,
                        title = strings.shareWifiDisabledTitle,
                        subtitle = strings.shareWifiDisabledDesc,
                        actionLabel = strings.connStartHotspot,
                        onAction = { runWithWifiPermissions(onStartAppHotspot) },
                        testTag = "nearby_enable_wifi_card",
                    )
                }
            }

            if (outgoingRequestTarget != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp,
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Request Sent",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Waiting for $outgoingRequestTarget to accept...",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onCancelOutgoingRequest,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("cancel_outgoing_request_button"),
                            ) {
                                Text(strings.cancel)
                            }
                        }
                    }
                }
            }

            // Compact Scan Bar (WhatsApp/imo style)
            item {
                val anyWifiConnected = connectedPeers.any { it.transportMedium.isWifiBased }
                val anyDirectConnected = connectedPeers.any { it.transportMedium == TransportMedium.WIFI_DIRECT }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RadarScanVisualizer(
                            isScanning = isScanning,
                            modifier = Modifier.size(96.dp),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when {
                                connectedPeers.size >= 2 ->
                                    "${connectedPeers.size} Friends Connected" + when {
                                        anyDirectConnected -> " • Wi-Fi Direct"
                                        anyWifiConnected -> " • Wi-Fi"
                                        else -> ""
                                    }
                                connectedPeers.size == 1 -> {
                                    val first = connectedPeers.first()
                                    val mediumLabel = when (first.transportMedium) {
                                        TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
                                        TransportMedium.WIFI_HOTSPOT -> "Wi-Fi"
                                        TransportMedium.BLUETOOTH -> "Wi-Fi"
                                    }
                                    "${first.displayName} • $mediumLabel"
                                }
                                connectionState == ConnectionState.CONNECTED && connectedPeer != null ->
                                    "Connected to ${connectedPeer.displayName}"
                                connectionState == ConnectionState.REQUESTING ->
                                    "Waiting for ${outgoingRequestTarget ?: "friend"}..."
                                isConnecting -> "Connecting..."
                                isScanning -> "Scanning nearby phones..."
                                else -> "Tap Scan to find friends nearby"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        if (connectedPeers.size >= 2) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = connectedPeers.joinToString(" • ") { it.displayName },
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldSuccess,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (!scanStatusMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = scanStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isScanning) {
                                OutlinedButton(
                                    onClick = onStopScan,
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("stop_scan_button"),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.stopScan, maxLines = 1, softWrap = false)
                                }
                            } else {
                                Button(
                                    onClick = onStartScan,
                                    enabled = !isConnecting,
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("scan_nearby_button"),
                                ) {
                                    Icon(
                                        Icons.Rounded.WifiTethering,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.scanNearby, maxLines = 1, softWrap = false)
                                }
                            }

                            if (connectedPeers.isNotEmpty() || (connectionState == ConnectionState.CONNECTED && connectedPeer != null)) {
                                val targetChatId = if (connectedPeers.size >= 2) {
                                    "${Constants.GROUP_CONVERSATION_PREFIX}${Constants.MESH_PUBLIC_ROOM_ID}"
                                } else {
                                    connectedPeers.firstOrNull()?.deviceId ?: connectedPeer?.deviceId
                                }
                                if (targetChatId != null) {
                                    Button(
                                        onClick = { onOpenConnectedChat(targetChatId) },
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                                        shape = RoundedCornerShape(999.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("open_connected_chat_button"),
                                    ) {
                                        if (connectedPeers.size >= 2) {
                                            Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(strings.groupChat, maxLines = 1, softWrap = false)
                                        } else {
                                            Text(strings.openChat, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }

                        if (connectedPeers.isNotEmpty() || (connectionState == ConnectionState.CONNECTED && connectedPeer != null)) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (connectedPeers.size == 1) {
                                    TextButton(
                                        onClick = {
                                            onOpenConnectedChat("${Constants.GROUP_CONVERSATION_PREFIX}${Constants.MESH_PUBLIC_ROOM_ID}")
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp),
                                    ) {
                                        Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.groupLabel, maxLines = 1, softWrap = false)
                                    }
                                }
                                TextButton(
                                    onClick = onDisconnect,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .testTag("nearby_disconnect_button"),
                                ) {
                                    Text(
                                        text = if (connectedPeers.size >= 2) strings.disconnectAll else strings.disconnect,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Compact Fast Wi-Fi Mode Row (opens sleek Bottom Sheet)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showWifiSheet = true }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("wifi_boost_accordion"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (wifiActive) EmeraldSoft else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = if (wifiActive) EmeraldSuccess else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.fastWifiMode,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = when {
                                localHotspotInfo.isActive -> "Hotspot active • ${localHotspotInfo.ssid}"
                                wifiDirectState.isConnected -> "Wi-Fi Direct active"
                                !localWifiIp.isNullOrBlank() -> "Wi-Fi LAN connected"
                                else -> strings.fastWifiSubtitle
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (wifiActive) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                    modifier = Modifier.padding(start = 76.dp, end = 20.dp),
                )
            }

            // Compact SHAREit-style File Share Hub Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFastShare() }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("nearby_fast_share_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.shareHubTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = strings.shareHubSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = strings.shareHubTitle,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                    modifier = Modifier.padding(start = 76.dp, end = 20.dp),
                )
            }

            if (sortedOfflineDevices.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${strings.acceptedFriends} (${sortedOfflineDevices.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (connectedPeers.isNotEmpty()) {
                            Text(
                                text = "${connectedPeers.size}/${Constants.MAX_CONNECTED_PEERS} online",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSuccess,
                            )
                        }
                    }
                }
                items(sortedOfflineDevices.distinctBy { it.id }, key = { it.id }) { saved ->
                    val activePeer = connectedPeerById[saved.id]
                    val isOnWifiLan = wifiPeersByDeviceId.containsKey(saved.id)
                    SavedDeviceRow(
                        device = saved,
                        connectedPeer = activePeer,
                        isOnWifiLan = isOnWifiLan,
                        isBusy = isConnecting,
                        onConnect = { onReconnectSaved(saved) },
                        onOpenChat = { onOpenConnectedChat(saved.id) },
                    )
                }
            }

            if (indirectMeshPeers.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = BrandTeal,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${strings.meshReachableFriends} (${indirectMeshPeers.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrandTeal,
                            )
                        }
                        Text(
                            text = strings.meshFriendsSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(indirectMeshPeers.distinctBy { it.targetDeviceId }, key = { "mesh_${it.targetDeviceId}" }) { route ->
                    MeshReachablePeerRow(
                        route = route,
                        onOpenChat = { onOpenConnectedChat(route.targetDeviceId) },
                    )
                }
            }

            item {
                Text(
                    text = "${strings.nearbyNewUsers} (${newNearbyCandidates.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                )
            }

            if (newNearbyCandidates.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Radar,
                        title = if (isScanning) "Searching Hotspot & Wi-Fi..." else "No People Nearby Yet",
                        subtitle = "Turn on Wi-Fi, App Hotspot, or scan QR on both phones.",
                    )
                }
            } else {
                items(newNearbyCandidates.distinctBy { it.shortId }, key = { it.shortId }) { candidate ->
                    NearbyCandidateRow(
                        candidate = candidate,
                        isRequestSent = outgoingRequestTargetShortId == candidate.shortId,
                        isBusy = isConnecting,
                        onSendRequest = {
                            val wifi = candidate.wifiPeer
                            val ble = candidate.bleDevice
                            if (wifi != null) {
                                onSendWifiFriendRequest(wifi)
                            } else if (ble != null) {
                                onSendFriendRequest(ble)
                            }
                        },
                    )
                }
            }
        }
    }

    if (showWifiSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showWifiSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = strings.fastWifiMode,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                HotspotBoostCard(
                    localWifiIp = localWifiIp,
                    localHotspotInfo = localHotspotInfo,
                    wifiPeersCount = wifiDiscoveredPeers.size,
                    onStartAppHotspot = { runWithWifiPermissions(onStartAppHotspot) },
                    onStopAppHotspot = onStopAppHotspot,
                    onShowWifiQr = { showHotspotQrDialog = true },
                    onOpenWifiSettings = { openWifiSettings() },
                    onOpenPhoneHotspotSettings = { openPhoneHotspotSettings() },
                    onDismissHotspotError = onDismissHotspotError,
                )
                WifiDirectCard(
                    state = wifiDirectState,
                    onStartScan = { runWithWifiPermissions(onStartWifiDirectScan) },
                    onStopScan = onStopWifiDirectScan,
                    onCreateGroup = { runWithWifiPermissions(onCreateWifiDirectGroup) },
                    onConnectPeer = { addr -> runWithWifiPermissions { onConnectWifiDirectPeer(addr) } },
                    onDisconnect = onDisconnectWifiDirect,
                    onDismissError = onDismissWifiDirectError,
                )
                ManualIpConnectCard(
                    localWifiIp = localWifiIp,
                    onConnectIp = { ip ->
                        if (onConnectManualIp(ip)) {
                            showWifiSheet = false
                        }
                    },
                )
            }
        }
    }

    if (showQrDialog) {
        QrPairingDialog(
            displayName = localDisplayName,
            fingerprint = localFingerprint,
            qrPayload = localQrPayload,
            initialTab = 1,
            onQrScanned = onPairWithQr,
            onDismiss = { showQrDialog = false },
        )
    }

    if (showHotspotQrDialog && localHotspotInfo.isActive && localHotspotInfo.wifiQrPayload().isNotBlank()) {
        WifiHotspotQrDialog(
            hotspotInfo = localHotspotInfo,
            onDismiss = { showHotspotQrDialog = false },
        )
    }

    if (showCompassRadarDialog) {
        OfflineCompassRadarDialog(
            discoveredDevices = discoveredDevices,
            isScanning = isScanning,
            onDismiss = { showCompassRadarDialog = false },
        )
    }
}

@Composable
private fun NearbySetupBannerCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = AmberSoft,
        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AmberWarning,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = AmberWarning,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(42.dp),
            ) {
                Text(actionLabel, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun NearbyCandidateRow(
    candidate: NearbyCandidate,
    isRequestSent: Boolean,
    isBusy: Boolean,
    onSendRequest: () -> Unit,
) {
    val hasWifi = candidate.wifiPeer != null
    val ble = candidate.bleDevice
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discovered_device_${candidate.shortId}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AvatarBadge(
                name = candidate.displayName,
                imagePath = null,
                size = 50.dp,
                isTrusted = candidate.isTrusted,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = candidate.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (candidate.isTrusted) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = "Trusted friend",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (hasWifi) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Wi-Fi",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = EmeraldSuccess,
                        )
                    }
                    if (ble != null) {
                        RssiSignalBars(rssi = ble.rssi)
                        Text(
                            text = ble.estimatedDistanceLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = candidate.shortId.take(6),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            if (isRequestSent) {
                FilledTonalButton(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("request_sent_button_${candidate.shortId}"),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sent", maxLines = 1, softWrap = false)
                }
            } else {
                Button(
                    onClick = onSendRequest,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("connect_button_${candidate.shortId}"),
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Connect", maxLines = 1, softWrap = false)
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
            modifier = Modifier.padding(start = 82.dp, end = 20.dp),
        )
    }
}

@Composable
private fun SavedDeviceRow(
    device: DeviceEntity,
    connectedPeer: ConnectedPeer?,
    isOnWifiLan: Boolean,
    isBusy: Boolean,
    onConnect: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val isConnected = connectedPeer != null
    val isWifiDirect = connectedPeer?.transportMedium == TransportMedium.WIFI_DIRECT
    val isWifiHotspot = connectedPeer?.transportMedium == TransportMedium.WIFI_HOTSPOT
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = if (isConnected) onOpenChat else onConnect)
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AvatarBadge(
                name = device.displayName,
                imagePath = device.profileImage,
                size = 50.dp,
                isOnline = isConnected,
                isTrusted = device.isTrusted,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        isWifiDirect -> "Connected • Wi-Fi Direct"
                        isWifiHotspot -> "Connected • Wi-Fi"
                        connectedPeer != null -> "Connected • Wi-Fi"
                        isOnWifiLan -> "Wi-Fi Ready"
                        else -> "Saved Friend"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isConnected || isOnWifiLan) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isConnected) {
                Button(
                    onClick = onOpenChat,
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(42.dp),
                ) {
                    Text("Chat", maxLines = 1, softWrap = false)
                }
            } else {
                FilledTonalButton(
                    onClick = onConnect,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(42.dp),
                ) {
                    Text("Connect", maxLines = 1, softWrap = false)
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
            modifier = Modifier.padding(start = 82.dp, end = 20.dp),
        )
    }
}

@Composable
private fun HotspotBoostCard(
    localWifiIp: String?,
    localHotspotInfo: LocalHotspotInfo,
    wifiPeersCount: Int,
    onStartAppHotspot: () -> Unit,
    onStopAppHotspot: () -> Unit,
    onShowWifiQr: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenPhoneHotspotSettings: () -> Unit,
    onDismissHotspotError: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val hasLanOrHotspot = localHotspotInfo.isActive || !localWifiIp.isNullOrBlank()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hotspot_boost_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (hasLanOrHotspot) EmeraldSoft else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (localHotspotInfo.isActive) Icons.Rounded.WifiTethering else Icons.Rounded.Wifi,
                                contentDescription = strings.hotspotCardTitle,
                                tint = if (hasLanOrHotspot) EmeraldSuccess else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = strings.hotspotCardTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = when {
                                localHotspotInfo.isActive -> "Hotspot active (${localHotspotInfo.hostIpAddress.ifBlank { "192.168.43.1" }})"
                                !localWifiIp.isNullOrBlank() && wifiPeersCount > 0 ->
                                    "My IP: $localWifiIp • $wifiPeersCount nearby"
                                !localWifiIp.isNullOrBlank() -> "My IP: $localWifiIp"
                                else -> "Faster speed & longer range"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasLanOrHotspot) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (localHotspotInfo.isActive) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmeraldSoft.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Ask friends to join this Wi-Fi:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (localHotspotInfo.ssid.isNotBlank()) {
                            Text(
                                text = "Wi-Fi Name: ${localHotspotInfo.ssid}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (localHotspotInfo.passphrase.isNotBlank()) {
                            Text(
                                text = "Password: ${localHotspotInfo.passphrase}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSuccess,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Start App Hotspot on one phone and join via Wi-Fi on the other for fast file sharing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!localHotspotInfo.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = localHotspotInfo.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissHotspotError) {
                            Text(strings.ok)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (localHotspotInfo.isActive) {
                    FilledTonalButton(
                        onClick = onShowWifiQr,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("show_wifi_qr_button"),
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Wi-Fi QR", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onStopAppHotspot,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("stop_app_hotspot_button"),
                    ) {
                        Icon(Icons.Rounded.WifiTetheringOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop Hotspot", maxLines = 1, softWrap = false)
                    }
                } else {
                    Button(
                        onClick = onStartAppHotspot,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("start_app_hotspot_button"),
                    ) {
                        Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("App Hotspot", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onOpenWifiSettings,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_wifi_settings_button"),
                    ) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Join Wi-Fi", maxLines = 1, softWrap = false)
                    }
                }
            }

            if (!localHotspotInfo.isActive) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onOpenPhoneHotspotSettings,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier
                        .align(Alignment.End)
                        .height(42.dp)
                        .testTag("open_phone_hotspot_settings_button"),
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Phone Hotspot Settings", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun WifiHotspotQrDialog(
    hotspotInfo: LocalHotspotInfo,
    onDismiss: () -> Unit,
) {
    val qrPayload = remember(hotspotInfo.ssid, hotspotInfo.passphrase) { hotspotInfo.wifiQrPayload() }
    val bitmap = remember(qrPayload) {
        if (qrPayload.isBlank()) null else QrPairingUtils.generateQrBitmap(qrPayload, 560)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("wifi_hotspot_qr_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = EmeraldSuccess,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Scan to Join Hotspot",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Hotspot Wi-Fi QR code",
                            modifier = Modifier
                                .size(220.dp)
                                .padding(12.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Wi-Fi: ${hotspotInfo.ssid}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Pass: ${hotspotInfo.passphrase}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = EmeraldSuccess,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun WifiDirectCard(
    state: WifiDirectState,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onCreateGroup: () -> Unit,
    onConnectPeer: (String) -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit,
) {
    val strings = LocalAppStrings.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_direct_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (state.isConnected) EmeraldSoft else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.WifiFind,
                            contentDescription = strings.wifiDirectTitle,
                            tint = if (state.isConnected) EmeraldSuccess else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.wifiDirectTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = state.statusMessage ?: strings.wifiDirectSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isConnected) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (state.isConnected && (!state.groupNetworkName.isNullOrBlank() || !state.groupOwnerAddress.isNullOrBlank())) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = EmeraldSoft.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        state.groupNetworkName?.let { ssid ->
                            Text(
                                text = "Group: $ssid",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (!state.groupOwnerAddress.isNullOrBlank()) {
                            Text(
                                text = "Connected via Wi-Fi Direct",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSuccess,
                            )
                        }
                    }
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissError) {
                            Text(strings.ok)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.isConnected) {
                    OutlinedButton(
                        onClick = onDisconnect,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("wifi_direct_disconnect_button"),
                    ) {
                        Text(strings.wifiDirectDisconnect, maxLines = 1, softWrap = false)
                    }
                } else {
                    if (state.isDiscovering) {
                        OutlinedButton(
                            onClick = onStopScan,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("wifi_direct_stop_button"),
                        ) {
                            Text(strings.stopScan, maxLines = 1, softWrap = false)
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onStartScan,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("wifi_direct_scan_button"),
                        ) {
                            Text(strings.wifiDirectScan, maxLines = 1, softWrap = false)
                        }
                    }
                    FilledTonalButton(
                        onClick = onCreateGroup,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("wifi_direct_create_group_button"),
                    ) {
                        Text(strings.wifiDirectCreateGroup, maxLines = 1, softWrap = false)
                    }
                }
            }

            if (state.peers.isNotEmpty() && !state.isConnected) {
                Spacer(modifier = Modifier.height(12.dp))
                state.peers.forEach { peer ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = peer.deviceName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onConnectPeer(peer.deviceAddress) },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("wifi_direct_connect_${peer.deviceAddress}"),
                        ) {
                            Text("Join", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualIpConnectCard(
    localWifiIp: String?,
    onConnectIp: (String) -> Unit,
) {
    var ipInput by remember { mutableStateOf("") }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_ip_connect_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Direct Router / Hotspot IP",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (!localWifiIp.isNullOrBlank()) {
                    "Your phone IP is $localWifiIp. If auto-scan is blocked by a router, enter your friend's IP below:"
                } else {
                    "Connect to the same router or hotspot, then enter your friend's IP address:"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = ipInput,
                    onValueChange = { raw ->
                        ipInput = raw.filter { it.isDigit() || it == '.' }
                    },
                    placeholder = { Text("192.168.1.105") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_ip_input"),
                )
                Button(
                    onClick = { onConnectIp(ipInput) },
                    enabled = ipInput.trim().isNotBlank(),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("manual_ip_connect_button"),
                ) {
                    Text("Connect", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun MeshReachablePeerRow(
    route: MeshPeerRoute,
    onOpenChat: () -> Unit,
) {
    val strings = LocalAppStrings.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenChat)
                .padding(horizontal = 20.dp, vertical = 11.dp)
                .testTag("mesh_peer_row_${route.targetDeviceId}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AvatarBadge(
                name = route.displayName,
                imagePath = null,
                size = 50.dp,
                isOnline = true,
                isTrusted = true,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = route.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = BrandTeal,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${strings.meshViaPrefix} • ${route.hopCount} ${strings.meshHopsUnit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = BrandTeal,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onOpenChat,
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(42.dp),
            ) {
                Text(strings.chatLabel, maxLines = 1, softWrap = false)
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
            modifier = Modifier.padding(start = 82.dp, end = 20.dp),
        )
    }
}

@Composable
private fun OfflineCompassRadarDialog(
    discoveredDevices: List<DiscoveredDevice>,
    isScanning: Boolean,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var azimuthDegrees by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context) {
        val sensorManager = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val rotSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val accelValues = FloatArray(3)
        val magValues = FloatArray(3)
        var hasAccel = false
        var hasMag = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        val rotMatrix = FloatArray(9)
                        val orientation = FloatArray(3)
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        SensorManager.getOrientation(rotMatrix, orientation)
                        val deg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
                        azimuthDegrees = deg
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, accelValues, 0, 3)
                        hasAccel = true
                        if (hasMag) {
                            val r = FloatArray(9)
                            val orientation = FloatArray(3)
                            if (SensorManager.getRotationMatrix(r, null, accelValues, magValues)) {
                                SensorManager.getOrientation(r, orientation)
                                val deg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
                                azimuthDegrees = deg
                            }
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, magValues, 0, 3)
                        hasMag = true
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (sensorManager != null) {
            runCatching {
                if (rotSensor != null) {
                    sensorManager.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
                } else {
                    if (accelSensor != null) {
                        sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
                    }
                    if (magSensor != null) {
                        sensorManager.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_UI)
                    }
                }
            }
        }

        onDispose {
            runCatching { sensorManager?.unregisterListener(listener) }
        }
    }

    val cardinalLabel = remember(azimuthDegrees) {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        dirs[((azimuthDegrees + 22.5f) / 45f).toInt() % 8]
    }
    val sortedPeers = remember(discoveredDevices) {
        discoveredDevices.sortedByDescending { it.rssi }
    }
    val radarAccent = MaterialTheme.colorScheme.primary
    val radarOutline = MaterialTheme.colorScheme.outline

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .testTag("offline_compass_radar_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Explore,
                        contentDescription = null,
                        tint = BrandTeal,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.compassRadarTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = strings.compassRadarSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.close)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Box(
                    modifier = Modifier.size(196.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val radius = size.minDimension / 2f - 10f
                        drawCircle(
                            color = radarAccent.copy(alpha = 0.14f),
                            radius = radius,
                            center = Offset(cx, cy),
                        )
                        listOf(0.35f, 0.68f, 1.0f).forEach { factor ->
                            drawCircle(
                                color = radarOutline.copy(alpha = 0.45f),
                                radius = radius * factor,
                                center = Offset(cx, cy),
                                style = Stroke(width = 2f),
                            )
                        }
                        // Compass needle pointing North relative to azimuth
                        val rad = Math.toRadians((-azimuthDegrees - 90.0))
                        val nx = cx + (radius * 0.78f * cos(rad)).toFloat()
                        val ny = cy + (radius * 0.78f * sin(rad)).toFloat()
                        drawLine(
                            color = radarAccent,
                            start = Offset(cx, cy),
                            end = Offset(nx, ny),
                            strokeWidth = 6f,
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            color = radarAccent,
                            radius = 8f,
                            center = Offset(cx, cy),
                        )
                        // Peer RSSI blips placed radially by estimated distance
                        sortedPeers.take(6).forEachIndexed { idx, peer ->
                            val meters = 10.0.pow((-59.0 - peer.rssi) / 24.0).coerceIn(0.5, 40.0)
                            val distFrac = (meters / 40.0).toFloat().coerceIn(0.18f, 0.92f)
                            val angle = Math.toRadians((idx * 60.0 + (peer.shortId.hashCode() % 45)).toDouble())
                            val px = cx + (radius * distFrac * cos(angle)).toFloat()
                            val py = cy + (radius * distFrac * sin(angle)).toFloat()
                            drawCircle(
                                color = EmeraldSuccess,
                                radius = 9f,
                                center = Offset(px, py),
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Text(
                            text = "${azimuthDegrees.roundToInt()}° $cardinalLabel",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (sortedPeers.isEmpty()) {
                    Text(
                        text = if (isScanning) "Scanning Wi-Fi & Hotspot signals..." else "Start Nearby Scan to measure signal distances.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sortedPeers.take(4).forEach { peer ->
                            val meters = 10.0.pow((-59.0 - peer.rssi) / 24.0).coerceIn(0.5, 50.0)
                            val metersText = ((meters * 10.0).roundToInt() / 10.0).toString()
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RssiSignalBars(rssi = peer.rssi)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = peer.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "~${metersText}m (${peer.rssi} dBm)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldSuccess,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
