package com.example

import com.example.bluetooth.Packet
import com.example.bluetooth.PacketDecoder
import com.example.bluetooth.PacketEncoder
import com.example.bluetooth.PacketType
import com.example.bluetooth.TcpSocketChannel
import com.example.bluetooth.TransportMedium
import com.example.core.ConnectionManager
import com.example.util.Constants
import com.example.util.QrPairingUtils
import com.example.wifi.WifiLanTransportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WifiLanDiscoveryAndQrTest {

    @Test
    fun `directed subnet broadcast handles null os broadcast cleanly`() {
        val homeIp = InetAddress.getByName("192.168.1.42") as Inet4Address
        assertEquals(
            "192.168.1.255",
            WifiLanTransportManager.computeDirectedBroadcastAddress(homeIp, 24)?.hostAddress,
        )

        val campusIp = InetAddress.getByName("10.0.5.12") as Inet4Address
        assertEquals(
            "10.0.255.255",
            WifiLanTransportManager.computeDirectedBroadcastAddress(campusIp, 16)?.hostAddress,
        )

        val hotspotSub = InetAddress.getByName("172.20.10.3") as Inet4Address
        assertEquals(
            "172.20.10.15",
            WifiLanTransportManager.computeDirectedBroadcastAddress(hotspotSub, 28)?.hostAddress,
        )

        // Unknown / invalid prefix length falls back safely to /24
        val fallbackIp = InetAddress.getByName("192.168.50.19") as Inet4Address
        assertEquals(
            "192.168.50.255",
            WifiLanTransportManager.computeDirectedBroadcastAddress(fallbackIp, 0)?.hostAddress,
        )
    }

    @Test
    fun `wifi lan beacon encode and decode preserves unicode display names and port`() {
        val raw = WifiLanTransportManager.encodeBeacon(
            deviceId = "dev-uuid-1234",
            shortId = "A1B2C3D4",
            displayName = "আরিফ | Phone-1",
            fingerprint = "fp-998877",
            tcpPort = 45882,
        )
        val decoded = WifiLanTransportManager.decodeBeacon(raw)
        assertNotNull(decoded)
        assertEquals("dev-uuid-1234", decoded?.deviceId)
        assertEquals("A1B2C3D4", decoded?.shortId)
        assertEquals("আরিফ | Phone-1", decoded?.displayName)
        assertEquals("fp-998877", decoded?.fingerprint)
        assertEquals(45882, decoded?.tcpPort)

        assertNull(WifiLanTransportManager.decodeBeacon("INVALID|1|2|3|4|45882"))
        assertNull(WifiLanTransportManager.decodeBeacon("${Constants.WIFI_LAN_BEACON_MAGIC}|id|sid|bmFtZQ|fp|99999"))
    }

    @Test
    fun `qr v2 payload roundtrip preserves router ip port and hotspot credentials`() {
        val payload = QrPairingUtils.buildPayloadString(
            deviceId = "peer-abc-123",
            displayName = "Hasan | Tablet",
            fingerprint = "SHA256:ABCD1234",
            hostIp = "192.168.0.108",
            tcpPort = 45882,
            hotspotSsid = "DIRECT-NT-99",
            hotspotPassphrase = "pass|word#1",
            p2pMac = "02:11:22:33:44:55",
        )
        assertTrue(payload.startsWith("NEARTALK://v2|"))
        val parsed = QrPairingUtils.parsePayloadString(payload)
        assertNotNull(parsed)
        assertEquals("peer-abc-123", parsed?.deviceId)
        assertEquals("Hasan   Tablet", parsed?.displayName)
        assertEquals("SHA256:ABCD1234", parsed?.fingerprint)
        assertEquals("192.168.0.108", parsed?.hostIp)
        assertEquals(45882, parsed?.tcpPort)
        assertEquals("DIRECT-NT-99", parsed?.hotspotSsid)
        assertEquals("pass|word#1", parsed?.hotspotPassphrase)
        assertEquals("02:11:22:33:44:55", parsed?.p2pMac)
        assertTrue(parsed?.hasHotspotCredentials == true)
    }

    @Test
    fun `tcp socket channel transfers framed packets end to end over loopback`() = runBlocking {
        ServerSocket().use { server ->
            server.reuseAddress = true
            server.bind(InetSocketAddress("127.0.0.1", 0))
            val serverJob = async(Dispatchers.IO) {
                val accepted = server.accept()
                TcpSocketChannel(accepted, TransportMedium.WIFI_HOTSPOT)
            }
            val clientSocket = Socket()
            clientSocket.connect(InetSocketAddress("127.0.0.1", server.localPort), 3_000)
            val clientChannel = TcpSocketChannel(clientSocket, TransportMedium.WIFI_HOTSPOT)
            val serverChannel = serverJob.await()

            try {
                val original = Packet(
                    version = Constants.PROTOCOL_VERSION,
                    type = PacketType.TEXT_MESSAGE,
                    packetId = UUID.randomUUID(),
                    senderId = "sender-phone-a",
                    receiverId = "receiver-phone-b",
                    sequenceNumber = 42L,
                    encrypted = false,
                    payload = "Hello Router Peer".toByteArray(Charsets.UTF_8),
                )
                val frame = PacketEncoder.encode(original)
                clientChannel.outputStream.write(frame)
                clientChannel.outputStream.flush()

                val decoder = PacketDecoder()
                val buf = ByteArray(1024)
                var decodedList: List<Packet> = emptyList()
                while (decodedList.isEmpty()) {
                    val read = serverChannel.inputStream.read(buf)
                    assertTrue(read > 0)
                    decodedList = decoder.feed(buf, read)
                        .filterIsInstance<PacketDecoder.DecodeEvent.ValidPacket>()
                        .map { it.packet }
                }
                assertEquals(1, decodedList.size)
                assertEquals(original.senderId, decodedList[0].senderId)
                assertEquals(original.sequenceNumber, decodedList[0].sequenceNumber)
                assertArrayEquals(original.payload, decodedList[0].payload)
            } finally {
                clientChannel.close()
                serverChannel.close()
            }
        }
    }

    @Test
    fun `glare tie breaker preserves healthy wifi session deterministically`() {
        assertFalse(
            ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer_b",
                remoteId = "peer_a",
                existingIsWifi = true,
                incomingIsWifi = true,
                existingIsInitiator = false,
                incomingIsInitiator = false,
                existingAgeMs = 1_000L,
                existingMedium = TransportMedium.WIFI_HOTSPOT,
                incomingMedium = TransportMedium.WIFI_HOTSPOT,
                existingHealthy = true,
                hasActiveProtectedSession = true,
            ),
        )
        assertTrue(
            ConnectionManager.shouldIncomingReplaceExisting(
                localId = "peer_a",
                remoteId = "peer_b",
                existingIsWifi = false,
                incomingIsWifi = true,
                existingIsInitiator = true,
                incomingIsInitiator = false,
                existingAgeMs = 1_000L,
                existingMedium = TransportMedium.BLUETOOTH,
                incomingMedium = TransportMedium.WIFI_HOTSPOT,
                existingHealthy = true,
                hasActiveProtectedSession = false,
            ),
        )
    }
}
