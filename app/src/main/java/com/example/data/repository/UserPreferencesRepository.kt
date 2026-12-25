package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.util.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.UUID

private val Context.nearTalkPrefs: DataStore<Preferences> by preferencesDataStore(name = "neartalk_prefs")

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class ChatWallpaper(val label: String) {
    DEFAULT("Classic"),
    OCEAN("Ocean"),
    FOREST("Forest"),
    MIDNIGHT("Midnight"),
    WARM_SAND("Warm"),
}

data class UserProfile(
    val deviceId: String = "",
    val displayName: String = "",
    val deviceNickname: String = "",
    val profileImagePath: String? = null,
    val onboardingCompleted: Boolean = false,
    val autoAcceptTrusted: Boolean = true,
    val autoReconnectBoost: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val readReceiptsEnabled: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val chatWallpaper: ChatWallpaper = ChatWallpaper.DEFAULT,
    val customRingtoneUri: String? = null,
    val customRingtoneTitle: String? = null,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val appLockEnabled: Boolean = false,
    val appLockPinHash: String = "",
    val appLockPinSalt: String = "",
    val useDeviceBiometric: Boolean = true,
    val proximityAlertEnabled: Boolean = true,
    val defaultDisappearSeconds: Long = 0L,
    val conversationDisappearTimers: Map<String, Long> = emptyMap(),
    val mutedConversations: Set<String> = emptySet(),
    val archivedConversations: Set<String> = emptySet(),
    val hiddenConversations: Set<String> = emptySet(),
    val autoAcceptFindRequests: Boolean = false,
    val allowHotspotDirectConnection: Boolean = true,
    val allowWifiLanConnection: Boolean = true,
    val allowBluetoothConnection: Boolean = false,
) {
    fun disappearSecondsFor(conversationId: String): Long =
        conversationDisappearTimers[conversationId] ?: defaultDisappearSeconds
}

class UserPreferencesRepository(private val context: Context) {
    private companion object {
        const val CURRENT_ONBOARDING_VERSION = 3
    }

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val DEVICE_NICKNAME = stringPreferencesKey("device_nickname")
        val PROFILE_IMAGE_PATH = stringPreferencesKey("profile_image_path")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ONBOARDING_VERSION = intPreferencesKey("onboarding_version")
        val AUTO_ACCEPT_TRUSTED = booleanPreferencesKey("auto_accept_trusted")
        val AUTO_RECONNECT_BOOST = booleanPreferencesKey("auto_reconnect_boost")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val READ_RECEIPTS_ENABLED = booleanPreferencesKey("read_receipts_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CHAT_WALLPAPER = stringPreferencesKey("chat_wallpaper")
        val CUSTOM_RINGTONE_URI = stringPreferencesKey("custom_ringtone_uri")
        val CUSTOM_RINGTONE_TITLE = stringPreferencesKey("custom_ringtone_title")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val APP_LOCK_PIN_SALT = stringPreferencesKey("app_lock_pin_salt")
        val USE_DEVICE_BIOMETRIC = booleanPreferencesKey("use_device_biometric")
        val PROXIMITY_ALERT_ENABLED = booleanPreferencesKey("proximity_alert_enabled")
        val DEFAULT_DISAPPEAR_SECONDS = longPreferencesKey("default_disappear_seconds")
        val CONVERSATION_DISAPPEAR_MAP = stringPreferencesKey("conversation_disappear_map")
        val MUTED_CONVERSATIONS = stringPreferencesKey("muted_conversations")
        val ARCHIVED_CONVERSATIONS = stringPreferencesKey("archived_conversations")
        val HIDDEN_CONVERSATIONS = stringPreferencesKey("hidden_conversations")
        val AUTO_ACCEPT_FIND_REQUESTS = booleanPreferencesKey("auto_accept_find_requests")
        val ALLOW_HOTSPOT_DIRECT_CONNECTION = booleanPreferencesKey("allow_hotspot_direct_connection")
        val ALLOW_WIFI_LAN_CONNECTION = booleanPreferencesKey("allow_wifi_lan_connection")
        val ALLOW_BLUETOOTH_CONNECTION = booleanPreferencesKey("allow_bluetooth_connection")
    }

