package com.aethernet.gateway

import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.core.*
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.routing.AdaptiveRoutingEngine
import com.aethernet.network.routing.MessageRouter
import com.aethernet.security.SecurityEnforcement
import com.aethernet.security.SecureChannelFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber



/**
 * Uplink announcement - broadcast by gateway nodes
 */
data class UplinkAnnounce(
    val gatewayId: NodeId,
    val uplinkKbps: Int,
    val latencyMs: Int,
    val battery: Int,
    val powerMode: PowerMode,  // Use typealias (=com.aethernet.transport.PowerMode)
    val available: Boolean,
    val maxClients: Int = 10,
    val currentClients: Int = 0,
    val hops: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),

    // Gateway capabilities and metadata
    val capabilities: GatewayCapabilities,
    val meta: GatewayAnnounceMeta? = null
) {
    companion object {
        /**
         * Create UplinkAnnounce with auto-generated capabilities from basic parameters
         */
        fun create(
            gatewayId: NodeId,
            uplinkKbps: Int,
            latencyMs: Int,
            battery: Int,
            powerMode: PowerMode,
            available: Boolean,
            maxClients: Int = 10,
            currentClients: Int = 0,
            hops: Int = 0,
            timestamp: Long = System.currentTimeMillis(),
            uptimeMs: Long = 0L,
            meta: GatewayAnnounceMeta? = null
        ): UplinkAnnounce {
            val capabilities = GatewayCapabilities(
                nodeId = gatewayId,
                maxBandwidthKbps = uplinkKbps,
                currentLoadPercent = if (maxClients > 0) (currentClients * 100 / maxClients) else 0,
                batteryLevel = battery,
                powerMode = powerMode,
                uptimeMs = uptimeMs
            )

            return UplinkAnnounce(
                gatewayId = gatewayId,
                uplinkKbps = uplinkKbps,
                latencyMs = latencyMs,
                battery = battery,
                powerMode = powerMode,
                available = available,
                maxClients = maxClients,
                currentClients = currentClients,
                hops = hops,
                timestamp = timestamp,
                capabilities = capabilities,
                meta = meta
            )
        }
    }

    /**
     * Calculate gateway score for selection
     */
    fun calculateScore(): Double {
        var score = 1.0

        // Bandwidth factor (0-1)
        // Bandwidth factor (0-1)
        val bandwidthFactor = (uplinkKbps / 10000.0).coerceIn(0.0, 1.0)
        score *= (0.4 * bandwidthFactor + 0.6)

        // Latency factor (lower is better)
        // Latency factor (lower is better)
        val latencyFactor = when {
            latencyMs < 50 -> 1.0
            latencyMs < 100 -> 0.8
            latencyMs < 200 -> 0.6
            latencyMs < 500 -> 0.4
            else -> 0.2
        }
        score *= latencyFactor

        // Battery/power factor
        // Battery/power factor
        val powerFactor = when (powerMode) {
            PowerMode.ULTRA_SAVER -> 0.2
            PowerMode.POWER_SAVER -> 0.4
            PowerMode.BALANCED -> 0.6
            PowerMode.HIGH_PERFORMANCE -> 0.9
        }
        score *= powerFactor

        // Capacity factor (based on current load)
        // Capacity factor (based on current load)
        val capacityFactor = if (maxClients > 0) {
            1.0 - (currentClients.toDouble() / maxClients * 0.5)
        } else 1.0
        score *= capacityFactor

        // Hop penalty (prefer closer gateways)
        // Hop penalty (prefer closer gateways)
        val hopPenalty = (1.0 - (hops * 0.1)).coerceIn(0.3, 1.0)
        score *= hopPenalty

        return if (available) score else 0.0
    }
}

/**
 * Gateway selection policy - AI-assisted selection
 */
