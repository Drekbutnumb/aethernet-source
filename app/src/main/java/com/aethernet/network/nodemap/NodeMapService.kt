package com.aethernet.network.nodemap

import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.gateway.NodeId
import com.aethernet.gateway.UplinkAnnounce
import com.aethernet.core.TransportType
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.presence.PresenceInfo
import com.aethernet.presence.PresenceRepository
import com.aethernet.telemetry.TelemetryExtensions
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * NodeMapService - Complete peer discovery and topology management
 *
 * Features:
 * - AI-powered node reputation and scoring (Enhancement 2.1)
 * - Opportunistic cache layer with LRU eviction (Enhancement 4.3)
 * - Active peer discovery and health monitoring
 * - Gateway node management
 * - Location-based queries
 * - Profile management with persistence
 */
@Singleton
class NodeMapService @Inject constructor(
    private val presenceRepository: PresenceRepository,
    private val telemetryExtensions: dagger.Lazy<TelemetryExtensions>,
    private val ai: AdaptiveIntelligenceEngine,
    private val networkEventBus: NetworkEventBus
) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutex = Mutex()

    // Topology state
    private val _topology = MutableStateFlow(NetworkTopology())
    val topology: StateFlow<NetworkTopology> = _topology.asStateFlow()

    // Node connections with LRU eviction
    private val nodeConnections = LinkedHashMap<String, NodeConnection>(16, 0.75f, true)
    private val maxCachedNodes = 100

    // Cache layers (Enhancement 4.3)
    private val lastHopCache = LinkedHashMap<String, String>(50, 0.75f, true)
    private val lastRouteCache = LinkedHashMap<String, List<String>>(50, 0.75f, true)
    private val nodeStatsCache = LinkedHashMap<String, CachedNodeStats>(100, 0.75f, true)

    // Profile storage
    private val nodeProfiles = ConcurrentHashMap<String, NodeProfile>()

    // Gateway tracking
    private val gatewayMap = ConcurrentHashMap<NodeId, UplinkAnnounce>()

    // Background jobs
    private var discoveryJob: Job? = null
    private var scanningJob: Job? = null
    private var networkEventsJob: Job? = null

    // ═══════════════════════════════════════════════════════════════
    // LIFECYCLE MANAGEMENT
    // ═══════════════════════════════════════════════════════════════

    /**
     * Start topology scanning with optional active discovery
     */
    fun startScanning(intervalMs: Long = 10000L, enableActiveDiscovery: Boolean = true) {
        scanningJob = scope.launch {
            while (isActive) {
                updateTopology()
                delay(intervalMs)
            }
        }

        if (enableActiveDiscovery) {
            startActiveDiscovery()
        }

        // Start observing NetworkEventBus for real-time peer events
        observeNetworkEvents()

        Timber.i("NodeMapService started - scanning every ${intervalMs}ms, active discovery: $enableActiveDiscovery")
    }

    /**
     * Stop all background operations
     */
    fun shutdown() {
        discoveryJob?.cancel()
        scanningJob?.cancel()
        networkEventsJob?.cancel()
        scope.cancel()
        Timber.i("NodeMapService shutdown complete")
    }

    /**
     * Observe NetworkEventBus for real-time peer connection/disconnection events
     * This supplements the periodic topology updates with immediate event-driven updates
     */
    private fun observeNetworkEvents() {
        networkEventsJob = scope.launch {
            networkEventBus.events.collect { event ->
                when (event) {
                    is NetworkEvent.ConnectionEstablished -> {
                        onPeerConnected(event.peerId, event.transport)
                        Timber.d("NodeMap: Peer connected via event bus: ${event.peerId} on ${event.transport}")
                    }
                    is NetworkEvent.ConnectionLost -> {
                        onPeerDisconnected(event.peerId)
                        Timber.d("NodeMap: Peer disconnected via event bus: ${event.peerId}")
                    }
                    is NetworkEvent.PeerDiscoveredSimple -> {
                        val transport = try {
                            TransportType.valueOf(event.transportType)
                        } catch (e: Exception) {
                            TransportType.BLUETOOTH_CLASSIC
                        }
                        onPeerConnected(event.peerId, transport)
                        Timber.d("NodeMap: Peer discovered via event bus: ${event.peerId} on $transport")
                    }
                    is NetworkEvent.PeerLost -> {
                        onPeerDisconnected(event.peerId)
                        Timber.d("NodeMap: Peer lost via event bus: ${event.peerId}")
                    }
                    else -> { /* ignore other events */ }
                }
            }
        }
        Timber.i("NodeMapService: Started observing NetworkEventBus")
    }

    // ═══════════════════════════════════════════════════════════════
    // TOPOLOGY MANAGEMENT
    // ═══════════════════════════════════════════════════════════════

    /**
     * Update topology from presence repository
     */
    private suspend fun updateTopology() {
        try {
            val allPresence = presenceRepository.getAllPresence()

            val nodes = allPresence.map { presence ->
                NetworkNode(
                    nodeId = presence.userId,
                    deviceId = presence.deviceId,
                    location = presence.latitude?.let { lat ->
                        presence.longitude?.let { lon ->
                            Location(lat, lon, presence.accuracy ?: 0f)
                        }
                    },
                    transports = presence.transports,
                    lastSeen = presence.lastSeen,
                    status = presence.status
                )
            }

            _topology.value = NetworkTopology(
                nodes = nodes,
                lastUpdate = System.currentTimeMillis()
            )

            telemetryExtensions.get().logTopologyUpdate(nodes.size)
            Timber.d("Topology updated: ${nodes.size} nodes")

        } catch (e: Exception) {
            Timber.e(e, "Failed to update topology")
        }
    }

    /**
     * Get all currently connected nodes
     */
    fun getConnectedNodes(): List<NetworkNode> {
        return _topology.value.nodes.filter { node ->
            nodeConnections[node.nodeId]?.isActive == true
        }
    }

    /**
     * Get all known nodes (connected and discovered)
     * Used by settings diagnostics to show node count
     */
    fun getKnownNodes(): List<NetworkNode> {
        return _topology.value.nodes.toList()
    }

    /**
     * Find nodes within radius of location
     */
    fun getNearbyNodes(centerLat: Double, centerLon: Double, radiusMeters: Double): List<NetworkNode> {
        return _topology.value.nodes.filter { node ->
            node.location?.let { loc ->
                val distance = calculateDistance(centerLat, centerLon, loc.latitude, loc.longitude)
                distance <= radiusMeters
            } ?: false
        }
    }

    /**
     * Get node by ID
     */
    fun getNode(nodeId: String): NetworkNode? {
        return _topology.value.nodes.firstOrNull { it.nodeId == nodeId }
    }

    // ═══════════════════════════════════════════════════════════════
    // PEER CONNECTION TRACKING
    // ═══════════════════════════════════════════════════════════════

    /**
     * Called when peer connects
     */
    fun onPeerConnected(peerId: String, transportType: TransportType) {
        nodeConnections[peerId] = NodeConnection(
            peerId = peerId,
            transportType = transportType,
            connectedAt = System.currentTimeMillis(),
            isActive = true
        )

        Timber.d("Peer connected: $peerId via $transportType")
        scope.launch { updateTopology() }
    }

    /**
     * Called when peer disconnects
     */
    fun onPeerDisconnected(peerId: String) {
        nodeConnections[peerId]?.let { connection ->
            connection.isActive = false
            connection.disconnectedAt = System.currentTimeMillis()
        }

        Timber.d("Peer disconnected: $peerId")
        scope.launch { updateTopology() }
    }

    /**
     * Check if peer is currently connected
     */
    fun isPeerConnected(peerId: String): Boolean {
        return nodeConnections[peerId]?.isActive == true
    }

    /**
     * Ingest transport metrics for a peer (Phase 2B)
     * Updates node statistics with real transport performance data
     */
    fun ingestTransportMetrics(
        nodeId: String,
        metrics: com.aethernet.network.core.TransportMetrics,
        operationSuccess: Boolean
    ) {
        scope.launch {
            mutex.withLock {
                // Get or create cached node stats
                val stats = nodeStatsCache.getOrPut(nodeId) {
                    CachedNodeStats(
                        nodeId = nodeId,
                        score = 0.5, // Neutral starting score
                        lastUpdate = System.currentTimeMillis(),
                        avgLatency = 0L
                    )
                }

                // Update with new metrics
                stats.lastUpdate = System.currentTimeMillis()

                // Update avgLatency with exponential moving average
                if (metrics.latencyMs != null) {
                    stats.avgLatency = if (stats.avgLatency == 0L) {
                        metrics.latencyMs
                    } else {
                        ((stats.avgLatency * 0.8) + (metrics.latencyMs * 0.2)).toLong()
                    }
                }

                // Calculate score based on metrics and success
                val linkQuality = metrics.getLinkQualityScore()
                val successFactor = if (operationSuccess) 1.0 else 0.5

                // Rolling average: 80% old score, 20% new measurement
                stats.score = (stats.score * 0.8) + (linkQuality * successFactor * 0.2)

                // Ensure score stays in valid range
                stats.score = stats.score.coerceIn(0.0, 1.0)

                // Evict old entries if cache is too large
                while (nodeStatsCache.size > maxCachedNodes) {
                    val oldest = nodeStatsCache.entries.first()
                    nodeStatsCache.remove(oldest.key)
                }

                Timber.v("Updated node $nodeId: score=${stats.score}, latency=${metrics.latencyMs}ms, avgLatency=${stats.avgLatency}ms, quality=${metrics.getQualityDescription()}")
            }
        }
    }

    /**
     * Get node metrics if available
     */
    fun getNodeMetrics(nodeId: String): CachedNodeStats? {
        return nodeStatsCache[nodeId]
    }

    // ═══════════════════════════════════════════════════════════════
    // ACTIVE DISCOVERY
    // ═══════════════════════════════════════════════════════════════

    /**
     * Start active peer discovery via periodic health checks
     */
    private fun startActiveDiscovery() {
        discoveryJob = scope.launch {
            while (isActive) {
                performPeerDiscovery()
                delay(30000L) // Every 30 seconds
            }
        }
    }

    /**
     * Perform peer health checks and cleanup
     */
    private suspend fun performPeerDiscovery() {
        try {
            val activeNodes = nodeConnections.filter { it.value.isActive }
            val now = System.currentTimeMillis()

            activeNodes.forEach { (nodeId, connection) ->
                val timeSinceConnection = now - connection.connectedAt
                if (timeSinceConnection > 60000L) { // 60s threshold
                    Timber.d("Node $nodeId may be stale (${timeSinceConnection}ms)")
                }
            }

            cleanupInactiveNodes()
            Timber.d("Peer discovery complete: ${activeNodes.size} active nodes")

        } catch (e: Exception) {
            Timber.e(e, "Peer discovery failed")
        }
    }

    /**
     * LRU eviction of inactive nodes
     */
    private fun cleanupInactiveNodes() {
        if (nodeConnections.size > maxCachedNodes) {
            val toRemove = nodeConnections.entries
                .filter { !it.value.isActive }
                .take(nodeConnections.size - maxCachedNodes)

            toRemove.forEach { (nodeId, _) ->
                nodeConnections.remove(nodeId)
                Timber.d("Evicted inactive node: $nodeId")
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // AI-POWERED NODE SCORING (Enhancement 2.1)
    // ═══════════════════════════════════════════════════════════════

    /**
     * Update node performance metrics
     */
    fun updateNodePerformance(nodeId: String, success: Boolean, latency: Long, wasRetry: Boolean = false) {
        ai.updateNodePerformance(nodeId, success, latency, wasRetry)

        val stats = nodeStatsCache.getOrPut(nodeId) {
            CachedNodeStats(nodeId, 0.5, System.currentTimeMillis())
        }

        stats.score = ai.scoreNode(nodeId)
        stats.lastUpdate = System.currentTimeMillis()

        Timber.d("Updated node $nodeId: score=${stats.score}, success=$success, latency=${latency}ms")
    }

    /**
     * Get AI-computed node score with caching
     */
    fun getNodeScore(nodeId: String): Double {
        nodeStatsCache[nodeId]?.let { cached ->
            if (System.currentTimeMillis() - cached.lastUpdate < 30000L) { // 30s TTL
                return cached.score
            }
        }

        val score = ai.scoreNode(nodeId)
        nodeStatsCache[nodeId] = CachedNodeStats(nodeId, score, System.currentTimeMillis())
        return score
    }

    /**
     * Check if node is flagged as suspicious by AI
     */
    fun isNodeSuspicious(nodeId: String): Boolean {
        return ai.isNodeSuspicious(nodeId)
    }

    /**
     * Get best nodes sorted by AI score
     */
    fun getBestNodes(limit: Int = 10): List<String> {
        return getConnectedNodes()
            .map { it.nodeId }
            .filter { !ai.isNodeSuspicious(it) }
            .sortedByDescending { ai.scoreNode(it) }
            .take(limit)
    }
    
    /**
     * Boost node trust score for verified friends
     * Called by FriendsService when friendship is confirmed
     */
    fun boostFriendTrust(nodeId: String, trustScore: Float = 1.0f) {
        val stats = nodeStatsCache.getOrPut(nodeId) {
            CachedNodeStats(nodeId, 0.5, System.currentTimeMillis())
        }
        
        // Friends get a trust boost - minimum 0.7 base score
        val boostedScore = maxOf(stats.score, 0.7 + (trustScore * 0.3))
        stats.score = boostedScore.coerceIn(0.0, 1.0)
        stats.lastUpdate = System.currentTimeMillis()
        
        Timber.i("Friend trust boost: $nodeId score=${stats.score}")
    }
    
    /**
     * Check if node is a verified friend (higher trust)
     */
    fun isFriendNode(nodeId: String): Boolean {
        val score = nodeStatsCache[nodeId]?.score ?: return false
        return score >= 0.7
    }

    /**
     * Update node location for mobility tracking
     */
    fun updateNodeLocation(nodeId: String, latitude: Double, longitude: Double) {
        ai.updateNodeLocation(nodeId, latitude, longitude)
    }

    // ═══════════════════════════════════════════════════════════════
    // OPPORTUNISTIC CACHE LAYER (Enhancement 4.3)
    // ═══════════════════════════════════════════════════════════════

    /**
     * Cache last hop for destination
     */
    fun cacheLastHop(destination: String, hop: String) {
        lastHopCache[destination] = hop
        evictOldCacheEntries()
    }

    /**
     * Get cached last hop
     */
    fun getCachedLastHop(destination: String): String? {
        return lastHopCache[destination]
    }

    /**
     * Cache successful route
     */
    fun cacheLastRoute(destination: String, route: List<String>) {
        lastRouteCache[destination] = route
        evictOldCacheEntries()
    }

    /**
     * Get cached route
     */
    fun getCachedRoute(destination: String): List<String>? {
        return lastRouteCache[destination]
    }

    /**
     * LRU eviction for caches
     */
    private fun evictOldCacheEntries() {
        if (lastHopCache.size > 50) {
            lastHopCache.keys.take(10).forEach { lastHopCache.remove(it) }
        }
        if (lastRouteCache.size > 50) {
            lastRouteCache.keys.take(10).forEach { lastRouteCache.remove(it) }
        }
        if (nodeStatsCache.size > 100) {
            nodeStatsCache.keys.take(20).forEach { nodeStatsCache.remove(it) }
        }
    }

    /**
     * Get cache statistics
     */
    fun getCacheStats(): CacheStats {
        return CacheStats(
            lastHopSize = lastHopCache.size,
            lastRouteSize = lastRouteCache.size,
            nodeStatsSize = nodeStatsCache.size
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // PROFILE MANAGEMENT
    // ═══════════════════════════════════════════════════════════════

    /**
     * Get or create node profile
     */
    suspend fun getOrCreateProfile(nodeId: NodeId): NodeProfile = mutex.withLock {
        getProfile(nodeId) ?: NodeProfile(
            nodeId = nodeId,
            lastSeen = System.currentTimeMillis(),
            firstSeen = System.currentTimeMillis(),
            capabilities = 0,
            location = null,
            batteryLevel = 100,
            hasInternet = false,
            movementSpeed = 0.0
        ).also { saveProfile(it) }
    }

    /**
     * Get existing profile
     */
    suspend fun getProfile(nodeId: NodeId): NodeProfile? = mutex.withLock {
        nodeProfiles[nodeId]
    }

    /**
     * Save profile
     */
    suspend fun saveProfile(profile: NodeProfile) = mutex.withLock {
        nodeProfiles[profile.nodeId] = profile
        Timber.d("Saved profile for ${profile.nodeId}")
    }

    /**
     * Update node location with profile persistence
     */
    suspend fun updateNodeLocation(nodeId: NodeId, lat: Double, lon: Double, accuracy: Float) = mutex.withLock {
        val profile = getOrCreateProfile(nodeId)
        saveProfile(profile.copy(
            location = Location(lat, lon, accuracy),
            lastSeen = System.currentTimeMillis()
        ))
    }

    /**
     * Update internet connectivity status
     */
    suspend fun updateInternetStatus(nodeId: NodeId, hasInternet: Boolean) = mutex.withLock {
        val profile = getOrCreateProfile(nodeId)
        saveProfile(profile.copy(
            hasInternet = hasInternet,
            lastSeen = System.currentTimeMillis()
        ))
    }

    /**
     * Update battery level
     */
    suspend fun updateBatteryLevel(nodeId: NodeId, level: Int) = mutex.withLock {
        val profile = getOrCreateProfile(nodeId)
        saveProfile(profile.copy(
            batteryLevel = level,
            lastSeen = System.currentTimeMillis()
        ))
    }

    /**
     * Update movement speed
     */
    suspend fun updateMovementSpeed(nodeId: NodeId, speed: Double) = mutex.withLock {
        val profile = getOrCreateProfile(nodeId)
        saveProfile(profile.copy(
            movementSpeed = speed,
            lastSeen = System.currentTimeMillis()
        ))
    }

    // ═══════════════════════════════════════════════════════════════
    // GATEWAY MANAGEMENT
    // ═══════════════════════════════════════════════════════════════

    /**
     * Mark node as gateway
     */
    fun markAsGateway(nodeId: NodeId, announce: UplinkAnnounce) {
        gatewayMap[nodeId] = announce
        Timber.d("Node ${nodeId} marked as gateway")
    }

    /**
     * Find available gateways sorted by score
     */
    fun findAvailableGateways(): List<UplinkAnnounce> {
        return gatewayMap.values
            .filter { it.available }
            .sortedByDescending { it.calculateScore() }
    }

    /**
     * Update gateway performance score
     */
    fun updateGatewayScore(nodeId: NodeId, score: Double) {
        gatewayMap[nodeId]?.let {
            gatewayMap[nodeId] = it.copy(timestamp = System.currentTimeMillis())
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // UTILITY METHODS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Calculate distance between two coordinates (Haversine formula)
     */
    private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadius = 6371000.0 // meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return earthRadius * c
    }
}

// ═══════════════════════════════════════════════════════════════
// DATA CLASSES
// ═══════════════════════════════════════════════════════════════

data class NodeProfile(
    val nodeId: NodeId,
    val lastSeen: Long,
    val firstSeen: Long,
    val capabilities: Int,
    val location: Location?,
    val batteryLevel: Int,
    val hasInternet: Boolean,
    val movementSpeed: Double
)

data class NetworkTopology(
    val nodes: List<NetworkNode> = emptyList(),
    val lastUpdate: Long = System.currentTimeMillis()
)

data class NetworkNode(
    val nodeId: String,
    val deviceId: String,
    val location: Location?,
    val transports: List<TransportType>,
    val lastSeen: Long,
    val status: String
)

data class Location(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float
)

data class NodeConnection(
    val peerId: String,
    val transportType: TransportType,
    val connectedAt: Long,
    var isActive: Boolean,
    var disconnectedAt: Long? = null
)

data class CachedNodeStats(
    val nodeId: String,
    var score: Double,
    var lastUpdate: Long,
    var avgLatency: Long = 0L
)

data class CacheStats(
    val lastHopSize: Int,
    val lastRouteSize: Int,
    val nodeStatsSize: Int
)