package com.aethernet.messaging.reliability

import com.aethernet.data.db.dao.MessageDao
import com.aethernet.data.entities.EntityDeliveryStatus
import com.aethernet.data.entities.MediaMessageType
import com.aethernet.data.entities.MessageEntity
import com.aethernet.messaging.ApplicationDeliveryStatus
import com.aethernet.messaging.ApplicationMessagePriority
import com.aethernet.messaging.ApplicationMessageType
import com.aethernet.messaging.Message
import com.aethernet.messaging.toEntity
import com.aethernet.messaging.toMessage
import com.aethernet.network.connection.BandwidthEstimator
import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.RoutingMessagePriority
import com.aethernet.network.routing.SendResult
import com.aethernet.peer.PeerRepository
import com.aethernet.policy.manager.PolicyManager

import com.aethernet.security.EncryptionCodec
import com.aethernet.telemetry.TelemetryExtensions
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Reliable Messenger Implementation
 *
 * Production-grade message delivery system with:
 * - Micro-batching for efficiency
 * - Automatic retry with exponential backoff
 * - Offline queue with network reconnection
 * - Memory pressure awareness
 * - Bandwidth tracking
 * - Comprehensive telemetry
 */
@Singleton
class ReliableMessengerImpl @Inject constructor(
    private val messageDao: MessageDao,
    private val policyManager: PolicyManager,
    private val messageRouter: MessageRouter,
    private val telemetryPipeline: TelemetryPipeline,
    private val telemetryExtensions: TelemetryExtensions,
    private val encryptionCodec: EncryptionCodec,
    private val networkEventBus: NetworkEventBus,
    private val memoryPressureManager: com.aethernet.memory.MemoryPressureManager,
    private val bandwidthEstimator: BandwidthEstimator,
    private val peerRepository: PeerRepository,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val friendDao: com.aethernet.data.db.dao.FriendDao,
    private val batchingController: com.aethernet.network.transport.NetworkBatchingController,
    private val nodeIdentityManager: com.aethernet.core.NodeIdentityManager
) : ReliableMessenger {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val processingJobs = ConcurrentHashMap<String, Job>()
    private var queueProcessorJob: Job? = null

    // Micro-batching for messages
    private val messageBatch = mutableListOf<Message>()
    private val batchLock = Mutex()
    private var batchProcessorJob: Job? = null
    private val batchSize = 3 // Send 2-4 messages at a time
    private val batchTimeout = 50L // Flush after 50ms even if batch not full

    // ═══════════════════════════════════════════════════════════════
    // ACK TRACKING SYSTEM
    // ═══════════════════════════════════════════════════════════════

    // Per-peer ACK tracking with message ID -> CompletableDeferred
    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<AckResult>>()

    // ACK notification channel - dispatcher sends ACKs here
    private val _ackChannel = MutableSharedFlow<AckNotification>(
        replay = 0,
        extraBufferCapacity = 100
    )
    val ackChannel: SharedFlow<AckNotification> = _ackChannel.asSharedFlow()

    // RTT tracking per peer
    private val peerRttMap = ConcurrentHashMap<String, Long>()

    // ACK timeout configuration
    private val defaultAckTimeout = 10_000L // 10 seconds
    private val minAckTimeout = 2_000L
    private val maxAckTimeout = 30_000L

    init {
        // Initialize network batching controller
        initializeBatchingController()
        // Start observing network events for reconnection
        observeNetworkEvents()
        // Start micro-batch processor
        startBatchProcessor()
        // Start ACK listener
        startAckListener()
    }

    /**
     * Listen for incoming ACK notifications and complete pending waiters
     */
    private fun startAckListener() {
        scope.launch {
            _ackChannel.collect { notification ->
                val deferred = pendingAcks.remove(notification.messageId)
                if (deferred != null) {
                    // Calculate RTT
                    val rtt = System.currentTimeMillis() - notification.sentAt
                    peerRttMap[notification.fromPeerId] = rtt

                    deferred.complete(AckResult(
                        success = true,
                        rttMs = rtt,
                        messageId = notification.messageId
                    ))

                    Timber.d("ACK received for ${notification.messageId} from ${notification.fromPeerId}, RTT: ${rtt}ms")
                }
            }
        }
    }

    /**
     * Called by ApplicationMessageDispatcher when ACK message is received
     */
    override suspend fun onAckReceived(fromPeerId: String, messageId: String, sentAt: Long) {
        _ackChannel.emit(AckNotification(
            messageId = messageId,
            fromPeerId = fromPeerId,
            sentAt = sentAt,
            receivedAt = System.currentTimeMillis()
        ))
    }

    /**
     * Send ACK for a received message
     */
    override suspend fun sendAck(toPeerId: String, originalMessageId: String) {
        val ackPayload = buildAckPayload(originalMessageId)

        // Send directly without ACK waiting
        messageRouter.sendMessage(
            destinationId = toPeerId,
            payload = ackPayload,
            encrypted = true,
            priority = RoutingMessagePriority.HIGH
        )
    }

    private fun buildAckPayload(originalMessageId: String): ByteArray {
        return org.json.JSONObject().apply {
            put("ackFor", originalMessageId)
            put("timestamp", System.currentTimeMillis())
        }.toString().toByteArray()
    }

    private fun getLocalPeerId(): String {
        return nodeIdentityManager.localNodeId
    }

    /**
     * Get adaptive timeout based on peer RTT history
     */
    private fun getAdaptiveTimeout(peerId: String): Long {
        val lastRtt = peerRttMap[peerId] ?: return defaultAckTimeout
        // Timeout = 3x RTT with bounds
        return (lastRtt * 3).coerceIn(minAckTimeout, maxAckTimeout)
    }

    override suspend fun send(message: Message): Boolean {
        // FRIEND GATING: Block messages to non-friends (except friend protocol messages)
        if (message.type == ApplicationMessageType.TEXT || message.type == ApplicationMessageType.FILE) {
            val isFriend = friendDao.isFriend(message.recipientPeerId)
            if (!isFriend) {
                Timber.w("BLOCKED: Cannot send ${message.type} to non-friend ${message.recipientPeerId}")
                return false
            }
        }

        return sendInternal(message)
    }

    /**
     * Send friend protocol message - bypasses friend check
     * Used for FRIEND_REQUEST, FRIEND_ACCEPT, FRIEND_CONFIRM
     */
    override suspend fun sendFriendMessage(message: Message): Boolean {
        if (message.type !in listOf(
                ApplicationMessageType.FRIEND_REQUEST,
                ApplicationMessageType.FRIEND_ACCEPT,
                ApplicationMessageType.FRIEND_CONFIRM,
                ApplicationMessageType.CONTROL
            )) {
            Timber.w("sendFriendMessage called with non-friend type: ${message.type}")
            return send(message) // Fall back to gated send
        }

        return sendInternal(message)
    }

    private suspend fun sendInternal(message: Message): Boolean {
        // Store message with generated conversation ID
        val conversationId = generateConversationId(message.senderPeerId, message.recipientPeerId)
        val entity = message.toEntity(conversationId)
        messageDao.insertMessage(entity)

        // Memory pressure check: Adjust batch size based on memory pressure
        val isUnderPressure = memoryPressureManager.isUnderPressure()
        val effectiveBatchSize = if (isUnderPressure) {
            Timber.d("Memory pressure detected, reducing batch size")
            1 // Process immediately under memory pressure
        } else {
            batchSize
        }

        // Add to batch instead of immediate processing
        batchLock.withLock {
            messageBatch.add(message)

            // If batch is full (or under memory pressure), flush immediately
            if (messageBatch.size >= effectiveBatchSize) {
                Timber.d("Batch full (${messageBatch.size}), flushing")
                flushBatch()
            }
        }

        return true
    }

    /**
     * Micro-batch processor
     * Flushes batches on timer to reduce wakeups and improve throughput
     */
    private fun startBatchProcessor() {
        batchProcessorJob = scope.launch {
            while (isActive) {
                delay(batchTimeout)

                batchLock.withLock {
                    if (messageBatch.isNotEmpty()) {
                        Timber.d("Batch timeout, flushing ${messageBatch.size} messages")
                        flushBatch()
                    }
                }
            }
        }
    }

    /**
     * Flush current batch
     * Sends all batched messages together to reduce overhead
     * Memory pressure aware: Limits processing when under pressure
     */
    private fun flushBatch() {
        if (messageBatch.isEmpty()) return

        // Check memory pressure before batch processing
        val isUnderPressure = memoryPressureManager.isUnderPressure()

        val batch = messageBatch.toList()
        messageBatch.clear()

        if (isUnderPressure) {
            Timber.w("Memory pressure detected, limiting batch processing to ${batch.size.coerceAtMost(2)} messages")
            // Under pressure, process fewer messages at once
            val limitedBatch = batch.take(2)
            // Re-queue the rest
            messageBatch.addAll(batch.drop(2))

            Timber.d("Flushing limited batch of ${limitedBatch.size} messages")

            // Process limited batch
            limitedBatch.forEach { message ->
                if (!processingJobs.containsKey(message.id)) {
                    val job = scope.launch {
                        processMessage(message)
                    }
                    processingJobs[message.id] = job
                }
            }
        } else {
            Timber.d("Flushing batch of ${batch.size} messages")

            // Process each message in the batch
            batch.forEach { message ->
                if (!processingJobs.containsKey(message.id)) {
                    val job = scope.launch {
                        processMessage(message)
                    }
                    processingJobs[message.id] = job
                }
            }
        }
    }

    private suspend fun processMessage(message: Message) {
        var attempts = 0

        // AI-based retry reduction for non-critical messages
        val shouldReduceRetries = ai.shouldReduceRetries()
        val maxAttempts = when {
            message.priority == ApplicationMessagePriority.URGENT -> 5 // Always 5 for urgent
            shouldReduceRetries && message.priority == ApplicationMessagePriority.NORMAL -> 2 // Reduce to 2 when energy-constrained
            shouldReduceRetries && message.priority == ApplicationMessagePriority.LOW -> 1 // Only 1 attempt for low priority
            else -> 5 // Normal retry count
        }

        Timber.d("Processing message ${message.id} with maxAttempts=$maxAttempts (priority=${message.priority}, reduceRetries=$shouldReduceRetries)")
        val startTime = System.currentTimeMillis()

        while (attempts < maxAttempts && message.deliveryStatus != ApplicationDeliveryStatus.DELIVERED) {
            try {
                // Get best transport from policy manager
                val transport = policyManager.selectBestTransport(
                    destination = message.recipientPeerId,
                    priority = message.priority.toOrchestratorPriority(),
                    dataSize = message.content.size
                )

                if (transport == null) {
                    delay(getBackoffDelay(attempts))
                    attempts++
                    continue
                }

                // Get peer info for MessageRouter
                val peerInfo = peerRepository.get(message.recipientPeerId)

                // Encrypt if needed
                val payload = message.content

                // Check if we should use batching controller
                val priority = message.priority.toRoutingPriority()
                val useBatching = priority != RoutingMessagePriority.CRITICAL &&
                        priority != RoutingMessagePriority.HIGH &&
                        !message.requiresAck // Don't batch messages that need ACKs

                val sendStartTime = System.currentTimeMillis()
                val sendResult = if (useBatching) {
                    // Use batching controller for normal/low priority messages
                    val outgoingMsg = com.aethernet.network.transport.OutgoingMessage(
                        id = message.id,
                        destination = message.recipientPeerId,
                        payload = payload,
                        priority = when (priority) {
                            RoutingMessagePriority.CRITICAL -> 9
                            RoutingMessagePriority.HIGH -> 7
                            RoutingMessagePriority.NORMAL -> 5
                            RoutingMessagePriority.LOW -> 2
                        }
                    )

                    // Add to batch queue
                    batchingController.addToBatch(outgoingMsg)

                    // Return immediate success - actual send will happen via batch
                    SendResult.Success(0)
                } else {
                    // Send immediately via MessageRouter for high priority/ACK-required
                    messageRouter.sendMessage(
                        peerInfo = peerInfo,
                        payload = payload,
                        encrypted = message.encrypted,
                        priority = priority
                    )
                }
                val sendDuration = System.currentTimeMillis() - sendStartTime

                // Record bandwidth sample
                bandwidthEstimator.recordTransfer(
                    bytesTransferred = payload.size.toLong(),
                    durationMs = sendDuration,
                    rttMs = peerRttMap[message.recipientPeerId] ?: sendDuration,
                    success = sendResult is SendResult.Success
                )

                if (sendResult is SendResult.Success) {
                    // Update status to SENT
                    messageDao.updateDeliveryStatus(
                        messageId = message.id,
                        status = EntityDeliveryStatus.SENT,
                        timestamp = Date()
                    )

                    // Wait for ACK (if required)
                    if (message.requiresAck) {
                        val ackReceived = waitForAck(message.id, timeout = 10000L)
                        if (ackReceived) {
                            messageDao.updateDeliveryStatus(
                                messageId = message.id,
                                status = EntityDeliveryStatus.DELIVERED,
                                timestamp = Date()
                            )

                            // Record success
                            telemetryExtensions.recordMessageDelivered(message.id, attempts + 1)
                            Timber.d("✅ Message ${message.id} delivered after ${attempts + 1} attempts")
                            return
                        }
                    } else {
                        messageDao.updateDeliveryStatus(
                            messageId = message.id,
                            status = EntityDeliveryStatus.DELIVERED,
                            timestamp = Date()
                        )
                        Timber.d("✅ Message ${message.id} sent (no ACK required)")
                        return
                    }
                }

                attempts++
                delay(getBackoffDelay(attempts))

            } catch (e: Exception) {
                Timber.e(e, "Failed to send message ${message.id}, attempt $attempts")
                attempts++
                delay(getBackoffDelay(attempts))
            }
        }

        // Failed after all retries
        messageDao.updateDeliveryStatus(
            messageId = message.id,
            status = EntityDeliveryStatus.FAILED,
            timestamp = Date()
        )
        telemetryExtensions.recordMessageFailed(message.id, attempts)
        Timber.e("❌ Message ${message.id} failed after $attempts attempts")
    }

    /**
     * Offline resend queue flushing
     */
    override fun startProcessing() {
        queueProcessorJob = scope.launch {
            while (isActive) {
                try {
                    // Process pending messages
                    val pendingMessages = messageDao.getPendingMessages()

                    if (pendingMessages.isNotEmpty()) {
                        Timber.d("Processing ${pendingMessages.size} pending messages")
                        pendingMessages.forEach { entity ->
                            if (!processingJobs.containsKey(entity.messageId)) {
                                val message = entity.toMessage()
                                send(message)
                            }
                        }
                    }

                    delay(5000) // Check every 5 seconds
                } catch (e: Exception) {
                    Timber.e(e, "Error in queue processor")
                    delay(10000)
                }
            }
        }
    }

    /**
     * Initialize network batching controller for intelligent message batching
     */
    private fun initializeBatchingController() {
        batchingController.initialize { batchedPayload ->
            // Process batched messages
            batchedPayload.messages.forEach { outgoingMsg ->
                scope.launch {
                    sendViaBatchingController(outgoingMsg)
                }
            }
        }
    }

    /**
     * Send a message that came from the batching controller
     */
    private suspend fun sendViaBatchingController(outgoingMsg: com.aethernet.network.transport.OutgoingMessage) {
        try {
            val peerInfo = peerRepository.get(outgoingMsg.destination)
            val priority = when {
                outgoingMsg.priority >= 8 -> RoutingMessagePriority.CRITICAL
                outgoingMsg.priority >= 5 -> RoutingMessagePriority.HIGH
                else -> RoutingMessagePriority.NORMAL
            }

            val sendResult = messageRouter.sendMessage(
                peerInfo = peerInfo,
                payload = outgoingMsg.payload,
                encrypted = true,
                priority = priority
            )

            when (sendResult) {
                is SendResult.Success -> {
                    updateMessageStatus(outgoingMsg.id, EntityDeliveryStatus.SENT)
                }
                is SendResult.Failure -> {
                    Timber.w("Batched message ${outgoingMsg.id} failed: ${sendResult.reason}")
                    updateMessageStatus(outgoingMsg.id, EntityDeliveryStatus.FAILED)
                }
                else -> {}

            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to send batched message ${outgoingMsg.id}")
        }
    }

    /**
     * Observe network events to trigger queue flushing on reconnection
     */
    private fun observeNetworkEvents() {
        scope.launch {
            networkEventBus.events.collect { event ->
                when (event) {
                    is NetworkEvent.NetworkStarted,
                    is NetworkEvent.PeerConnected,
                    is NetworkEvent.ConnectionEstablished -> {
                        // Network is back! Flush the queue
                        Timber.i("Network reconnected - flushing offline message queue")
                        flushOfflineQueue()
                    }
                    else -> {}
                }
            }
        }
    }

    /**
     * Flush all pending messages when network reconnects
     */
    private suspend fun flushOfflineQueue() {
        try {
            val pendingMessages = messageDao.getPendingMessages()
            Timber.i("Flushing ${pendingMessages.size} offline messages")

            pendingMessages.forEach { entity ->
                val message = entity.toMessage()
                if (!processingJobs.containsKey(message.id)) {
                    send(message)
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Error flushing offline queue")
        }
    }

    override fun stopProcessing() {
        queueProcessorJob?.cancel()
        batchProcessorJob?.cancel()
        processingJobs.values.forEach { it.cancel() }
        processingJobs.clear()
    }

    private suspend fun waitForAck(messageId: String, timeout: Long): Boolean {
        val deferred = CompletableDeferred<AckResult>()
        pendingAcks[messageId] = deferred

        return try {
            withTimeout(timeout) {
                val result = deferred.await()
                result.success
            }
        } catch (e: TimeoutCancellationException) {
            pendingAcks.remove(messageId)
            Timber.w("ACK timeout for message $messageId after ${timeout}ms")
            false
        } catch (e: Exception) {
            pendingAcks.remove(messageId)
            Timber.e(e, "Error waiting for ACK: $messageId")
            false
        }
    }

    /**
     * Update message delivery status in database
     */
    private suspend fun updateMessageStatus(messageId: String, status: EntityDeliveryStatus) {
        try {
            messageDao.updateDeliveryStatus(messageId, status, Date())
        } catch (e: Exception) {
            Timber.e(e, "Failed to update message status: $messageId")
        }
    }

    private fun getBackoffDelay(attempt: Int): Long {
        val base = 1000L
        val jitter = Random.nextLong(0, 500)
        return (base * (1 shl attempt)) + jitter
    }

    /**
     * Generate consistent conversation ID for two peers
     */
    private fun generateConversationId(peer1: String, peer2: String): String {
        return if (peer1 < peer2) "$peer1-$peer2" else "$peer2-$peer1"
    }
}

/**
 * Reliable Messenger Interface
 */
interface ReliableMessenger {
    suspend fun send(message: Message): Boolean
    suspend fun sendFriendMessage(message: Message): Boolean
    fun startProcessing()
    fun stopProcessing()
    suspend fun onAckReceived(fromPeerId: String, messageId: String, sentAt: Long)
    suspend fun sendAck(toPeerId: String, originalMessageId: String)
}

// ═══════════════════════════════════════════════════════════════
// ACK SYSTEM DATA CLASSES
// ═══════════════════════════════════════════════════════════════

data class AckNotification(
    val messageId: String,
    val fromPeerId: String,
    val sentAt: Long,
    val receivedAt: Long
)

data class AckResult(
    val success: Boolean,
    val rttMs: Long,
    val messageId: String
)

// ═══════════════════════════════════════════════════════════════
// HELPER FUNCTIONS
// ═══════════════════════════════════════════════════════════════

/**
 * Convert ApplicationMessagePriority to OrchestratorMessagePriority
 */
private fun ApplicationMessagePriority.toOrchestratorPriority(): com.aethernet.network.orchestrator.OrchestratorMessagePriority {
    return when (this) {
        ApplicationMessagePriority.URGENT -> com.aethernet.network.orchestrator.OrchestratorMessagePriority.CRITICAL
        ApplicationMessagePriority.HIGH -> com.aethernet.network.orchestrator.OrchestratorMessagePriority.HIGH
        ApplicationMessagePriority.NORMAL -> com.aethernet.network.orchestrator.OrchestratorMessagePriority.NORMAL
        ApplicationMessagePriority.LOW -> com.aethernet.network.orchestrator.OrchestratorMessagePriority.LOW
    }
}

/**
 * Convert ApplicationMessagePriority to RoutingMessagePriority
 */
private fun ApplicationMessagePriority.toRoutingPriority(): RoutingMessagePriority {
    return when (this) {
        ApplicationMessagePriority.URGENT -> RoutingMessagePriority.CRITICAL
        ApplicationMessagePriority.HIGH -> RoutingMessagePriority.HIGH
        ApplicationMessagePriority.NORMAL -> RoutingMessagePriority.NORMAL
        ApplicationMessagePriority.LOW -> RoutingMessagePriority.LOW
    }
}

/**
 * Convert MessageEntity to Message for sending
 */