    val userProfile: Flow<UserProfile> = context.nearTalkPrefs.data.map { prefs ->
        UserProfile(
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            displayName = prefs[Keys.DISPLAY_NAME] ?: "",
            deviceNickname = prefs[Keys.DEVICE_NICKNAME] ?: "",
            profileImagePath = prefs[Keys.PROFILE_IMAGE_PATH],
            onboardingCompleted = (prefs[Keys.ONBOARDING_COMPLETED] ?: false) &&
                ((prefs[Keys.ONBOARDING_VERSION] ?: 0) >= CURRENT_ONBOARDING_VERSION),
            autoAcceptTrusted = prefs[Keys.AUTO_ACCEPT_TRUSTED] ?: true,
            autoReconnectBoost = prefs[Keys.AUTO_RECONNECT_BOOST] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            readReceiptsEnabled = prefs[Keys.READ_RECEIPTS_ENABLED] ?: true,
            themeMode = runCatching {
                AppThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: AppThemeMode.SYSTEM.name)
            }.getOrDefault(AppThemeMode.SYSTEM),
            chatWallpaper = runCatching {
                ChatWallpaper.valueOf(prefs[Keys.CHAT_WALLPAPER] ?: ChatWallpaper.DEFAULT.name)
            }.getOrDefault(ChatWallpaper.DEFAULT),
            customRingtoneUri = prefs[Keys.CUSTOM_RINGTONE_URI],
            customRingtoneTitle = prefs[Keys.CUSTOM_RINGTONE_TITLE],
            appLanguage = runCatching {
                AppLanguage.valueOf(prefs[Keys.APP_LANGUAGE] ?: AppLanguage.ENGLISH.name)
            }.getOrDefault(AppLanguage.ENGLISH),
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            appLockPinHash = prefs[Keys.APP_LOCK_PIN_HASH] ?: "",
            appLockPinSalt = prefs[Keys.APP_LOCK_PIN_SALT] ?: "",
            useDeviceBiometric = prefs[Keys.USE_DEVICE_BIOMETRIC] ?: true,
            proximityAlertEnabled = prefs[Keys.PROXIMITY_ALERT_ENABLED] ?: true,
            defaultDisappearSeconds = prefs[Keys.DEFAULT_DISAPPEAR_SECONDS] ?: 0L,
            conversationDisappearTimers = decodeDisappearMap(prefs[Keys.CONVERSATION_DISAPPEAR_MAP]),
            mutedConversations = decodeStringSet(prefs[Keys.MUTED_CONVERSATIONS]),
            archivedConversations = decodeStringSet(prefs[Keys.ARCHIVED_CONVERSATIONS]),
            hiddenConversations = decodeStringSet(prefs[Keys.HIDDEN_CONVERSATIONS]),
            autoAcceptFindRequests = prefs[Keys.AUTO_ACCEPT_FIND_REQUESTS] ?: false,
            allowHotspotDirectConnection = prefs[Keys.ALLOW_HOTSPOT_DIRECT_CONNECTION] ?: true,
            allowWifiLanConnection = prefs[Keys.ALLOW_WIFI_LAN_CONNECTION] ?: true,
            allowBluetoothConnection = false,
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        val current = context.nearTalkPrefs.data.first()[Keys.DEVICE_ID]
        if (!current.isNullOrBlank()) return current
        val generated = UUID.randomUUID().toString()
        context.nearTalkPrefs.edit { it[Keys.DEVICE_ID] = generated }
        return generated
    }

    suspend fun saveProfile(
        displayName: String,
        deviceNickname: String,
        profileImagePath: String?,
        markOnboardingComplete: Boolean = true,
    ) {
        val deviceId = getOrCreateDeviceId()
        context.nearTalkPrefs.edit { prefs ->
            prefs[Keys.DEVICE_ID] = deviceId
            prefs[Keys.DISPLAY_NAME] = displayName.trim()
            prefs[Keys.DEVICE_NICKNAME] = deviceNickname.trim().ifBlank { displayName.trim() }
            if (profileImagePath != null) {
                prefs[Keys.PROFILE_IMAGE_PATH] = profileImagePath
            } else {
                prefs.remove(Keys.PROFILE_IMAGE_PATH)
            }
            if (markOnboardingComplete) {
                prefs[Keys.ONBOARDING_COMPLETED] = true
                prefs[Keys.ONBOARDING_VERSION] = CURRENT_ONBOARDING_VERSION
            }
        }
    }

