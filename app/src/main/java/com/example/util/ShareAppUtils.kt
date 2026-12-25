package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.BuildConfig
import java.io.File

object ShareAppUtils {
    fun prepareApkFile(context: Context): File? = runCatching {
        val src = File(context.applicationInfo.sourceDir)
        if (!src.exists() || src.length() <= 0L) return null
        val dir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
        val apkName = "NEAR_TALK_v${BuildConfig.VERSION_NAME}.apk"
        val dest = File(dir, apkName)
        if (!dest.exists() || dest.length() != src.length()) {
            src.inputStream().use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 65_536)
                }
            }
        }
        dest
    }.onFailure { Logger.w("ShareApp", "Failed preparing APK for offline sharing", it) }.getOrNull()

    fun shareApkViaSystem(context: Context): Boolean = runCatching {
        val apkFile = prepareApkFile(context) ?: return false
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "NEAR TALK v${BuildConfig.VERSION_NAME}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, "Share NEAR TALK App").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        true
    }.onFailure { Logger.w("ShareApp", "Failed launching share chooser", it) }.getOrDefault(false)
}
