package com.example.util

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PinLockUtils {
    private const val SALT_BYTES = 16
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length in 4..6 && pin.all { it.isDigit() }
    }

    fun generateSalt(): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return salt.joinToString("") { "%02x".format(it) }
    }

    fun hashPin(pin: String, saltHexOrBase64: String): String {
        val salt = decodeSalt(saltHexOrBase64)
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            Base64.getEncoder().encodeToString(factory.generateSecret(spec).encoded)
        } finally {
            spec.clearPassword()
        }
    }

    fun verifyPin(pin: String, expectedHashBase64: String, saltHexOrBase64: String): Boolean {
        if (!isValidPinFormat(pin) || expectedHashBase64.isBlank() || saltHexOrBase64.isBlank()) {
            return false
        }
        val actual = runCatching { Base64.getDecoder().decode(hashPin(pin, saltHexOrBase64)) }.getOrNull()
            ?: return false
        val expected = runCatching { Base64.getDecoder().decode(expectedHashBase64) }.getOrNull()
            ?: return false
        return MessageDigest.isEqual(actual, expected)
    }

    private fun decodeSalt(salt: String): ByteArray {
        if (salt.length % 2 == 0 && salt.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return ByteArray(salt.length / 2) { i ->
                salt.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
        return runCatching { Base64.getDecoder().decode(salt) }.getOrElse { ByteArray(SALT_BYTES) }
    }
}
