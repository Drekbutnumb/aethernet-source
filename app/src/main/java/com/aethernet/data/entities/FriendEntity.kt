package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.DateConverter
import java.util.Date

/**
 * Friendship status for mutual-consent handshake
 */
enum class FriendshipStatus {
    PENDING_OUTGOING,    // I sent request, waiting for their acceptance
    PENDING_INCOMING,    // They sent request, waiting for my decision
    PENDING_CONFIRM,     // Both accepted, waiting for final confirmation
    ACCEPTED,            // Mutual friendship confirmed
    BLOCKED,             // I blocked them
    REMOVED              // Friendship ended
}

/**
 * Friend entity - represents a friend relationship in the mesh network
 * Supports offline-first mutual-consent friendship protocol
 */
@Entity(
    tableName = "friends",
    indices = [
        Index(value = ["oduserId"], unique = true),
        Index(value = ["status"]),
        Index(value = ["lastSeenAt"])
    ]
)
@TypeConverters(DateConverter::class)
data class FriendEntity(
    @PrimaryKey
    val oduserId: String,
    
    val displayName: String,
    
    val publicKey: String,
    
    val status: FriendshipStatus = FriendshipStatus.PENDING_OUTGOING,
    
    /** Who initiated the friendship (their node ID or mine) */
    val initiatedBy: String,
    
    /** Link to the original request ID */
    val requestId: String? = null,
    
    val createdAt: Long = System.currentTimeMillis(),
    
    /** When both parties accepted */
    val acceptedAt: Long? = null,
    
    /** When final confirmation received */
    val confirmedAt: Long? = null,
    
    val lastSeenAt: Long = 0L,
    
    val isOnline: Boolean = false,
    
    /** Trust score 0.0-1.0 */
    val trustScore: Float = 1.0f,
    
    /** Both sides verified the handshake */
    val mutuallyVerified: Boolean = false,
    
    /** Notifications muted */
    val isMuted: Boolean = false,
    
    /** Marked as favorite */
    val isFavorite: Boolean = false
) {
    fun isAccepted(): Boolean = status == FriendshipStatus.ACCEPTED
    fun isPending(): Boolean = status in listOf(
        FriendshipStatus.PENDING_OUTGOING,
        FriendshipStatus.PENDING_INCOMING,
        FriendshipStatus.PENDING_CONFIRM
    )
    fun canReceiveMessages(): Boolean = status == FriendshipStatus.ACCEPTED
}
