package com.aethernet.data.db.dao

import androidx.room.*
import com.aethernet.data.entities.SyncMetadataEntity
import com.aethernet.data.entities.EntityType
import com.aethernet.data.entities.SyncStatus
import com.aethernet.data.entities.ConflictStrategy
import kotlinx.coroutines.flow.Flow
import java.util.Date

/**
 * Data Access Object for SyncMetadataEntity
 * Provides comprehensive sync metadata management for offline-first architecture
 *
 * Supports:
 * - Multi-device synchronization tracking
 * - Conflict detection and resolution
 * - Version control for entities
 * - Merkle tree for data integrity
 * - Sync failure tracking and retry
 *
 * @author AetherNet+ Development Team
 * @version 1.0
 */
@Dao
interface SyncMetadataDao {

    // ==================== BASIC CRUD OPERATIONS ====================

    /**
     * Get sync metadata by ID
     * @param syncId The unique sync identifier
     * @return SyncMetadataEntity if found, null otherwise
     */
    @Query("SELECT * FROM sync_metadata WHERE syncId = :syncId")
    suspend fun getSync(syncId: String): SyncMetadataEntity?

    /**
     * Get sync metadata for a specific entity
     * @param entityId The entity identifier
     * @param type The entity type
     * @return SyncMetadataEntity if found, null otherwise
     */
    @Query("SELECT * FROM sync_metadata WHERE entityId = :entityId AND entityType = :type")
    suspend fun getSyncForEntity(entityId: String, type: EntityType): SyncMetadataEntity?

    /**
     * Insert sync metadata
     * Replaces existing metadata if conflict occurs
     * @param sync The sync metadata to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSync(sync: SyncMetadataEntity)

    /**
     * Insert multiple sync metadata entries
     * @param syncs List of sync metadata to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncs(syncs: List<SyncMetadataEntity>)

    /**
     * Update sync metadata
     * @param sync The sync metadata to update
     */
    @Update
    suspend fun updateSync(sync: SyncMetadataEntity)

    /**
     * Delete sync metadata
     * @param sync The sync metadata to delete
     */
    @Delete
    suspend fun deleteSync(sync: SyncMetadataEntity)

    /**
     * Delete all sync metadata
     * WARNING: This removes all synchronization tracking
     */
    @Query("DELETE FROM sync_metadata")
    suspend fun deleteAllSyncMetadata()

    // ==================== PENDING SYNCS ====================

    /**
     * Get all pending syncs
     * Returns syncs ordered by priority (highest first)
     * @return Flow of pending sync metadata
     */
    @Query("SELECT * FROM sync_metadata WHERE syncStatus = 'PENDING' ORDER BY syncPriority DESC, localModifiedAt ASC")
    fun getPendingSyncs(): Flow<List<SyncMetadataEntity>>

    /**
     * Get pending syncs by entity type
     * Useful for batching syncs of same type
     * @param type The entity type to filter by
     * @return Flow of pending syncs for this type
     */
    @Query("SELECT * FROM sync_metadata WHERE syncStatus = 'PENDING' AND entityType = :type ORDER BY syncPriority DESC, localModifiedAt ASC")
    fun getPendingSyncsByType(type: EntityType): Flow<List<SyncMetadataEntity>>