    suspend fun setAutoAcceptTrusted(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.AUTO_ACCEPT_TRUSTED] = enabled }
    }

    suspend fun setAutoReconnectBoost(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.AUTO_RECONNECT_BOOST] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setReadReceiptsEnabled(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.READ_RECEIPTS_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.nearTalkPrefs.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setChatWallpaper(wallpaper: ChatWallpaper) {
        context.nearTalkPrefs.edit { it[Keys.CHAT_WALLPAPER] = wallpaper.name }
    }

    suspend fun setCustomRingtone(uri: String?, title: String?) {
        context.nearTalkPrefs.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_RINGTONE_URI)
                prefs.remove(Keys.CUSTOM_RINGTONE_TITLE)
            } else {
                prefs[Keys.CUSTOM_RINGTONE_URI] = uri
                prefs[Keys.CUSTOM_RINGTONE_TITLE] = title ?: "Custom Ringtone"
            }
        }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.nearTalkPrefs.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun configureAppLockPin(enabled: Boolean, pinHash: String, pinSalt: String) {
        context.nearTalkPrefs.edit { prefs ->
            prefs[Keys.APP_LOCK_ENABLED] = enabled
            if (enabled && pinHash.isNotBlank() && pinSalt.isNotBlank()) {
                prefs[Keys.APP_LOCK_PIN_HASH] = pinHash
                prefs[Keys.APP_LOCK_PIN_SALT] = pinSalt
            } else if (!enabled) {
                prefs.remove(Keys.APP_LOCK_PIN_HASH)
                prefs.remove(Keys.APP_LOCK_PIN_SALT)
            }
        }
    }

    suspend fun setUseDeviceBiometric(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.USE_DEVICE_BIOMETRIC] = enabled }
    }

    suspend fun setProximityAlertEnabled(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.PROXIMITY_ALERT_ENABLED] = enabled }
    }

    suspend fun setAutoAcceptFindRequests(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.AUTO_ACCEPT_FIND_REQUESTS] = enabled }
    }

    suspend fun setAllowHotspotDirectConnection(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.ALLOW_HOTSPOT_DIRECT_CONNECTION] = enabled }
    }

    suspend fun setAllowWifiLanConnection(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.ALLOW_WIFI_LAN_CONNECTION] = enabled }
    }

    suspend fun setAllowBluetoothConnection(enabled: Boolean) {
        context.nearTalkPrefs.edit { it[Keys.ALLOW_BLUETOOTH_CONNECTION] = enabled }
    }

    suspend fun setConversationDisappearTimer(conversationId: String, seconds: Long) {
        context.nearTalkPrefs.edit { prefs ->
            val current = decodeDisappearMap(prefs[Keys.CONVERSATION_DISAPPEAR_MAP]).toMutableMap()
            if (seconds <= 0L) {
                current.remove(conversationId)
            } else {
                current[conversationId] = seconds
            }
            prefs[Keys.CONVERSATION_DISAPPEAR_MAP] = encodeDisappearMap(current)
        }
    }

    suspend fun applyRestoredPreferences(
        displayName: String,
        deviceNickname: String,
        language: AppLanguage,
        themeMode: AppThemeMode,
        chatWallpaper: ChatWallpaper,
        autoAcceptTrusted: Boolean,
        autoReconnectBoost: Boolean,
        notificationsEnabled: Boolean,
        readReceiptsEnabled: Boolean,
        proximityAlertEnabled: Boolean,
        disappearMap: Map<String, Long>,
        autoAcceptFindRequests: Boolean? = null,
    ) {
        context.nearTalkPrefs.edit { prefs ->
            if (displayName.isNotBlank()) prefs[Keys.DISPLAY_NAME] = displayName
            if (deviceNickname.isNotBlank()) prefs[Keys.DEVICE_NICKNAME] = deviceNickname
            prefs[Keys.APP_LANGUAGE] = language.name
            prefs[Keys.THEME_MODE] = themeMode.name
            prefs[Keys.CHAT_WALLPAPER] = chatWallpaper.name
            prefs[Keys.AUTO_ACCEPT_TRUSTED] = autoAcceptTrusted
            prefs[Keys.AUTO_RECONNECT_BOOST] = autoReconnectBoost
            prefs[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
            prefs[Keys.READ_RECEIPTS_ENABLED] = readReceiptsEnabled
            prefs[Keys.PROXIMITY_ALERT_ENABLED] = proximityAlertEnabled
            prefs[Keys.CONVERSATION_DISAPPEAR_MAP] = encodeDisappearMap(disappearMap)
            if (autoAcceptFindRequests != null) {
                prefs[Keys.AUTO_ACCEPT_FIND_REQUESTS] = autoAcceptFindRequests
            }
        }
    }

    suspend fun toggleConversationMuted(conversationId: String) {
        context.nearTalkPrefs.edit { prefs ->
            val current = decodeStringSet(prefs[Keys.MUTED_CONVERSATIONS]).toMutableSet()
            if (!current.add(conversationId)) current.remove(conversationId)
            prefs[Keys.MUTED_CONVERSATIONS] = encodeStringSet(current)
        }
    }

    suspend fun toggleConversationArchived(conversationId: String) {
        context.nearTalkPrefs.edit { prefs ->
            val current = decodeStringSet(prefs[Keys.ARCHIVED_CONVERSATIONS]).toMutableSet()
            if (!current.add(conversationId)) current.remove(conversationId)
            prefs[Keys.ARCHIVED_CONVERSATIONS] = encodeStringSet(current)
        }
    }

    suspend fun toggleConversationHidden(conversationId: String) {
        context.nearTalkPrefs.edit { prefs ->
            val current = decodeStringSet(prefs[Keys.HIDDEN_CONVERSATIONS]).toMutableSet()
            if (!current.add(conversationId)) current.remove(conversationId)
            prefs[Keys.HIDDEN_CONVERSATIONS] = encodeStringSet(current)
        }
    }

    private fun decodeStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split('\n').filter { it.isNotBlank() }.toSet()
    }

    private fun encodeStringSet(set: Set<String>): String =
        set.filter { it.isNotBlank() }.joinToString("\n")

    private fun decodeDisappearMap(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optLong(k, 0L)
                    if (v > 0L) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeDisappearMap(map: Map<String, Long>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> if (v > 0L) obj.put(k, v) }
        return obj.toString()
    }
}
