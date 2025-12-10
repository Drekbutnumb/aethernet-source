package com.aethernet.di

import android.content.Context
import com.aethernet.security.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton



/**
 * Dependency injection module for security components
 * Provides singleton instances of encryption, key management,
 * trust verification, and security services
 *
 * NOTE: All security components in AetherNet+ use @Inject constructors with @Singleton
 * and are AUTOMATICALLY PROVIDED by Hilt. No manual providers needed!
 *
 * Auto-provided security components:
 * - CryptoManager (@Inject constructor())
 * - KeyManager (@Inject constructor(Context)) - provided in NetworkModule
 * - TrustManager (@Inject constructor(Context, KeyManager, NetworkEventBus)) - provided in NetworkModule
 * - SecureChannel (@Inject constructor(KeyManager, TrustManager, ConnectionManager?)) - provided in NetworkModule
 * - EncryptionCodec (@Inject constructor(KeyManager)) - provided in NetworkModule
 * - ProtocolCodec (@Inject constructor()) - provided in NetworkModule
 * - SecureChannelFactory (@Inject constructor(KeyManager, TrustManager, EncryptionCodec)) - provided in NetworkModule
 * - SecurityEnforcement (@Inject constructor(PolicyManager)) - provided in NetworkModule
 *
 * This module exists for future custom security providers that cannot use @Inject.
 */
@Module
@InstallIn(SingletonComponent::class)
object SecurityModule {
    // All security components are auto-provided via @Inject constructors
    // No manual providers needed - see NetworkModule for security component providers
}