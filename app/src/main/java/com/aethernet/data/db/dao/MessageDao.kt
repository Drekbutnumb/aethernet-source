package com.aethernet.data.db.dao

import androidx.room.*
import com.aethernet.data.entities.MessageEntity
import com.aethernet.data.entities.MediaMessageType
import com.aethernet.data.entities.EntityDeliveryStatus
import kotlinx.coroutines.flow.Flow
import java.util.Date

/**
 * Data Access Object for MessageEntity
 * Provides comprehensive message management for mesh messaging system
 *
 * Supports:
 * - Conversation-based message retrieval
 * - Delivery status tracking and updates
 * - File transfer progress monitoring
 * - Message search and filtering
 * - Ephemeral message management
 * - Read receipts and reactions
 *
 * @author AetherNet+ Development Team
 * @version 1.0
 */
@Dao
interface MessageDao {

    // ==================== BASIC CRUD OPERATIONS ====================

    /**
     * Get a specific message by ID
     * @param messageId The unique message identifier
     * @return MessageEntity if found, null otherwise
     */
    @Query("SELECT * FROM messages WHERE messageId = :messageId")
    suspend fun getMessage(messageId: String): MessageEntity?

    /**
     * Insert a new message
     * Replaces existing message if conflict occurs
     * @param message The message to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    /**
     * Insert multiple messages in a single transaction
     * @param messages List of messages to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<MessageEntity>)

    /**
     * Update an existing message
     * @param message The message to update
     */
    @Update
    suspend fun updateMessage(message: MessageEntity)
    @Query("DELETE FROM messages WHERE timestamp < :cutoffTime")
    suspend fun deleteMessagesOlderThan(cutoffTime: Long): Int
    /**
     * Delete a specific message
     * @param message The message to delete
     */
    @Delete
    suspend fun deleteMessage(message: MessageEntity)

    /**
     * Delete all messages
     * WARNING: This removes all message history
     */
    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()

    // ==================== CONVERSATION QUERIES ====================

    /**
     * Get all messages in a conversation
     * Returns messages sorted by timestamp (newest first)
     * Excludes deleted messages
     * @param conversationId The conversation identifier
     * @return Flow of messages in the conversation
     */
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getConversationMessages(conversationId: String): Flow<List<MessageEntity>>

    /**
     * Get recent messages from a conversation
     * Limited to specified number of messages
     * @param conversationId The conversation identifier
     * @param limit Maximum number of messages to return
     * @return List of recent messages
     */
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND isDeleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(conversationId: String, limit: Int): List<MessageEntity>

