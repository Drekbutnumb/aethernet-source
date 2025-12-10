package com.aethernet.network.monitoring

import com.aethernet.network.connection.ConnectionManagerStatistics
import com.aethernet.network.routing.RoutingStatistics
import com.aethernet.core.TransportType
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber


/**
 * NetworkStatisticsCollector - Comprehensive network monitoring
 *
 * Collects and aggregates statistics from:
 * - Transport layer (latency, throughput, switches)
 * - Connection layer (health, migrations, activity)
 * - Routing layer (table size, discoveries, failures)
 *
 * Features:
 * - Low-overhead collection using ring buffers
 * - Rolling averages for latency and throughput
 * - Per-peer and per-transport metrics
 * - Real-time statistics flow
 */
@Singleton
class NetworkStatisticsCollector @Inject constructor() {

    companion object {
        private const val LATENCY_HISTORY_SIZE = 100
        private const val THROUGHPUT_HISTORY_SIZE = 50
        private const val STATISTICS_UPDATE_INTERVAL_MS = 5000L
    }

    // Start time
    // Start time
    private val startTime = System.currentTimeMillis()

    // Message counters
    // Message counters
    val messagesSent = AtomicLong(0)
    val messagesReceived = AtomicLong(0)
    val messagesDropped = AtomicLong(0)
    val messagesRetried = AtomicLong(0)

    // Byte counters
    // Byte counters
    val bytesSent = AtomicLong(0)
    val bytesReceived = AtomicLong(0)

    // Connection counters
    // Connection counters
    val connectionsEstablished = AtomicLong(0)
    val connectionsFailed = AtomicLong(0)
    val disconnections = AtomicLong(0)

    // Routing counters
    // Routing counters
    val routeDiscoveries = AtomicLong(0)
    val routeFailures = AtomicLong(0)
    val routeRepairs = AtomicLong(0)

    // Transport counters
    // Transport counters
    val transportSwitches = AtomicLong(0)
    val transportFailures = AtomicLong(0)

    // Latency tracking (ring buffer)
    // Latency tracking (ring buffer)
    private val latencyHistory = RingBuffer<Long>(LATENCY_HISTORY_SIZE)

    // Throughput tracking (ring buffer)
    // Throughput tracking (ring buffer)
    private val throughputHistory = RingBuffer<Long>(THROUGHPUT_HISTORY_SIZE)

    // Per-peer statistics
    // Per-peer statistics
    private val peerStatistics = ConcurrentHashMap<String, PeerStatistics>()

    // Per-transport statistics
    // Per-transport statistics
    private val transportStatistics = ConcurrentHashMap<TransportType, TransportStatistics>()

    // Current network statistics
    // Current network statistics
    private val _currentStatistics = MutableStateFlow(NetworkStatistics())
    val currentStatistics: StateFlow<NetworkStatistics> = _currentStatistics.asStateFlow()

    /**
     * Record a sent message
     */
    fun recordMessageSent(peerId: String, bytes: Long, latencyMs: Long) {
        messagesSent.incrementAndGet()
        bytesSent.addAndGet(bytes)
        latencyHistory.add(latencyMs)

        peerStatistics.computeIfAbsent(peerId) { PeerStatistics(peerId) }
            .apply {
                messagesSent.incrementAndGet()
                bytesSent.addAndGet(bytes)
                updateLatency(latencyMs)
            }
    }

    /**
     * Record a received message
     */
    fun recordMessageReceived(peerId: String, bytes: Long) {
        messagesReceived.incrementAndGet()
        bytesReceived.addAndGet(bytes)

        peerStatistics.computeIfAbsent(peerId) { PeerStatistics(peerId) }
            .apply {
                messagesReceived.incrementAndGet()
                bytesReceived.addAndGet(bytes)
            }
    }

    /**
     * Record a dropped message
     */
    fun recordMessageDropped(peerId: String, reason: String) {
        messagesDropped.incrementAndGet()

        peerStatistics.computeIfAbsent(peerId) { PeerStatistics(peerId) }
            .messagesDropped.incrementAndGet()
    }

    /**
     * Record a message retry
     */
    fun recordMessageRetry(peerId: String) {
        messagesRetried.incrementAndGet()

        peerStatistics.computeIfAbsent(peerId) { PeerStatistics(peerId) }
            .messagesRetried.incrementAndGet()
    }

    /**
     * Record connection established
     */
    fun recordConnectionEstablished(peerId: String, transport: TransportType) {
        connectionsEstablished.incrementAndGet()

        peerStatistics.computeIfAbsent(peerId) { PeerStatistics(peerId) }
            .connectionsEstablished.incrementAndGet()

        transportStatistics.computeIfAbsent(transport) { TransportStatistics(transport) }
            .connectionsEstablished.incrementAndGet()
    }

