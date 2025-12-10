package com.aethernet.auth.domain.repositories

/**
 * EmailVerificationRepository - Email Verification Operations
 *
 * Responsibilities:
 * - Check verification status (polling)
 * - Resend verification emails
 * - Verify email tokens
 */
interface EmailVerificationRepository {

    /**
     * Check if email has been verified
     * Used for polling during verification flow
     */
    suspend fun checkVerificationStatus(
        userId: String
    ): Result<VerificationStatusResponse>

    /**
     * Check verification by token
     * Called when user clicks email link
     */
    suspend fun verifyEmailToken(
        token: String
    ): Result<EmailVerificationResponse>

    /**
     * Resend verification email
     * Subject to rate limiting
     */
    suspend fun resendVerificationEmail(
        email: String
    ): Result<ResendEmailResponse>

    // Convenience methods for ViewModel compatibility
    suspend fun checkStatus(token: String): Result<Boolean>

    suspend fun resendEmail(email: String): Result<Unit>
}

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class VerificationStatusResponse(
    val isVerified: Boolean,
    val userId: String,
    val email: String,
    val verifiedAt: Long?
)

data class EmailVerificationResponse(
    val success: Boolean,
    val userId: String,
    val email: String,
    val message: String
)

data class ResendEmailResponse(
    val success: Boolean,
    val message: String,
    val cooldownSeconds: Int
)