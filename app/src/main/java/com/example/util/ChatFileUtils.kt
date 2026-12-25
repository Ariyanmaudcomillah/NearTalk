package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class ShareFileCategory {
    IMAGE,
    VIDEO,
    AUDIO,
    PDF,
    DOCUMENT,
    APK,
    ARCHIVE,
    OTHER,
}

data class PickedFileMeta(
    val uri: Uri,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: ShareFileCategory,
)

data class FastSharePartMeta(
    val totalBytes: Long,
    val sha256Hex: String,
    val chunkBytes: Int,
)

data class CopiedAttachment(
    val localPath: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
)

object ChatFileUtils {

    fun classifyCategory(fileName: String, mimeType: String?): ShareFileCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        return when {
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp") ->
                ShareFileCategory.IMAGE
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v") ->
                ShareFileCategory.VIDEO
            mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus") ->
                ShareFileCategory.AUDIO
            mime == "application/pdf" || ext == "pdf" ->
                ShareFileCategory.PDF
            mime == "application/vnd.android.package-archive" || ext == "apk" ->
                ShareFileCategory.APK
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") ||
                mime in setOf("application/zip", "application/x-rar-compressed", "application/vnd.rar", "application/x-7z-compressed") ->
                ShareFileCategory.ARCHIVE
            ext in setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "odt", "md", "json") ||
                mime.startsWith("text/") || mime.contains("word") || mime.contains("excel") || mime.contains("presentation") || mime.contains("document") ->
                ShareFileCategory.DOCUMENT
            else -> ShareFileCategory.OTHER
        }
    }

    fun inspectUriMeta(context: Context, uri: Uri): PickedFileMeta? {
        return try {
            val resolver = context.contentResolver
            var displayName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "file"
            var reportedSize = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            displayName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotBlank() } ?: displayName
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
            val mimeType = resolver.getType(uri)
                ?: guessMimeFromName(displayName)
                ?: "application/octet-stream"
            val category = classifyCategory(displayName, mimeType)
            PickedFileMeta(
                uri = uri,
                fileName = displayName,
                mimeType = mimeType,
                sizeBytes = reportedSize.coerceAtLeast(0L),
                category = category,
            )
        } catch (e: Exception) {
            Logger.w("ChatFile", "Unable to inspect picked URI", e)
            null
        }
    }

    fun computeSha256Hex(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1_048_576)
            java.io.BufferedInputStream(file.inputStream(), 1_048_576).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            Logger.w("ChatFile", "Failed computing SHA-256", e)
            ""
        }
    }

    fun resolveUniqueTargetFile(dir: File, desiredName: String): File {
        dir.mkdirs()
        val sanitized = desiredName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "file.bin" }
        val dotIdx = sanitized.lastIndexOf('.')
        val stem = if (dotIdx > 0) sanitized.substring(0, dotIdx).take(72) else sanitized.take(72)
        val ext = if (dotIdx > 0 && dotIdx < sanitized.length - 1) sanitized.substring(dotIdx) else ""
        var candidate = File(dir, "$stem$ext")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun prepareFastSharePartFile(context: Context, transferId: String): File {
        val dir = File(context.filesDir, "fastshare_parts").apply { mkdirs() }
        val safeId = transferId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(dir, "$safeId.part")
    }

    fun writeFastSharePartMeta(
        context: Context,
        transferId: String,
        totalBytes: Long,
        sha256Hex: String,
        chunkBytes: Int,
    ) {
        val dir = File(context.filesDir, "fastshare_parts").apply { mkdirs() }
        val safeId = transferId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        runCatching {
            File(dir, "$safeId.meta").writeText("$totalBytes|$sha256Hex|$chunkBytes")
        }
    }

    fun readFastSharePartMeta(context: Context, transferId: String): FastSharePartMeta? {
        val dir = File(context.filesDir, "fastshare_parts")
        val safeId = transferId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val metaFile = File(dir, "$safeId.meta")
        if (!metaFile.exists()) return null
        return runCatching {
            val parts = metaFile.readText().trim().split('|')
            if (parts.size < 3) return null
            FastSharePartMeta(
                totalBytes = parts[0].toLong(),
                sha256Hex = parts[1],
                chunkBytes = parts[2].toInt(),
            )
        }.getOrNull()
    }

    fun deleteFastSharePartAndMeta(context: Context, transferId: String) {
        val dir = File(context.filesDir, "fastshare_parts")
        val safeId = transferId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        runCatching { File(dir, "$safeId.part").delete() }
        runCatching { File(dir, "$safeId.meta").delete() }
    }

    fun prepareUniqueShareTargetFile(context: Context, fileName: String): File {
        val dir = File(context.filesDir, "shared_transfers").apply { mkdirs() }
        return resolveUniqueTargetFile(dir, fileName)
    }

    fun copyVideoForChat(context: Context, uri: Uri, messageId: String): CopiedAttachment? =
        copyDocumentForChat(context, uri, messageId, maxBytes = Constants.MAX_CHAT_VIDEO_BYTES_LONG)

    fun copyDocumentForChat(
        context: Context,
        uri: Uri,
        messageId: String,
        maxBytes: Long = Constants.MAX_CHAT_FILE_BYTES_LONG,
    ): CopiedAttachment? {
        return try {
            val resolver = context.contentResolver
            var displayName = "attachment"
            var reportedSize = -1L

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            displayName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotBlank() } ?: displayName
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }

            if (reportedSize > maxBytes) {
                Logger.w("ChatFile", "Selected file exceeds $maxBytes bytes limit")
                return null
            }

            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
            val mimeType = resolver.getType(uri)
                ?: guessMimeFromName(safeName)
                ?: "application/octet-stream"

            val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
            val outFile = File(mediaDir, "${messageId}_$safeName")

            var totalBytes = 0L
            resolver.openInputStream(uri)?.use { rawIn ->
                java.io.BufferedInputStream(rawIn, 1_048_576).use { input ->
                    java.io.BufferedOutputStream(outFile.outputStream(), 1_048_576).use { output ->
                        val buffer = ByteArray(1_048_576)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > maxBytes) {
                                outFile.delete()
                                return null
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            } ?: return null

            if (totalBytes <= 0L) {
                outFile.delete()
                return null
            }

            CopiedAttachment(
                localPath = outFile.absolutePath,
                fileName = displayName,
                mimeType = mimeType,
                sizeBytes = totalBytes,
            )
        } catch (e: Exception) {
            Logger.w("ChatFile", "Error copying picked file", e)
            null
        }
    }

    fun prepareMediaTargetFile(context: Context, messageId: String, fileName: String): File {
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "file.bin" }
        val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
        return resolveUniqueTargetFile(mediaDir, "${messageId}_$safeName")
    }

    fun prepareTempPartFile(context: Context, messageId: String): File {
        val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
        return File(mediaDir, "$messageId.part").apply {
            if (exists()) delete()
        }
    }

    fun writeChunkAtOffset(partFile: File, offset: Long, data: ByteArray) {
        java.io.RandomAccessFile(partFile, "rw").use { raf ->
            raf.seek(offset)
            raf.write(data)
        }
    }

    fun finalizePartFile(partFile: File, targetFile: File): String? {
        return try {
            if (!partFile.exists() || partFile.length() <= 0L) return null
            val resolvedTarget = if (targetFile.exists()) {
                resolveUniqueTargetFile(targetFile.parentFile ?: partFile.parentFile!!, targetFile.name)
            } else {
                targetFile
            }
            resolvedTarget.parentFile?.mkdirs()
            if (!partFile.renameTo(resolvedTarget)) {
                java.io.BufferedInputStream(partFile.inputStream(), 1_048_576).use { input ->
                    java.io.BufferedOutputStream(resolvedTarget.outputStream(), 1_048_576).use { output ->
                        input.copyTo(output, bufferSize = 1_048_576)
                    }
                }
                partFile.delete()
            }
            resolvedTarget.absolutePath
        } catch (e: Exception) {
            Logger.w("ChatFile", "Failed finalizing streamed part file", e)
            null
        }
    }

    fun saveReceivedFileBytes(
        context: Context,
        messageId: String,
        fileName: String,
        bytes: ByteArray,
        maxBytes: Int = Constants.MAX_CHAT_FILE_BYTES,
    ): String? {
        if (bytes.isEmpty() || bytes.size > maxBytes) return null
        return try {
            val outFile = prepareMediaTargetFile(context, messageId, fileName)
            outFile.writeBytes(bytes)
            outFile.absolutePath
        } catch (e: Exception) {
            Logger.w("ChatFile", "Failed saving received file", e)
            null
        }
    }

    fun openFileWithSystemViewer(context: Context, filePath: String, mimeType: String?): Boolean {
        return try {
            val file = File(filePath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
                ?: guessMimeFromName(file.name)
                ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open attachment"))
            true
        } catch (e: Exception) {
            Logger.w("ChatFile", "Could not open attachment", e)
            false
        }
    }

    fun saveFileToDownloads(
        context: Context,
        sourcePath: String,
        fileName: String,
        mimeType: String?,
    ): Boolean {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return false
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
        return try {
            val resolver = context.contentResolver
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
                ?: guessMimeFromName(fileName)
                ?: "application/octet-stream"
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(
                    android.provider.MediaStore.Downloads.RELATIVE_PATH,
                    "${android.os.Environment.DIRECTORY_DOWNLOADS}/NEAR TALK",
                )
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = android.provider.MediaStore.Downloads.getContentUri(
                android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY,
            )
            val itemUri = resolver.insert(collection, values) ?: return false
            resolver.openOutputStream(itemUri)?.use { rawOut ->
                java.io.BufferedOutputStream(rawOut, 1_048_576).use { out ->
                    java.io.BufferedInputStream(sourceFile.inputStream(), 1_048_576).use { input ->
                        input.copyTo(out, bufferSize = 1_048_576)
                    }
                }
            } ?: run {
                resolver.delete(itemUri, null, null)
                return false
            }
            values.clear()
            values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            true
        } catch (e: Exception) {
            Logger.w("ChatFile", "Failed saving file to Downloads", e)
            false
        }
    }

    fun copyLocalFileToUri(context: Context, sourcePath: String, destUri: Uri): Boolean {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists()) return false
        return try {
            context.contentResolver.openOutputStream(destUri)?.use { rawOut ->
                java.io.BufferedOutputStream(rawOut, 1_048_576).use { out ->
                    java.io.BufferedInputStream(sourceFile.inputStream(), 1_048_576).use { input ->
                        input.copyTo(out, bufferSize = 1_048_576)
                    }
                }
            } != null
        } catch (e: Exception) {
            Logger.w("ChatFile", "Failed exporting file to URI", e)
            false
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val kb = bytesPerSec / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB/s", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.1f MB/s", mb)
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "--"
        if (seconds < 60L) return "${seconds}s"
        val mins = seconds / 60L
        val remSec = seconds % 60L
        if (mins < 60L) return "${mins}m ${remSec}s"
        val hrs = mins / 60L
        val remMin = mins % 60L
        return "${hrs}h ${remMin}m"
    }

    private fun guessMimeFromName(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isBlank()) return null
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    }
}
