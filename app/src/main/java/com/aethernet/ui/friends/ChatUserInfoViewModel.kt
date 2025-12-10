package com.aethernet.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.data.repository.MessageRepository
import com.aethernet.friends.actions.FriendActionEvent
import com.aethernet.friends.actions.FriendActionsHandler
import com.aethernet.friends.repository.FriendRelationship
import com.aethernet.friends.repository.FriendsRepository
import com.aethernet.core.TransportType
import com.aethernet.network.connection.ConnectionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * CHAT USER INFO VIEWMODEL
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * ViewModel for the ChatUserInfo screen.
 * Provides user profile data and friend management actions.
 *
 * Wired to:
 * - FriendsRepository: Get friend data, relationship status
 * - FriendActionsHandler: Block, unblock, remove friend
 * - MessageRepository: Get shared media/files count
 * - ConnectionManager: Get connection status, ping
 */
@HiltViewModel
class ChatUserInfoViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val friendsRepository: FriendsRepository,
    private val friendActions: FriendActionsHandler,
    private val messageRepository: MessageRepository,
    private val connectionManager: ConnectionManager
) : ViewModel() {

    private val userId: String = savedStateHandle["userId"] ?: ""

    // ═══════════════════════════════════════════════════════════════
    // STATE
    // ═══════════════════════════════════════════════════════════════

    private val _uiState = MutableStateFlow(ChatUserInfoUiState())
    val uiState: StateFlow<ChatUserInfoUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ChatUserInfoEvent>()
    val events: SharedFlow<ChatUserInfoEvent> = _events.asSharedFlow()

    init {
        if (userId.isNotEmpty()) {
            loadUserInfo()
            observeFriendEvents()
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // LOAD USER INFO
    // ═══════════════════════════════════════════════════════════════

    private fun loadUserInfo() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }

            try {
                // Get friend data
                val friend = friendsRepository.getFriend(userId)
                val relationship = friendsRepository.getRelationship(userId)

                // Get shared media counts
                val mediaCount = messageRepository.getSharedMediaCount(userId)
                val fileCount = messageRepository.getSharedFileCount(userId)
                val linkCount = messageRepository.getSharedLinkCount(userId)

                // Get connection info
                val connectionInfo = connectionManager.getConnectionInfo(userId)

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        userId = userId,
                        displayName = friend?.displayName ?: "Node-${userId.takeLast(4)}",
                        isOnline = friend?.isOnline ?: false,
                        lastSeenAt = friend?.lastSeenAt,
                        relationship = relationship,
                        isFriend = relationship == FriendRelationship.FRIEND,
                        isBlocked = relationship == FriendRelationship.BLOCKED,
                        isPendingSent = relationship == FriendRelationship.PENDING_SENT,
                        isPendingReceived = relationship == FriendRelationship.PENDING_RECEIVED,
                        friendSince = friend?.friendSince,
                        trustScore = friend?.trustScore ?: 0f,
                        isFavorite = friend?.isFavorite ?: false,
                        isMuted = friend?.isMuted ?: false,
                        sharedMediaCount = mediaCount,
                        sharedFileCount = fileCount,
                        sharedLinkCount = linkCount,
                        connectionType = connectionInfo?.transport?.type,
                        signalStrength = connectionInfo?.let { 1f - it.packetLoss.coerceIn(0f, 1f) } ?: 0f,                        latency = connectionInfo?.latency
                    )
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to load user info")
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    private fun observeFriendEvents() {
        viewModelScope.launch {
            friendActions.events.collect { event ->
                if (event.userId == userId) {
                    when (event) {
                        is FriendActionEvent.Success -> {
                            _events.emit(ChatUserInfoEvent.ShowSuccess(event.message))
                            loadUserInfo() // Refresh
                        }
                        is FriendActionEvent.Error -> {
                            _events.emit(ChatUserInfoEvent.ShowError(event.message))
                        }
                    }
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ACTIONS
    // ═══════════════════════════════════════════════════════════════

    fun sendFriendRequest() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            friendActions.sendFriendRequest(
                peerId = userId,
                displayName = _uiState.value.displayName
            )
            _uiState.update { it.copy(isActionLoading = false) }
        }
    }

    fun acceptFriendRequest() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            friendActions.acceptFriendRequest(userId, userId)
            _uiState.update { it.copy(isActionLoading = false) }
        }
    }

    fun rejectFriendRequest() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            friendActions.rejectFriendRequest(userId, userId)
            _uiState.update { it.copy(isActionLoading = false) }
        }
    }

    fun cancelFriendRequest() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            friendActions.cancelFriendRequest(userId, userId)
            _uiState.update { it.copy(isActionLoading = false) }
        }
    }

    fun removeFriend() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            friendActions.removeFriend(userId)
            _uiState.update { it.copy(isActionLoading = false) }
        }
    }

    fun blockUser() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            friendActions.blockUser(userId)
            _uiState.update { it.copy(isActionLoading = false) }
        }
    }

    fun unblockUser() {
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            friendActions.unblockUser(userId)
            _uiState.update { it.copy(isActionLoading = false) }
        }
    }

    fun toggleMute() {
        viewModelScope.launch {
            // TODO: Implement mute toggle in FriendsRepository
            val currentMuted = _uiState.value.isMuted
            _uiState.update { it.copy(isMuted = !currentMuted) }
            _events.emit(ChatUserInfoEvent.ShowSuccess(
                if (!currentMuted) "Notifications muted" else "Notifications unmuted"
            ))
        }
    }

    fun toggleFavorite() {
        viewModelScope.launch {
            // TODO: Implement favorite toggle in FriendsRepository
            val currentFavorite = _uiState.value.isFavorite
            _uiState.update { it.copy(isFavorite = !currentFavorite) }
            _events.emit(ChatUserInfoEvent.ShowSuccess(
                if (!currentFavorite) "Added to favorites" else "Removed from favorites"
            ))
        }
    }

    fun ping() {
        viewModelScope.launch {
            try {
                val latency = connectionManager.ping(userId)
                _uiState.update { it.copy(latency = latency.toLong()) }
                _events.emit(ChatUserInfoEvent.ShowSuccess("Ping: ${latency}ms"))
            } catch (e: Exception) {
                _events.emit(ChatUserInfoEvent.ShowError("Ping failed"))
            }
        }
    }

    fun navigateToChat() {
        viewModelScope.launch {
            _events.emit(ChatUserInfoEvent.NavigateToChat(userId))
        }
    }

    fun showConfirmDialog(action: ConfirmAction) {
        _uiState.update { it.copy(confirmDialogAction = action) }
    }

    fun dismissConfirmDialog() {
        _uiState.update { it.copy(confirmDialogAction = null) }
    }

    fun confirmAction() {
        val action = _uiState.value.confirmDialogAction ?: return
        dismissConfirmDialog()

        when (action) {
            ConfirmAction.REMOVE_FRIEND -> removeFriend()
            ConfirmAction.BLOCK_USER -> blockUser()
            ConfirmAction.UNBLOCK_USER -> unblockUser()
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// UI STATE
// ═══════════════════════════════════════════════════════════════════════════════

data class ChatUserInfoUiState(
    val isLoading: Boolean = true,
    val isActionLoading: Boolean = false,
    val error: String? = null,

    // User Info
    val userId: String = "",
    val displayName: String = "",
    val isOnline: Boolean = false,
    val lastSeenAt: Long? = null,

    // Relationship
    val relationship: FriendRelationship = FriendRelationship.STRANGER,
    val isFriend: Boolean = false,
    val isBlocked: Boolean = false,
    val isPendingSent: Boolean = false,
    val isPendingReceived: Boolean = false,
    val friendSince: Long? = null,
    val trustScore: Float = 0f,

    // Preferences
    val isFavorite: Boolean = false,
    val isMuted: Boolean = false,

    // Shared Content
    val sharedMediaCount: Int = 0,
    val sharedFileCount: Int = 0,
    val sharedLinkCount: Int = 0,

    // Connection
    val connectionType: TransportType? = null,
    val signalStrength: Float = 0f,
    val latency: Long? = null,

    // Dialog
    val confirmDialogAction: ConfirmAction? = null
) {
    val showAddFriendButton: Boolean
        get() = !isFriend && !isBlocked && !isPendingSent && !isPendingReceived

    val showAcceptRejectButtons: Boolean
        get() = isPendingReceived

    val showCancelRequestButton: Boolean
        get() = isPendingSent

    val showRemoveFriendButton: Boolean
        get() = isFriend

    val showBlockButton: Boolean
        get() = !isBlocked

    val showUnblockButton: Boolean
        get() = isBlocked

    val showMessageButton: Boolean
        get() = isFriend && !isBlocked
}

enum class ConfirmAction(val title: String, val message: String) {
    REMOVE_FRIEND("Remove Friend", "Are you sure you want to remove this friend? You will need to send a new request to reconnect."),
    BLOCK_USER("Block User", "Are you sure you want to block this user? They won't be able to send you messages or friend requests."),
    UNBLOCK_USER("Unblock User", "Are you sure you want to unblock this user?")
}

// ═══════════════════════════════════════════════════════════════════════════════
// EVENTS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class ChatUserInfoEvent {
    data class ShowSuccess(val message: String) : ChatUserInfoEvent()
    data class ShowError(val message: String) : ChatUserInfoEvent()
    data class NavigateToChat(val userId: String) : ChatUserInfoEvent()
    object NavigateBack : ChatUserInfoEvent()
}
