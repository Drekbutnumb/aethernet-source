package com.aethernet.network.routing


/**
 * Traffic types for QoS routing decisions
 */
enum class TrafficType {
    VOICE,      // Real-time voice, low latency critical
    VIDEO,      // Streaming video, bandwidth and latency important  
    DATA,       // General data transfer, reliability important
    CONTROL,    // Control messages, reliability critical
    EMERGENCY,  // Emergency traffic, highest priority
    BACKGROUND  // Background sync, lowest priority
}

/**
 * Route requirements for discovery
 */
data class RouteRequirements(
    val minBandwidth: Long = 0,
    val maxLatency: Long = Long.MAX_VALUE,
    val maxHops: Int = Int.MAX_VALUE,
    val maxPacketLoss: Float = 1.0f,
    val trafficType: TrafficType = TrafficType.DATA,
    val requiresEncryption: Boolean = false,
    val preferredProtocols: List<ProtocolType> = emptyList(),
    val avoidNodes: Set<String> = emptySet(),
    val requiredNodes: Set<String> = emptySet(),
    val priority: ProtocolRoutePriority = ProtocolRoutePriority.NORMAL
) {
    companion object {
        const val TIMEOUT_MS = 60000L
        const val BUFFER_SIZE = 1024
        const val MAX_BUFFER_SIZE = 65536

        fun default() = RouteRequirements()

        fun voice() = RouteRequirements(
            maxLatency = 150,
            maxPacketLoss = 0.01f,
            trafficType = TrafficType.VOICE,
            priority = ProtocolRoutePriority.HIGH
        )

        fun video() = RouteRequirements(
            minBandwidth = 1_000_000,
            maxLatency = 300,
            maxPacketLoss = 0.05f,
            trafficType = TrafficType.VIDEO
        )

        fun reliable() = RouteRequirements(
            maxPacketLoss = 0.001f,
            requiresEncryption = true,
            trafficType = TrafficType.DATA
        )

        fun emergency() = RouteRequirements(
            trafficType = TrafficType.EMERGENCY,
            priority = ProtocolRoutePriority.CRITICAL
        )
    }
}

/**
 * Route priority levels
 */
enum class ProtocolRoutePriority(val value: Int) {
    CRITICAL(0),
    HIGH(1),
    NORMAL(2),
    LOW(3),
    BACKGROUND(4)
}

/**
 * Route discovery result
 */
sealed class RouteDiscoveryResult {
    data class Success(
        val route: Route,
        val alternativeRoutes: List<Route> = emptyList(),
        val discoveryTime: Long = 0
    ) : RouteDiscoveryResult()

    data class Failure(
        val reason: String,
        val attemptedProtocols: List<ProtocolType> = emptyList(),
        val partialRoutes: List<Route> = emptyList()
    ) : RouteDiscoveryResult()

    data class Timeout(
        val elapsedTime: Long,
        val partialResults: List<Route> = emptyList()
    ) : RouteDiscoveryResult()
}

/**
 * Routing protocols supported
 */
enum class ProtocolType {
    AODV,       // Ad hoc On-Demand Distance Vector
    BATMAN,     // Better Approach To Mobile Ad-hoc Networking
    OLSR,       // Optimized Link State Routing
    DSR,        // Dynamic Source Routing
    DSDV,       // Destination-Sequenced Distance-Vector
    CUSTOM      // Custom routing protocol
}

/**
 * Route selection strategy
 */
enum class ProtocolSelectionStrategy {
    SHORTEST_PATH,      // Minimum hop count
    LOWEST_LATENCY,     // Minimum latency
    HIGHEST_BANDWIDTH,  // Maximum bandwidth
    MOST_RELIABLE,      // Minimum packet loss
    LEAST_CONGESTED,    // Avoid congested paths
    ENERGY_EFFICIENT,   // Minimize energy consumption
    LOAD_BALANCED,      // Distribute traffic evenly
    MULTI_PATH,         // Use multiple paths simultaneously

    // AI-driven strategies
    ADAPTIVE,           // AI-driven selection based on conditions
    ROUND_ROBIN,        // Rotate between available protocols
    LEAST_LOADED,       // Select protocol with least traffic
    FIXED              // Stick to current protocol without switching
}

/**
 * Route state
 */
enum class ProtocolRouteState {
    DISCOVERING,    // Route is being discovered
    ACTIVE,        // Route is active and usable
    IDLE,          // Route exists but not in use
    STALE,         // Route information is outdated
    FAILED,        // Route has failed
    REPAIRING      // Route is being repaired
}

/**
 * Route change event
 */
