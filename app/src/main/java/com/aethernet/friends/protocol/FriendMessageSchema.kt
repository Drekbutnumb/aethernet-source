package com.aethernet.friends.protocol

import android.util.Base64
import org.json.JSONObject
import timber.log.Timber

/**
 * FriendMessageSchema - Centralized friend message payload schemas
 * 
 * Defines the canonical structure for all friend protocol messages:
 * - FRIEND_REQUEST (0x01)
 * - FRIEND_ACCEPT (0x02) 
 * - FRIEND_CONFIRM (0x03)
 * 
 * All payloads are JSON with a type byte prefix for routing.
 */
object FriendMessageSchema {
    
    // Message type bytes (first byte of payload)
    const val TYPE_FRIEND_REQUEST: Byte = 0x01
    const val TYPE_FRIEND_ACCEPT: Byte = 0x02
    const val TYPE_FRIEND_CONFIRM: Byte = 0x03
    
    // JSON field keys
    object Keys {
        const val TYPE = "type"
        const val REQUEST_ID = "requestId"
        const val FROM_USER_ID = "fromUserId"
        const val FROM_PUBLIC_KEY = "fromPublicKey"
        const val FROM_DISPLAY_NAME = "fromDisplayName"
        const val TO_USER_ID = "toUserId"
        const val NONCE = "nonce"
        const val TIMESTAMP = "timestamp"
        const val SIGNATURE = "signature"
        const val RESPONSE_SIGNATURE = "responseSignature"
    }
    
    // ═══════════════════════════════════════════════════════════════
    // SERIALIZATION (Outgoing)
    // ═══════════════════════════════════════════════════════════════
    
    /**
     * Create FRIEND_REQUEST payload
     */
    fun createRequestPayload(
        requestId: String,
        fromUserId: String,
        fromPublicKey: String,
        fromDisplayName: String,
        toUserId: String,
        nonce: Long,
        timestamp: Long,
        signature: String
    ): ByteArray {
        val json = JSONObject().apply {
            put(Keys.TYPE, "FRIEND_REQUEST")
            put(Keys.REQUEST_ID, requestId)
            put(Keys.FROM_USER_ID, fromUserId)
            put(Keys.FROM_PUBLIC_KEY, fromPublicKey)
            put(Keys.FROM_DISPLAY_NAME, fromDisplayName)
            put(Keys.TO_USER_ID, toUserId)
            put(Keys.NONCE, nonce)
            put(Keys.TIMESTAMP, timestamp)
            put(Keys.SIGNATURE, signature)
        }
        return byteArrayOf(TYPE_FRIEND_REQUEST) + json.toString().toByteArray(Charsets.UTF_8)
    }
    
    /**
     * Create FRIEND_ACCEPT payload
     */
    fun createAcceptPayload(
        requestId: String,
        fromUserId: String,
        fromPublicKey: String,
        fromDisplayName: String,
        timestamp: Long,
        signature: String
    ): ByteArray {
        val json = JSONObject().apply {
            put(Keys.TYPE, "FRIEND_ACCEPT")
            put(Keys.REQUEST_ID, requestId)
            put(Keys.FROM_USER_ID, fromUserId)
            put(Keys.FROM_PUBLIC_KEY, fromPublicKey)
            put(Keys.FROM_DISPLAY_NAME, fromDisplayName)
            put(Keys.TIMESTAMP, timestamp)
            put(Keys.SIGNATURE, signature)
        }
        return byteArrayOf(TYPE_FRIEND_ACCEPT) + json.toString().toByteArray(Charsets.UTF_8)
    }
    