    /**
     * Get all messages with a specific peer
     * Includes both sent and received messages
     * @param peerId The peer identifier
     * @return Flow of messages with this peer
     */
    @Query("SELECT * FROM messages WHERE (senderPeerId = :peerId OR recipientPeerId = :peerId) AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMessagesWithPeer(peerId: String): Flow<List<MessageEntity>>

    /**
     * Get the last message in a conversation
     * Useful for conversation list previews
     * @param conversationId The conversation identifier
     * @return The most recent message, null if none exists
     */
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND isDeleted = 0 ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLastMessage(conversationId: String): MessageEntity?

    /**
     * Get unread message count for a conversation
     * @param conversationId The conversation identifier
     * @param userId The current user's peer ID
     * @return Number of unread messages
     */
    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId AND recipientPeerId = :userId AND readAt IS NULL AND isDeleted = 0")
    suspend fun getUnreadCount(conversationId: String, userId: String): Int

    // ==================== DELIVERY STATUS ====================

    /**
     * Get messages by delivery status
     * @param status The delivery status to filter by
     * @return Flow of messages with the specified status
     */
    @Query("SELECT * FROM messages WHERE deliveryStatus = :status ORDER BY priority DESC, timestamp ASC")
    fun getMessagesByStatus(status: EntityDeliveryStatus): Flow<List<MessageEntity>>

    /**
     * Get pending messages for transmission
     * Returns messages not yet sent, ordered by priority
     * @return List of pending messages
     */
    @Query("SELECT * FROM messages WHERE deliveryStatus = 'PENDING' AND retryCount < maxRetries ORDER BY priority DESC, timestamp ASC")
    suspend fun getPendingMessages(): List<MessageEntity>

    /**
     * Get failed messages that can be retried
     * @return List of retryable failed messages
     */
    @Query("SELECT * FROM messages WHERE deliveryStatus = 'FAILED' AND retryCount < maxRetries ORDER BY priority DESC")
    suspend fun getRetryableMessages(): List<MessageEntity>

    /**
     * Update delivery status of a message
     * @param messageId The message to update
     * @param status New delivery status
     * @param timestamp Status update timestamp
     */
    @Query("UPDATE messages SET deliveryStatus = :status, deliveredAt = :timestamp WHERE messageId = :messageId")
    suspend fun updateDeliveryStatus(messageId: String, status: EntityDeliveryStatus, timestamp: Date)

    /**
     * Mark message as read
     * Updates delivery status and read timestamp
     * @param messageId The message to mark as read
     * @param status Should be READ
     * @param timestamp Read timestamp
     */
    @Query("UPDATE messages SET deliveryStatus = :status, readAt = :timestamp WHERE messageId = :messageId")
    suspend fun markAsRead(messageId: String, status: EntityDeliveryStatus, timestamp: Date)

    /**
     * Mark all messages in a conversation as read
     * @param conversationId The conversation identifier
     * @param userId The current user's peer ID
     * @param timestamp Read timestamp
     * @return Number of messages marked as read
     */
    @Query("UPDATE messages SET deliveryStatus = 'READ', readAt = :timestamp WHERE conversationId = :conversationId AND recipientPeerId = :userId AND readAt IS NULL")
    suspend fun markConversationAsRead(conversationId: String, userId: String, timestamp: Date): Int

    /**
     * Increment retry count for a message
     * @param messageId The message to update
     */
    @Query("UPDATE messages SET retryCount = retryCount + 1 WHERE messageId = :messageId")
    suspend fun incrementRetryCount(messageId: String)

    // ==================== MESSAGE TYPES ====================

    /**
     * Get messages of a specific type in a conversation
     * @param conversationId The conversation identifier
     * @param type Message type (TEXT, IMAGE, VIDEO, etc.)
     * @return Flow of messages of the specified type
     */
    @Query("SELECT * FROM messages WHERE messageType = :type AND conversationId = :conversationId AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMessagesByType(conversationId: String, type: MediaMessageType): Flow<List<MessageEntity>>

    /**
     * Get all media messages (images, videos, audio, files)
     * @param conversationId The conversation identifier
     * @return Flow of media messages
     */
    @Query("SELECT * FROM messages WHERE messageType IN ('IMAGE', 'VIDEO', 'AUDIO', 'FILE') AND conversationId = :conversationId AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMediaMessages(conversationId: String): Flow<List<MessageEntity>>

    /**
     * Get system messages in a conversation
     * @param conversationId The conversation identifier
     * @return Flow of system messages
     */
    @Query("SELECT * FROM messages WHERE messageType = 'SYSTEM' AND conversationId = :conversationId ORDER BY timestamp DESC")
    fun getSystemMessages(conversationId: String): Flow<List<MessageEntity>>

    // ==================== FILE TRANSFERS ====================

    /**
     * Get messages with incomplete file transfers
     * Returns messages with progress < 100%
     * @return List of messages with incomplete transfers
     */
    @Query("SELECT * FROM messages WHERE chunkIds IS NOT NULL AND transferProgress < 100 AND isDeleted = 0")
    suspend fun getIncompleteTransfers(): List<MessageEntity>

    /**
     * Update file transfer progress
     * @param messageId The message to update
     * @param progress Transfer progress percentage (0-100)
     */
    @Query("UPDATE messages SET transferProgress = :progress WHERE messageId = :messageId")
    suspend fun updateTransferProgress(messageId: String, progress: Int)

    /**
     * Get file transfer statistics
     * @param messageId The message to query
     * @return Transfer progress percentage
     */
    @Query("SELECT transferProgress FROM messages WHERE messageId = :messageId")
    suspend fun getTransferProgress(messageId: String): Int?

    // ==================== SEARCH ====================

    /**
     * Search messages by content
     * Full-text search across all messages
     * @param query Search query
     * @param limit Maximum number of results
     * @return List of matching messages
     */
    @Query("SELECT * FROM messages WHERE content LIKE '%' || :query || '%' AND isDeleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    suspend fun searchMessages(query: String, limit: Int): List<MessageEntity>

    /**
     * Search within a specific conversation
     * @param conversationId The conversation to search
     * @param query Search query
     * @return Flow of matching messages
     */
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND content LIKE '%' || :query || '%' AND isDeleted = 0 ORDER BY timestamp DESC")
    fun searchInConversation(conversationId: String, query: String): Flow<List<MessageEntity>>

    /**
     * Search messages by sender
     * @param senderPeerId The sender's peer ID
     * @param query Content search query
     * @return List of matching messages from sender
     */
    @Query("SELECT * FROM messages WHERE senderPeerId = :senderPeerId AND content LIKE '%' || :query || '%' AND isDeleted = 0 ORDER BY timestamp DESC")
    suspend fun searchMessagesBySender(senderPeerId: String, query: String): List<MessageEntity>

    // ==================== STARRED/IMPORTANT ====================

    /**
     * Get all starred messages
     * @return Flow of starred messages
     */
    @Query("SELECT * FROM messages WHERE isStarred = 1 AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getStarredMessages(): Flow<List<MessageEntity>>

    /**
     * Set starred status for a message
     * @param messageId The message to update
     * @param starred True to star, false to unstar
     */
    @Query("UPDATE messages SET isStarred = :starred WHERE messageId = :messageId")
    suspend fun setStarred(messageId: String, starred: Boolean)

    /**
     * Get high priority messages
     * @param minPriority Minimum priority level
     * @return Flow of high priority messages
     */
    @Query("SELECT * FROM messages WHERE priority >= :minPriority AND isDeleted = 0 ORDER BY priority DESC, timestamp DESC")
    fun getHighPriorityMessages(minPriority: Int): Flow<List<MessageEntity>>

    // ==================== SYNC ====================

    /**
     * Get messages that need synchronization
     * @return List of unsynced messages
     */
    @Query("SELECT * FROM messages WHERE needsSync = 1")
    suspend fun getUnsyncedMessages(): List<MessageEntity>

    /**
     * Mark message as synchronized
     * @param messageId The message to update
     * @param version New sync version
     */
    @Query("UPDATE messages SET needsSync = 0, syncVersion = :version WHERE messageId = :messageId")
    suspend fun markSynced(messageId: String, version: Long)

    /**
     * Get messages by sync version
     * @param version Sync version to query
     * @return List of messages at this sync version
     */
    @Query("SELECT * FROM messages WHERE syncVersion = :version")
    suspend fun getMessagesBySyncVersion(version: Long): List<MessageEntity>

    // ==================== EPHEMERAL MESSAGES ====================

    /**
     * Delete expired ephemeral messages
     * @param currentTime Current timestamp
     * @return Number of messages deleted
     */
    @Query("DELETE FROM messages WHERE expiresAt IS NOT NULL AND expiresAt < :currentTime")
    suspend fun deleteExpiredMessages(currentTime: Date): Int

    /**
     * Get ephemeral messages that haven't expired
     * @param currentTime Current timestamp
     * @return Flow of active ephemeral messages
     */
    @Query("SELECT * FROM messages WHERE expiresAt IS NOT NULL AND expiresAt > :currentTime ORDER BY expiresAt ASC")
    fun getEphemeralMessages(currentTime: Date): Flow<List<MessageEntity>>

    /**
     * Get messages expiring soon
     * @param threshold Time threshold
     * @return List of messages expiring soon
     */
    @Query("SELECT * FROM messages WHERE expiresAt IS NOT NULL AND expiresAt < :threshold AND expiresAt > :currentTime")
    suspend fun getMessagesExpiringSoon(threshold: Date, currentTime: Date): List<MessageEntity>

    // ==================== STATISTICS ====================

    /**
     * Get total message count in a conversation
     * @param conversationId The conversation identifier
     * @return Total message count
     */
    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId AND isDeleted = 0")
    suspend fun getMessageCount(conversationId: String): Int

    /**
     * Get pending message count
     * @return Number of messages waiting to be sent
     */
    @Query("SELECT COUNT(*) FROM messages WHERE deliveryStatus = 'PENDING'")
    suspend fun getPendingCount(): Int

    /**
     * Get failed message count
     * @return Number of messages that failed to send
     */
    @Query("SELECT COUNT(*) FROM messages WHERE deliveryStatus = 'FAILED'")
    suspend fun getFailedCount(): Int

    /**
     * Get total data size of messages in a conversation
     * @param conversationId The conversation identifier
     * @return Total size in bytes
     */
    @Query("SELECT SUM(LENGTH(content)) FROM messages WHERE conversationId = :conversationId")
    suspend fun getTotalConversationSize(conversationId: String): Long?

    /**
     * Get message statistics by type
     * @param conversationId The conversation identifier
     * @param type Message type
     * @return Count of messages of this type
     */
    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId AND messageType = :type AND isDeleted = 0")
    suspend fun getMessageCountByType(conversationId: String, type: MediaMessageType): Int

    // ==================== CLEANUP ====================

    /**
     * Delete entire conversation
     * Permanently removes all messages
     * @param conversationId The conversation to delete
     * @return Number of messages deleted
     */
    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteConversation(conversationId: String): Int

    /**
     * Soft delete a message
     * Marks as deleted but keeps in database
     * @param messageId The message to soft delete
     */
    @Query("UPDATE messages SET isDeleted = 1 WHERE messageId = :messageId")
    suspend fun softDeleteMessage(messageId: String)

    /**
     * Purge old deleted messages
     * Permanently removes messages marked as deleted
     * @param threshold Deletion age threshold
     * @return Number of messages purged
     */
    @Query("DELETE FROM messages WHERE isDeleted = 1 AND timestamp < :threshold")
    suspend fun purgeDeletedMessages(threshold: Date): Int

    /**
     * Delete old messages from a conversation
     * Keeps only recent messages
     * @param conversationId The conversation to clean
     * @param keepCount Number of recent messages to keep
     * @return Number of messages deleted
     */
    @Query("DELETE FROM messages WHERE messageId IN (SELECT messageId FROM messages WHERE conversationId = :conversationId ORDER BY timestamp DESC LIMIT -1 OFFSET :keepCount)")
    suspend fun deleteOldMessages(conversationId: String, keepCount: Int): Int

    /**
     * Delete messages exceeding retry limit
     * @return Number of messages deleted
     */
    @Query("DELETE FROM messages WHERE retryCount >= maxRetries AND deliveryStatus = 'FAILED'")
    suspend fun deleteExhaustedRetries(): Int

    // ═══════════════════════════════════════════════════════════════
    // SHARED CONTENT COUNTS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Count media messages (images/videos) with a peer
     */
    @Query("SELECT COUNT(*) FROM messages WHERE (senderPeerId = :peerId OR recipientPeerId = :peerId) AND messageType IN ('IMAGE', 'VIDEO')")
    suspend fun countMediaMessages(peerId: String): Int

    /**
     * Count file messages with a peer
     */
    @Query("SELECT COUNT(*) FROM messages WHERE (senderPeerId = :peerId OR recipientPeerId = :peerId) AND messageType = 'FILE'")
    suspend fun countFileMessages(peerId: String): Int

    /**
     * Count messages containing links with a peer
     */
    @Query("SELECT COUNT(*) FROM messages WHERE (senderPeerId = :peerId OR recipientPeerId = :peerId) AND content LIKE '%http%'")
    suspend fun countLinkMessages(peerId: String): Int
}