package com.aethernet.auth.data.repositories_impl

import com.aethernet.auth.data.local.AuthSession
import com.aethernet.auth.data.local.SessionLocalDataSource
import com.aethernet.auth.data.remote.AuthApi
import com.aethernet.auth.domain.repositories.SessionRepository
import com.aethernet.auth.data.local.OfflineSession
import com.aethernet.auth.domain.repositories.SessionSyncResponse

class SessionRepositoryImpl(
    private val sessionLocalDataSource: SessionLocalDataSource,
    private val authApi: AuthApi
) : SessionRepository {

    override suspend fun saveAuthSession(session: AuthSession) {
        sessionLocalDataSource.saveAuthSession(session)
    }

    override suspend fun getSession(): OfflineSession? {
        return sessionLocalDataSource.getSession()
    }

    override suspend fun saveOfflineSession(
        session: OfflineSession
    ): Result<Unit> {
        return try {
            sessionLocalDataSource.saveSession(session)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun loadOfflineSession(): Result<OfflineSession?> {
        return try {
            val session = sessionLocalDataSource.getSession()
            Result.success(session)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun validateOfflineCredentials(
        email: String,
        password: String
    ): Result<Boolean> {
        return try {
            val session = sessionLocalDataSource.getSession()

            if (session != null && session.email == email) {
                val isValid = sessionLocalDataSource.validatePassword(
                    password,
                    session.passwordHash
                )
                Result.success(isValid)
            } else {
                Result.success(false)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }


    override suspend fun getAuthSession(): AuthSession? {
        return sessionLocalDataSource.getAuthSession()
    }
    override suspend fun syncSessionWithBackend(
        accessToken: String
    ): Result<SessionSyncResponse> {
        return try {
            val response = authApi.syncSession("Bearer $accessToken")

            if (response.isSuccessful) {
                val body = response.body() ?: return Result.failure(Exception("Empty response body"))

                sessionLocalDataSource.updateLastSync(System.currentTimeMillis())

                Result.success(SessionSyncResponse(
                    userId = body.userId,
                    username = body.username,
                    email = body.email,
                    profileData = body.profileData,
                    lastSyncTimestamp = System.currentTimeMillis()
                ))
            } else {
                Result.failure(Exception("Sync failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun clearSession(): Result<Unit> {
        return try {
            sessionLocalDataSource.clearSession()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun hasValidOfflineSession(): Result<Boolean> {
        return try {
            val session = sessionLocalDataSource.getSession()
            Result.success(session != null)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}