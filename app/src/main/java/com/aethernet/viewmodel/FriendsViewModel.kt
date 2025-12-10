package com.aethernet.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.entities.FriendEntity
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.friends.service.FriendsService
import com.aethernet.network.orchestrator.FriendEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.data.remote.api.FriendApi
import com.aethernet.data.remote.dto.*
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
    private val eventBus: NetworkEventBus,
    // Cloud API
    private val friendApi: FriendApi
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

    // ==================== CLOUD STATE ====================
    
    private val _cloudFriends = MutableStateFlow<List<FriendDto>>(emptyList())
    val cloudFriends: StateFlow<List<FriendDto>> = _cloudFriends.asStateFlow()
    
    private val _cloudPendingRequests = MutableStateFlow<PendingRequestsResponse?>(null)
    val cloudPendingRequests: StateFlow<PendingRequestsResponse?> = _cloudPendingRequests.asStateFlow()
    
    private val _isCloudLoading = MutableStateFlow(false)
    val isCloudLoading: StateFlow<Boolean> = _isCloudLoading.asStateFlow()

    init {
        observeFriendEvents()
        loadCounts()
        loadCloudFriends()
        loadCloudPendingRequests()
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
    
    // ==================== CLOUD METHODS ====================
    
    /**
     * Load friends from cloud server
     */
    fun loadCloudFriends() {
        viewModelScope.launch {
            _isCloudLoading.value = true
            try {
                val response = friendApi.getFriends()
                if (response.isSuccessful) {
                    _cloudFriends.value = response.body() ?: emptyList()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to load cloud friends")
            } finally {
                _isCloudLoading.value = false
            }
        }
    }
    
    /**
     * Load pending requests from cloud
     */
    fun loadCloudPendingRequests() {
        viewModelScope.launch {
            try {
                val response = friendApi.getPendingRequests()
                if (response.isSuccessful) {
                    _cloudPendingRequests.value = response.body()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to load cloud pending requests")
            }
        }
    }
    
    /**
     * Send friend request via cloud
     */
    fun sendCloudFriendRequest(userId: String, message: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val request = SendFriendRequestDto(toUserId = userId, message = message)
                val response = friendApi.sendFriendRequest(request)
                if (response.isSuccessful) {
                    _effects.emit(FriendsEffect.RequestSent(userId))
                    loadCloudPendingRequests()
                } else {
                    _effects.emit(FriendsEffect.ShowError("Failed to send request: ${response.code()}"))
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to send cloud friend request")
                _effects.emit(FriendsEffect.ShowError(e.message ?: "Failed to send request"))
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }
    
    /**
     * Accept friend request via cloud
     */
    fun acceptCloudRequest(requestId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val response = friendApi.acceptFriendRequest(requestId)
                if (response.isSuccessful) {
                    _effects.emit(FriendsEffect.RequestAccepted)
                    loadCloudFriends()
                    loadCloudPendingRequests()
                    loadCounts()
                } else {
                    _effects.emit(FriendsEffect.ShowError("Failed to accept request"))
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to accept cloud friend request")
                _effects.emit(FriendsEffect.ShowError(e.message ?: "Failed to accept"))
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }
    
    /**
     * Decline friend request via cloud
     */
    fun declineCloudRequest(requestId: String) {
        viewModelScope.launch {
            try {
                val response = friendApi.declineFriendRequest(requestId)
                if (response.isSuccessful) {
                    loadCloudPendingRequests()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to decline cloud friend request")
            }
        }
    }
    
    /**
     * Cancel sent friend request via cloud
     */
    fun cancelCloudRequest(requestId: String) {
        viewModelScope.launch {
            try {
                val response = friendApi.cancelFriendRequest(requestId)
                if (response.isSuccessful) {
                    loadCloudPendingRequests()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to cancel cloud friend request")
            }
        }
    }
    
    /**
     * Remove friend via cloud
     */
    fun removeCloudFriend(userId: String) {
        viewModelScope.launch {
            try {
                val response = friendApi.removeFriend(userId)
                if (response.isSuccessful) {
                    _effects.emit(FriendsEffect.FriendRemoved(userId))
                    loadCloudFriends()
                    loadCounts()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to remove cloud friend")
                _effects.emit(FriendsEffect.ShowError(e.message ?: "Failed to remove friend"))
            }
        }
    }
    
    /**
     * Block user via cloud
     */
    fun blockCloudUser(userId: String) {
        viewModelScope.launch {
            try {
                val response = friendApi.blockUser(userId)
                if (response.isSuccessful) {
                    _effects.emit(FriendsEffect.UserBlocked(userId))
                    loadCloudFriends()
                    loadCounts()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to block cloud user")
                _effects.emit(FriendsEffect.ShowError(e.message ?: "Failed to block user"))
            }
        }
    }
    
    /**
     * Unblock user via cloud
     */
    fun unblockCloudUser(userId: String) {
        viewModelScope.launch {
            try {
                val response = friendApi.unblockUser(userId)
                if (response.isSuccessful) {
                    loadCloudFriends()
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to unblock cloud user")
            }
        }
    }
    
    /**
     * Check friendship status via cloud
     */
    suspend fun checkCloudFriendship(userId: String): FriendshipCheckResponse? {
        return try {
            val response = friendApi.checkFriendship(userId)
            if (response.isSuccessful) {
                response.body()
            } else null
        } catch (e: Exception) {
            Timber.e(e, "Failed to check cloud friendship")
            null
        }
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