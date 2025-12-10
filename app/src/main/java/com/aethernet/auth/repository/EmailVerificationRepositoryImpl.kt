package com.aethernet.auth.data.repositories_impl

import com.aethernet.auth.data.remote.EmailVerificationApi
import com.aethernet.auth.data.remote.ResendEmailRequest
import com.aethernet.auth.domain.repositories.*

class EmailVerificationRepositoryImpl(
    private val emailApi: EmailVerificationApi
) : EmailVerificationRepository {

    override suspend fun checkVerificationStatus(
        userId: String
    ): Result<VerificationStatusResponse> {
        return try {
            val response = emailApi.getVerificationStatus(userId)

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))
                Result.success(VerificationStatusResponse(
                    isVerified = body.isVerified,
                    userId = body.userId,
                    email = body.email,
                    verifiedAt = body.verifiedAt
                ))
            } else {
                Result.failure(Exception("Failed to check status"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun verifyEmailToken(
        token: String
    ): Result<EmailVerificationResponse> {
        return try {
            val response = emailApi.verifyEmail(token)

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))
                Result.success(EmailVerificationResponse(
                    success = body.success,
                    userId = body.userId,
                    email = body.email,
                    message = body.message
                ))
            } else {
                Result.failure(Exception("Verification failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resendVerificationEmail(
        email: String
    ): Result<ResendEmailResponse> {
        return try {
            val response = emailApi.resendEmail(ResendEmailRequest(email))

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))
                Result.success(ResendEmailResponse(
                    success = body.success,
                    message = body.message,
                    cooldownSeconds = body.cooldownSeconds
                ))
            } else {
                Result.failure(Exception("Failed to resend email"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Convenience method implementations
    // OLD (line 75-77):


    // NEW:
    override suspend fun checkStatus(token: String): Result<Boolean> {
        return try {
            val response = emailApi.checkVerificationStatus(token)

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))
                Result.success(body.isVerified)
            } else {
                Result.failure(Exception("Failed to check status"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resendEmail(email: String): Result<Unit> {
        return resendVerificationEmail(email).map { }
    }
}