@Singleton
class GatewaySelectionPolicy @Inject constructor(
    private val ai: AdaptiveIntelligenceEngine,
    private val nodeMap: NodeMapService
) {

    private val mutex = Mutex()
    private val knownGateways = mutableMapOf<NodeId, UplinkAnnounce>()
    private var lastSelection: NodeId? = null
    private var lastSelectionTime: Long = 0
    private val selectionHistory = mutableMapOf<NodeId, GatewaySelectionHistory>()

    // Hysteresis parameters
    // Hysteresis parameters
    private val minSwitchIntervalMs = 10000L  // Don't switch more often than every 10s
    private val switchThreshold = 0.15        // Require 15% better score to switch

    /**
     * Gateway selection history for stability tracking
     */
    data class GatewaySelectionHistory(
        val gatewayId: NodeId,
        var selections: Int = 0,
        var lastSelected: Long = 0,
        var totalUptime: Long = 0,
        var disconnects: Int = 0,
        var avgScore: Double = 0.0,
        val scoreHistory: MutableList<Double> = mutableListOf()
    ) {
        /**
         * Calculate stability score (0.0 - 1.0)
         */
        fun stabilityScore(): Double {
            if (selections == 0) return 0.5  // Neutral for unknown gateways

            val uptimeFactor = if (totalUptime > 60000) 1.0 else (totalUptime / 60000.0)
            val disconnectPenalty = 1.0 / (1.0 + disconnects * 0.2)
            val consistencyFactor = if (scoreHistory.size > 3) {
                val variance = scoreHistory.variance()
                1.0 / (1.0 + variance)
            } else 1.0

            return (uptimeFactor * 0.4 + disconnectPenalty * 0.4 + consistencyFactor * 0.2).coerceIn(0.0, 1.0)
        }
        /**
         * Calculate variance for score consistency
         */
        private fun List<Double>.variance(): Double {
            if (size < 2) return 0.0
            val mean = average()
            return sumOf { (it - mean) * (it - mean) } / size
        }
        /**
         * Update score history
         */
        fun updateScore(score: Double) {
            scoreHistory.add(score)
            if (scoreHistory.size > 10) {
                scoreHistory.removeAt(0)
            }
            avgScore = scoreHistory.average()
        }
    }

    /**
     * Variance calculation for score consistency
     */
    private fun List<Double>.variance(): Double {
        if (size < 2) return 0.0
        val mean = average()
        return sumOf { (it - mean) * (it - mean) } / size
    }

    /**
     * Register gateway announcement
     */
    suspend fun registerGateway(announce: UplinkAnnounce) = mutex.withLock {
        knownGateways[announce.gatewayId] = announce
    }

    /**
     * Select best gateway based on QoS preferences with hysteresis
     */
    suspend fun select(
        candidates: List<UplinkAnnounce> = knownGateways.values.toList(),
        qos: QosPreferences
    ): NodeId? = mutex.withLock {

        if (candidates.isEmpty()) return@withLock null

        // Filter by QoS requirements
        // Filter by QoS requirements
        val eligible = candidates.filter { announce ->
            announce.available &&
                    announce.uplinkKbps >= qos.minBandwidthKbps &&
                    announce.latencyMs <= qos.maxLatencyMs &&
                    announce.hops <= qos.maxHops
        }

        if (eligible.isEmpty()) return@withLock null

        // Prefer low power gateways if requested
        // Prefer low power gateways if requested
        val prioritized = if (qos.preferLowPowerGateway) {
            eligible.sortedBy { it.powerMode != PowerMode.HIGH_PERFORMANCE }
        } else {
            eligible
        }

        // Score each gateway with stability and load factors
        // Score each gateway with stability and load factors
        val scored = prioritized.map { announce ->
            val baseScore = announce.calculateScore()

            // Get AI-adjusted score
            // Get AI-adjusted score
            val nodeProfile = nodeMap.getProfile(announce.gatewayId)
            val aiScore = if (nodeProfile != null) {
                ai.scoreGateway(announce, nodeProfile, qos)
            } else {
                baseScore
            }

            // Get stability history
            // Get stability history
            val history = selectionHistory.getOrPut(announce.gatewayId) {
                GatewaySelectionHistory(announce.gatewayId)
            }
            history.updateScore(aiScore)

            // Apply stability bonus (up to 20% boost)
            // Apply stability bonus (up to 20% boost)
            val stabilityBonus = history.stabilityScore() * 0.2

            // Apply client load penalty
            // Apply client load penalty
            val loadPenalty = if (announce.maxClients > 0) {
                (announce.currentClients.toDouble() / announce.maxClients) * 0.3
            } else 0.0

            // Final score with all factors
            // Final score with all factors
            var finalScore = aiScore * (1.0 + stabilityBonus - loadPenalty)

            // Hysteresis: boost current gateway to prevent flip-flopping
            // Hysteresis: boost current gateway to prevent flip-flopping
            if (announce.gatewayId == lastSelection) {
                val timeSinceSwitch = System.currentTimeMillis() - lastSelectionTime
                if (timeSinceSwitch < minSwitchIntervalMs) {
                    finalScore *= (1.0 + switchThreshold)
                }
            }

            announce to finalScore
        }

        // Select best gateway
        // Select best gateway
        val selected = scored.maxByOrNull { it.second }?.first

        // Apply hysteresis: only switch if new gateway is significantly better
        // Apply hysteresis: only switch if new gateway is significantly better
        val shouldSwitch = if (lastSelection != null && selected != null && selected.gatewayId != lastSelection) {
            val currentScore = scored.find { it.first.gatewayId == lastSelection }?.second ?: 0.0
            val newScore = scored.find { it.first.gatewayId == selected.gatewayId }?.second ?: 0.0

            newScore > currentScore * (1.0 + switchThreshold)
        } else {
            true
        }

        return@withLock if (shouldSwitch && selected != null) {
            // Update selection tracking
            // Update selection tracking
            if (selected.gatewayId != lastSelection) {
                lastSelection = selected.gatewayId
                lastSelectionTime = System.currentTimeMillis()

                // Update history
                // Update history
                selectionHistory[selected.gatewayId]?.let {
                    it.selections++
                    it.lastSelected = System.currentTimeMillis()
                }
            }
            selected.gatewayId
        } else {
            lastSelection
        }
    }

    /**
     * Get all known gateways
     */
    fun getKnownGateways(): List<UplinkAnnounce> {
        return knownGateways.values.toList()
    }

    /**
     * Remove stale gateways (not updated in 30 seconds)
     */
    suspend fun cleanupStale(olderThanMs: Long = 30_000) = mutex.withLock {
        val now = System.currentTimeMillis()
        val stale = knownGateways.filter { (_, announce) ->
            now - announce.timestamp > olderThanMs
        }
        stale.keys.forEach { knownGateways.remove(it) }
    }

    /**
     * Clear all gateways
     */
    suspend fun clear() = mutex.withLock {
        knownGateways.clear()
        lastSelection = null
        lastSelectionTime = 0
        selectionHistory.clear()
    }

    /**
     * Record gateway disconnect for stability tracking
     */
    suspend fun recordDisconnect(gatewayId: NodeId) = mutex.withLock {
        selectionHistory[gatewayId]?.let {
            it.disconnects++
        }
    }

    /**
     * Update gateway uptime tracking
     */
    suspend fun updateUptime(gatewayId: NodeId, uptimeMs: Long) = mutex.withLock {
        selectionHistory[gatewayId]?.let {
            it.totalUptime += uptimeMs
        }
    }

    /**
     * Get gateway statistics for monitoring
     */
    fun getGatewayStats(): Map<NodeId, GatewaySelectionHistory> {
        return selectionHistory.toMap()
    }
}

