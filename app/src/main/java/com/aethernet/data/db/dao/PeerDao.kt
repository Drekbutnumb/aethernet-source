package com.aethernet.data.db.dao

import androidx.room.*
import com.aethernet.data.entities.PeerEntity
import java.util.Date
import kotlinx.coroutines.flow.Flow



/**
 * Data Access Object for PeerEntity
 * Provides database operations for peer management including
 * discovery, connection status, and trust management
 */
@Dao
interface PeerDao {
    
    /**
     * Insert a new peer or replace existing
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPeer(peer: PeerEntity)
    
    /**
     * Insert multiple peers
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPeers(peers: List<PeerEntity>)
    
    /**
     * Update an existing peer
     */
    @Update
    suspend fun updatePeer(peer: PeerEntity)
    
    /**
     * Delete a peer
     */
    @Delete
    suspend fun deletePeer(peer: PeerEntity)
    
    /**
     * Get peer by ID
     */
    @Query("SELECT * FROM peers WHERE peerId = :peerId")
    suspend fun getPeerById(peerId: String): PeerEntity?
    
    /**
     * Get all peers
     */
    @Query("SELECT * FROM peers ORDER BY lastSeen DESC")
    fun getAllPeers(): Flow<List<PeerEntity>>
    
    /**
     * Get online peers
     */
    @Query("SELECT * FROM peers WHERE isOnline = 1 ORDER BY signalStrength DESC")
    fun getOnlinePeers(): Flow<List<PeerEntity>>
    
    /**
     * Get trusted peers for routing
     */
    @Query("SELECT * FROM peers WHERE trustLevel >= 60 AND isBlocked = 0")
    fun getTrustedPeers(): Flow<List<PeerEntity>>
    
    /**
     * Get peers by transport type
     */
    @Query("SELECT * FROM peers WHERE availableTransports LIKE '%' || :transport || '%'")
    suspend fun getPeersByTransport(transport: String): List<PeerEntity>
    
    /**
     * Update peer online status
     */
    @Query("UPDATE peers SET isOnline = :isOnline, lastSeen = :lastSeen WHERE peerId = :peerId")
    suspend fun updatePeerStatus(peerId: String, isOnline: Boolean, lastSeen: Date)
    
    /**
     * Update peer signal strength
     */
    @Query("UPDATE peers SET signalStrength = :signalStrength WHERE peerId = :peerId")
    suspend fun updateSignalStrength(peerId: String, signalStrength: Int)
    
    /**
     * Update peer trust level
     */
    @Query("UPDATE peers SET trustLevel = :trustLevel WHERE peerId = :peerId")
    suspend fun updateTrustLevel(peerId: String, trustLevel: Int)
    
    /**
     * Get peers needing sync
     */
    @Query("SELECT * FROM peers WHERE needsSync = 1")
    suspend fun getPeersNeedingSync(): List<PeerEntity>
    
    /**
     * Mark peer as synced
     */
    @Query("UPDATE peers SET needsSync = 0, lastSyncTime = :syncTime WHERE peerId = :peerId")
    suspend fun markPeerSynced(peerId: String, syncTime: Date)
    
    /**
     * Get nearby peers (by hop count)
     */
    @Query("SELECT * FROM peers WHERE hopCount <= :maxHops AND isOnline = 1")
    fun getNearbyPeers(maxHops: Int): Flow<List<PeerEntity>>
    
    /**
     * Update peer metrics
     */
    @Query("""
        UPDATE peers 
        SET averageLatency = :latency, 
            hopCount = :hopCount,
            bytesSent = bytesSent + :bytesSent,
            bytesReceived = bytesReceived + :bytesReceived
        WHERE peerId = :peerId
    """)
    suspend fun updatePeerMetrics(
        peerId: String,
        latency: Long,
        hopCount: Int,
        bytesSent: Long,
        bytesReceived: Long
    )
    
    /**
     * Increment connection count
     */
    @Query("UPDATE peers SET connectionCount = connectionCount + 1 WHERE peerId = :peerId")
    suspend fun incrementConnectionCount(peerId: String)
    
    /**
     * Increment failed connection count
     */
    @Query("UPDATE peers SET failedConnectionCount = failedConnectionCount + 1 WHERE peerId = :peerId")
    suspend fun incrementFailedConnectionCount(peerId: String)
    
    /**
     * Block/unblock peer
     */
    @Query("UPDATE peers SET isBlocked = :isBlocked WHERE peerId = :peerId")
    suspend fun setPeerBlocked(peerId: String, isBlocked: Boolean)
    
    /**
     * Get blocked peers
     */
    @Query("SELECT * FROM peers WHERE isBlocked = 1")
    fun getBlockedPeers(): Flow<List<PeerEntity>>
    
    /**
     * Delete offline peers older than specified date
     */
    @Query("DELETE FROM peers WHERE isOnline = 0 AND lastSeen < :beforeDate")
    suspend fun deleteOldOfflinePeers(beforeDate: Date)
    
    /**
     * Get peer count
     */
    @Query("SELECT COUNT(*) FROM peers")
    suspend fun getPeerCount(): Int
    
    /**
     * Get online peer count
     */
    @Query("SELECT COUNT(*) FROM peers WHERE isOnline = 1")
    suspend fun getOnlinePeerCount(): Int
    
    /**
     * Search peers by name
     */
    @Query("SELECT * FROM peers WHERE displayName LIKE '%' || :query || '%'")
    fun searchPeersByName(query: String): Flow<List<PeerEntity>>
    
    /**
     * Get verified peers
     */
    @Query("SELECT * FROM peers WHERE isVerified = 1")
    fun getVerifiedPeers(): Flow<List<PeerEntity>>
    
    /**
     * Update peer location
     */
    @Query("UPDATE peers SET location = :location WHERE peerId = :peerId")
    suspend fun updatePeerLocation(peerId: String, location: String?)
    
    /**
     * Get peers within battery threshold
     */
    @Query("SELECT * FROM peers WHERE batteryLevel >= :minBattery AND isOnline = 1")
    suspend fun getPeersWithSufficientBattery(minBattery: Int): List<PeerEntity>
    
    /**
     * Clear all peers
     */
    @Query("DELETE FROM peers")
    suspend fun clearAllPeers()
}
