package com.example.bluetooth

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.example.core.SecurityManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

interface TransportChannel {
    val inputStream: InputStream
    val outputStream: OutputStream
    val remoteBluetoothDevice: BluetoothDevice?
    val remoteIpAddress: String?
    val transportMedium: TransportMedium
    fun close()
}

class BluetoothSocketChannel(
    private val socket: BluetoothSocket,
) : TransportChannel {
    override val inputStream: InputStream get() = socket.inputStream
    override val outputStream: OutputStream get() = socket.outputStream
    override val remoteBluetoothDevice: BluetoothDevice?
        get() = runCatching { socket.remoteDevice }.getOrNull()
    override val remoteIpAddress: String? = null
    override val transportMedium: TransportMedium = TransportMedium.BLUETOOTH
    override fun close() {
        runCatching { socket.close() }
    }
}

class TcpSocketChannel(
    private val socket: Socket,
    override val transportMedium: TransportMedium = TransportMedium.WIFI_HOTSPOT,
) : TransportChannel {
    init {
        runCatching {
            socket.tcpNoDelay = true
            socket.keepAlive = true
        }
    }

    override val inputStream: InputStream get() = socket.getInputStream()
    override val outputStream: OutputStream get() = socket.getOutputStream()
    override val remoteBluetoothDevice: BluetoothDevice? = null
    override val remoteIpAddress: String?
        get() = runCatching { socket.inetAddress?.hostAddress }.getOrNull()
    override fun close() {
        runCatching { socket.close() }
    }
}

/**
 * Dedicated encrypted transport layer supporting both Bluetooth RFCOMM/L2CAP and Local Wi-Fi/Hotspot TCP:
 * - Buffered input/output streams
 * - Strict packet framing via PacketDecoder
 * - Priority bounded outbound queues (Audio packets prioritized over control/text)
 * - Optional AES-GCM payload decryption/encryption hook
 * - Throughput and corruption monitoring
 */
