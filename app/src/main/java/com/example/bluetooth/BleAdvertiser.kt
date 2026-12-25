package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.os.ParcelUuid
import com.example.core.BluetoothManager
import com.example.core.PermissionManager
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

class BleAdvertiser(
    private val bluetoothManager: BluetoothManager,
    private val permissionManager: PermissionManager,
) {
    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val advLock = Any()
    private var advertiser: BluetoothLeAdvertiser? = null
    private var activeCallback: AdvertiseCallback? = null
    private var activeIdentityKey: String? = null

    @SuppressLint("MissingPermission")
    fun startAdvertising(localDeviceId: String, displayName: String): Boolean {
        if (!permissionManager.hasAdvertisePermission()) {
            _lastError.value = "Bluetooth advertise permission is missing."
            return false
        }
        val adapter = bluetoothManager.adapter
        if (adapter == null || !runCatching { adapter.isEnabled }.getOrDefault(false)) {
            _lastError.value = "Bluetooth is turned off."
            return false
        }
        val bleAdvertiser = runCatching { adapter.bluetoothLeAdvertiser }.getOrNull()
        if (bleAdvertiser == null) {
            _lastError.value = "BLE peripheral advertising is not supported on this device. Use Scan or QR Pair."
            return false
        }

        val cleanName = displayName.trim().ifBlank { "NEAR TALK User" }
        val identityKey = "$localDeviceId|$cleanName"

        synchronized(advLock) {
            if ((_isAdvertising.value || activeCallback != null) && activeIdentityKey == identityKey) {
                return true
            }
            stopAdvertisingLocked()

            val shortIdBytes = deriveShortIdBytes(localDeviceId)
            val nameBytes = truncateUtf8Bytes(cleanName, maxBytes = 17)
            val mfgPayload = ByteArray(1 + shortIdBytes.size + nameBytes.size)
            mfgPayload[0] = Constants.PROTOCOL_VERSION
            System.arraycopy(shortIdBytes, 0, mfgPayload, 1, shortIdBytes.size)
            System.arraycopy(nameBytes, 0, mfgPayload, 1 + shortIdBytes.size, nameBytes.size)

            // Primary packet: 128-bit NEAR TALK Service UUID (21 bytes total <= 31 byte BLE limit)
            val primaryData = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(ParcelUuid(Constants.NEAR_TALK_BLE_SERVICE_UUID))
                .build()

            // Scan response: Manufacturer ID 0x4E54 ('NT') + 8-byte shortId + UTF-8 name
            val scanResponse = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addManufacturerData(MANUFACTURER_ID_NT, mfgPayload)
                .build()

            return startAdvertisingInternalLocked(
                bleAdvertiser = bleAdvertiser,
                primaryData = primaryData,
                scanResponse = scanResponse,
                identityKey = identityKey,
                lowPowerFallback = false,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertisingInternalLocked(
        bleAdvertiser: BluetoothLeAdvertiser,
        primaryData: AdvertiseData,
        scanResponse: AdvertiseData,
        identityKey: String,
        lowPowerFallback: Boolean,
    ): Boolean {
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(
                if (lowPowerFallback) {
                    AdvertiseSettings.ADVERTISE_MODE_BALANCED
                } else {
                    AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                },
            )
            .setTxPowerLevel(
                if (lowPowerFallback) {
                    AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM
                } else {
                    AdvertiseSettings.ADVERTISE_TX_POWER_HIGH
                },
            )
            .setConnectable(true)
            .setTimeout(0)
            .build()

        lateinit var callback: AdvertiseCallback
        callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                runCatching {
                    synchronized(advLock) {
                        if (activeCallback !== callback) return@synchronized
                        _isAdvertising.value = true
                        _lastError.value = null
                    }
                    Logger.i("BLE", "BLE advertising started (fallback=$lowPowerFallback)")
                }
            }

            override fun onStartFailure(errorCode: Int) {
                runCatching {
                    var shouldRetryFallback = false
                    synchronized(advLock) {
                        if (activeCallback !== callback) return@synchronized
                        if (errorCode == ADVERTISE_FAILED_ALREADY_STARTED) {
                            _isAdvertising.value = true
                            _lastError.value = null
                            return
                        }
                        if (!lowPowerFallback &&
                            (errorCode == ADVERTISE_FAILED_FEATURE_UNSUPPORTED || errorCode == ADVERTISE_FAILED_INTERNAL_ERROR)
                        ) {
                            stopAdvertisingLocked()
                            shouldRetryFallback = true
                        } else {
                            activeCallback = null
                            activeIdentityKey = null
                            _isAdvertising.value = false
                            _lastError.value = describeAdvertiseError(errorCode)
                        }
                    }
                    if (shouldRetryFallback) {
                        synchronized(advLock) {
                            startAdvertisingInternalLocked(
                                bleAdvertiser = bleAdvertiser,
                                primaryData = primaryData,
                                scanResponse = scanResponse,
                                identityKey = identityKey,
                                lowPowerFallback = true,
                            )
                        }
                    } else {
                        Logger.w("BLE", "BLE advertising failed with code $errorCode")
                    }
                }
            }
        }

        return try {
            advertiser = bleAdvertiser
            activeCallback = callback
            activeIdentityKey = identityKey
            bleAdvertiser.startAdvertising(settings, primaryData, scanResponse, callback)
            true
        } catch (e: SecurityException) {
            activeCallback = null
            activeIdentityKey = null
            _isAdvertising.value = false
            _lastError.value = "Bluetooth advertise permission denied."
            false
        } catch (e: Exception) {
            activeCallback = null
            activeIdentityKey = null
            _isAdvertising.value = false
            _lastError.value = "Unable to start BLE advertising."
            Logger.e("BLE", "Error starting BLE advertising", e)
            false
        }
    }

    fun stopAdvertising() {
        synchronized(advLock) {
            stopAdvertisingLocked()
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertisingLocked() {
        val cb = activeCallback
        val adv = advertiser
        activeCallback = null
        activeIdentityKey = null
        _isAdvertising.value = false
        if (cb != null && adv != null && permissionManager.hasAdvertisePermission()) {
            runCatching { adv.stopAdvertising(cb) }
        }
    }

    companion object {
        const val MANUFACTURER_ID_NT = 0x4E54 // 'NT'

        fun deriveShortIdBytes(deviceId: String): ByteArray {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(deviceId.toByteArray(Charsets.UTF_8))
            return digest.copyOf(8)
        }

        fun formatShortId(bytes: ByteArray): String =
            bytes.joinToString("") { "%02X".format(it) }

        /**
         * Truncates UTF-8 string cleanly at codepoint boundaries so multi-byte characters
         * (e.g., Bengali or emojis) never produce malformed trailing bytes in BLE scan responses.
         */
        fun truncateUtf8Bytes(input: String, maxBytes: Int): ByteArray {
            if (maxBytes <= 0 || input.isEmpty()) return ByteArray(0)
            val full = input.toByteArray(Charsets.UTF_8)
            if (full.size <= maxBytes) return full
            val builder = StringBuilder()
            var usedBytes = 0
            var i = 0
            while (i < input.length) {
                val cp = input.codePointAt(i)
                val charCount = Character.charCount(cp)
                val slice = input.substring(i, i + charCount)
                val sliceBytes = slice.toByteArray(Charsets.UTF_8).size
                if (usedBytes + sliceBytes > maxBytes) break
                builder.append(slice)
                usedBytes += sliceBytes
                i += charCount
            }
            return builder.toString().toByteArray(Charsets.UTF_8)
        }

        private fun describeAdvertiseError(errorCode: Int): String = when (errorCode) {
            AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS ->
                "Too many Bluetooth advertisers active. Use QR Pair or Fast Wi-Fi."
            AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED ->
                "BLE advertising unsupported on this phone. You can still scan or use QR Pair."
            AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE ->
                "Display name too long for BLE broadcast."
            else ->
                "BLE advertise failed (code $errorCode). Try toggling Bluetooth."
        }
    }
}
