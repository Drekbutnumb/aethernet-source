package com.aethernet.security

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec



/**
 * Encryption codec for secure message encoding/decoding
 * Uses AES-256-GCM for encryption and HMAC-SHA256 for authentication
 */
object EncryptionCodec {
    
    private const val AES_KEY_SIZE = 256
    private const val GCM_IV_SIZE = 12
    private const val GCM_TAG_SIZE = 128
    private const val HMAC_SIZE = 32
    
    private val secureRandom = SecureRandom()
    
    /**
     * Encrypt data using AES-256-GCM
     */
    fun encrypt(data: ByteArray, key: SecretKey): EncryptedData {
        val iv = ByteArray(GCM_IV_SIZE)
        secureRandom.nextBytes(iv)
        
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(GCM_TAG_SIZE, iv)
        cipher.init(Cipher.ENCRYPT_MODE, key, gcmSpec)
        
        val ciphertext = cipher.doFinal(data)
        
        return EncryptedData(
            ciphertext = ciphertext,
            iv = iv,
            algorithm = "AES-256-GCM"
        )
    }
    
    /**
     * Decrypt data using AES-256-GCM
     */
    fun decrypt(encryptedData: EncryptedData, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(GCM_TAG_SIZE, encryptedData.iv)
        cipher.init(Cipher.DECRYPT_MODE, key, gcmSpec)
        
        return cipher.doFinal(encryptedData.ciphertext)
    }
    
    /**
     * Encrypt with authenticated encryption (AES-GCM with HMAC)
     */
    fun encryptAuthenticated(data: ByteArray, encryptionKey: SecretKey, hmacKey: SecretKey): ByteArray {
        val encryptedData = encrypt(data, encryptionKey)
        val hmac = calculateHMAC(encryptedData.ciphertext, hmacKey)
        
        // Format: [IV_SIZE:1][IV][CIPHERTEXT][HMAC]
        // Format: [IV_SIZE:1][IV][CIPHERTEXT][HMAC]
        val buffer = ByteBuffer.allocate(
            1 + encryptedData.iv.size + encryptedData.ciphertext.size + hmac.size
        )
        
        buffer.put(encryptedData.iv.size.toByte())
        buffer.put(encryptedData.iv)
        buffer.put(encryptedData.ciphertext)
        buffer.put(hmac)
        
        return buffer.array()
    }
    
    /**
     * Decrypt and verify authenticated encryption
     */
    @Throws(Exception::class)
    fun decryptAuthenticated(data: ByteArray, encryptionKey: SecretKey, hmacKey: SecretKey): ByteArray {
        val buffer = ByteBuffer.wrap(data)
        
        // Read IV
        // Read IV
        val ivSize = buffer.get().toInt() and 0xFF
        val iv = ByteArray(ivSize)
        buffer.get(iv)
        
        // Read ciphertext and HMAC
        // Read ciphertext and HMAC
        val ciphertextSize = data.size - 1 - ivSize - HMAC_SIZE
        val ciphertext = ByteArray(ciphertextSize)
        buffer.get(ciphertext)
        
        val storedHmac = ByteArray(HMAC_SIZE)
        buffer.get(storedHmac)
        
        // Verify HMAC
        // Verify HMAC
        val calculatedHmac = calculateHMAC(ciphertext, hmacKey)
        if (!storedHmac.contentEquals(calculatedHmac)) {
            throw SecurityException("HMAC verification failed")
        }
        
        // Decrypt
        // Decrypt
        val encryptedData = EncryptedData(ciphertext, iv, "AES-256-GCM")
        return decrypt(encryptedData, encryptionKey)
    }
    
    /**
     * Calculate HMAC-SHA256
     */
    fun calculateHMAC(data: ByteArray, key: SecretKey): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(data)
    }
    
    /**
     * Derive key from password using PBKDF2
     */
    fun deriveKey(password: String, salt: ByteArray, iterations: Int = 10000): SecretKey {
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = javax.crypto.spec.PBEKeySpec(
            password.toCharArray(),
            salt,
            iterations,
            AES_KEY_SIZE
        )
        val tmp = factory.generateSecret(spec)
        return SecretKeySpec(tmp.encoded, "AES")
    }
    
    /**
     * Generate random salt
     */
    fun generateSalt(size: Int = 32): ByteArray {
        val salt = ByteArray(size)
        secureRandom.nextBytes(salt)
        return salt
    }
    
    /**
     * Generate random AES key
     */
    fun generateAESKey(): SecretKey {
        val keyBytes = ByteArray(AES_KEY_SIZE / 8)
        secureRandom.nextBytes(keyBytes)
        return SecretKeySpec(keyBytes, "AES")
    }
    
    /**
     * Hash data using SHA-256
     */
    fun hash(data: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(data)
    }
    
    /**
     * Constant-time comparison to prevent timing attacks
     */
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        
        var result = 0
        for (i in a.indices) {
            result = result or (a[i].toInt() xor b[i].toInt())
        }
        return result == 0
    }
}

