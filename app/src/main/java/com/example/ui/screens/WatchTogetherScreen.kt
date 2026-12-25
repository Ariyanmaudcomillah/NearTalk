package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.BrandTealBright
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NearTalkTheme
import com.example.util.DateTimeUtils
import com.example.util.LocalAppStrings
import com.example.watch.FloatingWatchReaction
import com.example.watch.WatchPlaybackCommand
import com.example.watch.WatchSessionState
import com.example.watch.WatchSessionStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.io.File
import kotlin.math.roundToInt

private val watchReactionsPalette = listOf("❤️", "😂", "😮", "🔥", "👏")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchTogetherScreen(
    peerDeviceId: String,
    session: WatchSessionState,
    playbackCommands: Flow<WatchPlaybackCommand> = emptyFlow(),
    hasHotspotPermissions: () -> Boolean = { true },
    requiredHotspotPermissions: () -> List<String> = { emptyList() },
    onStartHotspotBoost: () -> Unit = {},
    onRefreshWifi: () -> Unit = {},
    onPickVideoUri: (Uri) -> Unit = {},
    onPlaybackStateChange: (Boolean, Long) -> Unit = { _, _ -> },
    onEvaluateDrift: (Long, Long) -> Long? = { _, _ -> null },
    onSendReaction: (String) -> Unit = {},
    onEndSession: () -> Unit = {},
    onBack: () -> Unit = {},
    isPreviewMode: Boolean = false,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onPickVideoUri(uri)
        }
    }

    val hotspotPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.all { it }) {
            onStartHotspotBoost()
        }
    }

    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(0L) }
    var isLocalPlaying by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val exoPlayer = remember(isPreviewMode) {
        if (isPreviewMode) {
            null
        } else {
            ExoPlayer.Builder(context).build().apply {
                repeatMode = Player.REPEAT_MODE_OFF
            }
        }
    }

    // Bind video file cleanly when ready
    LaunchedEffect(session.localVideoPath, exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        val path = session.localVideoPath
        if (!path.isNullOrBlank() && File(path).exists()) {
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            player.prepare()
            player.playWhenReady = session.isPlaying
        } else {
            player.stop()
            player.clearMediaItems()
        }
    }

    // Execute remote sync commands (play/pause/seek)
    LaunchedEffect(exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        playbackCommands.collect { cmd ->
            cmd.seekToPositionMs?.let { target ->
                val cur = player.currentPosition
                if (kotlin.math.abs(cur - target) > 80L || !cmd.driftCorrected) {
                    player.seekTo(target.coerceAtLeast(0L))
                }
            }
            player.playWhenReady = cmd.isPlaying
            isLocalPlaying = cmd.isPlaying
        }
    }

    // Periodic drift check & position ticker
    LaunchedEffect(exoPlayer, session.status) {
        val player = exoPlayer ?: return@LaunchedEffect
        while (true) {
            val dur = player.duration.takeIf { it > 0L } ?: 0L
            val pos = player.currentPosition.coerceAtLeast(0L)
            totalDurationMs = dur
            if (!isScrubbing) {
                currentPositionMs = pos
            }
            isLocalPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
            if (session.status == WatchSessionStatus.READY_TO_PLAY && session.isPlaying && player.playbackState == Player.STATE_READY) {
                val correction = onEvaluateDrift(pos, dur)
                if (correction != null) {
                    player.seekTo(correction)
                }
            }
            delay(380L)
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            runCatching { exoPlayer?.release() }
        }
    }

    Scaffold(
        containerColor = Color(0xFF0A1020),
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0A1020),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onEndSession()
                            onBack()
                        },
                        modifier = Modifier.testTag("watch_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = strings.watchTogetherTitle,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                        if (session.peerName.isNotBlank()) {
                            Text(
                                text = session.peerName,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF93C5FD),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (session.status == WatchSessionStatus.READY_TO_PLAY) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmeraldSuccess.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.55f)),
                            modifier = Modifier.padding(end = 12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(14.dp),
                                )
                                val rttLabel = session.lastRttMs?.let { "${strings.watchSyncedChip} ±${it / 2}ms" }
                                    ?: strings.watchSyncedChip
                                Text(
                                    text = rttLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSuccess,
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!session.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CrimsonError.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = session.errorMessage,
                        color = Color(0xFFFCA5A5),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            when (session.status) {
                WatchSessionStatus.WIFI_REQUIRED -> {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF111B33),
                        border = BorderStroke(1.dp, Color(0xFF334155)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("watch_wifi_required_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                                modifier = Modifier.size(64.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.WifiOff,
                                        contentDescription = strings.watchFastWifiRequired,
                                        tint = Color(0xFFFBBF24),
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                            }
                            Text(
                                text = strings.watchFastWifiRequired,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Text(
                                text = strings.watchFastWifiRequiredDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1),
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Button(
                                    onClick = {
                                        if (hasHotspotPermissions()) {
                                            onStartHotspotBoost()
                                        } else {
                                            hotspotPermLauncher.launch(requiredHotspotPermissions().toTypedArray())
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("watch_boost_wifi_button"),
                                ) {
                                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.fastShareBoostHotspot)
                                }
                                OutlinedButton(
                                    onClick = onRefreshWifi,
                                    border = BorderStroke(1.dp, Color(0xFF60A5FA)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("watch_refresh_wifi_button"),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = Color(0xFF93C5FD))
                                }
                            }
                        }
                    }
                }

                WatchSessionStatus.TRANSFERRING, WatchSessionStatus.SYNCING_CLOCK -> {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF111B33),
                        border = BorderStroke(1.dp, Color(0xFF1E3A8A)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = BrandTeal,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = if (session.status == WatchSessionStatus.SYNCING_CLOCK) {
                                    strings.watchSyncingClock
                                } else {
                                    strings.watchTransferringVideo
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            if (session.videoTitle.isNotBlank()) {
                                Text(
                                    text = session.videoTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF93C5FD),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { session.transferFraction.coerceIn(0.02f, 1f) },
                                color = BrandTeal,
                                trackColor = Color(0xFF1E293B),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                            Text(
                                text = "${(session.transferFraction * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }

                WatchSessionStatus.READY_TO_PLAY -> {
                    // Theater Player Surface + Floating Emoji Overlay
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF0F172A))),
                            )
                            .testTag("watch_player_viewport"),
                    ) {
                        val boxWidthPx = constraints.maxWidth
                        val boxHeightPx = constraints.maxHeight

                        if (!isPreviewMode && exoPlayer != null) {
                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        player = exoPlayer
                                        useController = false
                                    }
                                },
                                update = { view ->
                                    if (view.player !== exoPlayer) {
                                        view.player = exoPlayer
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Movie,
                                    contentDescription = null,
                                    tint = Color(0xFF60A5FA).copy(alpha = 0.6f),
                                    modifier = Modifier.size(64.dp),
                                )
                            }
                        }

                        // Floating emoji reactions
                        session.reactions.forEach { reaction ->
                            FloatingReactionItem(
                                reaction = reaction,
                                containerWidthPx = boxWidthPx,
                                containerHeightPx = boxHeightPx,
                            )
                        }
                    }

                    // Synced Playback Transport Bar
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF111B33),
                        border = BorderStroke(1.dp, Color(0xFF1E3A8A).copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = session.videoTitle.ifBlank { strings.watchTogetherTitle },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val dur = totalDurationMs.coerceAtLeast(1L)
                            val displayFraction = if (isScrubbing) {
                                scrubFraction
                            } else {
                                (currentPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                            }
                            Slider(
                                value = displayFraction,
                                onValueChange = { frac ->
                                    isScrubbing = true
                                    scrubFraction = frac
                                },
                                onValueChangeFinished = {
                                    val targetMs = (scrubFraction * dur).roundToInt().toLong()
                                    currentPositionMs = targetMs
                                    isScrubbing = false
                                    exoPlayer?.seekTo(targetMs)
                                    onPlaybackStateChange(isLocalPlaying, targetMs)
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = BrandTealBright,
                                    activeTrackColor = BrandTeal,
                                    inactiveTrackColor = Color(0xFF334155),
                                ),
                                modifier = Modifier.testTag("watch_seek_slider"),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${DateTimeUtils.formatCallDuration(currentPositionMs / 1000L)} / ${DateTimeUtils.formatCallDuration(totalDurationMs / 1000L)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFCBD5E1),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            val nextPlay = !isLocalPlaying
                                            val pos = exoPlayer?.currentPosition ?: currentPositionMs
                                            isLocalPlaying = nextPlay
                                            exoPlayer?.playWhenReady = nextPlay
                                            onPlaybackStateChange(nextPlay, pos)
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("watch_play_pause_button"),
                                    ) {
                                        Icon(
                                            imageVector = if (isLocalPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isLocalPlaying) "Pause" else "Play",
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isLocalPlaying) "Pause" else "Play")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onEndSession()
                                            onBack()
                                        },
                                        border = BorderStroke(1.dp, CrimsonError),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("watch_end_session_button"),
                                    ) {
                                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.watchEndSession)
                                    }
                                }
                            }
                        }
                    }

                    // Live Emoji Reactions Bar
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF111B33),
                        border = BorderStroke(1.dp, Color(0xFF1E293B)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            watchReactionsPalette.forEach { emoji ->
                                Surface(
                                    onClick = { onSendReaction(emoji) },
                                    shape = CircleShape,
                                    color = Color(0xFF1E293B),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("watch_reaction_$emoji"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(text = emoji, fontSize = 22.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                WatchSessionStatus.IDLE, WatchSessionStatus.ENDED -> {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF111B33),
                        border = BorderStroke(1.dp, Color(0xFF1E3A8A)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = BrandTeal.copy(alpha = 0.25f),
                                modifier = Modifier.size(68.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = Color(0xFF60A5FA),
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }
                            Text(
                                text = if (session.status == WatchSessionStatus.ENDED) {
                                    strings.watchSessionEnded
                                } else {
                                    strings.watchTogetherTitle
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Text(
                                text = strings.watchEmptySubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFCBD5E1),
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = {
                                    pickVideoLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("watch_pick_video_button"),
                            ) {
                                Icon(Icons.Rounded.Movie, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.watchPickVideoButton, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingReactionItem(
    reaction: FloatingWatchReaction,
    containerWidthPx: Int,
    containerHeightPx: Int,
) {
    val progress = remember(reaction.id) { Animatable(0f) }
    LaunchedEffect(reaction.id) {
        progress.animateTo(1f, animationSpec = tween(durationMillis = 2400, easing = LinearEasing))
    }
    val xPx = (containerWidthPx * reaction.xFraction).roundToInt()
    val yPx = (containerHeightPx * (0.82f - progress.value * 0.72f)).roundToInt()
    val alpha = if (progress.value < 0.7f) 1f else ((1f - progress.value) / 0.3f).coerceIn(0f, 1f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .offset { IntOffset(xPx - 20, yPx) }
            .alpha(alpha),
    ) {
        Text(text = reaction.emoji, fontSize = 28.sp)
        Text(
            text = reaction.senderName,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Preview(showBackground = true)
@Composable
fun WatchTogetherActivePreview() {
    NearTalkTheme {
        WatchTogetherScreen(
            peerDeviceId = "peer-1",
            session = WatchSessionState(
                sessionId = "wt_preview",
                peerDeviceId = "peer-1",
                peerName = "Amina",
                isHost = true,
                videoTitle = "TripHighlights.mp4",
                status = WatchSessionStatus.READY_TO_PLAY,
                isPlaying = true,
                lastRttMs = 14L,
                reactions = listOf(FloatingWatchReaction(emoji = "🔥", senderName = "Amina", xFraction = 0.65f)),
            ),
            isPreviewMode = true,
        )
    }
}

@Preview(showBackground = true)
@Composable
fun WatchTogetherWifiRequiredPreview() {
    NearTalkTheme {
        WatchTogetherScreen(
            peerDeviceId = "peer-1",
            session = WatchSessionState(
                peerDeviceId = "peer-1",
                peerName = "Rafi",
                status = WatchSessionStatus.WIFI_REQUIRED,
            ),
            isPreviewMode = true,
        )
    }
}
