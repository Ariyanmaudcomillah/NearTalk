package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.bluetooth.BleAdvertiser
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.TransportMedium
import com.example.bluetooth.WifiDirectPeer
import com.example.bluetooth.WifiDirectState
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.data.local.NearTalkDatabase
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.local.entities.TransferHistoryEntity
import com.example.data.repository.MessageRepository
import com.example.data.repository.TransferHistoryRepository
import com.example.messaging.FastShareManager
import com.example.messaging.FastShareSendOutcome
import com.example.radar.RadarSignalTier
import com.example.ui.viewmodel.RadarTransportSource
import com.example.ui.viewmodel.RadarViewModel
import com.example.util.AppLanguage
import com.example.util.ChatFileUtils
import com.example.util.Constants
import com.example.util.ShareFileCategory
import com.example.util.appStringsFor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FastShareAndRadarTest {

    @Test
    fun `chat file utils deduplicates colliding names and classifies categories`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "dedup_test_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val f1 = ChatFileUtils.resolveUniqueTargetFile(tempDir, "invoice.pdf")
            assertEquals("invoice.pdf", f1.name)
            f1.writeText("one")

            val f2 = ChatFileUtils.resolveUniqueTargetFile(tempDir, "invoice.pdf")
            assertEquals("invoice (1).pdf", f2.name)
            f2.writeText("two")

            val f3 = ChatFileUtils.resolveUniqueTargetFile(tempDir, "invoice.pdf")
            assertEquals("invoice (2).pdf", f3.name)

            assertEquals(ShareFileCategory.IMAGE, ChatFileUtils.classifyCategory("pic.png", "image/png"))
            assertEquals(ShareFileCategory.VIDEO, ChatFileUtils.classifyCategory("clip.mp4", "video/mp4"))
            assertEquals(ShareFileCategory.AUDIO, ChatFileUtils.classifyCategory("song.mp3", "audio/mpeg"))
            assertEquals(ShareFileCategory.PDF, ChatFileUtils.classifyCategory("notes.pdf", "application/pdf"))
            assertEquals(ShareFileCategory.DOCUMENT, ChatFileUtils.classifyCategory("sheet.xlsx", null))
            assertEquals(ShareFileCategory.APK, ChatFileUtils.classifyCategory("app.apk", null))
            assertEquals(ShareFileCategory.ARCHIVE, ChatFileUtils.classifyCategory("backup.zip", null))
            assertEquals("1m 15s", ChatFileUtils.formatEta(75L))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `migration 8 to 9 creates transfer_history table and repository persists entries`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name("test_mig_8_9.db")
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(8) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    },
                )
                .build(),
        )
        val rawDb = helper.writableDatabase
        NearTalkDatabase.MIGRATION_8_9.migrate(rawDb)
        rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='transfer_history'").use { cursor ->
            assertTrue(cursor.moveToFirst())
        }
        helper.close()

        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = TransferHistoryRepository(db.transferHistoryDao())
            val item = TransferHistoryEntity(
                id = "tx-1",
                batchId = "batch-1",
                peerDeviceId = "peer-1",
                peerName = "Rafi",
                fileName = "movie.mp4",
                mimeType = "video/mp4",
                category = ShareFileCategory.VIDEO.name,
                sizeBytes = 12_345_678L,
                sha256Hex = "abcdef1234",
                sha256Verified = true,
                localPath = "/tmp/movie.mp4",
                isOutgoing = true,
                transportMedium = "Hotspot / Wi-Fi",
                status = "COMPLETED",
                avgSpeedBytesPerSec = 5_000_000L,
                createdAt = 1000L,
                completedAt = 3000L,
            )
            repo.recordTransfer(item)
            assertEquals(1, repo.allTransfers.first().size)
            assertEquals(1, repo.sentTransfers.first().size)
            assertEquals(0, repo.receivedTransfers.first().size)

            repo.deleteById("tx-1")
            assertTrue(repo.allTransfers.first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `radar fuseRadarDots merges wifi and connected peers when ble scan is empty and deduplicates`() {
        val now = 100_000L
        val peerAId = "device-alpha-001"
        val peerAShort = BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(peerAId))

        val dots = RadarViewModel.fuseRadarDots(
            bleDevices = emptyList(),
            connectedPeers = listOf(
                ConnectedPeer(
                    deviceId = peerAId,
                    displayName = "Tania",
                    nickname = "",
                    fingerprint = "FP-A",
                    isTrusted = true,
                    transportMedium = TransportMedium.WIFI_HOTSPOT,
                    remoteIpAddress = "192.168.43.2",
                ),
            ),
            wifiPeers = listOf(
                // Same peer as connected -> must deduplicate instead of duplicating dot
                WifiDiscoveredPeer(
                    deviceId = peerAId,
                    shortId = peerAShort,
                    displayName = "Tania",
                    fingerprint = "FP-A",
                    hostAddress = "192.168.43.2",
                    tcpPort = Constants.WIFI_LAN_TCP_PORT,
                    lastSeenAt = now,
                ),
                // Distinct Wi-Fi peer -> must appear on Radar!
                WifiDiscoveredPeer(
                    deviceId = "device-beta-002",
                    shortId = "B2C3D4E5",
                    displayName = "Nabil",
                    fingerprint = "FP-B",
                    hostAddress = "192.168.43.5",
                    tcpPort = Constants.WIFI_LAN_TCP_PORT,
                    lastSeenAt = now,
                ),
            ),
            wifiDirectState = WifiDirectState(
                peers = listOf(
                    WifiDirectPeer(deviceAddress = "02:11:22:33:44:55", deviceName = "Sakib", status = 3),
                ),
            ),
            savedDevices = listOf(
                DeviceEntity(
                    id = peerAId,
                    displayName = "Tania",
                    nickname = "Tania",
                    publicKeyFingerprint = "FP-A",
                    isTrusted = true,
                ),
            ),
            nowMs = now,
            wifiRttByPeerId = mapOf("device-beta-002" to 10L),
        )

        assertEquals(3, dots.size)
        val tania = dots.firstOrNull { it.displayName == "Tania" }
        val nabil = dots.firstOrNull { it.displayName == "Nabil" }
        val sakib = dots.firstOrNull { it.displayName == "Sakib" }

        assertNotNull(tania)
        assertEquals(RadarTransportSource.CONNECTED, tania?.transportSource)
        assertTrue(tania?.isConnected == true)

        assertNotNull(nabil)
        assertEquals(RadarTransportSource.WIFI_LAN, nabil?.transportSource)
        assertEquals("192.168.43.5", nabil?.wifiHostAddress)
        assertEquals(-46, nabil?.rssi)
        assertEquals(RadarSignalTier.STRONG, nabil?.signalTier)

        assertNotNull(sakib)
        assertEquals(RadarTransportSource.WIFI_DIRECT, sakib?.transportSource)
        assertEquals("02:11:22:33:44:55", sakib?.wifiDirectAddress)
    }

    @Test
    fun `fast share v2 loopback verifies sha256 rejects tamper and resumes from partial block offset`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val db = Room.inMemoryDatabaseBuilder(app, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val headerTag = ByteArray(16) { (it + 1).toByte() }
        val incomingReceived = CompletableDeferred<MessageEntity>()

        val manager = FastShareManager(
            context = app,
            connectionManager = app.container.connectionManager,
            messageRepository = MessageRepository(db.messageDao()),
            scope = scope,
            localDeviceIdProvider = { "peer-receiver" },
            onIncomingFileCompleted = { entity ->
                if (!incomingReceived.isCompleted) incomingReceived.complete(entity)
            },
            tcpPort = 0, // Ephemeral free localhost port
            requireReceiverApproval = false,
            encryptFastShareFn = { _, _, plain, len -> headerTag + plain.copyOf(len) },
            decryptFastShareFn = { _, _, cipher ->
                if (cipher.size <= headerTag.size) null else cipher.copyOfRange(headerTag.size, cipher.size)
            },
        )

        val payloadBytes = ByteArray(800_000) { idx -> ((idx * 31 + 7) % 251).toByte() }
        val srcFile = File(app.cacheDir, "fastshare_src_${System.currentTimeMillis()}.bin").apply {
            writeBytes(payloadBytes)
        }
        val expectedSha = ChatFileUtils.computeSha256Hex(srcFile)

        try {
            manager.start()
            var waited = 0
            while (manager.listeningPort <= 0 && waited < 3000) {
                delay(25L)
                waited += 25
            }
            val port = manager.listeningPort
            assertTrue("Expected bound ephemeral port, got $port", port > 0)

            val transferId = "fs-resume-${System.currentTimeMillis()}"
            // Pre-populate first 512 KB chunk + meta as if interrupted mid-transfer
            val partialFile = ChatFileUtils.prepareFastSharePartFile(app, transferId)
            partialFile.writeBytes(payloadBytes.copyOfRange(0, Constants.FAST_SHARE_CHUNK_BYTES))
            ChatFileUtils.writeFastSharePartMeta(
                context = app,
                transferId = transferId,
                totalBytes = payloadBytes.size.toLong(),
                sha256Hex = expectedSha,
                chunkBytes = Constants.FAST_SHARE_CHUNK_BYTES,
            )

            val outEntity = MessageEntity(
                id = transferId,
                conversationId = "peer-receiver",
                senderId = "peer-sender",
                receiverId = "peer-receiver",
                content = "📎 payload.bin",
                timestamp = 12_345L,
                status = MessageStatus.PENDING,
                sequenceNumber = 1L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = MessageContentType.FILE,
                attachmentName = "payload.bin",
                attachmentSizeBytes = payloadBytes.size.toLong(),
                attachmentMimeType = "application/octet-stream",
            )

            // 1. Mismatched SHA-256 must fail receiver verification
            val mismatchOutcome = manager.sendFileWithOutcome(
                entity = outEntity.copy(id = "$transferId-bad"),
                file = srcFile,
                explicitTarget = "127.0.0.1" to port,
                precomputedSha256 = "0".repeat(64),
            )
            assertTrue(mismatchOutcome is FastShareSendOutcome.Failure)

            // 2. Resumed transfer with matching SHA-256 skips first 512 KB block and commits byte-identical file
            val outcome = manager.sendFileWithOutcome(
                entity = outEntity,
                file = srcFile,
                explicitTarget = "127.0.0.1" to port,
                precomputedSha256 = expectedSha,
            )
            assertTrue("Expected Success, got $outcome", outcome is FastShareSendOutcome.Success)
            val success = outcome as FastShareSendOutcome.Success
            assertEquals(expectedSha, success.sha256Hex)
            assertEquals(Constants.FAST_SHARE_CHUNK_BYTES.toLong(), success.resumedFromBytes)

            val delivered = withTimeout(5_000L) { incomingReceived.await() }
            val savedPath = delivered.mediaPath
            assertNotNull(savedPath)
            val savedFile = File(savedPath!!)
            assertTrue(savedFile.exists())
            assertArrayEquals(payloadBytes, savedFile.readBytes())
            assertFalse(partialFile.exists())
            savedFile.delete()
            ChatFileUtils.deleteFastSharePartAndMeta(app, "$transferId-bad")
        } finally {
            manager.stop()
            scope.cancel()
            srcFile.delete()
            db.close()
        }
    }

    @Test
    fun `english and bengali locale strings define fast share hub copy`() {
        listOf(appStringsFor(AppLanguage.ENGLISH), appStringsFor(AppLanguage.BENGALI)).forEach { s ->
            assertTrue(s.shareHubTitle.isNotBlank())
            assertTrue(s.shareSendAction.isNotBlank())
            assertTrue(s.shareReceiveAction.isNotBlank())
            assertTrue(s.shareNearbyTitle.isNotBlank())
            assertTrue(s.shareConnectingTitle.isNotBlank())
            assertTrue(s.shareSelectFilesTitle.isNotBlank())
            assertTrue(s.shareProgressTitle.isNotBlank())
            assertTrue(s.shareCompletedTitle.isNotBlank())
            assertTrue(s.shareHistoryTitle.isNotBlank())
        }
    }
}
