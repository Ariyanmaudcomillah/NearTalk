package com.example

import com.example.watch.ClockSyncSample
import com.example.watch.WatchTogetherMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchTogetherMathTest {

    @Test
    fun computeClockSync_calculatesRttAndOffsetSymmetrically() {
        // Peer clock is +500 ms ahead of local clock; one-way network latency = 15 ms each way
        // t1 = 1000 -> arrives at peer t2 = 1515 -> peer replies t3 = 1525 -> arrives local t4 = 1040
        val sample = WatchTogetherMath.computeClockSync(
            t1 = 1_000L,
            t2 = 1_515L,
            t3 = 1_525L,
            t4 = 1_040L,
        )
        assertEquals(30L, sample.rttMs)
        assertEquals(500L, sample.offsetMs)
    }

    @Test
    fun pickBestSample_selectsLowestRttSample() {
        val samples = listOf(
            ClockSyncSample(rttMs = 95L, offsetMs = 420L),
            ClockSyncSample(rttMs = 18L, offsetMs = 502L),
            ClockSyncSample(rttMs = 44L, offsetMs = 489L),
        )
        assertEquals(18L, WatchTogetherMath.pickBestSample(samples)?.rttMs)
        assertEquals(502L, WatchTogetherMath.pickBestSample(samples)?.offsetMs)
    }

    @Test
    fun driftCorrection_ignoresUnder80msAndCorrectsAbove80ms() {
        val anchorPos = 10_000L
        val anchorClock = 2_000L
        val expected = WatchTogetherMath.expectedMediaPositionMs(
            anchorPositionMs = anchorPos,
            anchorPeerClockMs = anchorClock,
            nowLocalMs = 2_500L,
            peerOffsetMs = 100L,
            isPlaying = true,
        )
        // estimatedPeerNow = 2600 -> elapsed 600ms -> expected 10600ms
        assertEquals(10_600L, expected)

        // Drift = 45ms -> within tolerance -> null
        assertNull(WatchTogetherMath.computeDriftCorrectionTarget(10_555L, expected))

        // Drift = 140ms -> exceeds 80ms -> returns exact expected seek target
        assertEquals(10_600L, WatchTogetherMath.computeDriftCorrectionTarget(10_460L, expected))
    }
}
