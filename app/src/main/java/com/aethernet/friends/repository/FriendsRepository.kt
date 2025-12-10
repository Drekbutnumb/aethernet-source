package com.aethernet.friends.repository

import com.aethernet.data.entities.FriendEntity
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.discovery.DiscoveredPeerInfo
import com.aethernet.discovery.FriendAwareDiscoveryService
import com.aethernet.friends.service.FriendsService
import com.aethernet.network.orchestrator.FriendEvent
import com.aethernet.network.transport.FriendDiscoveryStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * FRIENDS REPOSITORY (UI Layer)
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * UI-friendly repository that combines:
 * - FriendsService (database operations, friend protocol)
 * - FriendAwareDiscoveryService (real-time discovery)
 *
 * This is separate from data.repository.FriendRepository which handles
 * lower-level database operations. This repository provides UI models
 * and convenience methods for ViewModels.
 */
@Singleton
class FriendsRepository @Inject constructor(
    private val friendsService: FriendsService,
    private val discoveryService: FriendAwareDiscoveryService
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // ═══════════════════════════════════════════════════════════════
    // FRIEND STREAMS
    // ═══════════════════════════════════════════════════════════════

    /**
     * All accepted friends as UI models
     */
    val acceptedFriends: Flow<List<FriendUiModel>> = friendsService.getAcceptedFriends()
        .map { entities -> entities.map { it.toUiModel() } }

    /**
     * Online friends only
     */
    val onlineFriends: Flow<List<FriendUiModel>> = friendsService.getOnlineFriends()
        .map { entities -> entities.map { it.toUiModel() } }

    /**
     * Pending incoming requests (they want to be our friend)
     */
    val incomingRequests: Flow<List<FriendRequestUiModel>> = friendsService.getIncomingRequests()
        .map { entities -> entities.map { it.toRequestUiModel() } }

    /**
     * Pending outgoing requests (we want to be their friend)
     */
    val outgoingRequests: Flow<List<FriendRequestUiModel>> = friendsService.getPendingFriends()
        .filterMap { entities ->
            entities.filter { it.status == FriendshipStatus.PENDING_OUTGOING }
                .map { it.toRequestUiModel() }
        }

    /**
     * All pending (incoming + outgoing)
     */
    val allPendingRequests: Flow<List<FriendRequestUiModel>> = friendsService.getPendingFriends()
        .map { entities -> entities.map { it.toRequestUiModel() } }

    /**
     * Friend events for snackbars/notifications
     */
    val friendEvents: Flow<FriendEventUi> = friendsService.friendEvents
        .map { event ->
            when (event) {
                is FriendEvent.FriendRequestReceived -> FriendEventUi.RequestReceived(event.fromUserId)
                is FriendEvent.FriendRequestAccepted -> FriendEventUi.RequestAccepted(event.userId)
                is FriendEvent.FriendAdded -> FriendEventUi.FriendshipConfirmed(event.userId)
                is FriendEvent.FriendRemoved -> FriendEventUi.FriendRemoved(event.userId)
                is FriendEvent.FriendOnlineStatusChanged -> FriendEventUi.OnlineStatusChanged(event.userId, event.isOnline)
                else -> FriendEventUi.Unknown
            }
        }

    // ═══════════════════════════════════════════════════════════════
    // DISCOVERY STREAMS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Discovered strangers (not friends, not blocked)
     */
    val discoveredStrangers: Flow<List<DiscoveredPeerUiModel>> = discoveryService.discoveredStrangers
        .map { peers -> peers.map { it.toUiModel() } }

    /**
     * Discovered friends that are currently online
     */
    val discoveredFriends: Flow<List<DiscoveredPeerUiModel>> = discoveryService.discoveredFriends
        .map { peers -> peers.map { it.toUiModel() } }

    /**
     * All discovered peers
     */
    val allDiscoveredPeers: Flow<List<DiscoveredPeerUiModel>> = discoveryService.discoveredPeers
        .map { peersMap -> peersMap.values.map { it.toUiModel() } }

    // ═══════════════════════════════════════════════════════════════
    // ACTIONS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Send a friend request to a discovered peer
     */
    suspend fun sendFriendRequest(
        peerId: String,
        displayName: String,
        publicKey: String
    ): FriendActionResult {
        return try {
            val result = friendsService.sendFriendRequest(peerId, displayName, publicKey)
            result.fold(
                onSuccess = { requestId ->
                    Timber.i("Friend request sent: $requestId")
                    FriendActionResult.Success("Friend request sent to $displayName")
                },
                onFailure = { error ->
                    Timber.e(error, "Failed to send friend request")
                    FriendActionResult.Error(error.message ?: "Failed to send request")
                }
            )
        } catch (e: Exception) {
            Timber.e(e, "Exception sending friend request")
            FriendActionResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Accept an incoming friend request
     */
    suspend fun acceptFriendRequest(requestId: String): FriendActionResult {
        return try {
            val result = friendsService.acceptFriendRequest(requestId)
            result.fold(
                onSuccess = {
                    Timber.i("Friend request accepted: $requestId")
                    FriendActionResult.Success("Friend request accepted!")
                },
                onFailure = { error ->
                    Timber.e(error, "Failed to accept friend request")
                    FriendActionResult.Error(error.message ?: "Failed to accept request")
                }
            )
        } catch (e: Exception) {
            Timber.e(e, "Exception accepting friend request")
            FriendActionResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Reject an incoming friend request
     */
    suspend fun rejectFriendRequest(requestId: String): FriendActionResult {
        return try {
            val result = friendsService.rejectFriendRequest(requestId)
            result.fold(
                onSuccess = {
                    Timber.i("Friend request rejected: $requestId")
                    FriendActionResult.Success("Request rejected")
                },
                onFailure = { error ->
                    Timber.e(error, "Failed to reject friend request")
                    FriendActionResult.Error(error.message ?: "Failed to reject request")
                }
            )
        } catch (e: Exception) {
            Timber.e(e, "Exception rejecting friend request")
            FriendActionResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Cancel an outgoing friend request
     */
    suspend fun cancelFriendRequest(requestId: String): FriendActionResult {
        return rejectFriendRequest(requestId) // Same operation
    }

    /**
     * Remove an existing friend
     */
    suspend fun removeFriend(userId: String): FriendActionResult {
        return try {
            val result = friendsService.removeFriend(userId)
            result.fold(
                onSuccess = {
                    Timber.i("Friend removed: $userId")
                    FriendActionResult.Success("Friend removed")
                },
                onFailure = { error ->
                    Timber.e(error, "Failed to remove friend")
                    FriendActionResult.Error(error.message ?: "Failed to remove friend")
                }
            )
        } catch (e: Exception) {
            Timber.e(e, "Exception removing friend")
            FriendActionResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Block a user
     */
    suspend fun blockUser(userId: String): FriendActionResult {
        return try {
            val result = friendsService.blockUser(userId)
            result.fold(
                onSuccess = {
                    Timber.i("User blocked: $userId")
                    FriendActionResult.Success("User blocked")
                },
                onFailure = { error ->
                    Timber.e(error, "Failed to block user")
                    FriendActionResult.Error(error.message ?: "Failed to block user")
                }
            )
        } catch (e: Exception) {
            Timber.e(e, "Exception blocking user")
            FriendActionResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Unblock a user
     */
    suspend fun unblockUser(userId: String): FriendActionResult {
        return try {
            val result = friendsService.removeFriend(userId) // Remove blocked record
            result.fold(
                onSuccess = {
                    Timber.i("User unblocked: $userId")
                    FriendActionResult.Success("User unblocked")
                },
                onFailure = { error ->
                    Timber.e(error, "Failed to unblock user")
                    FriendActionResult.Error(error.message ?: "Failed to unblock user")
                }
            )
        } catch (e: Exception) {
            Timber.e(e, "Exception unblocking user")
            FriendActionResult.Error(e.message ?: "Unknown error")
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // QUERIES
    // ═══════════════════════════════════════════════════════════════

    /**
     * Get a specific friend by ID
     */
    suspend fun getFriend(userId: String): FriendUiModel? {
        return friendsService.getFriend(userId)?.toUiModel()
    }

    /**
     * Check if user is a friend
     */
    suspend fun isFriend(userId: String): Boolean {
        return friendsService.isFriend(userId)
    }

    /**
     * Check if user is blocked
     */
    suspend fun isBlocked(userId: String): Boolean {
        return friendsService.isBlocked(userId)
    }

    /**
     * Get relationship status with a user
     */
    suspend fun getRelationship(userId: String): FriendRelationship {
        val friend = friendsService.getFriend(userId)
        return when (friend?.status) {
            null -> FriendRelationship.STRANGER
            FriendshipStatus.ACCEPTED -> FriendRelationship.FRIEND
            FriendshipStatus.PENDING_OUTGOING -> FriendRelationship.PENDING_SENT
            FriendshipStatus.PENDING_INCOMING -> FriendRelationship.PENDING_RECEIVED
            FriendshipStatus.PENDING_CONFIRM -> FriendRelationship.PENDING_SENT
            FriendshipStatus.BLOCKED -> FriendRelationship.BLOCKED
            FriendshipStatus.REMOVED -> FriendRelationship.STRANGER
        }
    }

    /**
     * Refresh discovery status for all peers
     */
    suspend fun refreshDiscoveryStatuses() {
        discoveryService.refreshFriendStatuses()
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// UI MODELS
// ═══════════════════════════════════════════════════════════════════════════════

data class FriendUiModel(
    val id: String,
    val displayName: String,
    val isOnline: Boolean,
    val lastSeenAt: Long,
    val friendSince: Long?,
    val trustScore: Float,
    val isFavorite: Boolean,
    val isMuted: Boolean
)

data class FriendRequestUiModel(
    val requestId: String,
    val userId: String,
    val displayName: String,
    val isIncoming: Boolean,
    val timestamp: Long
)

data class DiscoveredPeerUiModel(
    val peerId: String,
    val displayName: String,
    val friendStatus: FriendDiscoveryStatus,
    val isOnline: Boolean,
    val transportInfo: Map<String, Any>,
    val discoveredAt: Long
) {
    val isFriend: Boolean get() = friendStatus == FriendDiscoveryStatus.FRIEND
    val isStranger: Boolean get() = friendStatus == FriendDiscoveryStatus.STRANGER
    val isPendingIncoming: Boolean get() = friendStatus == FriendDiscoveryStatus.PENDING_INCOMING
    val isPendingOutgoing: Boolean get() = friendStatus == FriendDiscoveryStatus.PENDING_OUTGOING
    val isBlocked: Boolean get() = friendStatus == FriendDiscoveryStatus.BLOCKED
}

enum class FriendRelationship {
    STRANGER,
    FRIEND,
    PENDING_SENT,
    PENDING_RECEIVED,
    BLOCKED
}

sealed class FriendActionResult {
    data class Success(val message: String) : FriendActionResult()
    data class Error(val message: String) : FriendActionResult()
}

sealed class FriendEventUi {
    data class RequestReceived(val fromUserId: String) : FriendEventUi()
    data class RequestAccepted(val byUserId: String) : FriendEventUi()
    data class FriendshipConfirmed(val withUserId: String) : FriendEventUi()
    data class FriendRemoved(val userId: String) : FriendEventUi()
    data class OnlineStatusChanged(val userId: String, val isOnline: Boolean) : FriendEventUi()
    object Unknown : FriendEventUi()
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONVERSION EXTENSIONS
// ═══════════════════════════════════════════════════════════════════════════════

private fun FriendEntity.toUiModel() = FriendUiModel(
    id = oduserId,
    displayName = displayName,
    isOnline = isOnline,
    lastSeenAt = lastSeenAt,
    friendSince = confirmedAt ?: acceptedAt,
    trustScore = trustScore,
    isFavorite = isFavorite,
    isMuted = isMuted
)

private fun FriendEntity.toRequestUiModel() = FriendRequestUiModel(
    requestId = requestId ?: oduserId,
    userId = oduserId,
    displayName = displayName,
    isIncoming = status == FriendshipStatus.PENDING_INCOMING,
    timestamp = createdAt
)

private fun DiscoveredPeerInfo.toUiModel() = DiscoveredPeerUiModel(
    peerId = peerId,
    displayName = "Node-${peerId.takeLast(4)}",
    friendStatus = friendStatus,
    isOnline = isOnline,
    transportInfo = transportInfo,
    discoveredAt = discoveredAt
)

// ═══════════════════════════════════════════════════════════════════════════════
// HELPER EXTENSIONS
// ═══════════════════════════════════════════════════════════════════════════════

private fun <T, R> Flow<T>.filterMap(transform: (T) -> R): Flow<R> = map(transform)