sealed class ProtocolRouteChangeEvent {
    data class RouteAdded(val route: Route) : ProtocolRouteChangeEvent()  // Fix this
    data class RouteRemoved(val route: Route) : ProtocolRouteChangeEvent()
    data class RouteUpdated(val oldRoute: Route, val newRoute: Route) : ProtocolRouteChangeEvent()
    data class RouteFailed(val route: Route, val reason: String) : ProtocolRouteChangeEvent()
    data class RouteRepaired(val route: Route) : ProtocolRouteChangeEvent()
    data class MetricChanged(val route: Route, val oldMetric: Int, val newMetric: Int) : ProtocolRouteChangeEvent()
}

/**
 * Route optimization parameters
 */
data class RouteOptimizationParams(
    val enableLocalRepair: Boolean = true,
    val enableMultiPath: Boolean = false,
    val enableLoadBalancing: Boolean = false,
    val enableCongestionAvoidance: Boolean = true,
    val maxRouteAge: Long = 300000, // 5 minutes
    val routeRefreshInterval: Long = 60000, // 1 minute
    val metricsUpdateInterval: Long = 10000, // 10 seconds
    val failureDetectionTimeout: Long = 5000, // 5 seconds
    val repairAttempts: Int = 3
)

/**
 * Route metrics for evaluation
 */
data class RouteMetrics(
    val hopCount: Int,
    val latency: Long,           // milliseconds
    val bandwidth: Long,          // bits per second
    val packetLoss: Float,       // 0.0 to 1.0
    val jitter: Long,            // milliseconds
    val reliability: Float,      // 0.0 to 1.0
    val energyCost: Float,       // relative energy consumption
    val congestionLevel: Float,  // 0.0 to 1.0
    val securityLevel: Int,      // 0 to 100
    val lastUpdated: Long = System.currentTimeMillis()
) {
    fun toScore(weights: MetricWeights): Float {
        return (weights.hopCount * (1f / (1f + hopCount))) +
                (weights.latency * (1f / (1f + latency / 100f))) +
                (weights.bandwidth * (bandwidth / 10_000_000f).coerceIn(0f, 1f)) +
                (weights.packetLoss * (1f - packetLoss)) +
                (weights.reliability * reliability) +
                (weights.energy * (1f - energyCost)) +
                (weights.congestion * (1f - congestionLevel)) +
                (weights.security * (securityLevel / 100f))
    }
}

/**
 * Weights for route metric scoring
 */
data class MetricWeights(
    val hopCount: Float = 0.15f,
    val latency: Float = 0.20f,
    val bandwidth: Float = 0.15f,
    val packetLoss: Float = 0.15f,
    val reliability: Float = 0.15f,
    val energy: Float = 0.05f,
    val congestion: Float = 0.10f,
    val security: Float = 0.05f
) {
    init {
        val sum = hopCount + latency + bandwidth + packetLoss +
                reliability + energy + congestion + security
        require(sum > 0.99f && sum < 1.01f) { "Weights must sum to 1.0" }
    }

    companion object {
        fun voice() = MetricWeights(
            hopCount = 0.10f,
            latency = 0.40f,
            bandwidth = 0.10f,
            packetLoss = 0.20f,
            reliability = 0.15f,
            energy = 0.00f,
            congestion = 0.05f,
            security = 0.00f
        )

        fun video() = MetricWeights(
            hopCount = 0.05f,
            latency = 0.20f,
            bandwidth = 0.35f,
            packetLoss = 0.15f,
            reliability = 0.15f,
            energy = 0.00f,
            congestion = 0.10f,
            security = 0.00f
        )

        fun reliable() = MetricWeights(
            hopCount = 0.10f,
            latency = 0.10f,
            bandwidth = 0.10f,
            packetLoss = 0.25f,
            reliability = 0.30f,
            energy = 0.00f,
            congestion = 0.05f,
            security = 0.10f
        )
    }
}

/**
 * Path selection result
 */
data class PathSelectionResult(
    val primaryPath: Route,
    val backupPaths: List<Route> = emptyList(),
    val score: Float,
    val selectionReason: String
)

/**
 * Routing statistics
 */
data class RoutingStatistics(
    val totalRoutes: Int,
    val activeRoutes: Int,
    val failedRoutes: Int,
    val routeDiscoveries: Long,
    val routeFailures: Long,
    val routeRepairs: Long,
    val averageHopCount: Float,
    val averageLatency: Long,
    val averageDiscoveryTime: Long,
    val cacheHitRate: Float,
    val lastUpdated: Long = System.currentTimeMillis()
)

/**
 * Routing configuration
 */
data class RoutingConfig(
    val maxHops: Int = 10,
    val routeTimeout: Long = 300000L,
    val enableMultiPath: Boolean = false,
    val enableLocalRepair: Boolean = false,
    val maxRouteAge: Long = 180000L,
    val failureDetectionTimeout: Long = 5000L
)