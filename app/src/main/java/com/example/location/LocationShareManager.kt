package com.example.location

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import com.example.core.PermissionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

data class LiveLocationSessionState(
    val isActive: Boolean = false,
    val messageId: String = "",
    val conversationId: String = "",
    val label: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val accuracyMeters: Float = 0f,
    val startedAtMs: Long = 0L,
    val expiresAtMs: Long = 0L,
)

data class GpsReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val provider: String,
    val timestampMs: Long,
)

class LocationShareManager(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val scope: CoroutineScope,
    private val onPushLiveUpdate: suspend (
        conversationId: String,
        messageId: String,
        pin: LocationPinPayload,
    ) -> Unit,
) {
    companion object {
        const val LIVE_DURATION_MS = 15L * 60_000L
        private const val LIVE_UPDATE_INTERVAL_MS = 8_000L
    }

    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val _liveSession = MutableStateFlow(LiveLocationSessionState())
    val liveSession: StateFlow<LiveLocationSessionState> = _liveSession.asStateFlow()

    private val _currentGps = MutableStateFlow<GpsReading?>(null)
    val currentGps: StateFlow<GpsReading?> = _currentGps.asStateFlow()

    private val _compassAzimuthDeg = MutableStateFlow<Float?>(null)
    val compassAzimuthDeg: StateFlow<Float?> = _compassAzimuthDeg.asStateFlow()

    private val _hasCompassSensor = MutableStateFlow(false)
    val hasCompassSensor: StateFlow<Boolean> = _hasCompassSensor.asStateFlow()

    private val _isGpsEnabled = MutableStateFlow(true)
    val isGpsEnabled: StateFlow<Boolean> = _isGpsEnabled.asStateFlow()

    private var liveTimerJob: Job? = null
    private var gpsListenerRegistered = false
    private var activeConsumers = 0
    private var compassActive = false

    private val gravityReading = FloatArray(3)
    private val geomagneticReading = FloatArray(3)
    private var hasGravity = false
    private var hasMagnetic = false

    init {
        configureOsmdroid()
    }

    fun configureOsmdroid() {
        runCatching {
            val baseDir = File(context.filesDir, "osmdroid").apply { mkdirs() }
            val tileCacheDir = File(baseDir, "tiles").apply { mkdirs() }
            val cfg = Configuration.getInstance()
            cfg.userAgentValue = "${context.packageName}/2.3"
            cfg.osmdroidBasePath = baseDir
            cfg.osmdroidTileCache = tileCacheDir
            cfg.tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L
            cfg.tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L
        }.onFailure {
            Logger.w("LocationShare", "Failed configuring osmdroid storage", it)
        }
    }

    fun isNetworkConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isLocationProviderEnabled(): Boolean {
        val lm = locationManager ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false).also {
            _isGpsEnabled.value = it
        }
    }

    fun getCachedTileBytes(): Long {
        val dir = File(context.filesDir, "osmdroid")
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val reading = GpsReading(
                latitude = LocationGeoMath.clampLatitude(location.latitude),
                longitude = LocationGeoMath.clampLongitude(location.longitude),
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else 25f,
                provider = location.provider ?: "gps",
                timestampMs = location.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
            )
            _currentGps.value = reading
            _isGpsEnabled.value = true
        }

        override fun onProviderEnabled(provider: String) {
            _isGpsEnabled.value = true
        }

        override fun onProviderDisabled(provider: String) {
            isLocationProviderEnabled()
        }
    }

    private val compassListener = object : SensorEventListener {
        private val rotationMatrix = FloatArray(9)
        private val orientation = FloatArray(3)
        private var smoothedAzimuth: Float? = null

        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    SensorManager.getOrientation(rotationMatrix, orientation)
                    val deg = ((Math.toDegrees(orientation[0].toDouble()) % 360.0) + 360.0) % 360.0
                    emitSmoothedAzimuth(deg.toFloat())
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    System.arraycopy(event.values, 0, gravityReading, 0, 3)
                    hasGravity = true
                    computeFallbackOrientation()
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    System.arraycopy(event.values, 0, geomagneticReading, 0, 3)
                    hasMagnetic = true
                    computeFallbackOrientation()
                }
            }
        }

        private fun computeFallbackOrientation() {
            if (!hasGravity || !hasMagnetic) return
            val ok = SensorManager.getRotationMatrix(rotationMatrix, null, gravityReading, geomagneticReading)
            if (ok) {
                SensorManager.getOrientation(rotationMatrix, orientation)
                val deg = ((Math.toDegrees(orientation[0].toDouble()) % 360.0) + 360.0) % 360.0
                emitSmoothedAzimuth(deg.toFloat())
            }
        }

        private fun emitSmoothedAzimuth(rawDeg: Float) {
            val prev = smoothedAzimuth
            val next = if (prev == null) {
                rawDeg
            } else {
                val delta = LocationGeoMath.relativeArrowAngle(rawDeg.toDouble(), prev.toDouble())
                (((prev + delta * 0.25f) % 360f) + 360f) % 360f
            }
            smoothedAzimuth = next
            _compassAzimuthDeg.value = next
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    @SuppressLint("MissingPermission")
    fun startGpsTracking() {
        if (!permissionManager.hasLocationPermission()) return
        activeConsumers++
        isLocationProviderEnabled()
        if (gpsListenerRegistered) return
        val lm = locationManager ?: return

        // Seed from best last known location
        val bestLast = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }

        if (bestLast != null && _currentGps.value == null) {
            _currentGps.value = GpsReading(
                latitude = LocationGeoMath.clampLatitude(bestLast.latitude),
                longitude = LocationGeoMath.clampLongitude(bestLast.longitude),
                accuracyMeters = if (bestLast.hasAccuracy()) bestLast.accuracy else 35f,
                provider = bestLast.provider ?: "cached",
                timestampMs = bestLast.time,
            )
        }

        runCatching {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    2_500L,
                    2f,
                    locationListener,
                    Looper.getMainLooper(),
                )
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    4_000L,
                    5f,
                    locationListener,
                    Looper.getMainLooper(),
                )
            }
            gpsListenerRegistered = true
        }.onFailure {
            Logger.w("LocationShare", "Unable to start GPS updates", it)
        }
    }

    fun stopGpsTracking() {
        activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
        if (activeConsumers == 0 && !_liveSession.value.isActive) {
            unregisterGpsInternal()
        }
    }

    private fun unregisterGpsInternal() {
        if (!gpsListenerRegistered) return
        gpsListenerRegistered = false
        runCatching { locationManager?.removeUpdates(locationListener) }
    }

    fun startCompass() {
        if (compassActive) return
        val sm = sensorManager ?: return
        val rot = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rot != null) {
            _hasCompassSensor.value = true
            sm.registerListener(compassListener, rot, SensorManager.SENSOR_DELAY_UI)
            compassActive = true
            return
        }
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (acc != null && mag != null) {
            _hasCompassSensor.value = true
            sm.registerListener(compassListener, acc, SensorManager.SENSOR_DELAY_UI)
            sm.registerListener(compassListener, mag, SensorManager.SENSOR_DELAY_UI)
            compassActive = true
        } else {
            _hasCompassSensor.value = false
        }
    }

    fun stopCompass() {
        if (!compassActive) return
        compassActive = false
        runCatching { sensorManager?.unregisterListener(compassListener) }
    }

    fun startLiveSession(
        messageId: String,
        conversationId: String,
        label: String,
        initialLat: Double,
        initialLng: Double,
        expiresAtMs: Long,
    ) {
        liveTimerJob?.cancel()
        val now = System.currentTimeMillis()
        _liveSession.value = LiveLocationSessionState(
            isActive = true,
            messageId = messageId,
            conversationId = conversationId,
            label = label,
            latitude = initialLat,
            longitude = initialLng,
            accuracyMeters = _currentGps.value?.accuracyMeters ?: 0f,
            startedAtMs = now,
            expiresAtMs = expiresAtMs,
        )
        startGpsTracking()

        liveTimerJob = scope.launch(Dispatchers.Default) {
            try {
                while (isActive) {
                    delay(LIVE_UPDATE_INTERVAL_MS)
                    val cur = _liveSession.value
                    if (!cur.isActive) break
                    val tickNow = System.currentTimeMillis()
                    if (tickNow >= cur.expiresAtMs) {
                        stopLiveSession(expired = true)
                        break
                    }
                    val gps = _currentGps.value
                    val nextLat = gps?.latitude ?: cur.latitude
                    val nextLng = gps?.longitude ?: cur.longitude
                    _liveSession.value = cur.copy(
                        latitude = nextLat,
                        longitude = nextLng,
                        accuracyMeters = gps?.accuracyMeters ?: cur.accuracyMeters,
                    )
                    onPushLiveUpdate(
                        cur.conversationId,
                        cur.messageId,
                        LocationPinPayload(
                            latitude = nextLat,
                            longitude = nextLng,
                            label = cur.label,
                            timestamp = tickNow,
                            isLive = true,
                            expiresAt = cur.expiresAtMs,
                            liveSessionId = cur.messageId,
                        ),
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("LocationShare", "Live location loop error", t)
            }
        }
    }

    fun stopLiveSession(expired: Boolean = false) {
        val cur = _liveSession.value
        liveTimerJob?.cancel()
        liveTimerJob = null
        if (!cur.isActive) return
        val now = System.currentTimeMillis()
        _liveSession.value = LiveLocationSessionState()
        if (activeConsumers == 0) {
            unregisterGpsInternal()
        }
        scope.launch {
            runCatching {
                onPushLiveUpdate(
                    cur.conversationId,
                    cur.messageId,
                    LocationPinPayload(
                        latitude = cur.latitude,
                        longitude = cur.longitude,
                        label = cur.label,
                        timestamp = cur.startedAtMs,
                        isLive = false,
                        expiresAt = now,
                        liveSessionId = cur.messageId,
                    ),
                )
            }
        }
        if (expired) {
            Logger.i("LocationShare", "Live location session ${cur.messageId} auto-expired after 15m")
        }
    }
}
