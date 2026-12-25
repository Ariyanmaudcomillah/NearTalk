package com.example.ui.screens

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.NearTalkApplication
import com.example.audio.CallState
import com.example.data.repository.UserProfile
import com.example.ui.theme.NearTalkTheme
import com.example.util.Constants
import com.example.util.LocalAppStrings
import com.example.util.appStringsFor
import kotlinx.coroutines.flow.map

/**
 * Dedicated full-screen incoming call screen shown directly over lockscreen,
 * other apps (via NotificationCompat.CallStyle fullScreenIntent), and above
 * in-app screens or App Lock when a call arrives.
 */
class IncomingCallActivity : ComponentActivity() {

    private var pendingAcceptAfterMicGrant = false

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted && pendingAcceptAfterMicGrant) {
            pendingAcceptAfterMicGrant = false
            performAcceptAndOpenMain()
        } else {
            pendingAcceptAfterMicGrant = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockscreenFlags()

        val container = (application as NearTalkApplication).container

        setContent {
            val userProfile by container.identityManager.userProfile
                .map { it }
                .collectAsStateWithLifecycle(initialValue = UserProfile())
            val callInfo by container.callManager.callInfo.collectAsStateWithLifecycle()

            LaunchedEffect(callInfo.callState) {
                if (callInfo.callState != CallState.INCOMING) {
                    finish()
                }
            }

            CompositionLocalProvider(
                LocalAppStrings provides appStringsFor(userProfile.appLanguage),
            ) {
                NearTalkTheme(themeMode = userProfile.themeMode) {
                    IncomingCallScreen(
                        callInfo = callInfo,
                        onAccept = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                this@IncomingCallActivity,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                performAcceptAndOpenMain()
                            } else {
                                pendingAcceptAfterMicGrant = true
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onReject = {
                            dismissNotification()
                            container.callManager.rejectIncomingCall()
                            finish()
                        },
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun configureLockscreenFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun performAcceptAndOpenMain() {
        dismissNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
            if (km?.isKeyguardLocked == true) {
                runCatching { km.requestDismissKeyguard(this, null) }
            }
        }
        val container = (application as NearTalkApplication).container
        container.callManager.acceptIncomingCall()

        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(mainIntent)
        finish()
    }

    private fun dismissNotification() {
        runCatching {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(Constants.NOTIFICATION_ID_INCOMING_CALL)
        }
    }

    override fun onDestroy() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }
}
