package com.example

import com.example.location.LocationGeoMath
import com.example.location.LocationPinCodec
import com.example.location.LocationPinPayload
import com.example.messaging.MessageWireCodec
import com.example.messaging.WireLocationUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationGeoMathTest {

    @Test
    fun haversine_distance_matchesKnownGeographicInterval() {
        // One degree of latitude is ~111.19 km
        val dMeters = LocationGeoMath.haversineDistanceMeters(23.0, 90.0, 24.0, 90.0)
        assertTrue("Expected ~111.19 km, got $dMeters", dMeters in 111_000.0..111_400.0)
        assertEquals(0.0, LocationGeoMath.haversineDistanceMeters(23.81, 90.41, 23.81, 90.41), 0.001)
    }

    @Test
    fun initialBearing_cardinalDirectionsAccurate() {
        val north = LocationGeoMath.initialBearingDegrees(23.0, 90.0, 24.0, 90.0)
        val east = LocationGeoMath.initialBearingDegrees(0.0, 90.0, 0.0, 91.0)
        val south = LocationGeoMath.initialBearingDegrees(24.0, 90.0, 23.0, 90.0)
        val west = LocationGeoMath.initialBearingDegrees(0.0, 91.0, 0.0, 90.0)

        assertEquals(0.0, north, 0.5)
        assertEquals(90.0, east, 0.5)
        assertEquals(180.0, south, 0.5)
        assertEquals(270.0, west, 0.5)
    }

    @Test
    fun relativeArrowAngle_wrapsShortestSignedTurn() {
        assertEquals(20f, LocationGeoMath.relativeArrowAngle(10.0, 350.0), 0.01f)
        assertEquals(-20f, LocationGeoMath.relativeArrowAngle(350.0, 10.0), 0.01f)
        assertEquals(90f, LocationGeoMath.relativeArrowAngle(180.0, 90.0), 0.01f)
    }

    @Test
    fun locationCodec_and_wireUpdate_roundTrip() {
        val pin = LocationPinPayload(
            latitude = 23.8103,
            longitude = 90.4125,
            label = "Central Gate",
            timestamp = 1_700_000_123L,
            isLive = true,
            expiresAt = 1_700_900_123L,
            liveSessionId = "msg-42",
        )
        val json = LocationPinCodec.encode(pin)
        val decoded = LocationPinCodec.decode("${LocationPinCodec.MESH_LOCATION_PREFIX}$json")
        assertNotNull(decoded)
        assertEquals(pin.latitude, decoded!!.latitude, 1e-6)
        assertEquals(pin.longitude, decoded.longitude, 1e-6)
        assertEquals("Central Gate", decoded.label)
        assertTrue(decoded.isLive)
        assertEquals("msg-42", decoded.liveSessionId)
        assertFalse(pin.copy(isLive = false).isCurrentlyLive(1_700_000_500L))

        val wireBytes = MessageWireCodec.encodeLocationUpdate(WireLocationUpdate("msg-42", json))
        val wireDecoded = MessageWireCodec.decodeLocationUpdate(wireBytes)
        assertNotNull(wireDecoded)
        assertEquals("msg-42", wireDecoded!!.messageId)
        assertEquals(json, wireDecoded.updatedLocationJson)
    }
}
