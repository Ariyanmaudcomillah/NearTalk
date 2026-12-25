package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import androidx.camera.core.ImageProxy
import com.example.bluetooth.BleAdvertiser
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter

import java.util.Base64

data class QrPeerPayload(
    val deviceId: String,
    val displayName: String,
    val fingerprint: String,
    val shortId: String,
    val hostIp: String? = null,
    val tcpPort: Int? = null,
    val hotspotSsid: String? = null,
    val hotspotPassphrase: String? = null,
    val p2pMac: String? = null,
) {
    val hasHotspotCredentials: Boolean
        get() = !hotspotSsid.isNullOrBlank() && !hotspotPassphrase.isNullOrBlank()
}

object QrPairingUtils {
    private const val PREFIX_V1 = "NEARTALK://v1|"
    private const val PREFIX_V2 = "NEARTALK://v2|"

    fun buildPayloadString(
        deviceId: String,
        displayName: String,
        fingerprint: String,
        hostIp: String? = null,
        tcpPort: Int? = null,
        hotspotSsid: String? = null,
        hotspotPassphrase: String? = null,
        p2pMac: String? = null,
    ): String {
        val cleanName = displayName.replace("|", " ").trim().ifBlank { "NEAR TALK User" }
        val shortId = BleAdvertiser.formatShortId(BleAdvertiser.deriveShortIdBytes(deviceId))
        val hasExtras = !hostIp.isNullOrBlank() ||
            (tcpPort != null && tcpPort > 0) ||
            !hotspotSsid.isNullOrBlank() ||
            !hotspotPassphrase.isNullOrBlank() ||
            !p2pMac.isNullOrBlank()
        if (!hasExtras) {
            return "$PREFIX_V1$deviceId|$cleanName|$fingerprint|$shortId"
        }
        val b64Ssid = hotspotSsid?.takeIf { it.isNotBlank() }?.let {
            Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8))
        }.orEmpty()
        val b64Pass = hotspotPassphrase?.takeIf { it.isNotBlank() }?.let {
            Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8))
        }.orEmpty()
        val cleanIp = hostIp?.replace("|", "")?.trim().orEmpty()
        val cleanPort = if (tcpPort != null && tcpPort in 1..65535) tcpPort.toString() else ""
        val cleanMac = p2pMac?.replace("|", "")?.trim().orEmpty()
        return "$PREFIX_V2$deviceId|$cleanName|$fingerprint|$shortId|$cleanIp|$cleanPort|$b64Ssid|$b64Pass|$cleanMac"
    }

    fun parsePayloadString(raw: String): QrPeerPayload? {
        val trimmed = raw.trim()
        val isV2 = trimmed.startsWith(PREFIX_V2)
        val isV1 = trimmed.startsWith(PREFIX_V1)
        if (!isV1 && !isV2) return null
        val body = if (isV2) trimmed.removePrefix(PREFIX_V2) else trimmed.removePrefix(PREFIX_V1)
        val parts = body.split('|')
        if (parts.size < 4) return null
        val deviceId = parts[0].trim()
        val displayName = parts[1].trim()
        val fingerprint = parts[2].trim()
        val shortId = parts[3].trim()
        if (deviceId.isBlank() || fingerprint.isBlank() || shortId.isBlank()) return null

        val hostIp = if (isV2 && parts.size > 4) parts[4].trim().ifBlank { null } else null
        val tcpPort = if (isV2 && parts.size > 5) parts[5].trim().toIntOrNull()?.takeIf { it in 1..65535 } else null
        val hotspotSsid = if (isV2 && parts.size > 6 && parts[6].isNotBlank()) {
            runCatching { String(Base64.getUrlDecoder().decode(parts[6].trim()), Charsets.UTF_8) }.getOrNull()?.ifBlank { null }
        } else {
            null
        }
        val hotspotPass = if (isV2 && parts.size > 7 && parts[7].isNotBlank()) {
            runCatching { String(Base64.getUrlDecoder().decode(parts[7].trim()), Charsets.UTF_8) }.getOrNull()?.ifBlank { null }
        } else {
            null
        }
        val p2pMac = if (isV2 && parts.size > 8) parts[8].trim().ifBlank { null } else null

        return QrPeerPayload(
            deviceId = deviceId,
            displayName = displayName.ifBlank { "NEAR TALK Peer" },
            fingerprint = fingerprint,
            shortId = shortId,
            hostIp = hostIp,
            tcpPort = tcpPort,
            hotspotSsid = hotspotSsid,
            hotspotPassphrase = hotspotPass,
            p2pMac = p2pMac,
        )
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()

    fun decodeQrFromImageProxy(imageProxy: ImageProxy): String? {
        return try {
            val yPlane = imageProxy.planes.firstOrNull() ?: return null
            val buffer = yPlane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)

            val width = imageProxy.width
            val height = imageProxy.height
            val rowStride = yPlane.rowStride

            val source = PlanarYUVLuminanceSource(
                data,
                rowStride,
                height,
                0,
                0,
                width.coerceAtMost(rowStride),
                height,
                false,
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val reader = MultiFormatReader().apply {
                setHints(
                    mapOf(
                        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                        DecodeHintType.TRY_HARDER to true,
                    ),
                )
            }
            reader.decode(bitmap).text
        } catch (_: Exception) {
            null
        } finally {
            imageProxy.close()
        }
    }
}
