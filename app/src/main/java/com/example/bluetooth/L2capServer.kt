package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.os.Build
import com.example.core.BluetoothManager
import com.example.core.PermissionManager
import com.example.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * BLE L2CAP Connection-Oriented Channel (CoC) server (Android 10+ / API 29+).
 * Allows incoming connections directly via the BLE ScanResult.device without
 * needing Classic Bluetooth BR/EDR MAC resolution or system PIN pairing dialogs.
 */
class L2capServer(
    private val bluetoothManager: BluetoothManager,
    private val permissionManager: PermissionManager,
    private val scope: CoroutineScope,
) {
    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var psm: Int = -1
        private set

    @Volatile
    var isListening: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun start(onClientSocketAccepted: suspend (BluetoothSocket) -> Unit): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1
        if (!permissionManager.hasConnectPermission()) return -1
        val adapter = bluetoothManager.adapter ?: return -1
        if (!runCatching { adapter.isEnabled }.getOrDefault(false)) return -1

        if (isListening && psm > 0) return psm
        stop()

        return try {
            val socket = adapter.listenUsingInsecureL2capChannel()
            serverSocket = socket
            psm = socket.psm
            isListening = true
            Logger.i("L2CAP", "L2CAP CoC server listening on PSM=$psm")

            acceptJob = scope.launch(Dispatchers.IO) {
                while (isActive && isListening) {
                    try {
                        val client = socket.accept()
                        if (client != null) {
                            Logger.i("L2CAP", "Incoming L2CAP CoC socket accepted")
                            launch { onClientSocketAccepted(client) }
                        }
                    } catch (e: IOException) {
                        if (isListening) {
                            Logger.w("L2CAP", "L2CAP accept loop ended", e)
                        }
                        break
                    } catch (e: SecurityException) {
                        Logger.w("L2CAP", "Permission lost during L2CAP accept", e)
                        break
                    } catch (t: Throwable) {
                        Logger.w("L2CAP", "Unexpected L2CAP accept error", t)
                        break
                    }
                }
                isListening = false
            }
            psm
        } catch (e: SecurityException) {
            Logger.w("L2CAP", "Permission denied starting L2CAP server", e)
            -1
        } catch (e: Exception) {
            Logger.w("L2CAP", "Failed starting L2CAP CoC server", e)
            -1
        }
    }

    fun stop() {
        isListening = false
        psm = -1
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}
