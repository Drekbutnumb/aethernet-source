package com.aethernet.auth.data.repositories_impl

import com.aethernet.auth.data.remote.ForgotPasswordApi
import com.aethernet.auth.data.remote.PasswordResetRequest
import com.aethernet.auth.data.remote.PasswordResetConfirmRequest
import com.aethernet.auth.domain.repositories.*

class ForgotPasswordRepositoryImpl(
    private val forgotPasswordApi: ForgotPasswordApi
) : ForgotPasswordRepository {

    override suspend fun sendPasswordResetRequest(
        email: String
    ): Result<PasswordResetRequestResponse> {
        return try {
            val response = forgotPasswordApi.sendResetRequest(
                PasswordResetRequest(email)
            )

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))
                Result.success(PasswordResetRequestResponse(
                    success = body.success,
                    message = body.message,
                    email = body.email
                ))
            } else {
                Result.failure(Exception("Failed to send reset email"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun validateResetToken(
        token: String
    ): Result<Boolean> {
        return try {
            val response = forgotPasswordApi.validateToken(token)

            if (response.isSuccessful) {
                Result.success(response.body()?.valid ?: false)
            } else {
                Result.failure(Exception("Token validation failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resetPassword(
        token: String,
        newPassword: String
    ): Result<PasswordResetResponse> {
        return try {
            val response = forgotPasswordApi.resetPassword(
                PasswordResetConfirmRequest(token, newPassword)
            )

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))
                Result.success(PasswordResetResponse(
                    success = body.success,
                    message = body.message,
                    userId = body.userId
                ))
            } else {
                Result.failure(Exception("Password reset failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Convenience method implementation
    override suspend fun sendResetRequest(email: String): Result<Unit> {
        return sendPasswordResetRequest(email).map { }
    }
}