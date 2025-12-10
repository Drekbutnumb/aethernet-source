package com.aethernet.network.partition

import com.aethernet.core.MessagePriority
import com.aethernet.messaging.Message
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

typealias NodeId = String



/**
 * Partition-Aware Message Queue
 *
 * Queues messages destined for nodes in different partitions until healing occurs.
 */
@Singleton
class PartitionAwareQueue @Inject constructor(
    private val partitionDetector: PartitionDetector
) {

    private val mutex = Mutex()
    private val partitionQueues = ConcurrentHashMap<NodeId, PartitionQueue>()

    var enabled = false  // Opt-in
    var maxQueueSizePerNode = 100
    var maxTotalQueueSize = 1000
    var ttlMs = 300000L  // 5 minutes default

    data class PartitionQueue(
        val targetNode: NodeId,
        val messages: MutableList<QueuedMessage> = mutableListOf()
    )

    data class QueuedMessage(
        val message: Message,
        val priority: MessagePriority,
        val queuedAt: Long = System.currentTimeMillis(),
        val ttl: Long
    ) {
        fun isExpired(): Boolean = System.currentTimeMillis() - queuedAt > ttl
    }

    /**
     * Enqueue message for partitioned node
     */
    suspend fun enqueueForPartition(
        targetNode: NodeId,
        message: Message,
        priority: MessagePriority = MessagePriority.NORMAL,
        ttl: Long = ttlMs
    ): Boolean {
        if (!enabled) return false

        return mutex.withLock {
            // Check total size limit
            // Check total size limit
            val totalSize = partitionQueues.values.sumOf { it.messages.size }
            if (totalSize >= maxTotalQueueSize) {
                // Evict lowest priority expired messages
                // Evict lowest priority expired messages
                evictExpiredOrLowPriority()

                if (totalSize >= maxTotalQueueSize) {
                    Timber.w("Partition queue full, dropping message for $targetNode")
                    return@withLock false
                }
            }

            // Get or create queue
            // Get or create queue
            val queue = partitionQueues.computeIfAbsent(targetNode) {
                PartitionQueue(targetNode)
            }

            // Check per-node limit
            // Check per-node limit
            if (queue.messages.size >= maxQueueSizePerNode) {
                Timber.w("Node queue full for $targetNode, dropping message")
                return@withLock false
            }

            // Add message
            // Add message
            queue.messages.add(QueuedMessage(message, priority, ttl = ttl))

            Timber.d("Queued message for partitioned node $targetNode (queue size: ${queue.messages.size})")
            true
        }
    }

    /**
     * Check if should queue (node is partitioned)
     */
    suspend fun shouldQueue(targetNode: NodeId): Boolean {
        if (!enabled) return false
        return partitionDetector.isPartitioned(targetNode)
    }

    /**
     * Flush messages for node (partition healed)
     */
    suspend fun flushForNode(targetNode: NodeId): List<QueuedMessage> {
        if (!enabled) return emptyList()

        return mutex.withLock {
            val queue = partitionQueues.remove(targetNode)
            if (queue != null) {
                // Remove expired
                // Remove expired
                val valid = queue.messages.filterNot { it.isExpired() }

                Timber.i("Flushing ${valid.size} queued messages for healed node $targetNode")
                valid
            } else {
                emptyList()
            }
        }
    }

    /**
     * Get queued messages for node (peek without removing)
     */
    suspend fun getQueuedMessages(targetNode: NodeId): List<QueuedMessage> {
        if (!enabled) return emptyList()

        return mutex.withLock {
            partitionQueues[targetNode]?.messages?.toList() ?: emptyList()
        }
    }

    /**
     * Cleanup expired messages across all queues
     */
    suspend fun cleanupExpired() {
        if (!enabled) return

        mutex.withLock {
            var totalRemoved = 0

            partitionQueues.values.forEach { queue ->
                val sizeBefore = queue.messages.size
                queue.messages.removeIf { it.isExpired() }
                totalRemoved += sizeBefore - queue.messages.size
            }

            // Remove empty queues
            // Remove empty queues
            partitionQueues.entries.removeIf { it.value.messages.isEmpty() }

            if (totalRemoved > 0) {
                Timber.d("Cleaned up $totalRemoved expired partition queue messages")
            }
        }
    }

    /**
     * Evict expired or low priority messages
     */
    private fun evictExpiredOrLowPriority() {
        partitionQueues.values.forEach { queue ->
            // Remove expired first
            // Remove expired first
            queue.messages.removeIf { it.isExpired() }

            // If still over limit, remove BULK priority
            // If still over limit, remove BULK priority
            if (queue.messages.size > maxQueueSizePerNode * 0.8) {
                queue.messages.removeIf { it.priority == MessagePriority.BULK }
            }

            // If still over, remove LOW priority
            // If still over, remove LOW priority
            if (queue.messages.size > maxQueueSizePerNode * 0.9) {
                queue.messages.removeIf { it.priority == MessagePriority.LOW }
            }
        }
    }

    /**
     * Get queue statistics
     */
    fun getStats(): PartitionQueueStats {
        val queueDetails: Map<NodeId, Map<String, Any>> = partitionQueues.mapValues { (_, queue) ->
            mapOf(
                "size" to queue.messages.size,
                "expired" to queue.messages.count { it.isExpired() },
                "byPriority" to queue.messages.groupingBy { it.priority }.eachCount()
            ) as Map<String, Any>
        }

        return PartitionQueueStats(
            totalQueues = partitionQueues.size,
            totalMessages = partitionQueues.values.sumOf { it.messages.size },
            queueDetails = queueDetails
        )
    }

    /**
     * Clear all queues
     */
    suspend fun clear() = mutex.withLock {
        partitionQueues.clear()
    }
}

/**
 * Partition queue statistics
 */
data class PartitionQueueStats(
    val totalQueues: Int,
    val totalMessages: Int,
    val queueDetails: Map<NodeId, Map<String, Any>>
)