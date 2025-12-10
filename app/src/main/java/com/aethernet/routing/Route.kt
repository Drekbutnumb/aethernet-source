package com.aethernet.network.routing

import java.io.Serializable



/**
 * Route - Represents a network route between nodes
 *
 * This model contains all information needed to route data
 * through the mesh network, including path information,
 * quality metrics, and protocol-specific data.
 */
enum class RoutingProtocol {
    CUSTOM,
    BATMAN,
    AODV,
    OLSR
}
data class Route(
    // Basic route information
    // Basic route information
    val source: String,
    val destination: String,
    val nextHop: String,
    val hopCount: Int,
    val performanceHistory: List<Float> = emptyList(),
    // Routing metrics
    // Routing metrics
    val metric: Int = 0,
    val protocol: RoutingProtocol = RoutingProtocol.CUSTOM,

    // Timing information
    // Timing information
    val lastUpdated: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 300000, // 5 minutes default

    // Path information
    // Path information
    val fullPath: String = "", // Comma-separated node IDs
    val reversePath: String? = null, // For bidirectional routes

    // Quality metrics
    // Quality metrics
    val averageLatency: Long = 0, // milliseconds
    val minLatency: Long = 0,
    val jitter: Long = 0, // milliseconds
    val packetLoss: Float = 0f, // 0.0 to 1.0
    val bandwidth: Long? = null, // bits per second
    val reliability: Float = 1f, // 0.0 to 1.0

    // State information
    // State information
    val isActive: Boolean = true,
    val isStale: Boolean = false,
    val isPreferred: Boolean = false,
    val isBackup: Boolean = false,

    // Security information
    // Security information
    val securityLevel: Int = 0, // 0-100
    val requiresEncryption: Boolean = false,
    val trustedPath: Boolean = false,

    // Protocol-specific data
    // Protocol-specific data
    val sequenceNumber: Long? = null, // For protocols like AODV
    val originatorSequence: Int? = null,
    val destinationSequence: Int? = null,
    val tq: Int? = null, // Transmission Quality for BATMAN
    val etx: Float? = null, // Expected Transmission Count

    // Energy information
    // Energy information
    val energyCost: Float = 0f, // Relative energy consumption
    val batteryLevels: Map<String, Float>? = null, // Battery levels of nodes in path

    // Additional metadata
    // Additional metadata
    val tags: Set<String> = emptySet(),
    val metadata: Map<String, Any> = emptyMap(),

    // Optional route classification
    val type: RouteType = RouteType.DIRECT,
    val state: RoutingRouteState = RoutingRouteState.ACTIVE
) : Serializable {

    /**
     * Get the path as a list of node IDs
     */
    fun getPathNodes(): List<String> {
        return if (fullPath.isNotEmpty()) {
            fullPath.split(",").map { it.trim() }
        } else {
            emptyList()
        }
    }

    /**
     * Check if route contains a specific node
     */
    fun containsNode(nodeId: String): Boolean {
        return getPathNodes().contains(nodeId)
    }

    /**
     * Check if route is expired
     */
    fun isExpired(): Boolean {
        return System.currentTimeMillis() > expiresAt
    }

    /**
     * Check if route is valid
     */
    fun isValid(): Boolean {
        return isActive && !isExpired() && !isStale
    }

    /**
     * Get route age in milliseconds
     */
    fun getAge(): Long {
        return System.currentTimeMillis() - createdAt
    }

    /**
     * Get time since last update
     */
    fun getTimeSinceUpdate(): Long {
        return System.currentTimeMillis() - lastUpdated
    }

    /**
     * Calculate overall route quality (0.0 to 1.0)
     */
    fun getQuality(): Float {
        var quality = 1.0f

        // Factor in packet loss
        // Factor in packet loss
        quality *= (1 - packetLoss)

        // Factor in reliability
        // Factor in reliability
        quality *= reliability

        // Factor in hop count (prefer shorter paths)
        // Factor in hop count (prefer shorter paths)
        quality *= (1.0f / (1 + hopCount * 0.1f))

        // Factor in latency (prefer lower latency)
        // Factor in latency (prefer lower latency)
        if (averageLatency > 0) {
            quality *= (50.0f / (50.0f + averageLatency)) // 50ms as baseline
            quality *= (50.0f / (50.0f + averageLatency)) // 50ms as baseline
        }

        // Factor in staleness
        // Factor in staleness
        if (isStale) {
            quality *= 0.5f
        }

        return quality.coerceIn(0f, 1f)
    }

    /**
     * Compare routes by quality
     */
    fun isBetterThan(other: Route): Boolean {
        // First check validity
        // First check validity
        if (!isValid() && other.isValid()) return false
        if (isValid() && !other.isValid()) return true

        // Compare by metric if same protocol
        // Compare by metric if same protocol
        if (protocol == other.protocol) {
            return metric < other.metric
        }

        // Otherwise compare by quality
        // Otherwise compare by quality
        return getQuality() > other.getQuality()
    }

    /**
     * Create a copy with updated metrics
     */
    fun withUpdatedMetrics(
        latency: Long? = null,
        packetLoss: Float? = null,
        bandwidth: Long? = null
    ): Route {
        return copy(
            averageLatency = latency ?: averageLatency,
            packetLoss = packetLoss ?: this.packetLoss,
            bandwidth = bandwidth ?: this.bandwidth,
            lastUpdated = System.currentTimeMillis()
        )
    }

    /**
     * Create a copy marked as stale
     */
    fun markAsStale(): Route {
        return copy(isStale = true)
    }

    /**
     * Create a copy marked as backup
     */
    fun markAsBackup(): Route {
        return copy(isBackup = true, isPreferred = false)
    }

    /**
     * Create a copy marked as preferred
     */
    fun markAsPreferred(): Route {
        return copy(isPreferred = true, isBackup = false)
    }

    /**
     * Merge with another route (for multipath scenarios)
     */
    fun mergeWith(other: Route): Route {
        require(destination == other.destination) { "Cannot merge routes to different destinations" }

        return copy(
            // Use better metrics
            // Use better metrics
            averageLatency = minOf(averageLatency, other.averageLatency),
            packetLoss = minOf(packetLoss, other.packetLoss),
            bandwidth = maxOf(bandwidth ?: 0, other.bandwidth ?: 0),
            reliability = maxOf(reliability, other.reliability),

            // Update timing
            // Update timing
            lastUpdated = maxOf(lastUpdated, other.lastUpdated),

            // Combine tags and metadata
            // Combine tags and metadata
            tags = tags + other.tags,
            metadata = metadata + other.metadata
        )
    }

    override fun toString(): String {
        return "Route(" +
                "src=$source, " +
                "dst=$destination, " +
                "next=$nextHop, " +
                "hops=$hopCount, " +
                "metric=$metric, " +
                "proto=$protocol, " +
                "quality=${getQuality()}, " +
                "active=$isActive)"
    }

    companion object {
        /**
         * Create a simple route for testing
         */
        fun simple(
            source: String,
            destination: String,
            nextHop: String,
            hopCount: Int = 1
        ): Route {
            return Route(
                source = source,
                destination = destination,
                nextHop = nextHop,
                hopCount = hopCount
            )
        }

        /**
         * Create an invalid/null route
         */
        fun invalid(destination: String): Route {
            return Route(
                source = "",
                destination = destination,
                nextHop = "",
                hopCount = Int.MAX_VALUE,
                isActive = false
            )
        }
    }
}

