package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.NearTalkApplication
import com.example.R
import com.example.audio.CallState
import com.example.util.Constants
import com.example.util.DateTimeUtils
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ActiveCallService : Service() {
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Logger.w("ActiveCallService", "Handled call service coroutine error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + serviceExceptionHandler)
    private var wakeLock: PowerManager.WakeLock? = null
    private var isForegroundActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        val container = (application as? NearTalkApplication)?.container
        val info = container?.callManager?.callInfo?.value
        val notification = buildCallNotification(
            peerName = info?.remoteDisplayName?.ifBlank { "NEAR TALK Call" } ?: "NEAR TALK Call",
            statusText = if (info?.isVideoCall == true) "Video call active" else "Voice call active",
            isMuted = info?.isMuted == true,
        )

        val hasAudioPerm = container?.permissionManager?.hasRecordAudioPermission() == true
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasAudioPerm) {
                val fgsType = if (info?.isVideoCall == true && container?.permissionManager?.hasCameraPermission() == true) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                startForeground(
                    Constants.NOTIFICATION_ID_ACTIVE_CALL,
                    notification,
                    fgsType,
                )
            } else {
                startForeground(Constants.NOTIFICATION_ID_ACTIVE_CALL, notification)
            }
        }.onFailure {
            Logger.e("ActiveCallService", "Unable to start microphone foreground service", it)
        }.isSuccess
        if (!started) {
            isRunning = false
            stopSelf()
            return
        }
        isForegroundActive = true

        if (container == null || !hasAudioPerm) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isForegroundActive = false
            isRunning = false
            stopSelf()
            return
        }

        acquirePartialWakeLock()

        serviceScope.launch {
            try {
                container.callManager.callInfo.collect { call ->
                    when (call.callState) {
                        CallState.ACTIVE, CallState.MUTED, CallState.CONNECTING -> {
                            if (!isForegroundActive) return@collect
                            val label = if (call.isMuted) {
                                "Muted • ${DateTimeUtils.formatCallDuration(call.durationSeconds)}"
                            } else {
                                "On call • ${DateTimeUtils.formatCallDuration(call.durationSeconds)}"
                            }
                            runCatching {
                                val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                                nm.notify(
                                    Constants.NOTIFICATION_ID_ACTIVE_CALL,
                                    buildCallNotification(
                                        peerName = call.remoteDisplayName.ifBlank { "NEAR TALK Call" },
                                        statusText = label,
                                        isMuted = call.isMuted,
                                    ),
                                )
                            }
                        }
                        CallState.IDLE, CallState.ENDED, CallState.FAILED -> {
                            if (isForegroundActive) {
                                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                                isForegroundActive = false
                            }
                            isRunning = false
                            stopSelf()
                        }
                        else -> Unit
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Logger.w("ActiveCallService", "Call observer failed", e)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as? NearTalkApplication)?.container ?: return START_NOT_STICKY
        when (intent?.action) {
            ACTION_TOGGLE_MUTE -> container.callManager.toggleMute()
            ACTION_END_CALL -> {
                container.callManager.endCall()
                if (isForegroundActive) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    isForegroundActive = false
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val container = (application as? NearTalkApplication)?.container
        container?.callManager?.endCall()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        releaseWakeLock()
        isForegroundActive = false
        isRunning = false
        val container = (application as? NearTalkApplication)?.container
        val state = container?.callManager?.callInfo?.value?.callState
        if (state == CallState.ACTIVE || state == CallState.MUTED || state == CallState.CONNECTING) {
            container.callManager.endCall()
        }
        super.onDestroy()
    }

    private fun acquirePartialWakeLock() {
        runCatching {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NearTalk::ActiveCall").apply {
                setReferenceCounted(false)
                acquire(60 * 60 * 1000L) // Max 1h safety cap
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun buildCallNotification(
        peerName: String,
        statusText: String,
        isMuted: Boolean,
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val muteIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, ActiveCallService::class.java).apply { action = ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val endIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, ActiveCallService::class.java).apply { action = ACTION_END_CALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, Constants.CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification_neartalk)
            .setContentTitle(peerName)
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPending)
            .addAction(0, if (isMuted) "Unmute" else "Mute", muteIntent)
            .addAction(0, "End Call", endIntent)
            .build()
    }

    companion object {
        const val ACTION_START_CALL = "com.example.service.ACTION_START_CALL"
        const val ACTION_UPDATE_CALL = "com.example.service.ACTION_UPDATE_CALL"
        const val ACTION_TOGGLE_MUTE = "com.example.service.ACTION_TOGGLE_MUTE"
        const val ACTION_END_CALL = "com.example.service.ACTION_END_CALL"

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
