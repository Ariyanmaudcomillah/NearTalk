package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import com.example.core.BluetoothManager
import com.example.core.PermissionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

class RfcommServer(
    private val bluetoothManager: BluetoothManager,
    private val permissionManager: PermissionManager,
    private val scope: CoroutineScope,
) {
    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var isListening: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun start(onClientSocketAccepted: suspend (BluetoothSocket) -> Unit): Boolean {
        if (!permissionManager.hasConnectPermission()) return false
        val adapter = bluetoothManager.adapter ?: return false
        if (!runCatching { adapter.isEnabled }.getOrDefault(false)) return false

        stop()

        return try {
            val socket = try {
                // Prefer secure RFCOMM pairing where supported; app-level ECDH+AES-GCM also protects every link
                adapter.listenUsingRfcommWithServiceRecord(
                    Constants.RFCOMM_SERVICE_NAME,
                    Constants.NEAR_TALK_RFCOMM_UUID,
                )
            } catch (e: IOException) {
                Logger.w("RFCOMM", "Secure RFCOMM listen failed, falling back to RFCOMM channel with app-layer ECDH", e)
                adapter.listenUsingInsecureRfcommWithServiceRecord(
                    Constants.RFCOMM_SERVICE_NAME,
                    Constants.NEAR_TALK_RFCOMM_UUID,
                )
            }
            serverSocket = socket
            isListening = true
            acceptJob = scope.launch(Dispatchers.IO) {
                Logger.i("RFCOMM", "Server socket listening")
                while (isActive && isListening) {
                    try {
                        val client = socket.accept()
                        if (client != null) {
                            Logger.i("RFCOMM", "Incoming RFCOMM socket accepted")
                            launch { onClientSocketAccepted(client) }
                        }
                    } catch (e: IOException) {
                        if (isListening) {
                            Logger.w("RFCOMM", "Server accept loop interrupted", e)
                        }
                        break
                    } catch (e: SecurityException) {
                        Logger.w("RFCOMM", "Permission lost during RFCOMM accept", e)
                        break
                    } catch (t: Throwable) {
                        Logger.w("RFCOMM", "Unexpected RFCOMM accept error", t)
                        break
                    }
                }
                isListening = false
            }
            true
        } catch (e: SecurityException) {
            Logger.w("RFCOMM", "Permission denied starting RFCOMM server", e)
            false
        } catch (e: Exception) {
            Logger.e("RFCOMM", "Failed to start RFCOMM server", e)
            false
        }
    }

    fun stop() {
        isListening = false
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}
