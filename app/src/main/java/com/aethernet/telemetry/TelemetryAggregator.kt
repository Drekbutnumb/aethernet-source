package com.aethernet.telemetry

import android.content.Context
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.NetworkProfileManager
import com.aethernet.core.TransportType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import com.aethernet.network.orchestrator.NetworkState
import kotlinx.coroutines.cancel


/**
 * TelemetryAggregator - Device-Capability-Driven Telemetry Collection
 * 
 * INTEGRATED WITH DEVICE CAPABILITIES:
 * Dynamically adjusts telemetry collection intervals based on:
 * - Device performance tier (LOW/MEDIUM/HIGH)
 * - Thermal status
 * - Battery level
 * - Network activity state
 * 
 * This prevents telemetry overhead on low-end devices while maintaining
 * observability on high-end devices.
 */
@Singleton
class TelemetryAggregator @Inject constructor(
    private val context: Context,
    private val networkProfileManager: NetworkProfileManager,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val ai: AdaptiveIntelligenceEngine
) {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    // Event counters
    // Event counters
    private val messagesSent = AtomicLong(0)
    private val messagesFailed = AtomicLong(0)
    private val transfersCompleted = AtomicLong(0)
    private val transfersFailed = AtomicLong(0)
    private val policyDenials = AtomicLong(0)
    private val policyApprovals = AtomicLong(0)
    
    // Performance metrics
    // Performance metrics
    private val transferThroughput = ConcurrentHashMap<String, Double>() // transferId -> Kbps
    private val connectionLatencies = ConcurrentHashMap<String, Long>() // peerId -> ms

    // Summary state flow
    // Summary state flow
    private val _summary = MutableStateFlow(TelemetrySummary())
    val summary: StateFlow<TelemetrySummary> = _summary.asStateFlow()
    
    // Current network state for telemetry
    // Current network state for telemetry
    @Volatile
    private var currentNetworkState = NetworkProfileManager.ProfileNetworkState.IDLE

    init {
        startAggregation()
        monitorNetworkState()
    }
    
    /**
     * Monitor network state changes to adjust telemetry intervals
     */
    private fun monitorNetworkState() {
        scope.launch {
            while (isActive) {
                currentNetworkState = when {
                    combatModeManager.isInCombatMode() -> NetworkProfileManager.ProfileNetworkState.COMBAT
                    hasRecentActivity() -> NetworkProfileManager.ProfileNetworkState.ACTIVE
                    else -> NetworkProfileManager.ProfileNetworkState.IDLE
                }
                delay(5000L) // Check every 5 seconds
            }
        }
    }
    
    /**
     * Check if there's recent network activity
     */
    private fun hasRecentActivity(): Boolean {
        // PERFORMANCE: Consider refactoring to use await() instead of .get()
        // PERFORMANCE: Consider refactoring to use await() instead of .get()
        val recentMessages = messagesSent.get() + messagesFailed.get()
        val recentTransfers = transfersCompleted.get() + transfersFailed.get()
        return recentMessages > 0 || recentTransfers > 0
    }
    
    /**
     * Get current telemetry interval based on device capabilities and network state
     */
    private fun getCurrentTelemetryInterval(): Long {
        return networkProfileManager.getTelemetryInterval(currentNetworkState)
    }
    
    /**
     * Start periodic aggregation and summary emission with capability-driven intervals
     */
    private fun startAggregation() {
        scope.launch {
            while (isActive) {
                val interval = getCurrentTelemetryInterval()
                delay(interval)
                emitSummary(interval)
                feedMetricsToAI()
            }
        }
    }
    
    /**
     * Record message event
     */
    fun recordMessage(success: Boolean) {
        if (success) {
            messagesSent.incrementAndGet()
        } else {
            messagesFailed.incrementAndGet()
        }
    }
    
    /**
     * Record transfer event
     */
    fun recordTransfer(transferId: String, success: Boolean, throughputKbps: Double? = null) {
        if (success) {
            transfersCompleted.incrementAndGet()
            throughputKbps?.let { transferThroughput[transferId] = it }
        } else {
            transfersFailed.incrementAndGet()
        }
    }
    
    /**
     * Record policy decision
     */
    fun recordPolicyDecision(approved: Boolean) {
        if (approved) {
            policyApprovals.incrementAndGet()
        } else {
            policyDenials.incrementAndGet()
        }
    }
    
    /**
     * Record connection latency
     */
    fun recordLatency(peerId: String, latencyMs: Long) {
        connectionLatencies[peerId] = latencyMs
    }
    
    /**
     * Emit aggregated summary
     */
    private fun emitSummary(intervalMs: Long) {
        val summary = TelemetrySummary(
            timestamp = System.currentTimeMillis(),
            messagesSent = messagesSent.get(),
            messagesFailed = messagesFailed.get(),
            messagingSuccessRate = calculateSuccessRate(messagesSent.get(), messagesFailed.get()),
            transfersCompleted = transfersCompleted.get(),
            transfersFailed = transfersFailed.get(),
            transferSuccessRate = calculateSuccessRate(transfersCompleted.get(), transfersFailed.get()),
            averageThroughputKbps = transferThroughput.values.average().takeIf { !it.isNaN() } ?: 0.0,
            averageLatencyMs = connectionLatencies.values.average().takeIf { !it.isNaN() }?.toLong() ?: 0L,
            policyApprovals = policyApprovals.get(),
            policyDenials = policyDenials.get(),
            policyDenialRate = calculateDenialRate(policyApprovals.get(), policyDenials.get())
        )
        
        _summary.value = summary
        
        Timber.i("""
            📊 TELEMETRY SUMMARY (${intervalMs}ms window, state: $currentNetworkState)
            Messages: ${summary.messagesSent} sent, ${summary.messagesFailed} failed (${String.format("%.1f", summary.messagingSuccessRate * 100)}% success)
            Transfers: ${summary.transfersCompleted} completed, ${summary.transfersFailed} failed (${String.format("%.1f", summary.transferSuccessRate * 100)}% success)
            Performance: ${String.format("%.2f", summary.averageThroughputKbps)} Kbps avg, ${summary.averageLatencyMs}ms latency
            Policy: ${summary.policyApprovals} approved, ${summary.policyDenials} denied (${String.format("%.1f", summary.policyDenialRate * 100)}% denial)
        """.trimIndent())
        
        // Clear throughput and latency maps for next window
        // Clear throughput and latency maps for next window
        transferThroughput.clear()
        connectionLatencies.clear()
    }
    
    /**
     * Calculate success rate
     */
    private fun calculateSuccessRate(success: Long, failure: Long): Double {
        val total = success + failure
        return if (total > 0) success.toDouble() / total else 1.0
    }
    
    /**
     * Calculate denial rate
     */
    private fun calculateDenialRate(approvals: Long, denials: Long): Double {
        val total = approvals + denials
        return if (total > 0) denials.toDouble() / total else 0.0
    }
    
    /**
     * Export summary for external analysis
     */
    fun exportSummary(): TelemetrySummary = _summary.value
    
    /**
     * Feed metrics to AI for learning and optimization
     */
    private fun feedMetricsToAI() {
        try {
            // Build transport performance map from throughput data
            val transportPerformance = mutableMapOf<TransportType, Pair<Double, Double>>()
            
            transferThroughput.forEach { (transferId, kbps) ->
                // Infer transport type from transfer ID or metadata
                val transport = when {
                    transferId.contains("wifi", ignoreCase = true) -> TransportType.WIFI_DIRECT
                    transferId.contains("bt", ignoreCase = true) -> TransportType.BLUETOOTH_CLASSIC
                    transferId.contains("ble", ignoreCase = true) -> TransportType.BLUETOOTH_LE
                    else -> TransportType.WIFI_DIRECT // Default
                }
                
                val avgLatency = connectionLatencies.values.average().takeIf { !it.isNaN() } ?: 0.0
                transportPerformance[transport] = Pair(kbps * 1000, avgLatency) // Convert to bps
            }
            
            // Update AI with transport performance
            transportPerformance.forEach { (type, metrics) ->
                val (throughput, latency) = metrics
                ai.updateTransportState(
                    transportType = type,
                    success = calculateCurrentSuccessRate() > 0.5,
                    latencyMs = latency.toLong()
                )
            }
            
            // Update global health status
            ai.updateGlobalHealth()
            
        } catch (e: Exception) {
            Timber.w(e, "Error feeding metrics to AI")
        }
    }
    
    /**
     * Calculate current success rate for AI
     */
    private fun calculateCurrentSuccessRate(): Double {
        val sent = messagesSent.get().toDouble()
        val failed = messagesFailed.get().toDouble()
        return if (sent + failed > 0) sent / (sent + failed) else 1.0
    }
    
    /**
     * Reset all counters (useful for testing)
     */
    fun reset() {
        messagesSent.set(0)
        messagesFailed.set(0)
        transfersCompleted.set(0)
        transfersFailed.set(0)
        policyDenials.set(0)
        policyApprovals.set(0)
        transferThroughput.clear()
        connectionLatencies.clear()
    }
    
    private fun validateStateTransition(from: Any?, to: Any): Boolean {
        // State transition validation
        // State transition validation
        Timber.d("State: $from -> $to")
        return true
    }

    // ═══════════════════════════════════════════════════════════════════════════════
    // SETTINGS INTEGRATION METHODS
    // ═══════════════════════════════════════════════════════════════════════════════

    @Volatile
    private var collectionIntervalMs: Long = 1000L

    /**
     * Set telemetry collection interval
     * @param intervalMs Collection interval in milliseconds
     */
    fun setCollectionInterval(intervalMs: Long) {
        collectionIntervalMs = intervalMs.coerceIn(100L, 60000L)
        Timber.d("Telemetry collection interval set to: ${collectionIntervalMs}ms")
    }

    /**
     * Get current collection interval
     */
    fun getCollectionInterval(): Long = collectionIntervalMs

    /**
     * Get transport metrics for settings display
     * Returns metrics keyed by TransportType
     */
    fun getTransportMetrics(): Map<TransportType, TransportMetricsSummary> {
        // Build transport metrics from internal state
        val metrics = mutableMapOf<TransportType, TransportMetricsSummary>()
        
        // Aggregate from throughput data
        val avgThroughput = transferThroughput.values.average().takeIf { !it.isNaN() } ?: 0.0
        val avgLatency = connectionLatencies.values.average().takeIf { !it.isNaN() }?.toLong() ?: 0L
        
        // Create summary for primary transport types
        TransportType.entries.forEach { type ->
            if (type.isLocalTransport()) {
                metrics[type] = TransportMetricsSummary(
                    transportType = type,
                    averageLatency = avgLatency,
                    successRate = calculateCurrentSuccessRate().toFloat(),
                    throughputKbps = avgThroughput
                )
            }
        }
        
        return metrics
    }

    /**
     * Get aggregated metrics for diagnostics
     */
    fun getAggregatedMetrics(): AggregatedMetrics {
        return AggregatedMetrics(
            totalSent = messagesSent.get(),
            totalReceived = messagesSent.get(), // Simplified - would need separate counter
            totalErrors = messagesFailed.get(),
            totalBytesSent = (transferThroughput.values.sum() * 1024).toLong(),
            totalBytesReceived = 0L,
            averageLatency = connectionLatencies.values.average().takeIf { !it.isNaN() } ?: 0.0
        )
    }

    fun shutdown() {
        scope.cancel()
        Timber.d("Shutdown complete")
    }

}

/**
 * Transport metrics summary for settings UI
 */
data class TransportMetricsSummary(
    val transportType: TransportType,
    val averageLatency: Long = 0,
    val successRate: Float = 0f,
    val throughputKbps: Double = 0.0
)

/**
 * Aggregated metrics for diagnostics
 */
data class AggregatedMetrics(
    val totalSent: Long = 0,
    val totalReceived: Long = 0,
    val totalErrors: Long = 0,
    val totalBytesSent: Long = 0,
    val totalBytesReceived: Long = 0,
    val averageLatency: Double = 0.0
)

/**
 * Aggregated telemetry summary
 */
data class TelemetrySummary(
    val timestamp: Long = System.currentTimeMillis(),
    val messagesSent: Long = 0,
    val messagesFailed: Long = 0,
    val messagingSuccessRate: Double = 1.0,
    val transfersCompleted: Long = 0,
    val transfersFailed: Long = 0,
    val transferSuccessRate: Double = 1.0,
    val averageThroughputKbps: Double = 0.0,
    val averageLatencyMs: Long = 0,
    val policyApprovals: Long = 0,
    val policyDenials: Long = 0,
    val policyDenialRate: Double = 0.0
)
