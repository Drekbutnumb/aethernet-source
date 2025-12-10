package com.aethernet.auth.domain.repositories

/**
 * AuthRepository - Authentication Operations
 * 
 * Responsibilities:
 * - Online login with JWT token generation
 * - Session synchronization
 * - Token refresh
 */
interface AuthRepository {
    
    /**
     * Authenticate user with email and password
     * Returns JWT token on success
     */
    suspend fun login(
        email: String,
        password: String
    ): Result<LoginResponse>
    
    /**
     * Validate offline login credentials
     * Used when network is unavailable
     */
    suspend fun validateOfflineLogin(
        email: String,
        password: String
    ): Result<OfflineLoginResponse>
    
    /**
     * Refresh JWT token
     */
    suspend fun refreshToken(
        refreshToken: String
    ): Result<TokenRefreshResponse>
    
    /**
     * Logout user and invalidate tokens
     */
    suspend fun logout(
        accessToken: String
    ): Result<Unit>
}

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class LoginResponse(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val username: String,
    val email: String,
    val expiresIn: Long
)

data class OfflineLoginResponse(
    val userId: String,
    val username: String,
    val email: String,
    val lastSyncTimestamp: Long
)

data class TokenRefreshResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long
)
