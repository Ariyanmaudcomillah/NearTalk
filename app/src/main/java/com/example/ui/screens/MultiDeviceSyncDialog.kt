package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.bluetooth.LocalHotspotInfo
import com.example.sync.MultiDeviceSyncStage
import com.example.sync.MultiDeviceSyncState
import com.example.sync.SyncProtocolCodec
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.Constants
import com.example.util.LocalAppStrings
import com.example.util.QrPairingUtils
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun MultiDeviceSyncDialog(
    syncState: MultiDeviceSyncState,
    localWifiIp: String?,
    localHotspotInfo: LocalHotspotInfo,
    onStartHostSession: () -> Unit,
    onRefreshHostQr: () -> Unit,
    onStartHotspot: () -> Unit,
    onConnectAndSync: (hostIp: String, port: Int, pin: String, applyPrefs: Boolean) -> Unit,
    onStopSync: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var hostIpInput by remember { mutableStateOf("") }
    var portInput by remember { mutableStateOf(Constants.MULTI_DEVICE_SYNC_TCP_PORT.toString()) }
    var pinInput by remember { mutableStateOf("") }
    var applyRemotePrefs by remember { mutableStateOf(true) }
    var showQrScanner by remember { mutableStateOf(false) }
    var qrDecodeError by remember { mutableStateOf<String?>(null) }

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPerm = granted
        if (granted) showQrScanner = true
    }

    LaunchedEffect(localWifiIp, localHotspotInfo.isActive) {
        if (syncState.stage == MultiDeviceSyncStage.HOST_WAITING) {
            onRefreshHostQr()
        }
    }

    Dialog(
        onDismissRequest = {
            onStopSync()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 18.dp, vertical = 20.dp)
                .testTag("multi_device_sync_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DevicesOther,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = strings.multiDeviceSyncTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            onStopSync()
                            onDismiss()
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.close,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.multiDeviceSyncSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            showQrScanner = false
                        },
                        text = { Text(strings.syncHostTab) },
                        icon = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
                        modifier = Modifier.testTag("sync_tab_host"),
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text(strings.syncJoinTab) },
                        icon = { Icon(Icons.Rounded.QrCodeScanner, contentDescription = null) },
                        modifier = Modifier.testTag("sync_tab_join"),
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Active progress / completion / error banner shared across tabs
                if (syncState.stage == MultiDeviceSyncStage.CONNECTING ||
                    syncState.stage == MultiDeviceSyncStage.VERIFYING_PIN ||
                    syncState.stage == MultiDeviceSyncStage.TRANSFERRING ||
                    syncState.stage == MultiDeviceSyncStage.MERGING
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = syncState.statusDetail.ifBlank { "Syncing..." },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { syncState.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                if (syncState.stage == MultiDeviceSyncStage.COMPLETED && syncState.summary != null) {
                    val s = syncState.summary
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmeraldSoft,
                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sync_completed_card"),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = syncState.statusDetail,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSuccess,
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "${strings.backupMessagesCountLabel}: +${s.addedMessages}  •  " +
                                    "${strings.backupContactsCountLabel}: +${s.addedDevices}  •  " +
                                    "${strings.backupGroupsCountLabel}: +${s.addedGroups}\n" +
                                    "${strings.backupTranscriptsCountLabel}: +${s.updatedTranscripts}  •  " +
                                    "${strings.backupCallsCountLabel}: +${s.addedCalls}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    onStopSync()
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text(strings.ok)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (syncState.stage == MultiDeviceSyncStage.ERROR && !syncState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CrimsonError.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = CrimsonError,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = syncState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = CrimsonError,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (selectedTab == 0) {
                    val activeIp = syncState.hostIp ?: localWifiIp
                    if (activeIp.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = strings.syncHostWifiNeeded,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = onStartHotspot,
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.WifiTethering, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(strings.syncStartHotspotLabel)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (localHotspotInfo.isActive && localHotspotInfo.ssid.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Hotspot: ${localHotspotInfo.ssid}  •  Pass: ${localHotspotInfo.passphrase}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (syncState.stage == MultiDeviceSyncStage.HOST_WAITING && syncState.pin.isNotBlank()) {
                        val qrBitmap = remember(syncState.qrPayload) {
                            if (syncState.qrPayload.isBlank()) {
                                null
                            } else {
                                QrPairingUtils.generateQrBitmap(syncState.qrPayload, 520)
                            }
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (qrBitmap != null) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "Multi-device sync QR code",
                                        modifier = Modifier
                                            .size(200.dp)
                                            .padding(10.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            Text(
                                text = "PIN: ${syncState.pin}",
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("sync_host_pin_text"),
                            )
                            if (!activeIp.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "$activeIp:${syncState.hostPort}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = onStopSync,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("sync_stop_host_button"),
                            ) {
                                Text(strings.syncStopHostButton)
                            }
                        }
                    } else if (syncState.stage != MultiDeviceSyncStage.COMPLETED) {
                        Button(
                            onClick = onStartHostSession,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sync_start_host_button"),
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.syncStartHostButton)
                        }
                    }
                } else {
                    if (showQrScanner) {
                        if (!hasCameraPerm) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp),
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Camera permission is used only to scan the Sync QR on your primary phone.",
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Text(strings.grant)
                                }
                            }
                        } else {
                            SyncQrScannerBox(
                                onDecoded = { raw ->
                                    val parsed = SyncProtocolCodec.parseQrPayload(raw)
                                    if (parsed != null) {
                                        showQrScanner = false
                                        qrDecodeError = null
                                        hostIpInput = parsed.hostAddress
                                        portInput = parsed.tcpPort.toString()
                                        pinInput = parsed.pin
                                        onConnectAndSync(
                                            parsed.hostAddress,
                                            parsed.tcpPort,
                                            parsed.pin,
                                            applyRemotePrefs,
                                        )
                                    } else {
                                        qrDecodeError = "Scanned QR is not a valid NEAR TALK Sync QR."
                                    }
                                },
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(
                                onClick = { showQrScanner = false },
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text(strings.cancel)
                            }
                        }
                        qrDecodeError?.takeIf { it.isNotBlank() }?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = CrimsonError,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    } else {
                        OutlinedButton(
                            onClick = {
                                if (hasCameraPerm) {
                                    showQrScanner = true
                                } else {
                                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sync_scan_qr_button"),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.syncScanQrButton)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    OutlinedTextField(
                        value = hostIpInput,
                        onValueChange = { hostIpInput = it },
                        label = { Text(strings.syncHostIpHint) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sync_host_ip_input"),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) portInput = it },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.38f),
                        )
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                            label = { Text(strings.syncPinHint) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier
                                .weight(0.62f)
                                .testTag("sync_pin_input"),
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.syncApplyPrefsToggle,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = applyRemotePrefs,
                            onCheckedChange = { applyRemotePrefs = it },
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        enabled = hostIpInput.isNotBlank() && SyncProtocolCodec.isValidPin(pinInput),
                        onClick = {
                            val parsedPort = portInput.toIntOrNull()?.takeIf { it in 1..65535 }
                                ?: Constants.MULTI_DEVICE_SYNC_TCP_PORT
                            onConnectAndSync(hostIpInput.trim(), parsedPort, pinInput.trim(), applyRemotePrefs)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sync_connect_now_button"),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.syncConnectAndSyncButton)
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncQrScannerBox(
    onDecoded: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDecoded by rememberUpdatedState(onDecoded)
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val hasEmitted = remember { AtomicBoolean(false) }

    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null

        providerFuture.addListener(
            {
                runCatching {
                    val camProvider = providerFuture.get()
                    provider = camProvider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { proxy ->
                        val text = QrPairingUtils.decodeQrFromImageProxy(proxy)
                        if (!text.isNullOrBlank() &&
                            SyncProtocolCodec.parseQrPayload(text) != null &&
                            hasEmitted.compareAndSet(false, true)
                        ) {
                            mainExecutor.execute { currentOnDecoded(text) }
                        }
                    }
                    camProvider.unbindAll()
                    camProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }
            },
            mainExecutor,
        )

        onDispose {
            runCatching { provider?.unbindAll() }
            executor.shutdown()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.1f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            border = BorderStroke(2.dp, Color.White.copy(alpha = 0.85f)),
            modifier = Modifier.size(165.dp),
        ) {}
    }
}