/**
 * AI extension for gateway scoring
 */
fun AdaptiveIntelligenceEngine.scoreGateway(
    announce: UplinkAnnounce,
    profile: com.aethernet.network.nodemap.NodeProfile,
    qos: QosPreferences
): Double {
    val baseScore = announce.calculateScore()

    // Factor in node reliability using battery level
    val reliabilityFactor = (profile.batteryLevel / 100.0).coerceIn(0.0, 1.0)

    // Factor in stability (lower movement = more stable)
    val performanceFactor = 1.0 / (1.0 + profile.movementSpeed)

    // Combine factors
    return baseScore * (0.6 + 0.2 * reliabilityFactor + 0.2 * performanceFactor)
}

/**
 * Tunnel over mesh manager - handles internet requests through gateway
 */
@Singleton
class TunnelOverMeshManager @Inject constructor(
    private val connectionManager: ConnectionManager,
    private val routingEngine: AdaptiveRoutingEngine,
    private val securityEnforcement: SecurityEnforcement,
    private val gatewayPolicy: GatewaySelectionPolicy,
    private val nodeMap: NodeMapService,
    private val gatewayPoolManager: GatewayPoolManager
) {

    private val mutex = Mutex()
    private var currentGateway: NodeId? = null

    /**
     * Send request to internet through gateway
     */
    suspend fun sendToInternet(
        payload: ByteArray,
        meta: InternetRequestMeta
    ): InternetResponse {

        // Select gateway
        val gateway = selectGateway(meta.qos)
            ?: return InternetResponse(
                success = false,
                error = "No available gateway",
                data = null
            )

        // Prepare request packet
        val request = InternetRequestPacket(
            requestId = generateRequestId(),
            url = meta.url,
            method = meta.method,
            headers = meta.headers,
            payload = payload,
            timestamp = System.currentTimeMillis()
        )

        // Encrypt request
        val encrypted = securityEnforcement.encryptMessage(
            data = serializeRequest(request),
            destination = gateway
        ) ?: return InternetResponse(
            success = false,
            error = "Encryption failed",
            data = null
        )

        // Route through mesh to gateway
        val route = routingEngine.findProtocolRoute(gateway)
            ?: return InternetResponse(
                success = false,
                error = "No route to gateway",
                data = null
            )

        // Send and wait for response
        return try {
            val success = connectionManager.sendData(
                peerId = gateway,
                data = encrypted.ciphertext
            )

            if (!success) {
                return InternetResponse(
                    success = false,
                    error = "Failed to send request",
                    data = null
                )
            }

            // Record successful request in pool manager
            gatewayPoolManager.recordRequest(gateway, success = true)

            // For demo purposes, return success
            // In production, would wait for actual response
            InternetResponse(
                success = true,
                statusCode = 200,
                data = "OK".toByteArray(),
                headers = emptyMap()
            )

        } catch (e: Exception) {
            // Record failed request in pool manager
            gatewayPoolManager.recordRequest(gateway, success = false)

            InternetResponse(
                success = false,
                error = e.message ?: "Request failed",
                data = null
            )
        }
    }

    /**
     * Select gateway using policy
     */
    private suspend fun selectGateway(qos: QosPreferences): NodeId? {
        // Try load-balanced selection first (if enabled)
        val localNodeId = "local_node"  // Simplified

        val poolSelected = gatewayPoolManager.selectBestGateway(localNodeId, qos)
        if (poolSelected != null) {
            currentGateway = poolSelected
            return poolSelected
        }

        // Fallback to original gateway policy selection
        val gateways = gatewayPolicy.getKnownGateways()
        return gatewayPolicy.select(gateways, qos).also {
            currentGateway = it
        }
    }

    /**
     * Close all tunnels
     */
    suspend fun closeAllTunnels() = mutex.withLock {
        // Cleanup handled by connection manager
    }

    /**
     * Get current gateway
     */
    fun getCurrentGateway(): NodeId? = currentGateway

    /**
     * Generate unique request ID
     */
    private fun generateRequestId(): String {
        return java.util.UUID.randomUUID().toString()
    }

    /**
     * Serialize internet request
     */
    private fun serializeRequest(request: InternetRequestPacket): ByteArray {
        return "${request.requestId}|${request.url}|${request.method}|${request.payload.size}".toByteArray() + request.payload
    }
}

