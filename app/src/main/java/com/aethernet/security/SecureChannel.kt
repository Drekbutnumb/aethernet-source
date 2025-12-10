package com.aethernet.network.security

import timber.log.Timber
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SecureChannel - Secure communication channel management
 * 
 * Provides end-to-end encryption for peer communications using:
 * - AES-256-GCM for encryption
 * - HMAC-SHA256 for message authentication
 * - Per-session keys derived from ECDH key agreement
 * 
 * Features:
 * - Session management with automatic expiration
 * - Support for external session registration (ECDHKeyExchange integration)
 * - Thread-safe session storage
 * - Message encryption/decryption with authenticated encryption
 */
@Singleton
class SecureChannel @Inject constructor() {

    companion object {
        private const val AES_GCM_TAG_LENGTH = 128
        private const val AES_GCM_IV_LENGTH = 12
        private const val SESSION_TIMEOUT_MS = 24 * 60 * 60 * 1000L // 24 hours
        private const val MAX_MESSAGE_SIZE = 64 * 1024 // 64KB
    }

    // Active sessions - ConcurrentHashMap for thread safety
    private val sessions = ConcurrentHashMap<String, Session>()
    
    // Secure random for IV generation
    private val secureRandom = SecureRandom()
    
    // Initialization flag
    @Volatile
    private var isInitialized = false

    /**
     * Initialize the secure channel
     */
    fun initialize() {
        if (isInitialized) {
            Timber.w("SecureChannel already initialized")
            return
        }
        
        isInitialized = true
        Timber.i("SecureChannel initialized")
    }
    
    /**
     * Check if secure channel is ready
     */
    fun isReady(): Boolean = isInitialized

    /**
     * Establish a secure channel with peer using provided keys
     * This is the internal method for creating sessions
     */
    fun establishChannel(
        peerId: String,
        encryptionKey: SecretKey,
        decryptionKey: SecretKey,
        macKey: SecretKey
    ): String {
        val sessionId = java.util.UUID.randomUUID().toString()
        val session = Session(
            sessionId = sessionId,
            peerId = peerId,
            encryptionKey = encryptionKey,
            decryptionKey = decryptionKey,
            macKey = macKey,
            establishedAt = System.currentTimeMillis()
        )
        sessions[peerId] = session
        Timber.i("Secure channel established with $peerId, sessionId: $sessionId")
        return sessionId
    }

    /**
     * Register an externally-established session (e.g., from ECDHKeyExchange)
     * This allows sessions established outside of establishChannel() to be tracked
     * 
     * @param peerId The peer identifier
     * @param encryptionKey AES key for encrypting outbound messages
     * @param decryptionKey AES key for decrypting inbound messages (usually same as encryption for symmetric)
     * @param macKey HMAC key for message authentication
     * @return The generated session ID
     */
    fun registerExternalSession(
        peerId: String,
        encryptionKey: SecretKey,
        decryptionKey: SecretKey,
        macKey: SecretKey
    ): String {
        val sessionId = java.util.UUID.randomUUID().toString()
        val session = Session(
            sessionId = sessionId,
            peerId = peerId,
            encryptionKey = encryptionKey,
            decryptionKey = decryptionKey,
            macKey = macKey,
            establishedAt = System.currentTimeMillis()
        )
        sessions[peerId] = session
        Timber.i("External secure session registered for $peerId, sessionId: $sessionId")
        return sessionId
    }
    
    /**
     * Check if a session exists for peer
     */
    fun hasSession(peerId: String): Boolean {
        return sessions[peerId]?.isValid() == true
    }
    
    /**
     * Remove session for peer
     */
    fun removeSession(peerId: String) {
        sessions.remove(peerId)?.close()
        Timber.i("Secure session removed for $peerId")
    }

    /**
     * Get session for peer
     */
    fun getSession(peerId: String): Session? {
        return sessions[peerId]?.takeIf { it.isValid() }
    }

    /**
     * Encrypt message for peer
     */
    fun encrypt(peerId: String, plaintext: ByteArray): EncryptedMessage? {
        if (plaintext.size > MAX_MESSAGE_SIZE) {
            Timber.e("Message too large: ${plaintext.size} bytes (max: $MAX_MESSAGE_SIZE)")
            return null
        }
        
        val session = sessions[peerId]
        if (session == null || !session.isValid()) {
            Timber.e("No valid session for peer $peerId")
            return null
        }
        
        return try {
            val iv = ByteArray(AES_GCM_IV_LENGTH)
            secureRandom.nextBytes(iv)
            
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(AES_GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.ENCRYPT_MODE, session.encryptionKey, spec)
            
            val ciphertext = cipher.doFinal(plaintext)
            
            // Generate MAC over IV + ciphertext
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(session.macKey)
            mac.update(iv)
            mac.update(ciphertext)
            val tag = mac.doFinal()
            
            session.recordActivity()
            
            EncryptedMessage(
                sessionId = session.sessionId,
                iv = iv,
                ciphertext = ciphertext,
                tag = tag
            )
        } catch (e: Exception) {
            Timber.e(e, "Encryption failed for peer $peerId")
            null
        }
    }