    /**
     * Record connection failed
     */
    fun recordConnectionFailed(peerId: String, transport: TransportType?) {
        connectionsFailed.incrementAndGet()

        // Only record transport-specific stats if transport is known
        transport?.let { transportType ->
            transportStatistics.computeIfAbsent(transportType) { TransportStatistics(transportType) }
                .connectionsFailed.incrementAndGet()
        }
    }

    /**
     * Record disconnection
     */
    fun recordDisconnection(peerId: String) {
        disconnections.incrementAndGet()

        peerStatistics.computeIfAbsent(peerId) { PeerStatistics(peerId) }
            .disconnections.incrementAndGet()
    }

    /**
     * Record transport switch
     */
    fun recordTransportSwitch(
        peerId: String,
        fromTransport: TransportType,
        toTransport: TransportType
    ) {
        transportSwitches.incrementAndGet()

        transportStatistics.computeIfAbsent(fromTransport) { TransportStatistics(fromTransport) }
            .switchesFrom.incrementAndGet()

        transportStatistics.computeIfAbsent(toTransport) { TransportStatistics(toTransport) }
            .switchesTo.incrementAndGet()
    }

    /**
     * Record transport failure
     */
    fun recordTransportFailure(transport: TransportType) {
        transportFailures.incrementAndGet()

        transportStatistics.computeIfAbsent(transport) { TransportStatistics(transport) }
            .failures.incrementAndGet()
    }

    /**
     * Record route discovery
     */
    fun recordRouteDiscovery(destinationId: String, hops: Int, discoveryTimeMs: Long) {
        routeDiscoveries.incrementAndGet()
    }

    /**
     * Record route failure
     */
    fun recordRouteFailure(destinationId: String) {
        routeFailures.incrementAndGet()
    }

    /**
     * Record route repair
     */
    fun recordRouteRepair(destinationId: String) {
        routeRepairs.incrementAndGet()
    }

    /**
     * Record throughput sample
     */
    fun recordThroughput(bytesPerSecond: Long) {
        throughputHistory.add(bytesPerSecond)
    }

    /**
     * Update statistics from component statistics
     */
    fun update(
        connectionStats: ConnectionManagerStatistics? = null,
        routingStats: RoutingStatistics? = null,
        transportStats: Map<TransportType, TransportStatisticsSnapshot>? = null
    ) {
        val stats = NetworkStatistics(
            // Core metrics
            // Core metrics
            uptime = getUptime(),
            // PERFORMANCE: Consider refactoring to use await() instead of .get()
            // PERFORMANCE: Consider refactoring to use await() instead of .get()
            messagesSent = messagesSent.get(),
            messagesReceived = messagesReceived.get(),
            messagesDropped = messagesDropped.get(),
            messagesRetried = messagesRetried.get(),
            bytesSent = bytesSent.get(),
            bytesReceived = bytesReceived.get(),
            bytesTransferred = bytesSent.get() + bytesReceived.get(),

            // Connection metrics
            // Connection metrics
            connectionsEstablished = connectionsEstablished.get(),
            connectionsFailed = connectionsFailed.get(),
            disconnections = disconnections.get(),
            activeConnections = connectionStats?.activeConnections ?: 0,

            // Routing metrics
            // Routing metrics
            routeDiscoveries = routeDiscoveries.get(),
            routeFailures = routeFailures.get(),
            routeRepairs = routeRepairs.get(),
            routingTableSize = routingStats?.totalRoutes ?: 0,
            activeRoutes = routingStats?.activeRoutes ?: 0,

            // Transport metrics
            // Transport metrics
            transportSwitches = transportSwitches.get(),
            transportFailures = transportFailures.get(),

            // Calculated metrics
            // Calculated metrics
            averageLatency = getAverageLatency(),
            packetLossRate = getPacketLossRate(),
            averageThroughput = getAverageThroughput(),

            // Component statistics
            // Component statistics
            connectionStatistics = connectionStats,
            routingStatistics = routingStats,
            transportStatistics = transportStats,

            // Per-peer statistics
            // Per-peer statistics
            peerStatistics = peerStatistics.values.toList(),

            // Per-transport statistics
            // Per-transport statistics
            transportBreakdown = this.transportStatistics.values.toList(),

            timestamp = System.currentTimeMillis()
        )

        _currentStatistics.value = stats
    }

    /**
     * Get uptime in milliseconds
     */
    fun getUptime(): Long {
        return System.currentTimeMillis() - startTime
    }

