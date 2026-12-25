package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.radar.RadarDistanceRange
import com.example.radar.RadarMath
import com.example.radar.RadarSignalTier
import com.example.ui.components.AvatarBadge
import com.example.ui.theme.NearTalkTheme
import com.example.ui.viewmodel.RadarPeerDot
import com.example.ui.viewmodel.RadarUiState
import com.example.util.AppStrings
import com.example.util.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// Dedicated dark navy-to-deep-blue radar palette (remains dark even in app Light Theme)
private val RadarBgCenter = Color(0xFF0E2954)
private val RadarBgMid = Color(0xFF071631)
private val RadarBgEdge = Color(0xFF030813)
private val RadarVignetteEdge = Color(0xCC01040B)
private val RadarRingCyan = Color(0xFF38BDF8)
private val RadarSweepBright = Color(0xFF22D3EE)
private val RadarCoreBlue = Color(0xFF3B82F6)
private val RadarTierStrong = Color(0xFF22C55E)
private val RadarTierMedium = Color(0xFFF59E0B)
private val RadarTierWeak = Color(0xFFEF4444)
private val RadarTierUnknown = Color(0xFF94A3B8)
private val RadarTrustedGold = Color(0xFFFACC15)

private data class RenderedDotState(
    val dot: RadarPeerDot,
    val ringFraction: Float,
    val alpha: Float,
)

