package com.aethernet.network.routing

import com.aethernet.topology.NodeRole
import com.aethernet.topology.NodeRoleAssigner
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.PriorityBlockingQueue
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber



/**
 * Store-and-Forward Manager for Buffer Nodes
 *
 * Holds messages for disconnected peers and forwards when they reconnect
 * Integrates with ReliableMessenger's undelivered store
 */
@Singleton
class StoreAndForwardManager @Inject constructor(
    // Optional: Memory pressure management for disk spooling
    private val memoryPressureManager: com.aethernet.memory.MemoryPressureManager? = null
) {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    data class BufferedMessage(
        val messageId: String,
        val destinationId: String,
        val payload: ByteArray,
        val priority: Int,
        val storedAt: Long,
        val ttlMs: Long,
        val attemptCount: Int = 0
    ) : Comparable<BufferedMessage> {
        override fun compareTo(other: BufferedMessage): Int {
            // Higher priority first, then older messages first
            return if (priority != other.priority) {
                other.priority - priority
            } else {
                storedAt.compareTo(other.storedAt)
            }
        }
    }

    // Buffer storage per destination
    // Buffer storage per destination
    private val buffers = ConcurrentHashMap<String, PriorityBlockingQueue<BufferedMessage>>()

    // Node roles
    // Node roles
    private val nodeRoles = ConcurrentHashMap<String, NodeRole>()
    private var localNodeRole = NodeRole.STANDARD

    // Storage limits
    // Storage limits
    private val maxMessagesPerDestination = 50
    private val maxTotalMessages = 500
    private val defaultTTLMs = 3600_000L  // 1 hour
    private val maxTTLMs = 86400_000L  // 24 hours
    fun initialize() {
        scope.launch {
            // Start message queue processing
        }
    }
    /**
     * Store message for later delivery
     * Only if local node is BUFFER role
     *
     * PERFORMANCE ENHANCEMENT: Uses disk spooling when under memory pressure
     */
    suspend fun bufferMessage(
        messageId: String,
        destinationId: String,
        payload: ByteArray,
        priority: Int = 5,
        ttlMs: Long = defaultTTLMs
    ): Boolean {
        // Only buffer if we're a BUFFER node
        if (localNodeRole != NodeRole.BUFFER) {
            Timber.d("Not a buffer node, cannot store message")
            return false
        }

        // ENHANCEMENT: Check memory pressure before buffering
        if (memoryPressureManager != null && memoryPressureManager.isUnderPressure()) {
            // Try to spool large messages to disk when under memory pressure
            if (memoryPressureManager.spoolToDisk(messageId, payload)) {
                Timber.i("Message $messageId spooled to disk (memory pressure)")
                // Still add to queue but with empty payload (reference only)
                val message = BufferedMessage(
                    messageId = messageId,
                    destinationId = destinationId,
                    payload = ByteArray(0),  // Empty - actual data on disk
                    priority = priority,
                    storedAt = System.currentTimeMillis(),
                    ttlMs = ttlMs.coerceAtMost(maxTTLMs)
                )
                buffers.getOrPut(destinationId) { PriorityBlockingQueue() }.offer(message)
                return true
            }
        }

        // Check global limit (with adaptive limit based on memory)
        val totalMessages = buffers.values.sumOf { it.size }
        val effectiveMaxMessages = memoryPressureManager?.getAdaptiveCacheLimit(maxTotalMessages) ?: maxTotalMessages

        if (totalMessages >= effectiveMaxMessages) {
            Timber.w("Buffer full, cannot store message for $destinationId")
            return false
        }

        val queue = buffers.getOrPut(destinationId) { PriorityBlockingQueue() }

        // Check per-destination limit
        if (queue.size >= maxMessagesPerDestination) {
            Timber.w("Destination buffer full for $destinationId")
            return false
        }

        val message = BufferedMessage(
            messageId = messageId,
            destinationId = destinationId,
            payload = payload,
            priority = priority,
            storedAt = System.currentTimeMillis(),
            ttlMs = ttlMs.coerceAtMost(maxTTLMs)
        )

        queue.offer(message)
        Timber.i("Buffered message $messageId for $destinationId (queue size: ${queue.size})")
        return true
    }

    /**
     * Retrieve buffered messages for destination
     * Called when destination comes online
     *
     * PERFORMANCE ENHANCEMENT: Reads spooled messages from disk when needed
     */
    suspend fun retrieveMessages(destinationId: String): List<BufferedMessage> {
        val queue = buffers[destinationId] ?: return emptyList()

        val messages = mutableListOf<BufferedMessage>()
        val now = System.currentTimeMillis()

        // Drain queue and filter expired
        while (queue.isNotEmpty()) {
            val message = queue.poll() ?: break

            if (now - message.storedAt < message.ttlMs) {
                // ENHANCEMENT: If payload is empty, try to read from disk spool
                val actualPayload = if (message.payload.isEmpty() && memoryPressureManager != null) {
                    memoryPressureManager.readFromSpool(message.messageId) ?: message.payload
                } else {
                    message.payload
                }

                messages.add(message.copy(payload = actualPayload))
            } else {
                Timber.d("Message ${message.messageId} expired (TTL exceeded)")
                // Cleanup spooled file if expired
                memoryPressureManager?.readFromSpool(message.messageId)
            }
        }

        Timber.i("Retrieved ${messages.size} buffered messages for $destinationId")
        return messages
    }

    /**
     * Forward buffered messages when peer reconnects
     */
    suspend fun forwardBufferedMessages(
        destinationId: String,
        sendFunction: suspend (ByteArray) -> Boolean
    ): Int {
        val messages = retrieveMessages(destinationId)
        var successCount = 0

        for (message in messages) {
            try {
                val success = sendFunction(message.payload)

                if (success) {
                    successCount++
                    Timber.d("Forwarded buffered message ${message.messageId}")
                } else {
                    // Re-buffer with incremented attempt count
                    if (message.attemptCount < 3) {
                        bufferMessage(
                            messageId = message.messageId,
                            destinationId = destinationId,
                            payload = message.payload,
                            priority = message.priority,
                            ttlMs = message.ttlMs - (System.currentTimeMillis() - message.storedAt)
                        )
                    } else {
                        Timber.w("Message ${message.messageId} failed 3 times, dropping")
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Error forwarding message ${message.messageId}")
            }

            // Small delay between sends to avoid flooding
            delay(50)
        }

        Timber.i("Forwarded $successCount/${messages.size} buffered messages to $destinationId")
        return successCount
    }

    /**
     * Update local node role
     */
    fun updateLocalRole(role: NodeRole) {
        val oldRole = localNodeRole
        localNodeRole = role

        if (role != NodeRole.BUFFER && oldRole == NodeRole.BUFFER) {
            Timber.w("Demoted from BUFFER role, clearing ${buffers.size} buffers")
            buffers.clear()
        }

        Timber.i("Local node role updated: $oldRole -> $role")
    }

    /**
     * Update remote node role
     */
    fun updateNodeRole(nodeId: String, role: NodeRole) {
        nodeRoles.put(nodeId, role)
    }

    /**
     * Check if node is a buffer node
     */
    fun isBufferNode(nodeId: String): Boolean {
        return nodeRoles[nodeId] == NodeRole.BUFFER
    }

    /**
     * Get list of buffer nodes in network
     */
    fun getBufferNodes(): List<String> {
        return nodeRoles.filter { it.value == NodeRole.BUFFER }.keys.toList()
    }

    /**
     * Cleanup expired messages periodically
     */
    fun startCleanup() {
        scope.launch {
            while (isActive) {
                delay(60_000)  // Every minute
                cleanupExpiredMessages()
            }
        }
    }

    /**
     * Remove expired messages
     */
    private fun cleanupExpiredMessages() {
        val now = System.currentTimeMillis()
        var removedCount = 0

        buffers.forEach { (destinationId, queue) ->
            val iterator = queue.iterator()
            while (iterator.hasNext()) {
                val message = iterator.next()
                if (now - message.storedAt > message.ttlMs) {
                    iterator.remove()
                    removedCount++

                    // ENHANCEMENT: Cleanup spooled file if it exists
                    scope.launch {
                        memoryPressureManager?.readFromSpool(message.messageId)
                    }
                }
            }

            // Remove empty queues
            if (queue.isEmpty()) {
                buffers.remove(destinationId)
            }
        }

        // ENHANCEMENT: Also cleanup orphaned spool files periodically
        if (removedCount > 0) {
            scope.launch {
                memoryPressureManager?.cleanupSpool()
            }
        }

        if (removedCount > 0) {
            Timber.i("Cleaned up $removedCount expired messages")
        }
    }

    /**
     * Get buffer statistics
     *
     * ENHANCEMENT: Includes memory pressure and disk spool stats
     */
    fun getStats(): Map<String, Any> {
        val baseStats = mapOf(
            "localRole" to localNodeRole.name,
            "totalBufferedMessages" to buffers.values.sumOf { it.size },
            "bufferedDestinations" to buffers.size,
            "bufferNodes" to getBufferNodes().size,
            "maxMessagesPerDest" to maxMessagesPerDestination,
            "maxTotalMessages" to maxTotalMessages
        )

        // ENHANCEMENT: Add memory pressure stats if available
        return if (memoryPressureManager != null) {
            val memStats = memoryPressureManager.getStats()
            baseStats + mapOf(
                "memoryPressure" to memStats.memoryUsagePercent,
                "isUnderPressure" to memStats.isUnderPressure,
                "spooledFiles" to memStats.spooledFiles,
                "availableMemoryMB" to (memStats.availableMemory / 1024 / 1024)
            )
        } else {
            baseStats
        }
    }

    /**
     * Reset state
     */
    fun reset() {
        buffers.clear()
        nodeRoles.clear()
        localNodeRole = NodeRole.STANDARD
    }

    /**
     * Get total count of pending messages across all destinations
     */
    fun getPendingMessageCount(): Int {
        return buffers.values.sumOf { it.size }
    }

    /**
     * Shutdown
     */
    fun shutdown() {
        scope.cancel()
        buffers.clear()
    }
}