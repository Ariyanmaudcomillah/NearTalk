package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.NearTalkApplication
import com.example.R
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground microphone service for Chat Push-to-Talk Walkie-Talkie.
 */
class WalkieService : Service() {
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Logger.w("WalkieService", "Handled walkie service coroutine error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + serviceExceptionHandler)
    private var isForegroundActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as? NearTalkApplication)?.container
        val transmitting = container?.groupAudioEngine?.isWalkieTransmitting?.value == true
        val notification = buildNotificationWithTitle(
            contentTitle = "Walkie-Talkie • Chat PTT",
            statusLine = if (transmitting) "Transmitting voice..." else "Listening for nearby voice",
        )

        val hasAudioPerm = container?.permissionManager?.hasRecordAudioPermission() == true
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasAudioPerm) {
                startForeground(
                    NOTIFICATION_ID_WALKIE,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            } else {
                startForeground(NOTIFICATION_ID_WALKIE, notification)
            }
        }.onFailure {
            Logger.e("WalkieService", "Unable to start microphone foreground service", it)
        }.isSuccess

        if (!started) {
            stopSelf()
            return
        }
        isForegroundActive = true

        if (container == null || !hasAudioPerm) {
            stopForegroundAndSelf()
            return
        }

        serviceScope.launch {
            try {
                container.groupAudioEngine.isWalkieTransmitting.collect { isTx ->
                    if (!isTx) {
                        stopForegroundAndSelf()
                        return@collect
                    }
                    if (!isForegroundActive) return@collect
                    runCatching {
                        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(
                            NOTIFICATION_ID_WALKIE,
                            buildNotificationWithTitle(
                                contentTitle = "Walkie-Talkie • Chat PTT",
                                statusLine = "Transmitting voice...",
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Logger.w("WalkieService", "Walkie notification observer error", e)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as? NearTalkApplication)?.container ?: return START_NOT_STICKY
        if (intent?.action == ACTION_STOP_RADIO) {
            container.groupAudioEngine.stopWalkieTransmit()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun stopForegroundAndSelf() {
        if (isForegroundActive) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isForegroundActive = false
        }
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        isForegroundActive = false
        super.onDestroy()
    }

    private fun buildNotificationWithTitle(
        contentTitle: String,
        statusLine: String,
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            41,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            42,
            Intent(this, WalkieService::class.java).apply { action = ACTION_STOP_RADIO },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, Constants.CHANNEL_BLUETOOTH)
            .setSmallIcon(R.drawable.ic_notification_neartalk)
            .setContentTitle(contentTitle)
            .setContentText(statusLine)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_STOP_RADIO = "com.example.service.ACTION_STOP_WALKIE_RADIO"
        private const val NOTIFICATION_ID_WALKIE = 1004
    }
}
