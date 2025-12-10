package com.aethernet.gateway


/**
 * PowerMode type alias for consistent usage
 */
typealias PowerMode = com.aethernet.transport.PowerMode

/**
 * Node ID type alias for consistent usage across gateway components
 */
typealias NodeId = String

/**
 * Companion object for NodeId
 */
object NodeIdCompanion {
    fun generate(): NodeId = java.util.UUID.randomUUID().toString()
}

/**
 * QoS preferences for gateway selection
 */
data class QosPreferences(
    val minBandwidthKbps: Int = 1000,           // Minimum 1 Mbps
    val maxLatencyMs: Int = 500,                // Max 500ms latency
    val maxHops: Int = 5,                       // Max 5 hops away
    val preferLowPowerGateway: Boolean = false, // Prefer energy-efficient gateways
    val requireEncryption: Boolean = true,      // Require encrypted tunnel
    val priority: GatewayPriority = GatewayPriority.BALANCED
) {
    companion object {
        const val TIMEOUT_MS = 60000L
        const val BUFFER_SIZE = 1024
        const val MAX_BUFFER_SIZE = 65536

        fun lowLatency() = QosPreferences(
            minBandwidthKbps = 5000,
            maxLatencyMs = 100,
            maxHops = 3,
            priority = GatewayPriority.PERFORMANCE
        )

        fun highBandwidth() = QosPreferences(
            minBandwidthKbps = 10000,
            maxLatencyMs = 200,
            maxHops = 4,
            priority = GatewayPriority.PERFORMANCE
        )

        fun energyEfficient() = QosPreferences(
            minBandwidthKbps = 500,
            maxLatencyMs = 1000,
            maxHops = 10,
            preferLowPowerGateway = true,
            priority = GatewayPriority.ENERGY_SAVING
        )

        fun balanced() = QosPreferences()
    }
}

/**
 * Gateway priority levels
 */
enum class GatewayPriority {
    PERFORMANCE,     // Prioritize speed and bandwidth
    ENERGY_SAVING,   // Prioritize battery efficiency
    BALANCED,        // Balance between performance and energy
    RELIABILITY      // Prioritize stable, reliable gateways
}

/**
 * Internet request metadata
 */
data class InternetRequestMeta(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val timeout: Long = 30000,
    val qos: QosPreferences = QosPreferences.balanced()
)

/**
 * Gateway capability information
 */
data class GatewayCapabilities(
    val nodeId: NodeId,
    val maxBandwidthKbps: Int,
    val currentLoadPercent: Int,
    val supportedProtocols: List<String> = listOf("HTTP", "HTTPS"),
    val maxConcurrentClients: Int = 10,
    val currentClients: Int = 0,
    val batteryLevel: Int,
    val powerMode: PowerMode,
    val uptimeMs: Long,
    val isStable: Boolean = true
) {
    /**
     * Check if gateway can accept more clients
     */
    fun canAcceptClient(): Boolean {
        return currentClients < maxConcurrentClients &&
                currentLoadPercent < 90 &&
                isStable
    }

    /**
     * Check if gateway is healthy
     */
    fun isHealthy(): Boolean {
        return currentLoadPercent < 80 &&
                batteryLevel > 10 &&
                isStable
    }
}

/**
 * Gateway session information
 */
data class GatewaySession(
    val gatewayId: NodeId,
    val clientId: NodeId,
    val startTime: Long,
    var lastActivity: Long = System.currentTimeMillis(),
    var bytesTransferred: Long = 0,
    var requestsProcessed: Int = 0,
    var errorsEncountered: Int = 0
) {
    /**
     * Check if session is active
     */
    fun isActive(maxIdleMs: Long = 60000): Boolean {
        return System.currentTimeMillis() - lastActivity < maxIdleMs
    }

    /**
     * Update activity
     */
    fun updateActivity(bytesAdded: Long = 0) {
        lastActivity = System.currentTimeMillis()
        bytesTransferred += bytesAdded
        requestsProcessed++
    }
}

/**
 * Gateway health status
 */
enum class GatewayHealth {
    EXCELLENT,   // < 20% load, good battery, low latency
    GOOD,        // 20-50% load, decent battery
    FAIR,        // 50-80% load, moderate battery
    POOR,        // > 80% load or low battery
    UNAVAILABLE, // Offline or unreachable

    // Simplified health states for new code
    HEALTHY,     // Good status (use instead of EXCELLENT/GOOD)
    DEGRADED,    // Limited but working (use instead of FAIR)
    CRITICAL,    // Very limited (use instead of POOR)
    OFFLINE,     // Not available (use instead of UNAVAILABLE)
    UNKNOWN      // Status unknown
}

/**
 * Gateway announcement metadata
 */
data class GatewayAnnounceMeta(
    val version: Int = 1,
    val timestamp: Long = System.currentTimeMillis(),
    val sequence: Long = 0,
    val ttl: Int = 30000, // 30 seconds
    val signature: String? = null
)