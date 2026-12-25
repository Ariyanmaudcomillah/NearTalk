package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDirectPeer
import com.example.bluetooth.WifiDirectState
import com.example.core.ConnectionManager
import com.example.data.local.NearTalkDatabase
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.repository.MessageRepository
import com.example.messaging.FastShareManager
import com.example.messaging.FastShareSendOutcome
import com.example.util.ChatFileUtils
import com.example.util.ConnectionDiagnostics
import com.example.util.Constants
import com.example.util.DiagnosticEvent
import com.example.util.QrPairingUtils
import com.example.wifi.WifiDirectManager
import com.example.wifi.WifiDirectManager.P2pJoinDecision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FileShareAndStabilityTest {

    @Test
    fun `FS-1 wifi direct preserves healthy A-B group and routes 3rd peer C to fallback`() {
        // Device B is connected as a P2P client to Group Owner A
        val clientStateAB = WifiDirectState(
            isP2pEnabled = true,
            isConnected = true,
            isGroupOwner = false,
            groupOwnerAddress = "192.168.49.1",
            groupOwnerDeviceAddress = "AA:BB:CC:DD:EE:01",
            clientCount = 1,
            maxClientCapacity = Constants.WIFI_DIRECT_MAX_CLIENTS,
        )

        // When attempting to connect a 3rd device C while already in healthy A-B client group,
        // Android P2P client cannot host another concurrent P2P group -> OVERFLOW_USE_FALLBACK preserves A-B
        assertEquals(
            P2pJoinDecision.OVERFLOW_USE_FALLBACK,
            WifiDirectManager.decideJoinAction(clientStateAB, "AA:BB:CC:DD:EE:03"),
        )
        assertFalse(clientStateAB.canAcceptAdditionalPeer("AA:BB:CC:DD:EE:03"))
        assertTrue(clientStateAB.canAcceptAdditionalPeer("AA:BB:CC:DD:EE:01"))
        assertEquals(
            P2pJoinDecision.ALREADY_IN_GROUP,
            WifiDirectManager.decideJoinAction(clientStateAB, "AA:BB:CC:DD:EE:01"),
        )

        // When hosting as Group Owner (A), additional peers are allowed up to capacity, then overflow
        val goWithRoom = WifiDirectState(
            isP2pEnabled = true,
            isConnected = true,
            isGroupOwner = true,
            groupOwnerAddress = "192.168.49.1",
            connectedClients = listOf(
                WifiDirectPeer(
                    deviceAddress = "AA:BB:CC:DD:EE:02",
                    deviceName = "Phone B",
                    status = 0,
                ),
            ),
            clientCount = 1,
            maxClientCapacity = 2,
        )
        assertEquals(
            P2pJoinDecision.ALLOW_GO_INVITE,
            WifiDirectManager.decideJoinAction(goWithRoom, "AA:BB:CC:DD:EE:03"),
        )
        assertEquals(
            P2pJoinDecision.ALREADY_IN_GROUP,
            WifiDirectManager.decideJoinAction(goWithRoom, "AA:BB:CC:DD:EE:02"),
        )

        val goFull = goWithRoom.copy(
            connectedClients = listOf(
                WifiDirectPeer(deviceAddress = "AA:BB:CC:DD:EE:02", deviceName = "Phone B", status = 0),
                WifiDirectPeer(deviceAddress = "AA:BB:CC:DD:EE:03", deviceName = "Phone C", status = 0),
            ),
            clientCount = 2,
            maxClientCapacity = 2,
        )
        assertEquals(
            P2pJoinDecision.OVERFLOW_USE_FALLBACK,
            WifiDirectManager.decideJoinAction(goFull, "AA:BB:CC:DD:EE:04"),
        )
    }

    @Test
    fun `FS-2 strict transport priority enforces Wi-Fi Direct over Local Wi-Fi over Bluetooth and blocks BT downgrade`() {
        assertTrue(
            ConnectionManager.transportPriorityRank(TransportMedium.WIFI_DIRECT) >
                ConnectionManager.transportPriorityRank(TransportMedium.WIFI_HOTSPOT),
        )
        assertTrue(
            ConnectionManager.transportPriorityRank(TransportMedium.WIFI_HOTSPOT) >
                ConnectionManager.transportPriorityRank(TransportMedium.BLUETOOTH),
        )

        // Wi-Fi Direct upgrades existing Local Wi-Fi Hotspot or Bluetooth
        assertTrue(
            ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-b",
                remoteId = "peer-a",
                existingIsWifi = true,
                incomingIsWifi = true,
                existingIsInitiator = true,
                incomingIsInitiator = false,
                existingAgeMs = 1_000L,
                existingMedium = TransportMedium.WIFI_HOTSPOT,
                incomingMedium = TransportMedium.WIFI_DIRECT,
                existingHealthy = true,
            ),
        )

        // Bluetooth MUST NEVER downgrade a healthy Wi-Fi Direct or Local Wi-Fi session, even after 4 hours idle!
        val fourHoursMs = 4L * 60L * 60L * 1000L
        assertFalse(
            ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-a",
                remoteId = "peer-b",
                existingIsWifi = true,
                incomingIsWifi = false,
                existingIsInitiator = true,
                incomingIsInitiator = true,
                existingAgeMs = fourHoursMs,
                existingMedium = TransportMedium.WIFI_DIRECT,
                incomingMedium = TransportMedium.BLUETOOTH,
                existingHealthy = true,
            ),
        )
        assertFalse(
            ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-a",
                remoteId = "peer-b",
                existingIsWifi = true,
                incomingIsWifi = false,
                existingIsInitiator = false,
                incomingIsInitiator = true,
                existingAgeMs = 60_000L,
                existingMedium = TransportMedium.WIFI_HOTSPOT,
                incomingMedium = TransportMedium.BLUETOOTH,
                existingHealthy = true,
            ),
        )
    }

    @Test
    fun `FS-3 heartbeat evaluation probes before disconnecting and distinguishes Doze stall from dead socket`() {
        // Normal active link within heartbeat timeout window
        assertEquals(false to false, ConnectionManager.evaluateHeartbeatWindow(12_000L, probeAckReceived = false))

        // Idle past timeout (Doze wake), probe answered within grace period -> stays alive
        assertEquals(true to false, ConnectionManager.evaluateHeartbeatWindow(45_000L, probeAckReceived = true))

        // Idle past timeout, probe unanswered after grace period -> hard timeout
        assertEquals(true to true, ConnectionManager.evaluateHeartbeatWindow(45_000L, probeAckReceived = false))
    }

    @Test
    fun `FS-4 unified QR pairing validates own identity, trusts friend, and avoids redundant glare`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val cm = app.container.connectionManager
        val localProfile = app.container.identityManager.currentProfile()

        val selfQr = QrPairingUtils.parsePayloadString(
            QrPairingUtils.buildPayloadString(
                deviceId = localProfile.deviceId,
                displayName = localProfile.displayName,
                fingerprint = app.container.securityManager.getLocalFingerprint(),
            ),
        )!!
        val selfResult = cm.pairAndConnectFromQr(selfQr)
        assertTrue(selfResult.contains("own NEAR TALK QR", ignoreCase = true))

        val friendId = "qr-friend-${System.currentTimeMillis()}"
        val friendQr = QrPairingUtils.parsePayloadString(
            QrPairingUtils.buildPayloadString(
                deviceId = friendId,
                displayName = "Rafi",
                fingerprint = "AB:CD:EF:12:34:56",
            ),
        )!!
        val pairResult = cm.pairAndConnectFromQr(friendQr)
        assertTrue(pairResult.contains("Verified & trusted Rafi"))
        assertTrue(app.container.deviceRepository.isTrusted(friendId))
    }

    @Test
    fun `FS-5 fastshare recovers dropped transfer endpoint, resumes from checkpoint, and verifies SHA-256`() = runBlocking {
        ConnectionDiagnostics.clear()
        val app = ApplicationProvider.getApplicationContext<Context>()
        val realApp = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val db = Room.inMemoryDatabaseBuilder(app, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val msgRepo = MessageRepository(db.messageDao())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val incomingDone = CompletableDeferred<MessageEntity>()
        val tag = "REC-TAG-1234".toByteArray()

        val manager = FastShareManager(
            context = app,
            connectionManager = realApp.container.connectionManager,
            messageRepository = msgRepo,
            scope = scope,
            localDeviceIdProvider = { "sender-dev" },
            onIncomingFileCompleted = { entity -> incomingDone.complete(entity) },
            tcpPort = 0,
            requireReceiverApproval = false,
            encryptFastShareFn = { _, _, plain, len -> tag + plain.copyOfRange(0, len) },
            decryptFastShareFn = { _, _, cipher ->
                if (cipher.size <= tag.size) null else cipher.copyOfRange(tag.size, cipher.size)
            },
        )

        val payload = ByteArray(750_000) { idx -> ((idx * 17 + 3) % 251).toByte() }
        val srcFile = File(app.cacheDir, "fs5_src_${System.currentTimeMillis()}.bin").apply { writeBytes(payload) }
        val sha256 = ChatFileUtils.computeSha256Hex(srcFile)

        try {
            manager.start()
            var waited = 0
            while (manager.listeningPort <= 0 && waited < 3_000) {
                delay(25L)
                waited += 25
            }
            val livePort = manager.listeningPort
            assertTrue(livePort > 0)

            val transferId = "fs5-tx-${System.currentTimeMillis()}"
            // Pre-seed 512 KB partial checkpoint as if interrupted before recovery
            val part = ChatFileUtils.prepareFastSharePartFile(app, transferId)
            part.writeBytes(payload.copyOfRange(0, Constants.FAST_SHARE_CHUNK_BYTES))
            ChatFileUtils.writeFastSharePartMeta(
                context = app,
                transferId = transferId,
                totalBytes = payload.size.toLong(),
                sha256Hex = sha256,
                chunkBytes = Constants.FAST_SHARE_CHUNK_BYTES,
            )

            val entity = MessageEntity(
                id = transferId,
                conversationId = "receiver-dev",
                senderId = "sender-dev",
                receiverId = "receiver-dev",
                content = "📎 archive.bin",
                timestamp = 55_000L,
                status = MessageStatus.PENDING,
                sequenceNumber = 1L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = MessageContentType.FILE,
                attachmentName = "archive.bin",
                attachmentSizeBytes = payload.size.toLong(),
                attachmentMimeType = "application/octet-stream",
            )

            // First call lacks an endpoint (simulates transient Wi-Fi drop); onRecoverTarget supplies the restored endpoint!
            val recoverCalls = AtomicInteger(0)
            val outcome = manager.sendFileWithRecovery(
                entity = entity,
                file = srcFile,
                explicitTarget = null,
                precomputedSha256 = sha256,
                maxRetries = 2,
                onRecoverTarget = {
                    recoverCalls.incrementAndGet()
                    "127.0.0.1" to livePort
                },
            )
            assertTrue("Expected Success after recovery, got $outcome", outcome is FastShareSendOutcome.Success)
            val success = outcome as FastShareSendOutcome.Success
            assertEquals(1, recoverCalls.get())
            assertEquals(Constants.FAST_SHARE_CHUNK_BYTES.toLong(), success.resumedFromBytes)
            assertEquals(sha256, success.sha256Hex)

            val delivered = withTimeout(5_000L) { incomingDone.await() }
            val savedFile = File(delivered.mediaPath!!)
            assertTrue(savedFile.exists())
            assertArrayEquals(payload, savedFile.readBytes())
            savedFile.delete()

            assertTrue(
                "Expected FILE_TRANSFER_RESUMED diagnostic event",
                ConnectionDiagnostics.countOf(DiagnosticEvent.FILE_TRANSFER_RESUMED) >= 1,
            )
        } finally {
            manager.stop()
            scope.cancel()
            srcFile.delete()
            db.close()
        }
    }
}
