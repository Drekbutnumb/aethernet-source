package com.aethernet.auth.data.repositories_impl

import com.aethernet.auth.data.remote.AuthApi
import com.aethernet.auth.data.remote.LoginRequest
import com.aethernet.auth.data.remote.RefreshTokenRequest
import com.aethernet.auth.data.local.SessionLocalDataSource
import com.aethernet.auth.domain.repositories.*
import com.aethernet.data.preferences.SecurePreferences

class AuthRepositoryImpl(
    private val authApi: AuthApi,
    private val sessionLocalDataSource: SessionLocalDataSource,
    private val securePreferences: SecurePreferences
) : AuthRepository {

    override suspend fun login(
        email: String,
        password: String
    ): Result<LoginResponse> {
        return try {
            val response = authApi.login(LoginRequest(email, password))

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))

                // ═══════════════════════════════════════════════════════════
                // STORE TOKENS FOR CLOUD API ACCESS
                // ═══════════════════════════════════════════════════════════
                securePreferences.putString(SecurePreferences.KEY_ACCESS_TOKEN, body.accessToken)
                securePreferences.putString(SecurePreferences.KEY_REFRESH_TOKEN, body.refreshToken)
                securePreferences.putString(SecurePreferences.KEY_USER_ID, body.userId)
                securePreferences.putString(SecurePreferences.KEY_USERNAME, body.username)
                securePreferences.putString(SecurePreferences.KEY_EMAIL, body.email)
                securePreferences.putLong(SecurePreferences.KEY_TOKEN_EXPIRY,
                    System.currentTimeMillis() + body.expiresIn)

                Result.success(LoginResponse(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken,
                    userId = body.userId,
                    username = body.username,
                    email = body.email,
                    expiresIn = body.expiresIn
                ))
            } else {
                Result.failure(Exception("Login failed: ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun validateOfflineLogin(
        email: String,
        password: String
    ): Result<OfflineLoginResponse> {
        return try {
            val session = sessionLocalDataSource.getSession()

            if (session != null && session.email == email) {
                val passwordMatches = sessionLocalDataSource.validatePassword(password, session.passwordHash)

                if (passwordMatches) {
                    Result.success(OfflineLoginResponse(
                        userId = session.userId ?: "",
                        username = session.username,
                        email = session.email,
                        lastSyncTimestamp = session.lastSyncTimestamp
                    ))
                } else {
                    Result.failure(Exception("Invalid password"))
                }
            } else {
                Result.failure(Exception("No offline session found"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun refreshToken(
        refreshToken: String
    ): Result<TokenRefreshResponse> {
        return try {
            val response = authApi.refreshToken(RefreshTokenRequest(refreshToken))

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))

                // ═══════════════════════════════════════════════════════════
                // UPDATE STORED TOKENS
                // ═══════════════════════════════════════════════════════════
                securePreferences.putString(SecurePreferences.KEY_ACCESS_TOKEN, body.accessToken)
                securePreferences.putString(SecurePreferences.KEY_REFRESH_TOKEN, body.refreshToken)
                securePreferences.putLong(SecurePreferences.KEY_TOKEN_EXPIRY,
                    System.currentTimeMillis() + body.expiresIn)

                Result.success(TokenRefreshResponse(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken,
                    expiresIn = body.expiresIn
                ))
            } else {
                Result.failure(Exception("Token refresh failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun logout(
        accessToken: String
    ): Result<Unit> {
        return try {
            authApi.logout("Bearer $accessToken")
            sessionLocalDataSource.clearSession()
            securePreferences.clearAuthData()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}