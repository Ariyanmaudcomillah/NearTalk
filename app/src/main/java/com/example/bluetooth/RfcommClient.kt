package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.example.core.BluetoothManager
import com.example.core.PermissionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

class RfcommClient(
    private val bluetoothManager: BluetoothManager,
    private val permissionManager: PermissionManager,
) {
    @SuppressLint("MissingPermission")
    suspend fun connect(device: BluetoothDevice): BluetoothSocket = withContext(Dispatchers.IO) {
        if (!permissionManager.hasConnectPermission()) {
            throw IOException("Bluetooth connect permission not granted")
        }
        val adapter = bluetoothManager.adapter
            ?: throw IOException("Bluetooth adapter unavailable")
        if (!runCatching { adapter.isEnabled }.getOrDefault(false)) {
            throw IOException("Bluetooth is disabled")
        }

        runCatching { adapter.cancelDiscovery() }

        val socket = try {
            device.createInsecureRfcommSocketToServiceRecord(Constants.NEAR_TALK_RFCOMM_UUID)
        } catch (e: Exception) {
            Logger.w("RFCOMM", "Failed creating RFCOMM socket", e)
            throw IOException("Failed creating RFCOMM socket", e)
        }

        val connected = withTimeoutOrNull(Constants.RFCOMM_CONNECT_TIMEOUT_MS) {
            runCatching {
                socket.connect()
                true
            }.onFailure {
                Logger.w("RFCOMM", "RFCOMM connect failed", it)
                runCatching { socket.close() }
            }.getOrDefault(false)
        } ?: run {
            runCatching { socket.close() }
            false
        }

        if (!connected) {
            throw IOException("RFCOMM connection failed or timed out")
        }
        socket
    }
}
