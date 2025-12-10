package com.aethernet.data.repository

import com.aethernet.core.NodeIdentityManager
import com.aethernet.data.db.dao.MessageDao
import com.aethernet.data.entities.MessageEntity
import com.aethernet.data.entities.EntityDeliveryStatus
import com.aethernet.data.entities.MediaMessageType
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.MessageEvent
import com.aethernet.network.routing.RoutingMessagePriority
import com.aethernet.peer.PeerRepository
import com.aethernet.security.CryptoManager
import com.aethernet.network.routing.MessageRouter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * MessageRepository - Business logic layer for messaging
 *
 * Bridges MessageRouter ↔ MessageDao
 * Handles encryption, delivery tracking, and coordination
 *
 * NO DUPLICATE DAO METHODS - Only business logic!
 */
@Singleton
class MessageRepository @Inject constructor(
    private val messageDao: MessageDao,
    private val cryptoManager: CryptoManager,
    private val messageRouter: MessageRouter,
    private val eventBus: NetworkEventBus,
    private val scope: CoroutineScope,
    private val friendDao: com.aethernet.data.db.dao.FriendDao,
    private val peerRepository: PeerRepository,
    private val nodeIdentityManager: NodeIdentityManager  // ADD THIS

) {

    // ==================== MESSAGE SENDING (Business Logic) ====================

    /**
     * Send message with encryption and delivery tracking
     * BUSINESS LOGIC: encryption + routing + tracking
     * FRIEND GATING: Only sends to accepted friends
     */
    suspend fun sendEncryptedMessage(
        conversationId: String,
        recipientId: String,
        content: String,
        priority: Int = 5
    ): Result<MessageEntity> {
        // FRIEND GATING: Block messages to non-friends
        if (!friendDao.isFriend(recipientId)) {
            Timber.w("BLOCKED: Cannot send message to non-friend $recipientId")
            return Result.failure(SecurityException("Cannot send message to non-friend"))
        }

        return try {
            // Encrypt content
            val encryptedContent = cryptoManager.encrypt(content.toByteArray(), recipientId.toByteArray())

            // Create message entity
            val message = MessageEntity(
                messageId = UUID.randomUUID().toString(),
                conversationId = conversationId,
                senderPeerId = getCurrentUserId(),
                recipientPeerId = recipientId,
                messageType = MediaMessageType.TEXT,
                content = android.util.Base64.encodeToString(encryptedContent, android.util.Base64.NO_WRAP),
                timestamp = Date(),
                deliveryStatus = EntityDeliveryStatus.PENDING,
                isEncrypted = true,
                priority = priority,
                needsSync = true
            )

            // Save to database
            messageDao.insertMessage(message)

            // Route message through mesh
            messageRouter.sendMessage(
                destinationId = recipientId,
                payload = encryptedContent,
                priority = RoutingMessagePriority.NORMAL
            )

            // Emit event
            eventBus.emitMessageSent(message.messageId)

            Timber.d("Message sent: ${message.messageId}")
            Result.success(message)

        } catch (e: Exception) {
            Timber.e(e, "Failed to send message")
            Result.failure(e)
        }
    }

    /**
     * Get conversation with decrypted messages
     * BUSINESS LOGIC: decryption + message enrichment
     */
    fun getConversationDecrypted(conversationId: String): Flow<List<DecryptedMessage>> {
        return messageDao.getConversationMessages(conversationId)
            .map { messages ->
                messages.map { msg ->
                    DecryptedMessage(
                        entity = msg,
                        decryptedContent = if (msg.isEncrypted) {
                            try {
                                String(cryptoManager.decrypt(
                                    android.util.Base64.decode(msg.content, android.util.Base64.NO_WRAP),
                                    msg.senderPeerId.toByteArray()
                                ))
                            } catch (e: Exception) {
                                "[Decryption failed]"
                            }
                        } else {
                            msg.content
                        }
                    )
                }
            }
    }

    /**
     * Process incoming message
     * BUSINESS LOGIC: validation + decryption + deduplication
     */
    suspend fun processIncomingMessage(
        senderId: String,
        encryptedPayload: ByteArray,
        messageId: String
    ): Result<MessageEntity> {
        return try {
            // Check for duplicate
            val existing = messageDao.getMessage(messageId)
            if (existing != null) {
                return Result.success(existing)
            }

            // Decrypt payload
            val decrypted = cryptoManager.decrypt(
                encryptedPayload,
                senderId.toByteArray()
            )

            // Create message
            val message = MessageEntity(
                messageId = messageId,
                conversationId = "conv_$senderId",
                senderPeerId = senderId,
                recipientPeerId = getCurrentUserId(),
                messageType = MediaMessageType.TEXT,
                content = String(encryptedPayload),
                timestamp = Date(),
                deliveryStatus = EntityDeliveryStatus.DELIVERED ,
                isEncrypted = true,
                needsSync = true
            )

            // Save
            messageDao.insertMessage(message)

            // Mark as delivered
            updateMessageDeliveryWithAck(messageId, EntityDeliveryStatus.DELIVERED)

            // Emit event
            eventBus.emitMessageReceived(messageId, senderId)

            Timber.d("Message received: $messageId")
            Result.success(message)

        } catch (e: Exception) {
            Timber.e(e, "Failed to process incoming message")
            Result.failure(e)
        }
    }

    /**
     * Update delivery status with acknowledgment
     * BUSINESS LOGIC: status update + network ACK + retry logic
     */
    suspend fun updateMessageDeliveryWithAck(
        messageId: String,
        status: EntityDeliveryStatus
    ): Result<Unit> {
        return try {
            val message = messageDao.getMessage(messageId)
                ?: return Result.failure(Exception("Message not found"))

            // Update in database
            messageDao.updateDeliveryStatus(messageId, status, Date())

            // Send ACK if delivered/read
            if (status in listOf(EntityDeliveryStatus.DELIVERED, EntityDeliveryStatus.READ)) {
                messageRouter.sendAck(message.senderPeerId, messageId)
            }

            // Emit event
            eventBus.emitDeliveryStatusChanged(messageId, status)

            Timber.d("Message $messageId status: $status")
            Result.success(Unit)

        } catch (e: Exception) {
            Timber.e(e, "Failed to update delivery status")
            Result.failure(e)
        }
    }

    /**
     * Mark conversation as read with bulk update
     * BUSINESS LOGIC: bulk operation + notification suppression
     */
    suspend fun markConversationReadBulk(conversationId: String): Int {
        return try {
            val userId = getCurrentUserId()
            val count = messageDao.markConversationAsRead(
                conversationId,
                userId,
                Date()
            )

            // Emit single event for efficiency
            eventBus.emitConversationRead(conversationId, count)

            Timber.d("Marked $count messages as read in $conversationId")
            count

        } catch (e: Exception) {
            Timber.e(e, "Failed to mark conversation as read")
            0
        }
    }

    /**
     * Retry failed messages with exponential backoff
     * BUSINESS LOGIC: retry strategy + backoff calculation
     */
    suspend fun retryFailedMessages(): List<String> {
        return try {
            val failed = messageDao.getRetryableMessages()
            val retried = mutableListOf<String>()

            failed.forEach { message ->
                // FRIEND GATING: Skip retry for non-friends
                if (!friendDao.isFriend(message.recipientPeerId)) {
                    Timber.w("SKIP RETRY: Recipient ${message.recipientPeerId} is not a friend")
                    return@forEach
                }

                // Calculate backoff
                val backoffMs = calculateBackoff(message.retryCount)
                val timeSinceFailure = System.currentTimeMillis() - message.timestamp.time

                if (timeSinceFailure >= backoffMs) {
                    // Increment retry count
                    messageDao.incrementRetryCount(message.messageId)

                    // Attempt resend
                    messageRouter.sendMessage(
                        destinationId = message.recipientPeerId,
                        payload = message.content.toByteArray(),
                        priority = when (message.priority) {
                            in 1..3 -> RoutingMessagePriority.LOW
                            in 4..6 -> RoutingMessagePriority.NORMAL
                            in 7..8 -> RoutingMessagePriority.HIGH
                            else -> RoutingMessagePriority.CRITICAL
                        }
                    )

                    retried.add(message.messageId)
                }
            }

            Timber.d("Retried ${retried.size} messages")
            retried

        } catch (e: Exception) {
            Timber.e(e, "Failed to retry messages")
            emptyList()
        }
    }

    /**
     * Search messages with context
     * BUSINESS LOGIC: search + context extraction + relevance scoring
     */
    suspend fun searchMessagesWithContext(
        query: String,
        limit: Int = 50
    ): List<MessageSearchResult> {
        return try {
            val results = messageDao.searchMessages(query, limit)

            results.map { message ->
                MessageSearchResult(
                    message = message,
                    matchedText = extractMatchContext(message.content, query),
                    relevanceScore = calculateRelevance(message, query)
                )
            }.sortedByDescending { it.relevanceScore }

        } catch (e: Exception) {
            Timber.e(e, "Search failed")
            emptyList()
        }
    }

    /**
     * Auto-cleanup old ephemeral messages
     * BUSINESS LOGIC: scheduled cleanup + analytics
     */
    suspend fun autoCleanupEphemeral(): Int {
        return try {
            val deleted = messageDao.deleteExpiredMessages(Date())

            if (deleted > 0) {
                eventBus.emitMessagesDeleted(deleted)
                Timber.d("Auto-deleted $deleted ephemeral messages")
            }

            deleted
        } catch (e: Exception) {
            Timber.e(e, "Cleanup failed")
            0
        }
    }

    // ==================== HELPER METHODS ====================

    private fun getCurrentUserId(): String {
        return nodeIdentityManager.localNodeId
    }

    private fun calculateBackoff(retryCount: Int): Long {
        // Exponential backoff: 1s, 2s, 4s, 8s, ...
        return (1000L * (1 shl retryCount.coerceAtMost(10)))
    }

    private fun extractMatchContext(content: String, query: String): String {
        val index = content.indexOf(query, ignoreCase = true)
        if (index == -1) return content.take(100)

        val start = (index - 50).coerceAtLeast(0)
        val end = (index + query.length + 50).coerceAtMost(content.length)
        return content.substring(start, end)
    }

    private fun calculateRelevance(message: MessageEntity, query: String): Float {
        var score = 0f

        // Exact match bonus
        if (message.content.contains(query, ignoreCase = true)) score += 1.0f

        // Recency bonus
        val daysSince = (System.currentTimeMillis() - message.timestamp.time) / (1000 * 60 * 60 * 24)
        score += (1.0f / (daysSince + 1))

        // Priority bonus
        score += (message.priority / 10f)

        return score
    }

    // ═══════════════════════════════════════════════════════════════
    // SHARED CONTENT COUNTS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Get count of shared media (images/videos) with a peer
     */
    suspend fun getSharedMediaCount(peerId: String): Int {
        return messageDao.countMediaMessages(peerId)
    }

    /**
     * Get count of shared files with a peer
     */
    suspend fun getSharedFileCount(peerId: String): Int {
        return messageDao.countFileMessages(peerId)
    }

    /**
     * Get count of shared links with a peer
     */
    suspend fun getSharedLinkCount(peerId: String): Int {
        return messageDao.countLinkMessages(peerId)
    }

    /**
     * Data classes
     */
    data class DecryptedMessage(
        val entity: MessageEntity,
        val decryptedContent: String
    )

    data class MessageSearchResult(
        val message: MessageEntity,
        val matchedText: String,
        val relevanceScore: Float
    )
}

