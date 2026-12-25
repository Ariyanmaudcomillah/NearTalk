package com.example.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File

object ImageCompressionUtils {
    private const val MAX_CHAT_IMAGE_DIMENSION = 2560

    fun savePickedImageForChat(
        context: Context,
        uri: Uri,
        messageId: String,
        preserveHdOriginal: Boolean = true,
    ): String? {
        return try {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)?.lowercase().orEmpty()
            var reportedSize = -1L
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        reportedSize = cursor.getLong(idx)
                    }
                }
            }

            val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
            val ext = when {
                mimeType.contains("png") -> "png"
                mimeType.contains("webp") -> "webp"
                else -> "jpg"
            }
            val outFile = File(mediaDir, "$messageId.$ext")

            // Stream-copy original HD photo (>2 MB supported!) whenever size <= 100 MB and browser/Coil-friendly format
            val isDirectFormat = mimeType.contains("jpeg") || mimeType.contains("jpg") ||
                mimeType.contains("png") || mimeType.contains("webp")
            if (preserveHdOriginal && isDirectFormat && (reportedSize in 1L..Constants.MAX_CHAT_IMAGE_BYTES.toLong())) {
                var copied = 0L
                resolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { out ->
                        copied = input.copyTo(out, bufferSize = 262_144)
                    }
                }
                if (copied in 1L..Constants.MAX_CHAT_IMAGE_BYTES.toLong()) {
                    return outFile.absolutePath
                }
                outFile.delete()
            }

            // Fallback: high-resolution decode (up to 2560px) & high-quality JPEG compression within 100 MB
            val bitmap = decodeBitmap(context, uri) ?: return null
            val scaled = scaleDownIfNeeded(bitmap, MAX_CHAT_IMAGE_DIMENSION)
            val compressed = compressWithinBudget(scaled, Constants.MAX_CHAT_IMAGE_BYTES)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()

            val jpgFile = File(mediaDir, "$messageId.jpg")
            jpgFile.writeBytes(compressed)
            jpgFile.absolutePath
        } catch (e: Exception) {
            Logger.w("ImageMedia", "Failed preparing picked chat photo", e)
            null
        }
    }

    fun prepareReceivedImageTargetFile(context: Context, messageId: String, fileName: String? = null): File {
        val mediaDir = File(context.filesDir, "chat_media").apply { mkdirs() }
        val ext = fileName?.substringAfterLast('.', "")?.lowercase()
            ?.takeIf { it in setOf("jpg", "jpeg", "png", "webp") }
            ?: "jpg"
        return File(mediaDir, "$messageId.$ext")
    }

    fun saveReceivedImageBytes(context: Context, messageId: String, bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > Constants.MAX_CHAT_IMAGE_BYTES * 2) return null
        return try {
            val outFile = prepareReceivedImageTargetFile(context, messageId)
            outFile.writeBytes(bytes)
            outFile.absolutePath
        } catch (e: Exception) {
            Logger.w("ImageMedia", "Failed saving received chat photo", e)
            null
        }
    }

    fun saveImageToGallery(context: Context, sourcePath: String, messageId: String): Boolean {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false
        }
        return try {
            val resolver = context.contentResolver
            val lower = sourceFile.name.lowercase()
            val (ext, mime) = when {
                lower.endsWith(".png") -> "png" to "image/png"
                lower.endsWith(".webp") -> "webp" to "image/webp"
                else -> "jpg" to "image/jpeg"
            }
            val fileName = "NEARTALK_${messageId.take(8)}_${System.currentTimeMillis() / 1000}.$ext"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NEAR TALK")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values) ?: return false
            resolver.openOutputStream(itemUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 262_144)
                }
            } ?: run {
                resolver.delete(itemUri, null, null)
                return false
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            true
        } catch (e: Exception) {
            Logger.w("ImageMedia", "Failed saving image to gallery", e)
            false
        }
    }

    fun copyLocalImageToUri(context: Context, sourcePath: String, destUri: Uri): Boolean {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists()) return false
        return try {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out, bufferSize = 262_144) }
            } != null
        } catch (e: Exception) {
            Logger.w("ImageMedia", "Failed exporting photo to URI", e)
            false
        }
    }

    private fun decodeBitmap(context: Context, uri: Uri): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val maxDim = maxOf(info.size.width, info.size.height)
                if (maxDim > MAX_CHAT_IMAGE_DIMENSION) {
                    val ratio = MAX_CHAT_IMAGE_DIMENSION.toFloat() / maxDim.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * ratio).toInt().coerceAtLeast(1),
                        (info.size.height * ratio).toInt().coerceAtLeast(1),
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val currentMax = maxOf(bitmap.width, bitmap.height)
        if (currentMax <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / currentMax.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun compressWithinBudget(bitmap: Bitmap, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var quality = 92
        while (quality >= 48) {
            out.reset()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= maxBytes) break
            quality -= 10
        }
        return out.toByteArray()
    }

    fun encodeStatusThumbnail(context: Context, uri: Uri, maxBytes: Int = 350_000): ByteArray? {
        return try {
            val bitmap = decodeBitmap(context, uri) ?: return null
            val scaled = scaleDownIfNeeded(bitmap, 1080)
            val bytes = compressWithinBudget(scaled, maxBytes)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            bytes.takeIf { it.isNotEmpty() && it.size <= 450_000 }
        } catch (e: Exception) {
            Logger.w("ImageMedia", "Failed encoding status thumbnail", e)
            null
        }
    }
}
