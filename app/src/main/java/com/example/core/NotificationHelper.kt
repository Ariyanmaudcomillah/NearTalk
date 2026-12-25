package com.example.core

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.repository.DeviceRepository
import com.example.data.repository.GroupRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.util.Constants
import kotlinx.coroutines.flow.first

class NotificationHelper(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val deviceRepository: DeviceRepository,
    private val groupRepository: GroupRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) {
    suspend fun showIncomingMessageNotification(message: MessageEntity, fallbackSenderName: String?) {
        if (!permissionManager.hasNotificationPermission()) return
        val prefs = userPreferencesRepository.userProfile.first()
        if (!prefs.notificationsEnabled) return
        if (message.conversationId in prefs.mutedConversations) return

        val senderName = deviceRepository.getDevice(message.senderId)?.displayName
            ?: message.senderDisplayName
            ?: fallbackSenderName
            ?: "NEAR TALK Contact"

        val title = if (message.conversationId.startsWith(Constants.GROUP_CONVERSATION_PREFIX)) {
            val roomId = message.conversationId.removePrefix(Constants.GROUP_CONVERSATION_PREFIX)
            val roomName = groupRepository.getGroup(roomId)?.roomName ?: Constants.MESH_PUBLIC_ROOM_NAME
            "$roomName • $senderName"
        } else {
            senderName
        }

        val bodyText = when (message.messageType) {
            MessageContentType.IMAGE -> if (message.isViewOnce) "👁️ View-Once Photo" else "📷 Sent a photo"
            MessageContentType.VOICE_NOTE -> "🎤 Sent a voice message"
            MessageContentType.FILE -> "📎 ${message.attachmentName ?: "Sent a file"}"
            MessageContentType.VIDEO -> "🎬 Sent a short video"
            MessageContentType.POLL -> "📊 Poll"
            MessageContentType.GAME -> "🎮 Tic-Tac-Toe"
            MessageContentType.LOCATION -> "📍 Location Pin"
            MessageContentType.TEXT -> message.content
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_PEER_ID, message.conversationId)
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            message.conversationId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, Constants.CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_neartalk)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingOpen)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifId = Constants.NOTIFICATION_ID_MESSAGE_BASE + (message.conversationId.hashCode() and 0x0FFF)
        nm.notify(notifId, notification)
    }

    suspend fun showFriendNearbyNotification(friendId: String, friendName: String, rangeHint: String) {
        if (!permissionManager.hasNotificationPermission()) return
        val prefs = userPreferencesRepository.userProfile.first()
        if (!prefs.notificationsEnabled || !prefs.proximityAlertEnabled) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            context,
            friendId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, Constants.CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_neartalk)
            .setContentTitle("$friendName is nearby")
            .setContentText("$rangeHint • Open NEAR TALK to chat or call offline.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingOpen)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifId = Constants.NOTIFICATION_ID_PROXIMITY_BASE + (friendId.hashCode() and 0x0FFF)
        nm.notify(notifId, notification)
    }

    fun clearMessageNotification(peerDeviceId: String) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notifId = Constants.NOTIFICATION_ID_MESSAGE_BASE + (peerDeviceId.hashCode() and 0x0FFF)
            nm.cancel(notifId)
        }
    }
}
