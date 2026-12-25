package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.audio.ActiveCallInfo
import com.example.audio.CallState
import com.example.audio.VideoFilterMode
import com.example.bluetooth.TransportMedium
import com.example.ui.components.AvatarBadge
import com.example.ui.components.QualitySignalBars
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.BrandTealDark
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.DateTimeUtils
import com.example.util.LocalAppStrings
import java.util.concurrent.Executors
import kotlin.math.roundToInt

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun ActiveCallScreen(
    callInfo: ActiveCallInfo,
    micLevel: Float,
    remoteVideoFrame: Bitmap?,
    localFilteredFrame: Bitmap? = null,
    activeVideoFilter: VideoFilterMode = VideoFilterMode.ORIGINAL,
    isSystemPipMode: Boolean = false,
    onSelectVideoFilter: (VideoFilterMode) -> Unit = {},
    onMinimizeInApp: () -> Unit = {},
    onEnterSystemPip: () -> Unit = {},
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onAnalyzeFrame: (ImageProxy) -> Unit,
    onEndCall: () -> Unit,
    onDismissEnded: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val isEndedOrFailed = callInfo.callState == CallState.ENDED || callInfo.callState == CallState.FAILED

    BackHandler {
        if (isEndedOrFailed) {
            onDismissEnded()
        } else {
            onMinimizeInApp()
        }
    }

    val showVideoLayout = callInfo.isVideoCall && !isEndedOrFailed
    val context = LocalContext.current
    val hasCameraPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA,
    ) == PackageManager.PERMISSION_GRANTED
    val localCamActive = showVideoLayout && callInfo.isCameraEnabled && hasCameraPermission

    var isLocalMainScreen by remember(callInfo.callId) { mutableStateOf(false) }
    var showFilterStrip by remember(callInfo.callId) { mutableStateOf(false) }

    // Ultra-clean compact layout when Android enters system Picture-in-Picture mode
    if (isSystemPipMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(BrandTeal, BrandTealDark, Color(0xFF0B141A))))
                .testTag("system_pip_call_surface"),
            contentAlignment = Alignment.Center,
        ) {
            if (showVideoLayout && remoteVideoFrame != null) {
                Image(
                    bitmap = remoteVideoFrame.asImageBitmap(),
                    contentDescription = "Remote video in PiP",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(12.dp),
                ) {
                    AvatarBadge(
                        name = callInfo.remoteDisplayName.ifBlank { "NEAR TALK" },
                        imagePath = null,
                        size = 56.dp,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = callInfo.remoteDisplayName.ifBlank { "NEAR TALK" },
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
            ) {
                Text(
                    text = callStatusText(callInfo),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        return
    }

    // Keep single live CameraX PreviewView instance alive while swapping between full screen & draggable PiP
    val localCameraContent = remember(callInfo.callId) {
        movableContentOf { isFront: Boolean, filteredOverlay: Bitmap? ->
            Box(modifier = Modifier.fillMaxSize()) {
                LocalCameraPipPreview(
                    isFrontCamera = isFront,
                    onAnalyzeFrame = onAnalyzeFrame,
                    modifier = Modifier.fillMaxSize(),
                )
                if (filteredOverlay != null) {
                    Image(
                        bitmap = filteredOverlay.asImageBitmap(),
                        contentDescription = "Filtered local camera preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    val overlayBitmapForUi = if (activeVideoFilter == VideoFilterMode.ORIGINAL) null else localFilteredFrame

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BrandTeal, BrandTealDark, Color(0xFF0B141A))))
            .testTag("active_call_screen"),
    ) {
        val density = LocalDensity.current
        val pipWidthDp = 112.dp
        val pipHeightDp = 156.dp
        val pipWidthPx = with(density) { pipWidthDp.toPx() }
        val pipHeightPx = with(density) { pipHeightDp.toPx() }
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val containerHeightPx = with(density) { maxHeight.toPx() }
        val edgeMarginPx = with(density) { 16.dp.toPx() }
        val topMarginPx = with(density) { 52.dp.toPx() }
        val bottomMarginPx = with(density) { 180.dp.toPx() }

        val minX = edgeMarginPx
        val maxX = (containerWidthPx - pipWidthPx - edgeMarginPx).coerceAtLeast(minX)
        val minY = topMarginPx
        val maxY = (containerHeightPx - pipHeightPx - bottomMarginPx).coerceAtLeast(minY)

        var pipOffsetX by remember { mutableFloatStateOf(maxX) }
        var pipOffsetY by remember { mutableFloatStateOf(topMarginPx + 12f) }
        var initializedPosition by remember { mutableStateOf(false) }

        LaunchedEffect(containerWidthPx, containerHeightPx) {
            if (!initializedPosition) {
                pipOffsetX = maxX
                pipOffsetY = topMarginPx + 12f
                initializedPosition = true
            } else {
                pipOffsetX = pipOffsetX.coerceIn(minX, maxX)
                pipOffsetY = pipOffsetY.coerceIn(minY, maxY)
            }
        }

        // Main fullscreen video canvas (Remote by default, or Local Camera when user taps PiP to swap!)
        if (localCamActive && isLocalMainScreen) {
            localCameraContent(callInfo.isFrontCamera, overlayBitmapForUi)
        } else if (showVideoLayout && remoteVideoFrame != null) {
            Image(
                bitmap = remoteVideoFrame.asImageBitmap(),
                contentDescription = "Remote video stream",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (showVideoLayout && (remoteVideoFrame != null || isLocalMainScreen)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.55f),
                            0.28f to Color.Transparent,
                            0.65f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.72f),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(20.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar: link quality, minimize-in-app / system PiP buttons, and name/duration in video mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = if (showVideoLayout) 0.42f else 0.2f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QualitySignalBars(quality = callInfo.quality)
                            Spacer(modifier = Modifier.width(8.dp))
                            val mediumLabel = when (callInfo.transportMedium) {
                                TransportMedium.WIFI_HOTSPOT -> "Wi-Fi Hotspot"
                                TransportMedium.WIFI_DIRECT -> "Wi-Fi Direct"
                                TransportMedium.BLUETOOTH -> "Bluetooth"
                            }
                            val callBadge = if (callInfo.relayHops >= 2) {
                                if (callInfo.isVideoCall) "Mesh Relay (${callInfo.relayHops} hops) Video" else "Mesh Relay (${callInfo.relayHops} hops)"
                            } else {
                                if (callInfo.isVideoCall) "$mediumLabel Video" else "$mediumLabel Voice"
                            }
                            Text(
                                text = callBadge,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }

                    if (showVideoLayout) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = callInfo.remoteDisplayName.ifBlank { "NEAR TALK Contact" },
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = callStatusText(callInfo),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }

                if (!isEndedOrFailed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            onClick = onMinimizeInApp,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.35f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("call_minimize_inapp_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = strings.minimizeCallLabel,
                                    tint = Color.White,
                                )
                            }
                        }
                        Surface(
                            onClick = onEnterSystemPip,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.35f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("call_system_pip_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = strings.systemPipLabel,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Center Avatar + Status + Timer (when voice call OR waiting for remote video while remote is main)
            if (!showVideoLayout || (!isLocalMainScreen && remoteVideoFrame == null)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        val ringScale = 1f + (micLevel * 0.25f)
                        Box(
                            modifier = Modifier
                                .size((118 * ringScale).dp)
                                .background(Color.White.copy(alpha = 0.16f), CircleShape),
                        )
                        AvatarBadge(
                            name = callInfo.remoteDisplayName.ifBlank { "NEAR TALK" },
                            imagePath = null,
                            size = 110.dp,
                        )
                    }

                    if (!showVideoLayout) {
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = callInfo.remoteDisplayName.ifBlank { "NEAR TALK Contact" },
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = callStatusText(callInfo),
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = Color.White.copy(alpha = 0.92f),
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (callInfo.callState == CallState.ACTIVE) {
                                "Waiting for peer camera..."
                            } else {
                                callStatusText(callInfo)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(1.dp))
            }

            // Bottom Controls + Video Filter Strip
            if (isEndedOrFailed) {
                Button(
                    onClick = onDismissEnded,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = BrandTealDark,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 16.dp)
                        .testTag("dismiss_call_summary_button"),
                ) {
                    Text("Back to NEAR TALK", fontWeight = FontWeight.Bold)
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 16.dp),
                ) {
                    if (showVideoLayout && showFilterStrip) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp)
                                .testTag("video_filter_strip"),
                        ) {
                            items(VideoFilterMode.entries, key = { it.name }) { mode ->
                                val selected = activeVideoFilter == mode
                                Surface(
                                    onClick = { onSelectVideoFilter(mode) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) Color.White else Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) Color.White else Color.White.copy(alpha = 0.35f),
                                    ),
                                    modifier = Modifier
                                        .height(40.dp)
                                        .testTag("video_filter_chip_${mode.name}"),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                    ) {
                                        Text(
                                            text = filterLabel(mode, strings),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) BrandTealDark else Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val pillSize = if (callInfo.isVideoCall) 48.dp else 54.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CallControlPillButton(
                            icon = if (callInfo.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = if (callInfo.isMuted) "Unmute" else "Mute",
                            isActive = callInfo.isMuted,
                            onClick = onToggleMute,
                            testTag = "call_mute_button",
                            buttonSize = pillSize,
                        )

                        CallControlPillButton(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            label = "Speaker",
                            isActive = callInfo.isSpeakerOn,
                            onClick = onToggleSpeaker,
                            testTag = "call_speaker_button",
                            buttonSize = pillSize,
                        )

                        if (callInfo.isVideoCall) {
                            CallControlPillButton(
                                icon = if (callInfo.isCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                label = if (callInfo.isCameraEnabled) "Camera" else "Cam Off",
                                isActive = !callInfo.isCameraEnabled,
                                onClick = onToggleCamera,
                                testTag = "call_camera_button",
                                buttonSize = pillSize,
                            )

                            CallControlPillButton(
                                icon = Icons.Rounded.Cameraswitch,
                                label = "Flip",
                                isActive = false,
                                onClick = onFlipCamera,
                                testTag = "call_flip_camera_button",
                                buttonSize = pillSize,
                            )

                            CallControlPillButton(
                                icon = Icons.Rounded.AutoAwesome,
                                label = strings.videoFiltersLabel,
                                isActive = showFilterStrip || activeVideoFilter != VideoFilterMode.ORIGINAL,
                                onClick = { showFilterStrip = !showFilterStrip },
                                testTag = "call_filters_toggle_button",
                                buttonSize = pillSize,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    FloatingActionButton(
                        onClick = onEndCall,
                        shape = CircleShape,
                        containerColor = CrimsonError,
                        contentColor = Color.White,
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("end_call_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = "End call",
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            }
        }

        // Draggable & Tap-to-Swap Picture-in-Picture Floating Window
        if (localCamActive) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.78f)),
                shadowElevation = 10.dp,
                color = Color(0xFF0F2026),
                modifier = Modifier
                    .offset { IntOffset(pipOffsetX.roundToInt(), pipOffsetY.roundToInt()) }
                    .size(width = pipWidthDp, height = pipHeightDp)
                    .pointerInput(maxX, maxY) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            pipOffsetX = (pipOffsetX + dragAmount.x).coerceIn(minX, maxX)
                            pipOffsetY = (pipOffsetY + dragAmount.y).coerceIn(minY, maxY)
                        }
                    }
                    .clickable { isLocalMainScreen = !isLocalMainScreen }
                    .testTag("local_video_pip"),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!isLocalMainScreen) {
                        localCameraContent(callInfo.isFrontCamera, overlayBitmapForUi)
                    } else if (remoteVideoFrame != null) {
                        Image(
                            bitmap = remoteVideoFrame.asImageBitmap(),
                            contentDescription = "Remote peer video",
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

                    // Small swap indicator badge in bottom corner of PiP
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Swap full screen video",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun filterLabel(mode: VideoFilterMode, strings: com.example.util.AppStrings): String = when (mode) {
    VideoFilterMode.ORIGINAL -> strings.filterOriginal
    VideoFilterMode.BEAUTY -> strings.filterBeauty
    VideoFilterMode.GLOW -> strings.filterGlow
    VideoFilterMode.VIVID -> strings.filterVivid
    VideoFilterMode.BW -> strings.filterBw
    VideoFilterMode.WARM -> strings.filterWarm
    VideoFilterMode.COOL -> strings.filterCool
}

@Composable
private fun LocalCameraPipPreview(
    isFrontCamera: Boolean,
    onAnalyzeFrame: (ImageProxy) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnAnalyzeFrame by rememberUpdatedState(onAnalyzeFrame)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    DisposableEffect(lifecycleOwner, previewView, isFrontCamera) {
        val future = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null

        future.addListener({
            runCatching {
                val cameraProvider = future.get()
                provider = cameraProvider
                cameraProvider.unbindAll()

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(cameraExecutor) { imageProxy ->
                            currentOnAnalyzeFrame(imageProxy)
                        }
                    }
                val selector = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            }
        }, mainExecutor)

        onDispose {
            runCatching { provider?.unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

private fun callStatusText(callInfo: ActiveCallInfo): String = when (callInfo.callState) {
    CallState.OUTGOING -> "Calling..."
    CallState.CONNECTING -> if (callInfo.isVideoCall) "Connecting video..." else "Connecting audio..."
    CallState.ACTIVE -> DateTimeUtils.formatCallDuration(callInfo.durationSeconds)
    CallState.MUTED -> "Muted • ${DateTimeUtils.formatCallDuration(callInfo.durationSeconds)}"
    CallState.ENDING -> "Ending call..."
    CallState.ENDED -> callInfo.failureReason ?: "Call ended"
    CallState.FAILED -> callInfo.failureReason ?: "Call failed"
    else -> ""
}

@Composable
private fun CallControlPillButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    testTag: String,
    buttonSize: androidx.compose.ui.unit.Dp = 54.dp,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (isActive) Color.White else Color.White.copy(alpha = 0.22f),
            modifier = Modifier
                .size(buttonSize)
                .testTag(testTag),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isActive) BrandTealDark else Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
        )
    }
}
