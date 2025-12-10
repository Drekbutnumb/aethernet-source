package com.aethernet.data.repository

import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.db.dao.PeerDao
import com.aethernet.data.db.dao.PendingFriendActionDao
import com.aethernet.data.entities.FriendEntity
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * FriendRepository - Business logic layer for friend management
 * 
 * Bridges FriendsService ↔ FriendDao
 * Handles sync, validation, and coordination
 */
@Singleton
class FriendRepository @Inject constructor(
    private val friendDao: FriendDao,
    private val pendingActionDao: PendingFriendActionDao,
    private val peerDao: PeerDao,
    private val syncManager: SyncManager,
    private val eventBus: NetworkEventBus,
    private val scope: CoroutineScope
) {
    
    // ==================== QUERIES ====================
    
    fun getAllFriends(): Flow<List<FriendEntity>> = friendDao.getAllFriends()
    
    fun getAcceptedFriends(): Flow<List<FriendEntity>> = friendDao.getAcceptedFriends()
    
    fun getPendingFriends(): Flow<List<FriendEntity>> = friendDao.getPendingFriends()
    
    fun getIncomingRequests(): Flow<List<FriendEntity>> = friendDao.getIncomingRequests()
    
    fun getOnlineFriends(): Flow<List<FriendEntity>> = friendDao.getOnlineFriends()
    
    suspend fun getFriend(userId: String): FriendEntity? = friendDao.getFriend(userId)
    
    suspend fun isFriend(userId: String): Boolean = friendDao.isFriend(userId)
    
    suspend fun isBlocked(userId: String): Boolean = friendDao.isBlocked(userId)
    
    // ==================== FRIEND MANAGEMENT ====================
    
    /**
     * Get active friends with enriched online status
     */
    fun getActiveFriendsWithStatus(): Flow<List<FriendWithStatus>> {
        return friendDao.getAcceptedFriends()
            .map { friends ->
                friends.map { friend ->
                    val peer = peerDao.getPeerById(friend.oduserId)
                    FriendWithStatus(
                        friend = friend,
                        isOnline = peer?.isOnline ?: friend.isOnline,
                        lastSeen = peer?.lastSeen?.time ?: friend.lastSeenAt,
                        isReachable = peer != null
                    )
                }
            }
    }
    
    /**
     * Update friend's online status
     */
    suspend fun updateOnlineStatus(userId: String, isOnline: Boolean) {
        try {
            friendDao.updateOnlineStatus(userId, isOnline, System.currentTimeMillis())
        } catch (e: Exception) {
            Timber.e(e, "Failed to update online status for $userId")
        }
    }
    
    /**
     * Batch update online statuses
     */
    suspend fun updateOnlineStatuses(statuses: Map<String, Boolean>) {
        try {
            val currentTime = System.currentTimeMillis()
            statuses.forEach { (userId, isOnline) ->
                friendDao.updateOnlineStatus(userId, isOnline, currentTime)
            }
            Timber.d("Updated ${statuses.size} friend statuses")
        } catch (e: Exception) {
            Timber.e(e, "Failed to update friend statuses")
        }
    }
    
    /**
     * Update friend's trust score
     */
    suspend fun updateTrustScore(userId: String, score: Float) {
        try {
            friendDao.updateTrustScore(userId, score.coerceIn(0f, 1f))
        } catch (e: Exception) {
            Timber.e(e, "Failed to update trust score for $userId")
        }
    }
    
    /**
     * Mute/unmute friend notifications
     */
    suspend fun setMuted(userId: String, muted: Boolean) {
        try {
            friendDao.setMuted(userId, muted)
        } catch (e: Exception) {
            Timber.e(e, "Failed to set mute for $userId")
        }
    }
    
    /**
     * Mark/unmark friend as favorite
     */
    suspend fun setFavorite(userId: String, favorite: Boolean) {
        try {
            friendDao.setFavorite(userId, favorite)
        } catch (e: Exception) {
            Timber.e(e, "Failed to set favorite for $userId")
        }
    }
    
    /**
     * Block a user
     */
    suspend fun blockUser(userId: String): Result<Unit> {
        return try {
            friendDao.blockFriend(userId)
            pendingActionDao.cancelActionsForPeer(userId)
            Timber.d("Blocked user: $userId")
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Failed to block user: $userId")
            Result.failure(e)
        }
    }
    
    /**
     * Remove friend relationship
     */
    suspend fun removeFriend(userId: String): Result<Unit> {
        return try {
            friendDao.removeFriend(userId)
            pendingActionDao.cancelActionsForPeer(userId)
            Timber.d("Friend removed: $userId")
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Failed to remove friend: $userId")
            Result.failure(e)
        }
    }
    
    // ==================== CLEANUP ====================
    
    /**
     * Cleanup old expired requests
     */
    suspend fun cleanupExpiredRequests(): Int {
        return try {
            val now = System.currentTimeMillis()
            friendDao.expireOldRequests(now)
            friendDao.deleteExpiredRequests(now - (30 * 24 * 60 * 60 * 1000L))
            Timber.d("Cleaned up expired requests")
            1
        } catch (e: Exception) {
            Timber.e(e, "Failed to cleanup expired requests")
            0
        }
    }
    
    /**
     * Cleanup completed pending actions
     */
    suspend fun cleanupCompletedActions() {
        try {
            val threshold = System.currentTimeMillis() - (7 * 24 * 60 * 60 * 1000L)
            pendingActionDao.cleanupCompleted(threshold)
            pendingActionDao.cleanupCancelled()
            Timber.d("Cleaned up completed actions")
        } catch (e: Exception) {
            Timber.e(e, "Failed to cleanup completed actions")
        }
    }
    
    /**
     * Data class for friend with enriched status
     */
    data class FriendWithStatus(
        val friend: FriendEntity,
        val isOnline: Boolean,
        val lastSeen: Long,
        val isReachable: Boolean
    )
}
