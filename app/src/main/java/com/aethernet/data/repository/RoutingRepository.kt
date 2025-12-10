package com.aethernet.data.repository

import com.aethernet.data.db.dao.RouteDao
import com.aethernet.data.entities.RouteEntity
import com.aethernet.data.entities.EntityRoutingProtocol
import com.aethernet.data.entities.EntityRouteType
import com.aethernet.network.routing.RoutingTable
import com.aethernet.network.routing.Route
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.RoutingEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * RoutingRepository - Business logic layer for routing
 *
 * Bridges RoutingTable (in-memory) ↔ RouteDao (database)
 * Handles route persistence, recovery, and analytics
 *
 * NO DUPLICATE DAO METHODS - Only business logic!
 */
@Singleton
class RoutingRepository @Inject constructor(
    private val routeDao: RouteDao,
    private val routingTable: RoutingTable,
    private val eventBus: NetworkEventBus,
    private val scope: CoroutineScope
) {

    // ==================== ROUTE PERSISTENCE (Business Logic) ====================

    /**
     * Discover and persist new route
     * BUSINESS LOGIC: validation + memory + database + event
     */
    suspend fun discoverAndPersistRoute(route: Route): Result<Unit> {
        return try {
            // Add to in-memory routing table (fast)
            routingTable.addOrUpdateRoute(route)

            // Persist to database (durable)
            val entity = route.toEntity()
            routeDao.insertRoute(entity)

            // Emit discovery event
            eventBus.emitRouteDiscovered(route.destination, route.hopCount)

            Timber.d("Route discovered: ${route.destination} via ${route.nextHop}")
            Result.success(Unit)

        } catch (e: Exception) {
            Timber.e(e, "Failed to persist route")
            Result.failure(e)
        }
    }

    /**
     * Get best route with fallback to database
     * BUSINESS LOGIC: memory-first + database fallback + cache warming
     */
    suspend fun getBestRouteWithFallback(destination: String): Route? {
        // Try memory first (fast)
        routingTable.getRoute(destination)?.let { return it }

        // Fallback to database (slower but persistent)
        val entity = routeDao.getBestRoute(destination)
        if (entity != null) {
            val route = entity.toRoute()

            // Warm the cache
            routingTable.addOrUpdateRoute(route)

            Timber.d("Route loaded from database: $destination")
            return route
        }

        return null
    }

    /**
     * Track successful transmission with metrics
     * BUSINESS LOGIC: metrics collection + quality scoring + database update
     */
    suspend fun recordSuccessWithMetrics(
        routeId: String,
        latencyMs: Long,
        bytesTransmitted: Long
    ) {
        try {
            val now = Date()

            // Record in database
            routeDao.recordSuccessfulTransmission(routeId, now)
            routeDao.addDataTransmitted(routeId, bytesTransmitted)
            routeDao.updateLatency(routeId, latencyMs)

            // Update quality score
            val route = routeDao.getRoute(routeId)
            if (route != null) {
                val newScore = calculateQualityScore(route, latencyMs)
                routeDao.updateQualityScore(routeId, newScore, now)

                // Emit metrics event
                eventBus.emitRouteMetrics(routeId, latencyMs, newScore)
            }

        } catch (e: Exception) {
            Timber.e(e, "Failed to record transmission success")
        }
    }

    /**
     * Handle peer offline with cascade
     * BUSINESS LOGIC: cascade invalidation + cleanup + rerouting
     */
    suspend fun handlePeerOfflineWithCascade(peerId: String) {
        try {
            // Invalidate in memory
            routingTable.invalidateRoutesThrough(peerId)

            // Invalidate in database
            routeDao.deactivateRoutesThroughPeer(peerId)

            // Get affected destinations
            val affected = routeDao.getRoutesThroughPeer(peerId).first()

            // Trigger route rediscovery
            affected.forEach { route ->
                eventBus.emitRouteInvalidated(route.destinationPeerId)
            }

            Timber.d("Invalidated routes through offline peer: $peerId")

        } catch (e: Exception) {
            Timber.e(e, "Failed to handle peer offline")
        }
    }

    /**
     * Periodic route synchronization
     * BUSINESS LOGIC: memory → database sync + cleanup + analytics
     */
    suspend fun syncRoutesToDatabase() {
        try {
            val activeRoutes = routingTable.getAllRoutes()
            val entities = activeRoutes.map { it.toEntity() }

            // Batch insert
            routeDao.insertRoutes(entities)

            Timber.d("Synced ${entities.size} routes to database")

            // Cleanup old routes
            val threshold = Date(System.currentTimeMillis() - 24 * 60 * 60 * 1000)
            val deleted = routeDao.deleteOldRoutes(threshold)

            if (deleted > 0) {
                Timber.d("Cleaned up $deleted old routes")
            }

        } catch (e: Exception) {
            Timber.e(e, "Failed to sync routes")
        }
    }

    /**
     * Restore routes from database on startup
     * BUSINESS LOGIC: database → memory restoration + validation
     */
    suspend fun restoreRoutesFromDatabase(): Int {
        return try {
            val savedRoutes = routeDao.getAllActiveRoutes().first()
            var restored = 0

            savedRoutes.forEach { entity ->
                // Validate route is still viable
                if (!isRouteStale(entity)) {
                    val route = entity.toRoute()
                    routingTable.addOrUpdateRoute(route)
                    restored++
                }
            }

            Timber.d("Restored $restored routes from database")
            restored

        } catch (e: Exception) {
            Timber.e(e, "Failed to restore routes")
            0
        }
    }

    /**
     * Get route analytics
     * BUSINESS LOGIC: aggregation + statistics + performance analysis
     */
    suspend fun getRouteAnalytics(destination: String): RouteAnalytics? {
        return try {
            val routes = routeDao.getActiveRoutesTo(destination).first()
            if (routes.isEmpty()) return null

            RouteAnalytics(
                destination = destination,
                totalRoutes = routes.size,
                averageHops = routes.map { it.hopCount }.average(),
                averageLatency = routeDao.getAverageLatencyTo(destination) ?: 0,
                totalDataTransmitted = routeDao.getTotalDataToDestination(destination) ?: 0,
                bestProtocol = findBestProtocol(routes),
                reliability = calculateReliability(routes)
            )

        } catch (e: Exception) {
            Timber.e(e, "Failed to get route analytics")
            null
        }
    }

    /**
     * Optimize route selection with AI
     * BUSINESS LOGIC: AI-powered route selection + learning
     */
    suspend fun optimizeRouteSelection(destination: String): Route? {
        return try {
            // Get routes that need AI prediction
            val threshold = Date(System.currentTimeMillis() - 5 * 60 * 1000)
            val needsPrediction = routeDao.getRoutesNeedingAIPrediction(threshold)

            // Update AI predictions
            needsPrediction.forEach { route ->
                val prediction = predictRouteReliability(route)
                routeDao.updateAIPrediction(route.routeId, prediction)
            }

            // Get top AI-predicted route
            val topRoutes = routeDao.getTopAIPredictedRoutes(1)
            val bestEntity = topRoutes.firstOrNull { it.destinationPeerId == destination }

            bestEntity?.toRoute()

        } catch (e: Exception) {
            Timber.e(e, "Failed to optimize route")
            null
        }
    }

    /**
     * Protocol performance comparison
     * BUSINESS LOGIC: multi-protocol analysis + recommendation
     */
    suspend fun compareProtocolPerformance(): Map<EntityRoutingProtocol, ProtocolStats> {
        return try {
            EntityRoutingProtocol.values().associate { protocol ->
                val routes = routeDao.getRoutesByProtocol(protocol).first()

                protocol to ProtocolStats(
                    routeCount = routes.size,
                    averageLatency = routes.map { it.averageLatency }.average().toLong(),
                    averageHops = routes.map { it.hopCount }.average(),
                    successRate = calculateProtocolSuccessRate(routes)
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to compare protocols")
            emptyMap()
        }
    }

    // ==================== HELPER METHODS ====================

    private fun calculateQualityScore(route: RouteEntity, latencyMs: Long): Int {
        var score = 100

        // Penalize for high latency
        score -= (latencyMs / 100).toInt().coerceAtMost(30)

        // Penalize for packet loss
        score -= (route.packetLoss * 20).toInt()

        // Penalize for hop count
        score -= (route.hopCount * 5).coerceAtMost(20)

        return score.coerceIn(0, 100)
    }

    private fun isRouteStale(route: RouteEntity): Boolean {
        val ageMs = System.currentTimeMillis() - route.lastUpdated.time
        return ageMs > 30 * 60 * 1000 // 30 minutes
    }

    private fun findBestProtocol(routes: List<RouteEntity>): EntityRoutingProtocol {
        return routes.groupBy { it.routingProtocol }
            .maxByOrNull { it.value.size }
            ?.key ?: EntityRoutingProtocol.HYBRID
    }

    private fun calculateReliability(routes: List<RouteEntity>): Float {
        if (routes.isEmpty()) return 0f

        val avgQuality = routes.map { it.qualityScore }.average()
        val avgStability = routes.map { it.stabilityScore }.average()

        return ((avgQuality + avgStability) / 200f).toFloat()
    }

    private fun predictRouteReliability(route: RouteEntity): Float {
        // Heuristic-based reliability prediction using quality metrics
        // Can be enhanced with ML model when performance data is available
        var reliability = 1.0f

        reliability *= (route.qualityScore / 100f)
        reliability *= (1 - route.packetLoss)
        reliability *= (route.stabilityScore / 100f)

        return reliability.coerceIn(0f, 1f)
    }

    private fun calculateProtocolSuccessRate(routes: List<RouteEntity>): Float {
        val total = routes.sumOf { it.successfulTransmissions + it.failedTransmissions }
        if (total == 0) return 0f

        val successful = routes.sumOf { it.successfulTransmissions }
        return (successful.toFloat() / total)
    }

    /**
     * Data classes
     */
    data class RouteAnalytics(
        val destination: String,
        val totalRoutes: Int,
        val averageHops: Double,
        val averageLatency: Long,
        val totalDataTransmitted: Long,
        val bestProtocol: EntityRoutingProtocol,
        val reliability: Float
    )

    data class ProtocolStats(
        val routeCount: Int,
        val averageLatency: Long,
        val averageHops: Double,
        val successRate: Float
    )
}

// Extension functions for conversion
/** Converts in-memory Route to database RouteEntity */
private fun Route.toEntity(): RouteEntity {
    return RouteEntity(
        routeId = "${destination}_${nextHop}",
        sourcePeerId = source,
        destinationPeerId = destination,
        nextHopPeerId = nextHop,
        fullPath = fullPath, // Use fullPath directly, already a comma-separated String
        hopCount = hopCount,
        routingProtocol = EntityRoutingProtocol.HYBRID,
        metric = metric,
        qualityScore = 50,
        averageLatency = averageLatency,
        lastUpdated = Date()
    )
}

/** Converts database RouteEntity to in-memory Route */
private fun RouteEntity.toRoute(): Route {
    return Route(
        source = sourcePeerId,
        destination = destinationPeerId,
        nextHop = nextHopPeerId,
        hopCount = hopCount,
        metric = metric,
        averageLatency = averageLatency,
        fullPath = fullPath // Use fullPath property directly
    )
}

// Extension functions
private fun NetworkEventBus.emitRouteDiscovered(destination: String, hops: Int) {
    emit(RoutingEvent.RouteDiscovered(
        destinationPeerId = destination,
        hopCount = hops,
        protocol = "HYBRID"
    ))
}

private fun NetworkEventBus.emitRouteMetrics(routeId: String, latency: Long, score: Int) {
    emit(RoutingEvent.RouteMetricsUpdated(
        routeId = routeId,
        destinationPeerId = routeId.substringBefore("_"),
        latencyMs = latency,
        qualityScore = score
    ))
}

private fun NetworkEventBus.emitRouteInvalidated(destination: String) {
    emit(RoutingEvent.RouteInvalidated(
        destinationPeerId = destination,
        reason = "expired_or_failed"
    ))
}