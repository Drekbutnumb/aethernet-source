package com.aethernet.auth.data.remote

import retrofit2.Response
import retrofit2.http.*

/**
 * AuthApi - Retrofit interface for authentication endpoints
 *
 * Base URL: https://api.aethernet.com (configure in Retrofit builder)
 */
interface AuthApi {

    @POST("/auth/login")
    suspend fun login(
        @Body request: LoginRequest
    ): Response<LoginApiResponse>

    @POST("/auth/login/offline")
    suspend fun validateOfflineCredentials(
        @Body request: OfflineLoginRequest
    ): Response<OfflineLoginApiResponse>

    @POST("/auth/refresh-token")
    suspend fun refreshToken(
        @Body request: RefreshTokenRequest
    ): Response<TokenRefreshApiResponse>

    @POST("/auth/logout")
    suspend fun logout(
        @Header("Authorization") bearerToken: String
    ): Response<Unit>

    @GET("/session/sync")
    suspend fun syncSession(
        @Header("Authorization") bearerToken: String
    ): Response<SessionSyncApiResponse>
}

// ═══════════════════════════════════════════════════════════
// REQUEST DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class LoginRequest(
    val email: String,
    val password: String
)

data class OfflineLoginRequest(
    val email: String,
    val passwordHash: String
)

data class RefreshTokenRequest(
    val refreshToken: String
)

// ═══════════════════════════════════════════════════════════
// RESPONSE DATA CLASSES
// ═══════════════════════════════════════════════════════════

data class LoginApiResponse(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val username: String,
    val email: String,
    val expiresIn: Long,
    val isVerified: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class OfflineLoginApiResponse(
    val valid: Boolean,
    val userId: String?,
    val username: String?,
    val email: String?,
    val lastSyncTimestamp: Long?
)

data class TokenRefreshApiResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long
)

data class SessionSyncApiResponse(
    val userId: String,
    val username: String,
    val email: String,
    val profileData: Map<String, Any>,
    val lastSyncTimestamp: Long
)