package com.example.online

import android.content.Context
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID
import kotlin.random.Random

class OnlineRepository(private val context: Context) {

    val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }

    private val usersCol get() = db.collection("users")
    private val publicProfilesCol get() = db.collection("publicProfiles")
    private val friendRequestsCol get() = db.collection("friendRequests")
    private val friendsCol get() = db.collection("friends")
    private val waitingQueueCol get() = db.collection("waitingQueue")
    private val chatsCol get() = db.collection("chats")
    private val reportsCol get() = db.collection("reports")
    private val blocksCol get() = db.collection("blocks")
    private val moderationCol get() = db.collection("moderationEvents")
    private val adminsCol get() = db.collection("admins")
    private val settingsCol get() = db.collection("settings")

    private val tsBehavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    fun generateAlias(): String = "Stranger #${Random.nextInt(1000, 10000)}"

    private fun sevenDaysFromNow(): Timestamp =
        Timestamp(Date(System.currentTimeMillis() + OnlineConstants.ACCOUNT_EXPIRY_MS))

    suspend fun isUserAdmin(uid: String, email: String?, emailVerified: Boolean): Boolean {
        if (emailVerified && email.equals(OnlineConstants.ADMIN_EMAIL, ignoreCase = true)) {
            return true
        }
        return try {
            adminsCol.document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    fun observeOnlineCount(): Flow<Int> = callbackFlow {
        val cutoff = Timestamp(Date(System.currentTimeMillis() - OnlineConstants.PRESENCE_ACTIVE_WINDOW_MS))
        val listener = publicProfilesCol
            .whereGreaterThanOrEqualTo("lastSeen", cutoff)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "publicProfiles")
                    trySend(0)
                    return@addSnapshotListener
                }
                val nowMs = System.currentTimeMillis()
                val active = snap?.documents?.count { doc ->
                    val last = doc.getTimestamp("lastSeen", tsBehavior)?.toDate()?.time ?: 0L
                    val status = doc.getString("accountStatus") ?: "active"
                    status == "active" && (nowMs - last) <= OnlineConstants.PRESENCE_ACTIVE_WINDOW_MS
                } ?: 0
                trySend(active)
            }
        awaitClose { listener.remove() }
    }

    fun observeUser(uid: String): Flow<OnlineUserDoc?> = callbackFlow {
        val listener = usersCol.document(uid).addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.GET, "users/$uid")
                close(err)
                return@addSnapshotListener
            }
            if (snap == null || !snap.exists()) {
                trySend(null)
            } else {
                trySend(snap.toOnlineUser(tsBehavior))
            }
        }
        awaitClose { listener.remove() }
    }

    suspend fun fetchUser(uid: String): Result<OnlineUserDoc?> = try {
        val snap = usersCol.document(uid).get().await()
        Result.success(if (snap.exists()) snap.toOnlineUser(tsBehavior) else null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "users/$uid")
        Result.failure(e)
    }

    suspend fun upsertUserProfile(
        uid: String,
        nickname: String?,
        gender: String,
        isAdmin: Boolean,
        existing: OnlineUserDoc?,
        authType: String = "account",
    ): Result<OnlineUserDoc> = try {
        val safeAuthType = if (authType == "guest" && !isAdmin) "guest" else "account"
        val cleanNick = nickname?.trim()?.take(24)?.takeIf { it.isNotBlank() }
        val alias = existing?.anonymousAlias?.takeIf { it.isNotBlank() } ?: generateAlias()
        val expiresAt = if (isAdmin) null else sevenDaysFromNow()
        val safeGender = gender.takeIf { it in listOf("male", "female", "unspecified") } ?: "unspecified"

        if (existing == null) {
            val payload = hashMapOf<String, Any?>(
                "userId" to uid,
                "gender" to safeGender,
                "nickname" to cleanNick,
                "ageVerified" to true,
                "accountStatus" to "active",
                "authType" to safeAuthType,
                "anonymousAlias" to alias,
                "createdAt" to FieldValue.serverTimestamp(),
                "lastSeen" to FieldValue.serverTimestamp(),
                "expiresAt" to expiresAt,
                "activeChatId" to "",
                "isSearching" to false,
                "warningCount" to 0,
                "rulesAccepted" to true,
            ).filterValues { it != null }
            usersCol.document(uid).set(payload).await()
        } else {
            val update = hashMapOf<String, Any?>(
                "gender" to safeGender,
                "nickname" to cleanNick,
                "anonymousAlias" to alias,
                "ageVerified" to true,
                "rulesAccepted" to true,
                "authType" to safeAuthType,
                "lastSeen" to FieldValue.serverTimestamp(),
                "expiresAt" to expiresAt,
            ).filterValues { it != null }
            usersCol.document(uid).update(update).await()
        }

        // Mirror zero-PII public profile for Directory & live online counter (account mode only)
        val displayName = (cleanNick ?: alias).take(24)
        val pubPayload = hashMapOf<String, Any?>(
            "userId" to uid,
            "displayName" to displayName,
            "gender" to safeGender,
            "accountStatus" to (existing?.accountStatus ?: "active"),
            "lastSeen" to FieldValue.serverTimestamp(),
            "expiresAt" to expiresAt,
        ).filterValues { it != null }
        if (safeAuthType == "account") {
            publicProfilesCol.document(uid).set(pubPayload, SetOptions.merge()).await()
        }

        val saved = usersCol.document(uid).get().await().toOnlineUser(tsBehavior)
        Result.success(saved)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/$uid")
        Result.failure(e)
    }

    suspend fun upgradeGuestToAccount(
        user: OnlineUserDoc,
        isAdmin: Boolean,
    ): Result<OnlineUserDoc> = upsertUserProfile(
        uid = user.userId,
        nickname = user.nickname,
        gender = user.gender,
        isAdmin = isAdmin,
        existing = user,
        authType = "account",
    )

    suspend fun renewAccountExpiry(uid: String): Result<Unit> = try {
        val newExpiry = sevenDaysFromNow()
        usersCol.document(uid).update(
            mapOf("expiresAt" to newExpiry, "lastSeen" to FieldValue.serverTimestamp()),
        ).await()
        runCatching {
            publicProfilesCol.document(uid).update(
                mapOf("expiresAt" to newExpiry, "lastSeen" to FieldValue.serverTimestamp()),
            ).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
        Result.failure(e)
    }

    suspend fun sendHeartbeat(uid: String) {
        try {
            usersCol.document(uid).update("lastSeen", FieldValue.serverTimestamp()).await()
            publicProfilesCol.document(uid).update("lastSeen", FieldValue.serverTimestamp()).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Silent best-effort heartbeat
        }
    }

    suspend fun removePresenceOnLeave(uid: String) {
        runCatching {
            waitingQueueCol.document(uid).delete().await()
        }
    }

    suspend fun deleteAccountData(uid: String): Result<Unit> = try {
        // Delete history subcollection docs first
        val histDocs = usersCol.document(uid).collection("history").get().await().documents
        histDocs.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
        runCatching { waitingQueueCol.document(uid).delete().await() }
        runCatching { publicProfilesCol.document(uid).delete().await() }
        usersCol.document(uid).delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "users/$uid")
        Result.failure(e)
    }

    suspend fun verifyActiveChatOrClear(uid: String, chatId: String): Boolean {
        if (chatId.isBlank()) return false
        return try {
            val snap = chatsCol.document(chatId).get().await()
            val active = snap.exists() && snap.getString("status") == "active"
            if (!active) {
                usersCol.document(uid).update(
                    mapOf(
                        "activeChatId" to "",
                        "isSearching" to false,
                        "lastSeen" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            active
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            runCatching {
                usersCol.document(uid).update(
                    mapOf(
                        "activeChatId" to "",
                        "isSearching" to false,
                        "lastSeen" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            false
        }
    }

    suspend fun getBlockedUserIds(uid: String): Set<String> = try {
        blocksCol.document(uid).collection("blockedUsers").get().await()
            .documents.map { it.id }.toSet()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptySet()
    }

    suspend fun enterQueueAndTryMatch(user: OnlineUserDoc): Result<String?> {
        return try {
        val uid = user.userId
        val queueExpiry = Timestamp(Date(System.currentTimeMillis() + OnlineConstants.DEFAULT_QUEUE_EXPIRY_MINUTES * 60_000L))
        val myBlocked = getBlockedUserIds(uid)

        // Update my user state to searching
        usersCol.document(uid).update(
            mapOf(
                "isSearching" to true,
                "activeChatId" to "",
                "lastSeen" to FieldValue.serverTimestamp(),
            ),
        ).await()

        // Put myself in waitingQueue
        val myEntry = hashMapOf<String, Any?>(
            "userId" to uid,
            "anonymousAlias" to user.displayLabel,
            "gender" to user.gender,
            "joinedAt" to FieldValue.serverTimestamp(),
            "status" to "waiting",
            "expiresAt" to queueExpiry,
        ).filterValues { it != null }
        waitingQueueCol.document(uid).set(myEntry).await()

        // Look for an eligible waiting candidate
        val candidates = waitingQueueCol
            .whereEqualTo("status", "waiting")
            .limit(20)
            .get()
            .await()
            .documents
            .filter { doc ->
                val cid = doc.id
                val exp = doc.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
                cid != uid && cid !in myBlocked && exp > System.currentTimeMillis()
            }

        for (candidate in candidates) {
            val partnerUid = candidate.id
            val newChatId = "chat_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            val matched = try {
                db.runTransaction { tx ->
                    val partnerQRef = waitingQueueCol.document(partnerUid)
                    val myQRef = waitingQueueCol.document(uid)
                    val partnerSnap = tx.get(partnerQRef)
                    val mySnap = tx.get(myQRef)

                    val partnerOk = partnerSnap.exists() &&
                        partnerSnap.getString("status") == "waiting" &&
                        (partnerSnap.getTimestamp("expiresAt")?.toDate()?.time ?: 0L) > System.currentTimeMillis()
                    val myOk = mySnap.exists() && mySnap.getString("status") == "waiting"

                    if (!partnerOk || !myOk) return@runTransaction null

                    val partnerAlias = partnerSnap.getString("anonymousAlias") ?: "Stranger"
                    val partnerGender = partnerSnap.getString("gender") ?: "unspecified"
                    val chatExpires = Timestamp(Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L))

                    // Flip partner status only (exact match for firestore.rules)
                    tx.update(partnerQRef, "status", "matched")
                    tx.update(myQRef, "status", "matched")

                    val chatPayload = hashMapOf<String, Any>(
                        "chatId" to newChatId,
                        "participants" to listOf(uid, partnerUid),
                        "participantAliases" to mapOf(uid to user.displayLabel, partnerUid to partnerAlias),
                        "participantGenders" to mapOf(uid to user.gender, partnerUid to partnerGender),
                        "participantAuthTypes" to mapOf(uid to user.authType, partnerUid to "unknown"),
                        "typing" to mapOf(uid to false, partnerUid to false),
                        "mood" to "friendly",
                        "speedMode" to false,
                        "icebreaker" to "",
                        "status" to "active",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to chatExpires,
                    )
                    tx.set(chatsCol.document(newChatId), chatPayload)
                    tx.update(
                        usersCol.document(uid),
                        mapOf(
                            "activeChatId" to newChatId,
                            "isSearching" to false,
                            "lastSeen" to FieldValue.serverTimestamp(),
                        ),
                    )
                    newChatId
                }.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (matched != null) {
                return Result.success(matched)
            }
        }
        Result.success(null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "waitingQueue/${user.userId}")
        Result.failure(e)
    }
    }

    fun observeIncomingMatchChat(uid: String): Flow<String?> = callbackFlow {
        val listener = chatsCol
            .whereArrayContains("participants", uid)
            .whereEqualTo("status", "active")
            .limit(5)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "chats")
                    return@addSnapshotListener
                }
                val newestActive = snap?.documents
                    ?.maxByOrNull { it.getTimestamp("createdAt", tsBehavior)?.toDate()?.time ?: 0L }
                trySend(newestActive?.id)
            }
        awaitClose { listener.remove() }
    }

    suspend fun cancelQueueSearch(uid: String) {
        runCatching { waitingQueueCol.document(uid).update("status", "cancelled").await() }
        runCatching { waitingQueueCol.document(uid).delete().await() }
        runCatching {
            usersCol.document(uid).update(
                mapOf("isSearching" to false, "lastSeen" to FieldValue.serverTimestamp()),
            ).await()
        }
    }

    suspend fun createDirectFriendChat(
        me: OnlineUserDoc,
        friend: FriendEntryDoc,
    ): Result<String> = try {
        val chatId = "chat_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val chatExpires = Timestamp(Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
        val payload = hashMapOf<String, Any>(
            "chatId" to chatId,
            "participants" to listOf(me.userId, friend.friendUid),
            "participantAliases" to mapOf(me.userId to me.displayLabel, friend.friendUid to friend.displayName),
            "participantGenders" to mapOf(me.userId to me.gender, friend.friendUid to friend.gender),
            "participantAuthTypes" to mapOf(me.userId to "account", friend.friendUid to "account"),
            "friendState" to mapOf("status" to "accepted", "fromUid" to me.userId),
            "typing" to mapOf(me.userId to false, friend.friendUid to false),
            "mood" to "friendly",
            "speedMode" to false,
            "icebreaker" to "",
            "status" to "active",
            "createdAt" to FieldValue.serverTimestamp(),
            "lastMessageAt" to FieldValue.serverTimestamp(),
            "expiresAt" to chatExpires,
        )
        chatsCol.document(chatId).set(payload).await()
        usersCol.document(me.userId).update(
            mapOf("activeChatId" to chatId, "isSearching" to false, "lastSeen" to FieldValue.serverTimestamp()),
        ).await()
        Result.success(chatId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "chats")
        Result.failure(e)
    }

    fun observeChat(chatId: String): Flow<OnlineChatDoc?> = callbackFlow {
        val listener = chatsCol.document(chatId).addSnapshotListener { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.GET, "chats/$chatId")
                trySend(null)
                return@addSnapshotListener
            }
            if (snap == null || !snap.exists()) {
                trySend(null)
            } else {
                trySend(snap.toOnlineChat(tsBehavior))
            }
        }
        awaitClose { listener.remove() }
    }

    fun observeMessages(chatId: String): Flow<List<OnlineMessageDoc>> = callbackFlow {
        val listener = chatsCol.document(chatId).collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limitToLast(150)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "chats/$chatId/messages")
                    return@addSnapshotListener
                }
                val list = snap?.documents?.map { it.toOnlineMessage(tsBehavior) } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendMessage(
        chatId: String,
        me: OnlineUserDoc,
        rawText: String,
        whisper: Boolean,
        replyTo: ReplyToPayload?,
    ): Result<Unit> {
        return try {
        val trimmed = rawText.trim().take(OnlineConstants.DEFAULT_MAX_MESSAGE_LENGTH)
        require(trimmed.isNotEmpty()) { "Message cannot be empty" }

        // Confirm parent chat is still active
        val chatSnap = chatsCol.document(chatId).get().await()
        if (!chatSnap.exists() || chatSnap.getString("status") != "active") {
            return Result.failure(IllegalStateException("CHAT_ENDED"))
        }

        val msgRef = chatsCol.document(chatId).collection("messages").document()
        val payload = hashMapOf<String, Any?>(
            "senderId" to me.userId,
            "senderAlias" to me.displayLabel,
            "text" to trimmed,
            "timestamp" to FieldValue.serverTimestamp(),
            "moderationStatus" to "clean",
            "whisper" to if (whisper) true else null,
            "whisperExpired" to if (whisper) false else null,
            "replyTo" to replyTo?.toMap(),
        ).filterValues { it != null }
        msgRef.set(payload).await()
        chatsCol.document(chatId).update("lastMessageAt", FieldValue.serverTimestamp()).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "chats/$chatId/messages")
        Result.failure(e)
    }
    }

    suspend fun logModerationViolation(
        uid: String,
        chatId: String,
        violationType: String,
        reason: String,
        currentWarningCount: Int,
    ) {
        runCatching {
            val event = mapOf(
                "userId" to uid,
                "chatId" to chatId,
                "type" to violationType,
                "reason" to reason.take(200),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            moderationCol.document().set(event).await()
            usersCol.document(uid).update(
                mapOf(
                    "warningCount" to (currentWarningCount + 1).coerceAtMost(1000),
                    "lastSeen" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }

    suspend fun toggleReaction(chatId: String, messageId: String, uid: String, emoji: String, currentReactions: Map<String, String>?) {
        runCatching {
            val updated = (currentReactions ?: emptyMap()).toMutableMap()
            if (updated[uid] == emoji) updated.remove(uid) else updated[uid] = emoji
            chatsCol.document(chatId).collection("messages").document(messageId)
                .update("reactions", updated.entries.take(4).associate { it.key to it.value }).await()
        }
    }

    suspend fun editMessage(chatId: String, messageId: String, newText: String): Result<Unit> = try {
        val clean = newText.trim().take(500)
        chatsCol.document(chatId).collection("messages").document(messageId).update(
            mapOf("text" to clean, "editedAt" to FieldValue.serverTimestamp()),
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
        Result.failure(e)
    }

    suspend fun deleteMessage(chatId: String, messageId: String): Result<Unit> = try {
        chatsCol.document(chatId).collection("messages").document(messageId).delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "chats/$chatId/messages/$messageId")
        Result.failure(e)
    }

    suspend fun markWhisperExpired(chatId: String, messageId: String) {
        runCatching {
            chatsCol.document(chatId).collection("messages").document(messageId)
                .update("whisperExpired", true).await()
        }
    }

    suspend fun setTyping(chatId: String, uid: String, isTyping: Boolean) {
        runCatching {
            chatsCol.document(chatId).update("typing.$uid", isTyping).await()
        }
    }

    suspend fun markSeen(chatId: String, uid: String) {
        runCatching {
            chatsCol.document(chatId).update("seenBy.$uid", FieldValue.serverTimestamp()).await()
        }
    }

    suspend fun setActiveGame(chatId: String, game: Map<String, Any>?) {
        runCatching {
            chatsCol.document(chatId).update("activeGame", game).await()
        }
    }

    suspend fun updateChatParticipantAuthType(chatId: String, uid: String, authType: String) {
        runCatching {
            chatsCol.document(chatId).update("participantAuthTypes.$uid", authType).await()
        }
    }

    suspend fun sendInChatFriendRequest(
        chatId: String,
        me: OnlineUserDoc,
    ): Result<Unit> = try {
        val state = mapOf(
            "status" to "pending",
            "fromUid" to me.userId,
            "fromName" to me.displayLabel.take(24),
            "fromGender" to me.gender,
            "fromAuthType" to me.authType,
        )
        chatsCol.document(chatId).update("friendState", state).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
        Result.failure(e)
    }

    suspend fun acceptInChatFriendRequest(
        chatId: String,
        me: OnlineUserDoc,
        partnerUid: String,
        partnerName: String,
        partnerGender: String,
    ): Result<Unit> = try {
        val safePartnerGender = partnerGender.takeIf { it in listOf("male", "female", "unspecified") } ?: "unspecified"
        // Write mutual entries in /friends/{uid}/list/{friendUid}
        friendsCol.document(me.userId).collection("list").document(partnerUid).set(
            mapOf(
                "friendUid" to partnerUid,
                "displayName" to partnerName.take(24).ifBlank { "Friend" },
                "gender" to safePartnerGender,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        friendsCol.document(partnerUid).collection("list").document(me.userId).set(
            mapOf(
                "friendUid" to me.userId,
                "displayName" to me.displayLabel.take(24),
                "gender" to me.gender,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        chatsCol.document(chatId).update(
            "friendState",
            mapOf("status" to "accepted", "fromUid" to partnerUid),
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
        Result.failure(e)
    }

    suspend fun declineInChatFriendRequest(chatId: String) {
        runCatching {
            chatsCol.document(chatId).update("friendState", null).await()
        }
    }

    suspend fun endChat(chatId: String, uid: String): Result<Unit> = try {
        val snap = chatsCol.document(chatId).get().await()
        if (snap.exists() && snap.getString("status") == "active") {
            chatsCol.document(chatId).update(
                mapOf(
                    "status" to "ended",
                    "endedAt" to FieldValue.serverTimestamp(),
                    "endedBy" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        usersCol.document(uid).update(
            mapOf("activeChatId" to "", "isSearching" to false, "lastSeen" to FieldValue.serverTimestamp()),
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
        Result.failure(e)
    }

    suspend fun saveHistorySummary(
        uid: String,
        chatId: String,
        partnerAlias: String,
        partnerUid: String?,
        partnerGender: String?,
        lastSnippet: String,
        messageCount: Int,
        durationSec: Int,
    ) {
        runCatching {
            val histId = "hist_${chatId.take(48)}"
            val payload = hashMapOf<String, Any?>(
                "historyId" to histId,
                "chatId" to chatId,
                "partnerAlias" to partnerAlias.take(40),
                "partnerUid" to partnerUid,
                "partnerGender" to partnerGender?.takeIf { it in listOf("male", "female", "unspecified") },
                "mood" to "friendly",
                "lastSnippet" to lastSnippet.take(160),
                "messageCount" to messageCount.coerceIn(0, 500),
                "durationSec" to durationSec.coerceIn(0, 86400),
                "vibeTitle" to "Online Chat",
                "messages" to emptyList<String>(),
                "endedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            usersCol.document(uid).collection("history").document(histId).set(payload).await()
        }
    }

    fun observeHistory(uid: String): Flow<List<OnlineHistoryDoc>> = callbackFlow {
        val listener = usersCol.document(uid).collection("history")
            .orderBy("endedAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "users/$uid/history")
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(OnlineHistoryDoc::class.java) } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    // Call signaling
    fun observeCallSignals(chatId: String): Flow<List<CallSignalDoc>> = callbackFlow {
        val listener = chatsCol.document(chatId).collection("callSignals")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "chats/$chatId/callSignals")
                    return@addSnapshotListener
                }
                val signals = snap?.documents?.map { doc ->
                    CallSignalDoc(
                        id = doc.id,
                        type = doc.getString("type").orEmpty(),
                        senderId = doc.getString("senderId").orEmpty(),
                        payload = doc.getString("payload").orEmpty(),
                        createdAt = doc.getTimestamp("createdAt", tsBehavior),
                    )
                } ?: emptyList()
                trySend(signals)
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendCallSignal(chatId: String, senderId: String, type: String, payload: String): Result<Unit> = try {
        val data = mapOf(
            "type" to type,
            "senderId" to senderId,
            "payload" to payload.take(16000),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        chatsCol.document(chatId).collection("callSignals").document().set(data).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "chats/$chatId/callSignals")
        Result.failure(e)
    }

    suspend fun deleteCallSignals(chatId: String) {
        runCatching {
            val docs = chatsCol.document(chatId).collection("callSignals").get().await().documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
    }

    // Reports & Blocks
    suspend fun submitReport(
        reporterId: String,
        reportedUserId: String,
        chatId: String,
        reason: String,
        details: String,
    ): Result<Unit> = try {
        val data = mapOf(
            "reporterId" to reporterId,
            "reportedUserId" to reportedUserId,
            "chatId" to chatId,
            "reason" to reason.takeIf { it in OnlineConstants.REPORT_REASONS }.orEmpty().ifBlank { "other" },
            "details" to details.trim().take(400),
            "status" to "pending",
            "createdAt" to FieldValue.serverTimestamp(),
        )
        reportsCol.document().set(data).await()
        moderationCol.document().set(
            mapOf(
                "userId" to reporterId,
                "chatId" to chatId,
                "type" to "report_filed",
                "reason" to "Reported $reportedUserId ($reason)".take(200),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "reports")
        Result.failure(e)
    }

    suspend fun blockUser(myUid: String, targetUid: String): Result<Unit> = try {
        blocksCol.document(myUid).collection("blockedUsers").document(targetUid).set(
            mapOf(
                "blockedUserId" to targetUid,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "blocks/$myUid/blockedUsers/$targetUid")
        Result.failure(e)
    }

    // Directory, Friend Requests & Friends
    fun observeDirectory(myUid: String): Flow<List<PublicProfileDoc>> = callbackFlow {
        val listener = publicProfilesCol
            .orderBy("lastSeen", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "publicProfiles")
                    return@addSnapshotListener
                }
                val list = snap?.documents
                    ?.mapNotNull { doc ->
                        val p = doc.toPublicProfile(tsBehavior)
                        if (p.userId == myUid || p.accountStatus != "active") null else p
                    } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    fun observeFriendRequests(myUid: String): Flow<List<FriendRequestDoc>> = callbackFlow {
        val incomingListener = friendRequestsCol
            .whereEqualTo("toUid", myUid)
            .whereEqualTo("status", "pending")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "friendRequests")
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(FriendRequestDoc::class.java) } ?: emptyList()
                trySend(list)
            }
        awaitClose { incomingListener.remove() }
    }

    fun observeFriends(myUid: String): Flow<List<FriendEntryDoc>> = callbackFlow {
        val listener = friendsCol.document(myUid).collection("list")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "friends/$myUid/list")
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(FriendEntryDoc::class.java) } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendFriendRequest(
        me: OnlineUserDoc,
        toUid: String,
        toName: String,
        toGender: String,
    ): Result<Unit> = try {
        val reqId = "fr_${me.userId.take(12)}_${toUid.take(12)}_${System.currentTimeMillis()}"
        val payload = mapOf(
            "requestId" to reqId,
            "fromUid" to me.userId,
            "toUid" to toUid,
            "fromName" to me.displayLabel.take(24),
            "fromGender" to me.gender,
            "toName" to toName.take(24),
            "toGender" to toGender.takeIf { it in listOf("male", "female", "unspecified") }.orEmpty().ifBlank { "unspecified" },
            "status" to "pending",
            "createdAt" to FieldValue.serverTimestamp(),
        )
        friendRequestsCol.document(reqId).set(payload).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "friendRequests")
        Result.failure(e)
    }

    suspend fun respondFriendRequest(req: FriendRequestDoc, accept: Boolean): Result<Unit> = try {
        val newStatus = if (accept) "accepted" else "declined"
        friendRequestsCol.document(req.requestId).update("status", newStatus).await()
        if (accept) {
            friendsCol.document(req.toUid).collection("list").document(req.fromUid).set(
                mapOf(
                    "friendUid" to req.fromUid,
                    "displayName" to req.fromName.take(24),
                    "gender" to req.fromGender,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            friendsCol.document(req.fromUid).collection("list").document(req.toUid).set(
                mapOf(
                    "friendUid" to req.toUid,
                    "displayName" to req.toName.take(24),
                    "gender" to req.toGender,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "friendRequests/${req.requestId}")
        Result.failure(e)
    }
}

internal fun DocumentSnapshot.toOnlineUser(behavior: DocumentSnapshot.ServerTimestampBehavior): OnlineUserDoc =
    OnlineUserDoc(
        userId = getString("userId") ?: id,
        gender = getString("gender") ?: "unspecified",
        nickname = getString("nickname"),
        ageVerified = getBoolean("ageVerified") ?: false,
        accountStatus = getString("accountStatus") ?: "active",
        authType = getString("authType") ?: "account",
        anonymousAlias = getString("anonymousAlias") ?: "Stranger #0000",
        createdAt = getTimestamp("createdAt", behavior),
        lastSeen = getTimestamp("lastSeen", behavior),
        expiresAt = getTimestamp("expiresAt", behavior),
        activeChatId = getString("activeChatId").orEmpty(),
        isSearching = getBoolean("isSearching") ?: false,
        warningCount = (getLong("warningCount") ?: 0L).toInt(),
        rulesAccepted = getBoolean("rulesAccepted") ?: false,
    )

private fun DocumentSnapshot.toPublicProfile(behavior: DocumentSnapshot.ServerTimestampBehavior): PublicProfileDoc =
    PublicProfileDoc(
        userId = getString("userId") ?: id,
        displayName = getString("displayName") ?: "User",
        gender = getString("gender") ?: "unspecified",
        accountStatus = getString("accountStatus") ?: "active",
        lastSeen = getTimestamp("lastSeen", behavior),
        expiresAt = getTimestamp("expiresAt", behavior),
    )

@Suppress("UNCHECKED_CAST")
private fun DocumentSnapshot.toOnlineChat(behavior: DocumentSnapshot.ServerTimestampBehavior): OnlineChatDoc =
    OnlineChatDoc(
        chatId = getString("chatId") ?: id,
        participants = (get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
        participantAliases = (get("participantAliases") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap() ?: emptyMap(),
        participantGenders = (get("participantGenders") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap(),
        typing = (get("typing") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> if (k is String && v is Boolean) k to v else null }?.toMap() ?: emptyMap(),
        mood = getString("mood") ?: "friendly",
        speedMode = getBoolean("speedMode") ?: false,
        icebreaker = getString("icebreaker").orEmpty(),
        status = getString("status") ?: "ended",
        createdAt = getTimestamp("createdAt", behavior),
        lastMessageAt = getTimestamp("lastMessageAt", behavior),
        expiresAt = getTimestamp("expiresAt", behavior),
        endedAt = getTimestamp("endedAt", behavior),
        endedBy = getString("endedBy"),
        seenBy = get("seenBy") as? Map<String, Any>,
        activeGame = get("activeGame") as? Map<String, Any>,
        participantAuthTypes = (get("participantAuthTypes") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap(),
        friendState = get("friendState") as? Map<String, Any>,
    )

private fun DocumentSnapshot.toOnlineMessage(behavior: DocumentSnapshot.ServerTimestampBehavior): OnlineMessageDoc =
    OnlineMessageDoc(
        id = id,
        senderId = getString("senderId").orEmpty(),
        senderAlias = getString("senderAlias").orEmpty(),
        text = getString("text").orEmpty(),
        timestamp = getTimestamp("timestamp", behavior),
        moderationStatus = getString("moderationStatus") ?: "clean",
        whisper = getBoolean("whisper"),
        whisperExpired = getBoolean("whisperExpired"),
        editedAt = getTimestamp("editedAt", behavior),
        reactions = (get("reactions") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap(),
        replyTo = (get("replyTo") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap(),
    )
