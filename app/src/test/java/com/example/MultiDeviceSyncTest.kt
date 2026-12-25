package com.example

import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.local.entities.TranscriptEntity
import com.example.sync.MultiDeviceSyncBundle
import com.example.sync.SyncMergePlanner
import com.example.sync.SyncProtocolCodec
import com.example.sync.SyncQrPairingInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiDeviceSyncTest {
    @Test
    fun qrPayload_roundTrip_and_validation() {
        val info = SyncQrPairingInfo(
            deviceId = "phone-primary-1",
            deviceName = "আরিয়ান ফোন",
            hostAddress = "192.168.43.1",
            tcpPort = 45885,
            pin = "482910",
            sessionNonce = "abcNonce123",
        )
        val encoded = SyncProtocolCodec.encodeQrPayload(info)
        val decoded = SyncProtocolCodec.parseQrPayload(encoded)
        assertNotNull(decoded)
        assertEquals(info, decoded)
        assertNull(SyncProtocolCodec.parseQrPayload("NEARTALK://v1|not-sync"))
        assertNull(SyncProtocolCodec.parseQrPayload("NEARTALK_SYNC://v1|a|b|192.168.1.1|45885|12ab|nonce"))
    }

    @Test
    fun authChallenge_and_bundleEncryption_roundTrip_rejectsWrongPin() {
        val salt = SyncProtocolCodec.generateSessionSalt()
        val hostKey = SyncProtocolCodec.deriveSessionKey("739204", salt)
        val wrongKey = SyncProtocolCodec.deriveSessionKey("000000", salt)

        val proof = SyncProtocolCodec.createAuthChallengeProof(hostKey, "tablet-2", salt)
        assertEquals("tablet-2", SyncProtocolCodec.verifyAuthChallengeProof(hostKey, proof, salt))
        assertNull(SyncProtocolCodec.verifyAuthChallengeProof(wrongKey, proof, salt))

        val bundle = MultiDeviceSyncBundle(
            exportedAt = 123_456_789L,
            sourceDeviceId = "phone-1",
            sourceDeviceName = "Pixel Phone",
            displayName = "আরিয়ান",
            deviceNickname = "Pixel",
            languageCode = "BENGALI",
            themeModeName = "DARK",
            chatWallpaperName = "OCEAN",
            autoAcceptTrusted = true,
            autoReconnectBoost = true,
            notificationsEnabled = true,
            readReceiptsEnabled = false,
            proximityAlertEnabled = true,
            autoAcceptFindRequests = true,
            disappearTimers = mapOf("peer-A" to 3600L),
            devices = listOf(
                DeviceEntity(
                    id = "peer-A",
                    displayName = "Rafiq",
                    nickname = "Rafi",
                    publicKeyFingerprint = "AA-BB-CC",
                    bluetoothAddress = "11:22:33:44:55:66",
                    lastConnectedAt = 9999L,
                    isTrusted = true,
                    isBlocked = false,
                ),
            ),
            groups = listOf(
                GroupRoomEntity(
                    roomId = "grp-1",
                    roomName = "Campus Mesh",
                    createdBy = "phone-1",
                    createdAt = 5000L,
                    isMeshPublic = false,
                ),
            ),
            messages = listOf(
                MessageEntity(
                    id = "msg-1",
                    conversationId = "peer-A",
                    senderId = "phone-1",
                    receiverId = "peer-A",
                    content = "কেমন আছো? Offline sync check!",
                    timestamp = 8888L,
                    status = MessageStatus.READ,
                    sequenceNumber = 4L,
                    isOutgoing = true,
                    isReadLocally = true,
                    messageType = MessageContentType.TEXT,
                    expiresAt = 999_999L,
                    isPinned = true,
                ),
            ),
            transcripts = listOf(
                TranscriptEntity(
                    messageId = "msg-voice-1",
                    transcriptText = "Meet at gate 2",
                    transcriptLanguage = "en",
                    translatedText = "গেট ২-এ দেখা হবে",
                    translatedFromLang = "en",
                    translatedToLang = "bn",
                    updatedAt = 7777L,
                ),
            ),
            calls = listOf(
                CallHistoryEntity(
                    id = "call-1",
                    remoteDeviceId = "peer-A",
                    remoteDisplayName = "Rafiq",
                    callType = CallType.OUTGOING,
                    startTime = 1000L,
                    endTime = 2000L,
                    duration = 1L,
                    callStatus = CallHistoryStatus.COMPLETED,
                ),
            ),
        )

        val encrypted = SyncProtocolCodec.encryptBundle(bundle, hostKey)
        val decrypted = SyncProtocolCodec.decryptBundle(encrypted, hostKey)
        assertEquals(bundle, decrypted)

        val wrongDecrypt = runCatching { SyncProtocolCodec.decryptBundle(encrypted, wrongKey) }
        assertTrue(wrongDecrypt.isFailure)
    }

    @Test
    fun mergePlanner_deduplicatesAndMergesTranscriptsWithoutDowngradingTrust() {
        val localDevices = listOf(
            DeviceEntity(
                id = "peer-A",
                displayName = "Rafiq",
                nickname = "",
                publicKeyFingerprint = "FP1",
                lastConnectedAt = 100L,
                isTrusted = true,
                isBlocked = false,
            ),
        )
        val localGroups = listOf(
            GroupRoomEntity("grp-1", "Team", "phone-1", 500L, false),
        )
        val localMessages = listOf(
            MessageEntity(
                id = "msg-existing",
                conversationId = "peer-A",
                senderId = "peer-A",
                receiverId = "phone-1",
                content = "Already here",
                timestamp = 200L,
                status = MessageStatus.DELIVERED,
                sequenceNumber = 1L,
                isOutgoing = false,
            ),
        )
        val localTranscripts = listOf(
            TranscriptEntity(
                messageId = "msg-existing",
                transcriptText = "Local speech",
                transcriptLanguage = "en",
                translatedText = null,
                translatedFromLang = null,
                translatedToLang = null,
                updatedAt = 300L,
            ),
        )
        val remoteBundle = MultiDeviceSyncBundle(
            exportedAt = 900L,
            sourceDeviceId = "tablet-2",
            sourceDeviceName = "Galaxy Tab",
            displayName = "Aryan",
            deviceNickname = "Tab",
            languageCode = "ENGLISH",
            themeModeName = "LIGHT",
            chatWallpaperName = "DEFAULT",
            autoAcceptTrusted = true,
            autoReconnectBoost = true,
            notificationsEnabled = true,
            readReceiptsEnabled = true,
            proximityAlertEnabled = true,
            autoAcceptFindRequests = false,
            disappearTimers = emptyMap(),
            devices = listOf(
                // Own local deviceId should be skipped; peer-A should keep isTrusted=true & get nickname
                DeviceEntity(id = "phone-1", displayName = "Self", nickname = "", publicKeyFingerprint = "SELF"),
                DeviceEntity(
                    id = "peer-A",
                    displayName = "Rafiq",
                    nickname = "Bestie",
                    publicKeyFingerprint = "FP1",
                    lastConnectedAt = 900L,
                    isTrusted = false,
                    isBlocked = false,
                ),
                DeviceEntity(id = "peer-B", displayName = "Sadia", nickname = "", publicKeyFingerprint = "FP2"),
            ),
            groups = listOf(
                GroupRoomEntity("grp-1", "Team", "phone-1", 600L, false),
                GroupRoomEntity("grp-2", "Study Group", "tablet-2", 700L, true),
            ),
            messages = listOf(
                localMessages.first(),
                MessageEntity(
                    id = "msg-new",
                    conversationId = "grp-2",
                    senderId = "tablet-2",
                    receiverId = "grp-2",
                    content = "Hello from tablet",
                    timestamp = 800L,
                    status = MessageStatus.SENT,
                    sequenceNumber = 1L,
                    isOutgoing = true,
                    mediaPath = "/local/tab/path.jpg",
                ),
            ),
            transcripts = listOf(
                TranscriptEntity(
                    messageId = "msg-existing",
                    transcriptText = null,
                    transcriptLanguage = null,
                    translatedText = "স্থানীয় কথা",
                    translatedFromLang = "en",
                    translatedToLang = "bn",
                    updatedAt = 500L,
                ),
            ),
            calls = emptyList(),
        )

        val plan = SyncMergePlanner.planMerge(
            localDevices = localDevices,
            localGroups = localGroups,
            localMessages = localMessages,
            localTranscripts = localTranscripts,
            localCalls = emptyList(),
            remoteBundle = remoteBundle,
            localDeviceId = "phone-1",
        )

        assertEquals(1, plan.addedDevicesCount)
        assertFalse(plan.mergedDevices.any { it.id == "phone-1" })
        val updatedPeerA = plan.mergedDevices.first { it.id == "peer-A" }
        assertTrue(updatedPeerA.isTrusted)
        assertEquals("Bestie", updatedPeerA.nickname)
        assertEquals(900L, updatedPeerA.lastConnectedAt)

        assertEquals(1, plan.addedGroupsCount)
        assertEquals(1, plan.addedMessagesCount)
        assertNull(plan.newOrUpdatedMessages.first().mediaPath)

        assertEquals(1, plan.updatedTranscriptsCount)
        val mergedTranscript = plan.mergedTranscripts.first()
        assertEquals("Local speech", mergedTranscript.transcriptText)
        assertEquals("স্থানীয় কথা", mergedTranscript.translatedText)
    }
}
