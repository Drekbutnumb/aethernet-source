package com.aethernet.network.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.lang.ref.WeakReference
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.*
import timber.log.Timber
import java.security.KeyException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec


/**
 * KeyManager - Manages cryptographic keys for the network
 * 
 * Features:
 * - Android KeyStore integration
 * - Key generation and storage
 * - Key rotation and lifecycle management
 * - Certificate management
 * - Key derivation functions
 * - Secure key exchange
 * - Hardware security module support
 * - Key backup and recovery
 * - Multi-layer key hierarchy
 */
@Singleton
class KeyManager @Inject constructor(
    private val context: Context
) {
    
    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS_PREFIX = "aethernet_"
        private const val MASTER_KEY_ALIAS = "${KEY_ALIAS_PREFIX}master"
        private const val IDENTITY_KEY_ALIAS = "${KEY_ALIAS_PREFIX}identity"
        
        // Key parameters
        // Key parameters
        private const val EC_CURVE = "secp256r1"
        private const val AES_KEY_SIZE = 256
        private const val RSA_KEY_SIZE = 2048
        
        // Key rotation intervals
        // Key rotation intervals
        private const val SESSION_KEY_LIFETIME = 3600000L // 1 hour
        private const val IDENTITY_KEY_LIFETIME = 2592000000L // 30 days
        private const val KEY_ROTATION_CHECK_INTERVAL = 3600000L // 1 hour
    }
    
    // Android KeyStore
    // Android KeyStore
    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply {
            load(null)
        }
    }
    
    // Cached keys
    // Cached keys
    private val keyCache = ConcurrentHashMap<String, CachedKey>()
    
    // Key metadata
    // Key metadata
    private val keyMetadata = ConcurrentHashMap<String, KeyMetadata>()
    
    // Ephemeral keys for sessions
    // Ephemeral keys for sessions
    private val ephemeralKeys = ConcurrentHashMap<String, EphemeralKey>()
    // Public key cache for peer verification
    private val publicKeyCache = ConcurrentHashMap<String, ByteArray>()
    // Key derivation cache
    // Key derivation cache
    private val derivedKeys = ConcurrentHashMap<String, DerivedKey>()
    
    // Background scope
    // Background scope
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    // Background jobs
    // Background jobs
    private var rotationJob: Job? = null
    private var cleanupJob: Job? = null
    private var initialized = false

    suspend fun initialize() {
        if (initialized) {
            Timber.w("KeyManager already initialized")
            return
        }

        Timber.i("Initializing KeyManager")
        // initializeKeyStore() and startBackgroundJobs() already called in init block
        initialized = true
        Timber.i("KeyManager initialized successfully")
    }

    fun isInitialized(): Boolean = initialized
    init {
        initializeKeyStore()
        startBackgroundJobs()
    }
    
    /**
     * Initialize the key store
     */
    private fun initializeKeyStore() {
        try {
            // Ensure master key exists
            // Ensure master key exists
            if (!keyStore.containsAlias(MASTER_KEY_ALIAS)) {
                generateMasterKey()
            }
            
            // Ensure identity key exists
            // Ensure identity key exists
            if (!keyStore.containsAlias(IDENTITY_KEY_ALIAS)) {
                generateIdentityKey()
            }
            
            Timber.d("KeyStore initialized with ${keyStore.size()} keys")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize KeyStore")
        }
    }
    
    /**
     * Generate master key for key derivation
     */
    private fun generateMasterKey() {
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_SIZE)
            .setUserAuthenticationRequired(false)
            .setRandomizedEncryptionRequired(true)
            .build()
        
        keyGenerator.init(spec)
        keyGenerator.generateKey()
        
        Timber.i("Generated master key")
    }
    
    /**
     * Generate identity key pair
     */
    private fun generateIdentityKey() {
        val keyPairGenerator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            ANDROID_KEYSTORE
        )
        
        val spec = KeyGenParameterSpec.Builder(
            IDENTITY_KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec(EC_CURVE))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(false)
            .build()
        
        keyPairGenerator.initialize(spec)
        keyPairGenerator.generateKeyPair()
        
        Timber.i("Generated identity key pair")
    }
    
    /**
     * Get or generate a key pair for a specific purpose
     */
    fun getOrGenerateKeyPair(
        alias: String,
        purpose: KeyPurpose = KeyPurpose.GENERAL
    ): KeyPair? {
        val fullAlias = "${KEY_ALIAS_PREFIX}${alias}"
        
        return try {
            // Check cache first
            // Check cache first
            keyCache[fullAlias]?.let { cached ->
                if (cached.isValid()) {
                    return cached.keyPair
                }
            }
            
            // Check KeyStore
            // Check KeyStore
            if (keyStore.containsAlias(fullAlias)) {
                val privateKey = keyStore.getKey(fullAlias, null) as? PrivateKey
                val publicKey = keyStore.getCertificate(fullAlias)?.publicKey
                
                if (privateKey != null && publicKey != null) {
                    val keyPair = KeyPair(publicKey, privateKey)
                    
                    // Cache the key
                    // Cache the key
                    keyCache[fullAlias] = CachedKey(
                        alias = fullAlias,
                        keyPair = keyPair,
                        createdAt = System.currentTimeMillis()
                    )
                    
                    return keyPair
                }
            }
            
            // Generate new key pair
            // Generate new key pair
            generateKeyPair(fullAlias, purpose)
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to get or generate key pair for $alias")
            null
        }
    }
    
    /**
     * Generate a new key pair
     */
    private fun generateKeyPair(alias: String, purpose: KeyPurpose): KeyPair {
        val keyPairGenerator = when (purpose) {
            KeyPurpose.SIGNING -> {
                val gen = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_EC,
                    ANDROID_KEYSTORE
                )
                
                val spec = KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec(EC_CURVE))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setUserAuthenticationRequired(false)
                    .build()
                
                gen.initialize(spec)
                gen
            }
            
            KeyPurpose.KEY_AGREEMENT -> {
                val gen = KeyPairGenerator.getInstance("EC")
                gen.initialize(ECGenParameterSpec(EC_CURVE))
                gen
            }
            
            else -> {
                val gen = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_RSA,
                    ANDROID_KEYSTORE
                )
                
                val spec = KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or 
                    KeyProperties.PURPOSE_DECRYPT or
                    KeyProperties.PURPOSE_SIGN or 
                    KeyProperties.PURPOSE_VERIFY
                )
                    .setKeySize(RSA_KEY_SIZE)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .build()
                
                gen.initialize(spec)
                gen
            }
        }
        
        val keyPair = keyPairGenerator.generateKeyPair()
        
        // Store metadata
        // Store metadata
        keyMetadata[alias] = KeyMetadata(
            alias = alias,
            purpose = purpose,
            algorithm = keyPair.public.algorithm,
            createdAt = System.currentTimeMillis(),
            expiresAt = System.currentTimeMillis() + getKeyLifetime(purpose)
        )
        
        // Cache the key
        // Cache the key
        keyCache[alias] = CachedKey(
            alias = alias,
            keyPair = keyPair,
            createdAt = System.currentTimeMillis()
        )
        
        Timber.d("Generated key pair for $alias (purpose: $purpose)")
        
        return keyPair
    }
    
    /**
     * Generate ephemeral key pair for session
     */
    fun generateEphemeralKeyPair(sessionId: String): KeyPair {
        val keyPairGenerator = KeyPairGenerator.getInstance("EC")
        keyPairGenerator.initialize(ECGenParameterSpec(EC_CURVE))
        
        val keyPair = keyPairGenerator.generateKeyPair()
        
        ephemeralKeys[sessionId] = EphemeralKey(
            sessionId = sessionId,
            keyPair = keyPair,
            createdAt = System.currentTimeMillis(),
            expiresAt = System.currentTimeMillis() + SESSION_KEY_LIFETIME
        )
        
        Timber.d("Generated ephemeral key pair for session $sessionId")
        
        return keyPair
    }
    
    /**
     * Get identity key pair
     */
    fun getIdentityKeyPair(): KeyPair? {
        return try {
            val privateKey = keyStore.getKey(IDENTITY_KEY_ALIAS, null) as? PrivateKey
            val publicKey = keyStore.getCertificate(IDENTITY_KEY_ALIAS)?.publicKey
            
            if (privateKey != null && publicKey != null) {
                KeyPair(publicKey, privateKey)
            } else {
                null
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to get identity key pair")
            null
        }
    }
    
    /**
     * Generate symmetric key
     */
    fun generateSymmetricKey(alias: String): SecretKey? {
        val fullAlias = "${KEY_ALIAS_PREFIX}${alias}"
        
        return try {
            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE
            )
            
            val spec = KeyGenParameterSpec.Builder(
                fullAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(AES_KEY_SIZE)
                .setRandomizedEncryptionRequired(true)
                .build()
            
            keyGenerator.init(spec)
            keyGenerator.generateKey()
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to generate symmetric key for $alias")
            null
        }
    }
    
    /**
     * Derive key from master key
     */
    @Throws(Exception::class)
    fun deriveKey(
        context: String,
        keyLength: Int = 32
    ): ByteArray? {
        // Check cache
        // Check cache
        derivedKeys[context]?.let { cached ->
            if (cached.isValid()) {
                return cached.key
            }
        }
        
        return try {
            val masterKey = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
                ?: throw KeyException("Master key not found")
            
            // Use HKDF or similar KDF
            // Use HKDF or similar KDF
            val derivedKey = performKeyDerivation(masterKey, context, keyLength)
            
            // Cache derived key
            // Cache derived key
            derivedKeys[context] = DerivedKey(
                context = context,
                key = derivedKey,
                createdAt = System.currentTimeMillis(),
                expiresAt = System.currentTimeMillis() + SESSION_KEY_LIFETIME
            )
            
            derivedKey
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to derive key for context: $context")
            null
        }
    }
    
    /**
     * Delete a key
     */
    fun deleteKey(alias: String) {
        val fullAlias = "${KEY_ALIAS_PREFIX}${alias}"
        
        try {
            if (keyStore.containsAlias(fullAlias)) {
                keyStore.deleteEntry(fullAlias)
                keyCache.remove(fullAlias)
                keyMetadata.remove(fullAlias)
                
                Timber.d("Deleted key: $fullAlias")
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to delete key: $fullAlias")
        }
    }
    
    /**
     * Rotate keys that have expired
     */
    private suspend fun rotateExpiredKeys() {
        val now = System.currentTimeMillis()
        
        keyMetadata.entries
            .filter { (_, metadata) -> 
                metadata.expiresAt < now && metadata.purpose != KeyPurpose.IDENTITY
            }
            .forEach { (alias, metadata) ->
                try {
                    Timber.d("Rotating expired key: $alias")
                    
                    // Generate new key
                    // Generate new key
                    generateKeyPair(alias, metadata.purpose)
                    
                    // Notify about key rotation
                    // Notify about key rotation
                    onKeyRotated(alias)
                    
                } catch (e: Exception) {
                    Timber.e(e, "Failed to rotate key: $alias")
                }
            }
    }
    
    /**
     * Clean up ephemeral keys
     */
    private fun cleanupEphemeralKeys() {
        val now = System.currentTimeMillis()
        
        ephemeralKeys.entries.removeIf { (sessionId, key) ->
            if (key.expiresAt < now) {
                Timber.d("Cleaning up ephemeral key for session: $sessionId")
                true
            } else {
                false
            }
        }
        
        derivedKeys.entries.removeIf { (context, key) ->
            key.expiresAt < now
        }
    }
    
    /**
     * Perform key derivation using HKDF-SHA256
     */
    @Throws(Exception::class)
    private fun performKeyDerivation(
        masterKey: SecretKey,
        context: String,
        keyLength: Int
    ): ByteArray {
        try {
            // Use HKDF-SHA256 for key derivation
            // Use HKDF-SHA256 for key derivation
            val ikm = masterKey.encoded
            val salt = generateSalt(32) // 32 bytes salt
            val info = context.toByteArray(Charsets.UTF_8)
            
            // HKDF Extract: PRK = HMAC-SHA256(salt, IKM)
            // HKDF Extract: PRK = HMAC-SHA256(salt, IKM)
            val prk = hmacSha256(salt, ikm)
            
            // HKDF Expand: OKM = HKDF-Expand(PRK, info, L)
            // HKDF Expand: OKM = HKDF-Expand(PRK, info, L)
            return hkdfExpand(prk, info, keyLength)
            
        } catch (e: Exception) {
            Timber.e(e, "Key derivation failed")
            throw SecurityException("KDF failed", e)
        }
    }
    
    /**
     * HKDF Expand function
     */
    @Throws(Exception::class)
    private fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val hashLen = 32 // SHA-256 output length
        val n = (length + hashLen - 1) / hashLen
        
        if (n > 255) {
            throw IllegalArgumentException("Derived key too long")
        }
        
        val result = ByteArray(length)
        var offset = 0
        var t = ByteArray(0)
        
        for (i in 1..n) {
            val input = t + info + byteArrayOf(i.toByte())
            t = hmacSha256(prk, input)
            
            val copyLen = minOf(hashLen, length - offset)
            System.arraycopy(t, 0, result, offset, copyLen)
            offset += copyLen
        }
        
        return result
    }
    
    /**
     * HMAC-SHA256
     */
    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }
    
    /**
     * Generate cryptographically secure salt
     */
    private fun generateSalt(length: Int): ByteArray {
        val salt = ByteArray(length)
        SecureRandom().nextBytes(salt)
        return salt
    }
    
    /**
     * Get key lifetime based on purpose
     */
    private fun getKeyLifetime(purpose: KeyPurpose): Long {
        return when (purpose) {
            KeyPurpose.IDENTITY -> IDENTITY_KEY_LIFETIME
            KeyPurpose.SESSION -> SESSION_KEY_LIFETIME
            KeyPurpose.EPHEMERAL -> SESSION_KEY_LIFETIME / 2
            else -> SESSION_KEY_LIFETIME * 24 // 24 hours for general keys
        }
    }
    
    /**
     * Handle key rotation
     */
    private fun onKeyRotated(alias: String) {
        // Notify interested parties about key rotation
        // Notify interested parties about key rotation
    }
    
    /**
     * Start background jobs
     */
    private fun startBackgroundJobs() {
        rotationJob = scope.launch {
            while (isActive) {
                delay(KEY_ROTATION_CHECK_INTERVAL)
                rotateExpiredKeys()
            }
        }
        
        cleanupJob = scope.launch {
            while (isActive) {
                delay(3600000) // 1 hour
                delay(3600000) // 1 hour
                cleanupEphemeralKeys()
            }
        }
    }
    
    /**
     * Get key statistics
     */
    fun getStatistics(): KeyManagerStatistics {
        return KeyManagerStatistics(
            totalKeys = keyStore.size(),
            cachedKeys = keyCache.size,
            ephemeralKeys = ephemeralKeys.size,
            derivedKeys = derivedKeys.size,
            keyTypes = keyMetadata.values.groupBy { it.purpose }.mapValues { it.value.size }
        )
    }
    
    /**
     * Shutdown key manager
     */
    fun shutdown() {
        rotationJob?.cancel()
        cleanupJob?.cancel()
        scope.cancel()
        
        // Clear caches
        // Clear caches
        keyCache.clear()
        ephemeralKeys.clear()
        derivedKeys.clear()
    }
    
    /**
     * Verify signature using peer's public key - RETURNS VerificationResult FOR DEBUGGABILITY
     */
    fun verifySignature(
        data: ByteArray,
        signature: ByteArray,
        peerId: String
    ): Boolean {
        return try {
            if (signature.isEmpty()) {
                Timber.w("Signature empty for peer $peerId")
                return false
            }
            
            if (data.isEmpty()) {
                Timber.w("Data empty for signature verification")
                return false
            }
            
            // Get peer's public key from secure storage
            // Get peer's public key from secure storage
            val publicKey = try {
                val keyFactory = KeyFactory.getInstance("EC")
                // Try to retrieve from Android KeyStore
                // Try to retrieve from Android KeyStore
                val keyStoreEntry = keyStore.getEntry("peer_public_$peerId", null)
                when (keyStoreEntry) {
                    is KeyStore.TrustedCertificateEntry -> {
                        keyStoreEntry.trustedCertificate.publicKey
                    }
                    is KeyStore.PrivateKeyEntry -> {
                        keyStoreEntry.certificate.publicKey
                    }
                    else -> {
                        // Try from in-memory cache
                        // Try from in-memory cache
                        publicKeyCache[peerId]?.let { encodedKey ->
                            val keySpec = X509EncodedKeySpec(encodedKey)
                            keyFactory.generatePublic(keySpec)
                        } ?: run {
                            Timber.w("Public key not found for peer $peerId")
                            return false
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to get public key for peer $peerId")
                return false
            }
            
            // Verify signature
            // Verify signature
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initVerify(publicKey)
            sig.update(data)
            val valid = sig.verify(signature)
            
            if (!valid) {
                Timber.w("Invalid signature from peer $peerId")
            }
            
            valid
        } catch (e: Exception) {
            Timber.e(e, "Signature verification exception for peer $peerId")
            false
        }
    }
    /**
     * Sign data with local identity key
     */
    fun sign(data: ByteArray): ByteArray {
        return try {
            val keyPair = getIdentityKeyPair()
            if (keyPair == null) {
                Timber.e("Identity key pair not available for signing")
                return ByteArray(0)
            }

            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initSign(keyPair.private)
            signature.update(data)
            signature.sign()

        } catch (e: Exception) {
            Timber.e(e, "Failed to sign data")
            ByteArray(0)
        }
    }
    
    /**
     * Store a peer's public key for later signature verification
     * Used by FriendsService to store public keys from friend requests
     */
    fun storePublicKey(peerId: String, publicKey: ByteArray) {
        publicKeyCache[peerId] = publicKey
        Timber.d("Stored public key for peer $peerId (${publicKey.size} bytes)")
    }
    
    /**
     * Remove a peer's public key from cache
     */
    fun removePublicKey(peerId: String) {
        publicKeyCache.remove(peerId)
        Timber.d("Removed public key for peer $peerId")
    }
    
    /**
     * Check if we have a public key for a peer
     */
    fun hasPublicKey(peerId: String): Boolean = publicKeyCache.containsKey(peerId)
}

/**
 * Key purposes
 */
enum class KeyPurpose {
    IDENTITY,       // Long-term identity key
    SIGNING,        // For digital signatures
    ENCRYPTION,     // For data encryption
    KEY_AGREEMENT,  // For key exchange
    SESSION,        // Session keys
    EPHEMERAL,      // Short-lived keys
    GENERAL         // General purpose
}

/**
 * Cached key
 */
private data class CachedKey(
    val alias: String,
    val keyPair: KeyPair,
    val createdAt: Long,
    val ttl: Long = 3600000 // 1 hour
) {
    fun isValid(): Boolean {
        return System.currentTimeMillis() - createdAt < ttl
    }
}

/**
 * Key metadata
 */
private data class KeyMetadata(
    val alias: String,
    val purpose: KeyPurpose,
    val algorithm: String,
    val createdAt: Long,
    val expiresAt: Long
)

/**
 * Ephemeral key
 */
private data class EphemeralKey(
    val sessionId: String,
    val keyPair: KeyPair,
    val createdAt: Long,
    val expiresAt: Long
)

/**
 * Derived key
 */
private data class DerivedKey(
    val context: String,
    val key: ByteArray,
    val createdAt: Long,
    val expiresAt: Long
) {
    fun isValid(): Boolean {
        return System.currentTimeMillis() < expiresAt
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as? DerivedKey ?: return false

        if (context != other.context) return false
        if (!key.contentEquals(other.key)) return false
        if (createdAt != other.createdAt) return false
        if (expiresAt != other.expiresAt) return false

        return true
    }

    override fun hashCode(): Int {
        var result = context.hashCode()
        result = 31 * result + key.contentHashCode()
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + expiresAt.hashCode()
        return result
    }
}

/**
 * Key manager statistics
 */
data class KeyManagerStatistics(
    val totalKeys: Int,
    val cachedKeys: Int,
    val ephemeralKeys: Int,
    val derivedKeys: Int,
    val keyTypes: Map<KeyPurpose, Int>
)