    /**
     * Get average latency from history
     */
    fun getAverageLatency(): Long {
        val history = latencyHistory.toList()
        return if (history.isEmpty()) 0L else history.average().toLong()
    }

    /**
     * Get packet loss rate
     */
    fun getPacketLossRate(): Float {
        val sent = messagesSent.get()
        val dropped = messagesDropped.get()

        return if (sent == 0L) 0f else (dropped.toFloat() / sent.toFloat())
    }

    /**
     * Get average throughput
     */
    fun getAverageThroughput(): Long {
        val history = throughputHistory.toList()
        return if (history.isEmpty()) 0L else history.average().toLong()
    }

    /**
     * Get statistics for a specific peer
     */
    fun getPeerStatistics(peerId: String): PeerStatistics? {
        return peerStatistics[peerId]
    }

    /**
     * Get statistics for a specific transport
     */
    fun getTransportStatistics(transport: TransportType): TransportStatistics? {
        return transportStatistics[transport]
    }

    /**
     * Get all peer statistics
     */
    fun getAllPeerStatistics(): List<PeerStatistics> {
        return peerStatistics.values.toList()
    }

    /**
     * Get all transport statistics
     */
    fun getAllTransportStatistics(): List<TransportStatistics> {
        return transportStatistics.values.toList()
    }

    /**
     * Reset all statistics
     */
    fun reset() {
        messagesSent.set(0)
        messagesReceived.set(0)
        messagesDropped.set(0)
        messagesRetried.set(0)
        bytesSent.set(0)
        bytesReceived.set(0)
        connectionsEstablished.set(0)
        connectionsFailed.set(0)
        disconnections.set(0)
        routeDiscoveries.set(0)
        routeFailures.set(0)
        routeRepairs.set(0)
        transportSwitches.set(0)
        transportFailures.set(0)

        latencyHistory.clear()
        throughputHistory.clear()
        peerStatistics.clear()
        transportStatistics.clear()
    }
}

// ========== Supporting Classes ==========
// ========== Supporting Classes ==========

/**
 * Per-peer statistics
 */
data class PeerStatistics(
    val peerId: String
) {
    val messagesSent = AtomicLong(0)
    val messagesReceived = AtomicLong(0)
    val messagesDropped = AtomicLong(0)
    val messagesRetried = AtomicLong(0)
    val bytesSent = AtomicLong(0)
    val bytesReceived = AtomicLong(0)
    val connectionsEstablished = AtomicLong(0)
    val disconnections = AtomicLong(0)

    private val latencyHistory = RingBuffer<Long>(20)
    private var lastActivity = System.currentTimeMillis()

    fun updateLatency(latencyMs: Long) {
        latencyHistory.add(latencyMs)
        lastActivity = System.currentTimeMillis()
    }

    fun getAverageLatency(): Long {
        val history = latencyHistory.toList()
        return if (history.isEmpty()) 0L else history.average().toLong()
    }

    fun getLastActivity(): Long = lastActivity

    fun getSnapshot(): PeerStatisticsSnapshot {
        return PeerStatisticsSnapshot(
            peerId = peerId,
            messagesSent = messagesSent.get(),
            messagesReceived = messagesReceived.get(),
            messagesDropped = messagesDropped.get(),
            bytesSent = bytesSent.get(),
            bytesReceived = bytesReceived.get(),
            averageLatency = getAverageLatency(),
            lastActivity = lastActivity
        )
    }
}

/**
 * Immutable peer statistics snapshot
 */
data class PeerStatisticsSnapshot(
    val peerId: String,
    val messagesSent: Long,
    val messagesReceived: Long,
    val messagesDropped: Long,
    val bytesSent: Long,
    val bytesReceived: Long,
    val averageLatency: Long,
    val lastActivity: Long
)

/**
 * Per-transport statistics
 */
data class TransportStatistics(
    val transport: TransportType
) {
    val connectionsEstablished = AtomicLong(0)
    val connectionsFailed = AtomicLong(0)
    val switchesFrom = AtomicLong(0)
    val switchesTo = AtomicLong(0)
    val failures = AtomicLong(0)
    val bytesSent = AtomicLong(0)
    val bytesReceived = AtomicLong(0)

    fun getSnapshot(): TransportStatisticsSnapshot {
        return TransportStatisticsSnapshot(
            transport = transport,
            connectionsEstablished = connectionsEstablished.get(),
            connectionsFailed = connectionsFailed.get(),
            switchesFrom = switchesFrom.get(),
            switchesTo = switchesTo.get(),
            failures = failures.get(),
            bytesSent = bytesSent.get(),
            bytesReceived = bytesReceived.get()
        )
    }
}

