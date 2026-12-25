package com.example.audio

import android.graphics.Bitmap

enum class VideoFilterMode {
    ORIGINAL,
    BEAUTY,
    GLOW,
    VIVID,
    BW,
    WARM,
    COOL,
}

/**
 * Pure Kotlin pixel-level video frame filter processor for live offline video calls.
 * Operates on ARGB_8888 int arrays (<= 360px frames, ~2-4ms per frame) with zero native/cloud deps.
 */
object VideoFilterProcessor {

    fun applyFilterToArgbPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        mode: VideoFilterMode,
    ) {
        if (mode == VideoFilterMode.ORIGINAL || width <= 0 || height <= 0 || pixels.size < width * height) {
            return
        }
        val total = width * height
        when (mode) {
            VideoFilterMode.ORIGINAL -> return
            VideoFilterMode.BEAUTY -> {
                // Soft skin-tone warmth + slight luminance lift + gentle 4-neighbor edge-preserving smooth
                val copy = pixels.copyOf()
                for (y in 0 until height) {
                    val rowOffset = y * width
                    val upOffset = maxOf(0, y - 1) * width
                    val downOffset = minOf(height - 1, y + 1) * width
                    for (x in 0 until width) {
                        val idx = rowOffset + x
                        val left = maxOf(0, x - 1)
                        val right = minOf(width - 1, x + 1)
                        val c = copy[idx]
                        val a = c ushr 24 and 0xFF
                        var r = (c ushr 16 and 0xFF)
                        var g = (c ushr 8 and 0xFF)
                        var b = (c and 0xFF)

                        val cu = copy[upOffset + x]
                        val cd = copy[downOffset + x]
                        val cl = copy[rowOffset + left]
                        val cr = copy[rowOffset + right]

                        val avgR = ((cu ushr 16 and 0xFF) + (cd ushr 16 and 0xFF) + (cl ushr 16 and 0xFF) + (cr ushr 16 and 0xFF)) ushr 2
                        val avgG = ((cu ushr 8 and 0xFF) + (cd ushr 8 and 0xFF) + (cl ushr 8 and 0xFF) + (cr ushr 8 and 0xFF)) ushr 2
                        val avgB = ((cu and 0xFF) + (cd and 0xFF) + (cl and 0xFF) + (cr and 0xFF)) ushr 2

                        // Blend 35% only if neighbor luminance is close (keeps eyes/hair sharp while smoothing skin)
                        val lumDiff = kotlin.math.abs((r + g + b) - (avgR + avgG + avgB))
                        if (lumDiff < 72) {
                            r = (r * 65 + avgR * 35) / 100
                            g = (g * 65 + avgG * 35) / 100
                            b = (b * 65 + avgB * 35) / 100
                        }

                        val outR = (r * 1.06f + 8f).toInt().coerceIn(0, 255)
                        val outG = (g * 1.03f + 6f).toInt().coerceIn(0, 255)
                        val outB = (b * 1.01f + 4f).toInt().coerceIn(0, 255)
                        pixels[idx] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
                    }
                }
            }
            VideoFilterMode.GLOW -> {
                for (i in 0 until total) {
                    val c = pixels[i]
                    val a = c ushr 24 and 0xFF
                    val r = c ushr 16 and 0xFF
                    val g = c ushr 8 and 0xFF
                    val b = c and 0xFF
                    val outR = (r * 1.12f + 12f).toInt().coerceIn(0, 255)
                    val outG = (g * 1.10f + 10f).toInt().coerceIn(0, 255)
                    val outB = (b * 1.04f + 6f).toInt().coerceIn(0, 255)
                    pixels[i] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
            VideoFilterMode.VIVID -> {
                val sat = 1.38f
                val contrast = 1.08f
                for (i in 0 until total) {
                    val c = pixels[i]
                    val a = c ushr 24 and 0xFF
                    val r = c ushr 16 and 0xFF
                    val g = c ushr 8 and 0xFF
                    val b = c and 0xFF
                    val gray = 0.299f * r + 0.587f * g + 0.114f * b
                    val sr = gray + (r - gray) * sat
                    val sg = gray + (g - gray) * sat
                    val sb = gray + (b - gray) * sat
                    val outR = ((sr - 128f) * contrast + 128f).toInt().coerceIn(0, 255)
                    val outG = ((sg - 128f) * contrast + 128f).toInt().coerceIn(0, 255)
                    val outB = ((sb - 128f) * contrast + 128f).toInt().coerceIn(0, 255)
                    pixels[i] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
            VideoFilterMode.BW -> {
                for (i in 0 until total) {
                    val c = pixels[i]
                    val a = c ushr 24 and 0xFF
                    val r = c ushr 16 and 0xFF
                    val g = c ushr 8 and 0xFF
                    val b = c and 0xFF
                    val y = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
                    pixels[i] = (a shl 24) or (y shl 16) or (y shl 8) or y
                }
            }
            VideoFilterMode.WARM -> {
                for (i in 0 until total) {
                    val c = pixels[i]
                    val a = c ushr 24 and 0xFF
                    val r = ((c ushr 16 and 0xFF) + 18).coerceIn(0, 255)
                    val g = ((c ushr 8 and 0xFF) + 5).coerceIn(0, 255)
                    val b = ((c and 0xFF) - 14).coerceIn(0, 255)
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            VideoFilterMode.COOL -> {
                for (i in 0 until total) {
                    val c = pixels[i]
                    val a = c ushr 24 and 0xFF
                    val r = ((c ushr 16 and 0xFF) - 12).coerceIn(0, 255)
                    val g = ((c ushr 8 and 0xFF) + 4).coerceIn(0, 255)
                    val b = ((c and 0xFF) + 18).coerceIn(0, 255)
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
    }

    fun applyFilterToBitmap(source: Bitmap, mode: VideoFilterMode): Bitmap {
        if (mode == VideoFilterMode.ORIGINAL) return source
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        val copy = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val pixels = IntArray(w * h)
        copy.getPixels(pixels, 0, w, 0, 0, w, h)
        applyFilterToArgbPixels(pixels, w, h, mode)
        copy.setPixels(pixels, 0, w, 0, 0, w, h)
        return copy
    }
}
