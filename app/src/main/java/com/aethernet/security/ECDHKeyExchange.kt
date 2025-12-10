package com.aethernet.security

import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import timber.log.Timber
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom


/**
 * ECDH Key Exchange - Real implementation for Friends service
 * 
 * Provides Elliptic Curve Diffie-Hellman key exchange
 * for secure friend-to-friend communication
 */
class ECDHKeyExchange {
    
    private val keyPairGenerator: KeyPairGenerator
    private val keyAgreement: KeyAgreement
    
    init {
        try {
            // Initialize ECDH with secp256r1 curve
            // Initialize ECDH with secp256r1 curve
            keyPairGenerator = KeyPairGenerator.getInstance("EC")
            val ecSpec = java.security.spec.ECGenParameterSpec("secp256r1")
            keyPairGenerator.initialize(ecSpec, SecureRandom())
            
            keyAgreement = KeyAgreement.getInstance("ECDH")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize ECDH")
            throw RuntimeException("ECDH initialization failed", e)
        }
    }
    
    /**
     * Generate a new ECDH key pair
     */
    fun generateKeyPair(): KeyPair {
        return keyPairGenerator.generateKeyPair()
    }
    
    /**
     * Perform ECDH key agreement
     * 
     * @param ourPrivateKey Our private key
     * @param theirPublicKey Their public key (encoded)
     * @return Shared secret
     */
    @Throws(Exception::class)
    fun performKeyAgreement(
        ourPrivateKey: PrivateKey,
        theirPublicKey: ByteArray
    ): ByteArray {
        try {
            // Decode their public key
            // Decode their public key
            val keyFactory = KeyFactory.getInstance("EC")
            val publicKeySpec = X509EncodedKeySpec(theirPublicKey)
            val theirPubKey = keyFactory.generatePublic(publicKeySpec)
            
            // Perform key agreement
            // Perform key agreement
            keyAgreement.init(ourPrivateKey)
            keyAgreement.doPhase(theirPubKey, true)
            
            val sharedSecret = keyAgreement.generateSecret()
            
            Timber.d("ECDH key agreement successful, secret length: ${sharedSecret.size}")
            
            return sharedSecret
            
        } catch (e: Exception) {
            Timber.e(e, "ECDH key agreement failed")
            throw SecurityException("Key agreement failed", e)
        }
    }
    
    /**
     * Encode public key to bytes for transmission
     */
    @Throws(Exception::class)
    fun encodePublicKey(publicKey: PublicKey): ByteArray {
        return publicKey.encoded
    }
    
    /**
     * Derive encryption keys from shared secret using HKDF
     */
    @Throws(Exception::class)
    fun deriveKeys(sharedSecret: ByteArray, salt: ByteArray, info: ByteArray): DerivedKeys {
        try {
            // Use HKDF-SHA256 to derive keys
            // Use HKDF-SHA256 to derive keys
            val hkdf = HkdfSha256()
            val keyMaterial = hkdf.deriveKey(sharedSecret, salt, info, 64) // 64 bytes = 2 * 256-bit keys
            
            // Split into encryption and MAC keys
            // Split into encryption and MAC keys
            val encryptionKey = keyMaterial.copyOfRange(0, 32)
            val macKey = keyMaterial.copyOfRange(32, 64)
            
            return DerivedKeys(encryptionKey, macKey)
            
        } catch (e: Exception) {
            Timber.e(e, "Key derivation failed")
            throw SecurityException("Key derivation failed", e)
        }
    }
    
    data class DerivedKeys(
        val encryptionKey: ByteArray,
        val macKey: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            
            other as? DerivedKeys ?: return false
            
            if (!encryptionKey.contentEquals(other.encryptionKey)) return false
            if (!macKey.contentEquals(other.macKey)) return false
            
            return true
        }
        
        override fun hashCode(): Int {
            var result = encryptionKey.contentHashCode()
            result = 31 * result + macKey.contentHashCode()
            return result
        }
    }
}

/**
 * HKDF-SHA256 implementation
 */
private class HkdfSha256 {
    
    fun deriveKey(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        // HKDF Extract
        // HKDF Extract
        val prk = hmacSha256(salt, ikm)
        
        // HKDF Expand
        // HKDF Expand
        return expand(prk, info, length)
    }
    
    private fun expand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val hashLen = 32 // SHA-256 output length
        val n = (length + hashLen - 1) / hashLen
        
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
    
    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }
}
