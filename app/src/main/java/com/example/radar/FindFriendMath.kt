package com.example.radar

enum class ProximityZone {
    HOT,
    WARM,
    COLD,
    SIGNAL_LOST,
}

object FindFriendMath {
    const val SIGNAL_STALE_MS = 10_000L

    fun zoneForRssi(smoothedRssi: Float?, hasRecentSignal: Boolean): ProximityZone {
        if (!hasRecentSignal || smoothedRssi == null) return ProximityZone.SIGNAL_LOST
        return when {
            smoothedRssi >= -62f -> ProximityZone.HOT
            smoothedRssi >= -76f -> ProximityZone.WARM
            else -> ProximityZone.COLD
        }
    }

    /**
     * Maps RSSI [-95 .. -45] dBm into a [0.05f .. 1.0f] proximity bar fill.
     */
    fun proximityProgress(smoothedRssi: Float?): Float {
        if (smoothedRssi == null) return 0f
        val clamped = smoothedRssi.coerceIn(-95f, -45f)
        return (0.05f + ((clamped + 95f) / 50f) * 0.95f).coerceIn(0.05f, 1.0f)
    }

    /**
     * Computes haptic vibration repeat interval in milliseconds;
     * faster interval as RSSI becomes stronger. Returns 0L when signal is absent.
     */
    fun vibrationIntervalMs(smoothedRssi: Float?): Long {
        if (smoothedRssi == null) return 0L
        return when {
            smoothedRssi >= -55f -> 240L
            smoothedRssi >= -64f -> 420L
            smoothedRssi >= -74f -> 740L
            smoothedRssi >= -84f -> 1200L
            else -> 1750L
        }
    }
}
