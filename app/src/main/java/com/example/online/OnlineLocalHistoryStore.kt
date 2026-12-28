package com.example.online

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private val Context.onlinePrefsDataStore by preferencesDataStore(name = "neartalk_online_prefs")

class OnlineLocalHistoryStore(private val context: Context) {

    private val langKey = stringPreferencesKey("online_language")
    private val historyDir: File
        get() = File(context.filesDir, "online_transcripts").apply { mkdirs() }

    val languageFlow: Flow<OnlineLanguage> = context.onlinePrefsDataStore.data.map { prefs ->
        OnlineLanguage.fromCode(prefs[langKey])
    }

    suspend fun setLanguage(language: OnlineLanguage) {
        context.onlinePrefsDataStore.edit { prefs ->
            prefs[langKey] = language.code
        }
    }

    suspend fun saveTranscript(transcript: LocalTranscript) = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = transcript.chatId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val file = File(historyDir, "$safeId.json")
            val json = JSONObject().apply {
                put("chatId", transcript.chatId)
                put("partnerAlias", transcript.partnerAlias)
                put("partnerUid", transcript.partnerUid ?: JSONObject.NULL)
                put("endedAtMs", transcript.endedAtMs)
                val arr = JSONArray()
                transcript.messages.takeLast(150).forEach { msg ->
                    arr.put(
                        JSONObject().apply {
                            put("senderId", msg.senderId)
                            put("senderAlias", msg.senderAlias)
                            put("text", msg.text)
                            put("timeMs", msg.timeMs)
                        },
                    )
                }
                put("messages", arr)
            }
            file.writeText(json.toString())
        }
    }

    suspend fun loadTranscript(chatId: String): LocalTranscript? = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = chatId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val file = File(historyDir, "$safeId.json")
            if (!file.exists()) return@withContext null
            val json = JSONObject(file.readText())
            val arr = json.optJSONArray("messages") ?: JSONArray()
            val msgs = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        LocalTranscriptMessage(
                            senderId = o.optString("senderId"),
                            senderAlias = o.optString("senderAlias"),
                            text = o.optString("text"),
                            timeMs = o.optLong("timeMs"),
                        ),
                    )
                }
            }
            LocalTranscript(
                chatId = json.optString("chatId"),
                partnerAlias = json.optString("partnerAlias"),
                partnerUid = json.optString("partnerUid").takeIf { it.isNotBlank() && it != "null" },
                endedAtMs = json.optLong("endedAtMs"),
                messages = msgs,
            )
        }.getOrNull()
    }

    suspend fun clearAllTranscripts() = withContext(Dispatchers.IO) {
        runCatching {
            historyDir.listFiles()?.forEach { it.delete() }
        }
    }
}
