package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Build
import com.example.core.BluetoothManager
import com.example.core.PermissionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

class L2capClient(
    private val bluetoothManager: BluetoothManager,
    private val permissionManager: PermissionManager,
) {
    @SuppressLint("MissingPermission")
    suspend fun connect(device: BluetoothDevice, psm: Int): BluetoothSocket = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw IOException("L2CAP CoC requires Android 10+")
        }
        if (!permissionManager.hasConnectPermission()) {
            throw IOException("Bluetooth connect permission not granted")
        }
        if (bluetoothManager.adapter?.isEnabled != true) {
            throw IOException("Bluetooth is disabled")
        }
        if (psm <= 0) {
            throw IOException("Invalid L2CAP PSM: $psm")
        }

        val socket = try {
            device.createInsecureL2capChannel(psm)
        } catch (e: Exception) {
            Logger.w("L2CAP", "Failed creating L2CAP channel for psm=$psm", e)
            throw IOException("Failed creating L2CAP channel", e)
        }

        val connected = withTimeoutOrNull(Constants.RFCOMM_CONNECT_TIMEOUT_MS) {
            runCatching {
                socket.connect()
                true
            }.onFailure {
                Logger.w("L2CAP", "L2CAP connect failed", it)
                runCatching { socket.close() }
            }.getOrDefault(false)
        } ?: run {
            runCatching { socket.close() }
            false
        }

        if (!connected) {
            throw IOException("L2CAP connection failed or timed out")
        }
        socket
    }
}
