package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.AppContainer
import com.example.MainActivity
import com.example.NearTalkApplication
import com.example.R
import com.example.bluetooth.ConnectionState
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground connectivity service keeping Hotspot, Wi-Fi Direct, and Same Wi-Fi Router
 * discovery + encrypted TCP messaging/calls alive even when the screen is off.
 * Requires zero Bluetooth permissions.
 */
class BluetoothService : Service() {
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Logger.w("NearTalkLinkService", "Handled service coroutine error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + serviceExceptionHandler)
    private var isForegroundActive = false
    private var observersStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        // Immediately satisfy Android's startForegroundService() contract before any early stopSelf()
        val notification = buildNotification("Preparing Wi-Fi & Hotspot link", connected = false)
        if (!enterForegroundSafely(notification)) {
            fgsBlockedInSession = true
            isRunning = false
            stopSelf()
            return
        }

        val container = (application as? NearTalkApplication)?.container ?: run {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundActive = false
            isRunning = false
            stopSelf()
            return
        }

        startObserversIfNeeded(container)
    }

    private fun enterForegroundSafely(notification: Notification): Boolean {
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    Constants.NOTIFICATION_ID_BLUETOOTH,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            } else {
                startForeground(Constants.NOTIFICATION_ID_BLUETOOTH, notification)
            }
        }.onFailure {
            Logger.w("NearTalkLinkService", "Unable to start foreground connectedDevice service", it)
        }.isSuccess
        if (started) isForegroundActive = true
        return started
    }

    private fun startObserversIfNeeded(container: AppContainer) {
        if (observersStarted) return
        observersStarted = true

        container.connectionManager.startListeningAndAdvertising()

        serviceScope.launch {
            try {
                combine(
                    container.connectionManager.connectionState,
                    container.connectionManager.connectedPeers,
                ) { state, peers ->
                    state to peers
                }.collect { (state, peers) ->
                    if (!isForegroundActive) return@collect
                    val text = when {
                        peers.size > 1 ->
                            "Connected to ${peers.size} friends (Wi-Fi Mesh active)"
                        state == ConnectionState.CONNECTED && peers.isNotEmpty() ->
                            "Connected to ${peers.first().displayName}"
                        state == ConnectionState.RECONNECTING ->
                            "Reconnecting over Wi-Fi / Hotspot..."
                        state == ConnectionState.SCANNING ->
                            "Discovering nearby Wi-Fi & Hotspot friends..."
                        else ->
                            "Ready on Wi-Fi & Hotspot"
                    }
                    runCatching {
                        val mgr = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                        mgr.notify(
                            Constants.NOTIFICATION_ID_BLUETOOTH,
                            buildNotification(text, peers.isNotEmpty()),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Logger.w("NearTalkLinkService", "Notification status observer error", e)
            }
        }

        // Periodic Wi-Fi LAN / Direct beacon pulse when Auto-Reconnect Boost is ON & any trusted peer is offline
        serviceScope.launch {
            while (isActive) {
                kotlinx.coroutines.delay(15_000L)
                runCatching {
                    val prefs = container.userPreferencesRepository.userProfile.first()
                    val trusted = container.deviceRepository.trustedDevices.first()
                    val activeIds = container.connectionManager.connectedPeers.value.map { it.deviceId }.toSet()
                    val hasOfflineTrusted = trusted.any { it.id !in activeIds }
                    if (prefs.autoReconnectBoost && hasOfflineTrusted) {
                        container.connectionManager.pulseScanForAutoReconnect()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isForegroundActive) {
            enterForegroundSafely(buildNotification("Ready on Wi-Fi & Hotspot", connected = false))
        }
        if (intent?.action == ACTION_STOP) {
            if (isForegroundActive) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                isForegroundActive = false
            }
            stopSelf()
            return START_NOT_STICKY
        }
        val container = (application as? NearTalkApplication)?.container
        if (container == null) {
            if (isForegroundActive) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                isForegroundActive = false
            }
            stopSelf()
            return START_NOT_STICKY
        }
        startObserversIfNeeded(container)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        isForegroundActive = false
        isRunning = false
        val container = (application as? NearTalkApplication)?.container
        container?.connectionManager?.stopListeningAndAdvertising()
        super.onDestroy()
    }

    private fun buildNotification(contentText: String, connected: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, Constants.CHANNEL_BLUETOOTH)
            .setSmallIcon(R.drawable.ic_notification_neartalk)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingOpen)
            .setSubText(if (connected) "Wi-Fi link active" else "Wi-Fi & Hotspot ready")
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.example.service.ACTION_STOP_BT"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var fgsBlockedInSession: Boolean = false
    }
}
