package com.example

import com.example.radar.FindFriendMath
import com.example.radar.ProximityZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FindFriendMathTest {

    @Test
    fun `rssi zones classify hot warm cold and signal lost`() {
        assertEquals(ProximityZone.HOT, FindFriendMath.zoneForRssi(-58f, hasRecentSignal = true))
        assertEquals(ProximityZone.WARM, FindFriendMath.zoneForRssi(-70f, hasRecentSignal = true))
        assertEquals(ProximityZone.COLD, FindFriendMath.zoneForRssi(-85f, hasRecentSignal = true))
        assertEquals(ProximityZone.SIGNAL_LOST, FindFriendMath.zoneForRssi(-58f, hasRecentSignal = false))
        assertEquals(ProximityZone.SIGNAL_LOST, FindFriendMath.zoneForRssi(null, hasRecentSignal = true))
    }

    @Test
    fun `proximity bar increases monotonically with stronger rssi`() {
        val far = FindFriendMath.proximityProgress(-92f)
        val mid = FindFriendMath.proximityProgress(-70f)
        val close = FindFriendMath.proximityProgress(-50f)
        assertTrue(far < mid && mid < close)
        assertTrue(far in 0f..1f && close in 0f..1f)
    }

    @Test
    fun `vibration interval becomes faster as signal gets stronger`() {
        val coldInterval = FindFriendMath.vibrationIntervalMs(-88f)
        val warmInterval = FindFriendMath.vibrationIntervalMs(-70f)
        val hotInterval = FindFriendMath.vibrationIntervalMs(-52f)
        assertTrue(coldInterval > warmInterval && warmInterval > hotInterval)
        assertEquals(0L, FindFriendMath.vibrationIntervalMs(null))
    }
}
