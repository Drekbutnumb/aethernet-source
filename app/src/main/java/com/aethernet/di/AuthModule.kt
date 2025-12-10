package com.aethernet.di

import android.content.Context
import com.aethernet.auth.data.local.SecureStorage
import com.aethernet.auth.data.local.SessionLocalDataSource
import com.aethernet.auth.data.remote.AuthApi
import com.aethernet.auth.data.remote.EmailVerificationApi
import com.aethernet.auth.data.remote.ForgotPasswordApi
import com.aethernet.auth.data.remote.RegistrationApi
import com.aethernet.auth.data.repositories_impl.AuthRepositoryImpl
import com.aethernet.auth.data.repositories_impl.EmailVerificationRepositoryImpl
import com.aethernet.auth.data.repositories_impl.ForgotPasswordRepositoryImpl
import com.aethernet.auth.data.repositories_impl.RegistrationRepositoryImpl
import com.aethernet.auth.data.repositories_impl.SessionRepositoryImpl
import com.aethernet.auth.domain.repositories.AuthRepository
import com.aethernet.auth.domain.repositories.EmailVerificationRepository
import com.aethernet.auth.domain.repositories.ForgotPasswordRepository
import com.aethernet.auth.domain.repositories.RegistrationRepository
import com.aethernet.auth.domain.repositories.SessionRepository
import com.aethernet.data.preferences.SecurePreferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * AUTH MODULE - Hilt Dependency Injection for Authentication
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Provides all authentication-related dependencies:
 * - Retrofit instance for auth API calls
 * - All API interfaces (AuthApi, RegistrationApi, etc.)
 * - All repository implementations
 * - Local storage for offline sessions
 */
@Module
@InstallIn(SingletonComponent::class)
object AuthModule {

    // ═══════════════════════════════════════════════════════════════════════════
    // NETWORK - RETROFIT & OKHTTP
    // ═══════════════════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        
        return OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://api.aethernet.com/") // Your Spring Boot backend URL
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // API INTERFACES
    // ═══════════════════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideAuthApi(retrofit: Retrofit): AuthApi {
        return retrofit.create(AuthApi::class.java)
    }

    @Provides
    @Singleton
    fun provideRegistrationApi(retrofit: Retrofit): RegistrationApi {
        return retrofit.create(RegistrationApi::class.java)
    }

    @Provides
    @Singleton
    fun provideEmailVerificationApi(retrofit: Retrofit): EmailVerificationApi {
        return retrofit.create(EmailVerificationApi::class.java)
    }

    @Provides
    @Singleton
    fun provideForgotPasswordApi(retrofit: Retrofit): ForgotPasswordApi {
        return retrofit.create(ForgotPasswordApi::class.java)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // LOCAL STORAGE
    // ═══════════════════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideSecureStorage(
        @ApplicationContext context: Context
    ): SecureStorage {
        return SecureStorage(context)
    }

    @Provides
    @Singleton
    fun provideSessionLocalDataSource(
        secureStorage: SecureStorage
    ): SessionLocalDataSource {
        return SessionLocalDataSource(secureStorage)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // REPOSITORY IMPLEMENTATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideAuthRepository(
        authApi: AuthApi,
        sessionLocalDataSource: SessionLocalDataSource,
        securePreferences: SecurePreferences  // ADD THIS
    ): AuthRepository {
        return AuthRepositoryImpl(authApi, sessionLocalDataSource, securePreferences)
    }

    @Provides
    @Singleton
    fun provideRegistrationRepository(
        registrationApi: RegistrationApi
    ): RegistrationRepository {
        return RegistrationRepositoryImpl(registrationApi)
    }

    @Provides
    @Singleton
    fun provideEmailVerificationRepository(
        emailVerificationApi: EmailVerificationApi
    ): EmailVerificationRepository {
        return EmailVerificationRepositoryImpl(emailVerificationApi)
    }

    @Provides
    @Singleton
    fun provideForgotPasswordRepository(
        forgotPasswordApi: ForgotPasswordApi
    ): ForgotPasswordRepository {
        return ForgotPasswordRepositoryImpl(forgotPasswordApi)
    }

    @Provides
    @Singleton
    fun provideSessionRepository(
        sessionLocalDataSource: SessionLocalDataSource,
        authApi: AuthApi
    ): SessionRepository {
        return SessionRepositoryImpl(sessionLocalDataSource, authApi)
    }
}
