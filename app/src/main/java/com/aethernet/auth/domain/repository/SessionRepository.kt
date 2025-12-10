package com.aethernet.auth.domain.repositories
import com.aethernet.auth.data.local.AuthSession
import com.aethernet.auth.data.local.OfflineSession

/**
 * SessionRepository - Session Management (Local + Remote)
 * 
 * Responsibilities:
 * - Save/load encrypted offline sessions
 * - Validate offline credentials
 * - Sync session data with backend
 * - Clear sessions on logout
 */
interface SessionRepository {
    
    /**
     * Save user session for offline access
     * Data is encrypted using Android Keystore
     */
    suspend fun saveOfflineSession(
        session: OfflineSession
    ): Result<Unit>
    
    /**
     * Load offline session from encrypted storage
     */
    suspend fun getAuthSession(): AuthSession?
    suspend fun saveAuthSession(session: AuthSession)
    suspend fun getSession(): OfflineSession?
    suspend fun loadOfflineSession(): Result<OfflineSession?>
    
    /**
     * Validate offline credentials against stored hash
     */
    suspend fun validateOfflineCredentials(
        email: String,
        password: String
    ): Result<Boolean>
    
    /**
     * Sync local session with backend
     * Updates user data, settings, etc.
     */
    suspend fun syncSessionWithBackend(
        accessToken: String
    ): Result<SessionSyncResponse>
    
    /**
     * Clear all session data (logout)
     */
    suspend fun clearSession(): Result<Unit>
    
    /**
     * Check if valid offline session exists
     */
    suspend fun hasValidOfflineSession(): Result<Boolean>
}

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class SessionSyncResponse(
    val userId: String,
    val username: String,
    val email: String,
    val profileData: Map<String, Any>,
    val lastSyncTimestamp: Long
)