/**
 * Route type classification
 */
enum class RouteType {
    DIRECT,      // Direct connection to destination
    INDIRECT,    // Multi-hop route
    DEFAULT,     // Default route for unknown destinations
    GATEWAY,     // Route to internet gateway
    MULTICAST,   // Multicast route
    BROADCAST    // Broadcast route
}

/**
 * Route state for tracking
 */
enum class RoutingRouteState {
    DISCOVERING, // Route is being discovered
    ACTIVE,      // Route is active and usable
    IDLE,        // Route exists but not currently used
    STALE,       // Route information is outdated
    FAILED,      // Route has failed
    REPAIRING,   // Route is being repaired
    EXPIRED      // Route has expired
}

/**
 * Route update event
 */
data class RouteUpdate(
    val route: Route,
    val updateType: RouteUpdateType,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Route update types
 */
enum class RouteUpdateType {
    ADDED,
    REMOVED,
    UPDATED,
    METRIC_CHANGED,
    STATE_CHANGED,
    QUALITY_CHANGED
}

/**
 * Route comparison result
 */
data class RouteComparison(
    val route1: Route,
    val route2: Route,
    val betterRoute: Route,
    val reason: String
)

/**
 * Route group for multipath routing
 */
data class RouteGroup(
    val destination: String,
    val routes: List<Route>,
    val selectionStrategy: RoutingSelectionStrategy = RoutingSelectionStrategy.BEST_QUALITY
) {
    /**
     * Get the best route based on selection strategy
     */
    fun getBestRoute(): Route? {
        if (routes.isEmpty()) return null

        return when (selectionStrategy) {
            RoutingSelectionStrategy.BEST_QUALITY ->
                routes.maxByOrNull { it.getQuality() }

            RoutingSelectionStrategy.LOWEST_LATENCY ->
                routes.minByOrNull { it.averageLatency }

            RoutingSelectionStrategy.HIGHEST_BANDWIDTH ->
                routes.maxByOrNull { it.bandwidth ?: 0 }

            RoutingSelectionStrategy.MOST_RELIABLE ->
                routes.maxByOrNull { it.reliability }

            RoutingSelectionStrategy.ROUND_ROBIN ->
                routes.random()

            RoutingSelectionStrategy.WEIGHTED_RANDOM ->
                selectWeightedRandom()
        }
    }

    /**
     * Select route using weighted random based on quality
     */
    private fun selectWeightedRandom(): Route {
        val weights = routes.map { it.getQuality() }
        val totalWeight = weights.sum()

        if (totalWeight == 0f) {
            return routes.random()
        }

        var random = kotlin.random.Random.nextFloat() * totalWeight

        routes.zip(weights).forEach { (route, weight) ->
            random -= weight
            if (random <= 0) {
                return route
            }
        }

        return routes.last()
    }

    /**
     * Get valid routes only
     */
    fun getValidRoutes(): List<Route> {
        return routes.filter { it.isValid() }
    }

    /**
     * Check if group has any valid routes
     */
    fun hasValidRoutes(): Boolean {
        return routes.any { it.isValid() }
    }
}

/**
 * Route selection strategies
 */
enum class RoutingSelectionStrategy {
    BEST_QUALITY,
    LOWEST_LATENCY,
    HIGHEST_BANDWIDTH,
    MOST_RELIABLE,
    ROUND_ROBIN,
    WEIGHTED_RANDOM
}