/**
 * Internet request packet
 */
data class InternetRequestPacket(
    val requestId: String,
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val payload: ByteArray,
    val timestamp: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InternetRequestPacket) return false
        return requestId == other.requestId &&
                url == other.url &&
                method == other.method &&
                headers == other.headers &&
                payload.contentEquals(other.payload) &&
                timestamp == other.timestamp
    }

    override fun hashCode(): Int {
        var result = requestId.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + method.hashCode()
        result = 31 * result + headers.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + timestamp.hashCode()
        return result
    }
}

/**
 * Internet response
 */
data class InternetResponse(
    val success: Boolean,
    val statusCode: Int = 0,
    val data: ByteArray? = null,
    val headers: Map<String, String> = emptyMap(),
    val error: String? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InternetResponse) return false
        return success == other.success &&
                statusCode == other.statusCode &&
                data?.contentEquals(other.data ?: byteArrayOf()) ?: (other.data == null) &&
                headers == other.headers &&
                error == other.error
    }

    override fun hashCode(): Int {
        var result = success.hashCode()
        result = 31 * result + statusCode
        result = 31 * result + (data?.contentHashCode() ?: 0)
        result = 31 * result + headers.hashCode()
        result = 31 * result + (error?.hashCode() ?: 0)
        return result
    }
}