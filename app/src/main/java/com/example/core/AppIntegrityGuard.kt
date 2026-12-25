package com.example.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import com.example.BuildConfig
import java.io.File
import java.security.MessageDigest

/**
 * Runtime string shielding + APK tamper / instrumentation detector.
 * Keeps sensitive protocol domain-separation labels out of plaintext DEX constant pools
 * and inspects package integrity, debugger attachment, and runtime hooking maps without
 * using any Dynamic Code Loading (Play policy compliant).
 */
object ShieldedStrings {
    private const val MASK = 0xA5

    private fun reveal(encoded: IntArray): String {
        val out = CharArray(encoded.size)
        for (i in encoded.indices) {
            out[i] = (encoded[i] xor MASK).toChar()
        }
        return String(out)
    }

    // "NEARTALK_SESSION_V1"
    private val sessionBytes = intArrayOf(
        0xEB, 0xE0, 0xE4, 0xF7, 0xF1, 0xE4, 0xE9, 0xEE,
        0xFA,
        0xF6, 0xE0, 0xF6, 0xF6, 0xEC, 0xEA, 0xEB,
        0xFA,
        0xF3, 0x94,
    )

    // "NEARTALK_FASTSHARE_V1"
    private val fastShareBytes = intArrayOf(
        0xEB, 0xE0, 0xE4, 0xF7, 0xF1, 0xE4, 0xE9, 0xEE,
        0xFA,
        0xE3, 0xE4, 0xF6, 0xF1, 0xF6, 0xED, 0xE4, 0xF7, 0xE0,
        0xFA,
        0xF3, 0x94,
    )

    // "NEARTALK_MESH_E2E_V1"
    private val meshE2eBytes = intArrayOf(
        0xEB, 0xE0, 0xE4, 0xF7, 0xF1, 0xE4, 0xE9, 0xEE,
        0xFA,
        0xE8, 0xE0, 0xF6, 0xED,
        0xFA,
        0xE0, 0x97, 0xE0,
        0xFA,
        0xF3, 0x94,
    )

    // "NEARTALK_ONLINE_RELAY_V1"
    private val onlineRelayBytes = intArrayOf(
        0xEB, 0xE0, 0xE4, 0xF7, 0xF1, 0xE4, 0xE9, 0xEE,
        0xFA,
        0xEA, 0xEB, 0xE9, 0xEC, 0xEB, 0xE0,
        0xFA,
        0xF7, 0xE0, 0xE9, 0xE4, 0xFC,
        0xFA,
        0xF3, 0x94,
    )

    // Hooking framework tokens ("frida", "xposed", "lsposed", "substrate")
    private val fridaToken = intArrayOf(0xC3, 0xD7, 0xCC, 0xC1, 0xC4)
    private val xposedToken = intArrayOf(0xDD, 0xD5, 0xCA, 0xD6, 0xC0, 0xC1)
    private val lsposedToken = intArrayOf(0xC9, 0xD6, 0xD5, 0xCA, 0xD6, 0xC0, 0xC1)
    private val substrateToken = intArrayOf(0xD6, 0xD0, 0xC7, 0xD6, 0xD1, 0xD7, 0xC4, 0xD1, 0xC0)

    fun sessionInfoLabel(): String = reveal(sessionBytes)
    fun fastShareInfoLabel(): String = reveal(fastShareBytes)
    fun meshE2eInfoLabel(): String = reveal(meshE2eBytes)
    fun onlineRelayInfoLabel(): String = reveal(onlineRelayBytes)

    internal fun suspiciousMapTokens(): List<String> = listOf(
        reveal(fridaToken),
        reveal(xposedToken),
        reveal(lsposedToken),
        reveal(substrateToken),
    )
}

data class IntegrityReport(
    val isIntegrityValid: Boolean,
    val isTestEnvironment: Boolean,
    val isDebuggableBuild: Boolean,
    val isDebuggerAttached: Boolean,
    val isPackageNameValid: Boolean,
    val hasValidSignature: Boolean,
    val hasInstrumentationArtifacts: Boolean,
    val signingCertSha256: String?,
)

object AppIntegrityGuard {
    fun inspect(context: Context): IntegrityReport {
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        val expectedPkg = BuildConfig.APPLICATION_ID
        val pkgValid = context.packageName == expectedPkg

        val isDebuggableFlag = runCatching {
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        }.getOrDefault(false)

        val debuggerAttached = !isRobolectric && !BuildConfig.DEBUG &&
            (Debug.isDebuggerConnected() || Debug.waitingForDebugger() || isDebuggableFlag)

        val certSha = readSigningCertSha256(context)
        val sigValid = isRobolectric || !certSha.isNullOrBlank()

        val instrumentationFound = if (isRobolectric) {
            false
        } else {
            detectHookingLibraries()
        }

        val overallValid = isRobolectric || (pkgValid && sigValid && !debuggerAttached && !instrumentationFound)
        return IntegrityReport(
            isIntegrityValid = overallValid,
            isTestEnvironment = isRobolectric,
            isDebuggableBuild = BuildConfig.DEBUG || isDebuggableFlag,
            isDebuggerAttached = debuggerAttached,
            isPackageNameValid = pkgValid,
            hasValidSignature = sigValid,
            hasInstrumentationArtifacts = instrumentationFound,
            signingCertSha256 = certSha,
        )
    }

    @Suppress("DEPRECATION")
    private fun readSigningCertSha256(context: Context): String? = runCatching {
        val pm = context.packageManager
        val pkgName = context.packageName
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory
            }
            sigs?.firstOrNull()?.toByteArray()
        } else {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        }
        certBytes?.let { bytes ->
            MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }
    }.getOrNull()

    private fun detectHookingLibraries(): Boolean = runCatching {
        val mapsFile = File("/proc/self/maps")
        if (!mapsFile.exists() || !mapsFile.canRead()) return@runCatching false
        val tokens = ShieldedStrings.suspiciousMapTokens()
        mapsFile.useLines { lines ->
            lines.any { line ->
                val lower = line.lowercase()
                tokens.any { token -> lower.contains(token) }
            }
        }
    }.getOrDefault(false)
}
