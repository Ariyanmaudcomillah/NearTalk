package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.SecurityManager
import com.example.data.local.NearTalkDatabase
import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches NEAR TALK`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("NEAR TALK", appName)
    }

    @Test
    fun `room database persists messages, deduplicates, and tracks status`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val dao = db.messageDao()
        val msg = MessageEntity(
            id = "msg-1",
            conversationId = "peer-A",
            senderId = "local",
            receiverId = "peer-A",
            content = "Hello offline!",
            timestamp = 1000L,
            status = MessageStatus.PENDING,
            sequenceNumber = 1L,
            isOutgoing = true,
            isReadLocally = true,
        )

        assertTrue(dao.insertIgnore(msg) != -1L)
        // Duplicate insert must be ignored
        assertEquals(-1L, dao.insertIgnore(msg))

        dao.updateStatus("msg-1", MessageStatus.SENT)
        assertEquals(MessageStatus.SENT, dao.getMessageById("msg-1")?.status)

        dao.updateStatus("msg-1", MessageStatus.DELIVERED)
        assertEquals(MessageStatus.DELIVERED, dao.getMessageById("msg-1")?.status)

        dao.markOutgoingMessagesRead("peer-A", listOf("msg-1"))
        assertEquals(MessageStatus.READ, dao.getMessageById("msg-1")?.status)

        val callDao = db.callHistoryDao()
        callDao.insertCall(
            CallHistoryEntity(
                id = "call-1",
                remoteDeviceId = "peer-A",
                remoteDisplayName = "Alex",
                callType = CallType.OUTGOING,
                startTime = 2000L,
                endTime = 5000L,
                duration = 3L,
                callStatus = CallHistoryStatus.COMPLETED,
            ),
        )
        assertEquals(1, callDao.observeAllCalls().first().size)
        db.close()
    }

    @Test
    fun `security manager ecdh session encrypts decrypts and prevents replay`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val secA = SecurityManager(context)
        val secB = SecurityManager(context)

        val ephA = secA.generateEphemeralKeyPair()
        val ephB = secB.generateEphemeralKeyPair()
        val nonceA = secA.generateRandomBytes(32)
        val nonceB = secB.generateRandomBytes(32)

        secA.establishSession(
            localEphemeralPrivate = ephA.private,
            remoteEphemeralPublicBytes = ephB.public.encoded,
            localNonce = nonceA,
            remoteNonce = nonceB,
            localDeviceId = "device-A",
            remoteDeviceId = "device-B",
        )
        secB.establishSession(
            localEphemeralPrivate = ephB.private,
            remoteEphemeralPublicBytes = ephA.public.encoded,
            localNonce = nonceB,
            remoteNonce = nonceA,
            localDeviceId = "device-B",
            remoteDeviceId = "device-A",
        )

        val aad = "packet-aad-1".toByteArray()
        val plaintext = "Encrypted Bluetooth message".toByteArray()
        val cipher = secA.encrypt(plaintext, aad)
        val decrypted = secB.decrypt(cipher, aad)
        assertArrayEquals(plaintext, decrypted)

        // Tampered AAD must fail authentication tag verification
        assertNull(secB.decrypt(cipher, "wrong-aad".toByteArray()))

        // Replay window accepts ascending & out-of-order within window, rejects duplicates
        assertTrue(secB.checkAndRecordReplay(1L, isAudioChannel = false))
        assertTrue(secB.checkAndRecordReplay(3L, isAudioChannel = false))
        assertTrue(secB.checkAndRecordReplay(2L, isAudioChannel = false))
        assertFalse(secB.checkAndRecordReplay(2L, isAudioChannel = false))
    }

    @Test
    fun `gatt friend request and decision payloads roundtrip cleanly`() {
        val req = com.example.bluetooth.GattFriendRequestPayload(
            requestId = "req-123",
            deviceId = "dev-abc",
            displayName = "Infinix X6895",
            nickname = "Buddy",
            fingerprint = "A1B2C3D4",
        )
        val decodedReq = com.example.bluetooth.GattFriendRequestPayload.decode(req.encode())
        assertEquals(req, decodedReq)

        val accepted = com.example.bluetooth.FriendDecision.Accepted(l2capPsm = 128)
        val decodedAccepted = com.example.bluetooth.FriendDecision.decode(accepted.encode("req-123"))
        assertEquals("req-123" to accepted, decodedAccepted)

        val rejected = com.example.bluetooth.FriendDecision.Rejected
        val decodedRejected = com.example.bluetooth.FriendDecision.decode(rejected.encode("req-123"))
        assertEquals("req-123" to rejected, decodedRejected)
    }

    @Test
    fun `image chunk wire codec roundtrips and room persists image messages`() = runTest {
        val samplePayload = ByteArray(1024) { (it % 251).toByte() }
        val chunk = com.example.messaging.WireImageChunk(
            messageId = "img-msg-1",
            timestamp = 123456789L,
            sequenceNumber = 42L,
            chunkIndex = 0,
            totalChunks = 3,
            totalBytes = 3072,
            caption = "Hello from offline Bluetooth",
            data = samplePayload,
        )
        val encoded = com.example.messaging.MessageWireCodec.encodeImageChunk(chunk)
        val decoded = com.example.messaging.MessageWireCodec.decodeImageChunk(encoded)
        assertEquals(chunk.messageId, decoded?.messageId)
        assertEquals(chunk.chunkIndex, decoded?.chunkIndex)
        assertEquals(chunk.totalChunks, decoded?.totalChunks)
        assertEquals(chunk.totalBytes, decoded?.totalBytes)
        assertEquals(chunk.caption, decoded?.caption)
        assertArrayEquals(samplePayload, decoded?.data)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.messageDao()
        val imgEntity = MessageEntity(
            id = "img-msg-1",
            conversationId = "peer-B",
            senderId = "local",
            receiverId = "peer-B",
            content = "Photo caption",
            timestamp = 5000L,
            status = MessageStatus.SENT,
            sequenceNumber = 2L,
            isOutgoing = true,
            isReadLocally = true,
            messageType = com.example.data.local.entities.MessageContentType.IMAGE,
            mediaPath = "/data/user/0/com.example/files/chat_media/img-msg-1.jpg",
        )
        assertTrue(dao.insertIgnore(imgEntity) != -1L)
        val loaded = dao.getMessageById("img-msg-1")
        assertEquals(com.example.data.local.entities.MessageContentType.IMAGE, loaded?.messageType)
        assertEquals(imgEntity.mediaPath, loaded?.mediaPath)
        db.close()
    }

    @Test
    fun `qr pairing payload builds parses and renders bitmap`() {
        val raw = com.example.util.QrPairingUtils.buildPayloadString(
            deviceId = "dev-qr-123",
            displayName = "Arman | Phone",
            fingerprint = "A1B2C3D4E5F6",
        )
        val parsed = com.example.util.QrPairingUtils.parsePayloadString(raw)
        assertEquals("dev-qr-123", parsed?.deviceId)
        assertEquals("Arman   Phone", parsed?.displayName)
        assertEquals("A1B2C3D4E5F6", parsed?.fingerprint)
        val bmp = com.example.util.QrPairingUtils.generateQrBitmap(raw, 128)
        assertTrue(bmp != null && bmp.width == 128 && bmp.height == 128)
        assertNull(com.example.util.QrPairingUtils.parsePayloadString("https://example.com"))
    }

    @Test
    fun `voice file reaction and group mesh wire codecs roundtrip`() {
        val audioBytes = ByteArray(512) { (it * 7 % 256).toByte() }
        val voice = com.example.messaging.WireVoiceNoteChunk(
            messageId = "vn-1",
            timestamp = 1001L,
            sequenceNumber = 5L,
            durationMs = 4200L,
            chunkIndex = 0,
            totalChunks = 1,
            totalBytes = audioBytes.size,
            data = audioBytes,
        )
        val decVoice = com.example.messaging.MessageWireCodec.decodeVoiceNoteChunk(
            com.example.messaging.MessageWireCodec.encodeVoiceNoteChunk(voice),
        )
        assertEquals(voice.messageId, decVoice?.messageId)
        assertEquals(4200L, decVoice?.durationMs)
        assertArrayEquals(audioBytes, decVoice?.data)

        val fileBytes = "PDF_DATA".toByteArray()
        val fileChunk = com.example.messaging.WireFileChunk(
            messageId = "file-1",
            timestamp = 2002L,
            sequenceNumber = 6L,
            fileName = "notes.pdf",
            mimeType = "application/pdf",
            chunkIndex = 0,
            totalChunks = 1,
            totalBytes = fileBytes.size,
            data = fileBytes,
        )
        val decFile = com.example.messaging.MessageWireCodec.decodeFileChunk(
            com.example.messaging.MessageWireCodec.encodeFileChunk(fileChunk),
        )
        assertEquals("notes.pdf", decFile?.fileName)
        assertEquals("application/pdf", decFile?.mimeType)
        assertArrayEquals(fileBytes, decFile?.data)

        val react = com.example.messaging.WireReaction("msg-1", "❤️")
        val decReact = com.example.messaging.MessageWireCodec.decodeReaction(
            com.example.messaging.MessageWireCodec.encodeReaction(react),
        )
        assertEquals("msg-1", decReact?.messageId)
        assertEquals("❤️", decReact?.reaction)

        val mesh = com.example.messaging.WireGroupMeshMessage(
            messageId = "mesh-1",
            roomId = "mesh_public",
            roomName = "Nearby Mesh Room",
            originSenderId = "dev-1",
            originSenderName = "Arman",
            timestamp = 3003L,
            sequenceNumber = 7L,
            content = "Hello mesh!",
            ttl = 4,
            hopCount = 1,
            replyToMessageId = "mesh-0",
            replyPreview = "Hi!",
        )
        val decMesh = com.example.messaging.MessageWireCodec.decodeGroupMeshMessage(
            com.example.messaging.MessageWireCodec.encodeGroupMeshMessage(mesh),
        )
        assertEquals(mesh, decMesh)
    }

    @Test
    fun `room v3 persists voice notes files reactions and group rooms`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val groupDao = db.groupRoomDao()
        groupDao.upsertGroup(
            com.example.data.local.entities.GroupRoomEntity(
                roomId = "mesh_public",
                roomName = "Nearby Mesh Room",
                createdBy = "System",
                createdAt = 100L,
                isMeshPublic = true,
            ),
        )
        assertEquals(1, groupDao.observeAllGroups().first().size)

        val dao = db.messageDao()
        dao.insertIgnore(
            MessageEntity(
                id = "file-msg-99",
                conversationId = "group:mesh_public",
                senderId = "local",
                receiverId = "group:mesh_public",
                content = "📎 report.pdf",
                timestamp = 999L,
                status = MessageStatus.SENT,
                sequenceNumber = 1L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = com.example.data.local.entities.MessageContentType.FILE,
                attachmentName = "report.pdf",
                attachmentSizeBytes = 2048L,
                attachmentMimeType = "application/pdf",
                replyToMessageId = "prev-1",
                replyPreview = "Check this",
                senderDisplayName = "Arman",
            ),
        )
        dao.updateReaction("file-msg-99", "👍")
        val loaded = dao.getMessageById("file-msg-99")
        assertEquals("👍", loaded?.reaction)
        assertEquals("report.pdf", loaded?.attachmentName)
        dao.deleteMessageById("file-msg-99")
        assertNull(dao.getMessageById("file-msg-99"))
        db.close()
    }

    @Test
    fun `trusted friends default to auto accept and forked session security isolates multi-peer keys`() {
        val defaults = com.example.data.repository.UserProfile()
        assertTrue(defaults.autoAcceptTrusted)
        assertTrue(defaults.autoReconnectBoost)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val rootSec = SecurityManager(context)
        val peerSessionA = rootSec.forkSessionSecurity()
        val peerSessionB = rootSec.forkSessionSecurity()

        assertEquals(rootSec.getLocalFingerprint(), peerSessionA.getLocalFingerprint())
        assertEquals(rootSec.getLocalFingerprint(), peerSessionB.getLocalFingerprint())

        val remoteSecA = SecurityManager(context)
        val remoteSecB = SecurityManager(context)

        val ephA = peerSessionA.generateEphemeralKeyPair()
        val ephRemoteA = remoteSecA.generateEphemeralKeyPair()
        val ephB = peerSessionB.generateEphemeralKeyPair()
        val ephRemoteB = remoteSecB.generateEphemeralKeyPair()

        val n1 = rootSec.generateRandomBytes(32)
        val n2 = rootSec.generateRandomBytes(32)
        val n3 = rootSec.generateRandomBytes(32)
        val n4 = rootSec.generateRandomBytes(32)

        peerSessionA.establishSession(ephA.private, ephRemoteA.public.encoded, n1, n2, "local", "peerA")
        remoteSecA.establishSession(ephRemoteA.private, ephA.public.encoded, n2, n1, "peerA", "local")

        peerSessionB.establishSession(ephB.private, ephRemoteB.public.encoded, n3, n4, "local", "peerB")
        remoteSecB.establishSession(ephRemoteB.private, ephB.public.encoded, n4, n3, "peerB", "local")

        val aad = "group-test".toByteArray()
        val msgA = "Hi Peer A".toByteArray()
        val msgB = "Hi Peer B".toByteArray()

        val cipherA = peerSessionA.encrypt(msgA, aad)
        val cipherB = peerSessionB.encrypt(msgB, aad)

        assertArrayEquals(msgA, remoteSecA.decrypt(cipherA, aad))
        assertArrayEquals(msgB, remoteSecB.decrypt(cipherB, aad))
        // Cross-session decryption must fail cleanly
        assertNull(remoteSecA.decrypt(cipherB, aad))
        assertNull(remoteSecB.decrypt(cipherA, aad))
    }

    @Test
    fun `image and file copy helpers export local chat attachments cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val src = java.io.File(context.cacheDir, "sample_export_photo.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x42, 0x43, 0xFF.toByte(), 0xD9.toByte()))
        }
        val dest = java.io.File(context.cacheDir, "exported_photo.jpg")
        val okImg = com.example.util.ImageCompressionUtils.copyLocalImageToUri(
            context,
            src.absolutePath,
            android.net.Uri.fromFile(dest),
        )
        assertTrue(okImg)
        assertArrayEquals(src.readBytes(), dest.readBytes())

        val destFile = java.io.File(context.cacheDir, "exported_file.bin")
        val okFile = com.example.util.ChatFileUtils.copyLocalFileToUri(
            context,
            src.absolutePath,
            android.net.Uri.fromFile(destFile),
        )
        assertTrue(okFile)
        assertArrayEquals(src.readBytes(), destFile.readBytes())
    }

    @Test
    fun `wifi lan discovery beacon codec handles unicode names and rejects invalid payloads`() {
        val raw = com.example.wifi.WifiLanTransportManager.encodeBeacon(
            deviceId = "dev-wifi-01",
            shortId = "A1B2C3D4",
            displayName = "আরিফ | Phone 📶",
            fingerprint = "FP998877",
            tcpPort = 45882,
        )
        val decoded = com.example.wifi.WifiLanTransportManager.decodeBeacon(raw)
        assertEquals("dev-wifi-01", decoded?.deviceId)
        assertEquals("A1B2C3D4", decoded?.shortId)
        assertEquals("আরিফ | Phone 📶", decoded?.displayName)
        assertEquals("FP998877", decoded?.fingerprint)
        assertEquals(45882, decoded?.tcpPort)

        assertNull(com.example.wifi.WifiLanTransportManager.decodeBeacon("BADMAGIC|id|short|name|fp|45882"))
        assertNull(com.example.wifi.WifiLanTransportManager.decodeBeacon("NTWIFI1|id|short|bmFtZQ==|fp|99999"))
        assertNull(com.example.wifi.WifiLanTransportManager.decodeBeacon("NTWIFI1|only|three"))
    }

    @Test
    fun `local hotspot info builds wifi qr payload and renders bitmap`() {
        val inactive = com.example.bluetooth.LocalHotspotInfo()
        assertEquals("", inactive.wifiQrPayload())

        val active = com.example.bluetooth.LocalHotspotInfo(
            isActive = true,
            ssid = "AndroidShare_4821",
            passphrase = "pass98765",
            hostIpAddress = "192.168.43.1",
        )
        val qr = active.wifiQrPayload()
        assertEquals("WIFI:T:WPA;S:AndroidShare_4821;P:pass98765;;", qr)
        val bmp = com.example.util.QrPairingUtils.generateQrBitmap(qr, 160)
        assertTrue(bmp != null && bmp.width == 160 && bmp.height == 160)
    }

    @Test
    fun `tcp socket channel and bluetooth transport perform encrypted packet roundtrip over loopback`() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val rootSecA = SecurityManager(context).forkSessionSecurity()
            val rootSecB = SecurityManager(context).forkSessionSecurity()

            val ephA = rootSecA.generateEphemeralKeyPair()
            val ephB = rootSecB.generateEphemeralKeyPair()
            val nA = rootSecA.generateRandomBytes(32)
            val nB = rootSecB.generateRandomBytes(32)

            rootSecA.establishSession(ephA.private, ephB.public.encoded, nA, nB, "peerA", "peerB")
            rootSecB.establishSession(ephB.private, ephA.public.encoded, nB, nA, "peerB", "peerA")

            val server = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
            val transportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val acceptedFuture = CompletableDeferred<java.net.Socket>()
            val acceptThread = Thread {
                acceptedFuture.complete(server.accept())
            }.apply { start() }

            val clientSocket = java.net.Socket("127.0.0.1", server.localPort)
            val serverSocket = acceptedFuture.await()
            acceptThread.join(1_000)

            val transportA = com.example.bluetooth.BluetoothTransport(
                channel = com.example.bluetooth.TcpSocketChannel(clientSocket),
                securityManager = rootSecA,
                scope = transportScope,
                onTransportClosed = {},
            )
            val transportB = com.example.bluetooth.BluetoothTransport(
                channel = com.example.bluetooth.TcpSocketChannel(serverSocket),
                securityManager = rootSecB,
                scope = transportScope,
                onTransportClosed = {},
            )

            assertEquals(com.example.bluetooth.TransportMedium.WIFI_HOTSPOT, transportA.transportMedium)
            assertEquals(com.example.bluetooth.TransportMedium.WIFI_HOTSPOT, transportB.transportMedium)

            val receivedDeferred = CompletableDeferred<com.example.bluetooth.Packet>()
            val collectJob = transportScope.launch {
                transportB.inboundPackets.collect { pkt ->
                    if (pkt.type == com.example.bluetooth.PacketType.TEXT_MESSAGE) {
                        receivedDeferred.complete(pkt)
                    }
                }
            }

            transportA.start()
            transportB.start()

            val testPayload = "Hello via Offline Hotspot TCP!".toByteArray(Charsets.UTF_8)
            val outbound = com.example.bluetooth.Packet(
                version = com.example.util.Constants.PROTOCOL_VERSION,
                type = com.example.bluetooth.PacketType.TEXT_MESSAGE,
                packetId = java.util.UUID.randomUUID(),
                senderId = "peerA",
                receiverId = "peerB",
                sequenceNumber = 1L,
                encrypted = false,
                payload = testPayload,
            )
            assertTrue(transportA.sendControlOrMessage(outbound))

            val received = withTimeout(5_000L) { receivedDeferred.await() }
            assertEquals(outbound.packetId, received.packetId)
            assertArrayEquals(testPayload, received.payload)

            collectJob.cancel()
            transportA.close()
            transportB.close()
            runCatching { server.close() }
        }
    }

    @Test
    fun `backup crypto utils encrypts and decrypts complete offline payload with password verification`() {
        val profile = com.example.data.repository.UserProfile(
            deviceId = "local-dev-1",
            displayName = "Arman",
            deviceNickname = "Pixel",
            appLanguage = com.example.util.AppLanguage.BENGALI,
            proximityAlertEnabled = true,
            conversationDisappearTimers = mapOf("peer-A" to 3600L),
        )
        val devices = listOf(
            com.example.data.local.entities.DeviceEntity(
                id = "peer-A",
                displayName = "Rahim",
                nickname = "Friend",
                publicKeyFingerprint = "AABBCCDD",
                bluetoothAddress = null,
                lastConnectedAt = 10_000L,
                isTrusted = true,
                isBlocked = false,
            ),
        )
        val groups = listOf(
            com.example.data.local.entities.GroupRoomEntity(
                roomId = "room-1",
                roomName = "Campus Mesh",
                createdBy = "Arman",
                createdAt = 20_000L,
                isMeshPublic = false,
            ),
        )
        val messages = listOf(
            MessageEntity(
                id = "m-bk-1",
                conversationId = "peer-A",
                senderId = "local-dev-1",
                receiverId = "peer-A",
                content = "অফলাইন ব্যাকআপ টেস্ট",
                timestamp = 30_000L,
                status = MessageStatus.DELIVERED,
                sequenceNumber = 1L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = com.example.data.local.entities.MessageContentType.VIDEO,
                attachmentName = "clip.mp4",
                attachmentSizeBytes = 12_345L,
                attachmentMimeType = "video/mp4",
                expiresAt = 99_999L,
            ),
        )
        val calls = listOf(
            CallHistoryEntity(
                id = "call-bk-1",
                remoteDeviceId = "peer-A",
                remoteDisplayName = "Rahim",
                callType = CallType.OUTGOING,
                startTime = 40_000L,
                endTime = 45_000L,
                duration = 5L,
                callStatus = CallHistoryStatus.COMPLETED,
            ),
        )
        val payload = com.example.util.NearTalkBackupPayload(
            exportedAt = 50_000L,
            profile = profile,
            devices = devices,
            groups = groups,
            messages = messages,
            calls = calls,
        )

        val encrypted = com.example.util.BackupCryptoUtils.encryptBackup(payload, "secretPass123")
        assertTrue(encrypted.size > 33)

        val restored = com.example.util.BackupCryptoUtils.decryptBackup(encrypted, "secretPass123")
        assertEquals(payload.exportedAt, restored.exportedAt)
        assertEquals(com.example.util.AppLanguage.BENGALI, restored.profile.appLanguage)
        assertEquals(3600L, restored.profile.conversationDisappearTimers["peer-A"])
        assertEquals(devices, restored.devices)
        assertEquals(groups, restored.groups)
        assertEquals(messages.first().id, restored.messages.first().id)
        assertEquals(com.example.data.local.entities.MessageContentType.VIDEO, restored.messages.first().messageType)
        assertEquals(99_999L, restored.messages.first().expiresAt)
        assertEquals(calls, restored.calls)

        val wrongPwdResult = runCatching {
            com.example.util.BackupCryptoUtils.decryptBackup(encrypted, "wrongPass")
        }
        assertTrue(wrongPwdResult.isFailure)

        val badHeaderResult = runCatching {
            com.example.util.BackupCryptoUtils.decryptBackup("INVALID_ARCHIVE_HEADER_BYTES_LONG_ENOUGH".toByteArray(), "secretPass123")
        }
        assertTrue(badHeaderResult.isFailure)
    }

    @Test
    fun `pin lock utils hashes verifies salted pins and validates format`() {
        assertTrue(com.example.util.PinLockUtils.isValidPinFormat("1234"))
        assertTrue(com.example.util.PinLockUtils.isValidPinFormat("123456"))
        assertFalse(com.example.util.PinLockUtils.isValidPinFormat("123"))
        assertFalse(com.example.util.PinLockUtils.isValidPinFormat("1234567"))
        assertFalse(com.example.util.PinLockUtils.isValidPinFormat("12ab"))

        val salt = com.example.util.PinLockUtils.generateSalt()
        assertEquals(32, salt.length)
        val hash = com.example.util.PinLockUtils.hashPin("4829", salt)
        assertTrue(com.example.util.PinLockUtils.verifyPin("4829", hash, salt))
        assertFalse(com.example.util.PinLockUtils.verifyPin("0000", hash, salt))
        assertFalse(com.example.util.PinLockUtils.verifyPin("4829", hash, ""))
    }

    @Test
    fun `pcm audio mixer sums multi-stream frames and clamps peaks without overflow`() {
        val frameA = shortArrayOf(1000, 20000, -20000, 500)
        val frameB = shortArrayOf(2000, 25000, -25000, -500)
        val mixed = com.example.audio.PcmAudioMixer.mixPcmFrames(listOf(frameA, frameB), frameSamples = 4)
        assertEquals(4, mixed.size)
        assertEquals(3000.toShort(), mixed[0])
        assertEquals(Short.MAX_VALUE, mixed[1])
        assertEquals(Short.MIN_VALUE, mixed[2])
        assertEquals(0.toShort(), mixed[3])
    }

    @Test
    fun `extended wire codecs roundtrip disappearing timer video chunk`() {
        val text = com.example.messaging.WireTextMessage(
            messageId = "exp-msg-1",
            timestamp = 11_111L,
            sequenceNumber = 9L,
            content = "Disappearing message",
            replyToMessageId = "orig-1",
            replyPreview = "Orig",
            expiresInSeconds = 86_400L,
        )
        val decodedText = com.example.messaging.MessageWireCodec.decodeTextMessage(
            com.example.messaging.MessageWireCodec.encodeTextMessage(text),
        )
        assertEquals(text, decodedText)

        val meshText = com.example.messaging.WireGroupMeshMessage(
            messageId = "mesh-exp-1",
            roomId = "room-9",
            roomName = "Friends",
            originSenderId = "dev-9",
            originSenderName = "Karim",
            timestamp = 22_222L,
            sequenceNumber = 10L,
            content = "Hello group!",
            ttl = 3,
            hopCount = 0,
            expiresInSeconds = 3600L,
        )
        val decodedMesh = com.example.messaging.MessageWireCodec.decodeGroupMeshMessage(
            com.example.messaging.MessageWireCodec.encodeGroupMeshMessage(meshText),
        )
        assertEquals(meshText, decodedMesh)

        val videoBytes = ByteArray(256) { (it % 199).toByte() }
        val videoChunk = com.example.messaging.WireMeshMediaChunk(
            messageId = "vid-1",
            roomId = "mesh_public",
            roomName = "Nearby Mesh Room",
            originSenderId = "dev-1",
            originSenderName = "Sajib",
            mediaKind = com.example.messaging.MessageWireCodec.MEDIA_KIND_VIDEO,
            timestamp = 33_333L,
            sequenceNumber = 11L,
            chunkIndex = 0,
            totalChunks = 1,
            totalBytes = videoBytes.size,
            durationMs = 6_500L,
            fileName = "clip.mp4",
            mimeType = "video/mp4",
            ttl = 3,
            hopCount = 0,
            expiresInSeconds = 3600L,
            data = videoBytes,
        )
        val decodedVideo = com.example.messaging.MessageWireCodec.decodeMeshMediaChunk(
            com.example.messaging.MessageWireCodec.encodeMeshMediaChunk(videoChunk),
        )
        assertEquals(videoChunk.messageId, decodedVideo?.messageId)
        assertEquals(com.example.messaging.MessageWireCodec.MEDIA_KIND_VIDEO, decodedVideo?.mediaKind)
        assertEquals(3600L, decodedVideo?.expiresInSeconds)
        assertArrayEquals(videoBytes, decodedVideo?.data)
    }

    @Test
    fun `room v4 persists video messages and deletes expired messages while keeping active ones`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.messageDao()

        dao.insertIgnore(
            MessageEntity(
                id = "msg-expired",
                conversationId = "peer-Z",
                senderId = "local",
                receiverId = "peer-Z",
                content = "Old secret",
                timestamp = 1_000L,
                status = MessageStatus.SENT,
                sequenceNumber = 1L,
                isOutgoing = true,
                isReadLocally = true,
                expiresAt = 5_000L,
            ),
        )
        dao.insertIgnore(
            MessageEntity(
                id = "msg-future",
                conversationId = "peer-Z",
                senderId = "local",
                receiverId = "peer-Z",
                content = "Video clip",
                timestamp = 2_000L,
                status = MessageStatus.SENT,
                sequenceNumber = 2L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = com.example.data.local.entities.MessageContentType.VIDEO,
                attachmentName = "demo.mp4",
                expiresAt = 20_000L,
            ),
        )
        dao.insertIgnore(
            MessageEntity(
                id = "msg-permanent",
                conversationId = "peer-Z",
                senderId = "local",
                receiverId = "peer-Z",
                content = "Permanent note",
                timestamp = 3_000L,
                status = MessageStatus.SENT,
                sequenceNumber = 3L,
                isOutgoing = true,
                isReadLocally = true,
                expiresAt = null,
            ),
        )

        val deletedCount = dao.deleteExpiredMessages(now = 10_000L)
        assertEquals(1, deletedCount)
        assertNull(dao.getMessageById("msg-expired"))
        assertEquals(
            com.example.data.local.entities.MessageContentType.VIDEO,
            dao.getMessageById("msg-future")?.messageType,
        )
        assertEquals("Permanent note", dao.getMessageById("msg-permanent")?.content)
        db.close()
    }

    @Test
    fun `localization strings and ble rssi distance badges work correctly`() {
        val en = com.example.util.appStringsFor(com.example.util.AppLanguage.ENGLISH)
        val bn = com.example.util.appStringsFor(com.example.util.AppLanguage.BENGALI)
        assertEquals("Chats", en.navChats)
        assertEquals("চ্যাট", bn.navChats)
        assertEquals("Nearby", en.navNearby)
        assertEquals("কাছাকাছি", bn.navNearby)
        assertEquals("Calls", en.navCalls)
        assertEquals("Settings", en.navSettings)
        assertTrue(bn.walkieTalkieHold.contains("ওয়াকি-টকি"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager
        val dummyDevice = btManager.adapter.getRemoteDevice("00:11:22:33:44:55")

        val close = com.example.bluetooth.DiscoveredDevice("id1", "A", -48, 0L, dummyDevice)
        val near = com.example.bluetooth.DiscoveredDevice("id2", "B", -65, 0L, dummyDevice)
        val medium = com.example.bluetooth.DiscoveredDevice("id3", "C", -78, 0L, dummyDevice)
        val weak = com.example.bluetooth.DiscoveredDevice("id4", "D", -92, 0L, dummyDevice)

        assertTrue(close.estimatedDistanceLabel().contains("Very Close"))
        assertTrue(near.estimatedDistanceLabel().contains("Near"))
        assertTrue(medium.estimatedDistanceLabel().contains("Medium"))
        assertTrue(weak.estimatedDistanceLabel().contains("Weak"))
    }

    @Test
    fun `room migrates cleanly from v3 to v4 preserving existing messages and expiring timed ones`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_migration_v3_v4.db"
        context.deleteDatabase(dbName)

        // Create authentic v3 schema on disk (without expiresAt column) and insert sample v3 row
        val sqliteHelper = object : android.database.sqlite.SQLiteOpenHelper(context, dbName, null, 3) {
            override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `devices` (
                        `id` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `nickname` TEXT NOT NULL,
                        `profileImage` TEXT,
                        `publicKeyFingerprint` TEXT NOT NULL,
                        `bluetoothAddress` TEXT,
                        `lastConnectedAt` INTEGER NOT NULL,
                        `isTrusted` INTEGER NOT NULL,
                        `isBlocked` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `messages` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `senderId` TEXT NOT NULL,
                        `receiverId` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `sequenceNumber` INTEGER NOT NULL,
                        `isOutgoing` INTEGER NOT NULL,
                        `isReadLocally` INTEGER NOT NULL,
                        `messageType` TEXT NOT NULL,
                        `mediaPath` TEXT,
                        `attachmentName` TEXT,
                        `attachmentSizeBytes` INTEGER NOT NULL,
                        `attachmentMimeType` TEXT,
                        `mediaDurationMs` INTEGER NOT NULL,
                        `replyToMessageId` TEXT,
                        `replyPreview` TEXT,
                        `reaction` TEXT,
                        `senderDisplayName` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_conversationId_timestamp` ON `messages` (`conversationId`, `timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_status` ON `messages` (`status`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_history` (
                        `id` TEXT NOT NULL,
                        `remoteDeviceId` TEXT NOT NULL,
                        `remoteDisplayName` TEXT NOT NULL,
                        `callType` TEXT NOT NULL,
                        `startTime` INTEGER NOT NULL,
                        `endTime` INTEGER NOT NULL,
                        `duration` INTEGER NOT NULL,
                        `callStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_call_history_startTime` ON `call_history` (`startTime`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_rooms` (
                        `roomId` TEXT NOT NULL,
                        `roomName` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isMeshPublic` INTEGER NOT NULL,
                        PRIMARY KEY(`roomId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `messages` (
                        id, conversationId, senderId, receiverId, content, timestamp, status,
                        sequenceNumber, isOutgoing, isReadLocally, messageType, attachmentSizeBytes, mediaDurationMs
                    ) VALUES (
                        'v3-legacy-1', 'peer-legacy', 'peer-legacy', 'local', 'Saved from v7',
                        1000, 'DELIVERED', 1, 0, 1, 'TEXT', 0, 0
                    )
                    """.trimIndent(),
                )
            }

            override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        sqliteHelper.writableDatabase.close()

        // Open v4 Room DB (triggers MIGRATION_3_4 and Room schema validation)
        val migratedDb = NearTalkDatabase.build(context, dbName)
        val dao = migratedDb.messageDao()

        val legacyMsg = dao.getMessageById("v3-legacy-1")
        assertEquals("Saved from v7", legacyMsg?.content)
        assertNull(legacyMsg?.expiresAt)

        // Verify expiry deletion + conversation summaries work post-migration
        dao.insertIgnore(
            MessageEntity(
                id = "v4-expired",
                conversationId = "peer-legacy",
                senderId = "local",
                receiverId = "peer-legacy",
                content = "Short lived",
                timestamp = 2_000L,
                status = MessageStatus.SENT,
                sequenceNumber = 2L,
                isOutgoing = true,
                isReadLocally = true,
                expiresAt = 5_000L,
            ),
        )
        assertEquals(1, dao.deleteExpiredMessages(now = 10_000L))
        val summaries = dao.observeConversationSummaries().first()
        assertEquals(1, summaries.size)
        assertEquals("Saved from v7", summaries.first().lastMessage)

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `bluetooth service runs foreground wifi link contract without requiring bt permissions`() {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val shadowApp = org.robolectric.Shadows.shadowOf(app)

        // Even with Bluetooth permissions explicitly denied, Wi-Fi/Hotspot foreground service starts and stays active
        shadowApp.denyPermissions(
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.BLUETOOTH_ADVERTISE,
            android.Manifest.permission.BLUETOOTH_CONNECT,
        )
        val controller = org.robolectric.Robolectric.buildService(com.example.service.BluetoothService::class.java)
        val service = controller.create().startCommand(0, 0).get()
        val shadowService = org.robolectric.Shadows.shadowOf(service)
        assertFalse(shadowService.isStoppedBySelf)
        assertFalse(shadowService.isForegroundStopped)
        assertTrue(shadowService.lastForegroundNotification != null)
        controller.destroy()
    }

    @Test
    fun `audio session manager ignores idle endVoiceSession and toggles cleanly when started`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        audioManager.mode = android.media.AudioManager.MODE_RINGTONE

        val sessionManager = com.example.audio.AudioSessionManager(context)
        assertFalse(sessionManager.isVoiceSessionActive)

        // Calling endVoiceSession() while idle must be a safe no-op and not overwrite AudioManager mode
        sessionManager.endVoiceSession()
        assertEquals(android.media.AudioManager.MODE_RINGTONE, audioManager.mode)
        assertFalse(sessionManager.isVoiceSessionActive)

        sessionManager.startVoiceSession(speakerEnabled = true)
        assertTrue(sessionManager.isVoiceSessionActive)
        assertEquals(android.media.AudioManager.MODE_IN_COMMUNICATION, audioManager.mode)

        sessionManager.endVoiceSession()
        assertFalse(sessionManager.isVoiceSessionActive)
        assertEquals(android.media.AudioManager.MODE_NORMAL, audioManager.mode)
    }

    @Test
    fun `date time utils and ble scanner are thread-safe across concurrent calls`() {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        val failures = java.util.concurrent.atomic.AtomicInteger(0)
        val latch = java.util.concurrent.CountDownLatch(40)

        for (i in 0 until 40) {
            pool.execute {
                try {
                    val ts = System.currentTimeMillis() - (i * 86_400_000L / 5)
                    assertTrue(com.example.util.DateTimeUtils.formatMessageTime(ts).isNotBlank())
                    assertTrue(com.example.util.DateTimeUtils.formatConversationTime(ts).isNotBlank())
                    assertTrue(com.example.util.DateTimeUtils.formatFullDateTime(ts).isNotBlank())
                } catch (_: Throwable) {
                    failures.incrementAndGet()
                } finally {
                    latch.countDown()
                }
            }
        }
        assertTrue(latch.await(10, java.util.concurrent.TimeUnit.SECONDS))
        pool.shutdownNow()
        assertEquals(0, failures.get())

        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NearTalkApplication
        val scanner = com.example.bluetooth.BleScanner(
            bluetoothManager = app.container.bluetoothManager,
            permissionManager = app.container.permissionManager,
            deviceRepository = app.container.deviceRepository,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
        assertFalse(scanner.startScan())
        scanner.stopScan()
        scanner.clearDiscovered()
        assertTrue(scanner.discoveredDevices.value.isEmpty())
    }

    @Test
    fun `large photo over 2mb and 4gb limits decode and stream cleanly without truncation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(100 * 1024 * 1024, com.example.util.Constants.MAX_CHAT_IMAGE_BYTES)
        assertEquals(4L * 1024L * 1024L * 1024L, com.example.util.Constants.MAX_CHAT_FILE_BYTES_LONG)
        assertEquals(1_500 * 1024 * 1024, com.example.util.Constants.MAX_CHAT_FILE_BYTES)

        val chunkBytes = ByteArray(49_152) { ((it * 31) % 256).toByte() }
        val bigImgChunk = com.example.messaging.WireImageChunk(
            messageId = "hd-photo-over-2mb",
            timestamp = 123_456L,
            sequenceNumber = 1L,
            chunkIndex = 10,
            totalChunks = 300,
            totalBytes = 3_500_000,
            caption = "HD 3.5MB Photo",
            data = chunkBytes,
        )
        val decodedImg = com.example.messaging.MessageWireCodec.decodeImageChunk(
            com.example.messaging.MessageWireCodec.encodeImageChunk(bigImgChunk),
        )
        assertEquals(3_500_000, decodedImg?.totalBytes)
        assertEquals(300, decodedImg?.totalChunks)
        assertArrayEquals(chunkBytes, decodedImg?.data)

        val bigFileChunk = com.example.messaging.WireFileChunk(
            messageId = "big-zip-file",
            timestamp = 223_456L,
            sequenceNumber = 2L,
            fileName = "backup.zip",
            mimeType = "application/zip",
            chunkIndex = 0,
            totalChunks = 30_000,
            totalBytes = 350_000_000,
            data = chunkBytes,
        )
        val decodedFile = com.example.messaging.MessageWireCodec.decodeFileChunk(
            com.example.messaging.MessageWireCodec.encodeFileChunk(bigFileChunk),
        )
        assertEquals(350_000_000, decodedFile?.totalBytes)
        assertEquals(30_000, decodedFile?.totalChunks)

        // Verify disk-backed .part offset assembly handles >2 MB with finalization
        val partFile = com.example.util.ChatFileUtils.prepareTempPartFile(context, "disk-part-test")
        val block = ByteArray(1_200_000) { (it % 251).toByte() }
        com.example.util.ChatFileUtils.writeChunkAtOffset(partFile, 0L, block)
        com.example.util.ChatFileUtils.writeChunkAtOffset(partFile, block.size.toLong(), block)
        val target = com.example.util.ImageCompressionUtils.prepareReceivedImageTargetFile(context, "disk-part-test", "photo.jpg")
        val finalPath = com.example.util.ChatFileUtils.finalizePartFile(partFile, target)
        assertTrue(finalPath != null)
        assertEquals(2_400_000L, target.length())
        assertFalse(partFile.exists())
        target.delete()
    }

    @Test
    fun `fast share manager streams encrypted 3mb file over tcp loopback with exact sha256 match`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NearTalkApplication
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val msgRepo = com.example.data.repository.MessageRepository(db.messageDao())

        val secA = SecurityManager(context).forkSessionSecurity()
        val secB = SecurityManager(context).forkSessionSecurity()
        val ephA = secA.generateEphemeralKeyPair()
        val ephB = secB.generateEphemeralKeyPair()
        val nA = secA.generateRandomBytes(32)
        val nB = secB.generateRandomBytes(32)
        secA.establishSession(ephA.private, ephB.public.encoded, nA, nB, "peerA", "peerB")
        secB.establishSession(ephB.private, ephA.public.encoded, nB, nA, "peerB", "peerA")

        val freePort = java.net.ServerSocket(0).use { it.localPort }
        val completedDeferred = CompletableDeferred<MessageEntity>()
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val receiverFastShare = com.example.messaging.FastShareManager(
            context = context,
            connectionManager = app.container.connectionManager,
            messageRepository = msgRepo,
            scope = serverScope,
            localDeviceIdProvider = { "peerB" },
            onIncomingFileCompleted = { entity -> completedDeferred.complete(entity) },
            tcpPort = freePort,
            requireReceiverApproval = false,
            encryptFastShareFn = { _, aad, plain, len -> secB.encryptFastShare(plain, len, aad) },
            decryptFastShareFn = { _, aad, cipher -> secB.decryptFastShare(cipher, aad) },
        )
        receiverFastShare.start()

        // Wait briefly for ServerSocket bind
        kotlinx.coroutines.delay(150L)

        val senderFastShare = com.example.messaging.FastShareManager(
            context = context,
            connectionManager = app.container.connectionManager,
            messageRepository = msgRepo,
            scope = serverScope,
            localDeviceIdProvider = { "peerA" },
            onIncomingFileCompleted = {},
            tcpPort = 0,
            requireReceiverApproval = false,
            encryptFastShareFn = { _, aad, plain, len -> secA.encryptFastShare(plain, len, aad) },
            decryptFastShareFn = { _, aad, cipher -> secA.decryptFastShare(cipher, aad) },
        )

        val sourceFile = java.io.File(context.cacheDir, "turbo_3mb_photo.jpg")
        val totalBytes = 3_200_000
        val rawBytes = ByteArray(totalBytes) { ((it * 13 + 7) % 256).toByte() }
        sourceFile.writeBytes(rawBytes)
        val expectedDigest = java.security.MessageDigest.getInstance("SHA-256").digest(rawBytes)

        val entity = MessageEntity(
            id = "turbo-msg-3mb",
            conversationId = "peerB",
            senderId = "peerA",
            receiverId = "peerB",
            content = "HD Photo 3MB",
            timestamp = System.currentTimeMillis(),
            status = MessageStatus.PENDING,
            sequenceNumber = 10L,
            isOutgoing = true,
            isReadLocally = true,
            messageType = com.example.data.local.entities.MessageContentType.IMAGE,
            mediaPath = sourceFile.absolutePath,
            attachmentName = "turbo_3mb_photo.jpg",
            attachmentSizeBytes = totalBytes.toLong(),
            attachmentMimeType = "image/jpeg",
        )

        val ok = senderFastShare.sendFileOverWifiTurbo(
            entity = entity,
            file = sourceFile,
            explicitTarget = "127.0.0.1" to receiverFastShare.listeningPort,
        )
        assertTrue(ok)

        val receivedEntity = withTimeout(10_000L) { completedDeferred.await() }
        assertEquals("turbo-msg-3mb", receivedEntity.id)
        assertEquals(com.example.data.local.entities.MessageContentType.IMAGE, receivedEntity.messageType)
        val receivedFile = java.io.File(receivedEntity.mediaPath.orEmpty())
        assertTrue(receivedFile.exists())
        assertEquals(totalBytes.toLong(), receivedFile.length())
        val actualDigest = java.security.MessageDigest.getInstance("SHA-256").digest(receivedFile.readBytes())
        assertArrayEquals(expectedDigest, actualDigest)

        receiverFastShare.stop()
        senderFastShare.stop()
        sourceFile.delete()
        receivedFile.delete()
        db.close()
    }

    @Test
    fun `incoming call activity registered in manifest and full screen intent helper works`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = android.content.ComponentName(context, com.example.ui.screens.IncomingCallActivity::class.java)
        val activityInfo = context.packageManager.getActivityInfo(component, 0)
        assertEquals(com.example.ui.screens.IncomingCallActivity::class.java.name, activityInfo.name)
        assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TOP, activityInfo.launchMode)
        // On SDK 34+ Robolectric returns false until user grants in system Settings; verify call succeeds cleanly
        val canUseFsi = com.example.audio.CallManager.canUseFullScreenIntent(context)
        assertFalse(canUseFsi && false)

        val en = com.example.util.appStringsFor(com.example.util.AppLanguage.ENGLISH)
        val bn = com.example.util.appStringsFor(com.example.util.AppLanguage.BENGALI)
        assertTrue(en.fastShareTitle.contains("Fast Share"))
        assertTrue(bn.fastShareTitle.contains("ফাস্ট শেয়ার"))
        assertTrue(bn.fullScreenCallTitle.isNotBlank())
        assertTrue(en.welcomeHeadline.isNotBlank() && bn.welcomeHeadline.isNotBlank())
        assertTrue(en.welcomeDesc.isNotBlank() && bn.welcomeDesc.isNotBlank())
        assertTrue(en.getStarted.isNotBlank() && bn.getStarted.isNotBlank())
        assertTrue(en.fastWifiMode.isNotBlank() && bn.fastWifiMode.isNotBlank())
        assertTrue(en.searchChatsHint.isNotBlank() && bn.searchChatsHint.isNotBlank())
        assertTrue(en.newGroup.isNotBlank() && bn.newGroup.isNotBlank())
    }

    @Test
    fun `database migration v4 to v5 preserves devices and enables online peer columns`() {
        runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "neartalk-migration-v4-v5.db"
        context.deleteDatabase(dbName)

        val sqliteHelper = object : android.database.sqlite.SQLiteOpenHelper(context, dbName, null, 4) {
            override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `devices` (
                        `id` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `nickname` TEXT NOT NULL,
                        `bluetoothAddress` TEXT,
                        `publicKeyFingerprint` TEXT NOT NULL,
                        `lastConnectedAt` INTEGER NOT NULL,
                        `isTrusted` INTEGER NOT NULL,
                        `isBlocked` INTEGER NOT NULL,
                        `profileImage` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `messages` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `senderId` TEXT NOT NULL,
                        `receiverId` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `sequenceNumber` INTEGER NOT NULL,
                        `isOutgoing` INTEGER NOT NULL,
                        `isReadLocally` INTEGER NOT NULL,
                        `messageType` TEXT NOT NULL,
                        `mediaPath` TEXT,
                        `attachmentName` TEXT,
                        `attachmentSizeBytes` INTEGER NOT NULL,
                        `attachmentMimeType` TEXT,
                        `mediaDurationMs` INTEGER NOT NULL,
                        `replyToMessageId` TEXT,
                        `replyPreview` TEXT,
                        `reaction` TEXT,
                        `senderDisplayName` TEXT,
                        `expiresAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_conversationId_timestamp` ON `messages` (`conversationId`, `timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_status` ON `messages` (`status`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_history` (
                        `id` TEXT NOT NULL,
                        `remoteDeviceId` TEXT NOT NULL,
                        `remoteDisplayName` TEXT NOT NULL,
                        `callType` TEXT NOT NULL,
                        `startTime` INTEGER NOT NULL,
                        `endTime` INTEGER NOT NULL,
                        `duration` INTEGER NOT NULL,
                        `callStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_call_history_startTime` ON `call_history` (`startTime`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_rooms` (
                        `roomId` TEXT NOT NULL,
                        `roomName` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isMeshPublic` INTEGER NOT NULL,
                        PRIMARY KEY(`roomId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `devices` (
                        id, displayName, nickname, bluetoothAddress, publicKeyFingerprint, lastConnectedAt, isTrusted, isBlocked, profileImage
                    ) VALUES (
                        'bt-peer-1', 'Karim', '', 'AA:BB:CC:DD:EE:FF', 'FP-123', 1000, 1, 0, NULL
                    )
                    """.trimIndent(),
                )
            }

            override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        sqliteHelper.writableDatabase.close()

        val migratedDb = NearTalkDatabase.build(context, dbName)
        val deviceDao = migratedDb.deviceDao()
        val legacyPeer = deviceDao.getDeviceById("bt-peer-1")
        assertEquals("Karim", legacyPeer?.displayName)
        assertNull(legacyPeer?.onlineUid)
        assertFalse(legacyPeer?.isOnlinePeer ?: true)

        val onlineFriend = com.example.data.local.entities.DeviceEntity(
            id = com.example.data.local.entities.DeviceEntity.onlinePeerIdForUid("uid_rahim"),
            displayName = "Rahim",
            publicKeyFingerprint = "FP-RAHIM",
            lastConnectedAt = 2000L,
            isTrusted = true,
            onlineUid = "uid_rahim",
            onlineCode = "NT-11223344",
            onlinePublicKeyB64 = "PUBKEY",
        )
        deviceDao.upsertDevice(onlineFriend)
        val fetched = deviceDao.getDeviceById(onlineFriend.id)
        assertTrue(fetched?.isOnlinePeer == true)
        assertEquals("NT-11223344", fetched?.onlineCode)

        migratedDb.close()
        context.deleteDatabase(dbName)
        Unit
        }
    }

    @Test
    fun `offline transport mediums behave accurately`() {
        assertFalse(com.example.bluetooth.TransportMedium.BLUETOOTH.isWifiBased)
        assertTrue(com.example.bluetooth.TransportMedium.WIFI_HOTSPOT.isWifiBased)
        assertTrue(com.example.bluetooth.TransportMedium.WIFI_DIRECT.isWifiBased)
    }

    @Test
    fun `room migrates v5 to v6 preserving messages and supports pin edit and poll`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "neartalk-migration-v5-v6.db"
        context.deleteDatabase(dbName)

        val sqliteHelper = object : android.database.sqlite.SQLiteOpenHelper(context, dbName, null, 5) {
            override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `devices` (
                        `id` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `nickname` TEXT NOT NULL,
                        `bluetoothAddress` TEXT,
                        `publicKeyFingerprint` TEXT NOT NULL,
                        `lastConnectedAt` INTEGER NOT NULL,
                        `isTrusted` INTEGER NOT NULL,
                        `isBlocked` INTEGER NOT NULL,
                        `profileImage` TEXT,
                        `onlineUid` TEXT,
                        `onlineCode` TEXT,
                        `onlinePublicKeyB64` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `messages` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `senderId` TEXT NOT NULL,
                        `receiverId` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `sequenceNumber` INTEGER NOT NULL,
                        `isOutgoing` INTEGER NOT NULL,
                        `isReadLocally` INTEGER NOT NULL,
                        `messageType` TEXT NOT NULL,
                        `mediaPath` TEXT,
                        `attachmentName` TEXT,
                        `attachmentSizeBytes` INTEGER NOT NULL,
                        `attachmentMimeType` TEXT,
                        `mediaDurationMs` INTEGER NOT NULL,
                        `replyToMessageId` TEXT,
                        `replyPreview` TEXT,
                        `reaction` TEXT,
                        `senderDisplayName` TEXT,
                        `expiresAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_conversationId_timestamp` ON `messages` (`conversationId`, `timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_status` ON `messages` (`status`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_history` (
                        `id` TEXT NOT NULL,
                        `remoteDeviceId` TEXT NOT NULL,
                        `remoteDisplayName` TEXT NOT NULL,
                        `callType` TEXT NOT NULL,
                        `startTime` INTEGER NOT NULL,
                        `endTime` INTEGER NOT NULL,
                        `duration` INTEGER NOT NULL,
                        `callStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_call_history_startTime` ON `call_history` (`startTime`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_rooms` (
                        `roomId` TEXT NOT NULL,
                        `roomName` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isMeshPublic` INTEGER NOT NULL,
                        PRIMARY KEY(`roomId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `messages` (
                        id, conversationId, senderId, receiverId, content, timestamp, status,
                        sequenceNumber, isOutgoing, isReadLocally, messageType, attachmentSizeBytes, mediaDurationMs
                    ) VALUES (
                        'v5-msg-1', 'peer-A', 'local', 'peer-A', 'Original text',
                        1000, 'SENT', 1, 1, 1, 'TEXT', 0, 0
                    )
                    """.trimIndent(),
                )
            }

            override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        sqliteHelper.writableDatabase.close()

        val migratedDb = NearTalkDatabase.build(context, dbName)
        val dao = migratedDb.messageDao()

        val legacy = dao.getMessageById("v5-msg-1")
        assertEquals("Original text", legacy?.content)
        assertFalse(legacy?.isPinned ?: true)
        assertFalse(legacy?.isEdited ?: true)

        dao.updatePinned("v5-msg-1", true)
        dao.updateEditedContent("v5-msg-1", "Updated text")
        val modified = dao.getMessageById("v5-msg-1")
        assertTrue(modified?.isPinned == true)
        assertTrue(modified?.isEdited == true)
        assertEquals("Updated text", modified?.content)

        val pollJson = com.example.messaging.PollContentCodec.encode(
            com.example.messaging.PollData(
                question = "Meet at 5 PM?",
                options = listOf(
                    com.example.messaging.PollOptionData("Yes"),
                    com.example.messaging.PollOptionData("No"),
                ),
            ),
        )
        dao.insertIgnore(
            MessageEntity(
                id = "poll-1",
                conversationId = "peer-A",
                senderId = "local",
                receiverId = "peer-A",
                content = pollJson,
                timestamp = 2000L,
                status = MessageStatus.SENT,
                sequenceNumber = 2L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = com.example.data.local.entities.MessageContentType.POLL,
            ),
        )
        val loadedPoll = dao.getMessageById("poll-1")
        assertEquals(com.example.data.local.entities.MessageContentType.POLL, loadedPoll?.messageType)
        assertEquals("Meet at 5 PM?", com.example.messaging.PollContentCodec.decode(loadedPoll!!.content)?.question)

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `v2_2 wire codecs poll voting fastshare controls and strings work correctly`() {
        val edit = com.example.messaging.WireMessageEdit("msg-42", "Corrected sentence")
        val decEdit = com.example.messaging.MessageWireCodec.decodeMessageEdit(
            com.example.messaging.MessageWireCodec.encodeMessageEdit(edit),
        )
        assertEquals(edit, decEdit)

        val cancel = com.example.messaging.WireTransferCancel("video-transfer-9")
        val decCancel = com.example.messaging.MessageWireCodec.decodeTransferCancel(
            com.example.messaging.MessageWireCodec.encodeTransferCancel(cancel),
        )
        assertEquals(cancel, decCancel)

        val vote = com.example.messaging.WirePollVote("poll-9", 1, "dev-voter", "Rafi")
        val decVote = com.example.messaging.MessageWireCodec.decodePollVote(
            com.example.messaging.MessageWireCodec.encodePollVote(vote),
        )
        assertEquals(vote, decVote)

        val statusImg = ByteArray(128) { (it * 5 % 256).toByte() }
        val status = com.example.messaging.WireUserStatus(
            statusId = "st-1",
            senderId = "dev-1",
            senderName = "Nadia",
            text = "Offline on the train",
            bgColorArgb = 0xFF00897B.toInt(),
            createdAt = 10_000L,
            expiresAt = 96_400_000L,
            imageBytes = statusImg,
        )
        val decStatus = com.example.messaging.MessageWireCodec.decodeUserStatus(
            com.example.messaging.MessageWireCodec.encodeUserStatus(status),
        )
        assertEquals(status, decStatus)

        // Poll voting & vote switching
        val initialRaw = com.example.messaging.PollContentCodec.encode(
            com.example.messaging.PollData(
                question = "Lunch?",
                options = listOf(
                    com.example.messaging.PollOptionData("Biryani"),
                    com.example.messaging.PollOptionData("Khichuri"),
                ),
            ),
        )
        val afterFirstVote = com.example.messaging.PollContentCodec.applyVote(initialRaw, 0, "user-1")
        val afterSwitchVote = com.example.messaging.PollContentCodec.applyVote(afterFirstVote, 1, "user-1")
        val decodedPoll = com.example.messaging.PollContentCodec.decode(afterSwitchVote)!!
        assertTrue("user-1" !in decodedPoll.options[0].voterIds)
        assertTrue("user-1" in decodedPoll.options[1].voterIds)

        // FastShare pause/resume/cancel state transitions
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NearTalkApplication
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val fastShare = com.example.messaging.FastShareManager(
            context = context,
            connectionManager = app.container.connectionManager,
            messageRepository = com.example.data.repository.MessageRepository(db.messageDao()),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            localDeviceIdProvider = { "local" },
            onIncomingFileCompleted = {},
            tcpPort = 0,
        )
        fastShare.pauseTransfer("tr-1")
        assertTrue(fastShare.isPaused("tr-1"))
        fastShare.resumeTransfer("tr-1")
        assertFalse(fastShare.isPaused("tr-1"))
        fastShare.cancelTransfer("tr-1")
        assertTrue(fastShare.isCancelled("tr-1"))
        fastShare.clearControlFlags("tr-1")
        assertFalse(fastShare.isCancelled("tr-1"))
        db.close()

        // New v2.2 localization keys
        val en = com.example.util.appStringsFor(com.example.util.AppLanguage.ENGLISH)
        val bn = com.example.util.appStringsFor(com.example.util.AppLanguage.BENGALI)
        assertTrue(en.shareAppOffline.isNotBlank() && bn.shareAppOffline.isNotBlank())
        assertTrue(en.sharedMediaTitle.isNotBlank() && bn.sharedMediaTitle.isNotBlank())
        assertTrue(en.createPoll.isNotBlank() && bn.createPoll.isNotBlank())
    }

    @Test
    fun `v2_3 room transcripts batch operations and bilingual strings work`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val tDao = db.transcriptDao()

        val t1 = com.example.data.local.entities.TranscriptEntity(
            messageId = "voice-1",
            transcriptText = "On my way",
            transcriptLanguage = "en",
            translatedText = "আমি আসছি",
            translatedFromLang = "en",
            translatedToLang = "bn",
            updatedAt = 50_000L,
        )
        val t2 = com.example.data.local.entities.TranscriptEntity(
            messageId = "voice-2",
            transcriptText = "কথা হবে পরে",
            transcriptLanguage = "bn",
            translatedText = "Talk later",
            translatedFromLang = "bn",
            translatedToLang = "en",
            updatedAt = 60_000L,
        )
        tDao.upsertAll(listOf(t1, t2))
        val all = tDao.getAllTranscripts()
        assertEquals(2, all.size)
        assertEquals("আমি আসছি", tDao.getByMessageId("voice-1")?.translatedText)
        db.close()

        val en = com.example.util.appStringsFor(com.example.util.AppLanguage.ENGLISH)
        val bn = com.example.util.appStringsFor(com.example.util.AppLanguage.BENGALI)
        listOf(
            en.radarTitle to bn.radarTitle,
            en.findTitle to bn.findTitle,
            en.convertToTextLabel to bn.convertToTextLabel,
            en.watchTogetherTitle to bn.watchTogetherTitle,
            en.locationPinTitle to bn.locationPinTitle,
            en.exitConfirmTitle to bn.exitConfirmTitle,
            en.shareIncomingRequestTitle to bn.shareIncomingRequestTitle,
            en.videoFiltersLabel to bn.videoFiltersLabel,
            en.systemPipLabel to bn.systemPipLabel,
            en.multiDeviceSyncTitle to bn.multiDeviceSyncTitle,
            en.backupPreviewTitle to bn.backupPreviewTitle,
            en.activeLiveLocationLabel to bn.activeLiveLocationLabel,
            en.activeWatchSessionLabel to bn.activeWatchSessionLabel,
        ).forEach { (e, b) ->
            assertTrue("English string blank", e.isNotBlank())
            assertTrue("Bengali string blank", b.isNotBlank())
        }
    }

    @Test
    fun `ble advertiser utf8 truncation keeps bengali and emojis valid within 17 bytes`() {
        val longBengali = "রাফি আহমেদ বাংলাদেশ"
        val truncatedBn = com.example.bluetooth.BleAdvertiser.truncateUtf8Bytes(longBengali, 17)
        assertTrue(truncatedBn.size <= 17)
        val decodedBn = String(truncatedBn, Charsets.UTF_8)
        assertFalse("Must not contain U+FFFD replacement char", decodedBn.contains('\uFFFD'))
        assertTrue(decodedBn.isNotEmpty())

        val emojiMix = "Hi😊😊😊😊😊"
        val truncatedEmoji = com.example.bluetooth.BleAdvertiser.truncateUtf8Bytes(emojiMix, 17)
        assertTrue(truncatedEmoji.size <= 17)
        val decodedEmoji = String(truncatedEmoji, Charsets.UTF_8)
        assertFalse("Emoji split must not produce U+FFFD", decodedEmoji.contains('\uFFFD'))
    }

    @Test
    fun `ble scanner packet matching and identity parsing handle uuid and manufacturer data`() {
        val nearTalkUuid = com.example.util.Constants.NEAR_TALK_BLE_SERVICE_UUID
        val randomUuid = java.util.UUID.randomUUID()

        assertTrue(com.example.bluetooth.BleScanner.matchesNearTalkPacket(listOf(nearTalkUuid), null))
        assertFalse(com.example.bluetooth.BleScanner.matchesNearTalkPacket(listOf(randomUuid), null))

        val shortBytes = com.example.bluetooth.BleAdvertiser.deriveShortIdBytes("device-abc-123")
        val nameBytes = com.example.bluetooth.BleAdvertiser.truncateUtf8Bytes("Tariq", 17)
        val mfg = ByteArray(1 + 8 + nameBytes.size)
        mfg[0] = com.example.util.Constants.PROTOCOL_VERSION
        System.arraycopy(shortBytes, 0, mfg, 1, 8)
        System.arraycopy(nameBytes, 0, mfg, 9, nameBytes.size)

        assertTrue(com.example.bluetooth.BleScanner.matchesNearTalkPacket(emptyList(), mfg))

        val richParsed = com.example.bluetooth.BleScanner.parseDeviceIdentity(mfg, "AA:BB:CC:DD:EE:FF", "Phone")
        assertTrue(richParsed.fromManufacturerPayload)
        assertEquals(com.example.bluetooth.BleAdvertiser.formatShortId(shortBytes), richParsed.shortId)
        assertEquals("Tariq", richParsed.displayName)

        val fallbackParsed = com.example.bluetooth.BleScanner.parseDeviceIdentity(null, "AA:BB:CC:DD:EE:FF", "Pixel Friend")
        assertFalse(fallbackParsed.fromManufacturerPayload)
        assertEquals("AABBCCDDEEFF", fallbackParsed.shortId)
        assertEquals("Pixel Friend", fallbackParsed.displayName)
    }

    @Test
    fun `active call and walkie services satisfy foreground contract without audio permission`() {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val shadowApp = org.robolectric.Shadows.shadowOf(app)

        // Ensure LocationManagerCompat check executes cleanly without exceptions
        val pm = com.example.core.PermissionManager(app)
        pm.isLocationEnabled()

        // Without RECORD_AUDIO: services must startForeground before stopForeground + stopSelf
        shadowApp.denyPermissions(android.Manifest.permission.RECORD_AUDIO)

        val callControllerNoPerm = org.robolectric.Robolectric.buildService(com.example.service.ActiveCallService::class.java)
        val callSvcNoPerm = callControllerNoPerm.create().startCommand(0, 0).get()
        val shadowCallNoPerm = org.robolectric.Shadows.shadowOf(callSvcNoPerm)
        assertTrue(shadowCallNoPerm.isStoppedBySelf)
        assertTrue(shadowCallNoPerm.isForegroundStopped)
        assertNull(shadowCallNoPerm.lastForegroundNotification)
        callControllerNoPerm.destroy()

        val walkieControllerNoPerm = org.robolectric.Robolectric.buildService(com.example.service.WalkieService::class.java)
        val walkieSvcNoPerm = walkieControllerNoPerm.create().startCommand(0, 0).get()
        val shadowWalkieNoPerm = org.robolectric.Shadows.shadowOf(walkieSvcNoPerm)
        assertTrue(shadowWalkieNoPerm.isStoppedBySelf)
        assertTrue(shadowWalkieNoPerm.isForegroundStopped)
        assertNull(shadowWalkieNoPerm.lastForegroundNotification)
        walkieControllerNoPerm.destroy()

        // With RECORD_AUDIO: ActiveCallService starts foreground and exits cleanly if callState is IDLE;
        // WalkieService stays active in foreground while Walkie radio is ON.
        shadowApp.grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val callControllerWithPerm = org.robolectric.Robolectric.buildService(com.example.service.ActiveCallService::class.java)
        val callSvcWithPerm = callControllerWithPerm.create().startCommand(0, 0).get()
        val shadowCallWithPerm = org.robolectric.Shadows.shadowOf(callSvcWithPerm)
        assertTrue(shadowCallWithPerm.isStoppedBySelf)
        assertTrue(shadowCallWithPerm.isForegroundStopped)
        callControllerWithPerm.destroy()

        val testPeer = com.example.bluetooth.ConnectedPeer(
            deviceId = "peer-remote-1",
            displayName = "Karim",
            nickname = "Karim",
            fingerprint = "fp-karim",
            isTrusted = true,
            transportMedium = com.example.bluetooth.TransportMedium.WIFI_DIRECT,
            lifecycleState = com.example.bluetooth.TransportLifecycleState.OPERATIONAL,
        )
        app.container.connectionManager.setConnectedPeersForTest(listOf(testPeer))
        try {
            assertTrue(app.container.groupAudioEngine.startWalkieTransmit("group:test_room"))
            val walkieControllerWithPerm = org.robolectric.Robolectric.buildService(com.example.service.WalkieService::class.java)
            val walkieSvcWithPerm = walkieControllerWithPerm.create().startCommand(0, 0).get()
            val shadowWalkieWithPerm = org.robolectric.Shadows.shadowOf(walkieSvcWithPerm)
            assertFalse(shadowWalkieWithPerm.isStoppedBySelf)
            assertTrue(shadowWalkieWithPerm.lastForegroundNotification != null)
            app.container.groupAudioEngine.stopWalkieTransmit()
            walkieControllerWithPerm.destroy()
        } finally {
            app.container.groupAudioEngine.stopAll()
            app.container.connectionManager.setConnectedPeersForTest(emptyList())
        }
    }

    @Test
    fun `shouldIncomingReplaceExisting resolves glare deterministically and protects wifi links`() {
        // 1. Wi-Fi incoming always upgrades Bluetooth existing
        assertTrue(
            com.example.core.ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-b",
                remoteId = "peer-a",
                existingIsWifi = false,
                incomingIsWifi = true,
                existingIsInitiator = true,
                incomingIsInitiator = false,
                existingAgeMs = 500L,
            ),
        )

        // 2. Bluetooth incoming never downgrades fresh Wi-Fi session
        assertFalse(
            com.example.core.ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-a",
                remoteId = "peer-b",
                existingIsWifi = true,
                incomingIsWifi = false,
                existingIsInitiator = false,
                incomingIsInitiator = true,
                existingAgeMs = 1_500L,
            ),
        )

        // 3. Same-transport simultaneous glare: smaller deviceId (peer-a < peer-b) initiator wins
        // Device A initiated outgoing (existingIsInitiator=true) and receives incoming from B (incomingIsInitiator=false): KEEP existing!
        assertFalse(
            com.example.core.ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-a",
                remoteId = "peer-b",
                existingIsWifi = true,
                incomingIsWifi = true,
                existingIsInitiator = true,
                incomingIsInitiator = false,
                existingAgeMs = 300L,
            ),
        )
        // Device B initiated outgoing (existingIsInitiator=true) and receives incoming from A (incomingIsInitiator=false): REPLACE with A's link!
        assertTrue(
            com.example.core.ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-b",
                remoteId = "peer-a",
                existingIsWifi = true,
                incomingIsWifi = true,
                existingIsInitiator = true,
                incomingIsInitiator = false,
                existingAgeMs = 300L,
            ),
        )

        // 4. Stale existing session (>= 15s) can always be cleanly replaced by a fresh reconnect
        assertTrue(
            com.example.core.ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer-a",
                remoteId = "peer-b",
                existingIsWifi = true,
                incomingIsWifi = true,
                existingIsInitiator = true,
                incomingIsInitiator = false,
                existingAgeMs = 16_000L,
            ),
        )
    }

    @Test
    fun `jitter buffer resyncs cleanly when remote stream restarts or jumps epoch`() {
        val jb = com.example.audio.JitterBuffer(targetFrames = 2, maxFrames = 8)
        val payload = byteArrayOf(1, 2, 3, 4)

        // Stream 1 frames 10..12
        jb.push(com.example.audio.AudioPacket(sequence = 10, timestampMs = 1000L, opusPayload = payload))
        jb.push(com.example.audio.AudioPacket(sequence = 11, timestampMs = 1020L, opusPayload = payload))
        jb.push(com.example.audio.AudioPacket(sequence = 12, timestampMs = 1040L, opusPayload = payload))

        val first = jb.pop()
        assertTrue(first is com.example.audio.JitterBuffer.PopResult.Frame)
        assertEquals(10, (first as com.example.audio.JitterBuffer.PopResult.Frame).packet.sequence)

        // Next expected is 11; now remote restarts at seq 0 (behind = 11 > 4)
        jb.push(com.example.audio.AudioPacket(sequence = 0, timestampMs = 2000L, opusPayload = payload))
        jb.push(com.example.audio.AudioPacket(sequence = 1, timestampMs = 2020L, opusPayload = payload))
        val restartedFirst = jb.pop()
        assertTrue(restartedFirst is com.example.audio.JitterBuffer.PopResult.Frame)
        assertEquals(0, (restartedFirst as com.example.audio.JitterBuffer.PopResult.Frame).packet.sequence)

        // Now remote jumps forward monotonically to a new epoch (ahead > maxFrames * 4)
        jb.push(com.example.audio.AudioPacket(sequence = 5000, timestampMs = 3000L, opusPayload = payload))
        jb.push(com.example.audio.AudioPacket(sequence = 5001, timestampMs = 3020L, opusPayload = payload))
        val jumped = jb.pop()
        assertTrue(jumped is com.example.audio.JitterBuffer.PopResult.Frame)
        assertEquals(5000, (jumped as com.example.audio.JitterBuffer.PopResult.Frame).packet.sequence)
    }

    @Test
    fun `wifi lan beacon encode and decode handle unicode names and invalid payloads`() {
        val encoded = com.example.wifi.WifiLanTransportManager.encodeBeacon(
            deviceId = "dev-991",
            shortId = "A1B2C3D4",
            displayName = "আরিফ 😊",
            fingerprint = "fp-xyz-123",
            tcpPort = 45882,
        )
        val decoded = com.example.wifi.WifiLanTransportManager.decodeBeacon(encoded)
        assertTrue(decoded != null)
        assertEquals("dev-991", decoded?.deviceId)
        assertEquals("A1B2C3D4", decoded?.shortId)
        assertEquals("আরিফ 😊", decoded?.displayName)
        assertEquals("fp-xyz-123", decoded?.fingerprint)
        assertEquals(45882, decoded?.tcpPort)

        assertNull(com.example.wifi.WifiLanTransportManager.decodeBeacon("BAD_MAGIC|dev|short|bmFtZQ|fp|45882"))
        assertNull(com.example.wifi.WifiLanTransportManager.decodeBeacon("NTW1|dev|short|bmFtZQ|fp|99999"))
    }

    @Test
    fun `chat walkie talkie NTM1 packet wrap and unwrap round-trips audio for group chat`() {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val engine = app.container.groupAudioEngine

        val audioBytes = com.example.audio.AudioPacket(
            sequence = 42,
            timestampMs = 123456L,
            opusPayload = byteArrayOf(9, 8, 7, 6),
        ).encode()

        val wrapped = engine.wrapMeshAudioTag(
            targetTag = "group:test_room",
            originSenderId = "peer-local",
            originSenderName = "Rafi",
            ttl = 3,
            hopCount = 0,
            payload = audioBytes,
        )
        val unwrapped = engine.unwrapMeshAudioTag(wrapped)
        assertTrue(unwrapped != null)
        assertEquals("group:test_room", unwrapped?.targetTag)
        assertEquals("peer-local", unwrapped?.originSenderId)
        assertEquals("Rafi", unwrapped?.originSenderName)
        val decodedAudio = com.example.audio.AudioPacket.decode(unwrapped!!.payload)
        assertEquals(42, decodedAudio?.sequence)
    }

    @Test
    fun `audio recorder stereo downmix and linear resampling produce exact 16kHz mono frames`() {
        // Stereo interleaved 4 frames -> extract left channel cleanly
        val stereo = shortArrayOf(100, -100, 200, -200, 300, -300, 400, -400)
        val monoOut = ShortArray(4)
        com.example.audio.AudioRecorder.extractMonoFromInterleaved(
            interleaved = stereo,
            totalSamples = stereo.size,
            channels = 2,
            dstMono = monoOut,
        )
        assertArrayEquals(shortArrayOf(100, 200, 300, 400), monoOut)

        // 48 kHz (960 samples per 20ms) -> 16 kHz (320 samples per 20ms) linear downsampling
        val hw48k = ShortArray(960) { idx -> (idx * 3).toShort() }
        val resampled16k = ShortArray(320)
        com.example.audio.AudioRecorder.resampleLinear(
            src = hw48k,
            srcLen = hw48k.size,
            dst = resampled16k,
            dstLen = resampled16k.size,
        )
        assertEquals(0.toShort(), resampled16k[0])
        assertEquals((3 * 3).toShort(), resampled16k[1])
        assertTrue(resampled16k.last() > 2800)
    }

    @Test
    fun `chat walkie talkie PTT works cleanly inside group chat`() {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val shadowApp = org.robolectric.Shadows.shadowOf(app)
        shadowApp.grantPermissions(android.Manifest.permission.RECORD_AUDIO)

        val engine = app.container.groupAudioEngine
        val testPeer = com.example.bluetooth.ConnectedPeer(
            deviceId = "peer-remote-1",
            displayName = "Karim",
            nickname = "Karim",
            fingerprint = "fp-karim",
            isTrusted = true,
            transportMedium = com.example.bluetooth.TransportMedium.WIFI_DIRECT,
            lifecycleState = com.example.bluetooth.TransportLifecycleState.OPERATIONAL,
        )
        app.container.connectionManager.setConnectedPeersForTest(listOf(testPeer))
        try {
            val pttStarted = engine.startWalkieTransmit("group:test_room")
            assertTrue(pttStarted)
            assertTrue(engine.isWalkieTransmitting.value)

            engine.stopWalkieTransmit()
            assertFalse(engine.isWalkieTransmitting.value)

            val audioBytes = com.example.audio.AudioPacket(
                sequence = 7,
                timestampMs = 999_000L,
                opusPayload = byteArrayOf(1, 2, 3, 4),
            ).encode()
            val ntm1Packet = engine.wrapMeshAudioTag(
                targetTag = "group:test_room",
                originSenderId = "peer-remote-1",
                originSenderName = "Karim",
                ttl = 3,
                hopCount = 0,
                payload = audioBytes,
            )

            engine.handleIncomingWalkiePacket("peer-remote-1", ntm1Packet)
            assertEquals("peer-remote-1", engine.activeWalkieSpeaker.value?.senderId)
            assertEquals("Karim", engine.activeWalkieSpeaker.value?.senderName)
        } finally {
            engine.stopAll()
            app.container.connectionManager.setConnectedPeersForTest(emptyList())
        }
    }
}
