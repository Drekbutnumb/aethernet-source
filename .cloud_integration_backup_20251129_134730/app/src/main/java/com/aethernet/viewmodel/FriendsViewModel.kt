package com.aethernet.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.entities.FriendEntity
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.friends.service.FriendsService
import com.aethernet.network.orchestrator.FriendEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * FriendsViewModel - UI layer for friend management
 *
 * Observes FriendsService events and exposes friend data to Compose UI
 */
@HiltViewModel
class FriendsViewModel @Inject constructor(
    private val friendsService: FriendsService,
    private val friendDao: FriendDao,
    private val eventBus: NetworkEventBus
) : ViewModel() {

    // ==================== STATE ====================

    private val _uiState = MutableStateFlow(FriendsUiState())
    val uiState: StateFlow<FriendsUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<FriendsEffect>(extraBufferCapacity = 10)
    val effects: SharedFlow<FriendsEffect> = _effects.asSharedFlow()

    // Friends lists
    val acceptedFriends: StateFlow<List<FriendEntity>> = friendDao.getAcceptedFriends()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val pendingFriends: StateFlow<List<FriendEntity>> = friendDao.getPendingFriends()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val incomingRequests: StateFlow<List<FriendEntity>> = friendDao.getIncomingRequests()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val outgoingRequests: StateFlow<List<FriendEntity>> = friendDao.getOutgoingRequests()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val onlineFriends: StateFlow<List<FriendEntity>> = friendDao.getOnlineFriends()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val blockedFriends: StateFlow<List<FriendEntity>> = friendDao.getBlockedFriends()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        observeFriendEvents()
        loadCounts()
    }

    private fun observeFriendEvents() {
        viewModelScope.launch {
            friendsService.friendEvents.collect { event ->
                handleFriendEvent(event)
            }
        }
    }

    private fun handleFriendEvent(event: FriendEvent) {
        when (event) {
            is FriendEvent.FriendRequestReceived -> {
                _uiState.update { it.copy(pendingIncomingCount = it.pendingIncomingCount + 1) }
                viewModelScope.launch {
                    _effects.emit(FriendsEffect.ShowToast("Friend request from ${event.fromUserId}"))
                }
            }
            is FriendEvent.FriendRequestSent -> {
                viewModelScope.launch {
                    _effects.emit(FriendsEffect.ShowToast("Request sent to ${event.displayName}"))
                }
            }
            is FriendEvent.FriendAdded -> {
                loadCounts()
                viewModelScope.launch {
                    _effects.emit(FriendsEffect.ShowToast("${event.userId} is now your friend!"))
                }
            }
            is FriendEvent.FriendRemoved -> {
                loadCounts()
            }
            is FriendEvent.FriendBlocked -> {
                loadCounts()
            }
            else -> {}
        }
    }

    private fun loadCounts() {
        viewModelScope.launch {
            val acceptedCount = friendDao.getAcceptedFriendsCount()
            val pendingCount = friendDao.getPendingIncomingCount()
            _uiState.update {
                it.copy(
                    friendCount = acceptedCount,
                    pendingIncomingCount = pendingCount
                )
            }
        }
    }

    // ==================== ACTIONS ====================

    fun sendFriendRequest(userId: String, displayName: String, publicKey: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }

            val result = friendsService.sendFriendRequest(userId, displayName, publicKey)

            result.onSuccess {
                _effects.emit(FriendsEffect.RequestSent(userId))
            }.onFailure { e ->
                _effects.emit(FriendsEffect.ShowError(e.message ?: "Failed to send request"))
            }

            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun acceptRequest(requestId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }

            val result = friendsService.acceptFriendRequest(requestId)

            result.onSuccess {
                _effects.emit(FriendsEffect.RequestAccepted)
                loadCounts()
            }.onFailure { e ->
                _effects.emit(FriendsEffect.ShowError(e.message ?: "Failed to accept"))
            }

            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun rejectRequest(requestId: String) {
        viewModelScope.launch {
            friendsService.rejectFriendRequest(requestId)
            loadCounts()
        }
    }

    fun removeFriend(userId: String) {
        viewModelScope.launch {
            friendsService.removeFriend(userId)
            _effects.emit(FriendsEffect.FriendRemoved(userId))
            loadCounts()
        }
    }

    fun blockUser(userId: String) {
        viewModelScope.launch {
            friendsService.blockUser(userId)
            _effects.emit(FriendsEffect.UserBlocked(userId))
            loadCounts()
        }
    }

    suspend fun isFriend(userId: String): Boolean {
        return friendsService.isFriend(userId)
    }

    suspend fun getFriend(userId: String): FriendEntity? {
        return friendsService.getFriend(userId)
    }
}

// ==================== UI STATE ====================

data class FriendsUiState(
    val isLoading: Boolean = false,
    val friendCount: Int = 0,
    val pendingIncomingCount: Int = 0,
    val error: String? = null
)

// ==================== EFFECTS ====================

sealed class FriendsEffect {
    data class ShowToast(val message: String) : FriendsEffect()
    data class ShowError(val message: String) : FriendsEffect()
    data class RequestSent(val userId: String) : FriendsEffect()
    object RequestAccepted : FriendsEffect()
    data class FriendRemoved(val userId: String) : FriendsEffect()
    data class UserBlocked(val userId: String) : FriendsEffect()
}