/**
 * Immutable transport statistics snapshot
 */
data class TransportStatisticsSnapshot(
    val transport: TransportType,
    val connectionsEstablished: Long,
    val connectionsFailed: Long,
    val switchesFrom: Long,
    val switchesTo: Long,
    val failures: Long,
    val bytesSent: Long,
    val bytesReceived: Long
)

/**
 * Complete network statistics
 */
data class NetworkStatistics(
    // Core metrics
    // Core metrics
    val uptime: Long = 0,
    val messagesSent: Long = 0,
    val messagesReceived: Long = 0,
    val messagesDropped: Long = 0,
    val messagesRetried: Long = 0,
    val bytesSent: Long = 0,
    val bytesReceived: Long = 0,
    val bytesTransferred: Long = 0,

    // Connection metrics
    // Connection metrics
    val connectionsEstablished: Long = 0,
    val connectionsFailed: Long = 0,
    val disconnections: Long = 0,
    val activeConnections: Int = 0,

    // Routing metrics
    // Routing metrics
    val routeDiscoveries: Long = 0,
    val routeFailures: Long = 0,
    val routeRepairs: Long = 0,
    val routingTableSize: Int = 0,
    val activeRoutes: Int = 0,

    // Transport metrics
    // Transport metrics
    val transportSwitches: Long = 0,
    val transportFailures: Long = 0,

    // Calculated metrics
    // Calculated metrics
    val averageLatency: Long = 0,
    val packetLossRate: Float = 0f,
    val averageThroughput: Long = 0,

    // Component statistics
    // Component statistics
    val connectionStatistics: ConnectionManagerStatistics? = null,
    val routingStatistics: RoutingStatistics? = null,
    val transportStatistics: Map<TransportType, TransportStatisticsSnapshot>? = null,

    // Per-peer statistics
    // Per-peer statistics
    val peerStatistics: List<PeerStatistics> = emptyList(),

    // Per-transport statistics
    // Per-transport statistics
    val transportBreakdown: List<TransportStatistics> = emptyList(),

    val timestamp: Long = System.currentTimeMillis()
) {
    /**
     * Convert to JSON for debugging
     */
    fun toJson(): String {
        return buildString {
            appendLine("{")
            appendLine("  \"uptime\": $uptime,")
            appendLine("  \"messages\": {")
            appendLine("    \"sent\": $messagesSent,")
            appendLine("    \"received\": $messagesReceived,")
            appendLine("    \"dropped\": $messagesDropped,")
            appendLine("    \"retried\": $messagesRetried")
            appendLine("  },")
            appendLine("  \"bytes\": {")
            appendLine("    \"sent\": $bytesSent,")
            appendLine("    \"received\": $bytesReceived,")
            appendLine("    \"total\": $bytesTransferred")
            appendLine("  },")
            appendLine("  \"connections\": {")
            appendLine("    \"established\": $connectionsEstablished,")
            appendLine("    \"failed\": $connectionsFailed,")
            appendLine("    \"disconnections\": $disconnections,")
            appendLine("    \"active\": $activeConnections")
            appendLine("  },")
            appendLine("  \"routing\": {")
            appendLine("    \"tableSize\": $routingTableSize,")
            appendLine("    \"activeRoutes\": $activeRoutes,")
            appendLine("    \"discoveries\": $routeDiscoveries,")
            appendLine("    \"failures\": $routeFailures,")
            appendLine("    \"repairs\": $routeRepairs")
            appendLine("  },")
            appendLine("  \"performance\": {")
            appendLine("    \"averageLatency\": $averageLatency,")
            appendLine("    \"packetLossRate\": $packetLossRate,")
            appendLine("    \"throughput\": $averageThroughput")
            appendLine("  },")
            appendLine("  \"timestamp\": $timestamp")
            appendLine("}")
        }
    }
}

/**
 * Simple ring buffer for fixed-size history
 */
private class RingBuffer<T>(private val capacity: Int) {
    private val buffer = ArrayList<T>(capacity)

    @Synchronized
    fun add(item: T) {
        if (buffer.size >= capacity) {
            buffer.removeAt(0)
        }
        buffer.add(item)
    }

    @Synchronized
    fun toList(): List<T> {
        return buffer.toList()
    }

    @Synchronized
    fun clear() {
        buffer.clear()
    }

    @Synchronized
    fun size(): Int = buffer.size

    private fun validateStateTransition(from: Any?, to: Any): Boolean {
        // State transition validation
        // State transition validation
        Timber.d("State: $from -> $to")
        return true
    }

}