/**
 * Encrypted data container
 */
data class EncryptedData(
    val ciphertext: ByteArray,
    val iv: ByteArray,
    val algorithm: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as? EncryptedData ?: return false
        if (!ciphertext.contentEquals(other.ciphertext)) return false
        if (!iv.contentEquals(other.iv)) return false
        if (algorithm != other.algorithm) return false
        return true
    }

    override fun hashCode(): Int {
        var result = ciphertext.contentHashCode()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + algorithm.hashCode()
        return result
    }
}

/**
 * Key derivation function (KDF) implementation
 */
object KeyDerivation {
    
    /**
     * HKDF (HMAC-based Key Derivation Function) implementation
     * RFC 5869
     */
    @Throws(Exception::class)
    fun hkdf(
        inputKeyMaterial: ByteArray,
        salt: ByteArray? = null,
        info: ByteArray? = null,
        length: Int = 32
    ): ByteArray {
        // Extract phase
        // Extract phase
        val actualSalt = salt ?: ByteArray(32) // Use zero-filled salt if not provided
        val prk = hmac(actualSalt, inputKeyMaterial)
        
        // Expand phase
        // Expand phase
        return hkdfExpand(prk, info ?: ByteArray(0), length)
    }
    
    /**
     * HKDF Expand phase
     */
    @Throws(Exception::class)
    private fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val hashLen = 32 // SHA-256 output length
        val n = (length + hashLen - 1) / hashLen
        
        if (n > 255) {
            throw IllegalArgumentException("Length too large for HKDF")
        }
        
        val okm = ByteArray(length)
        var previousBlock = ByteArray(0)
        var offset = 0
        
        for (i in 1..n) {
            val blockInput = previousBlock + info + byteArrayOf(i.toByte())
            val block = hmac(prk, blockInput)
            
            val copyLength = minOf(block.size, length - offset)
            System.arraycopy(block, 0, okm, offset, copyLength)
            
            previousBlock = block
            offset += copyLength
        }
        
        return okm
    }
    
    /**
     * HMAC-SHA256
     */
    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val secretKey = SecretKeySpec(key, "HmacSHA256")
        mac.init(secretKey)
        return mac.doFinal(data)
    }
    
    /**
     * Derive multiple keys from a master key
     */
    fun deriveKeys(masterKey: ByteArray, count: Int, keyLength: Int = 32): List<ByteArray> {
        val keys = mutableListOf<ByteArray>()
        
        for (i in 0 until count) {
            val info = "key-$i".toByteArray(Charsets.UTF_8)
            val derivedKey = hkdf(masterKey, info = info, length = keyLength)
            keys.add(derivedKey)
        }
        
        return keys
    }
}

/**
 * Secure channel establishment using Diffie-Hellman
 */
object SecureChannelCodec {
    
    /**
     * Create Diffie-Hellman key pair
     */
    fun generateDHKeyPair(): DHKeyPair {
        val keyPairGen = java.security.KeyPairGenerator.getInstance("DH")
        keyPairGen.initialize(2048)
        val keyPair = keyPairGen.generateKeyPair()
        
        return DHKeyPair(
            publicKey = keyPair.public.encoded,
            privateKey = keyPair.private
        )
    }
    
    /**
     * Perform Diffie-Hellman key agreement
     */
    fun performKeyAgreement(
        privateKey: java.security.PrivateKey,
        peerPublicKey: ByteArray
    ): ByteArray {
        val keyAgreement = KeyAgreement.getInstance("DH")
        keyAgreement.init(privateKey)
        
        val keyFactory = java.security.KeyFactory.getInstance("DH")
        val publicKeySpec = java.security.spec.X509EncodedKeySpec(peerPublicKey)
        val publicKey = keyFactory.generatePublic(publicKeySpec)
        
        keyAgreement.doPhase(publicKey, true)
        return keyAgreement.generateSecret()
    }
    
    /**
     * Derive session keys from shared secret
     */
    fun deriveSessionKeys(sharedSecret: ByteArray): SessionKeys {
        val keys = KeyDerivation.deriveKeys(sharedSecret, 2, 32)
        
        return SessionKeys(
            encryptionKey = SecretKeySpec(keys[0], "AES"),
            hmacKey = SecretKeySpec(keys[1], "HmacSHA256")
        )
    }
}

/**
 * Diffie-Hellman key pair
 */
data class DHKeyPair(
    val publicKey: ByteArray,
    val privateKey: java.security.PrivateKey
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as? DHKeyPair ?: return false
        if (!publicKey.contentEquals(other.publicKey)) return false
        if (privateKey != other.privateKey) return false
        return true
    }
    
    override fun hashCode(): Int {
        var result = publicKey.contentHashCode()
        result = 31 * result + privateKey.hashCode()
        return result
    }
}

/**
 * Session keys for secure communication
 */
data class SessionKeys(
    val encryptionKey: SecretKey,
    val hmacKey: SecretKey,
    val createdAt: Long = System.currentTimeMillis()
)
