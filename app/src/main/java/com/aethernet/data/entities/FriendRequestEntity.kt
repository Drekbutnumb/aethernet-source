package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.DateConverter

/**
 * Direction of friend request relative to local node
 */
enum class RequestDirection {
    OUTGOING,   // I sent this request
    INCOMING    // I received this request
}

/**
 * Status of a friend request
 */
enum class RequestStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    EXPIRED,
    CANCELLED
}

/**
 * Friend request entity - tracks friend request lifecycle
 * Supports offline-first mutual-consent protocol
 */
@Entity(
    tableName = "friend_requests",
    indices = [
        Index(value = ["requestId"], unique = true),
        Index(value = ["fromUserId", "toUserId"]),
        Index(value = ["status"]),
        Index(value = ["direction"]),
        Index(value = ["expiresAt"])
    ]
)
@TypeConverters(DateConverter::class)
data class FriendRequestEntity(
    @PrimaryKey
    val requestId: String,
    
    /** Node ID of sender */
    val fromUserId: String,
    
    /** Public key of sender for verification */
    val fromPublicKey: String,
    
    /** Display name of sender */
    val fromDisplayName: String,
    
    /** Node ID of recipient */
    val toUserId: String,
    
    /** Whether this is outgoing or incoming from our perspective */
    val direction: RequestDirection,
    
    /** Cryptographic signature of request */
    val signature: String,
    
    /** Nonce for replay protection */
    val nonce: String,
    
    /** Current status */
    val status: RequestStatus = RequestStatus.PENDING,
    
    val createdAt: Long = System.currentTimeMillis(),
    
    /** 7 days expiry for offline scenarios */
    val expiresAt: Long = System.currentTimeMillis() + (7 * 24 * 60 * 60 * 1000L),
    
    /** When we responded to this request */
    val respondedAt: Long? = null,
    
    /** Our response signature */
    val responseSignature: String? = null,
    
    /** Error message if failed */
    val errorMessage: String? = null
) {
    fun isExpired(): Boolean = System.currentTimeMillis() > expiresAt
    fun isPending(): Boolean = status == RequestStatus.PENDING && !isExpired()
}
