package com.example.util

import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.local.entities.TranscriptEntity
import com.example.data.repository.AppThemeMode
import com.example.data.repository.ChatWallpaper
import com.example.data.repository.UserProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class NearTalkBackupPayload(
    val exportedAt: Long,
    val profile: UserProfile,
    val devices: List<DeviceEntity>,
    val groups: List<GroupRoomEntity>,
    val messages: List<MessageEntity>,
    val calls: List<CallHistoryEntity>,
    val transcripts: List<TranscriptEntity> = emptyList(),
)

data class BackupPreviewSummary(
    val formatVersion: Int,
    val exportedAt: Long,
    val accountName: String,
    val devicesCount: Int,
    val groupsCount: Int,
    val messagesCount: Int,
    val transcriptsCount: Int,
    val callsCount: Int,
)

object BackupCryptoUtils {
    private val MAGIC_V1 = "NTBK1".toByteArray(Charsets.US_ASCII)
    private val MAGIC_V2 = "NTBK2".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val PBKDF2_ITERATIONS = 60_000
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    fun encryptBackup(payload: NearTalkBackupPayload, password: String): ByteArray {
        require(password.length >= 4) { "Password must be at least 4 characters" }
        val jsonBytes = serializePayload(payload).toByteArray(Charsets.UTF_8)
        val compressed = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzip -> gzip.write(jsonBytes) }
            baos.toByteArray()
        }

        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(MAGIC_V2)
        val cipherText = cipher.doFinal(compressed)

        return ByteBuffer.allocate(MAGIC_V2.size + SALT_BYTES + IV_BYTES + cipherText.size)
            .put(MAGIC_V2)
            .put(salt)
            .put(iv)
            .put(cipherText)
            .array()
    }

    fun encryptLegacyV1ForTest(payload: NearTalkBackupPayload, password: String): ByteArray {
        require(password.length >= 4) { "Password must be at least 4 characters" }
        val jsonBytes = serializePayload(payload, version = 1).toByteArray(Charsets.UTF_8)
        val compressed = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzip -> gzip.write(jsonBytes) }
            baos.toByteArray()
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(MAGIC_V1)
        val cipherText = cipher.doFinal(compressed)
        return ByteBuffer.allocate(MAGIC_V1.size + SALT_BYTES + IV_BYTES + cipherText.size)
            .put(MAGIC_V1)
            .put(salt)
            .put(iv)
            .put(cipherText)
            .array()
    }

    fun decryptBackup(encrypted: ByteArray, password: String): NearTalkBackupPayload {
        require(encrypted.size > MAGIC_V2.size + SALT_BYTES + IV_BYTES + 16) {
            "Invalid backup file"
        }
        val magicSlice = encrypted.copyOfRange(0, MAGIC_V2.size)
        val matchedMagic = when {
            magicSlice.contentEquals(MAGIC_V2) -> MAGIC_V2
            magicSlice.contentEquals(MAGIC_V1) -> MAGIC_V1
            else -> throw IllegalArgumentException("Unsupported backup format")
        }

        val saltStart = matchedMagic.size
        val ivStart = saltStart + SALT_BYTES
        val cipherStart = ivStart + IV_BYTES

        val salt = encrypted.copyOfRange(saltStart, ivStart)
        val iv = encrypted.copyOfRange(ivStart, cipherStart)
        val cipherText = encrypted.copyOfRange(cipherStart, encrypted.size)
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(matchedMagic)
        val compressed = cipher.doFinal(cipherText)

        val jsonStr = GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            gzip.readBytes().toString(Charsets.UTF_8)
        }
        return deserializePayload(jsonStr)
    }

    fun inspectBackup(encrypted: ByteArray, password: String): BackupPreviewSummary {
        val magicSlice = if (encrypted.size >= MAGIC_V2.size) encrypted.copyOfRange(0, MAGIC_V2.size) else ByteArray(0)
        val formatVer = if (magicSlice.contentEquals(MAGIC_V1)) 1 else 2
        val payload = decryptBackup(encrypted, password)
        return BackupPreviewSummary(
            formatVersion = formatVer,
            exportedAt = payload.exportedAt,
            accountName = payload.profile.displayName.ifBlank {
                payload.profile.deviceNickname.ifBlank { "NEAR TALK" }
            },
            devicesCount = payload.devices.size,
            groupsCount = payload.groups.size,
            messagesCount = payload.messages.size,
            transcriptsCount = payload.transcripts.size,
            callsCount = payload.calls.size,
        )
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun serializePayload(payload: NearTalkBackupPayload, version: Int = 2): String {
        val root = JSONObject().apply {
            put("version", version)
            put("exportedAt", payload.exportedAt)
            put("profile", JSONObject().apply {
                put("deviceId", payload.profile.deviceId)
                put("displayName", payload.profile.displayName)
                put("deviceNickname", payload.profile.deviceNickname)
                put("autoAcceptTrusted", payload.profile.autoAcceptTrusted)
                put("autoReconnectBoost", payload.profile.autoReconnectBoost)
                put("notificationsEnabled", payload.profile.notificationsEnabled)
                put("readReceiptsEnabled", payload.profile.readReceiptsEnabled)
                put("themeMode", payload.profile.themeMode.name)
                put("chatWallpaper", payload.profile.chatWallpaper.name)
                put("appLanguage", payload.profile.appLanguage.name)
                put("proximityAlertEnabled", payload.profile.proximityAlertEnabled)
                put("autoAcceptFindRequests", payload.profile.autoAcceptFindRequests)
                val timers = JSONObject()
                payload.profile.conversationDisappearTimers.forEach { (k, v) -> timers.put(k, v) }
                put("disappearTimers", timers)
            })
            put("devices", JSONArray().apply {
                payload.devices.forEach { d ->
                    put(JSONObject().apply {
                        put("id", d.id)
                        put("displayName", d.displayName)
                        put("nickname", d.nickname)
                        put("publicKeyFingerprint", d.publicKeyFingerprint)
                        put("bluetoothAddress", d.bluetoothAddress ?: "")
                        put("lastConnectedAt", d.lastConnectedAt)
                        put("isTrusted", d.isTrusted)
                        put("isBlocked", d.isBlocked)
                    })
                }
            })
            put("groups", JSONArray().apply {
                payload.groups.forEach { g ->
                    put(JSONObject().apply {
                        put("roomId", g.roomId)
                        put("roomName", g.roomName)
                        put("createdBy", g.createdBy)
                        put("createdAt", g.createdAt)
                        put("isMeshPublic", g.isMeshPublic)
                    })
                }
            })
            put("messages", JSONArray().apply {
                payload.messages.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id)
                        put("conversationId", m.conversationId)
                        put("senderId", m.senderId)
                        put("receiverId", m.receiverId)
                        put("content", m.content)
                        put("timestamp", m.timestamp)
                        put("status", m.status.name)
                        put("sequenceNumber", m.sequenceNumber)
                        put("isOutgoing", m.isOutgoing)
                        put("isReadLocally", m.isReadLocally)
                        put("messageType", m.messageType.name)
                        put("attachmentName", m.attachmentName ?: "")
                        put("attachmentSizeBytes", m.attachmentSizeBytes)
                        put("attachmentMimeType", m.attachmentMimeType ?: "")
                        put("mediaDurationMs", m.mediaDurationMs)
                        put("replyToMessageId", m.replyToMessageId ?: "")
                        put("replyPreview", m.replyPreview ?: "")
                        put("reaction", m.reaction ?: "")
                        put("senderDisplayName", m.senderDisplayName ?: "")
                        if (m.expiresAt != null) put("expiresAt", m.expiresAt)
                        put("isPinned", m.isPinned)
                        put("isEdited", m.isEdited)
                        put("isViewOnce", m.isViewOnce)
                        put("isViewOnceOpened", m.isViewOnceOpened)
                        put("relayHops", m.relayHops)
                    })
                }
            })
            put("calls", JSONArray().apply {
                payload.calls.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("remoteDeviceId", c.remoteDeviceId)
                        put("remoteDisplayName", c.remoteDisplayName)
                        put("callType", c.callType.name)
                        put("startTime", c.startTime)
                        put("endTime", c.endTime)
                        put("duration", c.duration)
                        put("callStatus", c.callStatus.name)
                    })
                }
            })
            put("transcripts", JSONArray().apply {
                payload.transcripts.forEach { t ->
                    put(JSONObject().apply {
                        put("messageId", t.messageId)
                        t.transcriptText?.let { put("transcriptText", it) }
                        t.transcriptLanguage?.let { put("transcriptLanguage", it) }
                        t.translatedText?.let { put("translatedText", it) }
                        t.translatedFromLang?.let { put("translatedFromLang", it) }
                        t.translatedToLang?.let { put("translatedToLang", it) }
                        put("updatedAt", t.updatedAt)
                    })
                }
            })
        }
        return root.toString()
    }

    private fun deserializePayload(rawJson: String): NearTalkBackupPayload {
        val root = JSONObject(rawJson)
        val exportedAt = root.optLong("exportedAt", System.currentTimeMillis())

        val profileObj = root.optJSONObject("profile") ?: JSONObject()
        val timersObj = profileObj.optJSONObject("disappearTimers")
        val disappearMap = buildMap {
            if (timersObj != null) {
                val keys = timersObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = timersObj.optLong(k, 0L)
                    if (v > 0L) put(k, v)
                }
            }
        }
        val profile = UserProfile(
            deviceId = profileObj.optString("deviceId", ""),
            displayName = profileObj.optString("displayName", ""),
            deviceNickname = profileObj.optString("deviceNickname", ""),
            autoAcceptTrusted = profileObj.optBoolean("autoAcceptTrusted", true),
            autoReconnectBoost = profileObj.optBoolean("autoReconnectBoost", true),
            notificationsEnabled = profileObj.optBoolean("notificationsEnabled", true),
            readReceiptsEnabled = profileObj.optBoolean("readReceiptsEnabled", true),
            themeMode = runCatching {
                AppThemeMode.valueOf(profileObj.optString("themeMode", AppThemeMode.SYSTEM.name))
            }.getOrDefault(AppThemeMode.SYSTEM),
            chatWallpaper = runCatching {
                ChatWallpaper.valueOf(profileObj.optString("chatWallpaper", ChatWallpaper.DEFAULT.name))
            }.getOrDefault(ChatWallpaper.DEFAULT),
            appLanguage = runCatching {
                AppLanguage.valueOf(profileObj.optString("appLanguage", AppLanguage.ENGLISH.name))
            }.getOrDefault(AppLanguage.ENGLISH),
            proximityAlertEnabled = profileObj.optBoolean("proximityAlertEnabled", true),
            autoAcceptFindRequests = profileObj.optBoolean("autoAcceptFindRequests", false),
            conversationDisappearTimers = disappearMap,
        )

        val devicesArr = root.optJSONArray("devices") ?: JSONArray()
        val devices = buildList {
            for (i in 0 until devicesArr.length()) {
                val o = devicesArr.getJSONObject(i)
                add(
                    DeviceEntity(
                        id = o.getString("id"),
                        displayName = o.optString("displayName", "Peer"),
                        nickname = o.optString("nickname", ""),
                        publicKeyFingerprint = o.optString("publicKeyFingerprint", ""),
                        bluetoothAddress = o.optString("bluetoothAddress", "").ifBlank { null },
                        lastConnectedAt = o.optLong("lastConnectedAt", 0L),
                        isTrusted = o.optBoolean("isTrusted", false),
                        isBlocked = o.optBoolean("isBlocked", false),
                    ),
                )
            }
        }

        val groupsArr = root.optJSONArray("groups") ?: JSONArray()
        val groups = buildList {
            for (i in 0 until groupsArr.length()) {
                val o = groupsArr.getJSONObject(i)
                add(
                    GroupRoomEntity(
                        roomId = o.getString("roomId"),
                        roomName = o.optString("roomName", "Group"),
                        createdBy = o.optString("createdBy", ""),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        isMeshPublic = o.optBoolean("isMeshPublic", false),
                    ),
                )
            }
        }

        val messagesArr = root.optJSONArray("messages") ?: JSONArray()
        val messages = buildList {
            for (i in 0 until messagesArr.length()) {
                val o = messagesArr.getJSONObject(i)
                add(
                    MessageEntity(
                        id = o.getString("id"),
                        conversationId = o.getString("conversationId"),
                        senderId = o.getString("senderId"),
                        receiverId = o.getString("receiverId"),
                        content = o.optString("content", ""),
                        timestamp = o.optLong("timestamp", 0L),
                        status = runCatching {
                            MessageStatus.valueOf(o.optString("status", MessageStatus.SENT.name))
                        }.getOrDefault(MessageStatus.SENT),
                        sequenceNumber = o.optLong("sequenceNumber", 0L),
                        isOutgoing = o.optBoolean("isOutgoing", false),
                        isReadLocally = o.optBoolean("isReadLocally", true),
                        messageType = runCatching {
                            MessageContentType.valueOf(o.optString("messageType", MessageContentType.TEXT.name))
                        }.getOrDefault(MessageContentType.TEXT),
                        mediaPath = null,
                        attachmentName = o.optString("attachmentName", "").ifBlank { null },
                        attachmentSizeBytes = o.optLong("attachmentSizeBytes", 0L),
                        attachmentMimeType = o.optString("attachmentMimeType", "").ifBlank { null },
                        mediaDurationMs = o.optLong("mediaDurationMs", 0L),
                        replyToMessageId = o.optString("replyToMessageId", "").ifBlank { null },
                        replyPreview = o.optString("replyPreview", "").ifBlank { null },
                        reaction = o.optString("reaction", "").ifBlank { null },
                        senderDisplayName = o.optString("senderDisplayName", "").ifBlank { null },
                        expiresAt = if (o.has("expiresAt")) o.optLong("expiresAt") else null,
                        isPinned = o.optBoolean("isPinned", false),
                        isEdited = o.optBoolean("isEdited", false),
                        isViewOnce = o.optBoolean("isViewOnce", false),
                        isViewOnceOpened = o.optBoolean("isViewOnceOpened", false),
                        relayHops = o.optInt("relayHops", 0),
                    ),
                )
            }
        }

        val callsArr = root.optJSONArray("calls") ?: JSONArray()
        val calls = buildList {
            for (i in 0 until callsArr.length()) {
                val o = callsArr.getJSONObject(i)
                add(
                    CallHistoryEntity(
                        id = o.getString("id"),
                        remoteDeviceId = o.getString("remoteDeviceId"),
                        remoteDisplayName = o.optString("remoteDisplayName", "Peer"),
                        callType = runCatching {
                            CallType.valueOf(o.optString("callType", CallType.OUTGOING.name))
                        }.getOrDefault(CallType.OUTGOING),
                        startTime = o.optLong("startTime", 0L),
                        endTime = o.optLong("endTime", 0L),
                        duration = o.optLong("duration", 0L),
                        callStatus = runCatching {
                            CallHistoryStatus.valueOf(o.optString("callStatus", CallHistoryStatus.COMPLETED.name))
                        }.getOrDefault(CallHistoryStatus.COMPLETED),
                    ),
                )
            }
        }

        val transcriptsArr = root.optJSONArray("transcripts") ?: JSONArray()
        val transcripts = buildList {
            for (i in 0 until transcriptsArr.length()) {
                val o = transcriptsArr.getJSONObject(i)
                add(
                    TranscriptEntity(
                        messageId = o.getString("messageId"),
                        transcriptText = o.optString("transcriptText", "").ifBlank { null },
                        transcriptLanguage = o.optString("transcriptLanguage", "").ifBlank { null },
                        translatedText = o.optString("translatedText", "").ifBlank { null },
                        translatedFromLang = o.optString("translatedFromLang", "").ifBlank { null },
                        translatedToLang = o.optString("translatedToLang", "").ifBlank { null },
                        updatedAt = o.optLong("updatedAt", 0L),
                    ),
                )
            }
        }

        return NearTalkBackupPayload(
            exportedAt = exportedAt,
            profile = profile,
            devices = devices,
            groups = groups,
            messages = messages,
            calls = calls,
            transcripts = transcripts,
        )
    }
}
