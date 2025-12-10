package com.aethernet.data.db.dao

import androidx.room.*
import com.aethernet.data.entities.FriendActionType
import com.aethernet.data.entities.PendingActionStatus
import com.aethernet.data.entities.PendingFriendAction
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for PendingFriendAction entities
 * Manages offline queue for friend operations
 */
@Dao
interface PendingFriendActionDao {
    
    // ==================== QUERIES ====================
    
    @Query("SELECT * FROM pending_friend_actions WHERE actionId = :actionId")
    suspend fun getAction(actionId: String): PendingFriendAction?
    
    @Query("SELECT * FROM pending_friend_actions WHERE status = 'QUEUED' ORDER BY createdAt ASC")
    fun getQueuedActions(): Flow<List<PendingFriendAction>>
    
    @Query("SELECT * FROM pending_friend_actions WHERE status = 'QUEUED' ORDER BY createdAt ASC")
    suspend fun getQueuedActionsList(): List<PendingFriendAction>
    
    @Query("SELECT * FROM pending_friend_actions WHERE status = 'QUEUED' AND nextRetryAt <= :now ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getActionsReadyForRetry(now: Long, limit: Int = 10): List<PendingFriendAction>
    
    @Query("SELECT * FROM pending_friend_actions WHERE targetUserId = :targetUserId AND status = 'QUEUED' ORDER BY createdAt ASC")
    suspend fun getQueuedActionsForPeer(targetUserId: String): List<PendingFriendAction>
    
    @Query("SELECT * FROM pending_friend_actions WHERE targetUserId = :targetUserId AND actionType = :actionType AND status = 'QUEUED'")
    suspend fun getQueuedAction(targetUserId: String, actionType: FriendActionType): PendingFriendAction?
    
    @Query("SELECT * FROM pending_friend_actions WHERE actionType = :actionType AND status = 'QUEUED' ORDER BY createdAt ASC")
    suspend fun getQueuedActionsByType(actionType: FriendActionType): List<PendingFriendAction>
    
    @Query("SELECT COUNT(*) FROM pending_friend_actions WHERE status = 'QUEUED'")
    suspend fun getQueuedCount(): Int
    
    @Query("SELECT COUNT(*) FROM pending_friend_actions WHERE status = 'FAILED'")
    suspend fun getFailedCount(): Int
    
    @Query("SELECT EXISTS(SELECT 1 FROM pending_friend_actions WHERE targetUserId = :targetUserId AND actionType = :actionType AND status = 'QUEUED')")
    suspend fun hasQueuedAction(targetUserId: String, actionType: FriendActionType): Boolean
    
    // ==================== MUTATIONS ====================
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAction(action: PendingFriendAction)
    
    @Update
    suspend fun updateAction(action: PendingFriendAction)
    
    @Query("UPDATE pending_friend_actions SET status = :status, completedAt = :completedAt WHERE actionId = :actionId")
    suspend fun updateStatus(actionId: String, status: PendingActionStatus, completedAt: Long?)
    
    @Query("UPDATE pending_friend_actions SET status = 'IN_PROGRESS', lastAttemptAt = :now WHERE actionId = :actionId")
    suspend fun markInProgress(actionId: String, now: Long)
    
    @Query("UPDATE pending_friend_actions SET status = 'QUEUED', retryCount = retryCount + 1, nextRetryAt = :nextRetry, lastError = :error, lastAttemptAt = :now WHERE actionId = :actionId")
    suspend fun recordRetryFailure(actionId: String, nextRetry: Long, error: String?, now: Long)
    
    @Query("UPDATE pending_friend_actions SET status = 'COMPLETED', completedAt = :completedAt WHERE actionId = :actionId")
    suspend fun markCompleted(actionId: String, completedAt: Long)
    
    @Query("UPDATE pending_friend_actions SET status = 'FAILED', lastError = :error WHERE actionId = :actionId")
    suspend fun markFailed(actionId: String, error: String)
    
    @Query("UPDATE pending_friend_actions SET status = 'CANCELLED' WHERE actionId = :actionId")
    suspend fun cancelAction(actionId: String)
    
    @Query("UPDATE pending_friend_actions SET status = 'CANCELLED' WHERE targetUserId = :targetUserId AND status = 'QUEUED'")
    suspend fun cancelActionsForPeer(targetUserId: String)
    
    @Query("DELETE FROM pending_friend_actions WHERE actionId = :actionId")
    suspend fun deleteAction(actionId: String)
    
    @Query("DELETE FROM pending_friend_actions WHERE status = 'COMPLETED' AND completedAt < :threshold")
    suspend fun cleanupCompleted(threshold: Long)
    
    @Query("DELETE FROM pending_friend_actions WHERE status = 'CANCELLED'")
    suspend fun cleanupCancelled()
    
    @Query("DELETE FROM pending_friend_actions WHERE status = 'FAILED' AND retryCount >= maxRetries")
    suspend fun cleanupExhaustedRetries()
}
