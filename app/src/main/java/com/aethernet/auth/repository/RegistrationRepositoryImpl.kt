package com.aethernet.auth.data.repositories_impl

import com.aethernet.auth.data.remote.RegistrationApi
import com.aethernet.auth.data.remote.RegistrationRequest
import com.aethernet.auth.domain.repositories.*

class RegistrationRepositoryImpl(
    private val registrationApi: RegistrationApi
) : RegistrationRepository {

    override suspend fun register(
        fullName: String,
        username: String,
        email: String,
        phoneNumber: String,
        password: String,
        deviceId: String
    ): Result<RegistrationResponse> {
        return try {
            val request = RegistrationRequest(
                fullName = fullName,
                username = username,
                email = email,
                phoneNumber = phoneNumber,
                password = password,
                deviceId = deviceId
            )

            val response = registrationApi.register(request)

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))
                Result.success(RegistrationResponse(
                    userId = body.userId,
                    verificationToken = body.verificationToken,
                    email = body.email,
                    message = body.message
                ))
            } else {
                Result.failure(Exception("Registration failed: ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun checkUsernameAvailability(
        username: String
    ): Result<Boolean> {
        return try {
            val response = registrationApi.checkUsername(username)

            if (response.isSuccessful) {
                Result.success(response.body()?.available ?: false)
            } else {
                Result.failure(Exception("Failed to check username"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun checkEmailAvailability(
        email: String
    ): Result<Boolean> {
        return try {
            val response = registrationApi.checkEmail(email)

            if (response.isSuccessful) {
                Result.success(response.body()?.available ?: false)
            } else {
                Result.failure(Exception("Failed to check email"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}