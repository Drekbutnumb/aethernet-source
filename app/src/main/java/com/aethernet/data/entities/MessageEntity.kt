package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.DateConverter
import com.aethernet.data.db.converters.MessageTypeConverter
import java.util.Date



/**
 * Room entity representing messages in the mesh network
 * Handles text messages, file transfers, and system messages
 * Supports offline messaging with sync capabilities
 */
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = PeerEntity::class,
            parentColumns = ["peerId"],
            childColumns = ["senderPeerId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PeerEntity::class,
            parentColumns = ["peerId"],
            childColumns = ["recipientPeerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["senderPeerId"]),
        Index(value = ["recipientPeerId"]),
        Index(value = ["conversationId"]),
        Index(value = ["timestamp"]),
        Index(value = ["deliveryStatus"]),
        Index(value = ["needsSync"])
    ]
)
@TypeConverters(DateConverter::class, MessageTypeConverter::class)
data class MessageEntity(
    /**
     * Unique message identifier
     */
    @PrimaryKey
    val messageId: String,
    
    /**
     * Conversation/thread identifier for grouping messages
     */
    val conversationId: String,
    
    /**
     * Sender's peer ID
     */
    val senderPeerId: String,
    
    /**
     * Recipient's peer ID (or group ID for group messages)
     */
    val recipientPeerId: String,
    
    /**
     * Message type (TEXT, FILE, IMAGE, AUDIO, VIDEO, SYSTEM)
     */
    val messageType: MediaMessageType = MediaMessageType.TEXT,
    
    /**
     * Actual message content (encrypted)
     */
    val content: String,
    
    /**
     * Unencrypted preview for notifications (optional)
     */
    val preview: String? = null,
    
    /**
     * Message timestamp
     */
    val timestamp: Date = Date(),
    
    /**
     * Delivery status
     * PENDING: Message queued for sending
     * SENT: Message sent to network
     * DELIVERED: Message delivered to recipient
     * READ: Message read by recipient
     * FAILED: Message delivery failed
     */
    val deliveryStatus: EntityDeliveryStatus = EntityDeliveryStatus.PENDING,
    
    /**
     * Timestamp when message was delivered
     */
    val deliveredAt: Date? = null,
    
    /**
     * Timestamp when message was read
     */
    val readAt: Date? = null,
    
    /**
     * Whether this message needs to be synced
     */
    val needsSync: Boolean = false,
    
    /**
     * Whether message is encrypted
     */
    val isEncrypted: Boolean = true,
    
    /**
     * Encryption key ID used for this message
     */
    val encryptionKeyId: String? = null,
    
    /**
     * Initialization Vector for AES-GCM encryption
     */
    val encryptionIV: String? = null,
    
    /**
     * Message sequence number for replay protection
     */
    val sequenceNumber: Long = 0L,
    
    /**
     * Message signature for verification
     */
    val signature: String? = null,
    
    /**
     * File information for file/media messages (JSON)
     * Contains: filename, size, mimeType, checksum
     */
    val fileInfo: String? = null,
    
    /**
     * File transfer progress (0-100)
     */
    val transferProgress: Int = 0,
    
    /**
     * Local file path for downloaded/cached files
     */
    val localFilePath: String? = null,
    
    /**
     * Cloud storage file key (for cloud-uploaded files)
     */
    val cloudFileKey: String? = null,
    
    /**
     * Reply to message ID (for threaded conversations)
     */
    val replyToMessageId: String? = null,
    
    /**
     * Whether message has been edited
     */
    val isEdited: Boolean = false,
    
    /**
     * Timestamp of last edit
     */
    val editedAt: Date? = null,
    
    /**
     * Whether message has been deleted
     */
    val isDeleted: Boolean = false,
    
    /**
     * Message priority (0-10, higher = more important)
     */
    val priority: Int = 5,
    
    /**
     * TTL (Time To Live) in seconds for ephemeral messages
     */
    val ttlSeconds: Long? = null,
    
    /**
     * Expiration timestamp for ephemeral messages
     */
    val expiresAt: Date? = null,
    
    /**
     * Number of retry attempts for failed messages
     */
    val retryCount: Int = 0,
    
    /**
     * Maximum retry attempts allowed
     */
    val maxRetries: Int = 3,
    
    /**
     * Route used to deliver this message (peer IDs comma-separated)
     */
    val routePath: String? = null,
    
    /**
     * Transport method used (WIFI_DIRECT, BLUETOOTH, NEARBY)
     */
    val transportUsed: String? = null,
    
    /**
     * Message chunks for large messages (JSON array of chunk IDs)
     */
    val chunkIds: String? = null,
    
    /**
     * Whether this is a broadcast message
     */
    val isBroadcast: Boolean = false,
    
    /**
     * Reactions to this message (JSON)
     */
    val reactions: String? = null,
    
    /**
     * Forward count for this message
     */
    val forwardCount: Int = 0,
    
    /**
     * Custom metadata (JSON)
     */
    val metadata: String? = null,
    
    /**
     * Sync version for conflict resolution
     */
    val syncVersion: Long = 0L,
    
    /**
     * Device ID that created this message
     */
    val sourceDeviceId: String? = null,
    
    /**
     * Whether message is starred/important
     */
    val isStarred: Boolean = false,
    
    /**
     * Error message if delivery failed
     */
    val errorMessage: String? = null
) {
    /**
     * Check if message is pending delivery
     */
    fun isPending(): Boolean = deliveryStatus == EntityDeliveryStatus.PENDING
    
    /**
     * Check if message delivery failed
     */
    fun hasFailed(): Boolean = deliveryStatus == EntityDeliveryStatus.FAILED
    
    /**
     * Check if message can be retried
     */
    fun canRetry(): Boolean = hasFailed() && retryCount < maxRetries
    
    /**
     * Check if message is ephemeral and expired
     */
    fun isExpired(): Boolean = expiresAt?.let { it.before(Date()) } ?: false
    
    /**
     * Check if this is a media message
     */
    fun isMediaMessage(): Boolean = messageType in listOf(
        MediaMessageType.IMAGE,
        MediaMessageType.VIDEO,
        MediaMessageType.AUDIO,
        MediaMessageType.FILE
    )
}

/**
 * Enum representing message types
 */
enum class MediaMessageType {
    TEXT,
    IMAGE,
    VIDEO,
    AUDIO,
    FILE,
    LOCATION,
    CONTACT,
    SYSTEM,
    TYPING_INDICATOR,
    READ_RECEIPT,
    DELIVERY_RECEIPT
}

/**
 * Enum representing message delivery status
 */
enum class EntityDeliveryStatus {
    PENDING,
    SENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED,
    EXPIRED
}
