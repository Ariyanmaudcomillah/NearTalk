package com.example.sync

import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.local.entities.TranscriptEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class SyncQrPairingInfo(
    val deviceId: String,
    val deviceName: String,
    val hostAddress: String,
    val tcpPort: Int,
    val pin: String,
    val sessionNonce: String,
)

data class MultiDeviceSyncBundle(
    val exportedAt: Long,
    val sourceDeviceId: String,
    val sourceDeviceName: String,
    val displayName: String,
    val deviceNickname: String,
    val languageCode: String,
    val themeModeName: String,
    val chatWallpaperName: String,
    val autoAcceptTrusted: Boolean,
    val autoReconnectBoost: Boolean,
    val notificationsEnabled: Boolean,
    val readReceiptsEnabled: Boolean,
    val proximityAlertEnabled: Boolean,
    val autoAcceptFindRequests: Boolean,
    val disappearTimers: Map<String, Long>,
    val devices: List<DeviceEntity>,
    val groups: List<GroupRoomEntity>,
    val messages: List<MessageEntity>,
    val transcripts: List<TranscriptEntity>,
    val calls: List<CallHistoryEntity>,
)

data class SyncMergeResult(
    val mergedDevices: List<DeviceEntity>,
    val mergedGroups: List<GroupRoomEntity>,
    val newOrUpdatedMessages: List<MessageEntity>,
    val mergedTranscripts: List<TranscriptEntity>,
    val newCalls: List<CallHistoryEntity>,
    val addedDevicesCount: Int,
    val addedGroupsCount: Int,
    val addedMessagesCount: Int,
    val updatedTranscriptsCount: Int,
    val addedCallsCount: Int,
)

object SyncProtocolCodec {
    private const val QR_PREFIX = "NEARTALK_SYNC://v1|"
    private const val BUNDLE_FORMAT_VERSION = 1
    private const val PBKDF2_ITERATIONS = 20_000
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private val BUNDLE_AAD = "NTSYNC_BUNDLE_V1".toByteArray(Charsets.US_ASCII)
    private val AUTH_AAD = "NTSYNC_AUTH_V1".toByteArray(Charsets.US_ASCII)
    private val secureRandom = SecureRandom()

    fun generateSixDigitPin(): String {
        val code = secureRandom.nextInt(1_000_000)
        return "%06d".format(code)
    }

    fun generateSessionSalt(): ByteArray = ByteArray(16).also { secureRandom.nextBytes(it) }

    fun encodeQrPayload(info: SyncQrPairingInfo): String {
        val encodedName = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(info.deviceName.ifBlank { "NEAR TALK" }.toByteArray(Charsets.UTF_8))
        return listOf(
            "$QR_PREFIX${info.deviceId}",
            encodedName,
            info.hostAddress.trim(),
            info.tcpPort.toString(),
            info.pin.trim(),
            info.sessionNonce.trim(),
        ).joinToString("|")
    }

