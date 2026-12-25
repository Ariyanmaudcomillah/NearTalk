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
import com.example.data.repository.AppThemeMode
import com.example.data.repository.ChatWallpaper
import com.example.data.repository.UserProfile
import com.example.util.AppLanguage
import com.example.util.BackupCryptoUtils
import com.example.util.NearTalkBackupPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupCryptoTest {
    private fun samplePayload(): NearTalkBackupPayload = NearTalkBackupPayload(
        exportedAt = 987_654_321L,
        profile = UserProfile(
            deviceId = "dev-local-1",
            displayName = "আরিয়ান",
            deviceNickname = "Pixel",
            appLanguage = AppLanguage.BENGALI,
            themeMode = AppThemeMode.DARK,
            chatWallpaper = ChatWallpaper.MIDNIGHT,
            autoAcceptFindRequests = true,
            conversationDisappearTimers = mapOf("group:g-1" to 86400L),
        ),
        devices = listOf(
            DeviceEntity(
                id = "peer-1",
                displayName = "Rafiq",
                nickname = "Rafi",
                publicKeyFingerprint = "FP-11",
                bluetoothAddress = null,
                lastConnectedAt = 50_000L,
                isTrusted = true,
                isBlocked = false,
            ),
        ),
        groups = listOf(
            GroupRoomEntity("g-1", "Study Mesh", "dev-local-1", 10_000L, isMeshPublic = false),
            GroupRoomEntity("mesh_public", "Nearby Mesh Room", "system", 1_000L, isMeshPublic = true),
        ),
        messages = listOf(
            MessageEntity(
                id = "m-1",
                conversationId = "group:g-1",
                senderId = "dev-local-1",
                receiverId = "group:g-1",
                content = "Assalamu Alaikum",
                timestamp = 20_000L,
                status = MessageStatus.DELIVERED,
                sequenceNumber = 1L,
                isOutgoing = true,
                messageType = MessageContentType.VOICE_NOTE,
            ),
        ),
        calls = listOf(
            CallHistoryEntity("c-1", "peer-1", "Rafiq", CallType.OUTGOING, 30_000L, 35_000L, 5L, CallHistoryStatus.COMPLETED),
        ),
        transcripts = listOf(
            TranscriptEntity(
                messageId = "m-1",
                transcriptText = "Assalamu Alaikum everyone",
                transcriptLanguage = "bn",
                translatedText = "Peace be upon everyone",
                translatedFromLang = "bn",
                translatedToLang = "en",
                updatedAt = 40_000L,
            ),
        ),
    )

    @Test
    fun ntbk2_encrypt_inspect_and_decrypt_preservesGroupsTranscriptsAndSettings() {
        val payload = samplePayload()
        val encrypted = BackupCryptoUtils.encryptBackup(payload, "strongPass99")

        val summary = BackupCryptoUtils.inspectBackup(encrypted, "strongPass99")
        assertEquals(2, summary.formatVersion)
        assertEquals("আরিয়ান", summary.accountName)
        assertEquals(1, summary.devicesCount)
        assertEquals(2, summary.groupsCount)
        assertEquals(1, summary.messagesCount)
        assertEquals(1, summary.transcriptsCount)
        assertEquals(1, summary.callsCount)

        val restored = BackupCryptoUtils.decryptBackup(encrypted, "strongPass99")
        assertEquals(payload.groups, restored.groups)
        assertEquals(payload.transcripts, restored.transcripts)
        assertEquals(true, restored.profile.autoAcceptFindRequests)
        assertEquals(86400L, restored.profile.conversationDisappearTimers["group:g-1"])
    }

    @Test
    fun ntbk1_legacyArchive_remainsDecryptableAndInspectable() {
        val payload = samplePayload().copy(transcripts = emptyList())
        val v1Encrypted = BackupCryptoUtils.encryptLegacyV1ForTest(payload, "legacyPass")

        val summary = BackupCryptoUtils.inspectBackup(v1Encrypted, "legacyPass")
        assertEquals(1, summary.formatVersion)
        assertEquals(2, summary.groupsCount)
        assertEquals(0, summary.transcriptsCount)

        val restored = BackupCryptoUtils.decryptBackup(v1Encrypted, "legacyPass")
        assertEquals(payload.groups, restored.groups)
        assertTrue(restored.transcripts.isEmpty())
    }
}
