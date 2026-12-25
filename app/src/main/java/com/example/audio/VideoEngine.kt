package com.example.audio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.bluetooth.TransportMedium
import com.example.core.ConnectionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Low-latency offline Bluetooth video pipeline:
 * - Outgoing: CameraX ImageProxy -> rotate + scale <= 224 px -> JPEG quality 50 (~3-7 KB) -> throttled 7 FPS
 * - Incoming: JPEG frame bytes -> Bitmap -> StateFlow rendered on ActiveCallScreen
 */
class VideoEngine(
    private val connectionManager: ConnectionManager,
    private val scope: CoroutineScope,
) {
    private val _remoteVideoFrame = MutableStateFlow<Bitmap?>(null)
    val remoteVideoFrame: StateFlow<Bitmap?> = _remoteVideoFrame.asStateFlow()

    private val _isCameraEnabled = MutableStateFlow(true)
    val isCameraEnabled: StateFlow<Boolean> = _isCameraEnabled.asStateFlow()

    private val _isFrontCamera = MutableStateFlow(true)
    val isFrontCamera: StateFlow<Boolean> = _isFrontCamera.asStateFlow()

    private val _activeFilter = MutableStateFlow(VideoFilterMode.ORIGINAL)
    val activeFilter: StateFlow<VideoFilterMode> = _activeFilter.asStateFlow()

    private val _localFilteredFrame = MutableStateFlow<Bitmap?>(null)
    val localFilteredFrame: StateFlow<Bitmap?> = _localFilteredFrame.asStateFlow()

    private val isRunning = AtomicBoolean(false)
    private val lastSentAtMs = AtomicLong(0L)
    private val lastReceivedFrameAtMs = AtomicLong(0L)
    private var inboundJob: Job? = null
    private var staleMonitorJob: Job? = null

    @Volatile
    private var activePeerId: String? = null

    fun setFilter(mode: VideoFilterMode) {
        _activeFilter.value = mode
        if (mode == VideoFilterMode.ORIGINAL) {
            _localFilteredFrame.value = null
        }
    }

    fun start(targetPeerId: String, cameraEnabledInitially: Boolean = true) {
        if (targetPeerId.isBlank()) return
        if (!isRunning.compareAndSet(false, true)) return
        activePeerId = targetPeerId
        _isCameraEnabled.value = cameraEnabledInitially
        _isFrontCamera.value = true
        _remoteVideoFrame.value = null
        _localFilteredFrame.value = null
        lastSentAtMs.set(0L)
        lastReceivedFrameAtMs.set(0L)

        inboundJob = scope.launch(Dispatchers.Default) {
            connectionManager.inboundVideoPackets.collect { packet ->
                if (packet.senderId != activePeerId) return@collect
                val data = packet.payload
                if (data.isEmpty()) return@collect
                if (data[0].toInt() == FRAME_CAMERA_OFF) {
                    _remoteVideoFrame.value = null
                    return@collect
                }
                if (data[0].toInt() == FRAME_JPEG && data.size > 1) {
                    val bmp = runCatching {
                        BitmapFactory.decodeByteArray(data, 1, data.size - 1)
                    }.getOrNull()
                    if (bmp != null) {
                        lastReceivedFrameAtMs.set(System.currentTimeMillis())
                        _remoteVideoFrame.value = bmp
                    }
                }
            }
        }

        staleMonitorJob = scope.launch {
            while (isActive && isRunning.get()) {
                delay(1_200L)
                val last = lastReceivedFrameAtMs.get()
                if (last > 0L && System.currentTimeMillis() - last > 3_500L) {
                    _remoteVideoFrame.value = null
                }
            }
        }
    }

    fun setCameraEnabled(enabled: Boolean) {
        _isCameraEnabled.value = enabled
        if (!enabled) {
            _localFilteredFrame.value = null
        }
        val peerId = activePeerId
        if (!enabled && isRunning.get() && !peerId.isNullOrBlank()) {
            connectionManager.sendVideoPacketToPeer(peerId, byteArrayOf(FRAME_CAMERA_OFF.toByte()))
        }
    }

    fun flipCamera() {
        _isFrontCamera.value = !_isFrontCamera.value
    }

    fun analyzeCameraFrame(imageProxy: ImageProxy) {
        try {
            val peerId = activePeerId ?: return
            if (!isRunning.get() || !_isCameraEnabled.value) return
            val now = System.currentTimeMillis()
            val isWifi = connectionManager.transportMediumForPeer(peerId) == TransportMedium.WIFI_HOTSPOT
            val minIntervalMs = when {
                isWifi -> 66L // ~15 FPS smooth HD video over Hotspot / Wi-Fi
                connectionManager.measuredBitrateBpsForPeer(peerId) < 14_000 -> 200L
                else -> 140L
            }
            val prev = lastSentAtMs.get()
            if (now - prev < minIntervalMs) return
            if (!lastSentAtMs.compareAndSet(prev, now)) return

            val bitmap = runCatching { imageProxy.toBitmap() }.getOrNull() ?: return
            val rotated = rotateAndScale(
                source = bitmap,
                rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                mirrorHorizontal = _isFrontCamera.value,
                maxDim = if (isWifi) 360 else 224,
            )
            if (rotated !== bitmap) bitmap.recycle()

            val currentFilter = _activeFilter.value
            val filtered = if (currentFilter == VideoFilterMode.ORIGINAL) {
                if (_localFilteredFrame.value != null) _localFilteredFrame.value = null
                rotated
            } else {
                val outBmp = VideoFilterProcessor.applyFilterToBitmap(rotated, currentFilter)
                if (outBmp !== rotated) rotated.recycle()
                _localFilteredFrame.value = outBmp
                outBmp
            }

            val out = ByteArrayOutputStream(16_384)
            out.write(FRAME_JPEG)
            filtered.compress(Bitmap.CompressFormat.JPEG, if (isWifi) 68 else 50, out)
            if (currentFilter == VideoFilterMode.ORIGINAL) {
                filtered.recycle()
            }

            val bytes = out.toByteArray()
            if (bytes.size <= Constants.MAX_PACKET_PAYLOAD_BYTES - 512) {
                connectionManager.sendVideoPacketToPeer(peerId, bytes)
            }
        } catch (e: Exception) {
            Logger.w("VideoEngine", "Frame encode warning", e)
        } finally {
            imageProxy.close()
        }
    }

    private fun rotateAndScale(
        source: Bitmap,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        maxDim: Int,
    ): Bitmap {
        val currentMax = maxOf(source.width, source.height).coerceAtLeast(1)
        val scale = (maxDim.toFloat() / currentMax.toFloat()).coerceAtMost(1f)
        val matrix = Matrix().apply {
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
            if (mirrorHorizontal) postScale(-scale, scale) else if (scale < 1f) postScale(scale, scale)
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun stop() {
        if (!isRunning.compareAndSet(true, false)) return
        activePeerId = null
        inboundJob?.cancel()
        inboundJob = null
        staleMonitorJob?.cancel()
        staleMonitorJob = null
        _remoteVideoFrame.value = null
        _localFilteredFrame.value = null
    }

    companion object {
        private const val FRAME_CAMERA_OFF = 0
        private const val FRAME_JPEG = 1
    }
}
