package com.example.watch

import kotlin.math.abs

data class ClockSyncSample(
    val rttMs: Long,
    val offsetMs: Long, // sharedPeerClock - localClock (add to localClock to get peer's clock)
)

object WatchTogetherMath {
    const val DRIFT_CORRECTION_THRESHOLD_MS = 80L

    /**
     * Computes NTP-style round-trip delay & clock offset:
     * peerClock ~= localClock + offsetMs.
     * t1 = sender send time, t2 = receiver receive time, t3 = receiver send time, t4 = sender receive time.
     */
    fun computeClockSync(t1: Long, t2: Long, t3: Long, t4: Long): ClockSyncSample {
        val rtt = ((t4 - t1) - (t3 - t2)).coerceAtLeast(0L)
        val offset = ((t2 - t1) + (t3 - t4)) / 2L
        return ClockSyncSample(rttMs = rtt, offsetMs = offset)
    }

    /**
     * Picks the lowest-RTT sample as most accurate for minimizing queueing asymmetry.
     */
    fun pickBestSample(samples: List<ClockSyncSample>): ClockSyncSample? =
        samples.minByOrNull { it.rttMs }

    /**
     * Computes expected playback position in ms at [nowLocalMs] given an anchor sent from host/peer.
     */
    fun expectedMediaPositionMs(
        anchorPositionMs: Long,
        anchorPeerClockMs: Long,
        nowLocalMs: Long,
        peerOffsetMs: Long,
        isPlaying: Boolean,
        durationMs: Long = Long.MAX_VALUE,
    ): Long {
        if (!isPlaying) return anchorPositionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
        val estimatedPeerNow = nowLocalMs + peerOffsetMs
        val elapsed = (estimatedPeerNow - anchorPeerClockMs).coerceAtLeast(0L)
        return (anchorPositionMs + elapsed).coerceIn(0L, durationMs.coerceAtLeast(0L))
    }

    /**
     * Returns target seek position if drift exceeds [thresholdMs], or null if within tolerance.
     */
    fun computeDriftCorrectionTarget(
        currentPositionMs: Long,
        expectedPositionMs: Long,
        thresholdMs: Long = DRIFT_CORRECTION_THRESHOLD_MS,
    ): Long? {
        return if (abs(currentPositionMs - expectedPositionMs) > thresholdMs) {
            expectedPositionMs.coerceAtLeast(0L)
        } else {
            null
        }
    }
}
