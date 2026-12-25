package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager as SystemBluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import com.example.core.PermissionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class GattFriendRequestPayload(
    val requestId: String,
    val deviceId: String,
    val displayName: String,
    val nickname: String,
    val fingerprint: String,
) {
    fun encode(): ByteArray {
        val reqB = requestId.toByteArray(Charsets.UTF_8)
        val idB = deviceId.toByteArray(Charsets.UTF_8)
        val nameB = displayName.take(32).toByteArray(Charsets.UTF_8)
        val nickB = nickname.take(24).toByteArray(Charsets.UTF_8)
        val fpB = fingerprint.take(24).toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(20 + reqB.size + idB.size + nameB.size + nickB.size + fpB.size)
            .putInt(reqB.size).put(reqB)
            .putInt(idB.size).put(idB)
            .putInt(nameB.size).put(nameB)
            .putInt(nickB.size).put(nickB)
            .putInt(fpB.size).put(fpB)
            .array()
    }

    companion object {
        fun decode(bytes: ByteArray): GattFriendRequestPayload? = runCatching {
            val bb = ByteBuffer.wrap(bytes)
            fun readStr(): String {
                val len = bb.int
                require(len in 0..256)
                return ByteArray(len).also { bb.get(it) }.toString(Charsets.UTF_8)
            }
            GattFriendRequestPayload(
                requestId = readStr(),
                deviceId = readStr(),
                displayName = readStr(),
                nickname = readStr(),
                fingerprint = readStr(),
            )
        }.getOrNull()
    }
}

sealed class FriendDecision {
    data object Pending : FriendDecision()
    data class Accepted(val l2capPsm: Int) : FriendDecision()
    data object Rejected : FriendDecision()
    data object Blocked : FriendDecision()

    fun encode(requestId: String): ByteArray {
        val code: Byte = when (this) {
            Pending -> 0
            is Accepted -> 1
            Rejected -> 2
            Blocked -> 3
        }
        val psm = (this as? Accepted)?.l2capPsm ?: -1
        val reqB = requestId.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(1 + 4 + 4 + reqB.size)
            .put(code)
            .putInt(psm)
            .putInt(reqB.size)
            .put(reqB)
            .array()
    }

    companion object {
        fun decode(bytes: ByteArray): Pair<String, FriendDecision>? = runCatching {
            val bb = ByteBuffer.wrap(bytes)
            val code = bb.get()
            val psm = bb.int
            val reqLen = bb.int
            require(reqLen in 0..128)
            val reqB = ByteArray(reqLen).also { bb.get(it) }
            val reqId = String(reqB, Charsets.UTF_8)
            val decision = when (code.toInt()) {
                1 -> Accepted(psm)
                2 -> Rejected
                3 -> Blocked
                else -> Pending
            }
            reqId to decision
        }.getOrNull()
    }
}

