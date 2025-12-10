package com.aethernet.friends.service

import android.util.Base64
import com.aethernet.core.NodeIdentityManager
import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.db.dao.PendingFriendActionDao
import com.aethernet.data.entities.*
import com.aethernet.messaging.ApplicationMessageType
import com.aethernet.messaging.Message
import com.aethernet.messaging.reliability.ReliableMessengerImpl
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.FriendEvent
import com.aethernet.network.security.KeyManager
import com.aethernet.peer.PeerRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import timber.log.Timber
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject
import com.aethernet.network.connection.PeerInfo
import com.aethernet.network.connection.PeerCapability
import com.aethernet.network.connection.TrustLevel

/**
 * FriendsService - Complete mutual-consent friend system
 *
 * Protocol:
 * 1. Alice sends FRIEND_REQUEST to Bob
 * 2. Bob receives, verifies, stores as PENDING_INCOMING
 * 3. Bob accepts, sends FRIEND_ACCEPT to Alice
 * 4. Alice receives, updates to PENDING_CONFIRM, sends FRIEND_CONFIRM
 * 5. Both sides now ACCEPTED
 *
 * Offline-first: All actions queued in PendingFriendAction table
 */
@Singleton
class FriendsService @Inject constructor(
    private val friendDao: FriendDao,
    private val pendingActionDao: PendingFriendActionDao,
    private val reliableMessenger: ReliableMessengerImpl,
    private val keyManager: KeyManager,
    private val identityManager: NodeIdentityManager,
    private val connectionManager: ConnectionManager,
    private val peerRepository: PeerRepository,
    private val networkEventBus: NetworkEventBus
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val localUserId: String get() = identityManager.localNodeId
    // Friend events exposed as filtered view from NetworkEventBus
    // This maintains API compatibility while using single source of truth
    val friendEvents: Flow<FriendEvent> = networkEventBus.events
        .filterIsInstance<FriendEvent>()

    // ═══════════════════════════════════════════════════════════════
    // INITIALIZATION
    // ═══════════════════════════════════════════════════════════════

    fun initialize() {
        Timber.i("FriendsService initializing with localUserId=$localUserId")
        startPendingActionProcessor()
        observeNetworkEvents()
        startCleanupJob()
    }

    private fun observeNetworkEvents() {
        scope.launch {
            networkEventBus.events.collect { event ->
                when (event) {
                    is NetworkEvent.PeerConnected -> {
                        onPeerConnected(event.peerId)
                    }
                    is NetworkEvent.ConnectionLost -> {
                        onPeerDisconnected(event.peerId)
                    }
                    else -> {}
                }
            }
        }
    }

    private fun onPeerConnected(peerId: String) {
        scope.launch {
            // Update friend online status
            friendDao.updateOnlineStatus(peerId, true, System.currentTimeMillis())

            // Try to deliver any pending actions for this peer
            val pendingActions = pendingActionDao.getQueuedActionsForPeer(peerId)
            pendingActions.forEach { action ->
                trySendPendingAction(action)
            }
        }
    }

    private fun onPeerDisconnected(peerId: String) {
        scope.launch {
            friendDao.updateOnlineStatus(peerId, false, System.currentTimeMillis())
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // SEND FRIEND REQUEST
    // ═══════════════════════════════════════════════════════════════

    suspend fun sendFriendRequest(
        targetUserId: String,
        targetDisplayName: String,
        targetPublicKey: String
    ): Result<String> {
        return try {
            Timber.i("Sending friend request to $targetUserId")

            // Check if already friends or pending
            val existing = friendDao.getFriend(targetUserId)
            if (existing != null) {
                when (existing.status) {
                    FriendshipStatus.ACCEPTED -> return Result.failure(Exception("Already friends"))
                    FriendshipStatus.PENDING_OUTGOING -> return Result.failure(Exception("Request already sent"))
                    FriendshipStatus.PENDING_INCOMING -> {
                        // They sent us a request, auto-accept
                        return acceptFriendRequest(existing.requestId ?: "")
                            .map { existing.requestId ?: "" }
                    }
                    FriendshipStatus.BLOCKED -> return Result.failure(Exception("User is blocked"))
                    else -> {}
                }
            }

            val requestId = UUID.randomUUID().toString()
            val nonce = UUID.randomUUID().toString()
            val timestamp = System.currentTimeMillis()

            // Create signature payload
            val signaturePayload = "$requestId|$localUserId|$targetUserId|$nonce|$timestamp"
            val signature = keyManager.sign(signaturePayload.toByteArray())
            val signatureBase64 = Base64.encodeToString(signature, Base64.NO_WRAP)

            // Create friend record as PENDING_OUTGOING
            val friend = FriendEntity(
                oduserId = targetUserId,
                displayName = targetDisplayName,
                publicKey = targetPublicKey,
                status = FriendshipStatus.PENDING_OUTGOING,
                initiatedBy = localUserId,
                requestId = requestId,
                createdAt = timestamp
            )
            friendDao.insertFriend(friend)

            // Create request record
            val request = FriendRequestEntity(
                requestId = requestId,
                fromUserId = localUserId,
                fromPublicKey = getLocalPublicKeyBase64(),
                fromDisplayName = getLocalDisplayName(),
                toUserId = targetUserId,
                direction = RequestDirection.OUTGOING,
                signature = signatureBase64,
                nonce = nonce,
                createdAt = timestamp
            )
            friendDao.insertRequest(request)

            // Create payload for transmission
            val payload = createRequestPayload(request)

            // Queue for delivery
            val action = PendingFriendAction(
                targetUserId = targetUserId,
                targetPublicKey = targetPublicKey,
                targetDisplayName = targetDisplayName,
                actionType = FriendActionType.SEND_REQUEST,
                payload = payload,
                signature = signatureBase64
            )
            pendingActionDao.insertAction(action)

            // Try immediate delivery
            trySendPendingAction(action)

            // Emit network event
            networkEventBus.emit(FriendEvent.FriendRequestSent(targetUserId, targetDisplayName))

            Timber.i("Friend request queued: $requestId")
            Result.success(requestId)

        } catch (e: Exception) {
            Timber.e(e, "Failed to send friend request")
            Result.failure(e)
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // HANDLE INCOMING REQUEST
    // ═══════════════════════════════════════════════════════════════

    suspend fun handleIncomingRequest(fromPeerId: String, payload: ByteArray): Result<Unit> {
        return try {
            Timber.i("Handling incoming friend request from $fromPeerId")

            val json = JSONObject(String(payload.drop(1).toByteArray())) // Skip type byte
            val requestId = json.getString("requestId")
            val fromUserId = json.getString("fromUserId")
            val fromPublicKey = json.getString("fromPublicKey")
            val fromDisplayName = json.getString("fromDisplayName")
            val nonce = json.getString("nonce")
            val signature = json.getString("signature")
            val timestamp = json.getLong("timestamp")

            // Verify sender matches
            if (fromUserId != fromPeerId) {
                Timber.w("Sender mismatch: $fromUserId != $fromPeerId")
                return Result.failure(SecurityException("Sender ID mismatch"))
            }

            // Verify signature
            val signaturePayload = "$requestId|$fromUserId|$localUserId|$nonce|$timestamp"
            val signatureBytes = Base64.decode(signature, Base64.NO_WRAP)

            // Store their public key for verification
            keyManager.storePublicKey(fromPeerId, Base64.decode(fromPublicKey, Base64.NO_WRAP))

            if (!keyManager.verifySignature(signaturePayload.toByteArray(), signatureBytes, fromPeerId)) {
                Timber.w("Invalid signature on friend request")
                return Result.failure(SecurityException("Invalid request signature"))
            }

            // Check if already exists
            val existing = friendDao.getFriend(fromUserId)
            if (existing != null) {
                when (existing.status) {
                    FriendshipStatus.ACCEPTED -> {
                        Timber.w("Already friends with $fromUserId")
                        return Result.success(Unit)
                    }
                    FriendshipStatus.PENDING_OUTGOING -> {
                        // We also sent them a request - auto-accept both
                        Timber.i("Mutual request detected, auto-accepting")
                        return handleMutualRequest(existing, requestId, fromUserId, fromPublicKey, fromDisplayName)
                    }
                    FriendshipStatus.BLOCKED -> {
                        Timber.w("Blocked user $fromUserId sent request")
                        return Result.failure(Exception("User is blocked"))
                    }
                    else -> {}
                }
            }

            // Store friend as PENDING_INCOMING
            val friend = FriendEntity(
                oduserId = fromUserId,
                displayName = fromDisplayName,
                publicKey = fromPublicKey,
                status = FriendshipStatus.PENDING_INCOMING,
                initiatedBy = fromUserId,
                requestId = requestId,
                createdAt = System.currentTimeMillis()
            )
            friendDao.insertFriend(friend)

            // Store peer info for routing
            val peerInfo = PeerInfo(
                peerId = fromUserId,
                displayName = fromDisplayName,
                publicKey = Base64.decode(fromPublicKey, Base64.NO_WRAP),
                capabilities = setOf(PeerCapability.RELAY, PeerCapability.FILE_TRANSFER),
                trustLevel = TrustLevel.VERIFIED,
                lastSeen = System.currentTimeMillis()
            )
            peerRepository.put(peerInfo)

            // Store request
            val request = FriendRequestEntity(
                requestId = requestId,
                fromUserId = fromUserId,
                fromPublicKey = fromPublicKey,
                fromDisplayName = fromDisplayName,
                toUserId = localUserId,
                direction = RequestDirection.INCOMING,
                signature = signature,
                nonce = nonce,
                createdAt = timestamp
            )
            friendDao.insertRequest(request)

            // Emit network event
            networkEventBus.emit(FriendEvent.FriendRequestReceived(fromUserId, fromDisplayName, requestId))

            Timber.i("Friend request received and stored: $requestId")
            Result.success(Unit)

        } catch (e: Exception) {
            Timber.e(e, "Failed to handle incoming request")
            Result.failure(e)
        }
    }

    private suspend fun handleMutualRequest(
        existing: FriendEntity,
        theirRequestId: String,
        fromUserId: String,
        fromPublicKey: String,
        fromDisplayName: String
    ): Result<Unit> {
        // Both sent requests to each other - auto-complete friendship
        val now = System.currentTimeMillis()

        friendDao.confirmFriendship(fromUserId, FriendshipStatus.ACCEPTED, now)

        // Send accept for their request
        sendAcceptForRequest(theirRequestId, fromUserId)

        // Send confirm for our request
        sendConfirmation(fromUserId)

        // Emit network event for NodeMap trust integration
        val friend = friendDao.getFriend(fromUserId)
        networkEventBus.emit(FriendEvent.FriendAdded(fromUserId, friend?.displayName ?: "", "MUTUAL_REQUEST"))

        return Result.success(Unit)
    }

    // ═══════════════════════════════════════════════════════════════
    // ACCEPT FRIEND REQUEST
    // ═══════════════════════════════════════════════════════════════

    suspend fun acceptFriendRequest(requestId: String): Result<Unit> {
        return try {
            Timber.i("Accepting friend request: $requestId")

            val request = friendDao.getRequest(requestId)
                ?: return Result.failure(Exception("Request not found"))

            if (request.direction != RequestDirection.INCOMING) {
                return Result.failure(Exception("Cannot accept outgoing request"))
            }

            val now = System.currentTimeMillis()

            // Update friend status to PENDING_CONFIRM
            friendDao.updateFriendStatus(request.fromUserId, FriendshipStatus.PENDING_CONFIRM, now)

            // Update request status
            friendDao.updateRequestStatus(requestId, RequestStatus.ACCEPTED, now, null)

            // Send acceptance
            sendAcceptForRequest(requestId, request.fromUserId)

            networkEventBus.emit(FriendEvent.FriendRequestAccepted(request.fromUserId))

            Timber.i("Friend request accepted: $requestId")
            Result.success(Unit)

        } catch (e: Exception) {
            Timber.e(e, "Failed to accept friend request")
            Result.failure(e)
        }
    }

    private suspend fun sendAcceptForRequest(requestId: String, targetUserId: String) {
        val nonce = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val signaturePayload = "ACCEPT|$requestId|$localUserId|$targetUserId|$nonce|$timestamp"
        val signature = keyManager.sign(signaturePayload.toByteArray())
        val signatureBase64 = Base64.encodeToString(signature, Base64.NO_WRAP)

        val payload = JSONObject().apply {
            put("type", "FRIEND_ACCEPT")
            put("requestId", requestId)
            put("fromUserId", localUserId)
            put("fromPublicKey", getLocalPublicKeyBase64())
            put("fromDisplayName", getLocalDisplayName())
            put("nonce", nonce)
            put("timestamp", timestamp)
            put("signature", signatureBase64)
        }.toString()

        val action = PendingFriendAction(
            targetUserId = targetUserId,
            actionType = FriendActionType.SEND_ACCEPT,
            payload = payload,
            signature = signatureBase64
        )
        pendingActionDao.insertAction(action)
        trySendPendingAction(action)
    }

    // ═══════════════════════════════════════════════════════════════
    // HANDLE INCOMING ACCEPTANCE
    // ═══════════════════════════════════════════════════════════════

    suspend fun handleIncomingAcceptance(fromPeerId: String, payload: ByteArray): Result<Unit> {
        return try {
            Timber.i("Handling incoming acceptance from $fromPeerId")

            val json = JSONObject(String(payload.drop(1).toByteArray()))
            val requestId = json.getString("requestId")
            val nonce = json.getString("nonce")
            val timestamp = json.getLong("timestamp")
            val signature = json.getString("signature")

            // Verify signature
            val signaturePayload = "ACCEPT|$requestId|$fromPeerId|$localUserId|$nonce|$timestamp"
            val signatureBytes = Base64.decode(signature, Base64.NO_WRAP)

            if (!keyManager.verifySignature(signaturePayload.toByteArray(), signatureBytes, fromPeerId)) {
                return Result.failure(SecurityException("Invalid acceptance signature"))
            }

            // Find our outgoing request
            val friend = friendDao.getFriend(fromPeerId)
            if (friend == null || friend.status != FriendshipStatus.PENDING_OUTGOING) {
                Timber.w("Unexpected acceptance from $fromPeerId")
                return Result.failure(Exception("No pending request to this user"))
            }

            val now = System.currentTimeMillis()

            // Update to PENDING_CONFIRM then immediately to ACCEPTED
            friendDao.updateFriendStatus(fromPeerId, FriendshipStatus.PENDING_CONFIRM, now)

            // Send confirmation
            sendConfirmation(fromPeerId)

            // Finalize friendship
            friendDao.confirmFriendship(fromPeerId, FriendshipStatus.ACCEPTED, now)

            // Emit network event for NodeMap trust integration
            networkEventBus.emit(FriendEvent.FriendAdded(fromPeerId, friend.displayName, "ACCEPTED"))

            Timber.i("Friendship confirmed with $fromPeerId")
            Result.success(Unit)

        } catch (e: Exception) {
            Timber.e(e, "Failed to handle acceptance")
            Result.failure(e)
        }
    }

    private suspend fun sendConfirmation(targetUserId: String) {
        val nonce = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val signaturePayload = "CONFIRM|$localUserId|$targetUserId|$nonce|$timestamp"
        val signature = keyManager.sign(signaturePayload.toByteArray())
        val signatureBase64 = Base64.encodeToString(signature, Base64.NO_WRAP)

        val payload = JSONObject().apply {
            put("type", "FRIEND_CONFIRM")
            put("fromUserId", localUserId)
            put("nonce", nonce)
            put("timestamp", timestamp)
            put("signature", signatureBase64)
        }.toString()

        val action = PendingFriendAction(
            targetUserId = targetUserId,
            actionType = FriendActionType.SEND_CONFIRM,
            payload = payload,
            signature = signatureBase64
        )
        pendingActionDao.insertAction(action)
        trySendPendingAction(action)
    }

    // ═══════════════════════════════════════════════════════════════
    // HANDLE INCOMING CONFIRMATION
    // ═══════════════════════════════════════════════════════════════

    suspend fun handleIncomingConfirmation(fromPeerId: String, payload: ByteArray): Result<Unit> {
        return try {
            Timber.i("Handling incoming confirmation from $fromPeerId")

            val json = JSONObject(String(payload.drop(1).toByteArray()))
            val nonce = json.getString("nonce")
            val timestamp = json.getLong("timestamp")
            val signature = json.getString("signature")

            // Verify signature
            val signaturePayload = "CONFIRM|$fromPeerId|$localUserId|$nonce|$timestamp"
            val signatureBytes = Base64.decode(signature, Base64.NO_WRAP)

            if (!keyManager.verifySignature(signaturePayload.toByteArray(), signatureBytes, fromPeerId)) {
                return Result.failure(SecurityException("Invalid confirmation signature"))
            }

            val friend = friendDao.getFriend(fromPeerId)
            if (friend == null || friend.status != FriendshipStatus.PENDING_CONFIRM) {
                Timber.w("Unexpected confirmation from $fromPeerId")
                return Result.failure(Exception("Not in pending confirm state"))
            }

            // Finalize
            friendDao.confirmFriendship(fromPeerId, FriendshipStatus.ACCEPTED, System.currentTimeMillis())

            // Emit network event for NodeMap trust integration
            networkEventBus.emit(FriendEvent.FriendAdded(fromPeerId, friend.displayName, "CONFIRMED"))

            Timber.i("Friendship fully confirmed with $fromPeerId")
            Result.success(Unit)

        } catch (e: Exception) {
            Timber.e(e, "Failed to handle confirmation")
            Result.failure(e)
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // REJECT / REMOVE / BLOCK
    // ═══════════════════════════════════════════════════════════════

    suspend fun rejectFriendRequest(requestId: String): Result<Unit> {
        return try {
            val request = friendDao.getRequest(requestId)
                ?: return Result.failure(Exception("Request not found"))

            friendDao.updateRequestStatus(requestId, RequestStatus.REJECTED, System.currentTimeMillis(), null)
            friendDao.deleteFriend(request.fromUserId)

            networkEventBus.emit(FriendEvent.FriendRequestRejected(request.fromUserId))

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeFriend(userId: String): Result<Unit> {
        return try {
            friendDao.removeFriend(userId)
            pendingActionDao.cancelActionsForPeer(userId)

            networkEventBus.emit(FriendEvent.FriendRemoved(userId))

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun blockUser(userId: String): Result<Unit> {
        return try {
            friendDao.blockFriend(userId)
            pendingActionDao.cancelActionsForPeer(userId)

            networkEventBus.emit(FriendEvent.FriendBlocked(userId))

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // QUERIES
    // ═══════════════════════════════════════════════════════════════

    fun getAllFriends() = friendDao.getAllFriends()
    fun getAcceptedFriends() = friendDao.getAcceptedFriends()
    fun getPendingFriends() = friendDao.getPendingFriends()
    fun getIncomingRequests() = friendDao.getIncomingRequests()
    fun getOnlineFriends() = friendDao.getOnlineFriends()

    suspend fun isFriend(userId: String): Boolean = friendDao.isFriend(userId)
    suspend fun isBlocked(userId: String): Boolean = friendDao.isBlocked(userId)
    suspend fun getFriend(userId: String): FriendEntity? = friendDao.getFriend(userId)

    // ═══════════════════════════════════════════════════════════════
    // PENDING ACTION PROCESSOR
    // ═══════════════════════════════════════════════════════════════

    private fun startPendingActionProcessor() {
        scope.launch {
            while (isActive) {
                delay(5000) // Check every 5 seconds

                val readyActions = pendingActionDao.getActionsReadyForRetry(System.currentTimeMillis(), 5)
                readyActions.forEach { action ->
                    trySendPendingAction(action)
                }
            }
        }
    }

    private suspend fun trySendPendingAction(action: PendingFriendAction) {
        if (action.status != PendingActionStatus.QUEUED) return

        try {
            pendingActionDao.markInProgress(action.actionId, System.currentTimeMillis())

            val messageType = when (action.actionType) {
                FriendActionType.SEND_REQUEST -> ApplicationMessageType.FRIEND_REQUEST
                FriendActionType.SEND_ACCEPT -> ApplicationMessageType.FRIEND_ACCEPT
                FriendActionType.SEND_CONFIRM -> ApplicationMessageType.FRIEND_CONFIRM
                else -> ApplicationMessageType.CONTROL
            }

            // Add type byte prefix
            val typeByte = when (action.actionType) {
                FriendActionType.SEND_REQUEST -> 0x01.toByte()
                FriendActionType.SEND_ACCEPT -> 0x02.toByte()
                FriendActionType.SEND_CONFIRM -> 0x03.toByte()
                else -> 0x00.toByte()
            }

            val payloadWithType = byteArrayOf(typeByte) + action.payload.toByteArray()

            val message = Message(
                senderPeerId = localUserId,
                recipientPeerId = action.targetUserId,
                content = payloadWithType,
                type = messageType,
                requiresAck = true
            )

            val sent = reliableMessenger.sendFriendMessage(message)

            if (sent) {
                pendingActionDao.markCompleted(action.actionId, System.currentTimeMillis())
                Timber.i("Pending action completed: ${action.actionType} to ${action.targetUserId}")
            } else {
                val nextRetry = action.calculateNextRetryTime()
                pendingActionDao.recordRetryFailure(action.actionId, nextRetry, "Send failed", System.currentTimeMillis())
                Timber.w("Pending action retry scheduled: ${action.actionType} to ${action.targetUserId}")
            }

        } catch (e: Exception) {
            Timber.e(e, "Failed to send pending action")
            val nextRetry = action.calculateNextRetryTime()
            pendingActionDao.recordRetryFailure(action.actionId, nextRetry, e.message, System.currentTimeMillis())
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // HELPERS
    // ═══════════════════════════════════════════════════════════════

    private fun createRequestPayload(request: FriendRequestEntity): String {
        return JSONObject().apply {
            put("type", "FRIEND_REQUEST")
            put("requestId", request.requestId)
            put("fromUserId", request.fromUserId)
            put("fromPublicKey", request.fromPublicKey)
            put("fromDisplayName", request.fromDisplayName)
            put("toUserId", request.toUserId)
            put("nonce", request.nonce)
            put("timestamp", request.createdAt)
            put("signature", request.signature)
        }.toString()
    }

    private fun getLocalPublicKeyBase64(): String {
        val keyPair = keyManager.getIdentityKeyPair()
        return if (keyPair != null) {
            Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        } else {
            ""
        }
    }

    private fun getLocalDisplayName(): String {
        return "User-${localUserId.takeLast(6)}"
    }

    private fun startCleanupJob() {
        scope.launch {
            while (isActive) {
                delay(3600000) // Every hour

                val now = System.currentTimeMillis()
                friendDao.expireOldRequests(now)
                friendDao.deleteExpiredRequests(now - (30 * 24 * 60 * 60 * 1000L)) // Delete 30+ day old
                pendingActionDao.cleanupCompleted(now - (7 * 24 * 60 * 60 * 1000L)) // Cleanup 7+ day old completed
            }
        }
    }

    /**
     * Called when a friend/pending-friend peer comes online
     * Triggers delivery of any queued pending actions
     */
    suspend fun onFriendCameOnline(peerId: String) {
        Timber.d("Friend came online: $peerId - checking for pending actions")

        // Get any queued actions for this peer
        val pendingActions = pendingActionDao.getQueuedActionsForPeer(peerId)

        if (pendingActions.isNotEmpty()) {
            Timber.i("Found ${pendingActions.size} pending actions for $peerId - attempting delivery")

            for (action in pendingActions) {
                trySendPendingAction(action)
            }
        }

        // Update friend's online status
        friendDao.updateOnlineStatus(peerId, true, System.currentTimeMillis())
    }

    fun shutdown() {
        scope.cancel()
    }
}

// ═══════════════════════════════════════════════════════════════
// FRIEND EVENTS
// ═══════════════════════════════════════════════════════════════