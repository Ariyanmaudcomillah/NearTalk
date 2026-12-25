package com.example

import com.example.radar.RadarDistanceRange
import com.example.radar.RadarMath
import com.example.radar.RadarSignalTier
import com.example.radar.RssiKalmanFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarMathTest {

    @Test
    fun `kalman filter smooths noisy rssi spikes`() {
        val kf = RssiKalmanFilter(initialRssi = -65f)
        val rawSamples = listOf(-64f, -88f, -66f, -65f, -63f)
        var last = -65f
        for (sample in rawSamples) {
            last = kf.update(sample)
        }
        // Single -88 spike should not pull smoothed estimate below -72
        assertTrue("Expected smoothed RSSI near -65..-70, got $last", last > -72f && last < -60f)
    }

    @Test
    fun `distance range buckets never expose fake exact numbers`() {
        assertEquals(RadarDistanceRange.ABOUT_1_2M, RadarMath.distanceRangeFor(-52f))
        assertEquals(RadarDistanceRange.ABOUT_2_5M, RadarMath.distanceRangeFor(-64f))
        assertEquals(RadarDistanceRange.ABOUT_5_10M, RadarMath.distanceRangeFor(-74f))
        assertEquals(RadarDistanceRange.ABOUT_10_20M, RadarMath.distanceRangeFor(-84f))
        assertEquals(RadarDistanceRange.ABOUT_20_PLUS_M, RadarMath.distanceRangeFor(-95f))
    }

    @Test
    fun `signal tier maps rssi to strong medium weak`() {
        assertEquals(RadarSignalTier.STRONG, RadarMath.signalTierFor(-60f))
        assertEquals(RadarSignalTier.MEDIUM, RadarMath.signalTierFor(-74f))
        assertEquals(RadarSignalTier.WEAK, RadarMath.signalTierFor(-88f))
    }

    @Test
    fun `ring fractions align with 5m 10m 20m 30m concentric rings`() {
        val r3 = RadarMath.distanceToRingFraction(3f)
        val r5 = RadarMath.distanceToRingFraction(5f)
        val r10 = RadarMath.distanceToRingFraction(10f)
        val r20 = RadarMath.distanceToRingFraction(20f)
        val r30 = RadarMath.distanceToRingFraction(30f)

        assertTrue(r3 < r5)
        assertEquals(0.28f, r5, 0.001f)
        assertEquals(0.52f, r10, 0.001f)
        assertEquals(0.76f, r20, 0.001f)
        assertTrue(r30 > r20 && r30 <= 0.93f)
    }

    @Test
    fun `dot alpha stays full until 8s and reaches zero at 12s`() {
        assertEquals(1f, RadarMath.dotAlphaForAge(0L), 0.001f)
        assertEquals(1f, RadarMath.dotAlphaForAge(8_000L), 0.001f)
        assertEquals(0.5f, RadarMath.dotAlphaForAge(10_000L), 0.01f)
        assertEquals(0f, RadarMath.dotAlphaForAge(12_000L), 0.001f)
        assertEquals(0f, RadarMath.dotAlphaForAge(15_000L), 0.001f)
    }

    @Test
    fun `angle per shortId is deterministic and spread across circle`() {
        val a1 = RadarMath.angleDegreesForDevice("AA11BB22")
        val a2 = RadarMath.angleDegreesForDevice("AA11BB22")
        val b = RadarMath.angleDegreesForDevice("CC33DD44")
        assertEquals(a1, a2, 0.001f)
        assertTrue(a1 in 0f..360f && b in 0f..360f)
        assertTrue(a1 != b)
    }

    @Test
    fun `sweep hit triggers ripple right after beam passes dot`() {
        val (glowHit, pingHit) = RadarMath.sweepHitState(sweepAngleDeg = 95f, dotAngleDeg = 90f)
        assertTrue("Expected bright glow right after sweep passes", glowHit > 0.9f)
        assertTrue("Expected ripple ping active", pingHit in 0f..0.2f)

        val (glowIdle, pingIdle) = RadarMath.sweepHitState(sweepAngleDeg = 270f, dotAngleDeg = 90f)
        assertTrue("Expected faded glow before next pass", glowIdle < 0.5f)
        assertTrue("Expected no active ripple", pingIdle < 0f)
    }
}
