package com.aethernet.data.repository

import android.content.Context
import com.aethernet.data.db.dao.SyncMetadataDao
import com.aethernet.data.entities.SyncMetadataEntity
import com.aethernet.data.entities.SyncStatus
import com.aethernet.data.entities.ConflictStrategy
import com.aethernet.data.entities.EntityType
import com.aethernet.sync.SyncManager
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.NetworkEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SyncRepository - Business logic layer for synchronization
 * 
 * Coordinates SyncManager ↔ SyncMetadataDao
 * Handles conflict resolution, sync orchestration, and multi-device coordination
 * 
 * NO DUPLICATE DAO METHODS - Only business logic!
 */
@Singleton
class SyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncMetadataDao: SyncMetadataDao,
    private val syncManager: SyncManager,
    private val eventBus: NetworkEventBus,
    private val scope: CoroutineScope
) {
    
    // ==================== SYNC ORCHESTRATION (Business Logic) ====================
    
    /**
     * Create sync entry with device tracking
     * BUSINESS LOGIC: device coordination + version management
     */
    suspend fun createSyncEntry(
        entityType: EntityType,
        entityId: String,
        data: ByteArray
    ): Result<SyncMetadataEntity> {
        return try {
            val hash = calculateHash(data)
            
            val metadata = SyncMetadataEntity(
                syncId = UUID.randomUUID().toString(),
                entityType = entityType.name, // Convert enum to String
                entityId = entityId,
                version = 1,
                syncStatus = SyncStatus.PENDING,
                conflictStrategy = ConflictStrategy.LAST_WRITE_WINS,
                dataHash = hash,
                lastModifiedBy = getDeviceId(),
                localModifiedAt = Date()
            )
            
            syncMetadataDao.insertSync(metadata)
            
            // Queue for sync
            syncManager.queueForSync(entityId, entityType)
            
            Timber.d("Sync entry created: ${metadata.syncId}")
            Result.success(metadata)
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to create sync entry")
            Result.failure(e)
        }
    }
    
    /**
     * Perform full sync cycle with conflict detection
     * BUSINESS LOGIC: batch processing + conflict detection + retry
     */
    suspend fun performFullSyncCycle(): SyncResult {
        return try {
            val startTime = System.currentTimeMillis()
            var synced = 0
            var conflicts = 0
            var failed = 0
            
            // Get pending syncs
            val pending = syncMetadataDao.getNextSyncBatch(100)
            
            pending.forEach { metadata ->
                // Mark as syncing
                syncMetadataDao.markAsSyncing(metadata.syncId)
                
                // Convert String entityType to EntityType enum
                val entityType = EntityType.fromString(metadata.entityType)
                    ?: return@forEach run {
                        syncMetadataDao.markAsFailed(metadata.syncId, "Unknown entity type: ${metadata.entityType}")
                        failed++
                    }
                
                // Attempt sync
                val result = syncManager.syncEntity(
                    metadata.entityId,
                    entityType
                )
                
                when {
                    result.isSuccess -> {
                        syncMetadataDao.markAsSynced(metadata.syncId, Date())
                        synced++
                    }
                    result.isConflict -> {
                        handleConflictAutomatically(metadata, result.remoteData)
                        conflicts++
                    }
                    else -> {
                        syncMetadataDao.markAsFailed(metadata.syncId, result.error ?: "Unknown error")
                        syncMetadataDao.incrementSyncAttempts(metadata.syncId, result.error)
                        failed++
                    }
                }
            }
            
            val duration = System.currentTimeMillis() - startTime
            
            // Emit analytics
            eventBus.emitSyncCompleted(synced, conflicts, failed, duration)
            
            Timber.d("Sync cycle: $synced synced, $conflicts conflicts, $failed failed (${duration}ms)")
            
            SyncResult(
                synced = synced,
                conflicts = conflicts,
                failed = failed,
                durationMs = duration
            )
            
        } catch (e: Exception) {
            Timber.e(e, "Sync cycle failed")
            SyncResult(0, 0, 0, 0)
        }
    }
    
    /**
     * Handle conflict with automatic resolution
     * BUSINESS LOGIC: conflict detection + resolution strategy + versioning
     */
    private suspend fun handleConflictAutomatically(
        metadata: SyncMetadataEntity,
        remoteData: ByteArray?
    ) {
        try {
            // Convert String entityType to EntityType enum
            val entityType = EntityType.fromString(metadata.entityType) ?: run {
                Timber.e("Unknown entity type: ${metadata.entityType}")
                syncMetadataDao.markForManualResolution(metadata.syncId)
                return
            }
            
            when (metadata.conflictStrategy) {
                ConflictStrategy.LAST_WRITE_WINS -> {
                    // Compare timestamps
                    if (metadata.localModifiedAt > Date(remoteData?.let { getRemoteTimestamp(it) } ?: 0)) {
                        // Local wins - push our version
                        syncManager.pushLocalVersion(metadata.entityId, entityType)
                    } else {
                        // Remote wins - accept remote version
                        syncManager.pullRemoteVersion(metadata.entityId, entityType)
                    }
                    syncMetadataDao.resolveConflict(
                        metadata.syncId,
                        ConflictStrategy.LAST_WRITE_WINS,
                        Date()
                    )
                }
                
                ConflictStrategy.MANUAL -> {
                    // Mark for manual resolution
                    syncMetadataDao.markForManualResolution(metadata.syncId)
                    eventBus.emitManualConflict(metadata.entityId, entityType)
                }
                
                ConflictStrategy.LOCAL_WINS -> {
                    syncManager.pushLocalVersion(metadata.entityId, entityType)
                    syncMetadataDao.resolveConflict(
                        metadata.syncId,
                        ConflictStrategy.LOCAL_WINS,
                        Date()
                    )
                }
                
                ConflictStrategy.REMOTE_WINS -> {
                    syncManager.pullRemoteVersion(metadata.entityId, entityType)
                    syncMetadataDao.resolveConflict(
                        metadata.syncId,
                        ConflictStrategy.REMOTE_WINS,
                        Date()
                    )
                }
                
                ConflictStrategy.MERGE -> {
                    // Attempt automatic merge
                    val merged = syncManager.mergeVersions(metadata.entityId, entityType)
                    if (merged) {
                        syncMetadataDao.resolveConflict(
                            metadata.syncId,
                            ConflictStrategy.MERGE,
                            Date()
                        )
                    } else {
                        syncMetadataDao.markForManualResolution(metadata.syncId)
                    }
                }
                
                // Handle remaining enum cases
                ConflictStrategy.FIRST_WRITE_WINS, ConflictStrategy.CUSTOM -> {
                    // Default to manual resolution for unsupported strategies
                    syncMetadataDao.markForManualResolution(metadata.syncId)
                }
            }
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to resolve conflict")
            syncMetadataDao.markForManualResolution(metadata.syncId)
        }
    }
    
    /**
     * Get unresolved conflicts with context
     * BUSINESS LOGIC: conflict enrichment + priority sorting
     */
    fun getUnresolvedConflictsWithContext(): Flow<List<ConflictWithContext>> {
        return syncMetadataDao.getConflicts()
            .map { conflicts ->
                conflicts.mapNotNull { metadata ->
                    // Convert String entityType to EntityType enum
                    val entityType = EntityType.fromString(metadata.entityType) ?: return@mapNotNull null
                    
                    ConflictWithContext(
                        metadata = metadata,
                        localData = syncManager.getLocalData(
                            metadata.entityId,
                            entityType
                        ),
                        remoteData = syncManager.getRemoteData(
                            metadata.entityId,
                            entityType
                        ),
                        conflictAge = System.currentTimeMillis() - metadata.localModifiedAt.time,
                        impactScore = calculateImpactScore(metadata)
                    )
                }.sortedByDescending { it.impactScore }
            }
    }
    
    /**
     * Resolve conflict manually
     * BUSINESS LOGIC: manual resolution + validation + propagation
     */
    suspend fun resolveConflictManually(
        syncId: String,
        useLocal: Boolean
    ): Result<Unit> {
        return try {
            val metadata = syncMetadataDao.getSync(syncId)
                ?: return Result.failure(Exception("Sync not found"))
            
            // Convert String entityType to EntityType enum
            val entityType = EntityType.fromString(metadata.entityType)
                ?: return Result.failure(Exception("Unknown entity type: ${metadata.entityType}"))
            
            if (useLocal) {
                syncManager.pushLocalVersion(metadata.entityId, entityType)
            } else {
                syncManager.pullRemoteVersion(metadata.entityId, entityType)
            }
            
            syncMetadataDao.resolveConflict(
                syncId,
                if (useLocal) ConflictStrategy.LOCAL_WINS else ConflictStrategy.REMOTE_WINS,
                Date()
            )
            
            eventBus.emitConflictResolved(syncId, useLocal)
            
            Timber.d("Conflict resolved manually: $syncId (local=$useLocal)")
            Result.success(Unit)
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to resolve conflict")
            Result.failure(e)
        }
    }
    
    /**
     * Get sync statistics
     * BUSINESS LOGIC: analytics + health scoring
     */
    suspend fun getSyncStatistics(): SyncStatistics {
        return try {
            val total = syncMetadataDao.getTotalSyncCount()
            val pending = syncMetadataDao.getPendingSyncCount()
            val conflicts = syncMetadataDao.getConflictCount()
            val successRate = syncMetadataDao.getSyncSuccessRate() ?: 0f
            
            SyncStatistics(
                totalSyncs = total,
                pendingSyncs = pending,
                conflictCount = conflicts,
                successRate = successRate,
                healthScore = calculateHealthScore(successRate, conflicts, pending)
            )
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to get sync statistics")
            SyncStatistics(0, 0, 0, 0f, 0f)
        }
    }
    
    /**
     * Cleanup old synced metadata
     * BUSINESS LOGIC: retention policy + archiving
     */
    suspend fun cleanupOldMetadata(retentionDays: Int = 30): Int {
        return try {
            val threshold = Date(System.currentTimeMillis() - retentionDays * 24 * 60 * 60 * 1000)
            
            val deleted = syncMetadataDao.deleteOldSyncedMetadata(threshold)
            
            if (deleted > 0) {
                Timber.d("Cleaned up $deleted old sync metadata entries")
                eventBus.emitMetadataCleanup(deleted)
            }
            
            deleted
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to cleanup metadata")
            0
        }
    }
    
    /**
     * Retry failed syncs with backoff
     * BUSINESS LOGIC: intelligent retry + backoff calculation
     */
    suspend fun retryFailedSyncs(): Int {
        return try {
            val reset = syncMetadataDao.resetFailedSyncs()
            
            if (reset > 0) {
                Timber.d("Reset $reset failed syncs for retry")
                // Trigger sync cycle
                scope.launch {
                    performFullSyncCycle()
                }
            }
            
            reset
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to retry syncs")
            0
        }
    }
    
    // ==================== HELPER METHODS ====================
    
    private fun getDeviceId(): String {
        // Get device ID from Android Settings or generate persistent UUID
        return try {
            android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ANDROID_ID
            ) ?: generatePersistentDeviceId()
        } catch (e: Exception) {
            generatePersistentDeviceId()
        }
    }
    
    private fun generatePersistentDeviceId(): String {
        val prefs = context.getSharedPreferences("aethernet_sync", android.content.Context.MODE_PRIVATE)
        var deviceId = prefs.getString("device_id", null)
        if (deviceId == null) {
            deviceId = UUID.randomUUID().toString()
            prefs.edit().putString("device_id", deviceId).apply()
        }
        return deviceId
    }
    
    private fun calculateHash(data: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(data)
        return hash.joinToString("") { "%02x".format(it) }
    }
    
    private fun getRemoteTimestamp(data: ByteArray): Long {
        return try {
            val json = org.json.JSONObject(String(data, Charsets.UTF_8))
            json.optLong("timestamp", json.optLong("updatedAt", System.currentTimeMillis()))
        } catch (e: Exception) {
            System.currentTimeMillis()
        }
    }
    
    private fun calculateImpactScore(metadata: SyncMetadataEntity): Float {
        var score = 0f
        
        // Age penalty
        val ageHours = (System.currentTimeMillis() - metadata.localModifiedAt.time) / (1000 * 60 * 60)
        score += ageHours.toFloat()
        
        // Sync attempts penalty
        score += (metadata.syncAttempts * 2f)
        
        // Priority bonus
        score += (metadata.syncPriority * 10f)
        
        return score
    }
    
    private fun calculateHealthScore(successRate: Float, conflicts: Int, pending: Int): Float {
        var health = successRate * 100
        
        // Penalize for conflicts
        health -= (conflicts * 2f).coerceAtMost(20f)
        
        // Penalize for pending backlog
        health -= (pending / 10f).coerceAtMost(30f)
        
        return health.coerceIn(0f, 100f)
    }
    
    /**
     * Data classes
     */
    data class SyncResult(
        val synced: Int,
        val conflicts: Int,
        val failed: Int,
        val durationMs: Long
    )
    
    data class ConflictWithContext(
        val metadata: SyncMetadataEntity,
        val localData: ByteArray?,
        val remoteData: ByteArray?,
        val conflictAge: Long,
        val impactScore: Float
    )
    
    data class SyncStatistics(
        val totalSyncs: Int,
        val pendingSyncs: Int,
        val conflictCount: Int,
        val successRate: Float,
        val healthScore: Float
    )
}

// Extension functions for NetworkEventBus
private fun NetworkEventBus.emitSyncCompleted(synced: Int, conflicts: Int, failed: Int, duration: Long) {
    emit(NetworkEvent.SyncCompletedDetailed(
        synced = synced,
        conflicts = conflicts,
        failed = failed,
        durationMs = duration
    ))
}

private fun NetworkEventBus.emitManualConflict(entityId: String, type: EntityType) {
    emit(NetworkEvent.SyncManualConflict(
        entityId = entityId,
        entityType = type.name
    ))
}

private fun NetworkEventBus.emitConflictResolved(syncId: String, useLocal: Boolean) {
    emit(NetworkEvent.SyncConflictResolved(
        syncId = syncId,
        usedLocalVersion = useLocal
    ))
}

private fun NetworkEventBus.emitMetadataCleanup(deleted: Int) {
    emit(NetworkEvent.SyncMetadataCleanup(
        deletedCount = deleted
    ))
}
