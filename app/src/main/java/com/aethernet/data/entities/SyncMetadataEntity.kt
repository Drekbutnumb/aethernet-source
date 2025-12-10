package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.DateConverter
import java.util.Date



/**
 * Room entity for tracking synchronization metadata
 * Manages sync state for different data types across devices
 * Supports conflict resolution and offline-first architecture
 */
@Entity(
    tableName = "sync_metadata",
    indices = [
        Index(value = ["entityType", "entityId"], unique = true),
        Index(value = ["lastSyncTime"]),
        Index(value = ["needsSync"]),
        Index(value = ["syncStatus"])
    ]
)
@TypeConverters(DateConverter::class)
data class SyncMetadataEntity(
    /**
     * Unique sync record identifier
     */
    @PrimaryKey
    val syncId: String,
    
    /**
     * Type of entity being synced (peer, friend, message, route, file)
     */
    val entityType: String,
    
    /**
     * ID of the entity being synced
     */
    val entityId: String,
    
    /**
     * Current sync status
     */
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    
    /**
     * Last successful sync timestamp
     */
    val lastSyncTime: Date? = null,
    
    /**
     * Next scheduled sync time
     */
    val nextSyncTime: Date? = null,
    
    /**
     * Whether this entity needs sync
     */
    val needsSync: Boolean = true,
    
    /**
     * Sync version number for conflict resolution
     */
    val version: Long = 0L,
    
    /**
     * Local modification timestamp
     */
    val localModifiedAt: Date = Date(),
    
    /**
     * Remote modification timestamp
     */
    val remoteModifiedAt: Date? = null,
    
    /**
     * Hash of the entity data for comparison
     */
    val dataHash: String,
    
    /**
     * Device ID that last modified this entity
     */
    val lastModifiedBy: String,
    
    /**
     * Conflict resolution strategy
     */
    val conflictStrategy: ConflictStrategy = ConflictStrategy.LAST_WRITE_WINS,
    
    /**
     * Number of sync attempts
     */
    val syncAttempts: Int = 0,
    
    /**
     * Maximum sync attempts before giving up
     */
    val maxSyncAttempts: Int = 5,
    
    /**
     * Last sync error message
     */
    val lastError: String? = null,
    
    /**
     * Whether there's a sync conflict
     */
    val hasConflict: Boolean = false,
    
    /**
     * Conflicting data (JSON) for manual resolution
     */
    val conflictData: String? = null,
    
    /**
     * Priority for sync queue (higher = more important)
     */
    val syncPriority: Int = 5,
    
    /**
     * Sync direction (UPLOAD, DOWNLOAD, BIDIRECTIONAL)
     */
    val syncDirection: SyncDirection = SyncDirection.BIDIRECTIONAL,
    
    /**
     * Merkle tree node hash for efficient sync
     */
    val merkleHash: String? = null,
    
    /**
     * Parent merkle hash for tree traversal
     */
    val parentMerkleHash: String? = null,
    
    /**
     * Metadata for sync operation (JSON)
     */
    val metadata: String? = null,
    
    /**
     * Whether this is a deleted entity (for tombstone tracking)
     */
    val isDeleted: Boolean = false,
    
    /**
     * Deletion timestamp for cleanup
     */
    val deletedAt: Date? = null
) {
    /**
     * Check if sync can be retried
     */
    fun canRetrySync(): Boolean {
        return syncStatus == SyncStatus.FAILED && syncAttempts < maxSyncAttempts
    }
    
    /**
     * Check if entity is overdue for sync
     */
    fun isOverdueForSync(): Boolean {
        nextSyncTime?.let {
            return it.before(Date())
        }
        return needsSync
    }
    
    /**
     * Calculate next sync time based on exponential backoff
     */
    fun calculateNextSyncTime(): Date {
        val backoffMinutes = Math.pow(2.0, syncAttempts.toDouble()).toLong()
        return Date(System.currentTimeMillis() + (backoffMinutes * 60 * 1000))
    }
}

/**
 * Enum representing sync status
 */
enum class SyncStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CONFLICT,
    CANCELLED
}

/**
 * Enum representing conflict resolution strategies
 */
enum class ConflictStrategy {
    LAST_WRITE_WINS,
    FIRST_WRITE_WINS,
    LOCAL_WINS,
    REMOTE_WINS,
    MANUAL,
    MERGE,
    CUSTOM
}

/**
 * Enum representing sync direction
 */
enum class SyncDirection {
    UPLOAD,
    DOWNLOAD,
    BIDIRECTIONAL
}