    /**
     * Create FRIEND_CONFIRM payload
     */
    fun createConfirmPayload(
        requestId: String,
        fromUserId: String,
        timestamp: Long,
        signature: String
    ): ByteArray {
        val json = JSONObject().apply {
            put(Keys.TYPE, "FRIEND_CONFIRM")
            put(Keys.REQUEST_ID, requestId)
            put(Keys.FROM_USER_ID, fromUserId)
            put(Keys.TIMESTAMP, timestamp)
            put(Keys.SIGNATURE, signature)
        }
        return byteArrayOf(TYPE_FRIEND_CONFIRM) + json.toString().toByteArray(Charsets.UTF_8)
    }
    
    // ═══════════════════════════════════════════════════════════════
    // PARSING (Incoming)
    // ═══════════════════════════════════════════════════════════════
    
    /**
     * Parse FRIEND_REQUEST payload (after type byte)
     */
    fun parseRequestPayload(payload: ByteArray): FriendRequestData? {
        return try {
            // Skip type byte
            val jsonStr = String(payload.drop(1).toByteArray(), Charsets.UTF_8)
            val json = JSONObject(jsonStr)
            
            FriendRequestData(
                requestId = json.getString(Keys.REQUEST_ID),
                fromUserId = json.getString(Keys.FROM_USER_ID),
                fromPublicKey = json.getString(Keys.FROM_PUBLIC_KEY),
                fromDisplayName = json.getString(Keys.FROM_DISPLAY_NAME),
                toUserId = json.getString(Keys.TO_USER_ID),
                nonce = json.getLong(Keys.NONCE),
                timestamp = json.getLong(Keys.TIMESTAMP),
                signature = json.getString(Keys.SIGNATURE)
            )
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse FRIEND_REQUEST payload")
            null
        }
    }
    
    /**
     * Parse FRIEND_ACCEPT payload (after type byte)
     */
    fun parseAcceptPayload(payload: ByteArray): FriendAcceptData? {
        return try {
            val jsonStr = String(payload.drop(1).toByteArray(), Charsets.UTF_8)
            val json = JSONObject(jsonStr)
            
            FriendAcceptData(
                requestId = json.getString(Keys.REQUEST_ID),
                fromUserId = json.getString(Keys.FROM_USER_ID),
                fromPublicKey = json.optString(Keys.FROM_PUBLIC_KEY, ""),
                fromDisplayName = json.optString(Keys.FROM_DISPLAY_NAME, ""),
                timestamp = json.getLong(Keys.TIMESTAMP),
                signature = json.getString(Keys.SIGNATURE)
            )
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse FRIEND_ACCEPT payload")
            null
        }
    }
    
    /**
     * Parse FRIEND_CONFIRM payload (after type byte)
     */
    fun parseConfirmPayload(payload: ByteArray): FriendConfirmData? {
        return try {
            val jsonStr = String(payload.drop(1).toByteArray(), Charsets.UTF_8)
            val json = JSONObject(jsonStr)
            
            FriendConfirmData(
                requestId = json.getString(Keys.REQUEST_ID),
                fromUserId = json.getString(Keys.FROM_USER_ID),
                timestamp = json.getLong(Keys.TIMESTAMP),
                signature = json.getString(Keys.SIGNATURE)
            )
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse FRIEND_CONFIRM payload")
            null
        }
    }
    
    /**
     * Get message type from payload
     */
    fun getMessageType(payload: ByteArray): Byte? {
        return payload.firstOrNull()
    }
}

// ═══════════════════════════════════════════════════════════════
// PARSED DATA CLASSES
// ═══════════════════════════════════════════════════════════════

data class FriendRequestData(
    val requestId: String,
    val fromUserId: String,
    val fromPublicKey: String,
    val fromDisplayName: String,
    val toUserId: String,
    val nonce: Long,
    val timestamp: Long,
    val signature: String
)

data class FriendAcceptData(
    val requestId: String,
    val fromUserId: String,
    val fromPublicKey: String,
    val fromDisplayName: String,
    val timestamp: Long,
    val signature: String
)

data class FriendConfirmData(
    val requestId: String,
    val fromUserId: String,
    val timestamp: Long,
    val signature: String
)
