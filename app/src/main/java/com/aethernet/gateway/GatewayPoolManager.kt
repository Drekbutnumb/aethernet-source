package com.aethernet.gateway

import com.aethernet.ai.AdaptiveIntelligenceEngine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber



/**
 * Gateway Pool Manager - Multi-gateway load balancing
 *
 * Manages a pool of available gateways and distributes load across them.
 * Wraps existing single-gateway selection without replacing it.
 */
@Singleton
class GatewayPoolManager @Inject constructor(
    private val ai: AdaptiveIntelligenceEngine

) {

    private val mutex = Mutex()
    private val gatewayPool = ConcurrentHashMap<NodeId, GatewayPoolEntry>()
    private val clientAssignments = ConcurrentHashMap<NodeId, NodeId>()  // clientId -> gatewayId

    // Configuration
    // Configuration
    var enabled = false  // Default: disabled for backward compatibility
    var maxClientsPerGateway = 10
    var rebalanceThreshold = 0.8  // Rebalance if any gateway > 80% capacity

    /**
     * Gateway pool entry with load tracking
     */
    data class GatewayPoolEntry(
        val announce: UplinkAnnounce,
        var currentClients: Int = 0,
        var totalRequests: Long = 0,
        var failedRequests: Long = 0,
        var lastUsed: Long = System.currentTimeMillis(),
        val selectionHistory: MutableList<Long> = mutableListOf()
    ) {
        /**
         * Calculate load factor (0.0 = empty, 1.0 = full)
         */
        fun loadFactor(): Double {
            return if (announce.maxClients > 0) {
                currentClients.toDouble() / announce.maxClients
            } else 0.0
        }

        /**
         * Calculate success rate
         */
        fun successRate(): Double {
            return if (totalRequests > 0) {
                (totalRequests - failedRequests).toDouble() / totalRequests
            } else 1.0
        }

        /**
         * Calculate composite score for load balancing
         */
        fun balancedScore(ai: AdaptiveIntelligenceEngine): Double {
            val baseScore = announce.calculateScore()
            val nodeReputation = ai.scoreNode(announce.gatewayId)
            val loadPenalty = loadFactor() * 0.5  // 50% penalty at full load
            val reliabilityBonus = successRate() * 0.2  // 20% bonus for reliability

            return baseScore * nodeReputation * (1.0 - loadPenalty + reliabilityBonus)
        }
    }

    /**
     * Report gateway to pool
     */
    suspend fun reportGateway(announce: UplinkAnnounce) {
        if (!enabled) return

        mutex.withLock {
            val existing = gatewayPool[announce.gatewayId]

            if (existing != null) {
                // Update existing
                // Update existing
                gatewayPool[announce.gatewayId] = existing.copy(
                    announce = announce,
                    lastUsed = System.currentTimeMillis()
                )
            } else {
                // Add new
                // Add new
                gatewayPool[announce.gatewayId] = GatewayPoolEntry(announce)
            }

            // Cleanup stale gateways
            // Cleanup stale gateways
            cleanupStale()
        }
    }

    /**
     * Select best gateway with load balancing
     * Returns null if pool is empty (falls back to original logic)
     */
    suspend fun selectBestGateway(clientId: NodeId, qos: QosPreferences): NodeId? {
        if (!enabled) return null  // Disabled: use original logic

        return mutex.withLock {
            // Filter eligible gateways
            // Filter eligible gateways
            val eligible = gatewayPool.values.filter { entry ->
                entry.announce.available &&
                        entry.announce.uplinkKbps >= qos.minBandwidthKbps &&
                        entry.announce.latencyMs <= qos.maxLatencyMs &&
                        entry.announce.hops <= qos.maxHops &&
                        entry.currentClients < maxClientsPerGateway
            }

            if (eligible.isEmpty()) return@withLock null

            // Check if client already assigned
            // Check if client already assigned
            val currentGateway = clientAssignments[clientId]
            if (currentGateway != null) {
                val current = gatewayPool[currentGateway]
                // Keep assignment if gateway is still good and not overloaded
                // Keep assignment if gateway is still good and not overloaded
                if (current != null &&
                    current.announce.available &&
                    current.loadFactor() < rebalanceThreshold) {
                    return@withLock currentGateway
                }
            }

            // Select gateway with best balanced score
            // Select gateway with best balanced score
            val selected = eligible.maxByOrNull { it.balancedScore(ai) }

            if (selected != null) {
                // Update assignment
                // Update assignment
                val oldGateway = clientAssignments.put(clientId, selected.announce.gatewayId)

                // Update client counts
                // Update client counts
                if (oldGateway != null && oldGateway != selected.announce.gatewayId) {
                    gatewayPool[oldGateway]?.currentClients?.let {
                        gatewayPool[oldGateway]?.currentClients = (it - 1).coerceAtLeast(0)
                    }
                }
                selected.currentClients++
                selected.selectionHistory.add(System.currentTimeMillis())

                Timber.d("Load-balanced gateway selection: ${selected.announce.gatewayId}, " +
                        "load: ${selected.loadFactor()}, clients: ${selected.currentClients}")
            }

            selected?.announce?.gatewayId
        }
    }

    /**
     * Record request result for gateway
     */
    suspend fun recordRequest(gatewayId: NodeId, success: Boolean) {
        if (!enabled) return

        mutex.withLock {
            gatewayPool[gatewayId]?.let { entry ->
                entry.totalRequests++
                if (!success) {
                    entry.failedRequests++
                }
            }
        }
    }

    /**
     * Release client assignment
     */
    suspend fun releaseClient(clientId: NodeId) {
        if (!enabled) return

        mutex.withLock {
            val gatewayId = clientAssignments.remove(clientId)
            if (gatewayId != null) {
                gatewayPool[gatewayId]?.let { entry ->
                    entry.currentClients = (entry.currentClients - 1).coerceAtLeast(0)
                }
            }
        }
    }

    /**
     * Get pool statistics
     */
    fun getStats(): GatewayPoolStats {
        return GatewayPoolStats(
            totalGateways = gatewayPool.size,
            activeGateways = gatewayPool.count { it.value.announce.available },
            totalClients = clientAssignments.size,
            averageLoad = if (gatewayPool.isNotEmpty()) {
                gatewayPool.values.map { it.loadFactor() }.average()
            } else 0.0,
            gatewayDetails = gatewayPool.mapValues { (_, entry) ->
                mapOf(
                    "clients" to entry.currentClients,
                    "load" to entry.loadFactor(),
                    "successRate" to entry.successRate(),
                    "score" to entry.balancedScore(ai)
                )
            }
        )
    }

    /**
     * Cleanup stale gateways (not seen in 60s)
     */
    private fun cleanupStale() {
        val now = System.currentTimeMillis()
        val stale = gatewayPool.filter { (_, entry) ->
            now - entry.lastUsed > 60000
        }

        stale.keys.forEach { gatewayId ->
            gatewayPool.remove(gatewayId)
            // Cleanup assignments
            // Cleanup assignments
            clientAssignments.entries.removeIf { it.value == gatewayId }
        }

        if (stale.isNotEmpty()) {
            Timber.d("Cleaned up ${stale.size} stale gateways")
        }
    }

    /**
     * Clear all pool data
     */
    suspend fun clear() = mutex.withLock {
        gatewayPool.clear()
        clientAssignments.clear()
    }
}

/**
 * Gateway pool statistics
 */
data class GatewayPoolStats(
    val totalGateways: Int,
    val activeGateways: Int,
    val totalClients: Int,
    val averageLoad: Double,
    val gatewayDetails: Map<NodeId, Map<String, Any>>
)