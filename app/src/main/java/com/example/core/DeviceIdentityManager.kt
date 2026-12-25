package com.example.core

import android.content.Context
import android.net.Uri
import android.os.Build
import com.example.data.repository.UserPreferencesRepository
import com.example.data.repository.UserProfile
import com.example.util.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import java.io.File

class DeviceIdentityManager(
    private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
) {
    @Volatile
    var cachedProfile: UserProfile = UserProfile()
        private set

    val userProfile: Flow<UserProfile> = preferencesRepository.userProfile
        .onEach { cachedProfile = it }

    suspend fun ensureDeviceId(): String {
        val id = preferencesRepository.getOrCreateDeviceId()
        if (cachedProfile.deviceId.isBlank()) {
            cachedProfile = cachedProfile.copy(deviceId = id)
        }
        return id
    }

    suspend fun currentProfile(): UserProfile {
        val id = ensureDeviceId()
        val profile = preferencesRepository.userProfile.first()
        val resolved = if (profile.deviceId.isBlank()) profile.copy(deviceId = id) else profile
        cachedProfile = resolved
        return resolved
    }

    suspend fun saveProfile(
        displayName: String,
        deviceNickname: String,
        pickedPhotoUri: Uri?,
        removeExistingPhoto: Boolean = false,
        markOnboardingComplete: Boolean = true,
    ) {
        val current = currentProfile()
        val avatarPath = when {
            removeExistingPhoto -> {
                deleteLocalAvatar()
                null
            }
            pickedPhotoUri != null -> copyAvatarToInternalStorage(pickedPhotoUri) ?: current.profileImagePath
            else -> current.profileImagePath
        }
        val cleanName = displayName.trim().ifBlank { defaultDeviceName() }
        val cleanNick = deviceNickname.trim().ifBlank { cleanName }
        preferencesRepository.saveProfile(
            displayName = cleanName,
            deviceNickname = cleanNick,
            profileImagePath = avatarPath,
            markOnboardingComplete = markOnboardingComplete,
        )
    }

    fun defaultDeviceName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.isNotBlank()) model else "Android Phone"
    }

    private fun copyAvatarToInternalStorage(uri: Uri): String? {
        return try {
            val target = File(context.filesDir, "profile_avatar.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (target.exists() && target.length() > 0L) target.absolutePath else null
        } catch (e: Exception) {
            Logger.w("Identity", "Could not copy picked avatar", e)
            null
        }
    }

    private fun deleteLocalAvatar() {
        runCatching {
            val target = File(context.filesDir, "profile_avatar.jpg")
            if (target.exists()) target.delete()
        }
    }
}
