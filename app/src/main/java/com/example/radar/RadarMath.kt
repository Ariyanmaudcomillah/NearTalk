package com.example.radar

import kotlin.math.pow

/**
 * 1D scalar Kalman filter tailored for smoothing noisy BLE RSSI dBm measurements.
 */
class RssiKalmanFilter(
    initialRssi: Float,
    private val processNoiseQ: Float = 0.28f,
    private val measurementNoiseR: Float = 4.5f,
) {
    private var estimate: Float = initialRssi.coerceIn(-110f, -20f)
    private var errorCovariance: Float = 1.0f

    val currentEstimate: Float
        get() = estimate

    fun update(rawRssi: Float): Float {
        val clamped = rawRssi.coerceIn(-110f, -20f)
        val predictedCov = errorCovariance + processNoiseQ
        val kalmanGain = predictedCov / (predictedCov + measurementNoiseR)
        estimate += kalmanGain * (clamped - estimate)
        errorCovariance = (1f - kalmanGain) * predictedCov
        return estimate
    }
}

enum class RadarDistanceRange {
    ABOUT_1_2M,
    ABOUT_2_5M,
    ABOUT_5_10M,
    ABOUT_10_20M,
    ABOUT_20_PLUS_M,
}

enum class RadarSignalTier {
    STRONG,
    MEDIUM,
    WEAK,
}

object RadarMath {
    const val RADAR_UNSEEN_TIMEOUT_MS = 12_000L
    const val RADAR_FADE_START_MS = 8_000L

    fun estimateDistanceMeters(
        smoothedRssi: Float,
        txPowerAt1m: Float = -59f,
        pathLossExponent: Float = 2.4f,
    ): Float {
        val ratio = (txPowerAt1m - smoothedRssi) / (10f * pathLossExponent)
        return 10.0.pow(ratio.toDouble()).toFloat().coerceIn(0.5f, 35f)
    }

    fun distanceRangeFor(smoothedRssi: Float): RadarDistanceRange = when {
        smoothedRssi >= -58f -> RadarDistanceRange.ABOUT_1_2M
        smoothedRssi >= -69f -> RadarDistanceRange.ABOUT_2_5M
        smoothedRssi >= -79f -> RadarDistanceRange.ABOUT_5_10M
        smoothedRssi >= -89f -> RadarDistanceRange.ABOUT_10_20M
        else -> RadarDistanceRange.ABOUT_20_PLUS_M
    }

    fun signalTierFor(smoothedRssi: Float): RadarSignalTier = when {
        smoothedRssi >= -67f -> RadarSignalTier.STRONG
        smoothedRssi >= -81f -> RadarSignalTier.MEDIUM
        else -> RadarSignalTier.WEAK
    }

    /**
     * Maps estimated distance onto the 4 concentric radar rings:
     * Ring 1 = 5m (0.28f), Ring 2 = 10m (0.52f), Ring 3 = 20m (0.76f), Ring 4 = 30m (0.96f).
     */
    fun distanceToRingFraction(distanceMeters: Float): Float {
        val d = distanceMeters.coerceIn(0.5f, 35f)
        return when {
            d <= 5f -> 0.12f + (d / 5f) * (0.28f - 0.12f)
            d <= 10f -> 0.28f + ((d - 5f) / 5f) * (0.52f - 0.28f)
            d <= 20f -> 0.52f + ((d - 10f) / 10f) * (0.76f - 0.52f)
            else -> 0.76f + (((d - 20f) / 15f).coerceIn(0f, 1f)) * (0.93f - 0.76f)
        }
    }

    /**
     * Stable deterministic azimuth angle in [0, 360) derived from a peer shortId
     * so dots never jump randomly between BLE scan updates.
     */
    fun angleDegreesForDevice(shortId: String): Float {
        var hash = 2166136261u
        for (ch in shortId) {
            hash = hash xor ch.code.toUInt()
            hash *= 16777619u
        }
        val bucket = (hash % 360u).toFloat()
        return bucket
    }

    /**
     * Computes opacity in [0f, 1f], smoothly fading out from 8s to 12s unseen.
     */
    fun dotAlphaForAge(
        ageMs: Long,
        fadeStartMs: Long = RADAR_FADE_START_MS,
        timeoutMs: Long = RADAR_UNSEEN_TIMEOUT_MS,
    ): Float {
        if (ageMs <= fadeStartMs) return 1f
        if (ageMs >= timeoutMs) return 0f
        val span = (timeoutMs - fadeStartMs).coerceAtLeast(1L).toFloat()
        return (1f - ((ageMs - fadeStartMs).toFloat() / span)).coerceIn(0f, 1f)
    }

    /**
     * Returns (glowAlpha, rippleProgressOrNegativeOne) for a dot at [dotAngleDeg]
     * as the radar sweep passes [sweepAngleDeg].
     * Angle convention: 0 deg = 3 o'clock (Canvas standard), increasing clockwise.
     */
    fun sweepHitState(
        sweepAngleDeg: Float,
        dotAngleDeg: Float,
        trailArcDeg: Float = 96f,
    ): Pair<Float, Float> {
        val delta = ((sweepAngleDeg - dotAngleDeg) % 360f + 360f) % 360f
        return if (delta <= trailArcDeg) {
            val progress = (delta / trailArcDeg).coerceIn(0f, 1f)
            val glow = 1f - 0.55f * progress
            glow to progress
        } else {
            val remainderProgress = ((delta - trailArcDeg) / (360f - trailArcDeg)).coerceIn(0f, 1f)
            val glow = (0.45f - 0.17f * remainderProgress).coerceIn(0.28f, 0.45f)
            glow to -1f
        }
    }
}
