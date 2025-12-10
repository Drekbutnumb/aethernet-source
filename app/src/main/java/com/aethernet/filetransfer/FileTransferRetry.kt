package com.aethernet.filetransfer

import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.messaging.ApplicationMessagePriority
import com.aethernet.model.FileChunk
import com.aethernet.core.TransportType
import com.aethernet.scheduler.NetworkTaskScheduler
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import timber.log.Timber

/**
 * Chunk metadata for AI retry decisions
 */
data class ChunkMeta(
    val chunkId: String,
    val chunkIndex: Int,
    val size: Int,
    val retryCount: Int = 0,
    val priority: ApplicationMessagePriority = ApplicationMessagePriority.NORMAL
)

/**
 * Retry decision from AI
 */
data class RetryDecision(
    val delayMs: Long,
    val newChunkSize: Int? = null,
    val switchTransport: TransportType? = null,
    val switchRoute: String? = null,  // Node ID as String
    val abort: Boolean = false,
    val maxRetries: Int = 5
)

/**
 * Network state for AI decision making
 */
data class NetworkState(
    val congestionLevel: Double,
    val avgLatency: Double,
    val packetLoss: Double,
    val availableTransports: Set<TransportType>,
    val currentLoad: Double
)

/**
 * Failure reasons for classification
 */
enum class FailureReason {
    TIMEOUT,
    DISCONNECTED,
    CORRUPTED,
    NO_ROUTE,
    CONGESTION,
    REJECTED,
    UNKNOWN
}

/**
 * AI-driven retry policy for file transfer chunks
 */
@Singleton
class FileTransferRetryPolicy @Inject constructor(
    private val ai: AdaptiveIntelligenceEngine,
    private val scheduler: NetworkTaskScheduler
) {

    companion object {
        private const val MAX_RETRIES_URGENT = 10    // Aggressive retry for urgent
        private const val MAX_RETRIES_HIGH = 7       // More retries for high
        private const val MAX_RETRIES_NORMAL = 5     // Normal retry
        private const val MAX_RETRIES_LOW = 3        // Relaxed retry for low
        private const val BASE_RETRY_DELAY_MS = 1000L
    }

    /**
     * Execute with priority-aware AI-driven retry logic
     */
    suspend fun <T> executeWithRetry(
        operation: String,
        chunkMeta: ChunkMeta? = null,
        networkState: NetworkState = NetworkState(0.0, 0.0, 0.0, emptySet(), 0.0),
        priority: ApplicationMessagePriority = ApplicationMessagePriority.NORMAL,
        block: suspend (RetryDecision?) -> T
    ): Result<T> {
        var lastDecision: RetryDecision? = null
        var retryCount = 0

        // Priority-based max retries
        val maxRetries = when (priority) {
            ApplicationMessagePriority.URGENT -> MAX_RETRIES_URGENT
            ApplicationMessagePriority.HIGH -> MAX_RETRIES_HIGH
            ApplicationMessagePriority.NORMAL -> MAX_RETRIES_NORMAL
            ApplicationMessagePriority.LOW -> MAX_RETRIES_LOW
        }

        while (retryCount <= maxRetries) {
            try {
                val result = block(lastDecision)
                return Result.success(result)
            } catch (e: Exception) {
                Timber.w("Retry #$retryCount failed for $operation: ${e.message}")

                // Determine failure reason
                val failureReason = classifyFailure(e)

                // Get AI decision for retry with exponential backoff
                val decision = if (chunkMeta != null) {
                    ai.computeFileRetryPolicy(chunkMeta, failureReason, networkState, priority)
                } else {
                    // Exponential backoff for generic retries
                    val backoffDelay = calculateExponentialBackoff(retryCount, priority)
                    RetryDecision(
                        delayMs = backoffDelay,
                        abort = retryCount >= maxRetries,
                        maxRetries = maxRetries
                    )
                }

                // Check if should abort
                if (decision.abort || retryCount >= decision.maxRetries) {
                    return Result.failure(Exception("Failed after $retryCount attempts: ${e.message}"))
                }

                // Apply delay
                delay(decision.delayMs)

                lastDecision = decision
                retryCount++
            }
        }

        return Result.failure(Exception("Failed after $maxRetries attempts"))
    }

    /**
     * Calculate exponential backoff with jitter
     */
    private fun calculateExponentialBackoff(attempt: Int, priority: ApplicationMessagePriority): Long {
        val base = when (priority) {
            ApplicationMessagePriority.URGENT -> 500L  // Faster retry for urgent
            ApplicationMessagePriority.HIGH -> 800L
            ApplicationMessagePriority.NORMAL -> BASE_RETRY_DELAY_MS
            ApplicationMessagePriority.LOW -> 2000L  // Slower retry for low priority
        }

        // Get AI view of network state
        val congestion = ai.getNetworkCongestion()  // 0.0 to 1.0
        
        // Adaptive multiplier based on congestion
        val congestionMultiplier = when {
            congestion > 0.8 -> 2.5  // Severe congestion: wait much longer
            congestion > 0.6 -> 2.0  // High congestion: wait longer
            congestion > 0.4 -> 1.5  // Moderate congestion: wait a bit longer
            else -> 1.0              // Low congestion: standard backoff
        }

        // Exponential: base * 2^attempt * congestion_multiplier with jitter
        val exponential = base * (1 shl attempt) * congestionMultiplier.toLong()
        val jitter = (Math.random() * 0.3 * exponential).toLong()  // ±30% jitter

        return (exponential + jitter).coerceIn(base, 60000L)
    }

    /**
     * Classify failure reason
     */
    private fun classifyFailure(e: Exception): FailureReason {
        return when {
            e.message?.contains("timeout", ignoreCase = true) == true -> FailureReason.TIMEOUT
            e.message?.contains("disconnect", ignoreCase = true) == true -> FailureReason.DISCONNECTED
            e.message?.contains("corrupt", ignoreCase = true) == true -> FailureReason.CORRUPTED
            e.message?.contains("route", ignoreCase = true) == true -> FailureReason.NO_ROUTE
            e.message?.contains("congestion", ignoreCase = true) == true -> FailureReason.CONGESTION
            e.message?.contains("reject", ignoreCase = true) == true -> FailureReason.REJECTED
            else -> FailureReason.UNKNOWN
        }
    }
}

