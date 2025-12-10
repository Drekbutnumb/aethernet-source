package com.aethernet.security

import com.aethernet.gateway.NodeId
import com.aethernet.network.security.KeyManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.network.security.EncryptedMessage
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber
import java.nio.ByteBuffer

@Singleton
class SecurityEnforcement @Inject constructor(
    private val secureChannel: SecureChannel,
    private val keyManager: KeyManager,
    private val crypto: CryptoManager
) {

    /**
     * Encrypt message for destination peer
     * Returns EncryptionResult with real crypto metadata
     */
    suspend fun encryptMessage(data: ByteArray, destination: String): EncryptionResult? {
        return try {
            val encrypted = secureChannel.encrypt(destination, data)
            encrypted?.let {
                EncryptionResult(
                    ciphertext = it.ciphertext,
                    iv = it.iv,
                    sequenceNumber = it.sequenceNumber,
                    sessionId = it.sessionId,
                    timestamp = it.timestamp
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to encrypt message for $destination")
            null
        }
    }

    /**
     * Decrypt message from source peer
     * Extracts real IV, sequence number, sessionId from ProtocolMessage metadata
     */
    suspend fun decryptMessage(
        encryptedData: ByteArray,
        source: NodeId,
        metadata: Map<String, Any>
    ): ByteArray? {
        return try {
            // Extract real crypto metadata from protocol layer
            val iv = metadata["iv"] as? ByteArray ?: run {
                Timber.e("Missing IV in message metadata")
                return null
            }

            val sequenceNumber = metadata["sequenceNumber"] as? Long ?: run {
                Timber.e("Missing sequence number in message metadata")
                return null
            }

            val sessionId = metadata["sessionId"] as? String ?: source.toString()
            val timestamp = metadata["timestamp"] as? Long ?: System.currentTimeMillis()
            val tag = metadata["tag"] as? ByteArray ?: ByteArray(32) // MAC tag

            // Build real EncryptedMessage with actual crypto parameters
            val encryptedMessage = EncryptedMessage(
                sessionId = sessionId,
                iv = iv,
                ciphertext = encryptedData,
                tag = tag,
                sequenceNumber = sequenceNumber,
                metadata = metadata,
                timestamp = timestamp
            )

            // Call SecureChannel to decrypt with real parameters
            secureChannel.decrypt(source.toString(), encryptedMessage)

        } catch (e: Exception) {
            Timber.e(e, "Failed to decrypt message from $source")
            null
        }
    }
    /**
     * Sign data with local identity key
     * Wired to KeyManager
     */
    suspend fun signData(data: ByteArray): ByteArray {
        return keyManager.sign(data)
    }

    /**
     * Verify signature from peer
     * Wired to KeyManager
     */
    suspend fun verifySignature(data: ByteArray, signature: ByteArray, source: String): Boolean {
        return keyManager.verifySignature(data, signature, source)
    }
}
/**
 * Result of encryption containing all crypto metadata
 */
data class EncryptionResult(
    val ciphertext: ByteArray,
    val iv: ByteArray,
    val sequenceNumber: Long,
    val sessionId: String,
    val timestamp: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as EncryptionResult
        if (!ciphertext.contentEquals(other.ciphertext)) return false
        if (!iv.contentEquals(other.iv)) return false
        if (sequenceNumber != other.sequenceNumber) return false
        if (sessionId != other.sessionId) return false
        if (timestamp != other.timestamp) return false
        return true
    }

    override fun hashCode(): Int {
        var result = ciphertext.contentHashCode()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + sequenceNumber.hashCode()
        result = 31 * result + sessionId.hashCode()
        result = 31 * result + timestamp.hashCode()
        return result
    }
}
