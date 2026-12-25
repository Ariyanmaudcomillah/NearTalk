package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import com.example.audio.AudioEngine
import com.example.audio.AudioSessionManager
import com.example.audio.CallManager
import com.example.audio.VideoEngine
import com.example.audio.VoiceNoteManager
import com.example.core.BluetoothManager
import com.example.core.ConnectionManager
import com.example.core.DeviceIdentityManager
import com.example.core.NotificationHelper
import com.example.core.PermissionManager
import com.example.core.SecurityManager
import com.example.data.local.NearTalkDatabase
import com.example.data.repository.CallHistoryRepository
import com.example.data.repository.DeviceRepository
import com.example.data.repository.GroupRepository
import com.example.data.repository.MessageRepository
import com.example.data.repository.TransferHistoryRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.messaging.FastShareOrchestrator
import com.example.messaging.MessageManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    private val appExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Logger.e("AppScope", "Handled uncaught coroutine exception", throwable)
    }
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + appExceptionHandler)

    val database = NearTalkDatabase.build(context)
    val userPreferencesRepository = UserPreferencesRepository(context)
    val deviceRepository = DeviceRepository(database.deviceDao())
    val messageRepository = MessageRepository(database.messageDao())
    val callHistoryRepository = CallHistoryRepository(database.callHistoryDao())
    val groupRepository = GroupRepository(database.groupRoomDao())
    val transferHistoryRepository = TransferHistoryRepository(database.transferHistoryDao())

    val integrityReport = com.example.core.AppIntegrityGuard.inspect(context)
    val permissionManager = PermissionManager(context)
    val bluetoothManager = BluetoothManager(context)
    val identityManager = DeviceIdentityManager(context, userPreferencesRepository)
    val securityManager = SecurityManager(context)

    val wifiLanManager = com.example.wifi.WifiLanTransportManager(
        context = context,
        permissionManager = permissionManager,
        identityManager = identityManager,
        deviceRepository = deviceRepository,
        localFingerprint = securityManager.getLocalFingerprint(),
        scope = applicationScope,
    )
    @Volatile
    private var p2pLinkBridge: ((Boolean, String?) -> Unit)? = null

    val wifiDirectManager = com.example.wifi.WifiDirectManager(
        context = context,
        permissionManager = permissionManager,
        onP2pLinkReady = { isGroupOwner, groupOwnerAddress ->
            wifiLanManager.refreshLocalIp()
            if (!groupOwnerAddress.isNullOrBlank()) {
                wifiLanManager.sendDirectBeaconTo(groupOwnerAddress)
            } else {
                wifiLanManager.pulseDiscovery()
            }
            p2pLinkBridge?.invoke(isGroupOwner, groupOwnerAddress)
        },
    )
    val notificationHelper = NotificationHelper(
        context = context,
        permissionManager = permissionManager,
        deviceRepository = deviceRepository,
        groupRepository = groupRepository,
        userPreferencesRepository = userPreferencesRepository,
    )

    val connectionManager = ConnectionManager(
        context = context,
        bluetoothManager = bluetoothManager,
        permissionManager = permissionManager,
        identityManager = identityManager,
        securityManager = securityManager,
        deviceRepository = deviceRepository,
        userPreferencesRepository = userPreferencesRepository,
        wifiLanManager = wifiLanManager,
        wifiDirectManager = wifiDirectManager,
        notificationHelper = notificationHelper,
        scope = applicationScope,
    )

    val messageManager: MessageManager = MessageManager(
        context = context,
        connectionManager = connectionManager,
        identityManager = identityManager,
        securityManager = securityManager,
        deviceRepository = deviceRepository,
        messageRepository = messageRepository,
        groupRepository = groupRepository,
        userPreferencesRepository = userPreferencesRepository,
        scope = applicationScope,
    )

    val fastShareOrchestrator = FastShareOrchestrator(
        context = context,
        connectionManager = connectionManager,
        messageManager = messageManager,
        messageRepository = messageRepository,
        deviceRepository = deviceRepository,
        transferHistoryRepository = transferHistoryRepository,
        identityManager = identityManager,
        permissionManager = permissionManager,
        scope = applicationScope,
    )

    val audioSessionManager = AudioSessionManager(context)
    val audioEngine = AudioEngine(
        connectionManager = connectionManager,
        audioSessionManager = audioSessionManager,
        scope = applicationScope,
    )

    val videoEngine = VideoEngine(
        connectionManager = connectionManager,
        scope = applicationScope,
    )

    val voiceNoteManager = VoiceNoteManager(
        context = context,
        scope = applicationScope,
    )

    val voiceTranscriptionManager = com.example.audio.VoiceTranscriptionManager(context)

    lateinit var groupAudioEngine: com.example.audio.GroupAudioEngine
        private set

    val callManager = CallManager(
        context = context,
        connectionManager = connectionManager,
        permissionManager = permissionManager,
        audioEngine = audioEngine,
        videoEngine = videoEngine,
        callHistoryRepository = callHistoryRepository,
        deviceRepository = deviceRepository,
        userPreferencesRepository = userPreferencesRepository,
        onBeforeStartCallAudio = {
            voiceNoteManager.stopPlayback()
            voiceNoteManager.cancelRecording()
            if (::groupAudioEngine.isInitialized) {
                groupAudioEngine.stopAll()
            }
        },
        scope = applicationScope,
        audioSessionManager = audioSessionManager,
    )

    val findFriendManager = com.example.radar.FindFriendManager(
        connectionManager = connectionManager,
        deviceRepository = deviceRepository,
        userPreferencesRepository = userPreferencesRepository,
        identityManager = identityManager,
        scope = applicationScope,
    )

    val watchTogetherManager = com.example.watch.WatchTogetherManager(
        context = context,
        connectionManager = connectionManager,
        messageManager = messageManager,
        deviceRepository = deviceRepository,
        identityManager = identityManager,
        scope = applicationScope,
    )

    val locationShareManager = com.example.location.LocationShareManager(
        context = context,
        permissionManager = permissionManager,
        scope = applicationScope,
        onPushLiveUpdate = { convId, msgId, pin ->
            messageManager.sendLiveLocationUpdate(convId, msgId, pin)
        },
    )

    val multiDeviceSyncManager = com.example.sync.MultiDeviceSyncManager(
        database = database,
        identityManager = identityManager,
        userPreferencesRepository = userPreferencesRepository,
        deviceRepository = deviceRepository,
        groupRepository = groupRepository,
        messageRepository = messageRepository,
        callHistoryRepository = callHistoryRepository,
        wifiLanManager = wifiLanManager,
        scope = applicationScope,
    )

    init {
        p2pLinkBridge = { isGroupOwner, groupOwnerAddress ->
            connectionManager.onWifiDirectLinkReady(isGroupOwner, groupOwnerAddress)
        }
        connectionManager.isProtectedSessionActive = {
            val callSt = callManager.callInfo.value.callState
            val hasActiveCall = callSt == com.example.audio.CallState.ACTIVE ||
                callSt == com.example.audio.CallState.MUTED ||
                callSt == com.example.audio.CallState.CONNECTING ||
                callSt == com.example.audio.CallState.OUTGOING ||
                callSt == com.example.audio.CallState.INCOMING
            val hasActiveFastShare = fastShareOrchestrator.state.value.isBatchRunning ||
                messageManager.fastShareManager.transferStats.value.isNotEmpty()
            hasActiveCall || hasActiveFastShare
        }
        groupAudioEngine = com.example.audio.GroupAudioEngine(
            context = context,
            connectionManager = connectionManager,
            identityManager = identityManager,
            permissionManager = permissionManager,
            audioSessionManager = audioSessionManager,
            callManager = callManager,
            scope = applicationScope,
            deviceRepository = deviceRepository,
        )
        applicationScope.launch {
            runCatching { identityManager.currentProfile() }
        }
        applicationScope.launch {
            messageManager.incomingMessageAlerts.collect { message ->
                try {
                    val connectedName = connectionManager.connectedPeers.value
                        .firstOrNull { it.deviceId == message.senderId }
                        ?.displayName
                        ?: deviceRepository.getDevice(message.conversationId)?.displayName
                    notificationHelper.showIncomingMessageNotification(message, connectedName)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Logger.w("AppScope", "Failed posting incoming message notification", e)
                }
            }
        }
    }
}

class NearTalkApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        container = AppContainer(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

            val callsChannel = NotificationChannel(
                Constants.CHANNEL_CALLS,
                getString(R.string.channel_calls_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = getString(R.string.channel_calls_desc)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }

            val btChannel = NotificationChannel(
                Constants.CHANNEL_BLUETOOTH,
                getString(R.string.channel_bluetooth_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.channel_bluetooth_desc)
                setShowBadge(false)
            }

            val msgChannel = NotificationChannel(
                Constants.CHANNEL_MESSAGES,
                getString(R.string.channel_messages_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = getString(R.string.channel_messages_desc)
                enableVibration(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }

            nm.createNotificationChannels(listOf(callsChannel, btChannel, msgChannel))
        }
    }
}
