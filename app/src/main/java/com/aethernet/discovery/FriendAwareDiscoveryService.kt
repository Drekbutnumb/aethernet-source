package com.aethernet.discovery

import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.friends.service.FriendsService
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.FriendEvent
import com.aethernet.network.transport.FriendDiscoveryStatus
import com.aethernet.network.transport.TransportEvent
import com.aethernet.network.transport.TransportManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * FriendAwareDiscoveryService - Bridges transport layer discovery with friend system
 *
 * Responsibilities:
 * 1. Listen to transport PeerDiscovered events
 * 2. Enrich with friend status
 * 3. Emit friend-aware discovery events
 * 4. Update friend online status when peers connect/disconnect
 * 5. Trigger pending friend action delivery when friends come online
 */
@Singleton
class FriendAwareDiscoveryService @Inject constructor(
    private val transportManager: TransportManager,
    private val friendDao: FriendDao,
    private val friendsService: FriendsService,
    private val eventBus: NetworkEventBus
) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var observerJob: Job? = null

    // Discovered peers with their friend status
    private val _discoveredPeers = MutableStateFlow<Map<String, DiscoveredPeerInfo>>(emptyMap())
    val discoveredPeers: StateFlow<Map<String, DiscoveredPeerInfo>> = _discoveredPeers.asStateFlow()

    // Friend-only discovered peers
    val discoveredFriends: Flow<List<DiscoveredPeerInfo>> = _discoveredPeers.map { peers ->
        peers.values.filter { it.friendStatus == FriendDiscoveryStatus.FRIEND }
    }

    // Strangers (potential new friends)
    val discoveredStrangers: Flow<List<DiscoveredPeerInfo>> = _discoveredPeers.map { peers ->
        peers.values.filter { it.friendStatus == FriendDiscoveryStatus.STRANGER }
    }

    // Pending requests (can send friend request acceptance)
    val pendingIncoming: Flow<List<DiscoveredPeerInfo>> = _discoveredPeers.map { peers ->
        peers.values.filter { it.friendStatus == FriendDiscoveryStatus.PENDING_INCOMING }
    }

    /**
     * Start observing transport events
     */
    fun start() {
        if (observerJob != null) return

        observerJob = scope.launch {
            Timber.i("FriendAwareDiscoveryService started")

            // Listen to transport manager events
            transportManager.events.collect { event ->
                handleTransportEvent(event)
            }
        }
    }

    /**
     * Stop observing
     */
    fun stop() {
        observerJob?.cancel()
        observerJob = null
        Timber.i("FriendAwareDiscoveryService stopped")
    }

    private suspend fun handleTransportEvent(event: TransportEvent) {
        when (event) {
            is TransportEvent.PeerDiscovered -> {
                handlePeerDiscovered(event)
            }
            is TransportEvent.PeerLost -> {
                handlePeerLost(event.peerId)
            }
            is TransportEvent.Connected -> {
                handlePeerConnected(event.peerId)
            }
            is TransportEvent.Disconnected -> {
                handlePeerDisconnected(event.peerId)
            }
            else -> {}
        }
    }

    private suspend fun handlePeerDiscovered(event: TransportEvent.PeerDiscovered) {
        val peerId = event.peerId
        val friendStatus = event.friendStatus

        val peerInfo = DiscoveredPeerInfo(
            peerId = peerId,
            friendStatus = friendStatus,
            transportInfo = event.info,
            discoveredAt = System.currentTimeMillis(),
            isOnline = true
        )

        // Update discovered peers
        _discoveredPeers.update { current ->
            current + (peerId to peerInfo)
        }

        // Emit appropriate network event based on friend status
        when (friendStatus) {
            FriendDiscoveryStatus.FRIEND -> {
                Timber.i("✅ Friend discovered: $peerId")
                eventBus.emit(FriendEvent.FriendOnlineStatusChanged(peerId, true))

                // Update friend's online status in database
                friendDao.updateOnlineStatus(peerId, true, System.currentTimeMillis())

                // Trigger any pending friend actions (like confirmations)
                friendsService.onFriendCameOnline(peerId)
            }
            FriendDiscoveryStatus.PENDING_INCOMING -> {
                Timber.i("📨 Pending friend request sender discovered: $peerId")
            }
            FriendDiscoveryStatus.PENDING_OUTGOING -> {
                Timber.i("📤 Pending friend request recipient discovered: $peerId")
                // Retry sending the friend request
                friendsService.onFriendCameOnline(peerId)
            }
            FriendDiscoveryStatus.BLOCKED -> {
                Timber.w("🚫 Blocked user discovered (ignoring): $peerId")
            }
            FriendDiscoveryStatus.STRANGER -> {
                Timber.i("👤 Stranger discovered: $peerId")
            }
        }
    }

    private suspend fun handlePeerLost(peerId: String) {
        val existing = _discoveredPeers.value[peerId]

        _discoveredPeers.update { current ->
            current - peerId
        }

        // If they were a friend, update their online status
        if (existing?.friendStatus == FriendDiscoveryStatus.FRIEND) {
            Timber.i("Friend went offline: $peerId")
            eventBus.emit(FriendEvent.FriendOnlineStatusChanged(peerId, false))
            friendDao.updateOnlineStatus(peerId, false, System.currentTimeMillis())
        }
    }

    private suspend fun handlePeerConnected(peerId: String) {
        // Update online status
        _discoveredPeers.update { current ->
            current[peerId]?.let { peer ->
                current + (peerId to peer.copy(isOnline = true, lastSeenAt = System.currentTimeMillis()))
            } ?: current
        }

        val friendStatus = getFriendStatus(peerId)
        if (friendStatus == FriendDiscoveryStatus.FRIEND) {
            friendDao.updateOnlineStatus(peerId, true, System.currentTimeMillis())
        }
    }

    private suspend fun handlePeerDisconnected(peerId: String) {
        _discoveredPeers.update { current ->
            current[peerId]?.let { peer ->
                current + (peerId to peer.copy(isOnline = false, lastSeenAt = System.currentTimeMillis()))
            } ?: current
        }

        val friendStatus = getFriendStatus(peerId)
        if (friendStatus == FriendDiscoveryStatus.FRIEND) {
            friendDao.updateOnlineStatus(peerId, false, System.currentTimeMillis())
        }
    }

    /**
     * Get friend status for a peer
     */
    suspend fun getFriendStatus(peerId: String): FriendDiscoveryStatus {
        return try {
            val friend = friendDao.getFriend(peerId)
            when {
                friend == null -> FriendDiscoveryStatus.STRANGER
                friend.status == FriendshipStatus.ACCEPTED -> FriendDiscoveryStatus.FRIEND
                friend.status == FriendshipStatus.PENDING_INCOMING -> FriendDiscoveryStatus.PENDING_INCOMING
                friend.status == FriendshipStatus.PENDING_OUTGOING -> FriendDiscoveryStatus.PENDING_OUTGOING
                friend.status == FriendshipStatus.BLOCKED -> FriendDiscoveryStatus.BLOCKED
                else -> FriendDiscoveryStatus.STRANGER
            }
        } catch (e: Exception) {
            FriendDiscoveryStatus.STRANGER
        }
    }

    /**
     * Check if a discovered peer is a friend
     */
    fun isDiscoveredFriend(peerId: String): Boolean {
        return _discoveredPeers.value[peerId]?.friendStatus == FriendDiscoveryStatus.FRIEND
    }

    /**
     * Get all currently online friends
     */
    fun getOnlineFriends(): List<DiscoveredPeerInfo> {
        return _discoveredPeers.value.values.filter {
            it.friendStatus == FriendDiscoveryStatus.FRIEND && it.isOnline
        }
    }

    /**
     * Refresh friend status for all discovered peers
     * Call this after accepting/rejecting friend requests
     */
    suspend fun refreshFriendStatuses() {
        _discoveredPeers.update { current ->
            current.mapValues { (peerId, info) ->
                val newStatus = getFriendStatus(peerId)
                info.copy(friendStatus = newStatus)
            }
        }
    }
}

/**
 * Information about a discovered peer with friend status
 */
data class DiscoveredPeerInfo(
    val peerId: String,
    val friendStatus: FriendDiscoveryStatus,
    val transportInfo: Map<String, Any> = emptyMap(),
    val discoveredAt: Long = System.currentTimeMillis(),
    val lastSeenAt: Long = System.currentTimeMillis(),
    val isOnline: Boolean = true
) {
    val isFriend: Boolean get() = friendStatus == FriendDiscoveryStatus.FRIEND
    val isStranger: Boolean get() = friendStatus == FriendDiscoveryStatus.STRANGER
    val isPendingIncoming: Boolean get() = friendStatus == FriendDiscoveryStatus.PENDING_INCOMING
    val isPendingOutgoing: Boolean get() = friendStatus == FriendDiscoveryStatus.PENDING_OUTGOING
    val isBlocked: Boolean get() = friendStatus == FriendDiscoveryStatus.BLOCKED
}