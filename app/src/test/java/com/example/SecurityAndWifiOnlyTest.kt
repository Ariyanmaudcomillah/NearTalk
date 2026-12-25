package com.example

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppIntegrityGuard
import com.example.core.PermissionManager
import com.example.core.ShieldedStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityAndWifiOnlyTest {

    @Test
    fun `shielded strings decode exact protocol domain labels without corruption`() {
        assertEquals("NEARTALK_SESSION_V1", ShieldedStrings.sessionInfoLabel())
        assertEquals("NEARTALK_FASTSHARE_V1", ShieldedStrings.fastShareInfoLabel())
        assertEquals("NEARTALK_MESH_E2E_V1", ShieldedStrings.meshE2eInfoLabel())
        assertEquals("NEARTALK_ONLINE_RELAY_V1", ShieldedStrings.onlineRelayInfoLabel())
    }

    @Test
    fun `app integrity guard passes cleanly in valid test environment`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = AppIntegrityGuard.inspect(context)
        assertTrue(report.isIntegrityValid)
        assertTrue(report.isTestEnvironment)
        assertTrue(report.isPackageNameValid)
        assertFalse(report.isDebuggerAttached)
        assertFalse(report.hasInstrumentationArtifacts)
    }

    @Test
    fun `permission manager exposes zero bluetooth permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val permissionManager = PermissionManager(context)

        assertTrue(permissionManager.requiredBluetoothPermissions().isEmpty())
        assertTrue(permissionManager.missingBluetoothPermissions().isEmpty())
        assertTrue(permissionManager.hasBluetoothPermissions())
        assertFalse(permissionManager.needsLocationToggleForBleScan())

        assertTrue(
            permissionManager.allRequiredRuntimePermissions().none {
                it.contains("BLUETOOTH", ignoreCase = true)
            },
        )
        assertTrue(
            permissionManager.getPermissionBreakdown().none {
                it.permission.contains("BLUETOOTH", ignoreCase = true) ||
                    it.title.contains("Bluetooth", ignoreCase = true)
            },
        )
    }

    @Test
    @Suppress("DEPRECATION")
    fun `merged manifest declares zero bluetooth permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_PERMISSIONS,
            )
        }
        val requested = packageInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(
            "Expected zero Bluetooth permissions in manifest, found: ${requested.filter { it.contains("BLUETOOTH", ignoreCase = true) }}",
            requested.none { it.contains("BLUETOOTH", ignoreCase = true) },
        )
    }
}