    /**
     * Get pending sync count
     * @return Number of pending syncs
     */
    @Query("SELECT COUNT(*) FROM sync_metadata WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSyncCount(): Int

    /**
     * Get pending syncs for a specific device
     * @param deviceId The device identifier (lastModifiedBy)
     * @return List of pending syncs for this device
     */
    @Query("SELECT * FROM sync_metadata WHERE lastModifiedBy = :deviceId AND syncStatus = 'PENDING' ORDER BY syncPriority DESC")
    suspend fun getPendingSyncsForDevice(deviceId: String): List<SyncMetadataEntity>

    /**
     * Get next batch of syncs to process
     * @param limit Maximum number of syncs to return
     * @return List of highest priority pending syncs
     */
    @Query("SELECT * FROM sync_metadata WHERE syncStatus = 'PENDING' ORDER BY syncPriority DESC, localModifiedAt ASC LIMIT :limit")
    suspend fun getNextSyncBatch(limit: Int): List<SyncMetadataEntity>

    // ==================== CONFLICTS ====================

    /**
     * Get all sync conflicts
     * Returns conflicts that need manual resolution
     * @return Flow of conflicted syncs
     */
    @Query("SELECT * FROM sync_metadata WHERE syncStatus = 'CONFLICT' AND hasConflict = 1 ORDER BY localModifiedAt DESC")
    fun getConflicts(): Flow<List<SyncMetadataEntity>>

    /**
     * Get conflicts by entity type
     * @param type The entity type to filter by
     * @return List of conflicts for this type
     */
    @Query("SELECT * FROM sync_metadata WHERE syncStatus = 'CONFLICT' AND entityType = :type ORDER BY localModifiedAt DESC")
    suspend fun getConflictsByType(type: EntityType): List<SyncMetadataEntity>

    /**
     * Get conflict count
     * @return Number of unresolved conflicts
     */
    @Query("SELECT COUNT(*) FROM sync_metadata WHERE syncStatus = 'CONFLICT'")
    suspend fun getConflictCount(): Int

    /**
     * Mark sync for manual resolution
     * Sets conflict status and manual resolution flag
     * @param syncId The sync to mark
     */
    @Query("UPDATE sync_metadata SET hasConflict = 1, syncStatus = 'CONFLICT' WHERE syncId = :syncId")
    suspend fun markForManualResolution(syncId: String)

    /**
     * Resolve conflict with chosen resolution strategy
     * @param syncId The conflict to resolve
     * @param resolution The resolution strategy applied
     * @param timestamp Resolution timestamp
     */
    @Query("UPDATE sync_metadata SET syncStatus = 'COMPLETED', conflictStrategy = :resolution, hasConflict = 0, lastSyncTime = :timestamp WHERE syncId = :syncId")
    suspend fun resolveConflict(syncId: String, resolution: ConflictStrategy, timestamp: Date)

    // ==================== STATUS UPDATES ====================

    /**
     * Update sync status
     * @param syncId The sync to update
     * @param status New sync status
     * @param timestamp Status update timestamp
     */
    @Query("UPDATE sync_metadata SET syncStatus = :status, lastSyncTime = :timestamp WHERE syncId = :syncId")
    suspend fun updateSyncStatus(syncId: String, status: SyncStatus, timestamp: Date)

    /**
     * Mark sync as syncing (in progress)
     * @param syncId The sync being processed
     */
    @Query("UPDATE sync_metadata SET syncStatus = 'IN_PROGRESS' WHERE syncId = :syncId")
    suspend fun markAsSyncing(syncId: String)

    /**
     * Mark sync as completed
     * @param syncId The sync that completed
     * @param timestamp Completion timestamp
     */
    @Query("UPDATE sync_metadata SET syncStatus = 'COMPLETED', lastSyncTime = :timestamp WHERE syncId = :syncId")
    suspend fun markAsSynced(syncId: String, timestamp: Date)

    /**
     * Mark sync as failed
     * @param syncId The sync that failed
     * @param error Error message
     */
    @Query("UPDATE sync_metadata SET syncStatus = 'FAILED', lastError = :error WHERE syncId = :syncId")
    suspend fun markAsFailed(syncId: String, error: String)

    /**
     * Increment sync attempt count
     * Used for retry logic
     * @param syncId The sync to update
     * @param error Optional error message from last attempt
     */
    @Query("UPDATE sync_metadata SET syncAttempts = syncAttempts + 1, lastError = :error WHERE syncId = :syncId")
    suspend fun incrementSyncAttempts(syncId: String, error: String?)

    // ==================== VERSION TRACKING ====================

    /**
     * Update local version
     * @param syncId The sync to update
     * @param version New local version
     * @param hash New data hash
     * @param timestamp Update timestamp
     */
    @Query("UPDATE sync_metadata SET version = :version, dataHash = :hash, localModifiedAt = :timestamp WHERE syncId = :syncId")
    suspend fun updateLocalVersion(syncId: String, version: Long, hash: String, timestamp: Date)

    /**
     * Update Merkle tree hashes
     * @param syncId The sync to update
     * @param merkleHash New Merkle hash
     * @param parentHash New parent Merkle hash
     */
    @Query("UPDATE sync_metadata SET merkleHash = :merkleHash, parentMerkleHash = :parentHash WHERE syncId = :syncId")
    suspend fun updateMerkleHashes(syncId: String, merkleHash: String, parentHash: String?)

    /**
     * Get entities by version
     * @param type Entity type
     * @param version Version to query
     * @return List of sync metadata at this version
     */
    @Query("SELECT * FROM sync_metadata WHERE entityType = :type AND version = :version")
    suspend fun getByLocalVersion(type: EntityType, version: Long): List<SyncMetadataEntity>

    // ==================== STATISTICS ====================

    /**
     * Get sync statistics by status
     * @param status Sync status to count
     * @return Number of syncs with this status
     */
    @Query("SELECT COUNT(*) FROM sync_metadata WHERE syncStatus = :status")
    suspend fun getCountByStatus(status: SyncStatus): Int

    /**
     * Get unsynced count by entity type
     * @param type Entity type
     * @return Number of unsynced entities of this type
     */
    @Query("SELECT COUNT(*) FROM sync_metadata WHERE entityType = :type AND syncStatus != 'COMPLETED'")
    suspend fun getUnsyncedCountByType(type: EntityType): Int

    /**
     * Get total sync count
     * @return Total number of tracked entities
     */
    @Query("SELECT COUNT(*) FROM sync_metadata")
    suspend fun getTotalSyncCount(): Int

    /**
     * Get sync success rate
     * @return Percentage of successful syncs (0.0 - 1.0)
     */
    @Query("SELECT CAST(COUNT(CASE WHEN syncStatus = 'COMPLETED' THEN 1 END) AS FLOAT) / COUNT(*) FROM sync_metadata WHERE syncAttempts > 0")
    suspend fun getSyncSuccessRate(): Float?

    /**
     * Get average sync attempts
     * @return Average number of attempts per sync
     */
    @Query("SELECT AVG(syncAttempts) FROM sync_metadata WHERE syncStatus = 'COMPLETED'")
    suspend fun getAverageSyncAttempts(): Float?

    // ==================== UNSYNCED ENTITIES ====================

    /**
     * Get all unsynced entities by type
     * @param type Entity type
     * @return Flow of unsynced metadata for this type
     */
    @Query("SELECT * FROM sync_metadata WHERE entityType = :type AND syncStatus != 'COMPLETED' ORDER BY syncPriority DESC")
    fun getUnsyncedByType(type: EntityType): Flow<List<SyncMetadataEntity>>

    /**
     * Get locally deleted entities not synced
     * @return List of entities deleted locally but not synced
     */
    @Query("SELECT * FROM sync_metadata WHERE isDeleted = 1 AND syncStatus != 'COMPLETED'")
    suspend fun getLocallyDeletedUnsynced(): List<SyncMetadataEntity>

    // ==================== CLEANUP ====================

    /**
     * Delete sync metadata for a specific entity
     * @param entityId The entity identifier
     * @param type The entity type
     * @return Number of entries deleted
     */
    @Query("DELETE FROM sync_metadata WHERE entityType = :type AND entityId = :entityId")
    suspend fun deleteSyncForEntity(entityId: String, type: EntityType): Int

    /**
     * Delete old synced metadata
     * Cleans up successfully synced entries
     * @param expirationTime Age threshold
     * @return Number of entries deleted
     */
    @Query("DELETE FROM sync_metadata WHERE syncStatus = 'COMPLETED' AND lastSyncTime < :expirationTime")
    suspend fun deleteOldSyncedMetadata(expirationTime: Date): Int

    /**
     * Delete failed syncs that exhausted retries
     * @param threshold Age threshold
     * @return Number of entries deleted
     */
    @Query("DELETE FROM sync_metadata WHERE syncAttempts >= maxSyncAttempts AND localModifiedAt < :threshold")
    suspend fun deleteFailedSyncs(threshold: Date): Int

    /**
     * Reset failed syncs for retry
     * @return Number of syncs reset
     */
    @Query("UPDATE sync_metadata SET syncStatus = 'PENDING', syncAttempts = 0, lastError = NULL WHERE syncStatus = 'FAILED' AND syncAttempts < maxSyncAttempts")
    suspend fun resetFailedSyncs(): Int

    /**
     * Get syncs that have exhausted retry attempts
     * @return List of syncs that can't be retried
     */
    @Query("SELECT * FROM sync_metadata WHERE syncAttempts >= maxSyncAttempts AND syncStatus = 'FAILED'")
    suspend fun getExhaustedSyncs(): List<SyncMetadataEntity>
}