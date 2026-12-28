package com.example.online

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

data class AdminDashboardSnapshot(
    val kpis: OnlineAdminKpis = OnlineAdminKpis(),
    val reports: List<ReportDoc> = emptyList(),
    val users: List<OnlineUserDoc> = emptyList(),
    val moderationEvents: List<ModerationEventDoc> = emptyList(),
    val settings: OnlineSettingsDoc = OnlineSettingsDoc(),
)

class OnlineAdminRepository(private val repo: OnlineRepository) {

    private val db get() = repo.db
    private val tsBehavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    suspend fun loadDashboard(): Result<AdminDashboardSnapshot> = try {
        val usersSnap = db.collection("users").limit(200).get().await()
        val queueSnap = db.collection("waitingQueue").limit(200).get().await()
        val chatsSnap = db.collection("chats").limit(200).get().await()
        val reportsSnap = db.collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .get()
            .await()
        val modSnap = db.collection("moderationEvents")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .get()
            .await()
        val settingsSnap = db.collection("settings").document(OnlineConstants.SETTINGS_DOC_ID).get().await()

        val users = usersSnap.documents.map { it.toOnlineUser(tsBehavior) }
        val activeUsers = users.count { it.accountStatus == "active" }
        val waitingCount = queueSnap.documents.count { it.getString("status") == "waiting" }
        val activeChatsCount = chatsSnap.documents.count { it.getString("status") == "active" }

        val reports = reportsSnap.documents.map { d ->
            ReportDoc(
                id = d.id,
                reporterId = d.getString("reporterId").orEmpty(),
                reportedUserId = d.getString("reportedUserId").orEmpty(),
                chatId = d.getString("chatId").orEmpty(),
                reason = d.getString("reason") ?: "other",
                details = d.getString("details").orEmpty(),
                status = d.getString("status") ?: "pending",
                createdAt = d.getTimestamp("createdAt", tsBehavior),
            )
        }
        val modEvents = modSnap.documents.map { d ->
            ModerationEventDoc(
                id = d.id,
                userId = d.getString("userId").orEmpty(),
                chatId = d.getString("chatId").orEmpty(),
                type = d.getString("type") ?: "contact_blocked",
                reason = d.getString("reason").orEmpty(),
                createdAt = d.getTimestamp("createdAt", tsBehavior),
            )
        }
        val settings = if (settingsSnap.exists()) {
            OnlineSettingsDoc(
                retentionHours = (settingsSnap.getLong("retentionHours") ?: 168L).toInt(),
                maxMessageLength = (settingsSnap.getLong("maxMessageLength") ?: 500L).toInt(),
                queueExpiryMinutes = (settingsSnap.getLong("queueExpiryMinutes") ?: 10L).toInt(),
                rateLimitPerMinute = (settingsSnap.getLong("rateLimitPerMinute") ?: 30L).toInt(),
                updatedAt = settingsSnap.getTimestamp("updatedAt", tsBehavior),
                updatedBy = settingsSnap.getString("updatedBy").orEmpty(),
            )
        } else {
            OnlineSettingsDoc()
        }

        Result.success(
            AdminDashboardSnapshot(
                kpis = OnlineAdminKpis(
                    totalUsers = users.size,
                    activeUsers = activeUsers,
                    waitingQueueCount = waitingCount,
                    activeChatsCount = activeChatsCount,
                    pendingReportsCount = reports.count { it.status == "pending" },
                    moderationEventsCount = modEvents.size,
                ),
                reports = reports,
                users = users,
                moderationEvents = modEvents,
                settings = settings,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, "admin_dashboard")
        Result.failure(e)
    }

    suspend fun updateReportStatus(reportId: String, newStatus: String): Result<Unit> = try {
        db.collection("reports").document(reportId).update("status", newStatus).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "reports/$reportId")
        Result.failure(e)
    }

    suspend fun updateUserStatus(userId: String, newStatus: String): Result<Unit> = try {
        db.collection("users").document(userId).update("accountStatus", newStatus).await()
        runCatching {
            db.collection("publicProfiles").document(userId).update("accountStatus", newStatus).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
        Result.failure(e)
    }

    suspend fun deleteModerationEvent(eventId: String): Result<Unit> = try {
        db.collection("moderationEvents").document(eventId).delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "moderationEvents/$eventId")
        Result.failure(e)
    }