    fun parseQrPayload(raw: String): SyncQrPairingInfo? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(QR_PREFIX)) return null
        val body = trimmed.removePrefix(QR_PREFIX)
        val parts = body.split('|')
        if (parts.size < 6) return null
        val deviceId = parts[0].trim()
        val deviceName = runCatching {
            String(Base64.getUrlDecoder().decode(parts[1].trim()), Charsets.UTF_8)
        }.getOrNull()?.ifBlank { "NEAR TALK Device" } ?: return null
        val hostAddress = parts[2].trim()
        val port = parts[3].trim().toIntOrNull() ?: return null
        val pin = parts[4].trim()
        val nonce = parts[5].trim()
        if (deviceId.isBlank() || hostAddress.isBlank() || port !in 1..65535 || !isValidPin(pin)) {
            return null
        }
        return SyncQrPairingInfo(
            deviceId = deviceId,
            deviceName = deviceName,
            hostAddress = hostAddress,
            tcpPort = port,
            pin = pin,
            sessionNonce = nonce,
        )
    }

    fun isValidPin(pin: String): Boolean = pin.length == 6 && pin.all { it.isDigit() }

    fun deriveSessionKey(pin: String, salt: ByteArray): SecretKeySpec {
        require(isValidPin(pin)) { "Sync PIN must be 6 digits" }
        require(salt.size >= 8) { "Sync salt too short" }
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES").also { keyBytes.fill(0) }
    }

    fun createAuthChallengeProof(
        key: SecretKeySpec,
        clientDeviceId: String,
        salt: ByteArray,
    ): ByteArray {
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(AUTH_AAD + salt)
        val payload = ("NT_JOIN_OK|" + clientDeviceId).toByteArray(Charsets.UTF_8)
        val ct = cipher.doFinal(payload)
        return ByteBuffer.allocate(iv.size + ct.size).put(iv).put(ct).array()
    }

    fun verifyAuthChallengeProof(
        key: SecretKeySpec,
        proof: ByteArray,
        salt: ByteArray,
    ): String? {
        if (proof.size <= IV_BYTES + 16) return null
        return runCatching {
            val iv = proof.copyOfRange(0, IV_BYTES)
            val ct = proof.copyOfRange(IV_BYTES, proof.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AUTH_AAD + salt)
            val plain = String(cipher.doFinal(ct), Charsets.UTF_8)
            if (!plain.startsWith("NT_JOIN_OK|")) return null
            plain.removePrefix("NT_JOIN_OK|").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun encryptBundle(bundle: MultiDeviceSyncBundle, key: SecretKeySpec): ByteArray {
        val rawBytes = encodeBundleBinary(bundle)
        val compressed = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzip -> gzip.write(rawBytes) }
            baos.toByteArray()
        }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(BUNDLE_AAD)
        val ct = cipher.doFinal(compressed)
        return ByteBuffer.allocate(iv.size + ct.size).put(iv).put(ct).array()
    }

    fun decryptBundle(encrypted: ByteArray, key: SecretKeySpec): MultiDeviceSyncBundle {
        require(encrypted.size > IV_BYTES + 16) { "Invalid encrypted sync payload" }
        val iv = encrypted.copyOfRange(0, IV_BYTES)
        val ct = encrypted.copyOfRange(IV_BYTES, encrypted.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(BUNDLE_AAD)
        val compressed = cipher.doFinal(ct)
        val raw = GZIPInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
        return decodeBundleBinary(raw)
    }

    fun encodeBundleBinary(bundle: MultiDeviceSyncBundle): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(BUNDLE_FORMAT_VERSION)
            out.writeLong(bundle.exportedAt)
            writeString(out, bundle.sourceDeviceId)
            writeString(out, bundle.sourceDeviceName)
            writeString(out, bundle.displayName)
            writeString(out, bundle.deviceNickname)
            writeString(out, bundle.languageCode)
            writeString(out, bundle.themeModeName)
            writeString(out, bundle.chatWallpaperName)
            out.writeBoolean(bundle.autoAcceptTrusted)
            out.writeBoolean(bundle.autoReconnectBoost)
            out.writeBoolean(bundle.notificationsEnabled)
            out.writeBoolean(bundle.readReceiptsEnabled)
            out.writeBoolean(bundle.proximityAlertEnabled)
            out.writeBoolean(bundle.autoAcceptFindRequests)

            out.writeInt(bundle.disappearTimers.size)
            bundle.disappearTimers.forEach { (convId, sec) ->
                writeString(out, convId)
                out.writeLong(sec)
            }

            out.writeInt(bundle.devices.size)
            bundle.devices.forEach { d ->
                writeString(out, d.id)
                writeString(out, d.displayName)
                writeString(out, d.nickname)
                writeString(out, d.publicKeyFingerprint)
                writeNullableString(out, d.bluetoothAddress)
                out.writeLong(d.lastConnectedAt)
                out.writeBoolean(d.isTrusted)
                out.writeBoolean(d.isBlocked)
            }

            out.writeInt(bundle.groups.size)
            bundle.groups.forEach { g ->
                writeString(out, g.roomId)
                writeString(out, g.roomName)
                writeString(out, g.createdBy)
                out.writeLong(g.createdAt)
                out.writeBoolean(g.isMeshPublic)
            }

            out.writeInt(bundle.messages.size)
            bundle.messages.forEach { m ->
                writeString(out, m.id)
                writeString(out, m.conversationId)
                writeString(out, m.senderId)
                writeString(out, m.receiverId)
                writeString(out, m.content)
                out.writeLong(m.timestamp)
                writeString(out, m.status.name)
                out.writeLong(m.sequenceNumber)
                out.writeBoolean(m.isOutgoing)
                out.writeBoolean(m.isReadLocally)
                writeString(out, m.messageType.name)
                writeNullableString(out, m.attachmentName)
                out.writeLong(m.attachmentSizeBytes)
                writeNullableString(out, m.attachmentMimeType)
                out.writeLong(m.mediaDurationMs)
                writeNullableString(out, m.replyToMessageId)
                writeNullableString(out, m.replyPreview)
                writeNullableString(out, m.reaction)
                writeNullableString(out, m.senderDisplayName)
                out.writeBoolean(m.expiresAt != null)
                if (m.expiresAt != null) out.writeLong(m.expiresAt)
                out.writeBoolean(m.isPinned)
                out.writeBoolean(m.isEdited)
                out.writeBoolean(m.isViewOnce)
                out.writeBoolean(m.isViewOnceOpened)
                out.writeInt(m.relayHops)
            }

            out.writeInt(bundle.transcripts.size)
            bundle.transcripts.forEach { t ->
                writeString(out, t.messageId)
                writeNullableString(out, t.transcriptText)
                writeNullableString(out, t.transcriptLanguage)
                writeNullableString(out, t.translatedText)
                writeNullableString(out, t.translatedFromLang)
                writeNullableString(out, t.translatedToLang)
                out.writeLong(t.updatedAt)
            }

            out.writeInt(bundle.calls.size)
            bundle.calls.forEach { c ->
                writeString(out, c.id)
                writeString(out, c.remoteDeviceId)
                writeString(out, c.remoteDisplayName)
                writeString(out, c.callType.name)
                out.writeLong(c.startTime)
                out.writeLong(c.endTime)
                out.writeLong(c.duration)
                writeString(out, c.callStatus.name)
            }
        }
        return baos.toByteArray()
    }

    fun decodeBundleBinary(rawBytes: ByteArray): MultiDeviceSyncBundle {
        DataInputStream(ByteArrayInputStream(rawBytes)).use { inp ->
            val version = inp.readInt()
            require(version == BUNDLE_FORMAT_VERSION) { "Unsupported sync bundle version $version" }
            val exportedAt = inp.readLong()
            val sourceDeviceId = readString(inp)
            val sourceDeviceName = readString(inp)
            val displayName = readString(inp)
            val deviceNickname = readString(inp)
            val languageCode = readString(inp)
            val themeModeName = readString(inp)
            val chatWallpaperName = readString(inp)
            val autoAcceptTrusted = inp.readBoolean()
            val autoReconnectBoost = inp.readBoolean()
            val notificationsEnabled = inp.readBoolean()
            val readReceiptsEnabled = inp.readBoolean()
            val proximityAlertEnabled = inp.readBoolean()
            val autoAcceptFindRequests = inp.readBoolean()

            val timerCount = inp.readInt().coerceIn(0, 10_000)
            val disappearTimers = LinkedHashMap<String, Long>(timerCount)
            repeat(timerCount) {
                val k = readString(inp)
                val v = inp.readLong()
                if (k.isNotBlank() && v > 0L) disappearTimers[k] = v
            }

            val devCount = inp.readInt().coerceIn(0, 50_000)
            val devices = ArrayList<DeviceEntity>(devCount)
            repeat(devCount) {
                devices += DeviceEntity(
                    id = readString(inp),
                    displayName = readString(inp),
                    nickname = readString(inp),
                    publicKeyFingerprint = readString(inp),
                    bluetoothAddress = readNullableString(inp),
                    lastConnectedAt = inp.readLong(),
                    isTrusted = inp.readBoolean(),
                    isBlocked = inp.readBoolean(),
                )
            }

            val grpCount = inp.readInt().coerceIn(0, 10_000)
            val groups = ArrayList<GroupRoomEntity>(grpCount)
            repeat(grpCount) {
                groups += GroupRoomEntity(
                    roomId = readString(inp),
                    roomName = readString(inp),
                    createdBy = readString(inp),
                    createdAt = inp.readLong(),
                    isMeshPublic = inp.readBoolean(),
                )
            }

            val msgCount = inp.readInt().coerceIn(0, 200_000)
            val messages = ArrayList<MessageEntity>(msgCount)
            repeat(msgCount) {
                val id = readString(inp)
                val conversationId = readString(inp)
                val senderId = readString(inp)
                val receiverId = readString(inp)
                val content = readString(inp)
                val timestamp = inp.readLong()
                val statusName = readString(inp)
                val seq = inp.readLong()
                val isOutgoing = inp.readBoolean()
                val isReadLocally = inp.readBoolean()
                val typeName = readString(inp)
                val attName = readNullableString(inp)
                val attSize = inp.readLong()
                val attMime = readNullableString(inp)
                val mediaDurationMs = inp.readLong()
                val replyId = readNullableString(inp)
                val replyPreview = readNullableString(inp)
                val reaction = readNullableString(inp)
                val senderDisplayName = readNullableString(inp)
                val hasExpires = inp.readBoolean()
                val expiresAt = if (hasExpires) inp.readLong() else null
                val isPinned = inp.readBoolean()
                val isEdited = inp.readBoolean()
                val isViewOnce = inp.readBoolean()
                val isViewOnceOpened = inp.readBoolean()
                val relayHops = inp.readInt()
                messages += MessageEntity(
                    id = id,
                    conversationId = conversationId,
                    senderId = senderId,
                    receiverId = receiverId,
                    content = content,
                    timestamp = timestamp,
                    status = runCatching { MessageStatus.valueOf(statusName) }.getOrDefault(MessageStatus.SENT),
                    sequenceNumber = seq,
                    isOutgoing = isOutgoing,
                    isReadLocally = isReadLocally,
                    messageType = runCatching { MessageContentType.valueOf(typeName) }.getOrDefault(MessageContentType.TEXT),
                    mediaPath = null,
                    attachmentName = attName,
                    attachmentSizeBytes = attSize,
                    attachmentMimeType = attMime,
                    mediaDurationMs = mediaDurationMs,
                    replyToMessageId = replyId,
                    replyPreview = replyPreview,
                    reaction = reaction,
                    senderDisplayName = senderDisplayName,
                    expiresAt = expiresAt,
                    isPinned = isPinned,
                    isEdited = isEdited,
                    isViewOnce = isViewOnce,
                    isViewOnceOpened = isViewOnceOpened,
                    relayHops = relayHops,
                )
            }

            val trCount = inp.readInt().coerceIn(0, 100_000)
            val transcripts = ArrayList<TranscriptEntity>(trCount)
            repeat(trCount) {
                transcripts += TranscriptEntity(
                    messageId = readString(inp),
                    transcriptText = readNullableString(inp),
                    transcriptLanguage = readNullableString(inp),
                    translatedText = readNullableString(inp),
                    translatedFromLang = readNullableString(inp),
                    translatedToLang = readNullableString(inp),
                    updatedAt = inp.readLong(),
                )
            }

            val callCount = inp.readInt().coerceIn(0, 50_000)
            val calls = ArrayList<CallHistoryEntity>(callCount)
            repeat(callCount) {
                calls += CallHistoryEntity(
                    id = readString(inp),
                    remoteDeviceId = readString(inp),
                    remoteDisplayName = readString(inp),
                    callType = runCatching { CallType.valueOf(readString(inp)) }.getOrDefault(CallType.OUTGOING),
                    startTime = inp.readLong(),
                    endTime = inp.readLong(),
                    duration = inp.readLong(),
                    callStatus = runCatching { CallHistoryStatus.valueOf(readString(inp)) }.getOrDefault(CallHistoryStatus.COMPLETED),
                )
            }

            return MultiDeviceSyncBundle(
                exportedAt = exportedAt,
                sourceDeviceId = sourceDeviceId,
                sourceDeviceName = sourceDeviceName,
                displayName = displayName,
                deviceNickname = deviceNickname,
                languageCode = languageCode,
                themeModeName = themeModeName,
                chatWallpaperName = chatWallpaperName,
                autoAcceptTrusted = autoAcceptTrusted,
                autoReconnectBoost = autoReconnectBoost,
                notificationsEnabled = notificationsEnabled,
                readReceiptsEnabled = readReceiptsEnabled,
                proximityAlertEnabled = proximityAlertEnabled,
                autoAcceptFindRequests = autoAcceptFindRequests,
                disappearTimers = disappearTimers,
                devices = devices,
                groups = groups,
                messages = messages,
                transcripts = transcripts,
                calls = calls,
            )
        }
    }

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readString(inp: DataInputStream): String {
        val len = inp.readInt()
        require(len in 0..8_388_608) { "Invalid sync string length: $len" }
        val bytes = ByteArray(len)
        inp.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun writeNullableString(out: DataOutputStream, value: String?) {
        out.writeBoolean(value != null)
        if (value != null) writeString(out, value)
    }

    private fun readNullableString(inp: DataInputStream): String? {
        return if (inp.readBoolean()) readString(inp) else null
    }
}

