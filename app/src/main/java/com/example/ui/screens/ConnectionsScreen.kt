package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.LocalHotspotInfo
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDirectState
import com.example.data.repository.UserProfile
import com.example.ui.theme.BriarSwitchGreen
import com.example.ui.theme.BriarWifiGreen
import com.example.ui.theme.ConnectionsSlateBar
import com.example.util.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionsScreen(
    userProfile: UserProfile,
    localWifiIp: String?,
    localHotspotInfo: LocalHotspotInfo,
    wifiDirectState: WifiDirectState,
    connectedPeers: List<ConnectedPeer>,
    hasHotspotPermissions: () -> Boolean,
    requiredHotspotPermissions: () -> List<String>,
    onToggleHotspotDirect: (Boolean) -> Unit,
    onToggleSameWifi: (Boolean) -> Unit,
    onStartAppHotspot: () -> Unit,
    onStopAppHotspot: () -> Unit,
    onCreateWifiDirectGroup: () -> Unit,
    onDisconnectWifiDirect: () -> Unit,
    onRefreshHardware: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showInfoDialog by remember { mutableStateOf(false) }

    val wifiSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onRefreshHardware()
    }

    val hotspotPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.all { it } || hasHotspotPermissions()) {
            onStartAppHotspot()
        }
    }

    LaunchedEffect(Unit) {
        onRefreshHardware()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshHardware()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hotspotDirectPeers = remember(connectedPeers, localHotspotInfo.isActive) {
        connectedPeers.filter {
            it.transportMedium == TransportMedium.WIFI_DIRECT ||
                (it.transportMedium == TransportMedium.WIFI_HOTSPOT &&
                    (localHotspotInfo.isActive || it.remoteIpAddress?.startsWith("192.168.43.") == true || it.remoteIpAddress?.startsWith("192.168.49.") == true))
        }
    }
    val sameWifiPeers = remember(connectedPeers, hotspotDirectPeers) {
        val hsIds = hotspotDirectPeers.map { it.deviceId }.toSet()
        connectedPeers.filter {
            it.transportMedium == TransportMedium.WIFI_HOTSPOT && it.deviceId !in hsIds
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .testTag("connections_screen"),
        topBar = {
            TopAppBar(
                modifier = Modifier
                    .background(ConnectionsSlateBar)
                    .statusBarsPadding(),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ConnectionsSlateBar,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("connections_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                title = {
                    Text(
                        text = strings.connectionsTitle,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    IconButton(
                        onClick = { showInfoDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("connections_info_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = strings.connectionsInfoTitle,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card 1: Hotspot / Wi-Fi Direct
            item {
                val hotspotEnabled = userProfile.allowHotspotDirectConnection
                val hotspotLinkLive = localHotspotInfo.isActive || wifiDirectState.isConnected || hotspotDirectPeers.isNotEmpty()
                val phoneStatusLine = when {
                    localHotspotInfo.isActive -> "${strings.connHotspotActive} (${localHotspotInfo.ssid.orEmpty()})"
                    wifiDirectState.isConnected -> strings.connP2pGroupReady
                    wifiDirectState.isP2pEnabled -> strings.connWifiReadyIdle
                    else -> strings.connWifiHardwareOff
                }
                val appStatusLine = when {
                    !hotspotEnabled -> strings.connDisabledInApp
                    hotspotDirectPeers.isNotEmpty() ->
                        "${strings.connNearTalkConnectedSuffix} ${hotspotDirectPeers.size} peer(s)"
                    localHotspotInfo.isActive ->
                        "${strings.connNearTalkActiveSuffix} App Hotspot (${localHotspotInfo.hostIpAddress.ifBlank { "192.168.43.1" }})"
                    wifiDirectState.isConnected ->
                        "${strings.connNearTalkActiveSuffix} Wi-Fi Direct"
                    else -> strings.connNearTalkWaitingSuffix
                }

                ConnectionTransportCard(
                    icon = Icons.Rounded.WifiTethering,
                    iconTint = if (hotspotEnabled && (hotspotLinkLive || wifiDirectState.isP2pEnabled)) BriarWifiGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    title = strings.connHotspotTitle,
                    description = strings.connHotspotDesc,
                    checked = hotspotEnabled,
                    switchTestTag = "conn_hotspot_switch",
                    cardTestTag = "conn_hotspot_card",
                    onCheckedChange = onToggleHotspotDirect,
                    statusHeading = strings.connStatusHeading,
                    statusBullets = listOf(phoneStatusLine, appStatusLine),
                    actionRow = if (hotspotEnabled) {
                        {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        if (localHotspotInfo.isActive) {
                                            onStopAppHotspot()
                                        } else if (hasHotspotPermissions()) {
                                            onStartAppHotspot()
                                        } else {
                                            hotspotPermLauncher.launch(requiredHotspotPermissions().toTypedArray())
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("conn_hotspot_toggle_btn"),
                                ) {
                                    Text(
                                        text = if (localHotspotInfo.isActive) "Stop Hotspot" else strings.connStartHotspot,
                                        maxLines = 1,
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (wifiDirectState.isConnected) {
                                            onDisconnectWifiDirect()
                                        } else if (hasHotspotPermissions()) {
                                            onCreateWifiDirectGroup()
                                        } else {
                                            hotspotPermLauncher.launch(requiredHotspotPermissions().toTypedArray())
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("conn_p2p_toggle_btn"),
                                ) {
                                    Text(
                                        text = if (wifiDirectState.isConnected) "Leave P2P" else strings.connStartP2p,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    } else null,
                )
            }

            // Card 2: Same Wi-Fi network
            item {
                val wifiEnabled = userProfile.allowWifiLanConnection
                val hasWifiIp = !localWifiIp.isNullOrBlank()
                val phoneStatusLine = if (hasWifiIp) {
                    strings.connWifiConnected
                } else {
                    strings.connWifiNotConnected
                }
                val appStatusLine = when {
                    !wifiEnabled -> strings.connDisabledInApp
                    sameWifiPeers.isNotEmpty() ->
                        "${strings.connNearTalkConnectedSuffix} ${sameWifiPeers.size} peer(s) on Wi-Fi"
                    hasWifiIp ->
                        "${strings.connNearTalkActiveSuffix} Wi-Fi ($localWifiIp)"
                    else -> strings.connWifiNotConnected
                }

                ConnectionTransportCard(
                    icon = Icons.Rounded.Wifi,
                    iconTint = if (wifiEnabled && hasWifiIp) BriarWifiGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    title = strings.connSameWifiTitle,
                    description = strings.connSameWifiDesc,
                    checked = wifiEnabled,
                    switchTestTag = "conn_wifi_switch",
                    cardTestTag = "conn_wifi_card",
                    onCheckedChange = onToggleSameWifi,
                    statusHeading = strings.connStatusHeading,
                    statusBullets = listOf(phoneStatusLine, appStatusLine),
                    actionRow = if (wifiEnabled && !hasWifiIp) {
                        {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        wifiSettingsLauncher.launch(Intent(Settings.ACTION_WIFI_SETTINGS))
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("conn_open_wifi_btn"),
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.connOpenWifiSettings)
                            }
                        }
                    } else null,
                )
            }
        }
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text(strings.connectionsInfoTitle, fontWeight = FontWeight.Bold) },
            text = { Text(strings.connectionsInfoBody, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text(strings.ok)
                }
            },
        )
    }
}

@Composable
private fun ConnectionTransportCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
    checked: Boolean,
    switchTestTag: String,
    cardTestTag: String,
    onCheckedChange: (Boolean) -> Unit,
    statusHeading: String,
    statusBullets: List<String>,
    actionRow: (@Composable () -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(cardTestTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.testTag(switchTestTag),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF1B5E20),
                        checkedTrackColor = BriarSwitchGreen,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                )
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = statusHeading,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                statusBullets.forEach { bullet ->
                    Text(
                        text = "• $bullet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (actionRow != null) {
                actionRow()
            }
        }
    }
}
