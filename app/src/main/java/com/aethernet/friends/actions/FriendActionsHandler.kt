package com.aethernet.friends.actions

import com.aethernet.friends.repository.FriendsRepository
import com.aethernet.friends.repository.FriendActionResult
import com.aethernet.friends.repository.FriendRelationship
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * FRIEND ACTIONS HANDLER
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Centralized handler for all friend-related actions across the app.
 * Provides:
 * - Unified action handling
 * - Global event emission for snackbars/notifications
 * - Action state tracking (loading, success, error)
 * - Relationship-aware action validation
 */
@Singleton
class FriendActionsHandler @Inject constructor(
    private val friendsRepository: FriendsRepository
) {
    // ═══════════════════════════════════════════════════════════════
    // STATE
    // ═══════════════════════════════════════════════════════════════

    private val _actionState = MutableStateFlow<FriendActionState>(FriendActionState.Idle)
    val actionState: StateFlow<FriendActionState> = _actionState.asStateFlow()

    private val _events = MutableSharedFlow<FriendActionEvent>(extraBufferCapacity = 10)
    val events: SharedFlow<FriendActionEvent> = _events.asSharedFlow()

    // Track pending actions to prevent duplicates
    private val pendingActions = mutableSetOf<String>()

    // ═══════════════════════════════════════════════════════════════
    // FRIEND REQUEST ACTIONS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Send a friend request to a user
     */
    suspend fun sendFriendRequest(
        peerId: String,
        displayName: String,
        publicKey: String = ""
    ): FriendActionResult {
        val actionKey = "send_$peerId"
        if (!startAction(actionKey)) {
            return FriendActionResult.Error("Action already in progress")
        }

        _actionState.value = FriendActionState.Loading(FriendActionType.SEND_REQUEST, peerId)

        return try {
            // Validate - can't send request if already friends or blocked
            val relationship = friendsRepository.getRelationship(peerId)
            when (relationship) {
                FriendRelationship.FRIEND -> {
                    val error = "Already friends with this user"
                    emitError(error)
                    FriendActionResult.Error(error)
                }
                FriendRelationship.BLOCKED -> {
                    val error = "Cannot send request to blocked user"
                    emitError(error)
                    FriendActionResult.Error(error)
                }
                FriendRelationship.PENDING_SENT -> {
                    val error = "Request already sent"
                    emitError(error)
                    FriendActionResult.Error(error)
                }
                FriendRelationship.PENDING_RECEIVED -> {
                    // They already sent us a request, auto-accept
                    acceptFriendRequest(peerId, peerId) // requestId = peerId as fallback
                }
                else -> {
                    val result = friendsRepository.sendFriendRequest(peerId, displayName, publicKey)
                    handleResult(result, FriendActionType.SEND_REQUEST, peerId, displayName)
                    result
                }
            }
        } finally {
            endAction(actionKey)
            _actionState.value = FriendActionState.Idle
        }
    }

    /**
     * Accept an incoming friend request
     */
    suspend fun acceptFriendRequest(
        requestId: String,
        userId: String? = null
    ): FriendActionResult {
        val actionKey = "accept_$requestId"
        if (!startAction(actionKey)) {
            return FriendActionResult.Error("Action already in progress")
        }

        _actionState.value = FriendActionState.Loading(FriendActionType.ACCEPT_REQUEST, requestId)

        return try {
            val result = friendsRepository.acceptFriendRequest(requestId)
            handleResult(result, FriendActionType.ACCEPT_REQUEST, userId ?: requestId)
            result
        } finally {
            endAction(actionKey)
            _actionState.value = FriendActionState.Idle
        }
    }

    /**
     * Reject an incoming friend request
     */
    suspend fun rejectFriendRequest(
        requestId: String,
        userId: String? = null
    ): FriendActionResult {
        val actionKey = "reject_$requestId"
        if (!startAction(actionKey)) {
            return FriendActionResult.Error("Action already in progress")
        }

        _actionState.value = FriendActionState.Loading(FriendActionType.REJECT_REQUEST, requestId)

        return try {
            val result = friendsRepository.rejectFriendRequest(requestId)
            handleResult(result, FriendActionType.REJECT_REQUEST, userId ?: requestId)
            result
        } finally {
            endAction(actionKey)
            _actionState.value = FriendActionState.Idle
        }
    }

    /**
     * Cancel an outgoing friend request
     */
    suspend fun cancelFriendRequest(
        requestId: String,
        userId: String? = null
    ): FriendActionResult {
        val actionKey = "cancel_$requestId"
        if (!startAction(actionKey)) {
            return FriendActionResult.Error("Action already in progress")
        }

        _actionState.value = FriendActionState.Loading(FriendActionType.CANCEL_REQUEST, requestId)

        return try {
            val result = friendsRepository.cancelFriendRequest(requestId)
            handleResult(result, FriendActionType.CANCEL_REQUEST, userId ?: requestId)
            result
        } finally {
            endAction(actionKey)
            _actionState.value = FriendActionState.Idle
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // FRIEND MANAGEMENT ACTIONS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Remove an existing friend
     */
    suspend fun removeFriend(userId: String): FriendActionResult {
        val actionKey = "remove_$userId"
        if (!startAction(actionKey)) {
            return FriendActionResult.Error("Action already in progress")
        }

        _actionState.value = FriendActionState.Loading(FriendActionType.REMOVE_FRIEND, userId)

        return try {
            val result = friendsRepository.removeFriend(userId)
            handleResult(result, FriendActionType.REMOVE_FRIEND, userId)
            result
        } finally {
            endAction(actionKey)
            _actionState.value = FriendActionState.Idle
        }
    }

    /**
     * Block a user
     */
    suspend fun blockUser(userId: String): FriendActionResult {
        val actionKey = "block_$userId"
        if (!startAction(actionKey)) {
            return FriendActionResult.Error("Action already in progress")
        }

        _actionState.value = FriendActionState.Loading(FriendActionType.BLOCK_USER, userId)

        return try {
            val result = friendsRepository.blockUser(userId)
            handleResult(result, FriendActionType.BLOCK_USER, userId)
            result
        } finally {
            endAction(actionKey)
            _actionState.value = FriendActionState.Idle
        }
    }

    /**
     * Unblock a user
     */
    suspend fun unblockUser(userId: String): FriendActionResult {
        val actionKey = "unblock_$userId"
        if (!startAction(actionKey)) {
            return FriendActionResult.Error("Action already in progress")
        }

        _actionState.value = FriendActionState.Loading(FriendActionType.UNBLOCK_USER, userId)

        return try {
            val result = friendsRepository.unblockUser(userId)
            handleResult(result, FriendActionType.UNBLOCK_USER, userId)
            result
        } finally {
            endAction(actionKey)
            _actionState.value = FriendActionState.Idle
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // QUERIES
    // ═══════════════════════════════════════════════════════════════

    /**
     * Get relationship with a user
     */
    suspend fun getRelationship(userId: String): FriendRelationship {
        return friendsRepository.getRelationship(userId)
    }

    /**
     * Check if action is in progress for a user
     */
    fun isActionInProgress(userId: String): Boolean {
        return pendingActions.any { it.endsWith(userId) }
    }

    // ═══════════════════════════════════════════════════════════════
    // HELPERS
    // ═══════════════════════════════════════════════════════════════

    private fun startAction(key: String): Boolean {
        return synchronized(pendingActions) {
            if (pendingActions.contains(key)) {
                false
            } else {
                pendingActions.add(key)
                true
            }
        }
    }

    private fun endAction(key: String) {
        synchronized(pendingActions) {
            pendingActions.remove(key)
        }
    }

    private suspend fun handleResult(
        result: FriendActionResult,
        actionType: FriendActionType,
        userId: String,
        displayName: String? = null
    ) {
        when (result) {
            is FriendActionResult.Success -> {
                _events.emit(FriendActionEvent.Success(
                    actionType = actionType,
                    userId = userId,
                    displayName = displayName,
                    message = result.message
                ))
            }
            is FriendActionResult.Error -> {
                _events.emit(FriendActionEvent.Error(
                    actionType = actionType,
                    userId = userId,
                    message = result.message
                ))
            }
        }
    }

    private suspend fun emitError(message: String) {
        _events.emit(FriendActionEvent.Error(
            actionType = FriendActionType.SEND_REQUEST,
            userId = "",
            message = message
        ))
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STATE & EVENTS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class FriendActionState {
    object Idle : FriendActionState()
    data class Loading(
        val actionType: FriendActionType,
        val targetUserId: String
    ) : FriendActionState()
}

enum class FriendActionType {
    SEND_REQUEST,
    ACCEPT_REQUEST,
    REJECT_REQUEST,
    CANCEL_REQUEST,
    REMOVE_FRIEND,
    BLOCK_USER,
    UNBLOCK_USER
}

sealed class FriendActionEvent {
    abstract val actionType: FriendActionType
    abstract val userId: String
    abstract val message: String

    data class Success(
        override val actionType: FriendActionType,
        override val userId: String,
        val displayName: String?,
        override val message: String
    ) : FriendActionEvent()

    data class Error(
        override val actionType: FriendActionType,
        override val userId: String,
        override val message: String
    ) : FriendActionEvent()
}

// ═══════════════════════════════════════════════════════════════════════════════
// COMPOSABLE HELPER
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Create a scoped action handler that can be used in composables
 */
fun FriendActionsHandler.createScopedHandler(
    scope: CoroutineScope,
    onSuccess: (String) -> Unit = {},
    onError: (String) -> Unit = {}
): ScopedFriendActions {
    // Collect events
    scope.launch {
        events.collect { event ->
            when (event) {
                is FriendActionEvent.Success -> onSuccess(event.message)
                is FriendActionEvent.Error -> onError(event.message)
            }
        }
    }

    return ScopedFriendActions(this, scope)
}

class ScopedFriendActions(
    private val handler: FriendActionsHandler,
    private val scope: CoroutineScope
) {
    fun sendFriendRequest(peerId: String, displayName: String, publicKey: String = "") {
        scope.launch {
            handler.sendFriendRequest(peerId, displayName, publicKey)
        }
    }

    fun acceptFriendRequest(requestId: String, userId: String? = null) {
        scope.launch {
            handler.acceptFriendRequest(requestId, userId)
        }
    }

    fun rejectFriendRequest(requestId: String, userId: String? = null) {
        scope.launch {
            handler.rejectFriendRequest(requestId, userId)
        }
    }

    fun cancelFriendRequest(requestId: String, userId: String? = null) {
        scope.launch {
            handler.cancelFriendRequest(requestId, userId)
        }
    }

    fun removeFriend(userId: String) {
        scope.launch {
            handler.removeFriend(userId)
        }
    }

    fun blockUser(userId: String) {
        scope.launch {
            handler.blockUser(userId)
        }
    }

    fun unblockUser(userId: String) {
        scope.launch {
            handler.unblockUser(userId)
        }
    }
}
