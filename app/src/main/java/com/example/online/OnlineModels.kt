package com.example.online

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

object OnlineConstants {
    const val ADMIN_EMAIL = "armanhatiya24@gmail.com"
    const val PRESENCE_ACTIVE_WINDOW_MS = 90_000L
    const val HEARTBEAT_INTERVAL_MS = 25_000L
    const val ACCOUNT_EXPIRY_MS = 7L * 24L * 60L * 60L * 1000L
    const val DEFAULT_QUEUE_EXPIRY_MINUTES = 10L
    const val DEFAULT_MAX_MESSAGE_LENGTH = 500
    const val SETTINGS_DOC_ID = "global"

    val ALLOWED_REACTIONS = listOf("❤️", "😂", "👍", "😮", "😢", "🔥")

    val REPORT_REASONS = listOf(
        "harassment",
        "spam",
        "inappropriate_content",
        "contact_sharing",
        "other",
    )

    val WOULD_YOU_RATHER_EN = listOf(
        "Travel to the past" to "Travel to the future",
        "Always speak your mind" to "Never speak again",
        "Live by the beach" to "Live in the mountains",
        "Read minds" to "Be invisible",
        "Infinite coffee" to "Infinite sleep",
        "Explore deep ocean" to "Explore outer space",
    )

    val WOULD_YOU_RATHER_BN = listOf(
        "অতীতে ভ্রমণ করতে" to "ভবিষ্যতে ভ্রমণ করতে",
        "সমুদ্রের ধারে থাকতে" to "পাহাড়ে থাকতে",
        "মনের কথা পড়তে পারা" to "অদৃশ্য হতে পারা",
        "গভীর সমুদ্র দেখা" to "মহাকাশ ভ্রমণ করা",
        "সারা জীবন চা/কফি" to "সারা জীবন অতিরিক্ত ঘুম",
        "বই পড়তে ভালোবাসো" to "সিনেমা দেখতে ভালোবাসো",
    )
}

enum class OnlineLanguage(val code: String) {
    EN("en"),
    BN("bn");

    companion object {
        fun fromCode(code: String?): OnlineLanguage =
            entries.firstOrNull { it.code == code } ?: EN
    }
}

@Keep
@IgnoreExtraProperties
data class OnlineUserDoc(
    val userId: String = "",
    val gender: String = "unspecified",
    val nickname: String? = null,
    val ageVerified: Boolean = false,
    val accountStatus: String = "active",
    val authType: String = "account",
    val anonymousAlias: String = "Stranger #0000",
    val createdAt: Timestamp? = null,
    val lastSeen: Timestamp? = null,
    val expiresAt: Timestamp? = null,
    val activeChatId: String = "",
    val isSearching: Boolean = false,
    val warningCount: Int = 0,
    val rulesAccepted: Boolean = false,
) {
    val displayLabel: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: anonymousAlias
}

