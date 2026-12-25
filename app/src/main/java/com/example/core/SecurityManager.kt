package com.example.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.util.Logger
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Handles cryptographic identity, ephemeral ECDH (secp256r1) key exchange,
 * HKDF-SHA256 session key derivation, AES-256-GCM authenticated encryption,
 * and sliding-window replay protection.
 */
class SecurityManager private constructor(
    private val context: Context,
    private val preloadedIdentityKeyPair: KeyPair?,
) {
    constructor(context: Context) : this(context, null)

    private val secureRandom = SecureRandom()
    private val keyStoreAlias = "neartalk_identity_wrap_key"
    private val aesGcmCipherLocal: ThreadLocal<Cipher> = ThreadLocal.withInitial {
        Cipher.getInstance("AES/GCM/NoPadding")
    }

    @Volatile
    private var sessionContext: SessionCryptoContext? = null

    private val identityKeyPair: KeyPair by lazy {
        preloadedIdentityKeyPair ?: loadOrCreateIdentityKeyPair()
    }

    fun forkSessionSecurity(): SecurityManager = SecurityManager(context, identityKeyPair)

    fun getIdentityPublicKeyBytes(): ByteArray = identityKeyPair.public.encoded

    fun getIdentityPublicKeyBase64(): String =
        Base64.encodeToString(getIdentityPublicKeyBytes(), Base64.NO_WRAP)

    fun encryptForOnlinePeer(
        peerPublicKeyB64: String,
        localUid: String,
        peerUid: String,
        plaintext: ByteArray,
        aad: ByteArray,
    ): String? {
        return try {
            val aesKey = deriveOnlineRelayKey(peerPublicKeyB64, localUid, peerUid) ?: return null
            val iv = generateRandomBytes(12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ciphertext = cipher.doFinal(plaintext)
            val packed = ByteBuffer.allocate(iv.size + ciphertext.size)
                .put(iv)
                .put(ciphertext)
                .array()
            Base64.encodeToString(packed, Base64.NO_WRAP)
        } catch (e: Exception) {
            Logger.w("Security", "Online relay encryption failed", e)
            null
        }
    }

    fun decryptFromOnlinePeer(
        peerPublicKeyB64: String,
        localUid: String,
        peerUid: String,
        cipherPayloadB64: String,
        aad: ByteArray,
    ): ByteArray? {
        return try {
            val packed = Base64.decode(cipherPayloadB64, Base64.DEFAULT)
            if (packed.size <= 12) return null
            val aesKey = deriveOnlineRelayKey(peerPublicKeyB64, localUid, peerUid) ?: return null
            val iv = packed.copyOfRange(0, 12)
            val ciphertext = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            Logger.w("Security", "Online relay decryption failed", e)
            null
        }
    }

    fun encryptEndToEndEnvelope(
        peerPublicKeyBytes: ByteArray,
        localDeviceId: String,
        remoteDeviceId: String,
        plaintext: ByteArray,
        aad: ByteArray,
    ): ByteArray? = runCatching {
        val remotePub = decodeEcPublicKey(peerPublicKeyBytes)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(identityKeyPair.private)
        agreement.doPhase(remotePub, true)
        val sharedSecret = agreement.generateSecret()
        val info = (ShieldedStrings.meshE2eInfoLabel() + "|" + listOf(localDeviceId, remoteDeviceId).sorted().joinToString("|"))
            .toByteArray(Charsets.UTF_8)
        val derived = hkdfSha256(sharedSecret, ByteArray(0), info, 32)
        sharedSecret.fill(0)
        val aesKey = SecretKeySpec(derived, "AES").also { derived.fill(0) }
        val iv = generateRandomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        ByteBuffer.allocate(iv.size + ciphertext.size)
            .put(iv)
            .put(ciphertext)
            .array()
    }.onFailure {
        Logger.w("Security", "E2E mesh envelope encryption failed", it)
    }.getOrNull()

    fun decryptEndToEndEnvelope(
        peerPublicKeyBytes: ByteArray,
        localDeviceId: String,
        remoteDeviceId: String,
        ivAndCiphertext: ByteArray,
        aad: ByteArray,
    ): ByteArray? = runCatching {
        if (ivAndCiphertext.size <= 12) return@runCatching null
        val remotePub = decodeEcPublicKey(peerPublicKeyBytes)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(identityKeyPair.private)
        agreement.doPhase(remotePub, true)
        val sharedSecret = agreement.generateSecret()
        val info = (ShieldedStrings.meshE2eInfoLabel() + "|" + listOf(localDeviceId, remoteDeviceId).sorted().joinToString("|"))
            .toByteArray(Charsets.UTF_8)
        val derived = hkdfSha256(sharedSecret, ByteArray(0), info, 32)
        sharedSecret.fill(0)
        val aesKey = SecretKeySpec(derived, "AES").also { derived.fill(0) }
        val iv = ivAndCiphertext.copyOfRange(0, 12)
        val ciphertext = ivAndCiphertext.copyOfRange(12, ivAndCiphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        cipher.doFinal(ciphertext)
    }.onFailure {
        Logger.w("Security", "E2E mesh envelope decryption failed", it)
    }.getOrNull()

    private fun deriveOnlineRelayKey(
        peerPublicKeyB64: String,
        localUid: String,
        peerUid: String,
    ): SecretKey? {
        val rawKey = Base64.decode(peerPublicKeyB64, Base64.DEFAULT)
        val remotePub = decodeEcPublicKey(rawKey)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(identityKeyPair.private)
        agreement.doPhase(remotePub, true)
        val sharedSecret = agreement.generateSecret()
        val info = (ShieldedStrings.onlineRelayInfoLabel() + "|" + listOf(localUid, peerUid).sorted().joinToString("|"))
            .toByteArray(Charsets.UTF_8)
        val derived = hkdfSha256(sharedSecret, ByteArray(0), info, 32)
        sharedSecret.fill(0)
        return SecretKeySpec(derived, "AES").also { derived.fill(0) }
    }

    fun computeFingerprint(publicKeyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBytes)
        return digest.take(6).joinToString("") { "%02X".format(it) }
            .chunked(4)
            .joinToString("-")
    }

    fun getLocalFingerprint(): String = computeFingerprint(getIdentityPublicKeyBytes())

    fun generateRandomBytes(length: Int): ByteArray {
        val bytes = ByteArray(length)
        secureRandom.nextBytes(bytes)
        return bytes
    }

    fun generateEphemeralKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        return kpg.generateKeyPair()
    }

    fun signTranscript(data: ByteArray): ByteArray {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(identityKeyPair.private, secureRandom)
        sig.update(data)
        return sig.sign()
    }

    fun verifySignature(
        peerIdentityPublicKeyBytes: ByteArray,
        data: ByteArray,
        signatureBytes: ByteArray,
    ): Boolean {
        return try {
            val pubKey = decodeEcPublicKey(peerIdentityPublicKeyBytes)
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initVerify(pubKey)
            sig.update(data)
            sig.verify(signatureBytes)
        } catch (e: Exception) {
            Logger.w("Security", "Signature verification failed", e)
            false
        }
    }

    fun decodeEcPublicKey(encoded: ByteArray): PublicKey {
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePublic(X509EncodedKeySpec(encoded))
    }

    fun establishSession(
        localEphemeralPrivate: PrivateKey,
        remoteEphemeralPublicBytes: ByteArray,
        localNonce: ByteArray,
        remoteNonce: ByteArray,
        localDeviceId: String,
        remoteDeviceId: String,
    ) {
        val remoteEphemeralPub = decodeEcPublicKey(remoteEphemeralPublicBytes)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localEphemeralPrivate)
        agreement.doPhase(remoteEphemeralPub, true)
        val sharedSecret = agreement.generateSecret()

        // Order inputs canonically so both devices derive the exact same session key
        val salt = if (localDeviceId < remoteDeviceId) {
            localNonce + remoteNonce
        } else {
            remoteNonce + localNonce
        }
        val info = (ShieldedStrings.sessionInfoLabel() + "|" +
            listOf(localDeviceId, remoteDeviceId).sorted().joinToString("|"))
            .toByteArray(Charsets.UTF_8)

        val derivedKeyBytes = hkdfSha256(sharedSecret, salt, info, 32)
        sharedSecret.fill(0)
        val aesKey = SecretKeySpec(derivedKeyBytes, "AES")
        val fastShareKeyBytes = hkdfSha256(
            ikm = derivedKeyBytes,
            salt = ByteArray(0),
            info = ShieldedStrings.fastShareInfoLabel().toByteArray(Charsets.UTF_8),
            length = 32,
        )
        val fastShareAesKey = SecretKeySpec(fastShareKeyBytes, "AES")
        derivedKeyBytes.fill(0)
        fastShareKeyBytes.fill(0)

        sessionContext = SessionCryptoContext(
            sessionKey = aesKey,
            fastShareKey = fastShareAesKey,
            controlReplayWindow = ReplayWindow(),
            audioReplayWindow = ReplayWindow(),
            videoReplayWindow = ReplayWindow(),
        )
    }

    fun clearSession() {
        sessionContext = null
    }

    fun hasActiveSession(): Boolean = sessionContext != null

    fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val ctx = sessionContext ?: error("No active security session")
        val iv = generateRandomBytes(12)
        val cipher = aesGcmCipherLocal.get() ?: Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, ctx.sessionKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val outLen = cipher.getOutputSize(plaintext.size)
        val packed = ByteArray(12 + outLen)
        System.arraycopy(iv, 0, packed, 0, 12)
        val written = cipher.doFinal(plaintext, 0, plaintext.size, packed, 12)
        return if (written == outLen) packed else packed.copyOf(12 + written)
    }

    fun decrypt(ivAndCiphertext: ByteArray, aad: ByteArray): ByteArray? {
        val ctx = sessionContext ?: return null
        if (ivAndCiphertext.size <= 12) return null
        return try {
            val cipher = aesGcmCipherLocal.get() ?: Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, ctx.sessionKey, GCMParameterSpec(128, ivAndCiphertext, 0, 12))
            cipher.updateAAD(aad)
            cipher.doFinal(ivAndCiphertext, 12, ivAndCiphertext.size - 12)
        } catch (e: Exception) {
            Logger.w("Security", "AES-GCM decryption or auth tag verification failed", e)
            null
        }
    }

    fun encryptFastShare(plaintext: ByteArray, length: Int = plaintext.size, aad: ByteArray): ByteArray? {
        val ctx = sessionContext ?: return null
        return try {
            val iv = generateRandomBytes(12)
            val cipher = aesGcmCipherLocal.get() ?: Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, ctx.fastShareKey, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val outLen = cipher.getOutputSize(length)
            val packed = ByteArray(12 + outLen)
            System.arraycopy(iv, 0, packed, 0, 12)
            val written = cipher.doFinal(plaintext, 0, length, packed, 12)
            if (written == outLen) packed else packed.copyOf(12 + written)
        } catch (e: Exception) {
            Logger.w("Security", "FastShare AES-GCM encryption failed", e)
            null
        }
    }

    fun decryptFastShare(ivAndCiphertext: ByteArray, aad: ByteArray): ByteArray? {
        val ctx = sessionContext ?: return null
        if (ivAndCiphertext.size <= 12) return null
        return try {
            val cipher = aesGcmCipherLocal.get() ?: Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, ctx.fastShareKey, GCMParameterSpec(128, ivAndCiphertext, 0, 12))
            cipher.updateAAD(aad)
            cipher.doFinal(ivAndCiphertext, 12, ivAndCiphertext.size - 12)
        } catch (e: Exception) {
            Logger.w("Security", "FastShare AES-GCM decryption failed", e)
            null
        }
    }

    enum class ReplayChannel { CONTROL, AUDIO, VIDEO }

    fun checkAndRecordReplay(sequenceNumber: Long, isAudioChannel: Boolean): Boolean =
        checkAndRecordReplay(
            sequenceNumber,
            if (isAudioChannel) ReplayChannel.AUDIO else ReplayChannel.CONTROL,
        )

    fun checkAndRecordReplay(sequenceNumber: Long, channel: ReplayChannel): Boolean {
        val ctx = sessionContext ?: return false
        val window = when (channel) {
            ReplayChannel.CONTROL -> ctx.controlReplayWindow
            ReplayChannel.AUDIO -> ctx.audioReplayWindow
            ReplayChannel.VIDEO -> ctx.videoReplayWindow
        }
        return window.accept(sequenceNumber)
    }

    private fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray {
        val hmac = Mac.getInstance("HmacSHA256")
        val prkSalt = if (salt.isNotEmpty()) salt else ByteArray(32)
        hmac.init(SecretKeySpec(prkSalt, "HmacSHA256"))
        val prk = hmac.doFinal(ikm)

        val okm = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            hmac.init(SecretKeySpec(prk, "HmacSHA256"))
            hmac.update(t)
            hmac.update(info)
            hmac.update(counter.toByte())
            t = hmac.doFinal()
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, okm, offset, copyLen)
            offset += copyLen
            counter++
        }
        prk.fill(0)
        return okm
    }

    private fun loadOrCreateIdentityKeyPair(): KeyPair {
        val keyFile = File(context.filesDir, "nt_identity.key")
        val pubFile = File(context.filesDir, "nt_identity.pub")
        if (keyFile.exists() && pubFile.exists()) {
            try {
                val wrappedPriv = Base64.decode(keyFile.readText(), Base64.NO_WRAP)
                val pubBytes = Base64.decode(pubFile.readText(), Base64.NO_WRAP)
                val privBytes = unwrapPrivateKey(wrappedPriv)
                if (privBytes != null) {
                    val kf = KeyFactory.getInstance("EC")
                    val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                    val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
                    privBytes.fill(0)
                    return KeyPair(pub, priv)
                }
            } catch (e: Exception) {
                Logger.w("Security", "Regenerating local identity keypair", e)
            }
        }
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp = kpg.generateKeyPair()
        val wrapped = wrapPrivateKey(kp.private.encoded)
        keyFile.writeText(Base64.encodeToString(wrapped, Base64.NO_WRAP))
        pubFile.writeText(Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP))
        return kp
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(keyStoreAlias, null) as? SecretKey) ?: run {
                val kg = javax.crypto.KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    "AndroidKeyStore",
                )
                val spec = KeyGenParameterSpec.Builder(
                    keyStoreAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                kg.init(spec)
                kg.generateKey()
            }
        } catch (e: Exception) {
            Logger.w("Security", "AndroidKeyStore unavailable in current runtime", e)
            null
        }
    }

    private fun wrapPrivateKey(rawPrivate: ByteArray): ByteArray {
        val ksKey = getOrCreateKeystoreSecretKey()
        if (ksKey != null) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, ksKey)
            val iv = cipher.iv
            val enc = cipher.doFinal(rawPrivate)
            return ByteBuffer.allocate(2 + iv.size + enc.size)
                .put(1) // Keystore-wrapped marker
                .put(iv.size.toByte())
                .put(iv)
                .put(enc)
                .array()
        }
        // Fallback only for headless JVM / Robolectric unit tests lacking AndroidKeyStore
        val localKey = deriveFallbackTestKey()
        val iv = generateRandomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, localKey, GCMParameterSpec(128, iv))
        val enc = cipher.doFinal(rawPrivate)
        return ByteBuffer.allocate(2 + iv.size + enc.size)
            .put(0)
            .put(iv.size.toByte())
            .put(iv)
            .put(enc)
            .array()
    }

    private fun unwrapPrivateKey(wrapped: ByteArray): ByteArray? {
        if (wrapped.size < 4) return null
        val mode = wrapped[0].toInt()
        val ivLen = wrapped[1].toInt() and 0xFF
        if (wrapped.size < 2 + ivLen + 1) return null
        val iv = wrapped.copyOfRange(2, 2 + ivLen)
        val enc = wrapped.copyOfRange(2 + ivLen, wrapped.size)
        val key: SecretKey = if (mode == 1) {
            getOrCreateKeystoreSecretKey() ?: return null
        } else {
            deriveFallbackTestKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(enc)
    }

    private fun deriveFallbackTestKey(): SecretKey {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((context.packageName + "|neartalk_local_wrap").toByteArray())
        return SecretKeySpec(digest, "AES")
    }

    private class SessionCryptoContext(
        val sessionKey: SecretKey,
        val fastShareKey: SecretKey,
        val controlReplayWindow: ReplayWindow,
        val audioReplayWindow: ReplayWindow,
        val videoReplayWindow: ReplayWindow,
    )

    private class ReplayWindow {
        private var highestSeq: Long = -1L
        private var bitmap: Long = 0L

        @Synchronized
        fun accept(seq: Long): Boolean {
            if (seq < 0L) return false
            if (seq > highestSeq) {
                val shift = seq - highestSeq
                bitmap = if (shift >= 64L) 1L else (bitmap shl shift.toInt()) or 1L
                highestSeq = seq
                return true
            }
            val diff = highestSeq - seq
            if (diff >= 64L) return false
            val mask = 1L shl diff.toInt()
            if ((bitmap and mask) != 0L) return false
            bitmap = bitmap or mask
            return true
        }
    }
}
