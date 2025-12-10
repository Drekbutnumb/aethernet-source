package com.aethernet.auth.domain.repositories

/**
 * RegistrationRepository - User Registration Operations
 * 
 * Responsibilities:
 * - Create new user accounts (online only)
 * - Validate registration data
 * - Trigger email verification flow
 */
interface RegistrationRepository {
    
    /**
     * Register a new user
     * Requires internet connection
     * Returns verification token for email confirmation
     */
    suspend fun register(
        fullName: String,
        username: String,
        email: String,
        phoneNumber: String,
        password: String,
        deviceId: String
    ): Result<RegistrationResponse>
    
    /**
     * Check if username is available
     */
    suspend fun checkUsernameAvailability(
        username: String
    ): Result<Boolean>
    
    /**
     * Check if email is already registered
     */
    suspend fun checkEmailAvailability(
        email: String
    ): Result<Boolean>
}

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class RegistrationResponse(
    val userId: String,
    val verificationToken: String,
    val email: String,
    val message: String
)
