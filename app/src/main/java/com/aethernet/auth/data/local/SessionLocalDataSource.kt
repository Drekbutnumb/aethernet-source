package com.aethernet.auth.data.local
import com.aethernet.auth.data.local.OfflineSession
import org.mindrot.jbcrypt.BCrypt

class SessionLocalDataSource(private val secureStorage: SecureStorage) {

    private val prefs = secureStorage.encryptedPrefs

    suspend fun saveSession(session: OfflineSession) {
        prefs.edit().apply {
            putString("email", session.email)
            putString("username", session.username)
            putString("password_hash", session.passwordHash)
            putLong("last_sync", session.lastSyncTimestamp)
            session.userId?.let { putString("user_id", it) }
            apply()
        }
    }

    suspend fun getSession(): OfflineSession? {
        val email = prefs.getString("email", null) ?: return null
        val username = prefs.getString("username", null) ?: return null
        val hash = prefs.getString("password_hash", null) ?: return null
        val sync = prefs.getLong("last_sync", 0L)
        val userId = prefs.getString("user_id", null)

        return OfflineSession(email, username, hash, sync, userId)
    }

    suspend fun validatePassword(password: String, storedHash: String) =
        BCrypt.checkpw(password, storedHash)

    suspend fun updateLastSync(timestamp: Long) {
        prefs.edit().putLong("last_sync", timestamp).apply()
    }

    suspend fun clearSession() = prefs.edit().clear().apply()

    fun hashPassword(password: String) = BCrypt.hashpw(password, BCrypt.gensalt(12))

    suspend fun saveAuthSession(session: AuthSession) {
        prefs.edit().apply {
            putString("access_token", session.accessToken)
            putString("refresh_token", session.refreshToken)
            putString("user_id", session.userId)
            putString("username", session.username)
            putString("email", session.email)
            putLong("expires_at", session.expiresAt)
            putBoolean("is_verified", session.isVerified)
            putLong("created_at", session.createdAt)
            apply()
        }
    }

    suspend fun getAuthSession(): AuthSession? {
        val accessToken = prefs.getString("access_token", null) ?: return null
        val refreshToken = prefs.getString("refresh_token", null) ?: return null
        val userId = prefs.getString("user_id", null) ?: return null
        val username = prefs.getString("username", null) ?: return null
        val email = prefs.getString("email", null) ?: return null
        val expiresAt = prefs.getLong("expires_at", 0L)
        val isVerified = prefs.getBoolean("is_verified", false)
        val createdAt = prefs.getLong("created_at", System.currentTimeMillis())
        return AuthSession(accessToken, refreshToken, userId, username, email, expiresAt, isVerified, createdAt)
    }
}