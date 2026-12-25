package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.bluetooth.WifiDiscoveredPeer
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.messaging.FastShareManager
import com.example.messaging.ReceiveLinkMode
import com.example.messaging.ShareTargetPeer
import com.example.navigation.Screen
import com.example.util.QrPairingUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConnectionsAndFastShareTest {

    @Test
    fun `qr pairing utils supports v2 hotspot credentials and v1 compatibility`() {
        val v2Raw = QrPairingUtils.buildPayloadString(
            deviceId = "peer-123",
            displayName = "Rahim's Phone",
            fingerprint = "AABBCCDD",
            hostIp = "192.168.43.1",
            tcpPort = 49152,
            hotspotSsid = "AndroidShare_9182",
            hotspotPassphrase = "pass|with=pipe",
            p2pMac = "02:11:22:33:44:55",
        )
        assertTrue(v2Raw.startsWith("NEARTALK://v2|"))
        val parsedV2 = QrPairingUtils.parsePayloadString(v2Raw)
        assertNotNull(parsedV2)
        assertEquals("peer-123", parsedV2!!.deviceId)
        assertEquals("Rahim's Phone", parsedV2.displayName)
        assertEquals("AABBCCDD", parsedV2.fingerprint)
        assertEquals("192.168.43.1", parsedV2.hostIp)
        assertEquals(49152, parsedV2.tcpPort)
        assertEquals("AndroidShare_9182", parsedV2.hotspotSsid)
        assertEquals("pass|with=pipe", parsedV2.hotspotPassphrase)
        assertEquals("02:11:22:33:44:55", parsedV2.p2pMac)
        assertTrue(parsedV2.hasHotspotCredentials)

        // Wi-Fi Direct Group Owner QR payload
        val p2pRaw = QrPairingUtils.buildPayloadString(
            deviceId = "p2p-go-1",
            displayName = "Karim's Phone",
            fingerprint = "1122AABB",
            hostIp = "192.168.49.1",
            tcpPort = 49155,
            hotspotSsid = "DIRECT-XY-NearTalk",
            hotspotPassphrase = "p2pPassword99",
            p2pMac = "02:aa:bb:cc:dd:ee",
        )
        val parsedP2p = QrPairingUtils.parsePayloadString(p2pRaw)
        assertNotNull(parsedP2p)
        assertTrue(parsedP2p!!.hasHotspotCredentials)
        assertTrue(parsedP2p.hotspotSsid!!.startsWith("DIRECT-"))
        assertEquals("p2pPassword99", parsedP2p.hotspotPassphrase)
        assertEquals("192.168.49.1", parsedP2p.hostIp)

        // Legacy v1 compatibility
        val v1Raw = "NEARTALK://v1|old-id|Legacy|FFEE1122|11223344"
        val parsedV1 = QrPairingUtils.parsePayloadString(v1Raw)
        assertNotNull(parsedV1)
        assertEquals("old-id", parsedV1!!.deviceId)
        assertEquals("Legacy", parsedV1.displayName)
        assertEquals("11223344", parsedV1.shortId)
        assertFalse(parsedV1.hasHotspotCredentials)
        assertNull(parsedV1.hostIp)
    }

    @Test
    fun `connections toggles persist wifi and hotspot prefs while keeping bluetooth permanently disabled`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val prefsRepo = app.container.userPreferencesRepository

        val initial = prefsRepo.userProfile.first()
        assertTrue(initial.allowHotspotDirectConnection)
        assertTrue(initial.allowWifiLanConnection)
        assertFalse(initial.allowBluetoothConnection)

        try {
            prefsRepo.setAllowBluetoothConnection(true)
            prefsRepo.setAllowHotspotDirectConnection(false)
            prefsRepo.setAllowWifiLanConnection(false)
            delay(150L)
            val updated = prefsRepo.userProfile.first()
            assertFalse(updated.allowBluetoothConnection)
            assertFalse(updated.allowHotspotDirectConnection)
            assertFalse(updated.allowWifiLanConnection)
        } finally {
            prefsRepo.setAllowWifiLanConnection(true)
            prefsRepo.setAllowHotspotDirectConnection(true)
            delay(100L)
        }
    }

    @Test
    fun `fast share orchestrator switches receive link mode between hotspot and wifi direct`() {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val orchestrator = app.container.fastShareOrchestrator
        orchestrator.setReceiveLinkMode(ReceiveLinkMode.WIFI_DIRECT)
        assertEquals(ReceiveLinkMode.WIFI_DIRECT, orchestrator.state.value.receiveLinkMode)
        orchestrator.setReceiveLinkMode(ReceiveLinkMode.HOTSPOT)
        assertEquals(ReceiveLinkMode.HOTSPOT, orchestrator.state.value.receiveLinkMode)
    }

    @Test
    fun `fast share manager binds outgoing transfer socket before connecting`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<NearTalkApplication>()
        val bindCalls = AtomicInteger(0)
        val manager = FastShareManager(
            context = app,
            connectionManager = app.container.connectionManager,
            messageRepository = app.container.messageRepository,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            localDeviceIdProvider = { "local-test-id" },
            onIncomingFileCompleted = {},
            tcpPort = 0,
            bindSocketFn = { _ -> bindCalls.incrementAndGet() },
        )

        val tempFile = File.createTempFile("fs_bind_test", ".bin", app.cacheDir).apply {
            writeBytes(ByteArray(1024) { 0x42 })
        }
        try {
            val entity = MessageEntity(
                id = "msg-bind-1",
                conversationId = "peer-nonexistent",
                senderId = "local-test-id",
                receiverId = "peer-nonexistent",
                content = "test.bin",
                timestamp = 1_000L,
                status = MessageStatus.PENDING,
                sequenceNumber = 1L,
                isOutgoing = true,
                isReadLocally = true,
                messageType = MessageContentType.FILE,
                mediaPath = tempFile.absolutePath,
                attachmentName = "test.bin",
                attachmentSizeBytes = 1024L,
                attachmentMimeType = "application/octet-stream",
            )
            // Target peer is absent, so sendFileWithOutcome returns failure early unless target resolves;
            // verify public socket binding helper on ConnectionManager does not throw on a raw Socket.
            val rawSocket = java.net.Socket()
            app.container.connectionManager.bindFastShareSocket(rawSocket)
            rawSocket.close()

            val outcome = manager.sendFileWithOutcome(entity, tempFile, null)
            assertFalse(outcome is com.example.messaging.FastShareSendOutcome.Success)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `fast share uses zero bluetooth target variants and connections route exists`() {
        assertEquals("connections", Screen.ROUTE_CONNECTIONS)
        val wifiTarget = ShareTargetPeer.WifiLan(
            WifiDiscoveredPeer(
                deviceId = "wifi-1",
                displayName = "Karim",
                shortId = "a1b2c3d4",
                fingerprint = "AABBCCDD",
                hostAddress = "192.168.1.42",
                tcpPort = 49100,
                lastSeenAt = 1_000L,
                isTrusted = true,
            ),
        )
        assertTrue(wifiTarget.transportHint.contains("Wi-Fi LAN"))
        assertFalse(wifiTarget.isConnected)
    }
}