// Extension functions
private fun NetworkEventBus.emitMessageSent(messageId: String) {
    emit(MessageEvent.MessageSent(
        messageId = messageId,
        peerId = "local"
    ))
}

private fun NetworkEventBus.emitMessageReceived(messageId: String, senderId: String) {
    emit(MessageEvent.MessageReceived(
        messageId = messageId,
        peerId = senderId
    ))
}

private fun NetworkEventBus.emitDeliveryStatusChanged(messageId: String, status: EntityDeliveryStatus) {
    emit(MessageEvent.DeliveryStatusChanged(
        messageId = messageId,
        peerId = "",
        status = status.name,
        retryCount = 0
    ))
}

private fun NetworkEventBus.emitConversationRead(conversationId: String, count: Int) {
    emit(MessageEvent.ConversationRead(
        conversationId = conversationId,
        messageCount = count
    ))
}

private fun NetworkEventBus.emitMessagesDeleted(count: Int) {
    emit(MessageEvent.MessagesDeleted(
        count = count,
        scope = "cleanup"
    ))
}

private fun MessageRouter.sendAck(peerId: String, messageId: String) {
    // Use coroutine scope to send ACK asynchronously
    kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        try {
            // Create ACK payload with messageId
            val ackPayload = "ACK:$messageId".toByteArray()

            // Send via existing MessageRouter infrastructure
            // Using high priority for ACKs
            sendMessage(
                destinationId = peerId,
                payload = ackPayload,
                route = null,
                encrypted = false,
                priority = RoutingMessagePriority.HIGH
            )

            Timber.d("ACK sent for message $messageId to peer $peerId")
        } catch (e: Exception) {
            Timber.e(e, "Failed to send ACK for message $messageId")
        }
    }
}