    /**
     * Decrypt message from peer
     */
    fun decrypt(peerId: String, message: EncryptedMessage): ByteArray? {
        val session = sessions[peerId]
        if (session == null || !session.isValid()) {
            Timber.e("No valid session for peer $peerId")
            return null
        }
        
        return try {
            // Verify MAC first
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(session.macKey)
            mac.update(message.iv)
            mac.update(message.ciphertext)
            val expectedTag = mac.doFinal()
            
            if (!message.tag.contentEquals(expectedTag)) {
                Timber.e("MAC verification failed for peer $peerId")
                return null
            }
            
            // Decrypt
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(AES_GCM_TAG_LENGTH, message.iv)
            cipher.init(Cipher.DECRYPT_MODE, session.decryptionKey, spec)
            
            val plaintext = cipher.doFinal(message.ciphertext)
            session.recordActivity()
            
            plaintext
        } catch (e: Exception) {
            Timber.e(e, "Decryption failed for peer $peerId")
            null
        }
    }

    /**
     * Get all active sessions
     * Returns external SessionInfo data class for public API
     */
    fun getActiveSessions(): List<SessionInfo> {
        return sessions.values
            .filter { it.isValid() }
            .map { it.getInfo() }
    }

    /**
     * Get session count
     */
    fun getSessionCount(): Int = sessions.size
    
    /**
     * Get valid session count
     */
    fun getValidSessionCount(): Int = sessions.values.count { it.isValid() }

    /**
     * Cleanup expired sessions
     */
    fun cleanupExpiredSessions() {
        val expiredPeers = sessions.entries
            .filter { !it.value.isValid() }
            .map { it.key }
        
        expiredPeers.forEach { peerId ->
            sessions.remove(peerId)?.close()
            Timber.d("Expired session cleaned up for $peerId")
        }
        
        if (expiredPeers.isNotEmpty()) {
            Timber.i("Cleaned up ${expiredPeers.size} expired sessions")
        }
    }

    /**
     * Clear all sessions
     */
    fun clearAllSessions() {
        sessions.values.forEach { it.close() }
        sessions.clear()
        Timber.i("All sessions cleared")
    }

    /**
     * Shutdown secure channel
     */
    fun shutdown() {
        clearAllSessions()
        isInitialized = false
        Timber.i("SecureChannel shutdown complete")
    }

    // ═══════════════════════════════════════════════════════════════
    // INTERNAL SESSION CLASS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Internal Session class - manages a single secure session with a peer
     */
    inner class Session(
        val sessionId: String,
        val peerId: String,
        val encryptionKey: SecretKey,
        val decryptionKey: SecretKey,
        val macKey: SecretKey,
        val establishedAt: Long
    ) {
        @Volatile
        private var lastActivity: Long = System.currentTimeMillis()
        
        @Volatile
        private var messagesEncrypted: Long = 0
        
        @Volatile
        private var messagesDecrypted: Long = 0
        
        @Volatile
        private var closed: Boolean = false

        /**
         * Check if session is still valid (not expired and not closed)
         */
        fun isValid(): Boolean {
            if (closed) return false
            val now = System.currentTimeMillis()
            return (now - establishedAt) < SESSION_TIMEOUT_MS
        }

        /**
         * Record activity on this session
         */
        fun recordActivity() {
            lastActivity = System.currentTimeMillis()
        }

        /**
         * Increment encrypted message counter
         */
        fun incrementEncrypted() {
            messagesEncrypted++
        }

        /**
         * Increment decrypted message counter
         */
        fun incrementDecrypted() {
            messagesDecrypted++
        }

        /**
         * Get session info for external use
         */
        fun getInfo(): SessionInfo {
            return SessionInfo(
                sessionId = sessionId,
                peerId = peerId,
                establishedAt = establishedAt,
                lastActivity = lastActivity,
                messagesEncrypted = messagesEncrypted,
                messagesDecrypted = messagesDecrypted,
                isValid = isValid()
            )
        }

        /**
         * Close this session
         */
        fun close() {
            closed = true
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// DATA CLASSES
// ═══════════════════════════════════════════════════════════════

/**
 * EncryptedMessage - Holds encrypted message data
 * 
 * Extended with optional fields for SecurityEnforcement integration:
 * - sequenceNumber: For replay protection
 * - metadata: Optional protocol-level metadata
 * - timestamp: Message creation timestamp
 */
data class EncryptedMessage(
    val sessionId: String,
    val iv: ByteArray,
    val ciphertext: ByteArray,
    val tag: ByteArray,
    // Extended fields for SecurityEnforcement
    val sequenceNumber: Long = 0L,
    val metadata: Map<String, Any>? = null,
    val timestamp: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as EncryptedMessage
        return sessionId == other.sessionId &&
               iv.contentEquals(other.iv) &&
               ciphertext.contentEquals(other.ciphertext) &&
               tag.contentEquals(other.tag) &&
               sequenceNumber == other.sequenceNumber &&
               timestamp == other.timestamp
    }

    override fun hashCode(): Int {
        var result = sessionId.hashCode()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + ciphertext.contentHashCode()
        result = 31 * result + tag.contentHashCode()
        result = 31 * result + sequenceNumber.hashCode()
        result = 31 * result + timestamp.hashCode()
        return result
    }
}

/**
 * SessionInfo - External representation of session state
 * Used for public API (getActiveSessions)
 */
data class SessionInfo(
    val sessionId: String,
    val peerId: String,
    val establishedAt: Long,
    val lastActivity: Long,
    val messagesEncrypted: Long,
    val messagesDecrypted: Long,
    val isValid: Boolean
)
