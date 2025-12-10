package com.aethernet.messaging

import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.db.dao.MessageDao
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.friends.service.FriendsService
import com.aethernet.messaging.reliability.ReliableMessenger
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.ReceivedMessage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ApplicationMessageDispatcher - Routes incoming messages to appropriate handlers
 * 
 * Responsibilities:
 * 1. Listen to MessageRouter.receivedMessages
 * 2. Dispatch FRIEND_REQUEST/ACCEPT/CONFIRM to FriendsService
 * 3. Handle ACK messages and notify ReliableMessenger
 * 4. Gate TEXT/FILE messages by friendship status
 * 5. Route chat messages to MessageDao for storage
 */
@Singleton
class ApplicationMessageDispatcher @Inject constructor(
    private val messageRouter: MessageRouter,
    private val friendsService: FriendsService,
    private val friendDao: FriendDao,
    private val messageDao: MessageDao,
    private val reliableMessenger: ReliableMessenger
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isRunning = false
    
    /**
     * Start listening for incoming messages
     */
    fun start() {
        if (isRunning) {
            Timber.w("ApplicationMessageDispatcher already running")
            return
        }
        
        isRunning = true
        Timber.i("ApplicationMessageDispatcher starting")
        
        scope.launch {
            messageRouter.receivedMessages
                .catch { e ->
                    Timber.e(e, "Error in message stream")
                }
                .collect { received ->
                    handleReceivedMessage(received)
                }
        }
    }
    
    /**
     * Stop the dispatcher
     */
    fun stop() {
        isRunning = false
        scope.cancel()
        Timber.i("ApplicationMessageDispatcher stopped")
    }
    
    /**
     * Handle incoming message based on type
     */
    private suspend fun handleReceivedMessage(received: ReceivedMessage) {
        // Skip control/routing/discovery messages - they're handled by MessageRouter
        if (received.isControl || received.isRouting || received.isDiscovery) {
            return
        }
        
        val payload = received.payload
        if (payload.isEmpty()) {
            Timber.w("Empty payload from ${received.fromPeerId}")
            return
        }
        
        // Check first byte for message type
        val typeByte = payload[0].toInt() and 0xFF
        
        when (typeByte) {
            0x01 -> { // FRIEND_REQUEST
                Timber.i("Received FRIEND_REQUEST from ${received.fromPeerId}")
                friendsService.handleIncomingRequest(received.fromPeerId, payload)
            }
            
            0x02 -> { // FRIEND_ACCEPT
                Timber.i("Received FRIEND_ACCEPT from ${received.fromPeerId}")
                friendsService.handleIncomingAcceptance(received.fromPeerId, payload)
            }
            
            0x03 -> { // FRIEND_CONFIRM
                Timber.i("Received FRIEND_CONFIRM from ${received.fromPeerId}")
                friendsService.handleIncomingConfirmation(received.fromPeerId, payload)
            }
            
            0x30 -> { // ACK
                Timber.d("Received ACK from ${received.fromPeerId}")
                handleAckMessage(received)
            }
            
            else -> {
                // Regular data message - check friendship
                handleDataMessage(received)
            }
        }
    }
    
    /**
     * Handle ACK message - notify ReliableMessenger
     */
    private suspend fun handleAckMessage(received: ReceivedMessage) {
        try {
            val payload = received.payload
            // Skip type byte, parse JSON
            val jsonStr = String(payload.drop(1).toByteArray(), Charsets.UTF_8)
            val json = JSONObject(jsonStr)
            
            val originalMessageId = json.getString("ackFor")
            val sentAt = json.optLong("timestamp", System.currentTimeMillis())
            
            // Notify ReliableMessenger
            reliableMessenger.onAckReceived(
                fromPeerId = received.fromPeerId,
                messageId = originalMessageId,
                sentAt = sentAt
            )
            
            Timber.d("ACK processed: $originalMessageId from ${received.fromPeerId}")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to process ACK message")
        }
    }
    
    /**
     * Handle regular data message with friend gating
     */
    private suspend fun handleDataMessage(received: ReceivedMessage) {
        val fromPeerId = received.fromPeerId
        
        // Check if sender is an accepted friend
        val friend = friendDao.getFriend(fromPeerId)
        
        if (friend == null || friend.status != FriendshipStatus.ACCEPTED) {
            Timber.w("BLOCKED: Dropping message from non-friend $fromPeerId")
            return
        }
        
        // Update last seen
        friendDao.updateOnlineStatus(fromPeerId, true, System.currentTimeMillis())
        
        // Store the message
        val conversationId = generateConversationId(received.sourceId, fromPeerId)
        
        val message = Message(
            id = "${received.sourceId}-${received.sequenceNumber}",
            senderPeerId = received.sourceId,
            recipientPeerId = fromPeerId,
            content = received.payload,
            timestamp = received.timestamp,
            type = ApplicationMessageType.TEXT,
            deliveryStatus = ApplicationDeliveryStatus.DELIVERED
        )
        
        val entity = message.toEntity(conversationId)
        messageDao.insertMessage(entity)
        
        // Send ACK back to sender
        reliableMessenger.sendAck(fromPeerId, message.id)
        
        Timber.d("Stored message from friend $fromPeerId, ACK sent")
    }
    
    /**
     * Generate consistent conversation ID for two peers
     */
    private fun generateConversationId(peer1: String, peer2: String): String {
        return if (peer1 < peer2) {
            "$peer1-$peer2"
        } else {
            "$peer2-$peer1"
        }
    }
}
