package com.aethernet.auth.data.remote

import retrofit2.Response
import retrofit2.http.*

/**
 * RegistrationApi - Retrofit interface for user registration
 */
interface RegistrationApi {
    
    @POST("/auth/register")
    suspend fun register(
        @Body request: RegistrationRequest
    ): Response<RegistrationApiResponse>
    
    @GET("/auth/check-username")
    suspend fun checkUsername(
        @Query("username") username: String
    ): Response<AvailabilityResponse>
    
    @GET("/auth/check-email")
    suspend fun checkEmail(
        @Query("email") email: String
    ): Response<AvailabilityResponse>
}

// ═══════════════════════════════════════════════════════════
// REQUEST DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class RegistrationRequest(
    val fullName: String,
    val username: String,
    val email: String,
    val phoneNumber: String,
    val password: String,
    val deviceId: String
)

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class RegistrationApiResponse(
    val userId: String,
    val verificationToken: String,
    val email: String,
    val message: String
)

data class AvailabilityResponse(
    val available: Boolean
)
