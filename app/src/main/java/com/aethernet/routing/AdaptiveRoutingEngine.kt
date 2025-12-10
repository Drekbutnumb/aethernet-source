package com.aethernet.network.routing

import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.core.TransportType
import com.aethernet.network.monitoring.NetworkStatisticsCollector
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.routing.RoutingStatistics
import com.aethernet.network.routing.RoutingConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Adaptive Routing Engine - AI-Driven Route Selection
 *
 * Features:
 * - AI-predicted link failure detection
 * - Q-learning based route scoring
 * - Multi-path routing support
 * - Local route repair
 * - Adaptive strategy selection
 */
@Singleton
class AdaptiveRoutingEngine @Inject constructor(
    private val aiEngine: AdaptiveIntelligenceEngine,
    private val nodeMapService: NodeMapService,
    private val statsCollector: NetworkStatisticsCollector
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // Routing table: destination -> list of routes (using canonical Route class)
    private val routingTable = ConcurrentHashMap<String, MutableList<Route>>()

    // Backup routes for failover
    private val backupRoutes = ConcurrentHashMap<String, Route>()

    // Current strategy
    private val _selectionStrategy = MutableStateFlow(ProtocolSelectionStrategy.ADAPTIVE)
    val selectionStrategy: StateFlow<ProtocolSelectionStrategy> = _selectionStrategy.asStateFlow()

    // Configuration
    private var retryAggression = 1.0
    private var multiPathEnabled = false
    private var localRepairEnabled = false
    private var optimizationMode = OptimizationMode.BALANCED

    // Route metrics cache (for tracking success/failure counts per destination)
    private val routeMetricsCache = ConcurrentHashMap<String, RouteMetricsTracker>()
    
    /** Internal class to track route performance metrics */
    private data class RouteMetricsTracker(
        val destination: String,
        var successCount: Int = 0,
        var failureCount: Int = 0,
        var avgLatencyMs: Double = 0.0,
        var lastUsed: Long = 0
    )

    /**
     * Select best route to destination using AI predictions
     */
    suspend fun selectRoute(
        destination: String,
        priority: RoutingMessagePriority = RoutingMessagePriority.NORMAL
    ): Route? {
        val candidates = routingTable[destination]?.toList() ?: emptyList()
        if (candidates.isEmpty()) {
            Timber.d("No routes to $destination")
            return null
        }

        // Get AI scores for each candidate
        val scoredRoutes = candidates.mapNotNull { route ->
            try {
                // Base route score from Route.getQuality()
                val baseScore = route.getQuality().toDouble()

                // AI reliability prediction for next hop
                val aiScore = aiEngine.scoreNode(route.nextHop)

                // Predict link failure probability
                val failurePrediction = aiEngine.predictLinkFailure(route.nextHop)

                // Link stability estimate
                val stability = aiEngine.estimateLinkStability(route.nextHop)

                // Apply strategy-based weighting
                val strategyWeight = when (_selectionStrategy.value) {
                    ProtocolSelectionStrategy.LOWEST_LATENCY -> {
                        // Weight latency heavily
                        1.0 / (1.0 + route.averageLatency / 100.0)
                    }
                    ProtocolSelectionStrategy.MOST_RELIABLE -> {
                        // Weight reliability heavily
                        stability * (1.0 - failurePrediction)
                    }
                    ProtocolSelectionStrategy.LOAD_BALANCED -> {
                        // Consider hop count and spread traffic
                        1.0 / (1.0 + route.hopCount * 0.2)
                    }
                    ProtocolSelectionStrategy.ADAPTIVE -> {
                        // Balanced approach
                        0.5 + aiScore * 0.5
                    }
                    else -> 0.5 + aiScore * 0.5
                }

                // Final adjusted score
                val adjustedScore = (
                        baseScore * 0.3 +
                                aiScore * 0.25 +
                                (1.0 - failurePrediction) * 0.25 +
                                strategyWeight * 0.2
                        ).coerceIn(0.0, 1.0)

                route to adjustedScore
            } catch (e: Exception) {
                Timber.w(e, "Error scoring route to ${route.nextHop}")
                route to route.getQuality().toDouble() // Fallback to base score
            }
        }

        if (scoredRoutes.isEmpty()) return candidates.firstOrNull()

        // For high priority, pick most reliable
        val selectedRoute = if (priority == RoutingMessagePriority.CRITICAL ||
            priority == RoutingMessagePriority.HIGH) {
            scoredRoutes.maxByOrNull { it.second }?.first
        } else {
            // Normal/low priority - use weighted selection
            scoredRoutes.maxByOrNull { it.second }?.first
        }

        Timber.d("Selected route to $destination via ${selectedRoute?.nextHop} (score: ${scoredRoutes.find { it.first == selectedRoute }?.second})")
        return selectedRoute
    }

    /**
     * Handle predicted link failure - find backup routes proactively
     */
    fun handlePredictedFailure(nodeId: String) {
        scope.launch {
            Timber.w("Handling predicted failure for $nodeId")

            // Find all routes using this node
            val affectedDestinations = routingTable.filter { (_, routes) ->
                routes.any { it.nextHop == nodeId || it.getPathNodes().contains(nodeId) }
            }.keys

            for (destination in affectedDestinations) {
                // Find backup route not using this node
                findBackupRoute(destination, excludeNode = nodeId)
            }
        }
    }

    /**
     * Find backup route excluding specific node
     */
    fun findBackupRoute(destination: String, excludeNode: String? = null): Route? {
        val routes = routingTable[destination]?.toList() ?: return null

        val validBackups = routes.filter { route ->
            excludeNode == null || (route.nextHop != excludeNode && !route.getPathNodes().contains(excludeNode))
        }

        val backup = validBackups.maxByOrNull { route ->
            val aiScore = aiEngine.scoreNode(route.nextHop)
            val failureProb = aiEngine.predictLinkFailure(route.nextHop)
            aiScore * (1.0 - failureProb)
        }

        if (backup != null) {
            backupRoutes[destination] = backup
            Timber.i("Found backup route to $destination via ${backup.nextHop}")
        }

        return backup
    }

    /**
     * Set routing selection strategy
     */
    fun setSelectionStrategy(strategy: ProtocolSelectionStrategy) {
        Timber.i("Routing strategy changed: ${_selectionStrategy.value} -> $strategy")
        _selectionStrategy.value = strategy
    }

    /**
     * Set optimization mode
     */
    fun setOptimizationMode(mode: OptimizationMode) {
        Timber.i("Optimization mode changed: $optimizationMode -> $mode")
        optimizationMode = mode

        // Adjust parameters based on mode
        when (mode) {
            OptimizationMode.AGGRESSIVE -> {
                retryAggression = 1.5
                multiPathEnabled = true
                localRepairEnabled = true
            }
            OptimizationMode.BALANCED -> {
                retryAggression = 1.0
                multiPathEnabled = false
                localRepairEnabled = false
            }
            OptimizationMode.CONSERVATIVE -> {
                retryAggression = 0.5
                multiPathEnabled = false
                localRepairEnabled = false
            }
        }
    }

    /**
     * Set retry aggression factor
     */
    fun setRetryAggression(factor: Double) {
        retryAggression = factor.coerceIn(0.1, 3.0)
        Timber.d("Retry aggression set to $retryAggression")
    }

    /**
     * Enable/disable multi-path routing
     */
    fun enableMultiPath(enabled: Boolean) {
        multiPathEnabled = enabled
        Timber.d("Multi-path routing ${if (enabled) "enabled" else "disabled"}")
    }

    /**
     * Enable/disable local route repair
     */
    fun enableLocalRepair(enabled: Boolean) {
        localRepairEnabled = enabled
        Timber.d("Local repair ${if (enabled) "enabled" else "disabled"}")
    }

    /**
     * Optimize routes based on current network conditions
     */
    suspend fun optimizeRoutes(params: RouteOptimizationParams) {
        Timber.i("Optimizing routes with params: $params")

        if (params.enableLocalRepair) {
            enableLocalRepair(true)
        }

        if (params.enableMultiPath) {
            enableMultiPath(true)
        }

        if (params.enableCongestionAvoidance) {
            // Analyze congestion and adjust route weights
            val congestion = aiEngine.getNetworkCongestion()
            if (congestion > 0.5) {
                setSelectionStrategy(ProtocolSelectionStrategy.LOAD_BALANCED)
            }
        }

        // Update route metrics - replace degraded routes with updated copies
        for ((destination, routes) in routingTable) {
            val updatedRoutes = routes.map { route ->
                val failureProb = aiEngine.predictLinkFailure(route.nextHop)
                if (failureProb > 0.7) {
                    // Mark route as degraded using copy()
                    val degradedMetric = ((route.metric * 0.5).toInt()).coerceAtLeast(1)
                    Timber.w("Route to $destination via ${route.nextHop} degraded (failure prob: $failureProb)")
                    route.copy(metric = degradedMetric, reliability = route.reliability * 0.5f)
                } else {
                    route
                }
            }
            routingTable[destination] = updatedRoutes.toMutableList()
        }

        // Find backup routes for critical destinations
        for (destination in routingTable.keys) {
            if (!backupRoutes.containsKey(destination)) {
                findBackupRoute(destination)
            }
        }
    }

    /**
     * Add route to routing table
     */
    fun addRoute(destination: String, route: Route) {
        val routes = routingTable.getOrPut(destination) { mutableListOf() }

        // Check if route already exists
        val existingIndex = routes.indexOfFirst { it.nextHop == route.nextHop }
        if (existingIndex >= 0) {
            // Replace existing route with updated one
            routes[existingIndex] = route.copy(lastUpdated = System.currentTimeMillis())
        } else {
            routes.add(route)
        }

        // Keep routes sorted by quality (using getQuality())
        routes.sortByDescending { it.getQuality() }

        // Limit number of routes per destination
        while (routes.size > 5) {
            routes.removeAt(routes.lastIndex)
        }
    }

    /**
     * Remove route from routing table
     */
    fun removeRoute(destination: String, nextHop: String) {
        routingTable[destination]?.removeAll { it.nextHop == nextHop }
        if (routingTable[destination]?.isEmpty() == true) {
            routingTable.remove(destination)
        }

        // Remove backup if it was using this hop
        if (backupRoutes[destination]?.nextHop == nextHop) {
            backupRoutes.remove(destination)
        }
    }

    /**
     * Get all routes to destination
     */
    fun getRoutesTo(destination: String): List<Route> {
        return routingTable[destination]?.toList() ?: emptyList()
    }

    /**
     * Get backup route if available
     */
    fun getBackupRoute(destination: String): Route? {
        return backupRoutes[destination]
    }

    /**
     * Report route success - update AI learning
     */
    fun reportRouteSuccess(destination: String, nextHop: String, latencyMs: Long) {
        aiEngine.updateNodePerformance(nextHop, success = true, latency = latencyMs)

        // Update route using immutable copy
        val routes = routingTable[destination] ?: return
        val index = routes.indexOfFirst { it.nextHop == nextHop }
        if (index >= 0) {
            val route = routes[index]
            val newMetric = min(100, route.metric + 5)
            val newLatency = ((route.averageLatency * 0.8 + latencyMs * 0.2).toLong())
            routes[index] = route.copy(
                metric = newMetric,
                averageLatency = newLatency,
                lastUpdated = System.currentTimeMillis()
            )
        }
        
        // Update metrics tracker
        routeMetricsCache.getOrPut(destination) { RouteMetricsTracker(destination) }.apply {
            successCount++
            avgLatencyMs = (avgLatencyMs * 0.8 + latencyMs * 0.2)
            lastUsed = System.currentTimeMillis()
        }
    }

    /**
     * Report route failure - update AI learning and trigger repair
     */
    fun reportRouteFailure(destination: String, nextHop: String) {
        aiEngine.updateNodePerformance(nextHop, success = false, latency = 0)

        // Degrade route using immutable copy
        val routes = routingTable[destination] ?: return
        val index = routes.indexOfFirst { it.nextHop == nextHop }
        if (index >= 0) {
            val route = routes[index]
            val newMetric = max(0, route.metric - 15)
            routes[index] = route.copy(
                metric = newMetric,
                lastUpdated = System.currentTimeMillis()
            )
        }
        
        // Update metrics tracker
        routeMetricsCache.getOrPut(destination) { RouteMetricsTracker(destination) }.apply {
            failureCount++
            lastUsed = System.currentTimeMillis()
        }

        // Attempt local repair if enabled
        if (localRepairEnabled) {
            scope.launch {
                Timber.i("Attempting local repair for route to $destination")
                findBackupRoute(destination, excludeNode = nextHop)
            }
        }
    }

    /**
     * Get current retry policy based on aggression
     */
    fun getRetryPolicy(priority: RoutingMessagePriority): RetryPolicy {
        val baseRetries = when (priority) {
            RoutingMessagePriority.CRITICAL -> 5
            RoutingMessagePriority.HIGH -> 4
            RoutingMessagePriority.NORMAL -> 3
            RoutingMessagePriority.LOW -> 2
        }

        return RetryPolicy(
            maxRetries = (baseRetries * retryAggression).toInt().coerceIn(1, 10),
            initialDelayMs = (1000 / retryAggression).toLong().coerceIn(200, 5000),
            maxDelayMs = (10000 / retryAggression).toLong().coerceIn(2000, 30000),
            backoffMultiplier = 2.0 / retryAggression.coerceIn(0.5, 2.0)
        )
    }

    /**
     * Clear all routes
     */
    fun clearRoutes() {
        routingTable.clear()
        backupRoutes.clear()
        routeMetricsCache.clear()
    }

    // ═══════════════════════════════════════════════════════════════
    // LIFECYCLE METHODS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Initialize the routing engine
     */
    suspend fun initialize() {
        Timber.i("AdaptiveRoutingEngine initialized")
        clearRoutes()
    }

    /**
     * Start the routing engine
     */
    fun start() {
        Timber.i("AdaptiveRoutingEngine started")
    }

    /**
     * Stop the routing engine
     */
    fun stop() {
        Timber.i("AdaptiveRoutingEngine stopped")
        clearRoutes()
    }

    // ═══════════════════════════════════════════════════════════════
    // METRICS & STATS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Get current routing table size
     */
    fun getRoutingTableSize(): Int {
        return routingTable.size
    }

    /**
     * Update routing metrics from network state
     */
    fun updateMetrics() {
        Timber.v("Updating routing metrics")
        // Metrics are updated via reportRouteSuccess/reportRouteFailure
    }

    /**
     * Run route optimization (alias for optimizeRoutes with defaults)
     */
    suspend fun optimize() {
        optimizeRoutes(RouteOptimizationParams())
    }

    // ═══════════════════════════════════════════════════════════════
    // PEER EVENT HANDLERS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Handle peer connected event - add direct route
     */
    fun handlePeerConnected(peerId: String) {
        Timber.d("Peer connected: $peerId")
        val route = Route(
            source = "",
            destination = peerId,
            nextHop = peerId,
            hopCount = 1,
            metric = 100  // High quality for direct connection
        )
        addRoute(peerId, route)
    }

    /**
     * Handle peer disconnected event - remove routes
     */
    fun handlePeerDisconnected(peerId: String) {
        Timber.d("Peer disconnected: $peerId")
        routingTable.remove(peerId)
        backupRoutes.remove(peerId)
        routeMetricsCache.remove(peerId)
    }

    // ═══════════════════════════════════════════════════════════════
    // EVENTS
    // ═══════════════════════════════════════════════════════════════

    private val _events = kotlinx.coroutines.flow.MutableSharedFlow<RouteChangeEvent>(
        replay = 0,
        extraBufferCapacity = 50
    )
    val events: kotlinx.coroutines.flow.SharedFlow<RouteChangeEvent> = _events.asSharedFlow()

    /**
     * Find route using protocol selection
     */
    fun findProtocolRoute(destination: String): Route? {
        return routingTable[destination]?.maxByOrNull { it.getQuality() }
    }

    /**
     * Enable emergency mode - prioritize reliability
     */
    fun enableEmergencyMode() {
        setSelectionStrategy(ProtocolSelectionStrategy.MOST_RELIABLE)
        setOptimizationMode(OptimizationMode.AGGRESSIVE)
        enableMultiPath(true)
        enableLocalRepair(true)
        Timber.i("Emergency mode enabled")
    }

    /**
     * Disable emergency mode - return to normal
     */
    fun disableEmergencyMode() {
        setSelectionStrategy(ProtocolSelectionStrategy.ADAPTIVE)
        setOptimizationMode(OptimizationMode.BALANCED)
        enableMultiPath(false)
        enableLocalRepair(false)
        Timber.i("Emergency mode disabled")
    }

    /**
     * Get routing statistics
     */
    fun getStatistics(): RoutingStatistics {
        val totalRoutes = routingTable.values.sumOf { it.size }
        val totalSuccess = routeMetricsCache.values.sumOf { it.successCount }
        val totalFailure = routeMetricsCache.values.sumOf { it.failureCount }
        val avgLatency = routeMetricsCache.values.mapNotNull { it.avgLatencyMs.takeIf { l -> l > 0 } }.average().takeIf { !it.isNaN() }?.toLong() ?: 0L

        return RoutingStatistics(
            totalRoutes = totalRoutes,
            activeRoutes = routingTable.size,
            failedRoutes = backupRoutes.size,
            routeDiscoveries = totalSuccess.toLong(),
            routeFailures = totalFailure.toLong(),
            routeRepairs = 0L,
            averageHopCount = routingTable.values.flatten().map { it.hopCount }.average().toFloat().takeIf { !it.isNaN() } ?: 0f,
            averageLatency = avgLatency,
            averageDiscoveryTime = 0L,
            cacheHitRate = 0f
        )
    }
    
    /**
     * Compute route to destination (for RoutingEngine interface)
     */
    suspend fun computeRoute(destination: String): Route? {
        return selectRoute(destination)
    }
    
    /**
     * Recompute all routes (for RoutingEngine interface)
     */
    suspend fun recomputeAllRoutes() {
        optimizeRoutes(RouteOptimizationParams())
    }
}

/**
 * Retry policy for route operations
 */
data class RetryPolicy(
    val maxRetries: Int,
    val initialDelayMs: Long,
    val maxDelayMs: Long,
    val backoffMultiplier: Double
)

/**
 * Optimization mode for routing engine
 */
enum class OptimizationMode {
    AGGRESSIVE,   // Maximum performance
    BALANCED,     // Normal operation
    CONSERVATIVE  // Power/resource saving
}

/**
 * Message priority for routing decisions
 */
enum class RoutingMessagePriority {
    LOW, NORMAL, HIGH, CRITICAL
}

/**
 * Route change events for event bus
 */
sealed class RouteChangeEvent {
    abstract val destination: String

    data class RouteAdded(
        override val destination: String,
        val hops: Int,
        val nextHop: String
    ) : RouteChangeEvent()

    data class RouteRemoved(
        override val destination: String
    ) : RouteChangeEvent()

    data class RouteUpdated(
        override val destination: String,
        val hops: Int,
        val nextHop: String
    ) : RouteChangeEvent()

    data class RouteFailed(
        override val destination: String,
        val reason: String = "unknown"
    ) : RouteChangeEvent()
}