    suspend fun saveSettings(
        adminUid: String,
        retentionHours: Int,
        maxMessageLength: Int,
        queueExpiryMinutes: Int,
        rateLimitPerMinute: Int,
    ): Result<Unit> = try {
        val payload = mapOf(
            "retentionHours" to retentionHours.coerceIn(1, 720),
            "maxMessageLength" to maxMessageLength.coerceIn(100, 1000),
            "queueExpiryMinutes" to queueExpiryMinutes.coerceIn(1, 60),
            "rateLimitPerMinute" to rateLimitPerMinute.coerceIn(5, 120),
            "updatedAt" to FieldValue.serverTimestamp(),
            "updatedBy" to adminUid,
        )
        db.collection("settings").document(OnlineConstants.SETTINGS_DOC_ID).set(payload).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "settings/${OnlineConstants.SETTINGS_DOC_ID}")
        Result.failure(e)
    }

    suspend fun cleanExpiredData(adminUid: String): Result<Int> = try {
        val nowMs = System.currentTimeMillis()
        var deleted = 0

        // Expired queue entries
        val queueDocs = db.collection("waitingQueue").limit(300).get().await().documents
        queueDocs.filter { (it.getTimestamp("expiresAt")?.toDate()?.time ?: Long.MAX_VALUE) <= nowMs }
            .forEach {
                it.reference.delete().await()
                deleted++
            }

        // Expired chats & subcollections
        val chatDocs = db.collection("chats").limit(200).get().await().documents
        chatDocs.filter { (it.getTimestamp("expiresAt")?.toDate()?.time ?: Long.MAX_VALUE) <= nowMs }
            .forEach { chat ->
                deleteSubcollection(chat.reference.path + "/messages")
                deleteSubcollection(chat.reference.path + "/callSignals")
                chat.reference.delete().await()
                deleted++
            }

        // Expired non-admin users
        val userDocs = db.collection("users").limit(200).get().await().documents
        userDocs.filter { u ->
            u.id != adminUid && (u.getTimestamp("expiresAt")?.toDate()?.time ?: Long.MAX_VALUE) <= nowMs
        }.forEach { u ->
            deleteSubcollection("users/${u.id}/history")
            runCatching { db.collection("publicProfiles").document(u.id).delete().await() }
            u.reference.delete().await()
            deleted++
        }

        Result.success(deleted)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "clean_expired")
        Result.failure(e)
    }

    suspend fun wipeLegacyData(adminUid: String): Result<Int> = try {
        var deleted = 0

        deleted += deleteCollection("waitingQueue")

        val chats = db.collection("chats").limit(300).get().await().documents
        for (chat in chats) {
            deleted += deleteSubcollection("chats/${chat.id}/messages")
            deleted += deleteSubcollection("chats/${chat.id}/callSignals")
            chat.reference.delete().await()
            deleted++
        }

        deleted += deleteCollection("reports")
        deleted += deleteCollection("moderationEvents")
        deleted += deleteCollection("friendRequests")

        val users = db.collection("users").limit(300).get().await().documents
        for (u in users) {
            if (u.id == adminUid) continue
            deleted += deleteSubcollection("users/${u.id}/history")
            deleted += deleteSubcollection("blocks/${u.id}/blockedUsers")
            deleted += deleteSubcollection("friends/${u.id}/list")
            runCatching { db.collection("publicProfiles").document(u.id).delete().await() }
            u.reference.delete().await()
            deleted++
        }
        // Also wipe admin's blocks/friends/pubProfile? Keep admin account doc intact!
        Result.success(deleted)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "wipe_legacy")
        Result.failure(e)
    }

    private suspend fun deleteCollection(path: String): Int {
        var count = 0
        val docs = db.collection(path).limit(300).get().await().documents
        docs.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach {
                batch.delete(it.reference)
                count++
            }
            batch.commit().await()
        }
        return count
    }

    private suspend fun deleteSubcollection(path: String): Int {
        return try {
            deleteCollection(path)
        } catch (_: Exception) {
            0
        }
    }
}
