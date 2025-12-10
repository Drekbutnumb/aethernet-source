package com.aethernet.profile

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aethernet.auth.domain.repositories.SessionRepository
import com.aethernet.core.NodeIdentityManager
import com.aethernet.settings.ProfileUpdateRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * PROFILE REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Manages user profile data combining:
 * - Auth/Session backend (email, username, registration date)
 * - Node identity (nodeId, publicKey)
 * - Local cached profile (displayName, bio, avatar, lastActive)
 */

private val Context.profileDataStore: DataStore<Preferences> by preferencesDataStore(name = "profile_settings")

interface ProfileRepository {
    suspend fun getProfile(): ProfileSettings
    suspend fun updateProfile(update: ProfileUpdateRequest): ProfileSettings
    suspend fun uploadAvatar(uri: Uri): String
    suspend fun refreshEmailVerificationStatus(): Boolean
    suspend fun updateLastActive()
}

data class ProfileSettings(
    val avatarUri: String? = null,
    val displayName: String = "",
    val username: String = "",
    val email: String = "",
    val bio: String = "",
    val isEmailVerified: Boolean = false,
    val nodeId: String = "",
    val publicKey: String = "",
    val registrationDate: Long = 0L,
    val lastActive: Long = System.currentTimeMillis()
)

@Singleton
class ProfileRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionRepository: SessionRepository,
    private val nodeIdentityManager: NodeIdentityManager
) : ProfileRepository {

    private val dataStore = context.profileDataStore

    private object PrefsKeys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val BIO = stringPreferencesKey("bio")
        val AVATAR_URI = stringPreferencesKey("avatar_uri")
        val LAST_ACTIVE = longPreferencesKey("last_active")
        val REGISTRATION_DATE = longPreferencesKey("registration_date")
    }

    override suspend fun getProfile(): ProfileSettings {
        try {
            // Get session data from auth backend
            val session = sessionRepository.getAuthSession()

            // Get node identity
            val nodeId = nodeIdentityManager.localNodeId
            val publicKey = nodeIdentityManager.getPublicKeyHex()

            // Get local cached profile data
            val prefs = dataStore.data.first()

            return ProfileSettings(
                avatarUri = prefs[PrefsKeys.AVATAR_URI],
                displayName = prefs[PrefsKeys.DISPLAY_NAME] ?: session?.username ?: "",
                username = session?.username ?: "",
                email = session?.email ?: "",
                bio = prefs[PrefsKeys.BIO] ?: "",
                isEmailVerified = session?.isVerified ?: false,
                nodeId = nodeId,
                publicKey = publicKey,
                registrationDate = prefs[PrefsKeys.REGISTRATION_DATE]
                    ?: session?.createdAt ?: System.currentTimeMillis(),
                lastActive = prefs[PrefsKeys.LAST_ACTIVE] ?: System.currentTimeMillis()
            )
        } catch (e: Exception) {
            Timber.e(e, "Error loading profile")
            // Return default profile with node identity
            return ProfileSettings(
                nodeId = nodeIdentityManager.localNodeId,
                publicKey = nodeIdentityManager.getPublicKeyHex()
            )
        }
    }

    override suspend fun updateProfile(update: ProfileUpdateRequest): ProfileSettings {
        try {
            // Update local cache
            dataStore.edit { prefs ->
                update.displayName?.let { prefs[PrefsKeys.DISPLAY_NAME] = it }
                update.bio?.let { prefs[PrefsKeys.BIO] = it }
                update.avatarUri?.let { prefs[PrefsKeys.AVATAR_URI] = it }
            }

            // TODO: Push to backend if /api/users/me endpoint exists
            // For now, we only update local cache

            Timber.d("Profile updated: ${update.displayName}")
            return getProfile()
        } catch (e: Exception) {
            Timber.e(e, "Error updating profile")
            throw e
        }
    }

    override suspend fun uploadAvatar(uri: Uri): String {
        try {
            // Copy avatar to internal storage
            val avatarsDir = File(context.filesDir, "avatars")
            if (!avatarsDir.exists()) {
                avatarsDir.mkdirs()
            }

            val fileName = "avatar_${System.currentTimeMillis()}.jpg"
            val avatarFile = File(avatarsDir, fileName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(avatarFile).use { output ->
                    input.copyTo(output)
                }
            }

            val avatarPath = avatarFile.absolutePath

            // Save to preferences
            dataStore.edit { prefs ->
                prefs[PrefsKeys.AVATAR_URI] = avatarPath
            }

            Timber.d("Avatar uploaded: $avatarPath")
            return avatarPath
        } catch (e: Exception) {
            Timber.e(e, "Error uploading avatar")
            throw e
        }
    }

    override suspend fun refreshEmailVerificationStatus(): Boolean {
        try {
            // Refresh session to get latest verification status
            val session = sessionRepository.getAuthSession()
            return session?.isVerified ?: false
        } catch (e: Exception) {
            Timber.e(e, "Error refreshing verification status")
            return false
        }
    }

    override suspend fun updateLastActive() {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.LAST_ACTIVE] = System.currentTimeMillis()
            }
        } catch (e: Exception) {
            Timber.e(e, "Error updating last active")
        }
    }
}