class BluetoothTransport(
    private val channel: TransportChannel,
    private val securityManager: SecurityManager,
    private val scope: CoroutineScope,
    private val onTransportClosed: (Throwable?) -> Unit,
) {
    constructor(
        socket: BluetoothSocket,
        securityManager: SecurityManager,
        scope: CoroutineScope,
        onTransportClosed: (Throwable?) -> Unit,
    ) : this(BluetoothSocketChannel(socket), securityManager, scope, onTransportClosed)

    val transportMedium: TransportMedium get() = channel.transportMedium
    val remoteIpAddress: String? get() = channel.remoteIpAddress
    private val decoder = PacketDecoder()
    private val isClosed = AtomicBoolean(false)
    val isConnected: Boolean get() = !isClosed.get()

    // High-priority bounded audio queue: drops oldest stale frame under congestion
    private val audioOutboundQueue = Channel<Packet>(
        capacity = Constants.AUDIO_OUTBOUND_QUEUE_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    // Control & text messaging bounded queue
    private val controlOutboundQueue = Channel<Packet>(
        capacity = Constants.CONTROL_OUTBOUND_QUEUE_CAPACITY,
        onBufferOverflow = BufferOverflow.SUSPEND,
    )

    // Best-effort bounded video frame queue: keeps only freshest frames so audio never lags
    private val videoOutboundQueue = Channel<Packet>(
        capacity = Constants.VIDEO_OUTBOUND_QUEUE_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val _inboundPackets = MutableSharedFlow<Packet>(extraBufferCapacity = 128)
    val inboundPackets: SharedFlow<Packet> = _inboundPackets.asSharedFlow()

    private val _inboundAudioPackets = MutableSharedFlow<Packet>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val inboundAudioPackets: SharedFlow<Packet> = _inboundAudioPackets.asSharedFlow()

    private val _inboundVideoPackets = MutableSharedFlow<Packet>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val inboundVideoPackets: SharedFlow<Packet> = _inboundVideoPackets.asSharedFlow()

    private val bytesSentWindow = AtomicLong(0L)
    private val windowStartMs = AtomicLong(System.currentTimeMillis())

    @Volatile
    var lastInboundActivityMs: Long = System.currentTimeMillis()
        private set

    @Volatile
    var measuredBitrateBps: Int = if (channel.transportMedium.isWifiBased) {
        Constants.OPUS_WIFI_BITRATE_BPS
    } else {
        Constants.OPUS_DEFAULT_BITRATE_BPS
    }
        private set

    private var readerJob: Job? = null
    private var writerJob: Job? = null

    fun start() {
        readerJob = scope.launch(Dispatchers.IO) { runReaderLoop() }
        writerJob = scope.launch(Dispatchers.IO) { runPriorityWriterLoop() }
    }

    fun enqueueAudio(packet: Packet): Boolean {
        if (isClosed.get()) return false
        return audioOutboundQueue.trySend(packet).isSuccess
    }

    fun enqueueVideo(packet: Packet): Boolean {
        if (isClosed.get()) return false
        return videoOutboundQueue.trySend(packet).isSuccess
    }

    suspend fun sendControlOrMessage(packet: Packet): Boolean {
        if (isClosed.get()) return false
        return try {
            controlOutboundQueue.send(packet)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun trySendControl(packet: Packet): Boolean {
        if (isClosed.get()) return false
        return controlOutboundQueue.trySend(packet).isSuccess
    }

    private suspend fun runPriorityWriterLoop() {
        val out = BufferedOutputStream(channel.outputStream, 65_536)
        try {
            while (scope.isActive && !isClosed.get()) {
                // 1. Always drain queued audio packets first!
                // 2. Drain control/call-signaling/chat messages next so calls/messages stay responsive
                // 3. Send freshest video frame last (drops stale frames under congestion)
                val nextPacket: Packet = audioOutboundQueue.tryReceive().getOrNull()
                    ?: controlOutboundQueue.tryReceive().getOrNull()
                    ?: videoOutboundQueue.tryReceive().getOrNull()
                    ?: select {
                        audioOutboundQueue.onReceive { it }
                        controlOutboundQueue.onReceive { it }
                        videoOutboundQueue.onReceive { it }
                    }

                val wirePacket = prepareOutboundPacket(nextPacket)
                val encoded = PacketEncoder.encode(wirePacket)
                out.write(encoded)
                // Flush immediately for real-time audio/video or when queues empty
                if (nextPacket.type == PacketType.AUDIO_PACKET ||
                    nextPacket.type == PacketType.WALKIE_TALKIE_AUDIO ||
                    nextPacket.type == PacketType.MESH_CALL_AUDIO ||
                    nextPacket.type == PacketType.VIDEO_FRAME ||
                    nextPacket.type == PacketType.MESH_CALL_VIDEO ||
                    (audioOutboundQueue.isEmpty && controlOutboundQueue.isEmpty && videoOutboundQueue.isEmpty)
                ) {
                    out.flush()
                }
                recordThroughput(encoded.size)
            }
        } catch (e: Exception) {
            if (!isClosed.get()) {
                Logger.w("Transport", "Writer loop ended", e)
                close(e)
            }
        } finally {
            runCatching { out.flush() }
        }
    }

    private suspend fun runReaderLoop() {
        val input = BufferedInputStream(channel.inputStream, 65_536)
        val readBuffer = ByteArray(32_768)
        try {
            while (scope.isActive && !isClosed.get()) {
                val readCount = input.read(readBuffer)
                if (readCount == -1) {
                    throw IOException("Remote peer closed ${channel.transportMedium} stream")
                }
                if (readCount > 0) {
                    lastInboundActivityMs = System.currentTimeMillis()
                }
                val events = decoder.feed(readBuffer, readCount)
                for (event in events) {
                    when (event) {
                        is PacketDecoder.DecodeEvent.CorruptedPacket -> {
                            Logger.w("Transport", "Discarded invalid packet: ${event.reason}")
                        }
                        is PacketDecoder.DecodeEvent.ValidPacket -> {
                            handleDecodedPacket(event.packet)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (!isClosed.get()) {
                Logger.w("Transport", "Reader loop ended", e)
                close(e)
            }
        }
    }

    private fun prepareOutboundPacket(packet: Packet): Packet {
        val shouldEncrypt = packet.type != PacketType.HANDSHAKE &&
            packet.type != PacketType.AUTH_REQUEST &&
            packet.type != PacketType.AUTH_RESPONSE &&
            securityManager.hasActiveSession()

        if (!shouldEncrypt) return packet
        val encryptedPayload = securityManager.encrypt(packet.payload, packet.buildAad())
        return packet.copy(encrypted = true, payload = encryptedPayload)
    }

    private suspend fun handleDecodedPacket(packet: Packet) {
        val isHandshake = packet.type == PacketType.HANDSHAKE ||
            packet.type == PacketType.AUTH_REQUEST ||
            packet.type == PacketType.AUTH_RESPONSE

        val finalPacket = if (!isHandshake && securityManager.hasActiveSession()) {
            if (!packet.encrypted) {
                Logger.w("Transport", "Rejected unencrypted packet post-handshake: ${packet.type}")
                return
            }
            val channel = when (packet.type) {
                PacketType.AUDIO_PACKET,
                PacketType.WALKIE_TALKIE_AUDIO,
                PacketType.MESH_CALL_AUDIO -> SecurityManager.ReplayChannel.AUDIO
                PacketType.VIDEO_FRAME,
                PacketType.MESH_CALL_VIDEO -> SecurityManager.ReplayChannel.VIDEO
                else -> SecurityManager.ReplayChannel.CONTROL
            }
            if (!securityManager.checkAndRecordReplay(packet.sequenceNumber, channel)) {
                Logger.w("Transport", "Replay detected or stale sequence on ${packet.type}")
                return
            }
            val decrypted = securityManager.decrypt(packet.payload, packet.buildAad()) ?: return
            packet.copy(encrypted = false, payload = decrypted)
        } else {
            packet
        }

        when (finalPacket.type) {
            PacketType.AUDIO_PACKET,
            PacketType.WALKIE_TALKIE_AUDIO,
            PacketType.MESH_CALL_AUDIO -> _inboundAudioPackets.emit(finalPacket)
            PacketType.VIDEO_FRAME,
            PacketType.MESH_CALL_VIDEO -> _inboundVideoPackets.emit(finalPacket)
            else -> _inboundPackets.emit(finalPacket)
        }
    }

    private fun recordThroughput(bytesWritten: Int) {
        val total = bytesSentWindow.addAndGet(bytesWritten.toLong())
        val now = System.currentTimeMillis()
        val elapsed = now - windowStartMs.get()
        if (elapsed >= 2000L) {
            val bps = ((total * 8_000L) / elapsed.coerceAtLeast(1L)).toInt()
            val maxBound = if (channel.transportMedium.isWifiBased) {
                Constants.OPUS_WIFI_BITRATE_BPS
            } else {
                Constants.OPUS_MAX_BITRATE_BPS
            }
            // Adapt audio bitrate estimate smoothly inside Opus voice bounds
            measuredBitrateBps = bps.coerceIn(Constants.OPUS_MIN_BITRATE_BPS, maxBound)
            bytesSentWindow.set(0L)
            windowStartMs.set(now)
        }
    }

    fun close(cause: Throwable? = null) {
        if (!isClosed.compareAndSet(false, true)) return
        audioOutboundQueue.close()
        controlOutboundQueue.close()
        videoOutboundQueue.close()
        readerJob?.cancel()
        writerJob?.cancel()
        decoder.reset()
        channel.close()
        onTransportClosed(cause)
    }
}
