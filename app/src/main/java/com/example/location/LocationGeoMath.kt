package com.example.location

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class LocationPinPayload(
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val timestamp: Long,
    val isLive: Boolean = false,
    val expiresAt: Long = 0L,
    val liveSessionId: String = "",
) {
    fun isCurrentlyLive(nowMs: Long = System.currentTimeMillis()): Boolean =
        isLive && expiresAt > nowMs
}

object LocationPinCodec {
    const val MESH_LOCATION_PREFIX = "__NEARTALK_LOC__:"

    private fun escapeJson(s: String): String = buildString(s.length + 8) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun extractString(json: String, key: String): String? {
        val pattern = "\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"".toRegex()
        val match = pattern.find(json) ?: return null
        val raw = match.groupValues[1]
        return buildString(raw.length) {
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c == '\\' && i + 1 < raw.length) {
                    when (val next = raw[i + 1]) {
                        '\\' -> append('\\')
                        '"' -> append('"')
                        'n' -> append('\n')
                        'r' -> append('\r')
                        't' -> append('\t')
                        else -> append(next)
                    }
                    i += 2
                } else {
                    append(c)
                    i++
                }
            }
        }
    }

    private fun extractNumber(json: String, key: String): Double? {
        val pattern = "\"$key\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)".toRegex()
        return pattern.find(json)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun extractLong(json: String, key: String): Long? {
        val pattern = "\"$key\"\\s*:\\s*(-?\\d+)".toRegex()
        return pattern.find(json)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private fun extractBoolean(json: String, key: String): Boolean? {
        val pattern = "\"$key\"\\s*:\\s*(true|false)".toRegex()
        return pattern.find(json)?.groupValues?.getOrNull(1)?.toBooleanStrictOrNull()
    }

    fun encode(pin: LocationPinPayload): String {
        val lat = LocationGeoMath.clampLatitude(pin.latitude)
        val lng = LocationGeoMath.clampLongitude(pin.longitude)
        val lbl = escapeJson(pin.label.trim().take(120))
        val sid = escapeJson(pin.liveSessionId)
        return "{\"lat\":$lat,\"lng\":$lng,\"lbl\":\"$lbl\",\"ts\":${pin.timestamp},\"live\":${pin.isLive},\"exp\":${pin.expiresAt},\"sid\":\"$sid\"}"
    }

    fun decode(raw: String): LocationPinPayload? = runCatching {
        val clean = raw.removePrefix(MESH_LOCATION_PREFIX)
        val lat = extractNumber(clean, "lat") ?: return null
        val lng = extractNumber(clean, "lng") ?: return null
        if (!lat.isFinite() || !lng.isFinite()) return null
        LocationPinPayload(
            latitude = LocationGeoMath.clampLatitude(lat),
            longitude = LocationGeoMath.clampLongitude(lng),
            label = extractString(clean, "lbl").orEmpty(),
            timestamp = extractLong(clean, "ts") ?: System.currentTimeMillis(),
            isLive = extractBoolean(clean, "live") ?: false,
            expiresAt = extractLong(clean, "exp") ?: 0L,
            liveSessionId = extractString(clean, "sid").orEmpty(),
        )
    }.getOrNull()
}

object LocationGeoMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun clampLatitude(lat: Double): Double =
        if (lat.isFinite()) lat.coerceIn(-85.05112878, 85.05112878) else 0.0

    fun clampLongitude(lng: Double): Double {
        if (!lng.isFinite()) return 0.0
        var normalized = ((lng + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        if (normalized == -180.0 && lng > 0.0) normalized = 180.0
        return normalized
    }

    fun haversineDistanceMeters(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double,
    ): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lng2 - lng1)
        val a = sin(dPhi / 2.0) * sin(dPhi / 2.0) +
            cos(phi1) * cos(phi2) * sin(dLambda / 2.0) * sin(dLambda / 2.0)
        val c = 2.0 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1.0 - a).coerceIn(0.0, 1.0)))
        return (EARTH_RADIUS_METERS * c).coerceAtLeast(0.0)
    }

    /**
     * Initial forward azimuth in degrees [0, 360) clockwise from true North.
     */
    fun initialBearingDegrees(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double,
    ): Double {
        if (lat1 == lat2 && lng1 == lng2) return 0.0
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lng2 - lng1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        val deg = atan2(y, x) * 180.0 / PI
        return ((deg % 360.0) + 360.0) % 360.0
    }

    /**
     * Shortest signed turn angle in [-180, +180] from device heading to target bearing.
     * Positive means turn right (clockwise).
     */
    fun relativeArrowAngle(
        targetBearingDeg: Double,
        deviceAzimuthDeg: Double,
    ): Float {
        var diff = ((targetBearingDeg - deviceAzimuthDeg) % 360.0 + 360.0) % 360.0
        if (diff > 180.0) diff -= 360.0
        return diff.toFloat()
    }

    fun cardinalDirection(bearingDeg: Double, isBengali: Boolean): String {
        val normalized = ((bearingDeg % 360.0) + 360.0) % 360.0
        val idx = ((normalized + 22.5) / 45.0).toInt() % 8
        return if (isBengali) {
            when (idx) {
                0 -> "উত্তর (N)"
                1 -> "উত্তর-পূর্ব (NE)"
                2 -> "পূর্ব (E)"
                3 -> "দক্ষিণ-পূর্ব (SE)"
                4 -> "দক্ষিণ (S)"
                5 -> "দক্ষিণ-পশ্চিম (SW)"
                6 -> "পশ্চিম (W)"
                else -> "উত্তর-পশ্চিম (NW)"
            }
        } else {
            when (idx) {
                0 -> "N"
                1 -> "NE"
                2 -> "E"
                3 -> "SE"
                4 -> "S"
                5 -> "SW"
                6 -> "W"
                else -> "NW"
            }
        }
    }

    fun formatDistance(meters: Double, isBengali: Boolean): String {
        val clean = meters.coerceAtLeast(0.0)
        return when {
            clean < 1000.0 -> {
                val m = clean.roundToInt()
                if (isBengali) "$m মি." else "$m m"
            }
            clean < 10_000.0 -> {
                val km = (clean / 100.0).roundToInt() / 10.0
                if (isBengali) "$km কিমি" else "$km km"
            }
            else -> {
                val km = (clean / 1000.0).roundToInt()
                if (isBengali) "$km কিমি" else "$km km"
            }
        }
    }

    fun formatCoords(lat: Double, lng: Double): String =
        "${"%.5f".format(java.util.Locale.US, lat)}, ${"%.5f".format(java.util.Locale.US, lng)}"
}
