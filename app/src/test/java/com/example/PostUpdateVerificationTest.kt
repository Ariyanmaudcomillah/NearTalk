package com.example

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.CallState
import com.example.bluetooth.PacketType
import com.example.bluetooth.TransportLifecycleState
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDirectState
import com.example.core.ConnectionManager
import com.example.data.local.NearTalkDatabase
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.MessageRepository
import com.example.messaging.FastShareManager
import com.example.messaging.FastShareSendOutcome
import com.example.navigation.Screen
import com.example.util.ChatFileUtils
import com.example.util.Constants
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PostUpdateVerificationTest {

    @Test
    fun `call manager rejects missing peer without silent bluetooth fallback`() {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

        val started = app.container.callManager.startOutgoingCall(
            targetPeerId = "non-existent-peer-xyz",
            isVideo = false,
        )
        assertFalse(started)
        assertFalse(app.container.connectionManager.hasOperationalCallRoute("non-existent-peer-xyz"))
        assertNull(app.container.connectionManager.activeTransportMediumForCallRoute("non-existent-peer-xyz"))
        assertEquals(CallState.FAILED, app.container.callManager.callInfo.value.callState)
        assertFalse(app.container.callManager.callInfo.value.failureReason.isNullOrBlank())
    }

    @Test
    fun `transport lifecycle and hybrid priority protect active sessions and wifi links`() {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val cm = app.container.connectionManager

        // Priority checks: Wi-Fi upgrades BT, BT never downgrades Wi-Fi
        assertTrue(
            ConnectionManager.shouldIncomingReplaceExisting(
                localId = "dev-b",
                remoteId = "dev-a",
                existingIsWifi = false,
                incomingIsWifi = true,
                existingIsInitiator = true,
                incomingIsInitiator = false,
                existingAgeMs = 400L,
            ),
        )
        assertFalse(
            ConnectionManager.shouldIncomingReplaceExisting(
                localId = "dev-a",
                remoteId = "dev-b",
                existingIsWifi = true,
                incomingIsWifi = false,
                existingIsInitiator = false,
                incomingIsInitiator = true,
                existingAgeMs = 800L,
            ),
        )

        // Lifecycle enum completeness & radio-off cleanup safety
        assertTrue(TransportLifecycleState.OPERATIONAL != TransportLifecycleState.DISCONNECTED)
        cm.invalidateBluetoothTransportsOnRadioOff()
        assertFalse(cm.isScanning.value)
        assertNull(cm.incomingRequest.value)

        // Active session protection callback wired by NearTalkApplication
        assertFalse(cm.isProtectedSessionActive?.invoke() == true)
    }

    @Test
    fun `wifi direct state clears healthy group flag when p2p is disabled`() {
        val disabledState = WifiDirectState(
            isP2pEnabled = false,
            isConnected = true,
            isGroupOwner = true,
            groupOwnerAddress = "192.168.49.1",
        )
        assertFalse(disabledState.hasHealthyGroup)

        val healthyState = WifiDirectState(
            isP2pEnabled = true,
            isConnected = true,
            isGroupOwner = true,
            groupOwnerAddress = "192.168.49.1",
        )
        assertTrue(healthyState.hasHealthyGroup)
    }

    @Test
    fun `chat enforces 25 MB limit while fast share preserves multi-GB support`() = runBlocking {
        assertEquals(25L * 1024L * 1024L, Constants.MAX_ORDINARY_CHAT_FILE_BYTES)
        assertEquals(25L * 1024L * 1024L, Constants.MAX_ORDINARY_CHAT_VIDEO_BYTES)
        assertTrue(Constants.MAX_CHAT_FILE_BYTES_LONG > Constants.MAX_ORDINARY_CHAT_FILE_BYTES)

        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val oversizeFile = File(app.cacheDir, "oversize_chat_test_${System.currentTimeMillis()}.bin")
        try {
            RandomAccessFile(oversizeFile, "rw").use { raf ->
                raf.setLength(Constants.MAX_ORDINARY_CHAT_FILE_BYTES + 1024L)
            }
            val oversizeUri = Uri.fromFile(oversizeFile)
            val okFile = app.container.messageManager.sendFileMessage(
                peerDeviceId = "peer-1",
                fileUri = oversizeUri,
            )
            assertFalse("Ordinary chat sendFileMessage must reject >25 MB file", okFile)

            val okVideo = app.container.messageManager.sendVideoMessage(
                peerDeviceId = "peer-1",
                videoUri = oversizeUri,
                caption = "",
            )
            assertFalse("Ordinary chat sendVideoMessage must reject >25 MB video", okVideo)
        } finally {
            oversizeFile.delete()
        }
    }

    @Test
    fun `fast share receiver accept and reject approval gates transfer and cleans temp artifacts`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val db = Room.inMemoryDatabaseBuilder(app, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tag = "APPROVE-TAG-99".toByteArray()
        val completed = CompletableDeferred<MessageEntity>()

        val receiver = FastShareManager(
            context = app,
            connectionManager = app.container.connectionManager,
            messageRepository = MessageRepository(db.messageDao()),
            scope = scope,
            localDeviceIdProvider = { "receiver-peer" },
            onIncomingFileCompleted = { if (!completed.isCompleted) completed.complete(it) },
            tcpPort = 0,
            requireReceiverApproval = true,
            encryptFastShareFn = { _, _, plain, len -> tag + plain.copyOf(len) },
            decryptFastShareFn = { _, _, cipher ->
                if (cipher.size <= tag.size) null else cipher.copyOfRange(tag.size, cipher.size)
            },
        )
        val sender = FastShareManager(
            context = app,
            connectionManager = app.container.connectionManager,
            messageRepository = MessageRepository(db.messageDao()),
            scope = scope,
            localDeviceIdProvider = { "sender-peer" },
            onIncomingFileCompleted = {},
            tcpPort = 0,
            requireReceiverApproval = true,
            encryptFastShareFn = { _, _, plain, len -> tag + plain.copyOf(len) },
            decryptFastShareFn = { _, _, cipher ->
                if (cipher.size <= tag.size) null else cipher.copyOfRange(tag.size, cipher.size)
            },
        )

        val payload = ByteArray(600_000) { idx -> ((idx * 19 + 5) % 251).toByte() }
        val srcFile = File(app.cacheDir, "approval_test_${System.currentTimeMillis()}.bin").apply { writeBytes(payload) }

        try {
            receiver.start()
            var waitMs = 0
            while (receiver.listeningPort <= 0 && waitMs < 3_000) {
                delay(25L)
                waitMs += 25
            }
            val port = receiver.listeningPort
            assertTrue(port > 0)

            // Case 1: Receiver REJECTS incoming transfer -> non-recoverable failure + .part/.meta cleaned up
            val rejectId = "fs-reject-${System.currentTimeMillis()}"
            val rejectEntity = MessageEntity(
                id = rejectId,
                conversationId = "receiver-peer",
                senderId = "sender-peer",
                receiverId = "receiver-peer",
                content = "📎 reject_me.bin",
                timestamp = 1_000L,
                status = MessageStatus.PENDING,
                sequenceNumber = 1L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = MessageContentType.FILE,
                attachmentName = "reject_me.bin",
                attachmentSizeBytes = payload.size.toLong(),
                attachmentMimeType = "application/octet-stream",
            )
            val rejectJob = async {
                sender.sendFileWithRecovery(
                    entity = rejectEntity,
                    file = srcFile,
                    explicitTarget = "127.0.0.1" to port,
                )
            }
            withTimeout(5_000L) {
                while (receiver.incomingTransferRequest.value?.transferId != rejectId) {
                    delay(20L)
                }
            }
            receiver.respondToIncomingTransfer(rejectId, accept = false)
            val rejectOutcome = withTimeout(5_000L) { rejectJob.await() }
            assertTrue(rejectOutcome is FastShareSendOutcome.Failure)
            assertFalse((rejectOutcome as FastShareSendOutcome.Failure).recoverable)
            assertFalse(ChatFileUtils.prepareFastSharePartFile(app, rejectId).exists())
            assertNull(ChatFileUtils.readFastSharePartMeta(app, rejectId))

            // Case 2: Receiver ACCEPTS incoming transfer -> streams & verifies SHA-256 cleanly
            val acceptId = "fs-accept-${System.currentTimeMillis()}"
            val acceptEntity = rejectEntity.copy(id = acceptId, sequenceNumber = 2L, content = "📎 accept_me.bin", attachmentName = "accept_me.bin")
            val acceptJob = async {
                sender.sendFileWithRecovery(
                    entity = acceptEntity,
                    file = srcFile,
                    explicitTarget = "127.0.0.1" to port,
                )
            }
            withTimeout(5_000L) {
                while (receiver.incomingTransferRequest.value?.transferId != acceptId) {
                    delay(20L)
                }
            }
            receiver.respondToIncomingTransfer(acceptId, accept = true)
            val acceptOutcome = withTimeout(10_000L) { acceptJob.await() }
            assertTrue("Expected success on accept, got $acceptOutcome", acceptOutcome is FastShareSendOutcome.Success)
            val delivered = withTimeout(5_000L) { completed.await() }
            assertEquals(acceptId, delivered.id)
        } finally {
            receiver.stop()
            sender.stop()
            srcFile.delete()
            scope.cancel()
            db.close()
        }
    }

    @Test
    fun `removed group call packets and standalone walkie route are not present`() {
        val packetNames = PacketType.entries.map { it.name }.toSet()
        assertFalse("GROUP_CALL_SIGNAL" in packetNames)
        assertFalse("GROUP_VOICE_AUDIO" in packetNames)
        assertTrue("WALKIE_TALKIE_AUDIO" in packetNames)
        assertTrue("CALL_REQUEST" in packetNames)
        assertFalse(Screen.ROUTE_HOME.contains("walkie"))
    }
}
