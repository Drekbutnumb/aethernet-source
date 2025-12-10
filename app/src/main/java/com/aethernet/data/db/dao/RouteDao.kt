package com.aethernet.data.db.dao

import androidx.room.*
import com.aethernet.data.entities.RouteEntity
import com.aethernet.data.entities.EntityRoutingProtocol
import com.aethernet.data.entities.EntityRouteType
import kotlinx.coroutines.flow.Flow
import java.util.Date

/**
 * Data Access Object for RouteEntity
 * Provides comprehensive route management for mesh network routing
 *
 * Supports:
 * - Active route queries for next-hop selection
 * - Protocol-specific routing (AODV, OLSR, BATMAN)
 * - AI-powered route prediction and scoring
 * - Performance metrics tracking
 * - Route quality assessment
 *
 * @author AetherNet+ Development Team
 * @version 1.0
 */
@Dao
interface RouteDao {

    // ==================== BASIC CRUD OPERATIONS ====================

    @Query("SELECT * FROM routes WHERE routeId = :routeId")
    suspend fun getRoute(routeId: String): RouteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoute(route: RouteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutes(routes: List<RouteEntity>)

    @Update
    suspend fun updateRoute(route: RouteEntity)

    @Delete
    suspend fun deleteRoute(route: RouteEntity)

    @Query("DELETE FROM routes")
    suspend fun deleteAllRoutes()

    // ==================== ACTIVE ROUTE QUERIES ====================

    @Query("SELECT * FROM routes WHERE destinationPeerId = :peerId AND isActive = 1 ORDER BY qualityScore DESC")
    fun getActiveRoutesTo(peerId: String): Flow<List<RouteEntity>>

    @Query("SELECT * FROM routes WHERE destinationPeerId = :peerId AND isPrimary = 1 LIMIT 1")
    suspend fun getPrimaryRoute(peerId: String): RouteEntity?

    @Query("SELECT * FROM routes WHERE destinationPeerId = :peerId AND isActive = 1 ORDER BY metric ASC LIMIT 1")
    suspend fun getBestRoute(peerId: String): RouteEntity?

    @Query("SELECT * FROM routes WHERE isActive = 1 ORDER BY qualityScore DESC")
    fun getAllActiveRoutes(): Flow<List<RouteEntity>>

    @Query("SELECT * FROM routes WHERE destinationPeerId = :peerId AND isActive = 1 AND isPrimary = 0 ORDER BY qualityScore DESC")
    suspend fun getBackupRoutes(peerId: String): List<RouteEntity>

    // ==================== PROTOCOL-SPECIFIC QUERIES ====================

    @Query("SELECT * FROM routes WHERE routingProtocol = :protocol AND isActive = 1")
    fun getRoutesByProtocol(protocol: EntityRoutingProtocol): Flow<List<RouteEntity>>

    @Query("SELECT * FROM routes WHERE nextHopPeerId = :peerId AND isActive = 1")
    fun getRoutesThroughPeer(peerId: String): Flow<List<RouteEntity>>

    @Query("SELECT * FROM routes WHERE routeType = :routeType AND isActive = 1")
    fun getRoutesByType(routeType: EntityRouteType): Flow<List<RouteEntity>>

    // ==================== ROUTE MANAGEMENT ====================

    @Query("UPDATE routes SET isActive = 0 WHERE destinationPeerId = :peerId")
    suspend fun deactivateAllRoutes(peerId: String)

    @Query("UPDATE routes SET isPrimary = 0 WHERE destinationPeerId = :peerId")
    suspend fun clearPrimaryRoutes(peerId: String)

    @Query("UPDATE routes SET isPrimary = 1 WHERE routeId = :routeId")
    suspend fun setPrimaryRoute(routeId: String)

    @Query("UPDATE routes SET qualityScore = :score, lastUpdated = :timestamp WHERE routeId = :routeId")
    suspend fun updateQualityScore(routeId: String, score: Int, timestamp: Date)

    @Query("UPDATE routes SET metric = :metric, lastUpdated = :timestamp WHERE routeId = :routeId")
    suspend fun updateMetric(routeId: String, metric: Int, timestamp: Date)

    @Query("UPDATE routes SET isActive = 0 WHERE nextHopPeerId = :nextHopPeerId")
    suspend fun deactivateRoutesThroughPeer(nextHopPeerId: String)

    // ==================== METRICS TRACKING ====================

    @Query("UPDATE routes SET successfulTransmissions = successfulTransmissions + 1, lastUsed = :timestamp WHERE routeId = :routeId")
    suspend fun recordSuccessfulTransmission(routeId: String, timestamp: Date)

    @Query("UPDATE routes SET failedTransmissions = failedTransmissions + 1 WHERE routeId = :routeId")
    suspend fun recordFailedTransmission(routeId: String)

    @Query("UPDATE routes SET totalDataTransmitted = totalDataTransmitted + :bytes WHERE routeId = :routeId")
    suspend fun addDataTransmitted(routeId: String, bytes: Long)

    @Query("UPDATE routes SET averageLatency = :latencyMs WHERE routeId = :routeId")
    suspend fun updateLatency(routeId: String, latencyMs: Long)

    @Query("UPDATE routes SET packetLoss = :lossRate WHERE routeId = :routeId")
    suspend fun updatePacketLoss(routeId: String, lossRate: Float)

    // ==================== AI PREDICTIONS ====================

    @Query("SELECT * FROM routes WHERE aiPredictedReliability IS NOT NULL ORDER BY aiPredictedReliability DESC LIMIT :limit")
    suspend fun getTopAIPredictedRoutes(limit: Int): List<RouteEntity>

    @Query("UPDATE routes SET aiPredictedReliability = :reliability WHERE routeId = :routeId")
    suspend fun updateAIPrediction(routeId: String, reliability: Float)

    @Query("SELECT * FROM routes WHERE (aiPredictedReliability IS NULL OR lastUpdated < :threshold) AND isActive = 1")
    suspend fun getRoutesNeedingAIPrediction(threshold: Date): List<RouteEntity>

    // ==================== STATISTICS ====================

    @Query("SELECT AVG(averageLatency) FROM routes WHERE destinationPeerId = :peerId AND isActive = 1")
    suspend fun getAverageLatencyTo(peerId: String): Long?

    @Query("SELECT COUNT(*) FROM routes WHERE destinationPeerId = :peerId AND isActive = 1")
    suspend fun getActiveRouteCount(peerId: String): Int

    @Query("SELECT SUM(totalDataTransmitted) FROM routes WHERE destinationPeerId = :peerId")
    suspend fun getTotalDataToDestination(peerId: String): Long?

    @Query("SELECT COUNT(*) FROM routes")
    suspend fun getTotalRouteCount(): Int

    @Query("SELECT CAST(successfulTransmissions AS FLOAT) / (successfulTransmissions + failedTransmissions) FROM routes WHERE routeId = :routeId AND (successfulTransmissions + failedTransmissions) > 0")
    suspend fun getRouteSuccessRate(routeId: String): Float?

    // ==================== CLEANUP ====================

    @Query("DELETE FROM routes WHERE lastUpdated < :expirationTime")
    suspend fun deleteOldRoutes(expirationTime: Date): Int

    @Query("DELETE FROM routes WHERE isActive = 0 AND lastUsed < :threshold")
    suspend fun deleteInactiveRoutes(threshold: Date): Int

    @Query("DELETE FROM routes WHERE hopCount > :maxHops")
    suspend fun deleteRoutesExceedingHops(maxHops: Int): Int

    @Query("DELETE FROM routes WHERE blacklistedUntil IS NOT NULL AND blacklistedUntil < :currentTime")
    suspend fun deleteExpiredBlacklists(currentTime: Date): Int
}