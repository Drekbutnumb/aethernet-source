package com.aethernet.auth.data.remote

import retrofit2.Response
import retrofit2.http.*

/**
 * ForgotPasswordApi - Password reset endpoints
 */
interface ForgotPasswordApi {
    
    @POST("/auth/forgot-password")
    suspend fun sendResetRequest(
        @Body request: PasswordResetRequest
    ): Response<PasswordResetRequestApiResponse>
    
    @GET("/auth/validate-reset-token")
    suspend fun validateToken(
        @Query("token") token: String
    ): Response<TokenValidationResponse>
    
    @POST("/auth/reset-password")
    suspend fun resetPassword(
        @Body request: PasswordResetConfirmRequest
    ): Response<PasswordResetApiResponse>
}

// ═══════════════════════════════════════════════════════════
// REQUEST DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class PasswordResetRequest(
    val email: String
)

data class PasswordResetConfirmRequest(
    val token: String,
    val newPassword: String
)

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class PasswordResetRequestApiResponse(
    val success: Boolean,
    val message: String,
    val email: String
)

data class TokenValidationResponse(
    val valid: Boolean
)

data class PasswordResetApiResponse(
    val success: Boolean,
    val message: String,
    val userId: String
)