@Composable
fun RadarScreen(
    uiState: RadarUiState,
    newDeviceEventSeq: Long,
    missingHotspotPermissions: () -> List<String>,
    onStartRadar: () -> Unit,
    onStopRadar: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onToggleBlipSound: () -> Unit,
    onStartHotspot: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenChat: (RadarPeerDot) -> Unit,
    onShareFiles: (RadarPeerDot) -> Unit,
    onStartCall: (RadarPeerDot) -> Unit,
    onFindFriend: (RadarPeerDot) -> Unit,
    onDismissBanner: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isLifecycleResumed by remember { mutableStateOf(true) }
    var selectedDotId by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        onRefreshPermissions()
        onStartRadar()
    }
    val wifiSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onRefreshPermissions()
        onStartRadar()
    }

    // Duty-cycled scanning runs only while RadarScreen is open and lifecycle-resumed
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isLifecycleResumed = true
                    onStartRadar()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isLifecycleResumed = false
                    onStopRadar()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onStartRadar()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onStopRadar()
        }
    }

    // Light haptic feedback when a genuinely new peer appears on the radar
    var lastHandledSeq by remember { mutableStateOf(newDeviceEventSeq) }
    LaunchedEffect(newDeviceEventSeq) {
        if (newDeviceEventSeq > lastHandledSeq) {
            lastHandledSeq = newDeviceEventSeq
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val selectedDot = remember(uiState.dots, selectedDotId) {
        selectedDotId?.let { id -> uiState.dots.firstOrNull { it.shortId == id } }
    }

    RadarScreenContent(
        uiState = uiState,
        isAnimationActive = isLifecycleResumed && (uiState.isScanning || uiState.isWifiReady),
        selectedDot = selectedDot,
        strings = strings,
        onSelectDot = { selectedDotId = it?.shortId },
        onToggleBlipSound = onToggleBlipSound,
        onRequestHotspotPermission = {
            val missing = missingHotspotPermissions()
            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing.toTypedArray())
            } else {
                onRefreshPermissions()
            }
        },
        onStartHotspot = {
            if (uiState.hasHotspotPermission) {
                onStartHotspot()
            } else {
                val missing = missingHotspotPermissions()
                if (missing.isNotEmpty()) {
                    permissionLauncher.launch(missing.toTypedArray())
                } else {
                    onStartHotspot()
                }
            }
        },
        onOpenWifiSettings = {
            runCatching { wifiSettingsLauncher.launch(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        },
        onOpenQrScanner = onOpenQrScanner,
        onOpenChat = { dot ->
            selectedDotId = null
            onOpenChat(dot)
        },
        onShareFiles = { dot ->
            selectedDotId = null
            onShareFiles(dot)
        },
        onStartCall = { dot ->
            selectedDotId = null
            onStartCall(dot)
        },
        onFindFriend = { dot ->
            selectedDotId = null
            onFindFriend(dot)
        },
        onDismissBanner = onDismissBanner,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadarScreenContent(
    uiState: RadarUiState,
    isAnimationActive: Boolean,
    selectedDot: RadarPeerDot?,
    strings: AppStrings,
    onSelectDot: (RadarPeerDot?) -> Unit,
    onToggleBlipSound: () -> Unit,
    onRequestHotspotPermission: () -> Unit,
    onStartHotspot: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenChat: (RadarPeerDot) -> Unit,
    onShareFiles: (RadarPeerDot) -> Unit,
    onStartCall: (RadarPeerDot) -> Unit,
    onFindFriend: (RadarPeerDot) -> Unit,
    onDismissBanner: () -> Unit,
    onBack: () -> Unit,
) {
    val sweepAnim = remember { Animatable(0f) }
    val corePulseAnim = remember { Animatable(0f) }

    // Smooth ~3.0s sweep rotation and 2.0s center pulse, paused immediately when screen is invisible
    LaunchedEffect(isAnimationActive) {
        if (isAnimationActive) {
            val start = sweepAnim.value % 360f
            sweepAnim.snapTo(start)
            sweepAnim.animateTo(
                targetValue = start + 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 3000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        } else {
            sweepAnim.stop()
        }
    }

    LaunchedEffect(isAnimationActive) {
        if (isAnimationActive) {
            corePulseAnim.snapTo(0f)
            corePulseAnim.animateTo(
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        } else {
            corePulseAnim.stop()
        }
    }

    // Spring-animated radial positions + fade opacity per dot (keyed by shortId so dots never jump)
    val animatedDots = uiState.dots.map { dot ->
        key(dot.shortId) {
            val animFraction by animateFloatAsState(
                targetValue = dot.ringFraction,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessLow,
                ),
                label = "dot_radius_${dot.shortId}",
            )
            val animAlpha by animateFloatAsState(
                targetValue = dot.alpha,
                animationSpec = tween(durationMillis = 450),
                label = "dot_alpha_${dot.shortId}",
            )
            RenderedDotState(
                dot = dot,
                ringFraction = animFraction,
                alpha = animAlpha,
            )
        }
    }

    // Decode saved avatar bitmaps off the UI thread and cache per path
    val avatarBitmaps = remember { mutableStateMapOf<String, ImageBitmap>() }
    val avatarPaths = remember(uiState.dots) {
        uiState.dots.mapNotNull { it.avatarPath }.distinct()
    }
    LaunchedEffect(avatarPaths) {
        avatarPaths.forEach { path ->
            if (!avatarBitmaps.containsKey(path)) {
                val bmp = withContext(Dispatchers.IO) { decodeThumbBitmap(path) }
                if (bmp != null) {
                    avatarBitmaps[path] = bmp
                }
            }
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val ringLabels = remember { listOf("5 m", "10 m", "20 m", "30 m") }
    val ringLabelLayouts = remember(textMeasurer) {
        ringLabels.map { label ->
            textMeasurer.measure(
                text = label,
                style = TextStyle(
                    color = RadarRingCyan.copy(alpha = 0.72f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }
    }
    val compassLabels = remember(textMeasurer) {
        listOf("N", "E", "S", "W").map { cardinal ->
            textMeasurer.measure(
                text = cardinal,
                style = TextStyle(
                    color = RadarRingCyan.copy(alpha = 0.55f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
    }
    val dotNameLayouts = remember(animatedDots.map { it.dot.shortId to it.dot.displayName }, textMeasurer) {
        animatedDots.associate { item ->
            item.dot.shortId to textMeasurer.measure(
                text = item.dot.displayName.take(12),
                style = TextStyle(
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
            )
        }
    }
    val dotInitialLayouts = remember(animatedDots.map { it.dot.shortId to it.dot.displayName }, textMeasurer) {
        animatedDots.associate { item ->
            val initials = item.dot.displayName.trim()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { "NT" }
            item.dot.shortId to textMeasurer.measure(
                text = initials,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }

    val density = LocalDensity.current
    val dotRadiusPx = with(density) { 17.dp.toPx() }
    val hitSlopPx = with(density) { 28.dp.toPx() }
    var lastCanvasSize by remember { mutableStateOf(Size.Zero) }

    Scaffold(
        containerColor = RadarBgEdge,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to RadarBgCenter,
                            0.55f to RadarBgMid,
                            1.0f to RadarBgEdge,
                        ),
                    ),
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("radar_screen"),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("radar_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strings.radarTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (uiState.isScanning) {
                                    RadarSweepBright.copy(alpha = 0.18f)
                                } else {
                                    Color.White.copy(alpha = 0.12f)
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (uiState.isScanning) {
                                        RadarSweepBright.copy(alpha = 0.55f)
                                    } else {
                                        Color.White.copy(alpha = 0.25f)
                                    },
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (uiState.isScanning) RadarTierStrong else RadarTierMedium,
                                            ),
                                    )
                                    Text(
                                        text = if (uiState.isScanning) {
                                            "${strings.radarScanningStatus} • ${animatedDots.size}"
                                        } else {
                                            "${strings.radarPausedStatus} • ${animatedDots.size}"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.testTag("radar_status_badge"),
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onToggleBlipSound,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("radar_sound_toggle"),
                    ) {
                        Icon(
                            imageVector = if (uiState.blipSoundEnabled) {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            },
                            contentDescription = if (uiState.blipSoundEnabled) {
                                strings.radarSoundOn
                            } else {
                                strings.radarSoundOff
                            },
                            tint = if (uiState.blipSoundEnabled) RadarSweepBright else Color.White.copy(alpha = 0.6f),
                        )
                    }
                }

                // Wi-Fi / Hotspot Readiness Banners
                if (!uiState.hasHotspotPermission) {
                    RadarInfoActionCard(
                        icon = Icons.Rounded.WifiTethering,
                        title = strings.radarPermissionTitle,
                        description = strings.radarPermissionDesc,
                        actionLabel = strings.grant,
                        onAction = onRequestHotspotPermission,
                        testTag = "radar_permission_card",
                    )
                } else if (!uiState.isWifiReady) {
                    RadarInfoActionCard(
                        icon = Icons.Rounded.WifiTethering,
                        title = strings.shareWifiDisabledTitle,
                        description = strings.shareWifiDisabledDesc,
                        actionLabel = strings.openSettingsLabel,
                        onAction = onOpenWifiSettings,
                        testTag = "radar_wifi_off_card",
                    )
                }

                AnimatedVisibility(
                    visible = !uiState.statusBanner.isNullOrBlank(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = RadarBgMid.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, RadarRingCyan.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = uiState.statusBanner.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissBanner) {
                                Text(strings.ok, color = RadarSweepBright)
                            }
                        }
                    }
                }

                // Radar Centerpiece Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .pointerInput(animatedDots) {
                                detectTapGestures { tapOffset ->
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    val cx = w / 2f
                                    val cy = h / 2f
                                    val maxR = (minOf(w, h) / 2f) * 0.88f

                                    val hit = animatedDots.minByOrNull { item ->
                                        val rad = Math.toRadians(item.dot.angleDeg.toDouble())
                                        val dist = maxR * item.ringFraction
                                        val dx = cx + (dist * cos(rad)).toFloat() - tapOffset.x
                                        val dy = cy + (dist * sin(rad)).toFloat() - tapOffset.y
                                        hypot(dx, dy)
                                    }
                                    if (hit != null) {
                                        val rad = Math.toRadians(hit.dot.angleDeg.toDouble())
                                        val dist = maxR * hit.ringFraction
                                        val dx = cx + (dist * cos(rad)).toFloat() - tapOffset.x
                                        val dy = cy + (dist * sin(rad)).toFloat() - tapOffset.y
                                        if (hypot(dx, dy) <= (dotRadiusPx + hitSlopPx)) {
                                            onSelectDot(hit.dot)
                                        }
                                    }
                                }
                            }
                            .drawWithCache {
                                lastCanvasSize = size
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val center = Offset(cx, cy)
                                val maxR = (size.minDimension / 2f) * 0.88f

                                val discBgBrush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color(0xFF103063),
                                        0.58f to Color(0xFF091B3B),
                                        0.88f to Color(0xFF040D1E),
                                        1.0f to RadarVignetteEdge,
                                    ),
                                    center = center,
                                    radius = maxR * 1.12f,
                                )
                                val sweepBrush = Brush.sweepGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.Transparent,
                                        0.73f to Color.Transparent,
                                        0.80f to RadarRingCyan.copy(alpha = 0.05f),
                                        0.94f to RadarSweepBright.copy(alpha = 0.22f),
                                        1.00f to RadarSweepBright.copy(alpha = 0.44f),
                                    ),
                                    center = center,
                                )
                                val ringFractions = floatArrayOf(0.28f, 0.52f, 0.76f, 0.96f)
                                val ringStrokeThin = Stroke(width = 1.4.dp.toPx())
                                val ringGlowStroke = Stroke(width = 5.dp.toPx())
                                val dotRingStroke = Stroke(width = 2.6.dp.toPx())
                                val pingStroke = Stroke(width = 2.dp.toPx())
                                val crosshairColor = RadarRingCyan.copy(alpha = 0.14f)
                                val minorTickColor = RadarRingCyan.copy(alpha = 0.28f)
                                val majorTickColor = RadarRingCyan.copy(alpha = 0.62f)
                                val coreGlowColor = RadarCoreBlue.copy(alpha = 0.38f)

                                val tickStartsX = FloatArray(72)
                                val tickStartsY = FloatArray(72)
                                val tickEndsX = FloatArray(72)
                                val tickEndsY = FloatArray(72)
                                val outerTickR = maxR * 0.985f
                                for (i in 0 until 72) {
                                    val deg = i * 5.0
                                    val rad = Math.toRadians(deg)
                                    val len = if (i % 6 == 0) 9.dp.toPx() else 4.dp.toPx()
                                    val cosA = cos(rad).toFloat()
                                    val sinA = sin(rad).toFloat()
                                    tickStartsX[i] = cx + (outerTickR - len) * cosA
                                    tickStartsY[i] = cy + (outerTickR - len) * sinA
                                    tickEndsX[i] = cx + outerTickR * cosA
                                    tickEndsY[i] = cy + outerTickR * sinA
                                }

                                val clipCirclePath = Path()
                                val starPath = Path()

                                onDrawBehind {
                                    // 1. Dark navy disc + vignette
                                    drawCircle(
                                        brush = discBgBrush,
                                        radius = maxR * 1.1f,
                                        center = center,
                                    )

                                    // 2. Faint crosshair lines (0/90 and 45/135)
                                    drawLine(
                                        color = crosshairColor,
                                        start = Offset(cx - maxR * 0.96f, cy),
                                        end = Offset(cx + maxR * 0.96f, cy),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                    drawLine(
                                        color = crosshairColor,
                                        start = Offset(cx, cy - maxR * 0.96f),
                                        end = Offset(cx, cy + maxR * 0.96f),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                    val diagOffset = maxR * 0.96f * 0.7071f
                                    drawLine(
                                        color = crosshairColor.copy(alpha = 0.08f),
                                        start = Offset(cx - diagOffset, cy - diagOffset),
                                        end = Offset(cx + diagOffset, cy + diagOffset),
                                        strokeWidth = 0.8.dp.toPx(),
                                    )
                                    drawLine(
                                        color = crosshairColor.copy(alpha = 0.08f),
                                        start = Offset(cx - diagOffset, cy + diagOffset),
                                        end = Offset(cx + diagOffset, cy - diagOffset),
                                        strokeWidth = 0.8.dp.toPx(),
                                    )

                                    // 3. 4 concentric glowing range rings + distance labels
                                    for (idx in ringFractions.indices) {
                                        val r = maxR * ringFractions[idx]
                                        drawCircle(
                                            color = RadarRingCyan.copy(alpha = 0.12f),
                                            radius = r,
                                            center = center,
                                            style = ringGlowStroke,
                                        )
                                        drawCircle(
                                            color = RadarRingCyan.copy(alpha = if (idx == 3) 0.55f else 0.34f),
                                            radius = r,
                                            center = center,
                                            style = ringStrokeThin,
                                        )
                                        val labelLayout = ringLabelLayouts[idx]
                                        drawText(
                                            textLayoutResult = labelLayout,
                                            topLeft = Offset(
                                                x = cx + 6.dp.toPx(),
                                                y = cy - r + 4.dp.toPx(),
                                            ),
                                        )
                                    }

                                    // 4. Outer compass tick marks (72 ticks, every 30° major)
                                    for (i in 0 until 72) {
                                        val isMajor = i % 6 == 0
                                        drawLine(
                                            color = if (isMajor) majorTickColor else minorTickColor,
                                            start = Offset(tickStartsX[i], tickStartsY[i]),
                                            end = Offset(tickEndsX[i], tickEndsY[i]),
                                            strokeWidth = if (isMajor) 1.6.dp.toPx() else 1.dp.toPx(),
                                            cap = StrokeCap.Round,
                                        )
                                    }

                                    // Cardinal letters just outside outer ring
                                    val cardinalR = maxR * 1.035f
                                    val nLayout = compassLabels[0]
                                    drawText(
                                        nLayout,
                                        topLeft = Offset(cx - nLayout.size.width / 2f, cy - cardinalR - nLayout.size.height / 2f),
                                    )
                                    val eLayout = compassLabels[1]
                                    drawText(
                                        eLayout,
                                        topLeft = Offset(cx + cardinalR - eLayout.size.width / 2f, cy - eLayout.size.height / 2f),
                                    )
                                    val sLayout = compassLabels[2]
                                    drawText(
                                        sLayout,
                                        topLeft = Offset(cx - sLayout.size.width / 2f, cy + cardinalR - sLayout.size.height / 2f),
                                    )
                                    val wLayout = compassLabels[3]
                                    drawText(
                                        wLayout,
                                        topLeft = Offset(cx - cardinalR - wLayout.size.width / 2f, cy - wLayout.size.height / 2f),
                                    )

                                    // 5. Rotating sweep beam (cached brush rotated around center)
                                    val currentSweep = sweepAnim.value % 360f
                                    if (isAnimationActive || uiState.isScanning) {
                                        // SweepGradient 0 deg points right (3 o'clock), trail trails clockwise behind leading edge:
                                        // Rotate by currentSweep - 90 if desired or keep 0 deg = right; here leading edge at currentSweep!
                                        // Note: sweepGradient 0.0 -> 0.25 goes clockwise from angle 0, so to have leading edge at currentSweep
                                        // and trail BEHIND it (smaller angles), we rotate by (currentSweep - 90f)? Wait:
                                        // Let's draw trail behind by negating or placing leading edge at 0.25f! Better: rotate(currentSweep)
                                        // and mirror stops OR simpler: use angle-matching sweep:
                                        // At rotation = (currentSweep - 0f), 0.00f is at currentSweep and 0.20f is +72 deg ahead,
                                        // so let's rotate by (currentSweep - 0f) with stops reversed OR rotate(currentSweep - 90f):
                                        // Actually if stop 0.74f -> transparent, 0.80f -> 0.05, 0.94f -> 0.22, 1.00f -> 0.42 bright edge:
                                        // Then 1.00f IS at currentSweep (leading edge) and 0.74f..1.00f trails behind (counter-clockwise from leading edge)!
                                        rotate(degrees = currentSweep, pivot = center) {
                                            drawCircle(
                                                brush = sweepBrush,
                                                radius = maxR * 0.96f,
                                                center = center,
                                            )
                                            drawLine(
                                                color = RadarSweepBright.copy(alpha = 0.88f),
                                                start = center,
                                                end = Offset(cx + maxR * 0.96f, cy),
                                                strokeWidth = 2.2.dp.toPx(),
                                                cap = StrokeCap.Round,
                                            )
                                        }
                                    }

                                    // 6. User's own position: pulsing blue core at the center
                                    val pulse = corePulseAnim.value
                                    drawCircle(
                                        color = RadarCoreBlue.copy(alpha = (1f - pulse) * 0.45f),
                                        radius = 10.dp.toPx() + pulse * 20.dp.toPx(),
                                        center = center,
                                    )
                                    drawCircle(
                                        color = coreGlowColor,
                                        radius = 12.dp.toPx(),
                                        center = center,
                                    )
                                    drawCircle(
                                        color = RadarCoreBlue,
                                        radius = 7.dp.toPx(),
                                        center = center,
                                    )
                                    drawCircle(
                                        color = Color.White,
                                        radius = 2.8.dp.toPx(),
                                        center = center,
                                    )

                                    // 7. Peer dots with sweep-hit ripple ping, glow, avatar/initials, colored/gray ring, trusted star, label
                                    for (item in animatedDots) {
                                        val dot = item.dot
                                        val baseAlpha = item.alpha
                                        if (baseAlpha <= 0.01f) continue

                                        val rad = Math.toRadians(dot.angleDeg.toDouble())
                                        val dist = maxR * item.ringFraction
                                        val dx = cx + (dist * cos(rad)).toFloat()
                                        val dy = cy + (dist * sin(rad)).toFloat()
                                        val dotCenter = Offset(dx, dy)

                                        val (sweepGlow, pingProgress) = RadarMath.sweepHitState(
                                            sweepAngleDeg = currentSweep,
                                            dotAngleDeg = dot.angleDeg,
                                        )
                                        val effectiveAlpha = (baseAlpha * (0.45f + 0.55f * sweepGlow)).coerceIn(0f, 1f)

                                        val tierColor = when {
                                            !dot.isKnownDevice && !dot.isTrusted -> RadarTierUnknown
                                            dot.signalTier == RadarSignalTier.STRONG -> RadarTierStrong
                                            dot.signalTier == RadarSignalTier.MEDIUM -> RadarTierMedium
                                            else -> RadarTierWeak
                                        }

                                        // Ripple "ping" pulse when sweep beam passes dot
                                        if (pingProgress >= 0f && isAnimationActive) {
                                            val rippleRadius = dotRadiusPx * (1.1f + pingProgress * 1.45f)
                                            val rippleAlpha = ((1f - pingProgress) * 0.72f * baseAlpha).coerceIn(0f, 1f)
                                            drawCircle(
                                                color = tierColor.copy(alpha = rippleAlpha),
                                                radius = rippleRadius,
                                                center = dotCenter,
                                                style = pingStroke,
                                            )
                                        }

                                        // Soft glow halo behind dot
                                        drawCircle(
                                            color = tierColor.copy(alpha = 0.28f * effectiveAlpha),
                                            radius = dotRadiusPx * 1.42f,
                                            center = dotCenter,
                                        )

                                        // Avatar fill (photo or colored initials circle)
                                        val bmp = dot.avatarPath?.let { avatarBitmaps[it] }
                                        if (bmp != null) {
                                            clipCirclePath.reset()
                                            clipCirclePath.addOval(
                                                androidx.compose.ui.geometry.Rect(
                                                    left = dx - dotRadiusPx,
                                                    top = dy - dotRadiusPx,
                                                    right = dx + dotRadiusPx,
                                                    bottom = dy + dotRadiusPx,
                                                ),
                                            )
                                            clipPath(clipCirclePath) {
                                                drawImage(
                                                    image = bmp,
                                                    dstOffset = IntOffset(
                                                        (dx - dotRadiusPx).roundToInt(),
                                                        (dy - dotRadiusPx).roundToInt(),
                                                    ),
                                                    dstSize = IntSize(
                                                        (dotRadiusPx * 2f).roundToInt(),
                                                        (dotRadiusPx * 2f).roundToInt(),
                                                    ),
                                                    alpha = effectiveAlpha,
                                                )
                                            }
                                        } else {
                                            drawCircle(
                                                color = Color(0xFF132D5E).copy(alpha = effectiveAlpha),
                                                radius = dotRadiusPx,
                                                center = dotCenter,
                                            )
                                            dotInitialLayouts[dot.shortId]?.let { initialsLayout ->
                                                drawText(
                                                    textLayoutResult = initialsLayout,
                                                    topLeft = Offset(
                                                        dx - initialsLayout.size.width / 2f,
                                                        dy - initialsLayout.size.height / 2f,
                                                    ),
                                                    alpha = effectiveAlpha,
                                                )
                                            }
                                        }

                                        // Outer signal-tier (or gray for unknown) ring
                                        drawCircle(
                                            color = tierColor.copy(alpha = effectiveAlpha),
                                            radius = dotRadiusPx,
                                            center = dotCenter,
                                            style = dotRingStroke,
                                        )

                                        // Trusted friend star badge at top-right of dot
                                        if (dot.isTrusted) {
                                            val starCx = dx + dotRadiusPx * 0.72f
                                            val starCy = dy - dotRadiusPx * 0.72f
                                            val badgeR = 7.dp.toPx()
                                            drawCircle(
                                                color = RadarBgEdge.copy(alpha = effectiveAlpha),
                                                radius = badgeR,
                                                center = Offset(starCx, starCy),
                                            )
                                            buildStarPath(
                                                path = starPath,
                                                cx = starCx,
                                                cy = starCy,
                                                outerR = badgeR * 0.78f,
                                                innerR = badgeR * 0.36f,
                                            )
                                            drawPath(
                                                path = starPath,
                                                color = RadarTrustedGold.copy(alpha = effectiveAlpha),
                                            )
                                        }

                                        // Small name label under the dot
                                        dotNameLayouts[dot.shortId]?.let { nameLayout ->
                                            drawText(
                                                textLayoutResult = nameLayout,
                                                topLeft = Offset(
                                                    dx - nameLayout.size.width / 2f,
                                                    dy + dotRadiusPx + 4.dp.toPx(),
                                                ),
                                                alpha = effectiveAlpha,
                                            )
                                        }
                                    }
                                }
                            },
                    )
                }

                // Empty state message (radar keeps sweeping!) + Accuracy note
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (animatedDots.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .testTag("radar_empty_state"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Radar,
                                contentDescription = null,
                                tint = RadarSweepBright,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = strings.radarEmptyTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onStartHotspot,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = RadarSweepBright.copy(alpha = 0.2f),
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("radar_start_hotspot_button"),
                            ) {
                                Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (uiState.localHotspotActive) strings.connHotspotActive else strings.connStartHotspot,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenQrScanner,
                                border = BorderStroke(1.dp, RadarRingCyan.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("radar_scan_qr_button"),
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.shareQrPairButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    // Signal legend + accuracy note
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        RadarLegendChip(color = RadarTierStrong, label = strings.radarSignalStrong)
                        RadarLegendChip(color = RadarTierMedium, label = strings.radarSignalMedium)
                        RadarLegendChip(color = RadarTierWeak, label = strings.radarSignalWeak)
                    }

                    Text(
                        text = strings.radarAccuracyNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("radar_accuracy_note"),
                    )
                }
            }
        }
    }

    // Bottom card when tapping a dot
    if (selectedDot != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { onSelectDot(null) },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.testTag("radar_dot_bottom_card"),
        ) {
            RadarPeerDetailSheetContent(
                dot = selectedDot,
                strings = strings,
                onChat = { onOpenChat(selectedDot) },
                onShare = { onShareFiles(selectedDot) },
                onCall = { onStartCall(selectedDot) },
                onFind = { onFindFriend(selectedDot) },
            )
        }
    }
}

@Composable
private fun RadarInfoActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = RadarBgMid.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, RadarRingCyan.copy(alpha = 0.45f)),
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = RadarSweepBright.copy(alpha = 0.16f),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = RadarSweepBright,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RadarSweepBright,
                    contentColor = RadarBgEdge,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.height(48.dp),
            ) {
                Text(actionLabel, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RadarLegendChip(
    color: Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

@Composable
private fun RadarPeerDetailSheetContent(
    dot: RadarPeerDot,
    strings: AppStrings,
    onChat: () -> Unit,
    onShare: () -> Unit,
    onCall: () -> Unit,
    onFind: () -> Unit,
) {
    val signalColor = when (dot.signalTier) {
        RadarSignalTier.STRONG -> RadarTierStrong
        RadarSignalTier.MEDIUM -> RadarTierMedium
        RadarSignalTier.WEAK -> RadarTierWeak
    }
    val signalLabel = when (dot.signalTier) {
        RadarSignalTier.STRONG -> strings.radarSignalStrong
        RadarSignalTier.MEDIUM -> strings.radarSignalMedium
        RadarSignalTier.WEAK -> strings.radarSignalWeak
    }
    val distanceText = when (dot.distanceRange) {
        RadarDistanceRange.ABOUT_1_2M -> strings.radarDist1to2m
        RadarDistanceRange.ABOUT_2_5M -> strings.radarDist2to5m
        RadarDistanceRange.ABOUT_5_10M -> strings.radarDist5to10m
        RadarDistanceRange.ABOUT_10_20M -> strings.radarDist10to20m
        RadarDistanceRange.ABOUT_20_PLUS_M -> strings.radarDist20plusM
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AvatarBadge(
                name = dot.displayName,
                imagePath = dot.avatarPath,
                size = 56.dp,
                isOnline = dot.isConnected,
                isTrusted = dot.isTrusted,
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = dot.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (dot.isTrusted) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = strings.radarTrustedFriend,
                            tint = RadarTrustedGold,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                val sourceLabel = when (dot.transportSource) {
                    com.example.ui.viewmodel.RadarTransportSource.CONNECTED -> "Connected • Wi-Fi"
                    com.example.ui.viewmodel.RadarTransportSource.WIFI_LAN -> "Wi-Fi / Hotspot"
                    com.example.ui.viewmodel.RadarTransportSource.WIFI_DIRECT -> "Wi-Fi Direct"
                    com.example.ui.viewmodel.RadarTransportSource.BLE -> "Wi-Fi / Hotspot"
                }
                val subLabel = if (dot.isTrusted) {
                    "${strings.radarTrustedFriend} • $sourceLabel"
                } else if (dot.isKnownDevice) {
                    "${dot.shortId} • $sourceLabel"
                } else {
                    "${strings.radarUnknownDevice} • $sourceLabel"
                }
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = signalColor.copy(alpha = 0.14f),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SignalCellularAlt,
                        contentDescription = null,
                        tint = signalColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = signalLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = signalColor,
                        )
                        Text(
                            text = "${dot.rssi} dBm",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = distanceText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Text(
            text = strings.radarAccuracyNote,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onChat,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("radar_sheet_chat_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.chatLabel, maxLines = 1)
            }

            FilledTonalButton(
                onClick = onShare,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("radar_sheet_share_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.fastShare, maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(
                onClick = onCall,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("radar_sheet_call_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.radarCallLabel, maxLines = 1)
            }

            OutlinedButton(
                onClick = onFind,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("radar_sheet_find_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.radarFindLabel, maxLines = 1)
            }
        }
    }
}

private fun buildStarPath(
    path: Path,
    cx: Float,
    cy: Float,
    outerR: Float,
    innerR: Float,
) {
    path.reset()
    val startDeg = -90.0
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerR else innerR
        val angle = Math.toRadians(startDeg + i * 36.0)
        val x = cx + (r * cos(angle)).toFloat()
        val y = cy + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

private fun decodeThumbBitmap(path: String): ImageBitmap? {
    val file = File(path)
    if (!file.exists()) return null
    return runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        val maxSide = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
        val sample = (maxSide / 128).coerceAtLeast(1)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        val scaled = Bitmap.createScaledBitmap(raw, 96, 96, true)
        if (scaled !== raw) raw.recycle()
        scaled.asImageBitmap()
    }.getOrNull()
}

@Preview(showBackground = true)
@Composable
private fun RadarScreenPreviewWithDots() {
    val now = 1_000_000L
    val sampleDots = listOf(
        RadarPeerDot(
            shortId = "A1B2C3D4",
            matchedDeviceId = "peer-1",
            displayName = "Rafi",
            avatarPath = null,
            rssi = -56,
            estimatedMeters = 2.0f,
            distanceRange = RadarDistanceRange.ABOUT_1_2M,
            signalTier = RadarSignalTier.STRONG,
            angleDeg = 42f,
            ringFraction = 0.24f,
            alpha = 1f,
            lastSeenAt = now,
            isTrusted = true,
            isKnownDevice = true,
            isConnected = true,
        ),
        RadarPeerDot(
            shortId = "E5F6G7H8",
            matchedDeviceId = "peer-2",
            displayName = "Nadia",
            avatarPath = null,
            rssi = -74,
            estimatedMeters = 7.5f,
            distanceRange = RadarDistanceRange.ABOUT_5_10M,
            signalTier = RadarSignalTier.MEDIUM,
            angleDeg = 165f,
            ringFraction = 0.44f,
            alpha = 0.92f,
            lastSeenAt = now,
            isTrusted = false,
            isKnownDevice = true,
            isConnected = false,
        ),
        RadarPeerDot(
            shortId = "U9V8W7X6",
            matchedDeviceId = null,
            displayName = "Nearby Phone",
            avatarPath = null,
            rssi = -88,
            estimatedMeters = 18.0f,
            distanceRange = RadarDistanceRange.ABOUT_10_20M,
            signalTier = RadarSignalTier.WEAK,
            angleDeg = 285f,
            ringFraction = 0.72f,
            alpha = 0.78f,
            lastSeenAt = now,
            isTrusted = false,
            isKnownDevice = false,
            isConnected = false,
        ),
    )
    NearTalkTheme {
        RadarScreenContent(
            uiState = RadarUiState(
                isScanning = true,
                isWifiReady = true,
                dots = sampleDots,
            ),
            isAnimationActive = false,
            selectedDot = null,
            strings = LocalAppStrings.current,
            onSelectDot = {},
            onToggleBlipSound = {},
            onRequestHotspotPermission = {},
            onStartHotspot = {},
            onOpenWifiSettings = {},
            onOpenQrScanner = {},
            onOpenChat = {},
            onShareFiles = {},
            onStartCall = {},
            onFindFriend = {},
            onDismissBanner = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RadarScreenPreviewEmpty() {
    NearTalkTheme {
        RadarScreenContent(
            uiState = RadarUiState(
                isScanning = true,
                isWifiReady = true,
                dots = emptyList(),
            ),
            isAnimationActive = false,
            selectedDot = null,
            strings = LocalAppStrings.current,
            onSelectDot = {},
            onToggleBlipSound = {},
            onRequestHotspotPermission = {},
            onStartHotspot = {},
            onOpenWifiSettings = {},
            onOpenQrScanner = {},
            onOpenChat = {},
            onShareFiles = {},
            onStartCall = {},
            onFindFriend = {},
            onDismissBanner = {},
            onBack = {},
        )
    }
}
