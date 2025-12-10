package com.aethernet.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.aethernet.auth.domain.repositories.SessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.runBlocking
import java.security.KeyPairGenerator
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NodeIdentityManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionRepository: SessionRepository
) {
    companion object {
        private const val KEYSTORE_ALIAS = "aethernet_node_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }

    val localNodeId: String by lazy {
        val userId = runBlocking {
            sessionRepository.loadOfflineSession().getOrNull()?.userId
        } ?: "anonymous"
        "node-$userId"
    }

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    init {
        ensureKeyPairExists()
    }

    fun getPublicKeyHex(): String {
        return try {
            val publicKey = keyStore.getCertificate(KEYSTORE_ALIAS)?.publicKey
            publicKey?.encoded?.toHexString() ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    fun getPublicKeyBytes(): ByteArray {
        return try {
            keyStore.getCertificate(KEYSTORE_ALIAS)?.publicKey?.encoded ?: ByteArray(0)
        } catch (e: Exception) {
            ByteArray(0)
        }
    }

    private fun ensureKeyPairExists() {
        try {
            if (!keyStore.containsAlias(KEYSTORE_ALIAS)) {
                generateKeyPair()
            }
        } catch (e: Exception) {
            // Silently fail - getPublicKeyHex will return empty string
        }
    }

    private fun generateKeyPair() {
        try {
            val keyPairGenerator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                ANDROID_KEYSTORE
            )

            val parameterSpec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                .build()

            keyPairGenerator.initialize(parameterSpec)
            keyPairGenerator.generateKeyPair()
        } catch (e: Exception) {
            // Fallback handled in getPublicKeyHex
        }
    }

    private fun ByteArray.toHexString(): String {
        return joinToString("") { "%02x".format(it) }
    }
}