object SyncMergePlanner {
    fun planMerge(
        localDevices: List<DeviceEntity>,
        localGroups: List<GroupRoomEntity>,
        localMessages: List<MessageEntity>,
        localTranscripts: List<TranscriptEntity>,
        localCalls: List<CallHistoryEntity>,
        remoteBundle: MultiDeviceSyncBundle,
        localDeviceId: String,
    ): SyncMergeResult {
        val localDeviceMap = localDevices.associateBy { it.id }
        var addedDevices = 0
        val mergedDevices = ArrayList<DeviceEntity>()
        for (remote in remoteBundle.devices) {
            if (remote.id == localDeviceId || remote.id.isBlank()) continue
            val existing = localDeviceMap[remote.id]
            if (existing == null) {
                addedDevices++
                mergedDevices += remote
            } else {
                val combined = existing.copy(
                    displayName = if (existing.displayName.isBlank()) remote.displayName else existing.displayName,
                    nickname = existing.nickname.ifBlank { remote.nickname },
                    publicKeyFingerprint = existing.publicKeyFingerprint.ifBlank { remote.publicKeyFingerprint },
                    bluetoothAddress = existing.bluetoothAddress ?: remote.bluetoothAddress,
                    lastConnectedAt = maxOf(existing.lastConnectedAt, remote.lastConnectedAt),
                    isTrusted = existing.isTrusted || remote.isTrusted,
                    isBlocked = existing.isBlocked || remote.isBlocked,
                )
                if (combined != existing) mergedDevices += combined
            }
        }

        val localGroupMap = localGroups.associateBy { it.roomId }
        var addedGroups = 0
        val mergedGroups = ArrayList<GroupRoomEntity>()
        for (remote in remoteBundle.groups) {
            if (remote.roomId.isBlank()) continue
            val existing = localGroupMap[remote.roomId]
            if (existing == null) {
                addedGroups++
                mergedGroups += remote
            } else {
                val combined = existing.copy(
                    roomName = existing.roomName.ifBlank { remote.roomName },
                    createdBy = existing.createdBy.ifBlank { remote.createdBy },
                    createdAt = minOf(existing.createdAt, remote.createdAt),
                    isMeshPublic = existing.isMeshPublic || remote.isMeshPublic,
                )
                if (combined != existing) mergedGroups += combined
            }
        }

        val localMsgIds = localMessages.asSequence().map { it.id }.toHashSet()
        val newMessages = remoteBundle.messages.filter { msg ->
            msg.id.isNotBlank() && msg.id !in localMsgIds
        }.map { msg ->
            msg.copy(mediaPath = null)
        }

        val localTranscriptMap = localTranscripts.associateBy { it.messageId }
        var updatedTranscripts = 0
        val mergedTranscripts = ArrayList<TranscriptEntity>()
        for (remote in remoteBundle.transcripts) {
            if (remote.messageId.isBlank()) continue
            val existing = localTranscriptMap[remote.messageId]
            if (existing == null) {
                updatedTranscripts++
                mergedTranscripts += remote
            } else {
                val preferRemote = remote.updatedAt >= existing.updatedAt
                val combined = TranscriptEntity(
                    messageId = remote.messageId,
                    transcriptText = if (preferRemote) {
                        remote.transcriptText ?: existing.transcriptText
                    } else {
                        existing.transcriptText ?: remote.transcriptText
                    },
                    transcriptLanguage = if (preferRemote) {
                        remote.transcriptLanguage ?: existing.transcriptLanguage
                    } else {
                        existing.transcriptLanguage ?: remote.transcriptLanguage
                    },
                    translatedText = if (preferRemote) {
                        remote.translatedText ?: existing.translatedText
                    } else {
                        existing.translatedText ?: remote.translatedText
                    },
                    translatedFromLang = if (preferRemote) {
                        remote.translatedFromLang ?: existing.translatedFromLang
                    } else {
                        existing.translatedFromLang ?: remote.translatedFromLang
                    },
                    translatedToLang = if (preferRemote) {
                        remote.translatedToLang ?: existing.translatedToLang
                    } else {
                        existing.translatedToLang ?: remote.translatedToLang
                    },
                    updatedAt = maxOf(existing.updatedAt, remote.updatedAt),
                )
                if (combined != existing) {
                    updatedTranscripts++
                    mergedTranscripts += combined
                }
            }
        }

        val localCallIds = localCalls.asSequence().map { it.id }.toHashSet()
        val newCalls = remoteBundle.calls.filter { call ->
            call.id.isNotBlank() && call.id !in localCallIds
        }

        return SyncMergeResult(
            mergedDevices = mergedDevices,
            mergedGroups = mergedGroups,
            newOrUpdatedMessages = newMessages,
            mergedTranscripts = mergedTranscripts,
            newCalls = newCalls,
            addedDevicesCount = addedDevices,
            addedGroupsCount = addedGroups,
            addedMessagesCount = newMessages.size,
            updatedTranscriptsCount = updatedTranscripts,
            addedCallsCount = newCalls.size,
        )
    }
}
