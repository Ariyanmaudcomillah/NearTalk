package com.example.ui.screens

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.entities.DeviceEntity
import com.example.radar.FindFriendMath
import com.example.radar.FindFriendSession
import com.example.radar.FindRole
import com.example.radar.FindSessionStatus
import com.example.radar.ProximityZone
import com.example.radar.RadarDistanceRange
import com.example.ui.components.AvatarBadge
import com.example.ui.theme.NearTalkTheme
import com.example.util.AppStrings
import com.example.util.LocalAppStrings
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val FindNavyCenter = Color(0xFF0E2954)
private val FindNavyMid = Color(0xFF071631)
private val FindNavyEdge = Color(0xFF030813)
private val FindColorHot = Color(0xFFFF4D4F)
private val FindColorWarm = Color(0xFFF59E0B)
private val FindColorCold = Color(0xFF38BDF8)
private val FindColorWaiting = Color(0xFF22D3EE)

@Composable
fun FindFriendScreen(
    initialPeerId: String?,
    session: FindFriendSession,
    trustedFriends: List<DeviceEntity>,
    onStartFind: (String) -> Unit,
    onToggleRingMyPhone: () -> Unit,
    onStopFind: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            isResumed = event != Lifecycle.Event.ON_PAUSE && event != Lifecycle.Event.ON_STOP
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(initialPeerId) {
        if (!initialPeerId.isNullOrBlank() &&
            initialPeerId != "pick" &&
            session.status == FindSessionStatus.IDLE
        ) {
            onStartFind(initialPeerId)
        }
    }

    // RSSI-paced vibration while Finder session is actively tracking signal
    LaunchedEffect(
        session.role,
        session.status,
        session.smoothedRssi,
        isResumed,
    ) {
        if (!isResumed ||
            session.role != FindRole.FINDER ||
            session.status != FindSessionStatus.ACTIVE
        ) {
            return@LaunchedEffect
        }
        val intervalMs = FindFriendMath.vibrationIntervalMs(session.smoothedRssi)
        if (intervalMs <= 0L) return@LaunchedEffect

        val vibrator = getAppVibrator(context) ?: return@LaunchedEffect
        while (isActive) {
            runCatching {
                vibrator.vibrate(VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
            delay(intervalMs)
        }
    }

    BackHandler {
        if (session.status == FindSessionStatus.ACTIVE || session.status == FindSessionStatus.WAITING_CONSENT) {
            onStopFind()
        }
        onBack()
    }

    FindFriendScreenContent(
        session = session,
        trustedFriends = trustedFriends,
        isAnimationActive = isResumed && (
            session.status == FindSessionStatus.ACTIVE ||
                session.status == FindSessionStatus.WAITING_CONSENT
            ),
        strings = strings,
        onSelectTrustedFriend = onStartFind,
        onToggleRingMyPhone = onToggleRingMyPhone,
        onStopFind = {
            onStopFind()
            onBack()
        },
        onBack = {
            if (session.status == FindSessionStatus.ACTIVE || session.status == FindSessionStatus.WAITING_CONSENT) {
                onStopFind()
            }
            onBack()
        },
    )
}

@Composable
private fun FindFriendScreenContent(
    session: FindFriendSession,
    trustedFriends: List<DeviceEntity>,
    isAnimationActive: Boolean,
    strings: AppStrings,
    onSelectTrustedFriend: (String) -> Unit,
    onToggleRingMyPhone: () -> Unit,
    onStopFind: () -> Unit,
    onBack: () -> Unit,
) {
    val accentColor = when {
        session.role == FindRole.TARGET -> FindColorWaiting
        session.status == FindSessionStatus.WAITING_CONSENT -> FindColorWaiting
        session.proximityZone == ProximityZone.HOT -> FindColorHot
        session.proximityZone == ProximityZone.WARM -> FindColorWarm
        session.proximityZone == ProximityZone.COLD -> FindColorCold
        else -> FindColorCold.copy(alpha = 0.7f)
    }

    val pulseDuration = when {
        session.role == FindRole.FINDER && session.proximityZone == ProximityZone.HOT -> 850
        session.role == FindRole.FINDER && session.proximityZone == ProximityZone.WARM -> 1400
        else -> 2100
    }

    val pulseAnim = remember { Animatable(0f) }
    LaunchedEffect(isAnimationActive, pulseDuration) {
        if (isAnimationActive) {
            pulseAnim.snapTo(0f)
            pulseAnim.animateTo(
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        } else {
            pulseAnim.stop()
        }
    }

    val animatedProgress by animateFloatAsState(
        targetValue = session.proximityProgress,
        animationSpec = tween(420),
        label = "find_proximity_bar",
    )

    Scaffold(
        containerColor = FindNavyEdge,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to FindNavyCenter,
                            0.55f to FindNavyMid,
                            1.0f to FindNavyEdge,
                        ),
                    ),
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("find_friend_screen"),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("find_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.findTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (session.status == FindSessionStatus.IDLE) {
                    // Trusted friend picker
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp),
                    ) {
                        Text(
                            text = strings.findSelectFriendTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        if (trustedFriends.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = FindNavyMid.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, FindColorCold.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = strings.findNoTrustedFriends,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.padding(18.dp),
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 24.dp),
                            ) {
                                items(trustedFriends, key = { it.id }) { friend ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = FindNavyMid.copy(alpha = 0.9f),
                                        border = BorderStroke(1.dp, FindColorCold.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectTrustedFriend(friend.id) }
                                            .testTag("find_pick_${friend.id}"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            AvatarBadge(
                                                name = friend.displayName,
                                                imagePath = friend.profileImage,
                                                size = 46.dp,
                                                isTrusted = true,
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = friend.nickname.ifBlank { friend.displayName },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = strings.radarTrustedFriend,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = FindColorWaiting,
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.MyLocation,
                                                contentDescription = strings.radarFindLabel,
                                                tint = FindColorWaiting,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Active Find or Target session
                    Spacer(modifier = Modifier.height(8.dp))

                    // Peer header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 24.dp),
                    ) {
                        AvatarBadge(
                            name = session.peerName.ifBlank { "Friend" },
                            imagePath = session.peerAvatarPath,
                            size = 48.dp,
                            isTrusted = true,
                        )
                        Column {
                            Text(
                                text = session.peerName.ifBlank { "Friend" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Text(
                                text = if (session.role == FindRole.TARGET) {
                                    "${strings.findSharingWith} ${session.peerName}"
                                } else {
                                    when (session.status) {
                                        FindSessionStatus.WAITING_CONSENT -> strings.findWaitingConsent
                                        FindSessionStatus.ACTIVE -> distanceRangeText(session.distanceRange, strings)
                                        FindSessionStatus.STOPPED, FindSessionStatus.ERROR -> session.statusMessage.orEmpty()
                                        FindSessionStatus.IDLE -> ""
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }

                    // Friend phone ringing indicator for Finder
                    if (session.role == FindRole.FINDER && session.isPeerRinging) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = FindColorHot.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, FindColorHot),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = FindColorHot,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = strings.findPeerRingingBanner,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    // Large pulsing ring visual centerpiece (radar style)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val pulse = pulseAnim.value
                        Canvas(
                            modifier = Modifier
                                .size(260.dp)
                                .testTag("find_pulsing_ring"),
                        ) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val center = Offset(cx, cy)
                            val maxR = size.minDimension / 2f * 0.92f

                            // Static subtle concentric guide rings
                            for (factor in listOf(0.4f, 0.7f, 1.0f)) {
                                drawCircle(
                                    color = accentColor.copy(alpha = 0.18f),
                                    radius = maxR * factor,
                                    center = center,
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }

                            // Expanding ripple rings
                            if (isAnimationActive) {
                                val r1 = maxR * (0.28f + 0.72f * pulse)
                                val a1 = (1f - pulse).coerceIn(0f, 1f) * 0.72f
                                drawCircle(
                                    color = accentColor.copy(alpha = a1),
                                    radius = r1,
                                    center = center,
                                    style = Stroke(width = 4.dp.toPx()),
                                )

                                val p2 = (pulse + 0.5f) % 1f
                                val r2 = maxR * (0.28f + 0.72f * p2)
                                val a2 = (1f - p2).coerceIn(0f, 1f) * 0.48f
                                drawCircle(
                                    color = accentColor.copy(alpha = a2),
                                    radius = r2,
                                    center = center,
                                    style = Stroke(width = 3.dp.toPx()),
                                )
                            }

                            // Glowing center orb
                            drawCircle(
                                color = accentColor.copy(alpha = 0.22f),
                                radius = maxR * 0.34f,
                                center = center,
                            )
                            drawCircle(
                                color = accentColor,
                                radius = maxR * 0.24f,
                                center = center,
                            )
                        }

                        // Zone text inside / over the core
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when {
                                    session.role == FindRole.TARGET -> {
                                        if (session.isMyPhoneRinging) "RINGING" else "ACTIVE"
                                    }
                                    session.status == FindSessionStatus.WAITING_CONSENT -> "..."
                                    session.status == FindSessionStatus.ERROR ||
                                        session.status == FindSessionStatus.STOPPED -> "STOPPED"
                                    session.proximityZone == ProximityZone.HOT -> "HOT"
                                    session.proximityZone == ProximityZone.WARM -> "WARM"
                                    session.proximityZone == ProximityZone.COLD -> "COLD"
                                    else -> "SCAN"
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.testTag("find_zone_badge"),
                            )
                            if (session.smoothedRssi != null) {
                                Text(
                                    text = "${session.smoothedRssi.toInt()} dBm",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                            }
                        }
                    }

                    // Hot / Warm / Cold text + Proximity Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val headlineText = when {
                            session.role == FindRole.TARGET -> strings.findSharingWith + " " + session.peerName
                            session.status == FindSessionStatus.WAITING_CONSENT -> strings.findWaitingConsent
                            session.status == FindSessionStatus.ERROR ||
                                session.status == FindSessionStatus.STOPPED -> session.statusMessage.orEmpty()
                            session.proximityZone == ProximityZone.HOT -> strings.findHot
                            session.proximityZone == ProximityZone.WARM -> strings.findWarm
                            session.proximityZone == ProximityZone.COLD -> strings.findCold
                            else -> strings.findSignalLost
                        }
                        Text(
                            text = headlineText,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("find_headline_text"),
                        )

                        if (session.role == FindRole.FINDER && session.status == FindSessionStatus.ACTIVE) {
                            Spacer(modifier = Modifier.height(14.dp))
                            // Custom gradient proximity bar
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(16.dp)
                                    .testTag("find_proximity_bar"),
                            ) {
                                val r = size.height / 2f
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.14f),
                                    cornerRadius = CornerRadius(r, r),
                                )
                                val fillW = (size.width * animatedProgress.coerceIn(0f, 1f)).coerceAtLeast(size.height)
                                drawRoundRect(
                                    brush = Brush.horizontalGradient(
                                        listOf(FindColorCold, FindColorWarm, FindColorHot),
                                    ),
                                    size = Size(fillW, size.height),
                                    cornerRadius = CornerRadius(r, r),
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = strings.radarAccuracyNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.65f),
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // Friend (Target) action: "Ring my phone"
                        if (session.role == FindRole.TARGET && session.status == FindSessionStatus.ACTIVE) {
                            Button(
                                onClick = onToggleRingMyPhone,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (session.isMyPhoneRinging) FindColorHot else FindColorWaiting,
                                    contentColor = if (session.isMyPhoneRinging) Color.White else FindNavyEdge,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("find_ring_my_phone_button"),
                            ) {
                                Icon(
                                    imageVector = if (session.isMyPhoneRinging) {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    },
                                    contentDescription = null,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (session.isMyPhoneRinging) strings.findStopRinging else strings.findRingMyPhone,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // Stop button (either side can stop at any time)
                        OutlinedButton(
                            onClick = onStopFind,
                            border = BorderStroke(1.5.dp, FindColorHot.copy(alpha = 0.85f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("find_stop_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                tint = FindColorHot,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.findStopButton,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

private fun distanceRangeText(range: RadarDistanceRange, strings: AppStrings): String = when (range) {
    RadarDistanceRange.ABOUT_1_2M -> strings.radarDist1to2m
    RadarDistanceRange.ABOUT_2_5M -> strings.radarDist2to5m
    RadarDistanceRange.ABOUT_5_10M -> strings.radarDist5to10m
    RadarDistanceRange.ABOUT_10_20M -> strings.radarDist10to20m
    RadarDistanceRange.ABOUT_20_PLUS_M -> strings.radarDist20plusM
}

@Suppress("DEPRECATION")
private fun getAppVibrator(context: Context): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}

@Preview(showBackground = true)
@Composable
private fun FindFriendFinderPreview() {
    NearTalkTheme {
        FindFriendScreenContent(
            session = FindFriendSession(
                sessionId = "s1",
                role = FindRole.FINDER,
                status = FindSessionStatus.ACTIVE,
                peerId = "p1",
                peerName = "Rafi",
                smoothedRssi = -58f,
                proximityZone = ProximityZone.HOT,
                distanceRange = RadarDistanceRange.ABOUT_1_2M,
                proximityProgress = 0.82f,
                isPeerRinging = true,
            ),
            trustedFriends = emptyList(),
            isAnimationActive = false,
            strings = LocalAppStrings.current,
            onSelectTrustedFriend = {},
            onToggleRingMyPhone = {},
            onStopFind = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FindFriendTargetPreview() {
    NearTalkTheme {
        FindFriendScreenContent(
            session = FindFriendSession(
                sessionId = "s2",
                role = FindRole.TARGET,
                status = FindSessionStatus.ACTIVE,
                peerId = "p2",
                peerName = "Nadia",
                isMyPhoneRinging = false,
            ),
            trustedFriends = emptyList(),
            isAnimationActive = false,
            strings = LocalAppStrings.current,
            onSelectTrustedFriend = {},
            onToggleRingMyPhone = {},
            onStopFind = {},
            onBack = {},
        )
    }
}
