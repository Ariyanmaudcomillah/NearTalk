package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.location.GpsReading
import com.example.location.LiveLocationSessionState
import com.example.location.LocationGeoMath
import com.example.location.LocationPinPayload
import com.example.messaging.Message
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NearTalkTheme
import com.example.util.ChatFileUtils
import com.example.util.DateTimeUtils
import com.example.util.LocalAppStrings
import kotlinx.coroutines.delay
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker

private enum class PendingLocationPurpose {
    MY_GPS,
    LIVE_15M,
    NAVIGATE_TO_PIN,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationMapScreen(
    peerId: String,
    peerName: String,
    viewedPinPair: Pair<Message, LocationPinPayload>?,
    currentGps: GpsReading?,
    compassAzimuthDeg: Float?,
    hasCompassSensor: Boolean,
    isGpsEnabled: Boolean,
    liveSession: LiveLocationSessionState,
    hasLocationPermission: () -> Boolean,
    requiredLocationPermissions: () -> Array<String>,
    isNetworkConnected: () -> Boolean,
    isLocationProviderEnabled: () -> Boolean,
    cachedTileBytesProvider: () -> Long,
    onStartGps: () -> Unit,
    onStopGps: () -> Unit,
    onStartCompass: () -> Unit,
    onStopCompass: () -> Unit,
    onSendLocationPin: (lat: Double, lng: Double, label: String, enableLive15Min: Boolean) -> Unit,
    onStopLiveLocation: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val isPickerMode = viewedPinPair == null
    val viewedPin = viewedPinPair?.second
    val isBengali = strings.locationPinTitle != "Location Pin"

    // Default map center: Dhaka center (only until user taps map or requests own GPS)
    var selectedLat by remember { mutableDoubleStateOf(viewedPin?.latitude ?: 23.8103) }
    var selectedLng by remember { mutableDoubleStateOf(viewedPin?.longitude ?: 90.4125) }
    var pinLabel by remember { mutableStateOf(viewedPin?.label ?: "") }
    var live15MinEnabled by remember { mutableStateOf(false) }
    var isNavigating by remember { mutableStateOf(false) }
    var hasUserAdjustedPin by remember { mutableStateOf(false) }
    var mapRef by remember { mutableStateOf<MapView?>(null) }
    var centeredOnGpsOnce by remember { mutableStateOf(false) }

    var showPermissionRationaleFor by remember { mutableStateOf<PendingLocationPurpose?>(null) }
    var isDownloadingTiles by remember { mutableStateOf(false) }
    var downloadProgressFrac by remember { mutableFloatStateOf(0f) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var cachedBytes by remember { mutableLongStateOf(cachedTileBytesProvider()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    LaunchedEffect(viewedPin?.latitude, viewedPin?.longitude, viewedPin?.label) {
        if (viewedPin != null) {
            selectedLat = viewedPin.latitude
            selectedLng = viewedPin.longitude
            pinLabel = viewedPin.label
            mapRef?.controller?.animateTo(GeoPoint(viewedPin.latitude, viewedPin.longitude))
        }
    }

    LaunchedEffect(currentGps) {
        if (isPickerMode && currentGps != null && !centeredOnGpsOnce && !hasUserAdjustedPin) {
            centeredOnGpsOnce = true
            selectedLat = currentGps.latitude
            selectedLng = currentGps.longitude
            mapRef?.controller?.animateTo(GeoPoint(currentGps.latitude, currentGps.longitude))
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, mapRef) {
        val map = mapRef
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map?.onResume()
                Lifecycle.Event.ON_PAUSE -> map?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            map?.onPause()
            map?.onDetach()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onStopGps()
            onStopCompass()
        }
    }

    fun applyPurposeAfterPermission(purpose: PendingLocationPurpose) {
        when (purpose) {
            PendingLocationPurpose.MY_GPS -> {
                isLocationProviderEnabled()
                onStartGps()
                currentGps?.let {
                    selectedLat = it.latitude
                    selectedLng = it.longitude
                    hasUserAdjustedPin = false
                    mapRef?.controller?.animateTo(GeoPoint(it.latitude, it.longitude))
                }
            }
            PendingLocationPurpose.LIVE_15M -> {
                isLocationProviderEnabled()
                onStartGps()
                live15MinEnabled = true
            }
            PendingLocationPurpose.NAVIGATE_TO_PIN -> {
                isLocationProviderEnabled()
                onStartGps()
                onStartCompass()
                isNavigating = true
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results.values.any { it }
        val purpose = showPermissionRationaleFor
        showPermissionRationaleFor = null
        if (granted && purpose != null) {
            applyPurposeAfterPermission(purpose)
        }
    }

    fun requestLocationWithRationale(purpose: PendingLocationPurpose) {
        if (hasLocationPermission()) {
            applyPurposeAfterPermission(purpose)
        } else {
            showPermissionRationaleFor = purpose
        }
    }

    fun triggerOfflineDownload() {
        val map = mapRef ?: return
        if (!isNetworkConnected()) {
            statusNotice = strings.offlineRegionNeedInternetNote
            return
        }
        val bbox = map.boundingBox
        val zoomMin = map.zoomLevelDouble.toInt().coerceIn(10, 15)
        val zoomMax = (zoomMin + 2).coerceAtMost(16)
        val cm = CacheManager(map)
        isDownloadingTiles = true
        downloadProgressFrac = 0.05f
        statusNotice = strings.downloadingRegionProgress
        runCatching {
            cm.downloadAreaAsyncNoUI(
                context,
                bbox,
                zoomMin,
                zoomMax,
                object : CacheManager.CacheManagerCallback {
                    var total = 1
                    override fun onTaskComplete() {
                        isDownloadingTiles = false
                        downloadProgressFrac = 1f
                        cachedBytes = cachedTileBytesProvider()
                        statusNotice = strings.offlineRegionSavedNote
                    }

                    override fun updateProgress(
                        progress: Int,
                        currentZoomLevel: Int,
                        zoomMin: Int,
                        zoomMax: Int,
                    ) {
                        val denom = total.coerceAtLeast(1)
                        downloadProgressFrac = (progress.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
                    }

                    override fun downloadStarted() = Unit

                    override fun setPossibleTilesInArea(total: Int) {
                        this.total = total.coerceAtLeast(1)
                    }

                    override fun onTaskFailed(errors: Int) {
                        isDownloadingTiles = false
                        cachedBytes = cachedTileBytesProvider()
                        statusNotice = if (errors > 0 && !isNetworkConnected()) {
                            strings.offlineRegionNeedInternetNote
                        } else {
                            strings.offlineRegionSavedNote
                        }
                    }
                },
            )
        }.onFailure {
            isDownloadingTiles = false
            statusNotice = strings.offlineRegionNeedInternetNote
        }
    }

    if (showPermissionRationaleFor != null && !hasLocationPermission()) {
        AlertDialog(
            onDismissRequest = { showPermissionRationaleFor = null },
            icon = { Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = BrandTeal) },
            title = { Text(strings.locationPermissionTitle, fontWeight = FontWeight.Bold) },
            text = { Text(strings.locationPermissionRationale) },
            confirmButton = {
                Button(
                    onClick = {
                        locationPermissionLauncher.launch(requiredLocationPermissions())
                    },
                    modifier = Modifier.testTag("confirm_location_permission_button"),
                ) {
                    Text(strings.grant)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationaleFor = null }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isPickerMode) strings.locationPinTitle else strings.offlineMapTitle,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${strings.cachedTilesLabel}: ${ChatFileUtils.formatFileSize(cachedBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("location_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { triggerOfflineDownload() },
                        enabled = !isDownloadingTiles,
                        modifier = Modifier.testTag("download_offline_area_button"),
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.downloadOfflineRegion)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
        ) {
            if (isDownloadingTiles) {
                LinearProgressIndicator(
                    progress = { downloadProgressFrac },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (liveSession.isActive) {
                val remainSec = ((liveSession.expiresAtMs - nowMs) / 1_000L).coerceAtLeast(0L)
                Surface(
                    color = EmeraldSoft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_location_indicator_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RadioButtonChecked,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "${strings.liveLocationActiveBanner} • ${remainSec / 60}m ${remainSec % 60}s",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSuccess,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onStopLiveLocation,
                            modifier = Modifier.testTag("stop_live_location_banner_button"),
                        ) {
                            Text(strings.stopLiveLocationButton, color = CrimsonError, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = statusNotice != null) {
                statusNotice?.let { msg ->
                    Surface(
                        color = AmberSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { statusNotice = null },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                AndroidView(
                    factory = { ctx ->
                        MapView(ctx).apply {
                            setTileSource(TileSourceFactory.MAPNIK)
                            setMultiTouchControls(true)
                            setUseDataConnection(isNetworkConnected())
                            controller.setZoom(15.5)
                            controller.setCenter(GeoPoint(selectedLat, selectedLng))
                            mapRef = this
                        }
                    },
                    update = { map ->
                        map.setUseDataConnection(isNetworkConnected())
                        map.overlays.clear()

                        if (isPickerMode) {
                            map.overlays.add(
                                MapEventsOverlay(object : MapEventsReceiver {
                                    override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                                        selectedLat = LocationGeoMath.clampLatitude(p.latitude)
                                        selectedLng = LocationGeoMath.clampLongitude(p.longitude)
                                        hasUserAdjustedPin = true
                                        return true
                                    }

                                    override fun longPressHelper(p: GeoPoint): Boolean {
                                        selectedLat = LocationGeoMath.clampLatitude(p.latitude)
                                        selectedLng = LocationGeoMath.clampLongitude(p.longitude)
                                        hasUserAdjustedPin = true
                                        return true
                                    }
                                }),
                            )
                        }

                        val targetGeo = GeoPoint(selectedLat, selectedLng)
                        val pinMarker = Marker(map).apply {
                            position = targetGeo
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            title = pinLabel.ifBlank { strings.locationPinTitle }
                            snippet = LocationGeoMath.formatCoords(selectedLat, selectedLng)
                        }
                        map.overlays.add(pinMarker)

                        currentGps?.let { gps ->
                            val myMarker = Marker(map).apply {
                                position = GeoPoint(gps.latitude, gps.longitude)
                                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                                title = strings.useMyGpsLabel
                            }
                            map.overlays.add(myMarker)
                        }
                        map.invalidate()
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("offline_map_view"),
                )

                FloatingActionButton(
                    onClick = { requestLocationWithRationale(PendingLocationPurpose.MY_GPS) },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = BrandTeal,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .testTag("map_my_gps_fab"),
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = strings.useMyGpsLabel)
                }
            }

            if (isPickerMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = BrandTeal)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = LocationGeoMath.formatCoords(selectedLat, selectedLng),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = strings.tapMapToDropPinHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = pinLabel,
                            onValueChange = { pinLabel = it },
                            placeholder = { Text(strings.pinLabelHint) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("location_label_input"),
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RadioButtonChecked,
                                contentDescription = null,
                                tint = if (live15MinEnabled) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.liveLocationToggleLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = live15MinEnabled,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        requestLocationWithRationale(PendingLocationPurpose.LIVE_15M)
                                    } else {
                                        live15MinEnabled = false
                                    }
                                },
                                modifier = Modifier.testTag("live_location_15m_switch"),
                            )
                        }

                        Button(
                            onClick = {
                                onSendLocationPin(selectedLat, selectedLng, pinLabel, live15MinEnabled)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("send_location_pin_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.sendPinButton, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (viewedPin != null && viewedPinPair != null) {
                val pin = viewedPin
                val pinMsg = viewedPinPair.first
                val isPinLiveNow = pin.isCurrentlyLive(nowMs)
                LocationViewerAndCompassCard(
                    peerName = peerName,
                    pin = pin,
                    isPinLiveNow = isPinLiveNow,
                    isOwnMessage = pinMsg.isOutgoing,
                    isNavigating = isNavigating,
                    currentGps = currentGps,
                    compassAzimuthDeg = compassAzimuthDeg,
                    hasCompassSensor = hasCompassSensor,
                    isGpsEnabled = isGpsEnabled,
                    isBengali = isBengali,
                    onStartNavigate = {
                        requestLocationWithRationale(PendingLocationPurpose.NAVIGATE_TO_PIN)
                    },
                    onStopNavigate = {
                        isNavigating = false
                        onStopCompass()
                    },
                    onOpenLocationSettings = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        }
                    },
                    onStopLiveShare = onStopLiveLocation,
                )
            }
        }
    }
}

@Composable
fun LocationViewerAndCompassCard(
    peerName: String,
    pin: LocationPinPayload,
    isPinLiveNow: Boolean,
    isOwnMessage: Boolean,
    isNavigating: Boolean,
    currentGps: GpsReading?,
    compassAzimuthDeg: Float?,
    hasCompassSensor: Boolean,
    isGpsEnabled: Boolean,
    isBengali: Boolean,
    onStartNavigate: () -> Unit,
    onStopNavigate: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onStopLiveShare: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val distanceMeters = remember(currentGps, pin) {
        currentGps?.let {
            LocationGeoMath.haversineDistanceMeters(it.latitude, it.longitude, pin.latitude, pin.longitude)
        }
    }
    val targetBearing = remember(currentGps, pin) {
        currentGps?.let {
            LocationGeoMath.initialBearingDegrees(it.latitude, it.longitude, pin.latitude, pin.longitude)
        }
    }
    val relativeAngle = remember(targetBearing, compassAzimuthDeg) {
        if (targetBearing != null && compassAzimuthDeg != null) {
            LocationGeoMath.relativeArrowAngle(targetBearing, compassAzimuthDeg.toDouble())
        } else {
            targetBearing?.toFloat() ?: 0f
        }
    }
    val animatedArrowRotation by animateFloatAsState(
        targetValue = relativeAngle,
        animationSpec = spring(stiffness = 220f, dampingRatio = 0.8f),
        label = "compass_arrow",
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isPinLiveNow) EmeraldSoft else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = if (isPinLiveNow) EmeraldSuccess else BrandTeal,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pin.label.ifBlank { "$peerName • ${strings.locationPinTitle}" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${LocationGeoMath.formatCoords(pin.latitude, pin.longitude)} • ${DateTimeUtils.formatMessageTime(pin.timestamp)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isPinLiveNow) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = EmeraldSoft,
                    ) {
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = EmeraldSuccess,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                } else if (pin.isLive) {
                    Text(
                        text = strings.liveLocationEndedLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isNavigating) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0A1628),
                    border = BorderStroke(1.dp, BrandTeal.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("compass_navigation_hud"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Canvas(
                            modifier = Modifier.size(72.dp),
                        ) {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val radius = size.minDimension / 2f - 4f
                            drawCircle(
                                color = Color(0xFF1F4E79),
                                radius = radius,
                                center = center,
                                style = Stroke(width = 3f),
                            )
                            rotate(degrees = animatedArrowRotation, pivot = center) {
                                val arrow = Path().apply {
                                    moveTo(center.x, center.y - radius * 0.72f)
                                    lineTo(center.x + radius * 0.36f, center.y + radius * 0.45f)
                                    lineTo(center.x, center.y + radius * 0.16f)
                                    lineTo(center.x - radius * 0.36f, center.y + radius * 0.45f)
                                    close()
                                }
                                drawPath(arrow, color = Color(0xFF22D3EE))
                                drawLine(
                                    color = Color.White,
                                    start = center,
                                    end = Offset(center.x, center.y - radius * 0.65f),
                                    strokeWidth = 3f,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = distanceMeters?.let { LocationGeoMath.formatDistance(it, isBengali) } ?: "...",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                            )
                            val dirText = targetBearing?.let {
                                "${LocationGeoMath.cardinalDirection(it, isBengali)} (${it.toInt()}°)"
                            } ?: "Waiting GPS"
                            Text(
                                text = dirText,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF67E8F9),
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (!hasCompassSensor) {
                                Text(
                                    text = strings.compassUnavailableNotice,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFBBF24),
                                )
                            } else if (!isGpsEnabled) {
                                TextButton(onClick = onOpenLocationSettings) {
                                    Text(strings.gpsDisabledNotice, color = Color(0xFFFBBF24))
                                }
                            }
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = if (isNavigating) onStopNavigate else onStartNavigate,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isNavigating) MaterialTheme.colorScheme.secondary else BrandTeal,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("navigate_to_pin_button"),
                ) {
                    Icon(
                        imageVector = if (isNavigating) Icons.Rounded.StopCircle else Icons.Rounded.Navigation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isNavigating) strings.stopNavigationLabel else strings.navigateToPinLabel,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (isOwnMessage && isPinLiveNow) {
                    OutlinedButton(
                        onClick = onStopLiveShare,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("viewer_stop_live_button"),
                    ) {
                        Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.stopLiveLocationButton)
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LocationNavigateHudPreview() {
    NearTalkTheme {
        LocationViewerAndCompassCard(
            peerName = "Arif",
            pin = LocationPinPayload(
                latitude = 23.8103,
                longitude = 90.4125,
                label = "Central Shaheed Minar",
                timestamp = 1_700_000_000_000L,
                isLive = true,
                expiresAt = Long.MAX_VALUE,
                liveSessionId = "demo",
            ),
            isPinLiveNow = true,
            isOwnMessage = true,
            isNavigating = true,
            currentGps = GpsReading(23.8050, 90.4090, 8f, "gps", 1_700_000_000_000L),
            compassAzimuthDeg = 25f,
            hasCompassSensor = true,
            isGpsEnabled = true,
            isBengali = false,
            onStartNavigate = {},
            onStopNavigate = {},
            onOpenLocationSettings = {},
            onStopLiveShare = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LocationStaticPinCardPreview() {
    NearTalkTheme {
        LocationViewerAndCompassCard(
            peerName = "Nadia",
            pin = LocationPinPayload(
                latitude = 22.3569,
                longitude = 91.7832,
                label = "Meeting Cafe",
                timestamp = 1_700_000_000_000L,
                isLive = false,
                expiresAt = 0L,
                liveSessionId = "",
            ),
            isPinLiveNow = false,
            isOwnMessage = false,
            isNavigating = false,
            currentGps = null,
            compassAzimuthDeg = null,
            hasCompassSensor = true,
            isGpsEnabled = true,
            isBengali = false,
            onStartNavigate = {},
            onStopNavigate = {},
            onOpenLocationSettings = {},
            onStopLiveShare = {},
        )
    }
}
