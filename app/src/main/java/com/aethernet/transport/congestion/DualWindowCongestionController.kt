package com.aethernet.transport.congestion

import com.aethernet.core.TransportType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import timber.log.Timber



/**
 * Dual-Window Congestion Controller
 *
 * ENHANCEMENT 4.1: Dual-Window Congestion Controller
 * Uses two different time windows to detect and respond to congestion:
 * - Fast window (200ms): Quick reaction to sudden congestion
 * - Slow window (3-6s): Long-term trend analysis
 */
@Singleton
class DualWindowCongestionController @Inject constructor(
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine? = null
) {

    // Fast window: 200ms for quick reaction
    // Fast window: 200ms for quick reaction
    private val fastWindow = 200L

    // Slow window: 3-6s for trend analysis
    // Slow window: 3-6s for trend analysis
    private val slowWindowMin = 3000L
    private val slowWindowMax = 6000L

    // Per-transport congestion state
    // Per-transport congestion state
    private val transportStates = ConcurrentHashMap<TransportType, CongestionState>()

    /**
     * Congestion state for a transport
     */
    data class CongestionState(
        // Fast window metrics
        // Fast window metrics
        val fastWindowPackets: MutableList<PacketEvent> = mutableListOf(),
        var fastWindowLoss: Double = 0.0,
        var fastWindowRtt: Long = 0L,

        // Slow window metrics
        // Slow window metrics
        val slowWindowPackets: MutableList<PacketEvent> = mutableListOf(),
        var slowWindowLoss: Double = 0.0,
        var slowWindowRtt: Long = 0L,

        // Congestion detection
        // Congestion detection
        var isCongested: Boolean = false,
        var congestionLevel: CongestionLevel = CongestionLevel.NONE,

        // Rate control
        // Rate control
        var currentRate: Long = 1000000L, // 1 Mbps default
        var targetRate: Long = 1000000L,
        var minRate: Long = 10000L,      // 10 Kbps minimum
        var maxRate: Long = 250000000L,  // 250 Mbps maximum

        // Timestamps
        // Timestamps
        var lastUpdate: Long = System.currentTimeMillis()
    )

    /**
     * Packet event for tracking
     */
    data class PacketEvent(
        val timestamp: Long,
        val success: Boolean,
        val rtt: Long,
        val size: Int
    )

    /**
     * Congestion levels
     */
    enum class CongestionLevel(val factor: Double) {
        NONE(1.0),
        LOW(0.9),
        MEDIUM(0.7),
        HIGH(0.5),
        SEVERE(0.3)
    }

    /**
     * Record packet transmission
     */
    fun recordPacket(
        transportType: TransportType,
        success: Boolean,
        rtt: Long,
        size: Int
    ) {
        val state = getOrCreateState(transportType)
        val now = System.currentTimeMillis()

        val event = PacketEvent(now, success, rtt, size)

        // Add to both windows
        // Add to both windows
        state.fastWindowPackets.add(event)
        state.slowWindowPackets.add(event)

        // Clean old events
        // Clean old events
        cleanWindow(state.fastWindowPackets, now, fastWindow)
        cleanWindow(state.slowWindowPackets, now, slowWindowMax)

        // Update metrics
        // Update metrics
        updateMetrics(state)

        // Detect congestion
        // Detect congestion
        detectCongestion(state)

        // Adjust rate
        // Adjust rate
        adjustRate(state, transportType)

        state.lastUpdate = now
    }

    /**
     * Clean old events from window
     */
    private fun cleanWindow(window: MutableList<PacketEvent>, now: Long, maxAge: Long) {
        window.removeAll { now - it.timestamp > maxAge }
    }

    /**
     * Update window metrics
     */
    private fun updateMetrics(state: CongestionState) {
        // Fast window
        // Fast window
        if (state.fastWindowPackets.isNotEmpty()) {
            val failed = state.fastWindowPackets.count { !it.success }
            state.fastWindowLoss = failed.toDouble() / state.fastWindowPackets.size
            state.fastWindowRtt = state.fastWindowPackets
                .filter { it.success }
                .map { it.rtt }
                .average()
                .toLong()
        }

        // Slow window
        // Slow window
        if (state.slowWindowPackets.isNotEmpty()) {
            val failed = state.slowWindowPackets.count { !it.success }
            state.slowWindowLoss = failed.toDouble() / state.slowWindowPackets.size
            state.slowWindowRtt = state.slowWindowPackets
                .filter { it.success }
                .map { it.rtt }
                .average()
                .toLong()
        }
    }

    /**
     * ENHANCEMENT 4.1: Detect congestion using both windows
     */
    private fun detectCongestion(state: CongestionState) {
        // Fast window: detect sudden congestion
        // Fast window: detect sudden congestion
        val fastCongestion = state.fastWindowLoss > 0.1 || state.fastWindowRtt > 500

        // Slow window: detect persistent congestion
        // Slow window: detect persistent congestion
        val slowCongestion = state.slowWindowLoss > 0.05 || state.slowWindowRtt > 300

        // Determine congestion level
        // Determine congestion level
        state.congestionLevel = when {
            state.fastWindowLoss > 0.5 || state.slowWindowLoss > 0.3 -> CongestionLevel.SEVERE
            state.fastWindowLoss > 0.3 || state.slowWindowLoss > 0.2 -> CongestionLevel.HIGH
            state.fastWindowLoss > 0.2 || state.slowWindowLoss > 0.1 -> CongestionLevel.MEDIUM
            fastCongestion || slowCongestion -> CongestionLevel.LOW
            else -> CongestionLevel.NONE
        }

        val wasCongested = state.isCongested
        state.isCongested = state.congestionLevel != CongestionLevel.NONE

        if (!wasCongested && state.isCongested) {
            Timber.w("Congestion detected: ${state.congestionLevel} (fast loss: ${state.fastWindowLoss}, slow loss: ${state.slowWindowLoss})")
        } else if (wasCongested && !state.isCongested) {
            Timber.i("Congestion cleared")
        }
    }

    /**
     * ENHANCEMENT 4.1: Adjust transmission rate based on congestion
     */
    private fun adjustRate(state: CongestionState, transportType: TransportType) {
        val oldRate = state.currentRate

        when (state.congestionLevel) {
            CongestionLevel.NONE -> {
                // No congestion: increase rate gradually (additive increase)
                // No congestion: increase rate gradually (additive increase)
                state.targetRate = min(state.maxRate, state.currentRate + 100000L) // +100 Kbps
                state.targetRate = min(state.maxRate, state.currentRate + 100000L) // +100 Kbps
            }

            CongestionLevel.LOW -> {
                // Low congestion: maintain or slightly decrease
                // Low congestion: maintain or slightly decrease
                state.targetRate = (state.currentRate * 0.95).toLong()
            }

            CongestionLevel.MEDIUM -> {
                // Medium congestion: decrease moderately (multiplicative decrease)
                // Medium congestion: decrease moderately (multiplicative decrease)
                state.targetRate = (state.currentRate * 0.7).toLong()
            }

            CongestionLevel.HIGH -> {
                // High congestion: significant decrease
                // High congestion: significant decrease
                state.targetRate = (state.currentRate * 0.5).toLong()
            }

            CongestionLevel.SEVERE -> {
                // Severe congestion: drop to minimum
                // Severe congestion: drop to minimum
                state.targetRate = max(state.minRate, (state.currentRate * 0.3).toLong())            }
        }

        // Ensure rate is within bounds
        // Ensure rate is within bounds
        state.targetRate = max(state.minRate, min(state.maxRate, state.targetRate))

        // Apply rate change gradually (exponential moving average)
        // Apply rate change gradually (exponential moving average)
        state.currentRate = ((state.currentRate * 0.8) + (state.targetRate * 0.2)).toLong()

        if (oldRate != state.currentRate) {
            Timber.d("Rate adjusted: ${oldRate / 1000}Kbps -> ${state.currentRate / 1000}Kbps (level: ${state.congestionLevel})")
        }

        // Report to AI for learning
        ai?.recordCongestionMetrics(
            transportType,
            state.congestionLevel.ordinal,
            state.fastWindowLoss,
            state.slowWindowLoss,
            state.currentRate
        )
    }

    /**
     * Get current rate limit for transport
     */
    fun getCurrentRate(transportType: TransportType): Long {
        return getOrCreateState(transportType).currentRate
    }

    /**
     * Get congestion level for transport
     */
    fun getCongestionLevel(transportType: TransportType): CongestionLevel {
        return getOrCreateState(transportType).congestionLevel
    }

    /**
     * Check if transport is congested
     */
    fun isCongested(transportType: TransportType): Boolean {
        return getOrCreateState(transportType).isCongested
    }

    /**
     * Get transmission rate recommendation
     */
    fun getRecommendedRate(transportType: TransportType): Long {
        val state = getOrCreateState(transportType)
        return state.currentRate
    }

    /**
     * Should throttle transmission?
     */
    fun shouldThrottle(transportType: TransportType, dataSize: Int): Boolean {
        val state = getOrCreateState(transportType)

        // Calculate time needed to send at current rate
        // Calculate time needed to send at current rate
        val timeNeeded = (dataSize * 8 * 1000) / state.currentRate // in ms

        // Throttle if severe congestion or would take too long
        // Throttle if severe congestion or would take too long
        return state.congestionLevel == CongestionLevel.SEVERE || timeNeeded > 5000
    }

    /**
     * Get recommended delay before next transmission
     */
    fun getRecommendedDelay(transportType: TransportType, dataSize: Int): Long {
        val state = getOrCreateState(transportType)

        if (!state.isCongested) return 0L

        // Calculate inter-packet gap based on current rate
        // Calculate inter-packet gap based on current rate
        val bitsPerSecond = state.currentRate
        val pacingDelay = (dataSize * 8 * 1000L) / bitsPerSecond // ms

        return max(0L, min(1000L, pacingDelay))
    }

    /**
     * Reset congestion state
     */
    fun reset(transportType: TransportType) {
        transportStates.remove(transportType)
        Timber.d("Congestion state reset for $transportType")
    }

    /**
     * Get statistics
     */
    fun getStats(transportType: TransportType): CongestionStats {
        val state = getOrCreateState(transportType)

        return CongestionStats(
            fastWindowLoss = state.fastWindowLoss,
            slowWindowLoss = state.slowWindowLoss,
            fastWindowRtt = state.fastWindowRtt,
            slowWindowRtt = state.slowWindowRtt,
            congestionLevel = state.congestionLevel,
            currentRate = state.currentRate,
            targetRate = state.targetRate
        )
    }

    /**
     * Get or create state for transport
     */
    private fun getOrCreateState(transportType: TransportType): CongestionState {
        return transportStates.getOrPut(transportType) { CongestionState() }
    }
}

/**
 * Congestion statistics
 */
data class CongestionStats(
    val fastWindowLoss: Double,
    val slowWindowLoss: Double,
    val fastWindowRtt: Long,
    val slowWindowRtt: Long,
    val congestionLevel: DualWindowCongestionController.CongestionLevel,
    val currentRate: Long,
    val targetRate: Long
)