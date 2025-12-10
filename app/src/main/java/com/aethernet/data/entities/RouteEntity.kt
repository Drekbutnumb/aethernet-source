package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.DateConverter
import java.util.Date



/**
 * Room entity representing routing information in the mesh network
 * Stores route paths, metrics, and protocol-specific data
 * Supports AODV, BATMAN, and OLSR routing protocols
 */
@Entity(
    tableName = "routes",
    indices = [
        Index(value = ["destinationPeerId"]),
        Index(value = ["nextHopPeerId"]),
        Index(value = ["isActive"]),
        Index(value = ["routingProtocol"]),
        Index(value = ["lastUpdated"])
    ]
)
@TypeConverters(DateConverter::class)
data class RouteEntity(
    /**
     * Unique route identifier
     */
    @PrimaryKey
    val routeId: String,

    /**
     * Source peer ID (originator of the route)
     */
    val sourcePeerId: String,

    /**
     * Destination peer ID
     */
    val destinationPeerId: String,

    /**
     * Next hop peer ID in the route path
     */
    val nextHopPeerId: String,

    /**
     * Complete route path (comma-separated peer IDs)
     */
    val fullPath: String,

    /**
     * Number of hops in the route
     */
    val hopCount: Int,

    /**
     * Routing protocol used (AODV, BATMAN, OLSR)
     */
    val routingProtocol: EntityRoutingProtocol,

    /**
     * Route metric/cost (lower is better)
     */
    val metric: Int,

    /**
     * Route quality score (0-100)
     */
    val qualityScore: Int,

    /**
     * Average latency in milliseconds
     */
    val averageLatency: Long,

    /**
     * Packet loss percentage (0-100)
     */
    val packetLoss: Float = 0f,

    /**
     * Available bandwidth in Kbps
     */
    val bandwidth: Long? = null,

    /**
     * Whether this route is currently active
     */
    val isActive: Boolean = true,

    /**
     * Whether this is the primary route to destination
     */
    val isPrimary: Boolean = false,

    /**
     * Whether this is a backup route
     */
    val isBackup: Boolean = false,

    /**
     * Route discovery timestamp
     */
    val discoveredAt: Date = Date(),

    /**
     * Last update timestamp
     */
    val lastUpdated: Date = Date(),

    /**
     * Route expiration time
     */
    val expiresAt: Date? = null,

    /**
     * Sequence number for AODV
     */
    val sequenceNumber: Long? = null,

    /**
     * BATMAN OGM (Originator Message) interval
     */
    val ogmInterval: Long? = null,

    /**
     * OLSR MPR (Multipoint Relay) selector set
     */
    val mprSelectors: String? = null,

    /**
     * Route flags (protocol-specific)
     */
    val routeFlags: Int = 0,

    /**
     * Number of times this route has been used
     */
    val useCount: Int = 0,

    /**
     * Number of failures on this route
     */
    val failureCount: Int = 0,

    /**
     * Success rate percentage (0-100)
     */
    val successRate: Float = 100f,

    /**
     * Transport types available on this route
     */
    val availableTransports: String? = null,

    /**
     * Route stability score (0-100)
     */
    val stabilityScore: Int = 50,

    /**
     * Energy efficiency score for battery-aware routing
     */
    val energyEfficiency: Int = 50,

    /**
     * Security level of the route (0-100)
     */
    val securityLevel: Int = 50,

    /**
     * AI-predicted route reliability
     */
    val predictedReliability: Float? = null,

    /**
     * AI-predicted reliability (alias for DAO compatibility)
     */
    val aiPredictedReliability: Float? = predictedReliability,

    /**
     * Route type classification
     */
    val routeType: EntityRouteType = EntityRouteType.MULTI_HOP,

    /**
     * Number of successful transmissions
     */
    val successfulTransmissions: Int = useCount,

    /**
     * Number of failed transmissions
     */
    val failedTransmissions: Int = failureCount,

    /**
     * Total bytes transmitted through this route
     */
    val totalDataTransmitted: Long = 0,

    /**
     * Last time this route was used
     */
    val lastUsed: Date? = null,

    /**
     * Time until which route is blacklisted
     */
    val blacklistedUntil: Date? = null,

    /**
     * Custom metadata (JSON)
     */
    val metadata: String? = null
) {
    /**
     * Check if route is expired
     */
    fun isExpired(): Boolean {
        return expiresAt?.before(Date()) ?: false
    }

    /**
     * Check if route needs refresh
     */
    fun needsRefresh(): Boolean {
        val fiveMinutesAgo = System.currentTimeMillis() - (5 * 60 * 1000)
        return lastUpdated.time < fiveMinutesAgo
    }

    /**
     * Calculate overall route score
     */
    fun calculateScore(): Int {
        return (qualityScore * 0.3 +
                successRate * 0.3 +
                stabilityScore * 0.2 +
                (100 - packetLoss) * 0.1 +
                securityLevel * 0.1).toInt()
    }

    /**
     * Get route path as list
     */
    fun getPathAsList(): List<String> {
        return fullPath.split(",").map { it.trim() }
    }
}

/**
 * Enum representing routing protocols
 */
enum class EntityRoutingProtocol {
    AODV,    // Ad-hoc On-demand Distance Vector
    BATMAN,  // Better Approach To Mobile Ad-hoc Networking
    OLSR,    // Optimized Link State Routing
    HYBRID   // Combination of multiple protocols
}

/**
 * Enum representing route types
 */
enum class EntityRouteType {
    DIRECT,      // Direct connection to destination
    MULTI_HOP,   // Multi-hop route through intermediaries
    GATEWAY,     // Route through gateway node
    BACKUP       // Backup/fallback route
}