package com.example

import com.example.audio.VideoFilterMode
import com.example.audio.VideoFilterProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFilterAndPipTest {

    @Test
    fun originalFilter_leavesPixelsUnchanged() {
        val pixels = intArrayOf(
            0xFF336699.toInt(),
            0xFFCC4422.toInt(),
            0xFF102030.toInt(),
            0xFFFAFAFA.toInt(),
        )
        val expected = pixels.copyOf()
        VideoFilterProcessor.applyFilterToArgbPixels(pixels, 2, 2, VideoFilterMode.ORIGINAL)
        assertArrayEquals(expected, pixels)
    }

    @Test
    fun bwFilter_equalizesRgbChannelsUsingRec601Luminance() {
        val pixels = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFF804020.toInt())
        VideoFilterProcessor.applyFilterToArgbPixels(pixels, 2, 2, VideoFilterMode.BW)
        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            assertEquals(r, g)
            assertEquals(g, b)
        }
        // Pure red (255,0,0) -> luma ~ 76
        val redLuma = pixels[0] and 0xFF
        assertTrue("Expected luma around 76, got $redLuma", redLuma in 74..78)
    }

    @Test
    fun beautyGlowWarmCoolVivid_transformWithinValidRgbRange() {
        val base = IntArray(16) { idx ->
            val v = 80 + idx * 5
            (0xFF shl 24) or (v shl 16) or ((v - 15) shl 8) or (v - 25)
        }
        for (mode in VideoFilterMode.entries) {
            if (mode == VideoFilterMode.ORIGINAL) continue
            val buf = base.copyOf()
            VideoFilterProcessor.applyFilterToArgbPixels(buf, 4, 4, mode)
            var changed = false
            for (i in buf.indices) {
                assertEquals(0xFF, (buf[i] ushr 24) and 0xFF)
                if (buf[i] != base[i]) changed = true
            }
            assertTrue("Filter $mode did not modify image buffer", changed)
        }

        // Warm boosts red relative to blue; Cool boosts blue relative to red
        val warm = intArrayOf(0xFF808080.toInt())
        VideoFilterProcessor.applyFilterToArgbPixels(warm, 1, 1, VideoFilterMode.WARM)
        assertTrue(((warm[0] ushr 16) and 0xFF) > (warm[0] and 0xFF))

        val cool = intArrayOf(0xFF808080.toInt())
        VideoFilterProcessor.applyFilterToArgbPixels(cool, 1, 1, VideoFilterMode.COOL)
        assertTrue((cool[0] and 0xFF) > ((cool[0] ushr 16) and 0xFF))
    }
}
