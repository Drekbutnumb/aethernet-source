package com.aethernet.network.transport

import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.scheduler.NetworkTaskScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

typealias NodeId = String

enum class TaskPriority {
    LOW, NORMAL, HIGH, CRITICAL
}

data class OutgoingMessage(
    val id: String,
    val destination: NodeId,
    val payload: ByteArray,
    val priority: Int,
    val timestamp: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OutgoingMessage) return false
        return id == other.id &&
                destination == other.destination &&
                payload.contentEquals(other.payload) &&
                priority == other.priority &&
                timestamp == other.timestamp
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + destination.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + priority
        result = 31 * result + timestamp.hashCode()
        return result
    }
}

data class BatchedPayload(
    val messages: List<OutgoingMessage>,
    val totalSize: Int,
    val timestamp: Long = System.currentTimeMillis()
)

data class BatchStats(
    val queuedMessages: Int,
    val currentBatchSize: Int,
    val batchAge: Long
)

@Singleton
class NetworkBatchingController @Inject constructor(
    private val ai: AdaptiveIntelligenceEngine,
    private val scheduler: NetworkTaskScheduler
) {

    companion object {
        private const val DEFAULT_FLUSH_INTERVAL_MS = 100L
        private const val MAX_BATCH_AGE_MS = 500L
        private const val HIGH_PRIORITY_THRESHOLD = 7
        const val MAX_BATCH_SIZE = 8192
        const val MIN_BATCH_SIZE = 512
    }

    private var maxBatchSize = MAX_BATCH_SIZE
    private var minBatchSize = MIN_BATCH_SIZE
    private val batchSizeHistory = mutableListOf<Int>()

    private val batchQueue = mutableListOf<OutgoingMessage>()
    private val mutex = Mutex()
    private var currentBatchSize = 0
    private var batchStartTime = 0L
    private var flushTaskId: String? = null
    private var onFlushCallback: (suspend (BatchedPayload) -> Unit)? = null

    private var consecutiveSuccessfulFlushes = 0
    private var consecutiveFailedFlushes = 0
    private var lastLinkQuality = 1.0

    fun initialize(onFlush: suspend (BatchedPayload) -> Unit) {
        onFlushCallback = onFlush
        schedulePeriodicFlush()
    }

    suspend fun addToBatch(msg: OutgoingMessage) = mutex.withLock {
        if (msg.priority >= HIGH_PRIORITY_THRESHOLD) {
            onFlushCallback?.invoke(BatchedPayload(
                messages = listOf(msg),
                totalSize = msg.payload.size
            ))
            return@withLock
        }

        if (batchQueue.isEmpty()) {
            batchStartTime = System.currentTimeMillis()
        }

        batchQueue.add(msg)
        currentBatchSize += msg.payload.size

        if (shouldFlushAdaptive()) {
            flush()
        }
    }

    private fun shouldFlushAdaptive(): Boolean {
        if (currentBatchSize >= maxBatchSize) {
            return true
        }

        val batchAge = System.currentTimeMillis() - batchStartTime
        if (batchAge >= MAX_BATCH_AGE_MS) {
            return true
        }

        if (lastLinkQuality > 0.8 && currentBatchSize < maxBatchSize * 0.8) {
            return false
        }

        if (lastLinkQuality < 0.5 && currentBatchSize >= minBatchSize) {
            return true
        }

        return currentBatchSize >= minBatchSize && batchAge >= DEFAULT_FLUSH_INTERVAL_MS
    }

    suspend fun updateLinkQuality(quality: Double) = mutex.withLock {
        lastLinkQuality = quality.coerceIn(0.0, 1.0)
        adaptBatchSize()
    }

    private fun adaptBatchSize() {
        when {
            consecutiveSuccessfulFlushes > 5 && maxBatchSize < 16384 -> {
                maxBatchSize = (maxBatchSize * 1.2).toInt().coerceAtMost(16384)
                consecutiveSuccessfulFlushes = 0
            }

            consecutiveFailedFlushes > 2 && maxBatchSize > 512 -> {
                maxBatchSize = (maxBatchSize * 0.7).toInt().coerceAtLeast(512)
                consecutiveFailedFlushes = 0
            }
        }

        batchSizeHistory.add(maxBatchSize)
        if (batchSizeHistory.size > 20) {
            batchSizeHistory.removeAt(0)
        }
    }

    suspend fun recordSuccessfulFlush() = mutex.withLock {
        consecutiveSuccessfulFlushes++
        consecutiveFailedFlushes = 0
        adaptBatchSize()
    }

    suspend fun recordFailedFlush() = mutex.withLock {
        consecutiveFailedFlushes++
        consecutiveSuccessfulFlushes = 0
        adaptBatchSize()
    }

    suspend fun flush() = mutex.withLock {
        if (batchQueue.isEmpty()) return@withLock

        val batch = BatchedPayload(
            messages = batchQueue.toList(),
            totalSize = currentBatchSize
        )

        batchQueue.clear()
        currentBatchSize = 0
        batchStartTime = 0L

        onFlushCallback?.invoke(batch)
    }

    fun getBatchStats(): BatchStats = BatchStats(
        queuedMessages = batchQueue.size,
        currentBatchSize = currentBatchSize,
        batchAge = if (batchStartTime > 0) System.currentTimeMillis() - batchStartTime else 0
    )

    private fun schedulePeriodicFlush() {
        flushTaskId = scheduler.submit(
            type = NetworkTaskScheduler.TaskType.MAINTENANCE,
            mode = NetworkTaskScheduler.ExecutionMode.IMMEDIATE
        ) {
            while (true) {
                delay(DEFAULT_FLUSH_INTERVAL_MS)
                val age = if (batchStartTime > 0) System.currentTimeMillis() - batchStartTime else 0
                if (age >= DEFAULT_FLUSH_INTERVAL_MS && batchQueue.isNotEmpty()) {
                    flush()
                }
            }
        }
    }

    suspend fun stop() {
        flushTaskId?.let { scheduler.cancel(it) }
        flush()
    }
}

fun AdaptiveIntelligenceEngine.computeMicroBatchThreshold(
    queueSize: Int,
    currentBytes: Int,
    ageMs: Long
): Int {
    val networkLoad = getNetworkLoad()
    val latency = getAverageLatency()

    return when {
        latency > 200 -> NetworkBatchingController.MAX_BATCH_SIZE
        latency < 50 -> NetworkBatchingController.MIN_BATCH_SIZE
        networkLoad > 0.7 -> (currentBytes * 1.5).toInt().coerceAtMost(NetworkBatchingController.MAX_BATCH_SIZE)
        networkLoad < 0.3 -> NetworkBatchingController.MIN_BATCH_SIZE
        ageMs > 300 -> currentBytes
        else -> 2048
    }
}

private fun AdaptiveIntelligenceEngine.getNetworkLoad(): Double = 0.5
private fun AdaptiveIntelligenceEngine.getAverageLatency(): Double = 100.0