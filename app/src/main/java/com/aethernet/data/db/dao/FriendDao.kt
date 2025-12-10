package com.aethernet.data.db.dao

import androidx.room.*
import com.aethernet.data.entities.FriendEntity
import com.aethernet.data.entities.FriendRequestEntity
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.data.entities.RequestDirection
import com.aethernet.data.entities.RequestStatus
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for Friend entities
 * Supports mutual-consent friendship protocol with offline-first design
 */
@Dao
interface FriendDao {
    
    // ==================== FRIEND QUERIES ====================
    
    @Query("SELECT * FROM friends WHERE oduserId = :userId")
    suspend fun getFriend(userId: String): FriendEntity?
    
    @Query("SELECT * FROM friends WHERE oduserId = :userId")
    fun observeFriend(userId: String): Flow<FriendEntity?>
    
    @Query("SELECT * FROM friends ORDER BY displayName ASC")
    fun getAllFriends(): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE status = :status ORDER BY displayName ASC")
    fun getFriendsByStatus(status: FriendshipStatus): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE status = 'ACCEPTED' ORDER BY displayName ASC")
    fun getAcceptedFriends(): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE status = 'ACCEPTED' ORDER BY displayName ASC")
    suspend fun getAcceptedFriendsList(): List<FriendEntity>
    
    @Query("SELECT * FROM friends WHERE status IN ('PENDING_OUTGOING', 'PENDING_INCOMING', 'PENDING_CONFIRM') ORDER BY createdAt DESC")
    fun getPendingFriends(): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE status = 'PENDING_INCOMING' ORDER BY createdAt DESC")
    fun getIncomingRequests(): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE status = 'PENDING_OUTGOING' ORDER BY createdAt DESC")
    fun getOutgoingRequests(): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE status = 'BLOCKED' ORDER BY displayName ASC")
    fun getBlockedFriends(): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE isOnline = 1 AND status = 'ACCEPTED' ORDER BY displayName ASC")
    fun getOnlineFriends(): Flow<List<FriendEntity>>
    
    @Query("SELECT * FROM friends WHERE isFavorite = 1 AND status = 'ACCEPTED' ORDER BY displayName ASC")
    fun getFavoriteFriends(): Flow<List<FriendEntity>>
    
    @Query("SELECT EXISTS(SELECT 1 FROM friends WHERE oduserId = :userId AND status = 'ACCEPTED')")
    suspend fun isFriend(userId: String): Boolean
    
    @Query("SELECT EXISTS(SELECT 1 FROM friends WHERE oduserId = :userId AND status = 'BLOCKED')")
    suspend fun isBlocked(userId: String): Boolean
    
    @Query("SELECT EXISTS(SELECT 1 FROM friends WHERE oduserId = :userId AND status IN ('PENDING_OUTGOING', 'PENDING_INCOMING', 'PENDING_CONFIRM'))")
    suspend fun isPending(userId: String): Boolean
    
    @Query("SELECT COUNT(*) FROM friends WHERE status = 'ACCEPTED'")
    suspend fun getAcceptedFriendsCount(): Int
    
    @Query("SELECT COUNT(*) FROM friends WHERE status = 'PENDING_INCOMING'")
    suspend fun getPendingIncomingCount(): Int
    
    // ==================== FRIEND MUTATIONS ====================
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFriend(friend: FriendEntity)
    
    @Update
    suspend fun updateFriend(friend: FriendEntity)
    
    @Query("UPDATE friends SET status = :status, acceptedAt = :acceptedAt WHERE oduserId = :userId")
    suspend fun updateFriendStatus(userId: String, status: FriendshipStatus, acceptedAt: Long?)
    
    @Query("UPDATE friends SET status = :status, confirmedAt = :confirmedAt, mutuallyVerified = 1 WHERE oduserId = :userId")
    suspend fun confirmFriendship(userId: String, status: FriendshipStatus, confirmedAt: Long)
    
