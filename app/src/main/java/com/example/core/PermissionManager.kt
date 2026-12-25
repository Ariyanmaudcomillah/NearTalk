package com.example.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

data class PermissionRequirement(
    val permission: String,
    val title: String,
    val rationale: String,
    val isGranted: Boolean,
)

class PermissionManager(private val context: Context) {

    // Bluetooth is completely removed; keep API signatures returning empty/true so legacy callers never block on BT.
    fun requiredBluetoothPermissions(): List<String> = emptyList()

    fun requiredAudioPermissions(): List<String> = listOf(Manifest.permission.RECORD_AUDIO)

    fun requiredCameraPermissions(): List<String> = listOf(Manifest.permission.CAMERA)

    fun requiredNotificationPermissions(): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyList()
        }
    }

    fun allRequiredRuntimePermissions(): List<String> {
        return (requiredHotspotPermissions() +
            requiredAudioPermissions() +
            requiredCameraPermissions() +
            requiredNotificationPermissions()).distinct()
    }

    fun missingBluetoothPermissions(): List<String> = emptyList()

    fun hasBluetoothPermissions(): Boolean = true

    fun hasScanPermission(): Boolean = hasHotspotPermissions()

    fun hasAdvertisePermission(): Boolean = hasHotspotPermissions()

    fun hasConnectPermission(): Boolean = true

    fun requiredLocationPermissions(): List<String> = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    fun hasLocationPermission(): Boolean =
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION) ||
            isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)

    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
        return runCatching { LocationManagerCompat.isLocationEnabled(lm) }.getOrDefault(true)
    }

    fun needsLocationToggleForBleScan(): Boolean = false

    fun needsLocationToggleForWifiDirectScan(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !isLocationEnabled()

    fun hasRecordAudioPermission(): Boolean = isGranted(Manifest.permission.RECORD_AUDIO)

    fun hasCameraPermission(): Boolean = isGranted(Manifest.permission.CAMERA)

    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }

    fun requiredHotspotPermissions(): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasHotspotPermissions(): Boolean =
        requiredHotspotPermissions().all { isGranted(it) }

    fun getPermissionBreakdown(): List<PermissionRequirement> {
        val items = mutableListOf<PermissionRequirement>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            items += PermissionRequirement(
                permission = Manifest.permission.NEARBY_WIFI_DEVICES,
                title = "Hotspot & Wi-Fi Direct",
                rationale = "Lets NEAR TALK start App Hotspot and discover nearby phones over Wi-Fi Direct without GPS.",
                isGranted = isGranted(Manifest.permission.NEARBY_WIFI_DEVICES),
            )
        } else {
            items += PermissionRequirement(
                permission = Manifest.permission.ACCESS_FINE_LOCATION,
                title = "Wi-Fi Direct & Hotspot (Android 8–12)",
                rationale = "Required by Android 12 and older to scan Wi-Fi Direct peers and create local Hotspot rooms.",
                isGranted = isGranted(Manifest.permission.ACCESS_FINE_LOCATION),
            )
        }

        items += PermissionRequirement(
            permission = Manifest.permission.RECORD_AUDIO,
            title = "Microphone Access",
            rationale = "Captures your voice for real-time Wi-Fi & Hotspot audio calls, voice messages, and walkie-talkie.",
            isGranted = isGranted(Manifest.permission.RECORD_AUDIO),
        )

        items += PermissionRequirement(
            permission = Manifest.permission.CAMERA,
            title = "Camera Access",
            rationale = "Used for direct offline Wi-Fi video calls and QR code pairing.",
            isGranted = isGranted(Manifest.permission.CAMERA),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            items += PermissionRequirement(
                permission = Manifest.permission.POST_NOTIFICATIONS,
                title = "Message & Call Alerts",
                rationale = "Shows heads-up notifications for incoming messages, calls, and fast file transfers.",
                isGranted = isGranted(Manifest.permission.POST_NOTIFICATIONS),
            )
        }
        return items
    }

    fun missingPermissions(): List<String> =
        allRequiredRuntimePermissions().filterNot { isGranted(it) }

    fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
