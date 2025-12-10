package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.DateConverter
import java.util.UUID

/**
 * Types of friend actions that can be queued
 */
enum class FriendActionType {
    SEND_REQUEST,
    SEND_ACCEPT,
    SEND_CONFIRM,
    SEND_REJECT,
    SEND_REMOVE,
    SEND_BLOCK
}

/**
 * Status of a pending action
 */
enum class PendingActionStatus {
    QUEUED,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CANCELLED
}

/**
 * Pending friend action entity - queues friend operations for offline delivery
 * Actions persist until successfully delivered, even across app restarts
 */
@Entity(
    tableName = "pending_friend_actions",
    indices = [
        Index(value = ["actionId"], unique = true),
        Index(value = ["targetUserId"]),
        Index(value = ["status"]),
        Index(value = ["nextRetryAt"]),
        Index(value = ["actionType"])
    ]
)
@TypeConverters(DateConverter::class)
data class PendingFriendAction(
    @PrimaryKey
    val actionId: String = UUID.randomUUID().toString(),
    
    /** Target node ID */
    val targetUserId: String,
    
    /** Target's public key (for verification) */
    val targetPublicKey: String? = null,
    
    /** Target's display name */
    val targetDisplayName: String? = null,
    
    /** Type of action */
    val actionType: FriendActionType,
    
    /** Serialized payload (JSON) */
    val payload: String,
    
    /** Signature of payload */
    val signature: String,
    
    /** Current status */
    val status: PendingActionStatus = PendingActionStatus.QUEUED,
    
    val createdAt: Long = System.currentTimeMillis(),
    
    /** When to attempt next delivery */
    val nextRetryAt: Long = System.currentTimeMillis(),
    
    /** Number of delivery attempts */
    val retryCount: Int = 0,
    
    /** Max retries before giving up (high for offline scenarios) */
    val maxRetries: Int = 100,
    
    /** Last error message */
    val lastError: String? = null,
    
    /** When action completed */
    val completedAt: Long? = null,
    
    /** Last attempt timestamp */
    val lastAttemptAt: Long? = null
) {
    fun canRetry(): Boolean = status == PendingActionStatus.QUEUED && retryCount < maxRetries
    fun isReadyForRetry(now: Long = System.currentTimeMillis()): Boolean = 
        canRetry() && now >= nextRetryAt
    
    /** Calculate next retry time with exponential backoff (max 1 hour) */
    fun calculateNextRetryTime(): Long {
        val backoffMs = minOf(
            (1000L * (1 shl minOf(retryCount, 10))),  // Exponential backoff
            3600000L  // Max 1 hour
        )
        return System.currentTimeMillis() + backoffMs
    }
}
