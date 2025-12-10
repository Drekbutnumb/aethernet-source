package com.aethernet.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * SECURE PREFERENCES - Encrypted Storage for Sensitive Data
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Used by:
 * - AuthInterceptor (JWT token for API calls)
 * - ChatWebSocketClient (JWT token for WebSocket auth)
 * - CloudSyncManager (device ID, sync version)
 * 
 * Security:
 * - AES-256-GCM encryption for values
 * - AES-256-SIV encryption for keys
 * - Hardware-backed keystore on supported devices
 */
@Singleton
class SecurePreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        PREFS_NAME,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    // ═══════════════════════════════════════════════════════════════════════════
    // STRING OPERATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun getString(key: String, defaultValue: String?): String? {
        return prefs.getString(key, defaultValue)
    }

    fun putString(key: String, value: String?) {
        prefs.edit().putString(key, value).apply()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // LONG OPERATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun getLong(key: String, defaultValue: Long): Long {
        return prefs.getLong(key, defaultValue)
    }

    fun putLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // INT OPERATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun getInt(key: String, defaultValue: Int): Int {
        return prefs.getInt(key, defaultValue)
    }

    fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // BOOLEAN OPERATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun getBoolean(key: String, defaultValue: Boolean): Boolean {
        return prefs.getBoolean(key, defaultValue)
    }

    fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // UTILITY OPERATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun contains(key: String): Boolean {
        return prefs.contains(key)
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    /**
     * Clear all auth-related data (for logout)
     */
    fun clearAuthData() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(KEY_EMAIL)
            .apply()
    }

    /**
     * Check if user is logged in (has valid access token)
     */
    fun isLoggedIn(): Boolean {
        return !getString(KEY_ACCESS_TOKEN, null).isNullOrEmpty()
    }

    companion object {
        private const val PREFS_NAME = "aethernet_secure_prefs"
        
        // Auth keys (used by AuthInterceptor, ChatWebSocketClient)
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_USER_ID = "user_id"
        const val KEY_USERNAME = "username"
        const val KEY_EMAIL = "email"
        const val KEY_TOKEN_EXPIRY = "token_expiry"
        
        // Cloud sync keys (used by CloudSyncManager)
        const val KEY_DEVICE_ID = "cloud_device_id"
        const val KEY_LAST_SYNC_VERSION = "cloud_last_sync_version"
        const val KEY_LAST_SYNC_TIME = "cloud_last_sync_time"
        
        // Node identity keys
        const val KEY_NODE_ID = "node_id"
        const val KEY_PUBLIC_KEY = "public_key"
        const val KEY_PRIVATE_KEY = "private_key"
    }
}