class GattFriendServer(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val scope: CoroutineScope,
    private val onIncomingRequest: (device: BluetoothDevice, payload: GattFriendRequestPayload) -> Unit,
) {
    private val systemBtManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? SystemBluetoothManager

    private var gattServer: BluetoothGattServer? = null
    private var decisionCharacteristic: BluetoothGattCharacteristic? = null

    private val preparedBuffers = ConcurrentHashMap<String, ByteArrayOutputStream>()
    private val subscribedDevices = ConcurrentHashMap<String, BluetoothDevice>()

    @Volatile
    private var currentRequestId: String = ""

    @Volatile
    private var currentDecisionBytes: ByteArray = FriendDecision.Pending.encode("")

    @Volatile
    private var requestingDevice: BluetoothDevice? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (!permissionManager.hasConnectPermission()) return false
        val mgr = systemBtManager ?: return false
        if (gattServer != null) return true

        val callback = object : BluetoothGattServerCallback() {
            override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
                runCatching {
                    if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        preparedBuffers.remove(device.address)
                        subscribedDevices.remove(device.address)
                    }
                }.onFailure { Logger.w("GATT", "GattFriendServer onConnectionStateChange error", it) }
            }

            override fun onCharacteristicReadRequest(
                device: BluetoothDevice,
                requestId: Int,
                offset: Int,
                characteristic: BluetoothGattCharacteristic,
            ) {
                runCatching {
                    if (characteristic.uuid == Constants.CHAR_FRIEND_DECISION_UUID) {
                        val data = currentDecisionBytes
                        val slice = if (offset in 0 until data.size) data.copyOfRange(offset, data.size) else ByteArray(0)
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
                    } else {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null)
                    }
                }.onFailure { Logger.w("GATT", "GattFriendServer onCharacteristicReadRequest error", it) }
            }

            override fun onCharacteristicWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                characteristic: BluetoothGattCharacteristic,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                runCatching {
                    if (characteristic.uuid != Constants.CHAR_FRIEND_REQUEST_UUID) {
                        if (responseNeeded) {
                            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_WRITE_NOT_PERMITTED, offset, null)
                        }
                        return
                    }

                    if (preparedWrite) {
                        val stream = preparedBuffers.getOrPut(device.address) { ByteArrayOutputStream() }
                        if (value != null) stream.write(value)
                        if (responseNeeded) {
                            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                        }
                    } else {
                        val bytes = value ?: ByteArray(0)
                        if (responseNeeded) {
                            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, bytes)
                        }
                        processIncomingRequestBytes(device, bytes)
                    }
                }.onFailure { Logger.w("GATT", "GattFriendServer onCharacteristicWriteRequest error", it) }
            }

            override fun onExecuteWrite(device: BluetoothDevice, requestId: Int, execute: Boolean) {
                runCatching {
                    val stream = preparedBuffers.remove(device.address)
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                    if (execute && stream != null) {
                        processIncomingRequestBytes(device, stream.toByteArray())
                    }
                }.onFailure { Logger.w("GATT", "GattFriendServer onExecuteWrite error", it) }
            }

            override fun onDescriptorWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                descriptor: BluetoothGattDescriptor,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                runCatching {
                    if (descriptor.uuid == Constants.CCCD_UUID) {
                        val enable = value?.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == true
                        if (enable) {
                            subscribedDevices[device.address] = device
                        } else {
                            subscribedDevices.remove(device.address)
                        }
                    }
                    if (responseNeeded) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                    }
                }.onFailure { Logger.w("GATT", "GattFriendServer onDescriptorWriteRequest error", it) }
            }
        }

        return try {
            val server = mgr.openGattServer(context, callback) ?: return false
            val service = BluetoothGattService(
                Constants.NEAR_TALK_GATT_SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY,
            )

            val requestChar = BluetoothGattCharacteristic(
                Constants.CHAR_FRIEND_REQUEST_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )

            val decisionChar = BluetoothGattCharacteristic(
                Constants.CHAR_FRIEND_DECISION_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ,
            )
            val cccd = BluetoothGattDescriptor(
                Constants.CCCD_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
            )
            decisionChar.addDescriptor(cccd)

            service.addCharacteristic(requestChar)
            service.addCharacteristic(decisionChar)
            server.addService(service)

            decisionCharacteristic = decisionChar
            gattServer = server
            Logger.i("GATT", "GattFriendServer started")
            true
        } catch (e: SecurityException) {
            Logger.w("GATT", "Permission denied opening GattFriendServer", e)
            false
        } catch (e: Exception) {
            Logger.e("GATT", "Failed opening GattFriendServer", e)
            false
        }
    }

    private fun processIncomingRequestBytes(device: BluetoothDevice, bytes: ByteArray) {
        val parsed = GattFriendRequestPayload.decode(bytes) ?: return
        currentRequestId = parsed.requestId
        requestingDevice = device
        currentDecisionBytes = FriendDecision.Pending.encode(parsed.requestId)
        scope.launch {
            onIncomingRequest(device, parsed)
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun sendDecision(requestId: String, decision: FriendDecision) {
        if (!permissionManager.hasConnectPermission()) return
        val encoded = decision.encode(requestId)
        currentDecisionBytes = encoded
        val server = gattServer ?: return
        val char = decisionCharacteristic ?: return

        val targets = buildList {
            requestingDevice?.let { add(it) }
            subscribedDevices.values.forEach { dev ->
                if (none { it.address == dev.address }) add(dev)
            }
        }
        for (target in targets) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    server.notifyCharacteristicChanged(target, char, false, encoded)
                } else {
                    char.value = encoded
                    server.notifyCharacteristicChanged(target, char, false)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        preparedBuffers.clear()
        subscribedDevices.clear()
        requestingDevice = null
        val server = gattServer
        gattServer = null
        decisionCharacteristic = null
        if (server != null && permissionManager.hasConnectPermission()) {
            runCatching { server.close() }
        }
    }
}

class GattFriendClient(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val scope: CoroutineScope,
) {
    private var activeGatt: BluetoothGatt? = null
    private var pollJob: Job? = null

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun sendRequestAndWaitDecision(
        device: BluetoothDevice,
        payload: GattFriendRequestPayload,
        timeoutMs: Long = 45_000L,
    ): FriendDecision {
        if (!permissionManager.hasConnectPermission()) {
            throw SecurityException("Bluetooth connect permission not granted")
        }

        close()

        val resultDeferred = CompletableDeferred<FriendDecision>()
        val encodedPayload = payload.encode()

        val callback = object : BluetoothGattCallback() {
            private var decisionChar: BluetoothGattCharacteristic? = null
            private var requestSent = false

            private inline fun guardCallback(block: () -> Unit) {
                try {
                    block()
                } catch (t: Throwable) {
                    Logger.w("GATT", "GattFriendClient Binder callback error", t)
                    if (!resultDeferred.isCompleted) {
                        resultDeferred.completeExceptionally(
                            IllegalStateException(t.message ?: "Bluetooth GATT error", t),
                        )
                    }
                }
            }

            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) = guardCallback {
                if (status != BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!resultDeferred.isCompleted) {
                        resultDeferred.completeExceptionally(IllegalStateException("GATT connection failed (status=$status)"))
                    }
                    return@guardCallback
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Logger.i("GATT", "Connected to remote GATT server, requesting MTU")
                    if (!gatt.requestMtu(247)) {
                        gatt.discoverServices()
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!resultDeferred.isCompleted) {
                        resultDeferred.completeExceptionally(IllegalStateException("Remote device disconnected"))
                    }
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) = guardCallback {
                Logger.d("GATT", "Negotiated MTU=$mtu status=$status")
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = guardCallback {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    resultDeferred.completeExceptionally(IllegalStateException("Service discovery failed ($status)"))
                    return@guardCallback
                }
                val service = gatt.getService(Constants.NEAR_TALK_GATT_SERVICE_UUID)
                val reqChar = service?.getCharacteristic(Constants.CHAR_FRIEND_REQUEST_UUID)
                val decChar = service?.getCharacteristic(Constants.CHAR_FRIEND_DECISION_UUID)
                if (reqChar == null || decChar == null) {
                    resultDeferred.completeExceptionally(IllegalStateException("Remote device is not ready for NEAR TALK requests"))
                    return@guardCallback
                }
                decisionChar = decChar

                // Enable notification on decision characteristic
                gatt.setCharacteristicNotification(decChar, true)
                val cccd = decChar.getDescriptor(Constants.CCCD_UUID)
                if (cccd != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(cccd)
                    }
                } else {
                    writeFriendRequest(gatt, reqChar, encodedPayload)
                    requestSent = true
                }
            }

            override fun onDescriptorWrite(
                gatt: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                status: Int,
            ) = guardCallback {
                if (!requestSent) {
                    val reqChar = gatt.getService(Constants.NEAR_TALK_GATT_SERVICE_UUID)
                        ?.getCharacteristic(Constants.CHAR_FRIEND_REQUEST_UUID)
                    if (reqChar != null) {
                        requestSent = true
                        writeFriendRequest(gatt, reqChar, encodedPayload)
                    }
                }
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) = guardCallback {
                if (characteristic.uuid == Constants.CHAR_FRIEND_REQUEST_UUID) {
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        resultDeferred.completeExceptionally(IllegalStateException("Failed sending friend request ($status)"))
                    } else {
                        // Start resilient poll loop alongside notifications
                        pollJob?.cancel()
                        pollJob = scope.launch(Dispatchers.IO) {
                            while (isActive && !resultDeferred.isCompleted) {
                                delay(1_200L)
                                decisionChar?.let { runCatching { gatt.readCharacteristic(it) } }
                            }
                        }
                    }
                }
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) = guardCallback {
                handleDecisionBytes(value)
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
            ) = guardCallback {
                handleDecisionBytes(characteristic.value ?: ByteArray(0))
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int,
            ) = guardCallback {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    handleDecisionBytes(value)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) = guardCallback {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    handleDecisionBytes(characteristic.value ?: ByteArray(0))
                }
            }

            private fun handleDecisionBytes(bytes: ByteArray) {
                val decoded = FriendDecision.decode(bytes) ?: return
                if (decoded.first == payload.requestId && decoded.second != FriendDecision.Pending) {
                    if (!resultDeferred.isCompleted) {
                        resultDeferred.complete(decoded.second)
                    }
                }
            }

            private fun writeFriendRequest(
                gatt: BluetoothGatt,
                reqChar: BluetoothGattCharacteristic,
                bytes: ByteArray,
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(reqChar, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                } else {
                    reqChar.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    reqChar.value = bytes
                    gatt.writeCharacteristic(reqChar)
                }
            }
        }

        val gatt = runCatching {
            device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull() ?: throw IllegalStateException("Could not open BLE GATT connection")
        activeGatt = gatt

        return try {
            withTimeout(timeoutMs) {
                resultDeferred.await()
            }
        } finally {
            close()
        }
    }

    @SuppressLint("MissingPermission")
    fun close() {
        pollJob?.cancel()
        pollJob = null
        val gatt = activeGatt
        activeGatt = null
        if (gatt != null && permissionManager.hasConnectPermission()) {
            runCatching {
                gatt.disconnect()
                gatt.close()
            }
        }
    }
}
