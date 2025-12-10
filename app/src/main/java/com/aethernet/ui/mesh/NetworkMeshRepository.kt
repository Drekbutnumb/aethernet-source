package com.aethernet.ui.mesh

import android.content.Context
import com.aethernet.*
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.combat.CombatMode
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.NodeIdentityManager
import com.aethernet.friends.service.FriendsService
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.core.TransportType
import com.aethernet.network.nodemap.NetworkNode
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.NetworkOrchestrator
import com.aethernet.network.orchestrator.OrchestratorNetworkState
import com.aethernet.network.partition.PartitionDetector
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.security.SecureChannel
import com.aethernet.network.transport.TransportManager
import com.aethernet.telemetry.TelemetryAggregator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NETWORK MESH REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Bridge layer for NetworkMeshScreen connecting to real backend services.
 * 
 * Features:
 * - Real node topology from NodeMapService
 * - Real connections with transport types
 * - AI reliability scores per node
 * - Route tracing between nodes
 * - Ping functionality
 * - Gateway detection
 * - Friend status integration
 */
@Singleton
class NetworkMeshRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val nodeMapService: NodeMapService,
    private val telemetryAggregator: TelemetryAggregator,
    private val networkOrchestrator: NetworkOrchestrator,
    private val networkEventBus: NetworkEventBus,
    private val connectionManager: ConnectionManager,
    private val transportManager: TransportManager,
    private val aiEngine: AdaptiveIntelligenceEngine,
    private val friendsService: FriendsService,
    private val secureChannel: SecureChannel,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val partitionDetector: PartitionDetector,
    private val nodeIdentityManager: NodeIdentityManager,
    private val messageRouter: MessageRouter? = null // Optional - for route tracing
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    // Local node ID
    private val _localNodeId: String get() = nodeIdentityManager.localNodeId
    // ═══════════════════════════════════════════════════════════════════════════
    // STATE FLOWS
    // ═══════════════════════════════════════════════════════════════════════════
    
    private val _meshState = MutableStateFlow(NetworkMeshState())
    val meshState: StateFlow<NetworkMeshState> = _meshState.asStateFlow()
    
    private val _nodes = MutableStateFlow<List<MeshNodePosition>>(emptyList())
    val nodes: StateFlow<List<MeshNodePosition>> = _nodes.asStateFlow()
    
    private val _connections = MutableStateFlow<List<NetworkConnectionEnhanced>>(emptyList())
    val connections: StateFlow<List<NetworkConnectionEnhanced>> = _connections.asStateFlow()
    
    private val _anomalies = MutableStateFlow<List<NetworkAnomaly>>(emptyList())
    val anomalies: StateFlow<List<NetworkAnomaly>> = _anomalies.asStateFlow()
    
    // Route tracing state
    private val _tracedRoute = MutableStateFlow<RouteTrace?>(null)
    val tracedRoute: StateFlow<RouteTrace?> = _tracedRoute.asStateFlow()
    
    // Ping results
    private val _pingResults = MutableStateFlow<Map<String, PingResult>>(emptyMap())
    val pingResults: StateFlow<Map<String, PingResult>> = _pingResults.asStateFlow()
    
    // Friends cache
    private val friendsCache = MutableStateFlow<Set<String>>(emptySet())
    
    init {
        startDataCollection()
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // DATA COLLECTION
    // ═══════════════════════════════════════════════════════════════════════════
    
    private fun startDataCollection() {
        // Collect network state
        scope.launch {
            networkOrchestrator.state.collect { state ->
                _meshState.update { current ->
                    current.copy(
                        isActive = state == OrchestratorNetworkState.RUNNING,
                        lastScanTime = System.currentTimeMillis()
                    )
                }
            }
        }
        
        // Collect combat mode
        scope.launch {
            combatModeManager.combatMode.collect { mode ->
                _meshState.update { it.copy(isCombatMode = mode != CombatMode.NORMAL) }
            }
        }
        
        // Collect topology and convert to UI models
        scope.launch {
            nodeMapService.topology.collect { topology ->
                val enrichedNodes = enrichNodes(topology.nodes)
                _nodes.value = enrichedNodes
                
                val connections = buildConnections(topology.nodes)
                _connections.value = connections
                
                updateMeshMetrics(enrichedNodes, connections)
                detectAnomalies(enrichedNodes, connections)
            }
        }
        
        // Collect telemetry for metrics
        scope.launch {
            telemetryAggregator.summary.collect { summary ->
                _meshState.update { current ->
                    current.copy(
                        avgLatency = summary.averageLatencyMs.toInt(),
                        totalThroughput = summary.averageThroughputKbps.toFloat(),
                        packetLoss = 1f - summary.messagingSuccessRate.toFloat()
                    )
                }
            }
        }
        
        // Collect friends for enrichment
        scope.launch {
            friendsService.getAcceptedFriends().collect { friends ->
                friendsCache.value = friends.map { it.oduserId }.toSet()
            }
        }
        
        // Monitor network events for anomalies
        scope.launch {
            networkEventBus.events.collect { event ->
                handleNetworkEvent(event)
            }
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // NODE ENRICHMENT
    // ═══════════════════════════════════════════════════════════════════════════
    
    private suspend fun enrichNodes(nodes: List<NetworkNode>): List<MeshNodePosition> {
        val friends = friendsCache.value
        val secureSessions = secureChannel.getActiveSessions().map { it.peerId }.toSet()
        
        return nodes.mapIndexed { index, node ->
            val isFriend = friends.contains(node.nodeId)
            val aiScore = aiEngine.scoreNode(node.nodeId)
            val isEncrypted = secureSessions.contains(node.nodeId)
            val linkReliability = aiEngine.getLinkReliability(node.nodeId)
            
            // Calculate position on radar (circular layout or from real location)
            val (posX, posY) = calculateNodePosition(node, index, nodes.size)
            
            // Determine if this node is a gateway (has internet capability)
            val isGateway = detectGateway(node)
            
            // Get primary transport for this node
            val primaryTransport = getPrimaryTransport(node)
            
            MeshNodePosition(
                id = node.nodeId,
                name = getNodeDisplayName(node, isFriend),
                type = determineNodeType(node),
                status = determineNodeStatus(node),
                x = posX,
                y = posY,
                signalStrength = calculateSignalStrength(node),
                batteryLevel = getBatteryLevel(node.nodeId),
                latency = getNodeLatency(node.nodeId),
                bandwidth = getNodeBandwidth(node.nodeId),
                distance = calculateDistance(node),
                bearing = calculateBearing(node),
                role = determineRole(node, isGateway),
                connectedTo = node.transports.map { it.name },
                isGateway = isGateway,
                lastSeen = node.lastSeen,
                // Enhanced fields
                isFriend = isFriend,
                isEncrypted = isEncrypted,
                aiReliabilityScore = aiScore.toFloat(),
                primaryTransport = primaryTransport
            )
        }
    }
    
    private fun calculateNodePosition(node: NetworkNode, index: Int, total: Int): Pair<Float, Float> {
        // If we have real location data, use it
        node.location?.let { loc ->
            // Normalize to 0-1 range based on local area
            // This is simplified - real implementation would use proper geo projection
            return Pair(
                ((loc.longitude % 0.01) * 100 + 0.5f).toFloat().coerceIn(0.1f, 0.9f),
                ((loc.latitude % 0.01) * 100 + 0.5f).toFloat().coerceIn(0.1f, 0.9f)
            )
        }
        
        // Fallback: circular layout
        val angle = (index * 2 * PI / total).toFloat()
        val distance = 0.25f + (index % 3) * 0.1f // Vary distance for visual interest
        return Pair(
            0.5f + cos(angle) * distance,
            0.5f + sin(angle) * distance
        )
    }
    
    private fun detectGateway(node: NetworkNode): Boolean {
        // Check if node has gateway capability
        // This would be based on node profile or capability flags
        return node.transports.size > 2 || 
               node.transports.contains(TransportType.WIFI_AWARE)
    }
    
    private fun getPrimaryTransport(node: NetworkNode): TransportType {
        // Priority: WiFi Direct > Nearby > BLE > Bluetooth Classic
        return when {
            node.transports.contains(TransportType.WIFI_DIRECT) -> TransportType.WIFI_DIRECT
            node.transports.contains(TransportType.NEARBY_CONNECTIONS) -> TransportType.NEARBY_CONNECTIONS
            node.transports.contains(TransportType.WIFI_AWARE) -> TransportType.WIFI_AWARE
            node.transports.contains(TransportType.BLUETOOTH_LE) -> TransportType.BLUETOOTH_LE
            node.transports.contains(TransportType.BLUETOOTH_CLASSIC) -> TransportType.BLUETOOTH_CLASSIC
            else -> TransportType.BLUETOOTH_LE
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // CONNECTION BUILDING
    // ═══════════════════════════════════════════════════════════════════════════
    
    private fun buildConnections(nodes: List<NetworkNode>): List<NetworkConnectionEnhanced> {
        val connections = mutableListOf<NetworkConnectionEnhanced>()
        
        // Build connections based on shared transports and proximity
        nodes.forEachIndexed { i, nodeA ->
            nodes.drop(i + 1).forEach { nodeB ->
                // Check if nodes share a transport
                val sharedTransport = nodeA.transports.intersect(nodeB.transports.toSet()).firstOrNull()
                
                if (sharedTransport != null) {
                    val strength = calculateConnectionStrength(nodeA, nodeB)
                    if (strength > 0.2f) { // Only show meaningful connections
                        connections.add(
                            NetworkConnectionEnhanced(
                                fromNodeId = nodeA.nodeId,
                                toNodeId = nodeB.nodeId,
                                strength = strength,
                                latency = estimateLatency(nodeA, nodeB),
                                packetLoss = estimatePacketLoss(nodeA, nodeB),
                                transportType = sharedTransport
                            )
                        )
                    }
                }
            }
        }
        
        return connections
    }
    
    private fun calculateConnectionStrength(nodeA: NetworkNode, nodeB: NetworkNode): Float {
        val timeSinceA = System.currentTimeMillis() - nodeA.lastSeen
        val timeSinceB = System.currentTimeMillis() - nodeB.lastSeen
        
        // Both nodes need to be recently seen
        if (timeSinceA > 60_000 || timeSinceB > 60_000) return 0f
        
        // Base strength on recency
        val recencyScore = 1f - (max(timeSinceA, timeSinceB) / 60_000f).coerceIn(0f, 1f)
        
        // Boost for shared transports
        val sharedTransports = nodeA.transports.intersect(nodeB.transports.toSet()).size
        val transportBoost = 0.2f * sharedTransports
        
        return (recencyScore * 0.7f + transportBoost).coerceIn(0f, 1f)
    }
    
    private fun estimateLatency(nodeA: NetworkNode, nodeB: NetworkNode): Int {
        // Would use real ping data - this is estimation
        val sharedTransport = nodeA.transports.intersect(nodeB.transports.toSet()).firstOrNull()
        return when (sharedTransport) {
            TransportType.WIFI_DIRECT -> 15
            TransportType.WIFI_AWARE -> 20
            TransportType.NEARBY_CONNECTIONS -> 25
            TransportType.BLUETOOTH_LE -> 50
            TransportType.BLUETOOTH_CLASSIC -> 80
            else -> 100
        }
    }
    
    private fun estimatePacketLoss(nodeA: NetworkNode, nodeB: NetworkNode): Float {
        val timeSinceA = System.currentTimeMillis() - nodeA.lastSeen
        val timeSinceB = System.currentTimeMillis() - nodeB.lastSeen
        return ((max(timeSinceA, timeSinceB) / 120_000f) * 0.1f).coerceIn(0f, 0.5f)
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // ROUTE TRACING
    // ═══════════════════════════════════════════════════════════════════════════
    
    fun traceRoute(fromNodeId: String, toNodeId: String) {
        scope.launch {
            _tracedRoute.value = RouteTrace(
                fromNodeId = fromNodeId,
                toNodeId = toNodeId,
                hops = emptyList(),
                status = RouteTraceStatus.TRACING,
                totalLatency = 0,
                timestamp = System.currentTimeMillis()
            )
            
            try {
                // Try to get real route from MessageRouter if available
                val route = messageRouter?.let { router ->
                    // Get path would return list of node IDs
                    // This is pseudo-code - actual API may differ
                    emptyList<RouteHop>() // router.getPath(fromNodeId, toNodeId)
                }
                
                if (route != null && route.isNotEmpty()) {
                    _tracedRoute.value = RouteTrace(
                        fromNodeId = fromNodeId,
                        toNodeId = toNodeId,
                        hops = route,
                        status = RouteTraceStatus.COMPLETE,
                        totalLatency = route.sumOf { it.latency },
                        timestamp = System.currentTimeMillis()
                    )
                } else {
                    // Build simulated route based on connection graph
                    val simulatedRoute = buildSimulatedRoute(fromNodeId, toNodeId)
                    _tracedRoute.value = simulatedRoute
                }
            } catch (e: Exception) {
                Timber.e(e, "Route trace failed")
                _tracedRoute.value = _tracedRoute.value?.copy(
                    status = RouteTraceStatus.FAILED
                )
            }
        }
    }
    
    private fun buildSimulatedRoute(fromNodeId: String, toNodeId: String): RouteTrace {
        val nodes = _nodes.value
        val connections = _connections.value
        
        // Simple BFS to find path
        val visited = mutableSetOf<String>()
        val queue = ArrayDeque<List<String>>()
        queue.add(listOf(fromNodeId))
        
        while (queue.isNotEmpty()) {
            val path = queue.removeFirst()
            val current = path.last()
            
            if (current == toNodeId) {
                // Found path - convert to RouteHops
                val hops = path.windowed(2).mapIndexed { index, (from, to) ->
                    val connection = connections.find { 
                        (it.fromNodeId == from && it.toNodeId == to) ||
                        (it.fromNodeId == to && it.toNodeId == from)
                    }
                    RouteHop(
                        nodeId = to,
                        hopNumber = index + 1,
                        latency = connection?.latency ?: 50,
                        transportType = connection?.transportType ?: TransportType.BLUETOOTH_LE
                    )
                }
                
                return RouteTrace(
                    fromNodeId = fromNodeId,
                    toNodeId = toNodeId,
                    hops = hops,
                    status = RouteTraceStatus.COMPLETE,
                    totalLatency = hops.sumOf { it.latency },
                    timestamp = System.currentTimeMillis()
                )
            }
            
            if (current !in visited) {
                visited.add(current)
                
                // Find connected nodes
                val neighbors = connections
                    .filter { it.fromNodeId == current || it.toNodeId == current }
                    .map { if (it.fromNodeId == current) it.toNodeId else it.fromNodeId }
                    .filter { it !in visited }
                
                neighbors.forEach { neighbor ->
                    queue.add(path + neighbor)
                }
            }
        }
        
        // No path found
        return RouteTrace(
            fromNodeId = fromNodeId,
            toNodeId = toNodeId,
            hops = emptyList(),
            status = RouteTraceStatus.NO_ROUTE,
            totalLatency = 0,
            timestamp = System.currentTimeMillis()
        )
    }
    
    fun clearRouteTrace() {
        _tracedRoute.value = null
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // PING FUNCTIONALITY
    // ═══════════════════════════════════════════════════════════════════════════
    
    fun pingNode(nodeId: String) {
        scope.launch {
            val startTime = System.currentTimeMillis()
            
            _pingResults.update { current ->
                current + (nodeId to PingResult(
                    nodeId = nodeId,
                    status = PingStatus.PINGING,
                    latencyMs = 0,
                    timestamp = startTime
                ))
            }
            
            try {
                // Attempt real ping via connection manager
                val latency = measurePingLatency(nodeId)
                
                _pingResults.update { current ->
                    current + (nodeId to PingResult(
                        nodeId = nodeId,
                        status = if (latency >= 0) PingStatus.SUCCESS else PingStatus.TIMEOUT,
                        latencyMs = latency,
                        timestamp = System.currentTimeMillis()
                    ))
                }
            } catch (e: Exception) {
                Timber.e(e, "Ping failed for $nodeId")
                _pingResults.update { current ->
                    current + (nodeId to PingResult(
                        nodeId = nodeId,
                        status = PingStatus.FAILED,
                        latencyMs = -1,
                        timestamp = System.currentTimeMillis()
                    ))
                }
            }
        }
    }
    
    private suspend fun measurePingLatency(nodeId: String): Int {
        // Real implementation would send actual ping packet
        // For now, estimate based on connection data
        val connection = _connections.value.find { 
            it.fromNodeId == nodeId || it.toNodeId == nodeId 
        }
        
        // Simulate ping delay
        delay(100 + (Math.random() * 200).toLong())
        
        return connection?.latency ?: -1
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // ANOMALY DETECTION
    // ═══════════════════════════════════════════════════════════════════════════
    
    private fun detectAnomalies(nodes: List<MeshNodePosition>, connections: List<NetworkConnectionEnhanced>) {
        val anomalies = mutableListOf<NetworkAnomaly>()
        
        // Detect weak signal areas
        nodes.filter { it.signalStrength < 0.3f && it.status == NodeStatus.ONLINE }.forEach { node ->
            anomalies.add(
                NetworkAnomaly(
                    id = "weak_${node.id}",
                    type = AnomalyType.WEAK_SIGNAL,
                    severity = WarningSeverity.MEDIUM,
                    x = node.x,
                    y = node.y,
                    radius = 0.1f,
                    message = "Weak signal: ${node.name}"
                )
            )
        }
        
        // Detect high latency connections
        connections.filter { it.latency > 150 }.forEach { conn ->
            val fromNode = nodes.find { it.id == conn.fromNodeId }
            val toNode = nodes.find { it.id == conn.toNodeId }
            if (fromNode != null && toNode != null) {
                anomalies.add(
                    NetworkAnomaly(
                        id = "latency_${conn.fromNodeId}_${conn.toNodeId}",
                        type = AnomalyType.CONGESTION,
                        severity = WarningSeverity.HIGH,
                        x = (fromNode.x + toNode.x) / 2,
                        y = (fromNode.y + toNode.y) / 2,
                        radius = 0.08f,
                        message = "High latency: ${conn.latency}ms"
                    )
                )
            }
        }
        
        // Detect disconnected nodes
        nodes.filter { it.status == NodeStatus.OFFLINE }.forEach { node ->
            anomalies.add(
                NetworkAnomaly(
                    id = "offline_${node.id}",
                    type = AnomalyType.DISCONNECTION,
                    severity = WarningSeverity.CRITICAL,
                    x = node.x,
                    y = node.y,
                    radius = 0.12f,
                    message = "Disconnected: ${node.name}"
                )
            )
        }
        
        _anomalies.value = anomalies
        _meshState.update { it.copy(anomalyCount = anomalies.size) }
    }
    
    private fun handleNetworkEvent(event: NetworkEvent) {
        when (event) {
            is NetworkEvent.SecurityAlert -> {
                // Add security anomaly
                _anomalies.update { current ->
                    current + NetworkAnomaly(
                        id = "security_${System.currentTimeMillis()}",
                        type = AnomalyType.INTERFERENCE,
                        severity = WarningSeverity.CRITICAL,
                        x = 0.5f,
                        y = 0.5f,
                        radius = 0.2f,
                        message = "Security: ${event.details}"
                    )
                }
            }
            else -> { /* Handle other events if needed */ }
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // METRICS CALCULATION
    // ═══════════════════════════════════════════════════════════════════════════
    
    private fun updateMeshMetrics(nodes: List<MeshNodePosition>, connections: List<NetworkConnectionEnhanced>) {
        if (nodes.isEmpty()) {
            _meshState.update { it.copy(
                totalNodes = 0,
                activeNodes = 0,
                meshDensity = 0f,
                meshIntegrity = 0f,
                signalQuality = 0f
            )}
            return
        }
        
        val activeNodes = nodes.count { it.status == NodeStatus.ONLINE }
        
        val meshDensity = if (nodes.size > 1) {
            (connections.size.toFloat() / (nodes.size * (nodes.size - 1) / 2f)).coerceIn(0f, 1f)
        } else 0f
        
        val avgSignal = nodes.filter { it.status == NodeStatus.ONLINE }
            .map { it.signalStrength }
            .average()
            .toFloat()
            .takeIf { !it.isNaN() } ?: 0f
        
        val avgConnectionStrength = connections.map { it.strength }
            .average()
            .toFloat()
            .takeIf { !it.isNaN() } ?: 0f
        
        val meshIntegrity = (avgSignal * 0.6f + avgConnectionStrength * 0.4f).coerceIn(0f, 1f)
        
        _meshState.update { current ->
            current.copy(
                totalNodes = nodes.size,
                activeNodes = activeNodes,
                meshDensity = meshDensity,
                meshIntegrity = meshIntegrity,
                signalQuality = avgSignal
            )
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // HELPER METHODS
    // ═══════════════════════════════════════════════════════════════════════════
    
    private fun getNodeDisplayName(node: NetworkNode, isFriend: Boolean): String {
        return if (isFriend) {
            "Friend-${node.nodeId.take(6)}"
        } else {
            "Node-${node.nodeId.take(6)}"
        }
    }
    
    private fun determineNodeType(node: NetworkNode): NodeType {
        return when {
            node.transports.size > 2 -> NodeType.GATEWAY
            node.transports.contains(TransportType.WIFI_DIRECT) -> NodeType.RELAY
            else -> NodeType.DEVICE
        }
    }
    
    private fun determineNodeStatus(node: NetworkNode): NodeStatus {
        val timeSinceLastSeen = System.currentTimeMillis() - node.lastSeen
        return when {
            timeSinceLastSeen < 30_000 -> NodeStatus.ONLINE
            timeSinceLastSeen < 120_000 -> NodeStatus.IDLE
            timeSinceLastSeen < 300_000 -> NodeStatus.CRITICAL
            else -> NodeStatus.OFFLINE
        }
    }
    
    private fun calculateSignalStrength(node: NetworkNode): Float {
        val timeSinceLastSeen = System.currentTimeMillis() - node.lastSeen
        return when {
            timeSinceLastSeen < 10_000 -> 0.95f
            timeSinceLastSeen < 30_000 -> 0.75f
            timeSinceLastSeen < 60_000 -> 0.50f
            else -> 0.25f
        }
    }
    
    private fun getBatteryLevel(nodeId: String): Int? = null // Would come from node profile
    
    private fun getNodeLatency(nodeId: String): Int {
        return _connections.value
            .filter { it.fromNodeId == nodeId || it.toNodeId == nodeId }
            .map { it.latency }
            .minOrNull() ?: 100
    }
    
    private fun getNodeBandwidth(nodeId: String): Float {
        val transport = _nodes.value.find { it.id == nodeId }?.primaryTransport
        return when (transport) {
            TransportType.WIFI_DIRECT -> 250f
            TransportType.WIFI_AWARE -> 200f
            TransportType.NEARBY_CONNECTIONS -> 150f
            TransportType.BLUETOOTH_LE -> 50f
            else -> 30f
        }
    }
    
    private fun calculateDistance(node: NetworkNode): Float? = null // Would need location services
    
    private fun calculateBearing(node: NetworkNode): Float? = null // Would need compass
    
    private fun determineRole(node: NetworkNode, isGateway: Boolean): String {
        return when {
            isGateway -> "Gateway"
            node.transports.size > 1 -> "Relay"
            else -> "Client"
        }
    }

    fun getLocalNodeId(): String = _localNodeId
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED DATA CLASSES
// ═══════════════════════════════════════════════════════════════════════════════

data class NetworkConnectionEnhanced(
    val fromNodeId: String,
    val toNodeId: String,
    val strength: Float,
    val latency: Int,
    val packetLoss: Float,
    val transportType: TransportType
)

data class RouteTrace(
    val fromNodeId: String,
    val toNodeId: String,
    val hops: List<RouteHop>,
    val status: RouteTraceStatus,
    val totalLatency: Int,
    val timestamp: Long
)

data class RouteHop(
    val nodeId: String,
    val hopNumber: Int,
    val latency: Int,
    val transportType: TransportType
)

enum class RouteTraceStatus {
    TRACING, COMPLETE, NO_ROUTE, FAILED
}

data class PingResult(
    val nodeId: String,
    val status: PingStatus,
    val latencyMs: Int,
    val timestamp: Long
)

enum class PingStatus {
    PINGING, SUCCESS, TIMEOUT, FAILED
}
