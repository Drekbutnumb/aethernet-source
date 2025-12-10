package com.aethernet.network.transport


import com.aethernet.gateway.NodeId
import com.aethernet.messaging.Message
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.partition.PartitionAwareQueue
import com.aethernet.scheduler.NetworkTaskScheduler
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.PriorityBlockingQueue
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import com.aethernet.core.MessagePriority


@Singleton
class AdvancedStoreAndForward @Inject constructor(
    private val nodeMap: NodeMapService,
    private val scheduler: NetworkTaskScheduler,
    private val partitionQueue: PartitionAwareQueue,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {
    private val messageQueue = PriorityBlockingQueue<QueuedMessage>(1000, compareByDescending { it.priority.value })
    private val messageStore = ConcurrentHashMap<String, StoredMessage>(500)
    private val maxStorageBytes = 5L * 1024 * 1024 // 5MB
      private var currentStorageBytes = 0L

    data class QueuedMessage(
        val id: String,
        val message: Message,
        val priority: MessagePriority,
        val timestamp: Long,
        val expiryTime: Long,
        val compressed: Boolean = false
    )

    data class StoredMessage(
        val data: ByteArray,
        val size: Int,
        val compressed: Boolean
    )

    fun queueMessage(message: Message, expiryMs: Long = 3600000): Boolean {
        if (currentStorageBytes >= maxStorageBytes) {
            evictOldest()
        }

        val priority = determinePriority(message)
        val compressed = shouldCompress(message.content)
        val data = if (compressed) compress(message.content) else message.content

        val queued = QueuedMessage(
            id = message.id,
            message = message,
            priority = priority,
            timestamp = System.currentTimeMillis(),
            expiryTime = System.currentTimeMillis() + expiryMs,
            compressed = compressed
        )

        messageQueue.offer(queued)
        messageStore[message.id] = StoredMessage(data, data.size, compressed)
        currentStorageBytes += data.size

        return true
    }

    /**
     * Queue message with partition awareness - checks if destination is partitioned
     */
    suspend fun queueMessageWithPartitionCheck(
        message: Message,
        destination: NodeId,
        expiryMs: Long = 3600000
    ): Boolean {
        // Check if destination is partitioned - if so, use partition queue
        if (partitionQueue.shouldQueue(destination)) {
            val priority = determinePriority(message)
            return partitionQueue.enqueueForPartition(
                targetNode = destination,
                message = message,
                priority = priority,
                ttl = expiryMs
            )
        }

        // Otherwise use normal queueing
        return queueMessage(message, expiryMs)
    }

    fun getNextMessage(): QueuedMessage? {
        cleanExpired()
        return messageQueue.poll()
    }

    fun getMessage(id: String): ByteArray? {
        val stored = messageStore[id] ?: return null
        return if (stored.compressed) decompress(stored.data) else stored.data
    }

    fun removeMessage(id: String) {
        messageStore.remove(id)?.let {
            currentStorageBytes -= it.size
        }
    }

    private fun determinePriority(message: Message): MessagePriority {
        return when (message.type.name) {
            "EMERGENCY" -> MessagePriority.CRITICAL
            "CONTROL" -> MessagePriority.HIGH
            "SYSTEM" -> MessagePriority.HIGH
            else -> MessagePriority.NORMAL
        }
    }

    @Throws(Exception::class)
    private fun shouldCompress(data: ByteArray): Boolean {
        return data.size > 1024 // Compress if > 1KB
    }

    @Throws(Exception::class)
    private fun compress(data: ByteArray): ByteArray {
        val outputStream = ByteArrayOutputStream()
        GZIPOutputStream(outputStream).use { it.write(data) }
        return outputStream.toByteArray()
    }

    @Throws(Exception::class)
    private fun decompress(data: ByteArray): ByteArray {
        return GZIPInputStream(data.inputStream()).use { it.readBytes() }
    }

    private fun evictOldest() {
        val sorted = messageStore.entries.sortedBy {
            messageQueue.find { q -> q.id == it.key }?.timestamp ?: 0L
        }

        sorted.take(10).forEach { entry ->
            messageStore.remove(entry.key)?.let {
                currentStorageBytes -= it.size
            }
            messageQueue.removeIf { it.id == entry.key }
        }
    }

    private fun cleanExpired() {
        val now = System.currentTimeMillis()
        val expired = messageQueue.filter { it.expiryTime < now }
        expired.forEach {
            messageQueue.remove(it)
            removeMessage(it.id)
        }
    }

    fun startForwarding(onSend: suspend (Message) -> Boolean) {
        scope.launch {
            while (isActive) {
                val queued = getNextMessage()
                if (queued != null) {
                    val data = getMessage(queued.id)
                    if (data != null) {
                        val success = onSend(queued.message.copy(content = data))
                        if (success) removeMessage(queued.id)
                        else messageQueue.offer(queued) // Requeue
                    }
                }
                delay(1000)
            }
        }
    }

    fun getStats(): StoreStats {
        return StoreStats(messageQueue.size, currentStorageBytes, maxStorageBytes)
    }

    data class StoreStats(val queued: Int, val usedBytes: Long, val maxBytes: Long)
}