    @Query("UPDATE friends SET isOnline = :isOnline, lastSeenAt = :lastSeen WHERE oduserId = :userId")
    suspend fun updateOnlineStatus(userId: String, isOnline: Boolean, lastSeen: Long)
    
    @Query("UPDATE friends SET isMuted = :muted WHERE oduserId = :userId")
    suspend fun setMuted(userId: String, muted: Boolean)
    
    @Query("UPDATE friends SET isFavorite = :favorite WHERE oduserId = :userId")
    suspend fun setFavorite(userId: String, favorite: Boolean)
    
    @Query("UPDATE friends SET trustScore = :score WHERE oduserId = :userId")
    suspend fun updateTrustScore(userId: String, score: Float)
    
    @Query("UPDATE friends SET status = 'BLOCKED' WHERE oduserId = :userId")
    suspend fun blockFriend(userId: String)
    
    @Query("UPDATE friends SET status = 'REMOVED' WHERE oduserId = :userId")
    suspend fun removeFriend(userId: String)
    
    @Query("DELETE FROM friends WHERE oduserId = :userId")
    suspend fun deleteFriend(userId: String)
    
    @Query("DELETE FROM friends WHERE status = 'REMOVED'")
    suspend fun purgeRemovedFriends()
    
    // ==================== REQUEST QUERIES ====================
    
    @Query("SELECT * FROM friend_requests WHERE requestId = :requestId")
    suspend fun getRequest(requestId: String): FriendRequestEntity?
    
    @Query("SELECT * FROM friend_requests WHERE fromUserId = :fromUserId AND toUserId = :toUserId")
    suspend fun getRequestByUsers(fromUserId: String, toUserId: String): FriendRequestEntity?
    
    @Query("SELECT * FROM friend_requests WHERE status = 'PENDING' AND expiresAt > :now ORDER BY createdAt DESC")
    suspend fun getPendingRequests(now: Long): List<FriendRequestEntity>
    
    @Query("SELECT * FROM friend_requests WHERE direction = :direction AND status = 'PENDING' AND expiresAt > :now ORDER BY createdAt DESC")
    fun getRequestsByDirection(direction: RequestDirection, now: Long): Flow<List<FriendRequestEntity>>
    
    @Query("SELECT * FROM friend_requests WHERE direction = 'INCOMING' AND status = 'PENDING' AND expiresAt > :now ORDER BY createdAt DESC")
    fun getPendingIncomingRequests(now: Long): Flow<List<FriendRequestEntity>>
    
    @Query("SELECT * FROM friend_requests WHERE direction = 'OUTGOING' AND status = 'PENDING' AND expiresAt > :now ORDER BY createdAt DESC")
    fun getPendingOutgoingRequests(now: Long): Flow<List<FriendRequestEntity>>
    
    // ==================== REQUEST MUTATIONS ====================
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRequest(request: FriendRequestEntity)
    
    @Query("UPDATE friend_requests SET status = :status, respondedAt = :respondedAt, responseSignature = :signature WHERE requestId = :requestId")
    suspend fun updateRequestStatus(requestId: String, status: RequestStatus, respondedAt: Long?, signature: String?)
    
    @Query("UPDATE friend_requests SET status = 'EXPIRED' WHERE expiresAt < :now AND status = 'PENDING'")
    suspend fun expireOldRequests(now: Long)
    
    @Query("DELETE FROM friend_requests WHERE requestId = :requestId")
    suspend fun deleteRequest(requestId: String)
    
    @Query("DELETE FROM friend_requests WHERE expiresAt < :threshold")
    suspend fun deleteExpiredRequests(threshold: Long)
    
    @Query("DELETE FROM friend_requests WHERE status IN ('EXPIRED', 'REJECTED', 'CANCELLED') AND createdAt < :threshold")
    suspend fun cleanupOldRequests(threshold: Long)
}
