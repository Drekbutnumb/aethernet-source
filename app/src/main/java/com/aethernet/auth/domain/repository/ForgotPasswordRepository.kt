package com.aethernet.auth.domain.repositories

/**
 * ForgotPasswordRepository - Password Reset Operations
 *
 * Responsibilities:
 * - Send password reset emails
 * - Validate reset tokens
 * - Update passwords via reset flow
 */
interface ForgotPasswordRepository {

    /**
     * Send password reset email
     * Generates single-use token
     */
    suspend fun sendPasswordResetRequest(
        email: String
    ): Result<PasswordResetRequestResponse>

    /**
     * Validate password reset token
     * Check if token is valid and not expired
     */
    suspend fun validateResetToken(
        token: String
    ): Result<Boolean>

    /**
     * Reset password using valid token
     * Token becomes invalid after use
     */
    suspend fun resetPassword(
        token: String,
        newPassword: String
    ): Result<PasswordResetResponse>

    // Convenience method for ViewModel compatibility
    suspend fun sendResetRequest(email: String): Result<Unit>
}

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class PasswordResetRequestResponse(
    val success: Boolean,
    val message: String,
    val email: String
)

data class PasswordResetResponse(
    val success: Boolean,
    val message: String,
    val userId: String
)