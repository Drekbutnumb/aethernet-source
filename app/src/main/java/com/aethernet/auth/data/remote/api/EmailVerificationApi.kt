package com.aethernet.auth.data.remote

import retrofit2.Response
import retrofit2.http.*

/**
 * EmailVerificationApi - Email verification endpoints
 */
interface EmailVerificationApi {
    
    @GET("/auth/verification-status")
    suspend fun getVerificationStatus(
        @Query("userId") userId: String
    ): Response<VerificationStatusApiResponse>

    @GET("/auth/check-verification-status")
    suspend fun checkVerificationStatus(
        @Query("token") token: String
    ): Response<VerificationStatusApiResponse>
    @GET("/auth/verify-email")
    suspend fun verifyEmail(
        @Query("token") token: String
    ): Response<EmailVerificationApiResponse>
    
    @POST("/auth/resend-email")
    suspend fun resendEmail(
        @Body request: ResendEmailRequest
    ): Response<ResendEmailApiResponse>
}

// ═══════════════════════════════════════════════════════════
// REQUEST DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class ResendEmailRequest(
    val email: String
)

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class VerificationStatusApiResponse(
    val isVerified: Boolean,
    val userId: String,
    val email: String,
    val verifiedAt: Long?
)

data class EmailVerificationApiResponse(
    val success: Boolean,
    val userId: String,
    val email: String,
    val message: String
)

data class ResendEmailApiResponse(
    val success: Boolean,
    val message: String,
    val cooldownSeconds: Int
)
