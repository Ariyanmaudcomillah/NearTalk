package com.example

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.CallState
import com.example.data.repository.UserProfile
import com.example.navigation.AppNavigation
import com.example.service.BluetoothService
import com.example.ui.theme.NearTalkTheme
import com.example.ui.viewmodel.NearTalkViewModelFactory
import com.example.util.LocalAppStrings
import com.example.util.Logger
import com.example.util.appStringsFor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    private val _pendingOpenPeerId = MutableStateFlow<String?>(null)
    private var lastStoppedAtElapsedMs: Long = 0L
    private val _recheckLockTrigger = MutableStateFlow(0)
    private val _isInSystemPip = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                splashScreenView.remove()
            }
        }
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)

        val container = (application as NearTalkApplication).container
        val factory = NearTalkViewModelFactory(container)

        setContent {
            val rawProfile by container.identityManager.userProfile
                .map<UserProfile, UserProfile?> { it }
                .collectAsStateWithLifecycle(initialValue = null)
            val userProfile = rawProfile ?: UserProfile()
            val lockTrigger by _recheckLockTrigger.collectAsStateWithLifecycle()

            var coldStartEvaluated by remember { mutableStateOf(false) }
            var isAppLocked by remember { mutableStateOf(false) }

            LaunchedEffect(rawProfile) {
                val loaded = rawProfile ?: return@LaunchedEffect
                if (!coldStartEvaluated) {
                    coldStartEvaluated = true
                    if (loaded.appLockEnabled && loaded.appLockPinHash.isNotBlank()) {
                        isAppLocked = true
                    }
                }
            }

            LaunchedEffect(lockTrigger) {
                if (lockTrigger > 0 &&
                    userProfile.appLockEnabled &&
                    userProfile.appLockPinHash.isNotBlank() &&
                    lastStoppedAtElapsedMs > 0L &&
                    SystemClock.elapsedRealtime() - lastStoppedAtElapsedMs > 15_000L
                ) {
                    isAppLocked = true
                }
            }

            val isInSystemPip by _isInSystemPip.collectAsStateWithLifecycle()

            CompositionLocalProvider(
                LocalAppStrings provides appStringsFor(userProfile.appLanguage),
            ) {
                NearTalkTheme(themeMode = userProfile.themeMode) {
                    AppNavigation(
                        factory = factory,
                        pendingOpenPeerIdFlow = _pendingOpenPeerId.asStateFlow(),
                        onConsumedOpenPeerId = { _pendingOpenPeerId.value = null },
                        onEnsureBluetoothServiceStarted = { startBluetoothServiceIfPermitted(container) },
                        isAppLocked = isAppLocked && userProfile.appLockEnabled,
                        onAppUnlocked = {
                            isAppLocked = false
                            lastStoppedAtElapsedMs = 0L
                        },
                        isInSystemPip = isInSystemPip,
                        onEnterSystemPip = { enterSystemPipIfSupported() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        val container = (application as NearTalkApplication).container
        container.messageManager.isAppInForeground = true
        container.callManager.isAppInForeground = true
        if (lastStoppedAtElapsedMs > 0L) {
            _recheckLockTrigger.value += 1
        }
    }

    override fun onStop() {
        val container = (application as NearTalkApplication).container
        container.messageManager.isAppInForeground = false
        container.callManager.isAppInForeground = false
        lastStoppedAtElapsedMs = SystemClock.elapsedRealtime()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val container = (application as NearTalkApplication).container
        container.wifiLanManager.refreshLocalIp()
        container.connectionManager.startListeningAndAdvertising()
        startBluetoothServiceIfPermitted(container)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val callState = (application as? NearTalkApplication)?.container?.callManager?.callInfo?.value?.callState
        if (callState == CallState.ACTIVE || callState == CallState.MUTED || callState == CallState.CONNECTING) {
            enterSystemPipIfSupported()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInSystemPip.value = isInPictureInPictureMode
    }

    private fun enterSystemPipIfSupported(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
        return runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(9, 16))
                .build()
            enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val peerId = intent?.getStringExtra(EXTRA_OPEN_PEER_ID)
        if (!peerId.isNullOrBlank()) {
            _pendingOpenPeerId.value = peerId
        }
        val callAction = intent?.getStringExtra(EXTRA_CALL_ACTION)
        if (callAction == CALL_ACTION_ACCEPT) {
            intent.removeExtra(EXTRA_CALL_ACTION)
            val container = (application as? NearTalkApplication)?.container ?: return
            val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.cancel(com.example.util.Constants.NOTIFICATION_ID_INCOMING_CALL)
            if (container.permissionManager.hasRecordAudioPermission()) {
                container.callManager.acceptIncomingCall()
            }
        }
    }

    private fun startBluetoothServiceIfPermitted(container: AppContainer) {
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
        if (BluetoothService.isRunning) return
        if (BluetoothService.fgsBlockedInSession) {
            container.connectionManager.startListeningAndAdvertising()
            return
        }
        val intent = Intent(this, BluetoothService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }.onFailure {
            BluetoothService.fgsBlockedInSession = true
            Logger.w("MainActivity", "Deferred link foreground service startup; running in-app", it)
            container.connectionManager.startListeningAndAdvertising()
        }
    }

    companion object {
        const val EXTRA_OPEN_PEER_ID = "extra_open_peer_id"
        const val EXTRA_CALL_ACTION = "extra_call_action"
        const val CALL_ACTION_ACCEPT = "accept_incoming_call"
    }
}