/**
 * AI extension for file retry policy computation with priority awareness
 */
fun AdaptiveIntelligenceEngine.computeFileRetryPolicy(
    chunk: ChunkMeta,
    reason: FailureReason,
    state: NetworkState,
    priority: ApplicationMessagePriority = ApplicationMessagePriority.NORMAL
): RetryDecision {

    // Base delay calculation with priority adjustment
    val baseDelay = when (reason) {
        FailureReason.TIMEOUT -> 2000L
        FailureReason.DISCONNECTED -> 5000L
        FailureReason.CORRUPTED -> 1000L
        FailureReason.NO_ROUTE -> 3000L
        FailureReason.CONGESTION -> 4000L
        FailureReason.REJECTED -> 10000L
        FailureReason.UNKNOWN -> 2000L
    }

    // Priority multiplier: urgent retries faster, low retries slower
    val priorityMultiplier = when (priority) {
        ApplicationMessagePriority.URGENT -> 0.5  // Retry faster for urgent
        ApplicationMessagePriority.HIGH -> 0.8
        ApplicationMessagePriority.NORMAL -> 1.0
        ApplicationMessagePriority.LOW -> 1.5  // Retry slower for low
    }

    // Adjust delay based on network state
    val delayMultiplier = when {
        state.congestionLevel > 0.8 -> 2.0
        state.congestionLevel > 0.5 -> 1.5
        state.packetLoss > 0.1 -> 1.8
        else -> 1.0
    }

    // Exponential backoff: multiply by (retryCount + 1)
    val finalDelay = (baseDelay * priorityMultiplier * delayMultiplier * (chunk.retryCount + 1)).toLong()

    // Determine if should adjust chunk size
    val newChunkSize = when {
        reason == FailureReason.TIMEOUT && chunk.size > 1024 -> chunk.size / 2
        reason == FailureReason.CONGESTION && chunk.size > 512 -> chunk.size / 2
        state.packetLoss > 0.15 && chunk.size > 512 -> chunk.size / 2
        else -> null
    }

    // Determine if should switch transport
    val switchTransport = when {
        reason == FailureReason.DISCONNECTED && state.availableTransports.isNotEmpty() ->
            state.availableTransports.firstOrNull()
        reason == FailureReason.TIMEOUT && state.availableTransports.size > 1 ->
            state.availableTransports.drop(1).firstOrNull()
        else -> null
    }

    // Priority-based max retries
    val maxRetries = when (priority) {
        ApplicationMessagePriority.URGENT -> 10  // Aggressive
        ApplicationMessagePriority.HIGH -> 7
        ApplicationMessagePriority.NORMAL -> 5
        ApplicationMessagePriority.LOW -> 3  // Relaxed
    }

    // Determine if should abort
    val abort = when {
        chunk.retryCount >= maxRetries -> true
        reason == FailureReason.REJECTED -> true
        reason == FailureReason.NO_ROUTE && state.availableTransports.isEmpty() -> true
        else -> false
    }

    return RetryDecision(
        delayMs = finalDelay.coerceIn(500L, 60000L),
        newChunkSize = newChunkSize,
        switchTransport = switchTransport,
        abort = abort,
        maxRetries = maxRetries
    )
}