@Keep
@IgnoreExtraProperties
data class OnlineHistoryDoc(
    val historyId: String = "",
    val chatId: String = "",
    val partnerAlias: String = "",
    val partnerUid: String? = null,
    val partnerGender: String? = null,
    val mood: String = "friendly",
    val lastSnippet: String = "",
    val messageCount: Int = 0,
    val durationSec: Int = 0,
    val vibeTitle: String = "Online Chat",
    val messages: List<String> = emptyList(),
    val endedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PublicProfileDoc(
    val userId: String = "",
    val displayName: String = "",
    val gender: String = "unspecified",
    val accountStatus: String = "active",
    val lastSeen: Timestamp? = null,
    val expiresAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FriendRequestDoc(
    val requestId: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val fromName: String = "",
    val fromGender: String = "unspecified",
    val toName: String = "",
    val toGender: String = "unspecified",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FriendEntryDoc(
    val friendUid: String = "",
    val displayName: String = "",
    val gender: String = "unspecified",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WaitingQueueDoc(
    val userId: String = "",
    val anonymousAlias: String = "",
    val gender: String? = null,
    val joinedAt: Timestamp? = null,
    val status: String = "waiting",
    val expiresAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class OnlineChatDoc(
    val chatId: String = "",
    val participants: List<String> = emptyList(),
    val participantAliases: Map<String, String> = emptyMap(),
    val participantGenders: Map<String, String>? = null,
    val typing: Map<String, Boolean> = emptyMap(),
    val mood: String = "friendly",
    val speedMode: Boolean = false,
    val icebreaker: String = "",
    val status: String = "active",
    val createdAt: Timestamp? = null,
    val lastMessageAt: Timestamp? = null,
    val expiresAt: Timestamp? = null,
    val endedAt: Timestamp? = null,
    val endedBy: String? = null,
    val seenBy: Map<String, Any>? = null,
    val activeGame: Map<String, Any>? = null,
    val participantAuthTypes: Map<String, String>? = null,
    val friendState: Map<String, Any>? = null,
)

data class P2pMediaItem(
    val id: String,
    val senderId: String,
    val fileName: String,
    val mimeType: String,
    val localPath: String,
    val sizeBytes: Long,
    val isImage: Boolean,
    val timestampMs: Long,
)

@Keep
@IgnoreExtraProperties
data class ReplyToPayload(
    val messageId: String = "",
    val senderAlias: String = "",
    val text: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "messageId" to messageId,
        "senderAlias" to senderAlias,
        "text" to text.take(160),
    )
}

@Keep
@IgnoreExtraProperties
data class OnlineMessageDoc(
    val id: String = "",
    val senderId: String = "",
    val senderAlias: String = "",
    val text: String = "",
    val timestamp: Timestamp? = null,
    val moderationStatus: String = "clean",
    val whisper: Boolean? = null,
    val whisperExpired: Boolean? = null,
    val editedAt: Timestamp? = null,
    val reactions: Map<String, String>? = null,
    val replyTo: Map<String, String>? = null,
)

@Keep
@IgnoreExtraProperties
data class CallSignalDoc(
    val id: String = "",
    val type: String = "",
    val senderId: String = "",
    val payload: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ReportDoc(
    val id: String = "",
    val reporterId: String = "",
    val reportedUserId: String = "",
    val chatId: String = "",
    val reason: String = "other",
    val details: String = "",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ModerationEventDoc(
    val id: String = "",
    val userId: String = "",
    val chatId: String = "",
    val type: String = "contact_blocked",
    val reason: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class OnlineSettingsDoc(
    val retentionHours: Int = 168,
    val maxMessageLength: Int = 500,
    val queueExpiryMinutes: Int = 10,
    val rateLimitPerMinute: Int = 30,
    val updatedAt: Timestamp? = null,
    val updatedBy: String = "",
)

@Keep
data class LocalTranscriptMessage(
    val senderId: String,
    val senderAlias: String,
    val text: String,
    val timeMs: Long,
)

@Keep
data class LocalTranscript(
    val chatId: String,
    val partnerAlias: String,
    val partnerUid: String?,
    val endedAtMs: Long,
    val messages: List<LocalTranscriptMessage>,
)

data class OnlineAdminKpis(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val waitingQueueCount: Int = 0,
    val activeChatsCount: Int = 0,
    val pendingReportsCount: Int = 0,
    val moderationEventsCount: Int = 0,
)

enum class OnlineScreenStep {
    HOME,
    SETUP,
    DIRECTORY,
    FRIENDS,
    REQUESTS,
    HISTORY,
    CHAT,
    ADMIN,
}

data class OnlineAudioCallState(
    val status: String = "idle", // idle, connecting, connected, permission_denied, error
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val errorText: String? = null,
    val isDataChannelOpen: Boolean = false,
)

data class OnlineStrings(
    val title: String,
    val subtitle: String,
    val onlineNow: String,
    val startBtn: String,
    val backToNearby: String,
    val setupTitle: String,
    val signInGoogle: String,
    val signedInAs: String,
    val signOut: String,
    val nicknameHint: String,
    val genderLabel: String,
    val genderMale: String,
    val genderFemale: String,
    val genderUnspecified: String,
    val ageConfirm: String,
    val rulesConfirm: String,
    val expiryNotice: String,
    val renewAccount: String,
    val deleteAccount: String,
    val startChat: String,
    val searchingPartner: String,
    val cancelSearch: String,
    val directory: String,
    val friends: String,
    val requests: String,
    val history: String,
    val adminPanel: String,
    val strangerOnline: String,
    val strangerOffline: String,
    val exitBtn: String,
    val nextBtn: String,
    val messageHint: String,
    val partnerLeftTitle: String,
    val partnerLeftBody: String,
    val findNext: String,
    val backToSetup: String,
    val miniGame: String,
    val report: String,
    val block: String,
    val addFriend: String,
    val micPermissionDenied: String,
    val retryMic: String,
    val typing: String,
    val whisper: String,
    val friendMilestone: String,
) {
    companion object {
        fun forLang(lang: OnlineLanguage): OnlineStrings = when (lang) {
            OnlineLanguage.EN -> OnlineStrings(
                title = "Online Mode",
                subtitle = "Instant 1-to-1 voice & text chat worldwide",
                onlineNow = "online now",
                startBtn = "Start",
                backToNearby = "Nearby (Offline)",
                setupTitle = "Set up Online Chat",
                signInGoogle = "Continue with Google",
                signedInAs = "Signed in as",
                signOut = "Sign out",
                nicknameHint = "Optional nickname (max 24)",
                genderLabel = "Gender (optional)",
                genderMale = "Male",
                genderFemale = "Female",
                genderUnspecified = "Unspecified",
                ageConfirm = "I confirm I am 18 years or older",
                rulesConfirm = "I accept the safety rules (no links, numbers, or abuse)",
                expiryNotice = "Non-admin accounts expire automatically every 7 days.",
                renewAccount = "Renew 7 Days",
                deleteAccount = "Delete Account",
                startChat = "Start Chat",
                searchingPartner = "Finding an online partner...",
                cancelSearch = "Cancel",
                directory = "Directory",
                friends = "Friends",
                requests = "Requests",
                history = "History",
                adminPanel = "Admin",
                strangerOnline = "Stranger Online",
                strangerOffline = "Offline",
                exitBtn = "Exit",
                nextBtn = "Next",
                messageHint = "Type a message...",
                partnerLeftTitle = "Partner Left",
                partnerLeftBody = "Your chat partner has disconnected or left the room.",
                findNext = "Find Next",
                backToSetup = "Back to Setup",
                miniGame = "Would You Rather",
                report = "Report",
                block = "Block",
                addFriend = "Add Friend",
                micPermissionDenied = "Mic permission denied. Text chat still works.",
                retryMic = "Retry Mic",
                typing = "typing...",
                whisper = "Whisper",
                friendMilestone = "Great conversation! Want to send a Friend Request?",
            )
            OnlineLanguage.BN -> OnlineStrings(
                title = "অনলাইন মোড",
                subtitle = "বিশ্বজুড়ে তাৎক্ষণিক ১-টু-১ অডিও ও টেক্সট চ্যাট",
                onlineNow = "জন অনলাইনে আছেন",
                startBtn = "শুরু করুন",
                backToNearby = "অফলাইন (Nearby)",
                setupTitle = "অনলাইন চ্যাট সেটআপ",
                signInGoogle = "Google দিয়ে সাইন-ইন করুন",
                signedInAs = "সাইন-ইন করা আছে",
                signOut = "সাইন আউট",
                nicknameHint = "ঐচ্ছিক ডাকনাম (সর্বোচ্চ ২৪ অক্ষর)",
                genderLabel = "লিঙ্গ (ঐচ্ছিক)",
                genderMale = "পুরুষ",
                genderFemale = "নারী",
                genderUnspecified = "প্রকাশ করতে চাই না",
                ageConfirm = "আমার বয়স ১৮ বছর বা তার বেশি",
                rulesConfirm = "আমি সেফটি নিয়ম মেনে চলব (কোনো লিংক, নম্বর বা গালি নয়)",
                expiryNotice = "নন-অ্যাডমিন একাউন্ট প্রতি ৭ দিন পর স্বয়ংক্রিয়ভাবে মেয়াদোত্তীর্ণ হয়।",
                renewAccount = "৭ দিন রিনিউ",
                deleteAccount = "একাউন্ট ডিলিট",
                startChat = "চ্যাট শুরু করুন",
                searchingPartner = "অনলাইন পার্টনার খোঁজা হচ্ছে...",
                cancelSearch = "বাতিল",
                directory = "ডিরেক্টরি",
                friends = "বন্ধু",
                requests = "রিকোয়েস্ট",
                history = "হিস্ট্রি",
                adminPanel = "অ্যাডমিন",
                strangerOnline = "Stranger Online",
                strangerOffline = "Offline",
                exitBtn = "বের হন",
                nextBtn = "পরবর্তী",
                messageHint = "মেসেজ লিখুন...",
                partnerLeftTitle = "পার্টনার চলে গেছেন",
                partnerLeftBody = "আপনার চ্যাট পার্টনার ডিসকানেক্ট হয়েছেন বা রুম ছেড়ে গেছেন।",
                findNext = "পরবর্তী খুঁজুন",
                backToSetup = "সেটআপে ফিরুন",
                miniGame = "Would You Rather",
                report = "রিপোর্ট",
                block = "ব্লক",
                addFriend = "বন্ধু করুন",
                micPermissionDenied = "মাইক অনুমতি দেওয়া হয়নি। টেক্সট চ্যাট চলবে।",
                retryMic = "আবার চেষ্টা",
                typing = "টাইপ করছেন...",
                whisper = "হুইস্পার",
                friendMilestone = "দারুণ আড্ডা হচ্ছে! ফ্রেন্ড রিকোয়েস্ট পাঠাতে চান?",
            )
        }
    }
}
