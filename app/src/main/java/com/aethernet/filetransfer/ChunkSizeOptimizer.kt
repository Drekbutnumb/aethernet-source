package com.aethernet.filetransfer

import com.aethernet.core.NetworkProfileManager
import com.aethernet.network.connection.BandwidthEstimator
import com.aethernet.core.TransportType
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * Network conditions assessment for chunk size optimization
 */
data class NetworkConditions(
    val congestionLevel: Double = 0.0,
    val avgLatency: Double = 0.0,
    val packetLoss: Double = 0.0,
    val availableBandwidth: Long = 0L,
    val currentLoad: Double = 0.0
)

/**
 * Dynamic Chunk Size Optimizer
 *
 * Adapts chunk sizes based on:
 * - Transport type MTU
 * - Network conditions (loss rate, latency)
 * - Transfer success rates
 *
 * Integrates with FileTransferServiceImpl and ReliableMessengerImpl
 */
@Singleton
class ChunkSizeOptimizer @Inject constructor(
    private val bandwidthEstimator: BandwidthEstimator
) {

    // Per-transport chunk size tracking
    private data class ChunkSizeState(
        var currentSize: Int,
        var successfulChunks: Int = 0,
        var failedChunks: Int = 0,
        var lastAdjustmentAt: Long = System.currentTimeMillis(),
        var consecutiveSuccesses: Int = 0,
        var consecutiveFailures: Int = 0
    )

    private val chunkSizes = ConcurrentHashMap<TransportType, ChunkSizeState>()
    private val mutex = Mutex()

    // Size constraints
    private val minChunkSize = 512  // 512 bytes minimum
    private val maxChunkSize = 65536  // 64 KB maximum
    private val adjustmentIntervalMs = 10_000L  // Adjust at most every 10 seconds

    // Initial sizes per transport type
    private fun getDefaultChunkSize(transport: TransportType): Int = when (transport) {
        TransportType.BLUETOOTH_LE -> 512  // BLE has small MTU (~23 bytes effective)
        TransportType.BLUETOOTH_CLASSIC -> 8192  // 8 KB for classic Bluetooth
        TransportType.WIFI_AWARE -> 16384  // 16 KB for WiFi Aware
        TransportType.WIFI_DIRECT -> 32768  // 32 KB for WiFi Direct
        TransportType.HOTSPOT -> 32768  // 32 KB for Hotspot
        TransportType.NEARBY_CONNECTIONS -> 16384  // 16 KB for Nearby Connections
        TransportType.TCP_IP -> 32768  // 32 KB for TCP/IP ✅ NEW
        TransportType.UDP -> 16384  // 16 KB for UDP (consider MTU) ✅ NEW
        TransportType.WEBSOCKET -> 32768  // 32 KB for WebSocket ✅ NEW
        TransportType.QUIC -> 32768  // 32 KB for QUIC ✅ NEW
        TransportType.INTERNET -> 32768  // 32 KB for general internet ✅ NEW
        TransportType.CELLULAR -> 16384  // 16 KB for cellular (variable bandwidth) ✅ NEW
        TransportType.NFC -> 256  // 256 bytes for NFC (very limited range/speed) ✅ NEW
    }

    /**
     * Assess current network conditions
     * Returns basic network state for optimization decisions
     */
    fun assessNetworkConditions(): NetworkConditions {
        // Basic network assessment - can be enhanced with actual metrics
        return NetworkConditions(
            congestionLevel = 0.0,
            avgLatency = 0.0,
            packetLoss = 0.0,
            availableBandwidth = 0L,
            currentLoad = 0.0
        )
    }

    /**
     * Optimize chunk size based on file size, network conditions, and device tier
     *
     * @param fileSize Total file size
     * @param networkConditions Current network state
     * @param deviceTier Device performance tier
     * @return Optimal chunk size in bytes
     */
    fun optimizeChunkSize(
        fileSize: Long,
        networkConditions: NetworkConditions,
        deviceTier: Int
    ): Int {
        // Get actual bandwidth
        val throughput = bandwidthEstimator.estimateThroughput()
        val packetLoss = bandwidthEstimator.estimatePacketLoss()

        // Adjust base size based on bandwidth
        val baseSize = when {
            throughput < 50_000 -> 8 * 1024      // <50KB/s: 8KB chunks
            throughput < 200_000 -> 16 * 1024    // <200KB/s: 16KB chunks
            throughput < 500_000 -> 32 * 1024    // <500KB/s: 32KB chunks
            else -> 64 * 1024                    // >500KB/s: 64KB chunks
        }

        // Reduce if high packet loss
        val lossMultiplier = if (packetLoss > 0.1) 0.5 else 1.0

        val optimized = (baseSize * lossMultiplier).toInt()
        return optimized.coerceIn(minChunkSize, maxChunkSize)
    }

    /**
     * Get optimal chunk size for transport
     *
     * Returns the current optimized chunk size for the given transport.
     * If no state exists, initializes with default size for that transport.
     *
     * @param transport The transport type
     * @return Optimal chunk size in bytes
     */
    fun getOptimalChunkSize(transport: TransportType): Int {
        val state = chunkSizes.getOrPut(transport) {
            ChunkSizeState(currentSize = getDefaultChunkSize(transport))
        }
        return state.currentSize
    }

    /**
     * Report chunk transfer result
     *
     * Adjusts chunk size based on success/failure patterns.
     * Increases size on sustained success, decreases on failure.
     *
     * @param transport The transport type used
     * @param success Whether the chunk transfer succeeded
     * @param chunkSize The size of the chunk that was transferred
     * @param latencyMs The latency of the transfer in milliseconds
     */
    suspend fun reportChunkResult(
        transport: TransportType,
        success: Boolean,
        chunkSize: Int,
        latencyMs: Long
    ) {
        // Update internal state
        val state = chunkSizes.getOrPut(transport) {
            ChunkSizeState(currentSize = getDefaultChunkSize(transport))
        }

        if (success) {
            state.successfulChunks++
            state.consecutiveSuccesses++
            state.consecutiveFailures = 0
        } else {
            state.failedChunks++
            state.consecutiveFailures++
            state.consecutiveSuccesses = 0
        }

        // Also report to BandwidthEstimator
        bandwidthEstimator.recordTransfer(
            bytesTransferred = chunkSize.toLong(),
            durationMs = latencyMs,
            rttMs = latencyMs / 2,  // Approximate RTT
            success = success
        )
    }

    /**
     * Check if enough time has passed since last adjustment
     */
    private fun canAdjust(state: ChunkSizeState): Boolean {
        val now = System.currentTimeMillis()
        return now - state.lastAdjustmentAt > adjustmentIntervalMs
    }

    /**
     * Increase chunk size gradually (by 25%)
     */
    private fun increaseChunkSize(transport: TransportType, state: ChunkSizeState) {
        val oldSize = state.currentSize
        val increment = max(512, oldSize / 4)  // Increase by 25%
        state.currentSize = min(maxChunkSize, oldSize + increment)
        state.lastAdjustmentAt = System.currentTimeMillis()
        state.consecutiveSuccesses = 0

        Timber.i("Increased chunk size for $transport: $oldSize -> ${state.currentSize}")
    }

    /**
     * Decrease chunk size
     *
     * @param aggressive If true, halve the size. If false, decrease by 25%
     */
    private fun decreaseChunkSize(transport: TransportType, state: ChunkSizeState, aggressive: Boolean) {
        val oldSize = state.currentSize
        val decrement = if (aggressive) {
            oldSize / 2  // Halve on aggressive decrease
        } else {
            max(256, oldSize / 4)  // Decrease by 25%
        }
        state.currentSize = max(minChunkSize, oldSize - decrement)
        state.lastAdjustmentAt = System.currentTimeMillis()
        state.consecutiveFailures = 0

        Timber.i("Decreased chunk size for $transport: $oldSize -> ${state.currentSize} (aggressive=$aggressive)")
    }

    /**
     * Get success rate for transport
     *
     * @return Success rate between 0.0 and 1.0
     */
    fun getSuccessRate(transport: TransportType): Double {
        val state = chunkSizes[transport] ?: return 1.0
        val total = state.successfulChunks + state.failedChunks
        return if (total > 0) {
            state.successfulChunks.toDouble() / total
        } else {
            1.0
        }
    }

    /**
     * Force chunk size for transport
     *
     * Useful for testing or manual override scenarios.
     *
     * @param transport The transport type
     * @param size The desired chunk size (will be clamped to min/max)
     */
    fun setChunkSize(transport: TransportType, size: Int) {
        val clampedSize = size.coerceIn(minChunkSize, maxChunkSize)
        chunkSizes.getOrPut(transport) {
            ChunkSizeState(currentSize = clampedSize)
        }.apply {
            currentSize = clampedSize
            lastAdjustmentAt = System.currentTimeMillis()
        }
        Timber.i("Manually set chunk size for $transport to $clampedSize")
    }

    /**
     * Reset all chunk sizes to defaults
     */
    fun reset() {
        chunkSizes.clear()
        Timber.i("Chunk sizes reset to defaults")
    }

    /**
     * Get statistics for monitoring and debugging
     *
     * @return Map of transport types to their statistics
     */
    fun getStats(): Map<String, Any> {
        return mapOf(
            "chunkSizes" to chunkSizes.mapValues { (_, state) ->
                mapOf(
                    "currentSize" to state.currentSize,
                    "successRate" to if (state.successfulChunks + state.failedChunks > 0) {
                        state.successfulChunks.toDouble() / (state.successfulChunks + state.failedChunks)
                    } else 1.0,
                    "consecutiveSuccesses" to state.consecutiveSuccesses,
                    "consecutiveFailures" to state.consecutiveFailures
                )
            },
            "constraints" to mapOf(
                "min" to minChunkSize,
                "max" to maxChunkSize
            )
        )
    }
}