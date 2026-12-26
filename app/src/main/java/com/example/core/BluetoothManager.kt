package com.example.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BluetoothHardwareStatus(
    val isSupported: Boolean = false,
    val isEnabled: Boolean = false,
    val isBleSupported: Boolean = false,
    val isBleAdvertisingSupported: Boolean = false,
)

/**
 * Wi-Fi-first compatibility wrapper.
 * NEAR TALK uses Wi-Fi Direct, Hotspot, and Same Wi-Fi LAN without requesting
 * Bluetooth permissions; this reports Bluetooth hardware cleanly as disabled.
 */
class BluetoothManager(private val context: Context) {
    private val systemManager: android.bluetooth.BluetoothManager? =
        runCatching {
            context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
        }.getOrNull()

    val adapter: BluetoothAdapter?
        get() = runCatching { systemManager?.adapter }.getOrNull()

    private val _hardwareStatus = MutableStateFlow(readStatus())
    val hardwareStatus: StateFlow<BluetoothHardwareStatus> = _hardwareStatus.asStateFlow()

    fun refreshStatus() {
        _hardwareStatus.value = readStatus()
    }

    @SuppressLint("MissingPermission")
    private fun readStatus(): BluetoothHardwareStatus {
        return BluetoothHardwareStatus(
            isSupported = false,
            isEnabled = false,
            isBleSupported = false,
            isBleAdvertisingSupported = false,
        )
    }
}
