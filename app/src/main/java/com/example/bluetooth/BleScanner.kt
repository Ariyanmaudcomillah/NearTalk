package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.ParcelUuid
import com.example.core.BluetoothManager
import com.example.core.PermissionManager
import com.example.data.repository.DeviceRepository
import com.example.radar.RadarMath
import com.example.radar.RssiKalmanFilter
import com.example.util.Constants
import com.example.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class ParsedBleDeviceIdentity(
    val shortId: String,
    val displayName: String,
    val fromManufacturerPayload: Boolean,
)

class BleScanner(
    private val bluetoothManager: BluetoothManager,
    private val permissionManager: PermissionManager,
    private val deviceRepository: DeviceRepository,
    private val scope: CoroutineScope,
) {
    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isRadarActive = MutableStateFlow(false)
    val isRadarActive: StateFlow<Boolean> = _isRadarActive.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _radarDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val radarDevices: StateFlow<List<DiscoveredDevice>> = _radarDevices.asStateFlow()

    private val _scanStatusMessage = MutableStateFlow<String?>(null)
    val scanStatusMessage: StateFlow<String?> = _scanStatusMessage.asStateFlow()

    private val _requiresLocationEnable = MutableStateFlow(false)
    val requiresLocationEnable: StateFlow<Boolean> = _requiresLocationEnable.asStateFlow()

    private val deviceCache = ConcurrentHashMap<String, DiscoveredDevice>()
    private val macToShortId = ConcurrentHashMap<String, String>()
    private val kalmanFilters = ConcurrentHashMap<String, RssiKalmanFilter>()
    private val scanLock = Any()
    private val scanTokenGen = AtomicLong(0L)

    @Volatile
    private var activeScanToken: Long = 0L
    private var scanner: BluetoothLeScanner? = null
    private var activeCallback: ScanCallback? = null
    private var timeoutJob: Job? = null
    private var unfilteredFallbackJob: Job? = null
    private var radarBurstJob: Job? = null
    private var radarPrunerJob: Job? = null

    @SuppressLint("MissingPermission")
    fun startScan(
        timeoutMs: Long = Constants.BLE_SCAN_TIMEOUT_MS,
        preserveExistingCache: Boolean = false,
    ): Boolean {
        if (!permissionManager.hasScanPermission()) {
            _requiresLocationEnable.value = false
            _scanStatusMessage.value = "Bluetooth scan permission is required."
            return false
        }
        if (permissionManager.needsLocationToggleForBleScan()) {
            _requiresLocationEnable.value = true
            _scanStatusMessage.value = "Turn on phone Location (GPS) so Android 8–11 can scan Bluetooth devices."
            return false
        }
        _requiresLocationEnable.value = false

        val adapter = bluetoothManager.adapter
        if (adapter == null || !runCatching { adapter.isEnabled }.getOrDefault(false)) {
            _scanStatusMessage.value = "Turn on Bluetooth to scan for nearby devices."
            return false
        }
        val leScanner = runCatching { adapter.bluetoothLeScanner }.getOrNull()
        if (leScanner == null) {
            _scanStatusMessage.value = "BLE scanning is unavailable on this hardware."
            return false
        }

        val myToken: Long
        synchronized(scanLock) {
            stopSingleScanLocked()
            if (!preserveExistingCache) {
                deviceCache.clear()
                macToShortId.clear()
                kalmanFilters.clear()
                _discoveredDevices.value = emptyList()
            }
            _scanStatusMessage.value = null

            myToken = scanTokenGen.incrementAndGet()
            activeScanToken = myToken
            scanner = leScanner
            _isScanning.value = true
        }

        val started = startScanInternal(
            leScanner = leScanner,
            myToken = myToken,
            useHardwareFilter = true,
            balancedMode = false,
            remainingMs = timeoutMs,
        )

        if (started) {
            scheduleTimeoutAndFallback(
                leScanner = leScanner,
                myToken = myToken,
                timeoutMs = timeoutMs,
            )
        }
        return started
    }

    @SuppressLint("MissingPermission")
    private fun startScanInternal(
        leScanner: BluetoothLeScanner,
        myToken: Long,
        useHardwareFilter: Boolean,
        balancedMode: Boolean,
        remainingMs: Long,
    ): Boolean {
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                runCatching {
                    handleScanResult(result, myToken)
                }.onFailure {
                    Logger.w("BLE", "Handled onScanResult error", it)
                }
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                runCatching {
                    results.forEach { handleScanResult(it, myToken) }
                }.onFailure {
                    Logger.w("BLE", "Handled onBatchScanResults error", it)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                runCatching {
                    var fallbackToSoftware = false
                    var fallbackToBalanced = false
                    synchronized(scanLock) {
                        if (activeScanToken != myToken) return@synchronized
                        if (useHardwareFilter) {
                            fallbackToSoftware = true
                        } else if (!balancedMode) {
                            fallbackToBalanced = true
                        } else {
                            _isScanning.value = false
                            activeCallback = null
                        }
                    }
                    when {
                        fallbackToSoftware -> {
                            Logger.w("BLE", "Hardware ScanFilter failed ($errorCode); switching to software-filtered BLE scan")
                            startScanInternal(
                                leScanner = leScanner,
                                myToken = myToken,
                                useHardwareFilter = false,
                                balancedMode = balancedMode,
                                remainingMs = remainingMs,
                            )
                        }
                        fallbackToBalanced -> {
                            Logger.w("BLE", "LOW_LATENCY scan failed ($errorCode); switching to BALANCED scan")
                            startScanInternal(
                                leScanner = leScanner,
                                myToken = myToken,
                                useHardwareFilter = false,
                                balancedMode = true,
                                remainingMs = remainingMs,
                            )
                        }
                        else -> {
                            _scanStatusMessage.value = "Scan failed (error $errorCode). Try toggling Bluetooth."
                            Logger.w("BLE", "BLE scan failed with error $errorCode")
                        }
                    }
                }
            }
        }

        val filters: List<ScanFilter>? = if (useHardwareFilter) {
            listOf(
                ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(Constants.NEAR_TALK_BLE_SERVICE_UUID))
                    .build(),
            )
        } else {
            null
        }

        val settings = ScanSettings.Builder()
            .setScanMode(if (balancedMode) ScanSettings.SCAN_MODE_BALANCED else ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0L)
            .build()

        return try {
            val prevCb = synchronized(scanLock) {
                if (activeScanToken != myToken) return false
                val old = activeCallback
                activeCallback = callback
                old
            }
            if (prevCb != null && permissionManager.hasScanPermission()) {
                runCatching { leScanner.stopScan(prevCb) }
            }
            leScanner.startScan(filters, settings, callback)
            Logger.i("BLE", "BLE scan started (hwFilter=$useHardwareFilter, balanced=$balancedMode)")
            true
        } catch (e: SecurityException) {
            synchronized(scanLock) {
                if (activeScanToken == myToken) {
                    activeCallback = null
                    _isScanning.value = false
                }
            }
            _scanStatusMessage.value = "Bluetooth scan permission denied."
            false
        } catch (e: Exception) {
            if (useHardwareFilter) {
                Logger.w("BLE", "Hardware-filtered startScan threw, retrying unfiltered", e)
                return startScanInternal(
                    leScanner = leScanner,
                    myToken = myToken,
                    useHardwareFilter = false,
                    balancedMode = true,
                    remainingMs = remainingMs,
                )
            }
            synchronized(scanLock) {
                if (activeScanToken == myToken) {
                    activeCallback = null
                    _isScanning.value = false
                }
            }
            _scanStatusMessage.value = "Could not start Bluetooth scan."
            Logger.e("BLE", "Error starting BLE scan", e)
            false
        }
    }

    private fun scheduleTimeoutAndFallback(
        leScanner: BluetoothLeScanner,
        myToken: Long,
        timeoutMs: Long,
    ) {
        synchronized(scanLock) {
            if (activeScanToken != myToken) return
            unfilteredFallbackJob?.cancel()
            timeoutJob?.cancel()

            // Many MediaTek/Unisoc/OEM BLE chipsets drop 128-bit hardware ScanFilter matches.
            // If 0 devices are found after 1.8s, seamlessly switch to unfiltered BLE scan + software filter.
            if (timeoutMs >= 3_500L) {
                unfilteredFallbackJob = scope.launch {
                    delay(1_800L)
                    val shouldSwitch = synchronized(scanLock) {
                        activeScanToken == myToken && _isScanning.value && deviceCache.isEmpty()
                    }
                    if (shouldSwitch) {
                        Logger.i("BLE", "No devices via hardware ScanFilter after 1.8s; switching to software-filtered scan")
                        startScanInternal(
                            leScanner = leScanner,
                            myToken = myToken,
                            useHardwareFilter = false,
                            balancedMode = false,
                            remainingMs = (timeoutMs - 1_800L).coerceAtLeast(3_000L),
                        )
                    }
                }
            }

            timeoutJob = scope.launch {
                delay(timeoutMs)
                var didTimeout = false
                synchronized(scanLock) {
                    if (activeScanToken == myToken && _isScanning.value) {
                        stopSingleScanLocked()
                        didTimeout = true
                    }
                }
                if (didTimeout && deviceCache.isEmpty() && !_isRadarActive.value) {
                    _scanStatusMessage.value =
                        "No nearby NEAR TALK devices found. Ensure both phones have Bluetooth ON & NEAR TALK open, or use QR / Fast Wi-Fi."
                }
            }
        }
    }

    /**
     * Runs duty-cycled BLE bursts (4.5s active scan, 2.5s rest) for Radar View
     * while preserving Kalman-filtered RSSI state and pruning peers unseen for >12s.
     */
    fun startRadarBurstScanning() {
        if (_isRadarActive.value && radarBurstJob?.isActive == true) return
        stopRadarScanning()
        if (!permissionManager.hasScanPermission()) {
            _scanStatusMessage.value = "Bluetooth scan permission is required."
            return
        }
        if (permissionManager.needsLocationToggleForBleScan()) {
            _requiresLocationEnable.value = true
            _scanStatusMessage.value = "Turn on phone Location (GPS) so Android 8–11 can scan Bluetooth devices."
            return
        }
        _requiresLocationEnable.value = false

        val adapter = bluetoothManager.adapter
        if (adapter == null || !runCatching { adapter.isEnabled }.getOrDefault(false)) {
            _scanStatusMessage.value = "Turn on Bluetooth to scan for nearby devices."
            return
        }
        _isRadarActive.value = true
        _scanStatusMessage.value = null
        emitRadarSnapshot()

        radarPrunerJob = scope.launch {
            while (isActive && _isRadarActive.value) {
                delay(1_000L)
                pruneAndEmitRadarDevices()
            }
        }
        radarBurstJob = scope.launch {
            var burstCycle = 0
            while (isActive && _isRadarActive.value) {
                val burstDurationMs = 6_000L
                val started = if (deviceCache.isEmpty() || burstCycle % 2 == 0) {
                    // Prioritize software-filtered LOW_LATENCY burst first so OEM 128-bit hardware ScanFilter bugs never hide peers
                    startUnfilteredRadarBurst(durationMs = burstDurationMs)
                } else {
                    startScan(timeoutMs = burstDurationMs, preserveExistingCache = true)
                }
                burstCycle++
                if (!started) {
                    _isRadarActive.value = false
                    break
                }
                delay(burstDurationMs)
                synchronized(scanLock) {
                    stopSingleScanLocked()
                }
                if (!_isRadarActive.value) break
                delay(1_500L)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startUnfilteredRadarBurst(durationMs: Long = 6_000L): Boolean {
        if (!permissionManager.hasScanPermission()) return false
        val adapter = bluetoothManager.adapter ?: return false
        if (!runCatching { adapter.isEnabled }.getOrDefault(false)) return false
        val leScanner = runCatching { adapter.bluetoothLeScanner }.getOrNull() ?: return false
        val myToken = synchronized(scanLock) {
            stopSingleScanLocked()
            val tok = scanTokenGen.incrementAndGet()
            activeScanToken = tok
            scanner = leScanner
            _isScanning.value = true
            tok
        }
        return startScanInternal(
            leScanner = leScanner,
            myToken = myToken,
            useHardwareFilter = false,
            balancedMode = false,
            remainingMs = durationMs,
        )
    }

    fun stopRadarScanning() {
        _isRadarActive.value = false
        radarBurstJob?.cancel()
        radarBurstJob = null
        radarPrunerJob?.cancel()
        radarPrunerJob = null
        synchronized(scanLock) {
            stopSingleScanLocked()
        }
    }

    fun stopScan() {
        stopRadarScanning()
    }

    @SuppressLint("MissingPermission")
    private fun stopSingleScanLocked() {
        activeScanToken = scanTokenGen.incrementAndGet()
        unfilteredFallbackJob?.cancel()
        unfilteredFallbackJob = null
        timeoutJob?.cancel()
        timeoutJob = null
        val cb = activeCallback
        val leScanner = scanner
        activeCallback = null
        _isScanning.value = false
        if (cb != null && leScanner != null && permissionManager.hasScanPermission()) {
            runCatching { leScanner.stopScan(cb) }
        }
    }

    private fun pruneAndEmitRadarDevices() {
        val now = System.currentTimeMillis()
        var removed = false
        val iter = deviceCache.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (now - entry.value.lastSeenAt >= RadarMath.RADAR_UNSEEN_TIMEOUT_MS) {
                iter.remove()
                kalmanFilters.remove(entry.key)
                macToShortId.entries.removeIf { it.value == entry.key }
                removed = true
            }
        }
        if (removed || deviceCache.isNotEmpty()) {
            emitRadarSnapshot()
        }
    }

    private fun emitRadarSnapshot() {
        val now = System.currentTimeMillis()
        val list = deviceCache.values
            .filter { now - it.lastSeenAt < RadarMath.RADAR_UNSEEN_TIMEOUT_MS }
            .sortedByDescending { it.rssi }
        _radarDevices.value = list
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(result: ScanResult, scanToken: Long) {
        if (activeScanToken != scanToken) return
        val record = result.scanRecord ?: return
        val mfgBytes = record.getManufacturerSpecificData(BleAdvertiser.MANUFACTURER_ID_NT)
        val serviceUuids = record.serviceUuids?.mapNotNull { it?.uuid }.orEmpty()

        // Software filter: ignore non-NEAR TALK BLE devices during unfiltered fallback scans
        if (!matchesNearTalkPacket(serviceUuids, mfgBytes)) return

        val deviceAddress = runCatching { result.device.address }.getOrNull().orEmpty()
        if (deviceAddress.isBlank()) return

        val fallbackName = runCatching {
            if (permissionManager.hasConnectPermission()) result.device.name else null
        }.getOrNull()

        val parsed = parseDeviceIdentity(
            mfgBytes = mfgBytes,
            deviceAddress = deviceAddress,
            fallbackDeviceName = fallbackName,
        )
        val now = System.currentTimeMillis()

        scope.launch {
            try {
                if (activeScanToken != scanToken) return@launch

                // Upgrade/deduplicate MAC-derived fallback entry if real ScanResponse shortId arrives later
                val previousKeyForMac = macToShortId[deviceAddress]
                val resolvedName = if (!parsed.fromManufacturerPayload &&
                    previousKeyForMac != null &&
                    deviceCache[previousKeyForMac]?.displayName?.isNotBlank() == true
                ) {
                    deviceCache[previousKeyForMac]?.displayName ?: parsed.displayName
                } else {
                    parsed.displayName
                }

                // If primary packet already resolved to manufacturer shortId earlier and a packet arrives without mfgBytes,
                // keep the richer manufacturer shortId instead of downgrading!
                val effectiveShortId = if (!parsed.fromManufacturerPayload &&
                    previousKeyForMac != null &&
                    previousKeyForMac != parsed.shortId
                ) {
                    previousKeyForMac
                } else {
                    parsed.shortId
                }

                val existing = deviceCache[effectiveShortId]
                    ?: previousKeyForMac?.let { deviceCache[it] }

                val kf = kalmanFilters.computeIfAbsent(effectiveShortId) {
                    previousKeyForMac?.let { kalmanFilters.remove(it) }
                        ?: RssiKalmanFilter(result.rssi.toFloat())
                }
                val smoothedRssi = if (existing != null) {
                    kf.update(result.rssi.toFloat()).roundToInt()
                } else {
                    kf.currentEstimate.roundToInt()
                }
                val trusted = existing?.isTrusted ?: runCatching {
                    val trustedList = deviceRepository.trustedDevices.first()
                    trustedList.any { saved ->
                        BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(saved.id)) == effectiveShortId ||
                            saved.id == effectiveShortId
                    }
                }.getOrDefault(false)

                val updated = DiscoveredDevice(
                    shortId = effectiveShortId,
                    displayName = resolvedName,
                    rssi = smoothedRssi,
                    lastSeenAt = now,
                    bluetoothDevice = result.device,
                    isTrusted = trusted,
                )
                synchronized(scanLock) {
                    if (activeScanToken != scanToken) return@synchronized
                    if (previousKeyForMac != null && previousKeyForMac != effectiveShortId) {
                        deviceCache.remove(previousKeyForMac)
                    }
                    macToShortId[deviceAddress] = effectiveShortId
                    deviceCache[effectiveShortId] = updated
                    _scanStatusMessage.value = null
                    val sorted = deviceCache.values.sortedByDescending { it.rssi }
                    _discoveredDevices.value = sorted
                    if (_isRadarActive.value) {
                        _radarDevices.value = sorted.filter { now - it.lastSeenAt < RadarMath.RADAR_UNSEEN_TIMEOUT_MS }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Logger.w("BLE", "Error handling scan result", t)
            }
        }
    }

    fun clearDiscovered() {
        synchronized(scanLock) {
            deviceCache.clear()
            macToShortId.clear()
            kalmanFilters.clear()
            _discoveredDevices.value = emptyList()
            _radarDevices.value = emptyList()
        }
    }

    companion object {
        fun matchesNearTalkPacket(serviceUuids: List<UUID>, mfgBytes: ByteArray?): Boolean {
            if (mfgBytes != null && mfgBytes.size >= 9) return true
            return serviceUuids.any { it == Constants.NEAR_TALK_BLE_SERVICE_UUID }
        }

        fun parseDeviceIdentity(
            mfgBytes: ByteArray?,
            deviceAddress: String,
            fallbackDeviceName: String?,
        ): ParsedBleDeviceIdentity {
            return if (mfgBytes != null && mfgBytes.size >= 9) {
                val shortId = BleAdvertiser.formatShortId(mfgBytes.copyOfRange(1, 9))
                val nameBytes = mfgBytes.copyOfRange(9, mfgBytes.size)
                val displayName = String(nameBytes, Charsets.UTF_8).trim().ifBlank { "NEAR TALK User" }
                ParsedBleDeviceIdentity(
                    shortId = shortId,
                    displayName = displayName,
                    fromManufacturerPayload = true,
                )
            } else {
                val shortId = deviceAddress.replace(":", "").takeLast(12).ifBlank { "UNKNOWN" }
                val displayName = fallbackDeviceName?.takeIf { it.isNotBlank() } ?: "NEAR TALK Device"
                ParsedBleDeviceIdentity(
                    shortId = shortId,
                    displayName = displayName,
                    fromManufacturerPayload = false,
                )
            }
        }
    }
}
