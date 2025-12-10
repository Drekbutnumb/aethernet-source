package com.aethernet.ui.messaging

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.combat.CombatMode
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import com.aethernet.friends.actions.FriendActionEvent
import com.aethernet.friends.actions.FriendActionsHandler
import com.aethernet.friends.repository.FriendActionResult
import com.aethernet.friends.repository.FriendRelationship
import com.aethernet.friends.repository.FriendsRepository
import com.aethernet.network.connection.ConnectionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * MESSAGING VIEWMODEL - MERGED EDITION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * @HiltViewModel with REAL backend integration.
 *
 * Features:
 * - Conversation list with real-time updates
 * - Message sending (text, voice, location, media)
 * - Typing indicators
 * - Reactions
 * - Message actions (reply, delete, star, forward)
 * - Voice recording
 * - Offline queue status
 * - Search
 * - Combat mode integration
 * - Friend management (add, block, unblock, remove)
 * - Ping functionality
 */
@HiltViewModel
class MessagingViewModel @Inject constructor(
    private val repository: MessagingRepository,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val friendsRepository: FriendsRepository,
    private val friendActions: FriendActionsHandler,
    private val connectionManager: ConnectionManager,
    @ApplicationContext private val context: Context,
    private val deviceCapabilities: DeviceCapabilitiesManager
) : ViewModel() {

    // ═══════════════════════════════════════════════════════════════════════════
    // UI STATE
    // ═══════════════════════════════════════════════════════════════════════════

    private val _uiState = MutableStateFlow(MessagingUiState())
    val uiState: StateFlow<MessagingUiState> = _uiState.asStateFlow()

    private val _currentScreen = MutableStateFlow<MessagingScreen>(MessagingScreen.ConversationList)
    val currentScreen: StateFlow<MessagingScreen> = _currentScreen.asStateFlow()

    private val _effects = MutableSharedFlow<MessagingEffect>()
    val effects: SharedFlow<MessagingEffect> = _effects.asSharedFlow()

    // Performance tier
    val performanceTier: PerformanceTier get() = deviceCapabilities.getCurrentProfile(context).performanceTier

    // Typing debounce job
    private var typingJob: Job? = null

    // Reply state
    private val _replyingTo = MutableStateFlow<EnrichedMessage?>(null)
    val replyingTo: StateFlow<EnrichedMessage?> = _replyingTo.asStateFlow()

    // Message actions state
    private val _selectedMessage = MutableStateFlow<EnrichedMessage?>(null)
    val selectedMessage: StateFlow<EnrichedMessage?> = _selectedMessage.asStateFlow()

    private val _showMessageActions = MutableStateFlow(false)
    val showMessageActions: StateFlow<Boolean> = _showMessageActions.asStateFlow()

    // Reactions picker state
    private val _showReactionsPicker = MutableStateFlow(false)
    val showReactionsPicker: StateFlow<Boolean> = _showReactionsPicker.asStateFlow()

    // Search state
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<EnrichedMessage>>(emptyList())
    val searchResults: StateFlow<List<EnrichedMessage>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    // ═══════════════════════════════════════════════════════════════════════════
    // FRIEND / ADD FRIEND STATE
    // ═══════════════════════════════════════════════════════════════════════════

    private val _addFriendState = MutableStateFlow(AddFriendState())
    val addFriendState: StateFlow<AddFriendState> = _addFriendState.asStateFlow()

    private val _chatFilter = MutableStateFlow(ChatFilter.ALL)
    val chatFilter: StateFlow<ChatFilter> = _chatFilter.asStateFlow()

    private val _onlineFriendsCount = MutableStateFlow(0)
    val onlineFriendsCount: StateFlow<Int> = _onlineFriendsCount.asStateFlow()

    private val _pendingRequestsCount = MutableStateFlow(0)
    val pendingRequestsCount: StateFlow<Int> = _pendingRequestsCount.asStateFlow()

    // Online users set (from cloud presence)
    private val _onlineUsers = MutableStateFlow<Set<String>>(emptySet())
    val onlineUsers: StateFlow<Set<String>> = _onlineUsers.asStateFlow()

    init {
        collectRepositoryData()
        observeFriends()
        observeFriendEvents()
        collectOnlineUsers()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // DATA COLLECTION
    // ═══════════════════════════════════════════════════════════════════════════

    private fun collectRepositoryData() {
        // Conversations
        viewModelScope.launch {
            repository.conversations.collect { conversations ->
                _uiState.update { it.copy(
                    conversations = conversations,
                    isLoading = false
                )}
            }
        }

        // Current messages
        viewModelScope.launch {
            repository.currentMessages.collect { messages ->
                _uiState.update { it.copy(
                    messages = messages,
                    isMessagesLoading = false
                )}
            }
        }

        // Typing indicators
        viewModelScope.launch {
            repository.typingIndicators.collect { indicators ->
                _uiState.update { it.copy(typingIndicators = indicators) }
            }
        }

        // Queue status
        viewModelScope.launch {
            repository.queueStatus.collect { status ->
                _uiState.update { it.copy(queueStatus = status) }
            }
        }

        // Active transfers
        viewModelScope.launch {
            repository.activeTransfers.collect { transfers ->
                _uiState.update { it.copy(activeTransfers = transfers) }
            }
        }

        // Combat mode
        viewModelScope.launch {
            repository.isCombatMode.collect { isCombat ->
                _uiState.update { it.copy(isCombatMode = isCombat) }
            }
        }

        // Network status
        viewModelScope.launch {
            repository.networkStatus.collect { status ->
                _uiState.update { it.copy(networkStatus = status) }
            }
        }

        // Voice recording state
        viewModelScope.launch {
            repository.voiceRecordingState.collect { state ->
                _uiState.update { it.copy(voiceRecordingState = state) }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // FRIEND OBSERVATION
    // ═══════════════════════════════════════════════════════════════════════════

    private fun observeFriends() {
        // Online friends count
        viewModelScope.launch {
            friendsRepository.onlineFriends.collect { onlineFriends ->
                _onlineFriendsCount.value = onlineFriends.size
            }
        }

        // Incoming requests count
        viewModelScope.launch {
            friendsRepository.incomingRequests.collect { requests ->
                _pendingRequestsCount.value = requests.size
            }
        }
    }

    private fun observeFriendEvents() {
        viewModelScope.launch {
            friendActions.events.collect { event ->
                when (event) {
                    is FriendActionEvent.Success -> {
                        _effects.emit(MessagingEffect.ShowSuccess(event.message))
                    }
                    is FriendActionEvent.Error -> {
                        _effects.emit(MessagingEffect.ShowError(event.message))
                    }
                }
            }
        }
    }

    /**
     * Collect online users from cloud presence
     */
    private fun collectOnlineUsers() {
        viewModelScope.launch {
            repository.onlineUsers.collect { users ->
                _onlineUsers.value = users
                // Also update online friends count if using cloud presence
                _onlineFriendsCount.value = maxOf(_onlineFriendsCount.value, users.size)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // ACTION HANDLING
    // ═══════════════════════════════════════════════════════════════════════════

    fun onAction(action: MessagingAction) {
        when (action) {
            // Navigation
            is MessagingAction.OpenConversation -> openConversation(action.conversationId)
            is MessagingAction.BackPressed -> handleBack()
            is MessagingAction.OpenSearch -> openSearch()
            is MessagingAction.CloseSearch -> closeSearch()
            is MessagingAction.AddFriendClicked -> onAddFriendClicked()
            is MessagingAction.OpenSettings -> onSettingsClicked()
            is MessagingAction.OpenConversationInfo -> onConversationInfoClicked(action.conversationId)
            is MessagingAction.OpenUserInfo -> onUserInfoClicked(action.userId)

            // Message input
            is MessagingAction.UpdateMessageText -> updateMessageText(action.text)
            is MessagingAction.SendMessage -> sendMessage()
            is MessagingAction.ClearReply -> clearReply()

            // Voice
            is MessagingAction.StartVoiceRecording -> startVoiceRecording()
            is MessagingAction.StopVoiceRecording -> stopVoiceRecording()
            is MessagingAction.CancelVoiceRecording -> cancelVoiceRecording()

            // Location
            is MessagingAction.SendLocation -> sendLocation(action.latitude, action.longitude, action.accuracy, action.isLive, action.liveDurationMinutes)

            // Media
            is MessagingAction.SendMedia -> sendMedia(action.filePath, action.mimeType)

            // Message actions
            is MessagingAction.LongPressMessage -> showMessageActions(action.message)
            is MessagingAction.DismissMessageActions -> dismissMessageActions()
            is MessagingAction.ReplyToMessage -> replyToMessage(action.message)
            is MessagingAction.DeleteMessage -> deleteMessage(action.messageId, action.forEveryone)
            is MessagingAction.EditMessage -> editMessage(action.messageId, action.newContent)
            is MessagingAction.StarMessage -> starMessage(action.messageId, action.starred)
            is MessagingAction.CopyMessage -> copyMessage(action.message)
            is MessagingAction.ForwardMessage -> forwardMessage(action.message)
            is MessagingAction.ConfirmForward -> confirmForward(action.message, action.toConversationId)

            // Reactions
            is MessagingAction.ShowReactionsPicker -> showReactionsPicker(action.message)
            is MessagingAction.DismissReactionsPicker -> dismissReactionsPicker()
            is MessagingAction.AddReaction -> addReaction(action.messageId, action.emoji)
            is MessagingAction.RemoveReaction -> removeReaction(action.messageId, action.emoji)

            // Search
            is MessagingAction.UpdateSearchQuery -> updateSearchQuery(action.query)
            is MessagingAction.SearchMessages -> searchMessages()
            is MessagingAction.ClearSearch -> clearSearch()

            // Typing
            is MessagingAction.TypingStarted -> onTypingStarted()
            is MessagingAction.TypingStopped -> onTypingStopped()

            // Read receipts
            is MessagingAction.MarkAsRead -> markAsRead()

            // Friend actions
            is MessagingAction.UpdateFriendId -> onFriendIdChanged(action.friendId)
            is MessagingAction.SubmitAddFriend -> onSubmitAddFriend()
            is MessagingAction.BlockUser -> onBlockUser(action.userId)
            is MessagingAction.UnblockUser -> onUnblockUser(action.userId)
            is MessagingAction.RemoveFriend -> onRemoveFriend(action.userId)
            is MessagingAction.PingUser -> onPingUser(action.userId)

            // Filter
            is MessagingAction.SetChatFilter -> onFilterChanged(action.filter)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // NAVIGATION
    // ═══════════════════════════════════════════════════════════════════════════

    private fun openConversation(conversationId: String) {
        _uiState.update { it.copy(
            currentConversationId = conversationId,
            isMessagesLoading = true,
            messages = emptyList()
        )}
        _currentScreen.value = MessagingScreen.Conversation(conversationId)
        repository.openConversation(conversationId)

        // Mark as read when opening
        viewModelScope.launch {
            delay(500) // Small delay for UX
            repository.markAsRead(conversationId)
        }
    }

    private fun handleBack() {
        when (val screen = _currentScreen.value) {
            is MessagingScreen.Conversation -> {
                _currentScreen.value = MessagingScreen.ConversationList
                _uiState.update { it.copy(
                    currentConversationId = null,
                    messages = emptyList(),
                    messageText = ""
                )}
                _replyingTo.value = null
            }
            is MessagingScreen.Search -> {
                closeSearch()
            }
            is MessagingScreen.AddFriend -> {
                _currentScreen.value = MessagingScreen.ConversationList
            }
            is MessagingScreen.UserInfo -> {
                val convId = _uiState.value.currentConversationId
                _currentScreen.value = if (convId != null) {
                    MessagingScreen.Conversation(convId)
                } else {
                    MessagingScreen.ConversationList
                }
            }
            is MessagingScreen.Settings -> {
                _currentScreen.value = MessagingScreen.ConversationList
            }
            else -> {
                viewModelScope.launch {
                    _effects.emit(MessagingEffect.NavigateBack)
                }
            }
        }
    }

    private fun openSearch() {
        _currentScreen.value = MessagingScreen.Search
        _isSearching.value = true
    }

    private fun closeSearch() {
        _currentScreen.value = if (_uiState.value.currentConversationId != null) {
            MessagingScreen.Conversation(_uiState.value.currentConversationId!!)
        } else {
            MessagingScreen.ConversationList
        }
        _isSearching.value = false
        _searchQuery.value = ""
        _searchResults.value = emptyList()
    }

    private fun onAddFriendClicked() {
        _addFriendState.value = AddFriendState()
        _currentScreen.value = MessagingScreen.AddFriend
    }

    private fun onSettingsClicked() {
        _currentScreen.value = MessagingScreen.Settings
    }

    private fun onUserInfoClicked(userId: String) {
        _currentScreen.value = MessagingScreen.UserInfo(userId)
    }

    private fun onConversationInfoClicked(conversationId: String) {
        _currentScreen.value = MessagingScreen.ConversationInfo(conversationId)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // MESSAGE SENDING
    // ═══════════════════════════════════════════════════════════════════════════

    private fun updateMessageText(text: String) {
        _uiState.update { it.copy(messageText = text) }

        // Trigger typing indicator with debounce
        typingJob?.cancel()
        if (text.isNotEmpty()) {
            onTypingStarted()
            typingJob = viewModelScope.launch {
                delay(2000)
                onTypingStopped()
            }
        } else {
            onTypingStopped()
        }
    }

    private fun sendMessage() {
        val text = _uiState.value.messageText.trim()
        val conversationId = _uiState.value.currentConversationId ?: return

        if (text.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSending = true) }

            val result = repository.sendTextMessage(
                conversationId = conversationId,
                content = text,
                replyToMessageId = _replyingTo.value?.id
            )

            result.onSuccess {
                _uiState.update { it.copy(messageText = "", isSending = false) }
                _replyingTo.value = null
                onTypingStopped()
            }.onFailure { error ->
                _uiState.update { it.copy(isSending = false) }
                _effects.emit(MessagingEffect.ShowError(error.message ?: "Failed to send"))
            }
        }
    }

    private fun clearReply() {
        _replyingTo.value = null
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // VOICE RECORDING
    // ═══════════════════════════════════════════════════════════════════════════

    private fun startVoiceRecording() {
        val result = repository.startVoiceRecording()
        result.onFailure { error ->
            viewModelScope.launch {
                _effects.emit(MessagingEffect.ShowError("Microphone access denied"))
            }
        }
    }

    private fun stopVoiceRecording() {
        val conversationId = _uiState.value.currentConversationId ?: return

        viewModelScope.launch {
            val result = repository.stopVoiceRecording()
            result.onSuccess { recording ->
                repository.sendVoiceMessage(
                    conversationId = conversationId,
                    audioFile = recording.file,
                    durationMs = recording.durationMs
                )
            }.onFailure { error ->
                _effects.emit(MessagingEffect.ShowError(error.message ?: "Recording failed"))
            }
        }
    }

    private fun cancelVoiceRecording() {
        repository.cancelVoiceRecording()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // LOCATION
    // ═══════════════════════════════════════════════════════════════════════════

    private fun sendLocation(
        latitude: Double,
        longitude: Double,
        accuracy: Float,
        isLive: Boolean,
        liveDurationMinutes: Int
    ) {
        val conversationId = _uiState.value.currentConversationId ?: return

        viewModelScope.launch {
            val result = repository.sendLocationMessage(
                conversationId = conversationId,
                latitude = latitude,
                longitude = longitude,
                accuracy = accuracy,
                isLive = isLive,
                liveDurationMinutes = liveDurationMinutes
            )

            result.onFailure { error ->
                _effects.emit(MessagingEffect.ShowError(error.message ?: "Failed to send location"))
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // MEDIA
    // ═══════════════════════════════════════════════════════════════════════════

    private fun sendMedia(filePath: String, mimeType: String) {
        val conversationId = _uiState.value.currentConversationId ?: return

        viewModelScope.launch {
            val result = repository.sendMediaMessage(
                conversationId = conversationId,
                filePath = filePath,
                mimeType = mimeType
            )

            result.onFailure { error ->
                _effects.emit(MessagingEffect.ShowError(error.message ?: "Failed to send media"))
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // MESSAGE ACTIONS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun showMessageActions(message: EnrichedMessage) {
        _selectedMessage.value = message
        _showMessageActions.value = true
    }

    private fun dismissMessageActions() {
        _showMessageActions.value = false
        _selectedMessage.value = null
    }

    private fun replyToMessage(message: EnrichedMessage) {
        _replyingTo.value = message
        dismissMessageActions()
    }

    private fun deleteMessage(messageId: String, forEveryone: Boolean) {
        viewModelScope.launch {
            repository.deleteMessage(messageId, forEveryone)
            dismissMessageActions()
        }
    }

    private fun editMessage(messageId: String, newContent: String) {
        viewModelScope.launch {
            val result = repository.editMessage(messageId, newContent)
            result.onSuccess {
                _effects.emit(MessagingEffect.ShowSuccess("Message edited"))
            }.onFailure { error ->
                _effects.emit(MessagingEffect.ShowError(error.message ?: "Edit failed"))
            }
            dismissMessageActions()
        }
    }

    private fun starMessage(messageId: String, starred: Boolean) {
        viewModelScope.launch {
            repository.starMessage(messageId, starred)
            dismissMessageActions()
        }
    }

    private fun copyMessage(message: EnrichedMessage) {
        viewModelScope.launch {
            _effects.emit(MessagingEffect.CopyToClipboard(message.content))
            dismissMessageActions()
        }
    }

    private fun forwardMessage(message: EnrichedMessage) {
        viewModelScope.launch {
            _effects.emit(MessagingEffect.ShowForwardDialog(message))
            dismissMessageActions()
        }
    }

    /**
     * Actually forward message to selected conversation (called after dialog confirmation)
     */
    private fun confirmForward(message: EnrichedMessage, toConversationId: String) {
        viewModelScope.launch {
            val result = repository.forwardMessage(message, toConversationId)
            result.onSuccess {
                _effects.emit(MessagingEffect.ShowSuccess("Message forwarded"))
            }.onFailure { error ->
                _effects.emit(MessagingEffect.ShowError(error.message ?: "Forward failed"))
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // REACTIONS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun showReactionsPicker(message: EnrichedMessage) {
        _selectedMessage.value = message
        _showReactionsPicker.value = true
        _showMessageActions.value = false
    }

    private fun dismissReactionsPicker() {
        _showReactionsPicker.value = false
        _selectedMessage.value = null
    }

    private fun addReaction(messageId: String, emoji: String) {
        viewModelScope.launch {
            repository.addReaction(messageId, emoji)
            dismissReactionsPicker()
        }
    }

    private fun removeReaction(messageId: String, emoji: String) {
        viewModelScope.launch {
            repository.removeReaction(messageId, emoji)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // SEARCH
    // ═══════════════════════════════════════════════════════════════════════════

    private fun updateSearchQuery(query: String) {
        _searchQuery.value = query

        // Debounced search
        typingJob?.cancel()
        if (query.length >= 2) {
            typingJob = viewModelScope.launch {
                delay(300)
                searchMessages()
            }
        } else {
            _searchResults.value = emptyList()
        }
    }

    private fun searchMessages() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSearchLoading = true) }

            val results = repository.searchMessages(
                query = _searchQuery.value,
                conversationId = _uiState.value.currentConversationId
            )

            _searchResults.value = results
            _uiState.update { it.copy(isSearchLoading = false) }
        }
    }

    private fun clearSearch() {
        _searchQuery.value = ""
        _searchResults.value = emptyList()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // TYPING
    // ═══════════════════════════════════════════════════════════════════════════

    private fun onTypingStarted() {
        val conversationId = _uiState.value.currentConversationId ?: return
        repository.sendTypingIndicator(conversationId, true)
    }

    private fun onTypingStopped() {
        val conversationId = _uiState.value.currentConversationId ?: return
        repository.sendTypingIndicator(conversationId, false)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // READ RECEIPTS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun markAsRead() {
        val conversationId = _uiState.value.currentConversationId ?: return
        viewModelScope.launch {
            repository.markAsRead(conversationId)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // FRIEND ACTIONS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun onFriendIdChanged(id: String) {
        _addFriendState.update { state ->
            state.copy(
                friendId = id,
                error = null,
                success = null
            )
        }
    }

    private fun onSubmitAddFriend() {
        val friendId = _addFriendState.value.friendId.trim()
        if (friendId.isBlank()) {
            _addFriendState.update { it.copy(error = "Please enter a node ID") }
            return
        }

        viewModelScope.launch {
            _addFriendState.update { it.copy(isLoading = true, isScanning = true) }

            // Check relationship first
            val relationship = friendsRepository.getRelationship(friendId)

            when (relationship) {
                FriendRelationship.FRIEND -> {
                    _addFriendState.update {
                        it.copy(
                            isLoading = false,
                            isScanning = false,
                            error = "Already friends with this node"
                        )
                    }
                }
                FriendRelationship.BLOCKED -> {
                    _addFriendState.update {
                        it.copy(
                            isLoading = false,
                            isScanning = false,
                            error = "This node is blocked"
                        )
                    }
                }
                FriendRelationship.PENDING_SENT -> {
                    _addFriendState.update {
                        it.copy(
                            isLoading = false,
                            isScanning = false,
                            error = "Request already sent"
                        )
                    }
                }
                FriendRelationship.PENDING_RECEIVED -> {
                    // Auto-accept
                    val result = friendActions.acceptFriendRequest(friendId, friendId)
                    _addFriendState.update {
                        it.copy(
                            isLoading = false,
                            isScanning = false,
                            success = if (result is FriendActionResult.Success) "Friend request accepted!" else null,
                            error = if (result is FriendActionResult.Error) result.message else null,
                            friendId = if (result is FriendActionResult.Success) "" else it.friendId
                        )
                    }
                }
                else -> {
                    // Send new request
                    val result = friendActions.sendFriendRequest(
                        peerId = friendId,
                        displayName = "Node-${friendId.takeLast(4)}"
                    )
                    _addFriendState.update {
                        it.copy(
                            isLoading = false,
                            isScanning = false,
                            success = if (result is FriendActionResult.Success) result.message else null,
                            error = if (result is FriendActionResult.Error) result.message else null,
                            friendId = if (result is FriendActionResult.Success) "" else it.friendId
                        )
                    }
                }
            }
        }
    }

    private fun onBlockUser(userId: String) {
        viewModelScope.launch {
            friendActions.blockUser(userId)
        }
    }

    private fun onUnblockUser(userId: String) {
        viewModelScope.launch {
            friendActions.unblockUser(userId)
        }
    }

    private fun onRemoveFriend(userId: String) {
        viewModelScope.launch {
            friendActions.removeFriend(userId)
        }
    }

    private fun onPingUser(userId: String) {
        viewModelScope.launch {
            try {
                val latency = connectionManager.ping(userId)
                _effects.emit(MessagingEffect.ShowSuccess("Ping: ${latency}ms"))
            } catch (e: Exception) {
                _effects.emit(MessagingEffect.ShowError("Ping failed"))
            }
        }
    }

    private fun onFilterChanged(filter: ChatFilter) {
        _chatFilter.value = filter
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // CLEANUP
    // ═══════════════════════════════════════════════════════════════════════════

    override fun onCleared() {
        super.onCleared()
        repository.cleanup()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // HELPER METHODS
    // ═══════════════════════════════════════════════════════════════════════════

    fun getLocalPeerId(): String = repository.localPeerId
}

// ═══════════════════════════════════════════════════════════════════════════════
// UI STATE
// ═══════════════════════════════════════════════════════════════════════════════

data class MessagingUiState(
    // Loading
    val isLoading: Boolean = true,
    val isMessagesLoading: Boolean = false,
    val isSending: Boolean = false,
    val isSearchLoading: Boolean = false,

    // Conversation list
    val conversations: List<ConversationItem> = emptyList(),

    // Current conversation
    val currentConversationId: String? = null,
    val messages: List<EnrichedMessage> = emptyList(),
    val messageText: String = "",

    // Status
    val typingIndicators: Map<String, TypingState> = emptyMap(),
    val queueStatus: OfflineQueueStatus = OfflineQueueStatus(),
    val activeTransfers: Map<String, TransferProgress> = emptyMap(),
    val networkStatus: MessagingNetworkStatus = MessagingNetworkStatus(),

    // Mode
    val isCombatMode: Boolean = false,

    // Voice
    val voiceRecordingState: VoiceRecordingState = VoiceRecordingState.Idle
)

// ═══════════════════════════════════════════════════════════════════════════════
// SCREENS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class MessagingScreen {
    object ConversationList : MessagingScreen()
    data class Conversation(val conversationId: String) : MessagingScreen()
    object Search : MessagingScreen()
    object AddFriend : MessagingScreen()
    data class UserInfo(val userId: String) : MessagingScreen()
    object Settings : MessagingScreen()
    data class ConversationInfo(val conversationId: String) : MessagingScreen()
}

// ═══════════════════════════════════════════════════════════════════════════════
// ACTIONS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class MessagingAction {
    // Navigation
    data class OpenConversation(val conversationId: String) : MessagingAction()
    object BackPressed : MessagingAction()
    object OpenSearch : MessagingAction()
    object CloseSearch : MessagingAction()
    object AddFriendClicked : MessagingAction()
    object OpenSettings : MessagingAction()
    data class OpenConversationInfo(val conversationId: String) : MessagingAction()
    data class OpenUserInfo(val userId: String) : MessagingAction()

    // Message input
    data class UpdateMessageText(val text: String) : MessagingAction()
    object SendMessage : MessagingAction()
    object ClearReply : MessagingAction()

    // Voice
    object StartVoiceRecording : MessagingAction()
    object StopVoiceRecording : MessagingAction()
    object CancelVoiceRecording : MessagingAction()

    // Location
    data class SendLocation(
        val latitude: Double,
        val longitude: Double,
        val accuracy: Float,
        val isLive: Boolean = false,
        val liveDurationMinutes: Int = 0
    ) : MessagingAction()

    // Media
    data class SendMedia(val filePath: String, val mimeType: String) : MessagingAction()

    // Message actions
    data class LongPressMessage(val message: EnrichedMessage) : MessagingAction()
    object DismissMessageActions : MessagingAction()
    data class ReplyToMessage(val message: EnrichedMessage) : MessagingAction()
    data class DeleteMessage(val messageId: String, val forEveryone: Boolean) : MessagingAction()
    data class EditMessage(val messageId: String, val newContent: String) : MessagingAction()
    data class StarMessage(val messageId: String, val starred: Boolean) : MessagingAction()
    data class CopyMessage(val message: EnrichedMessage) : MessagingAction()
    data class ForwardMessage(val message: EnrichedMessage) : MessagingAction()
    data class ConfirmForward(val message: EnrichedMessage, val toConversationId: String) : MessagingAction()

    // Reactions
    data class ShowReactionsPicker(val message: EnrichedMessage) : MessagingAction()
    object DismissReactionsPicker : MessagingAction()
    data class AddReaction(val messageId: String, val emoji: String) : MessagingAction()
    data class RemoveReaction(val messageId: String, val emoji: String) : MessagingAction()

    // Search
    data class UpdateSearchQuery(val query: String) : MessagingAction()
    object SearchMessages : MessagingAction()
    object ClearSearch : MessagingAction()

    // Typing
    object TypingStarted : MessagingAction()
    object TypingStopped : MessagingAction()

    // Read receipts
    object MarkAsRead : MessagingAction()

    // Friend actions
    data class UpdateFriendId(val friendId: String) : MessagingAction()
    object SubmitAddFriend : MessagingAction()
    data class BlockUser(val userId: String) : MessagingAction()
    data class UnblockUser(val userId: String) : MessagingAction()
    data class RemoveFriend(val userId: String) : MessagingAction()
    data class PingUser(val userId: String) : MessagingAction()

    // Filter
    data class SetChatFilter(val filter: ChatFilter) : MessagingAction()
}

// ═══════════════════════════════════════════════════════════════════════════════
// EFFECTS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class MessagingEffect {
    object NavigateBack : MessagingEffect()
    data class ShowError(val message: String) : MessagingEffect()
    data class ShowSuccess(val message: String) : MessagingEffect()
    data class CopyToClipboard(val text: String) : MessagingEffect()
    data class ShowForwardDialog(val message: EnrichedMessage) : MessagingEffect()
    data class OpenMediaPreview(val message: EnrichedMessage) : MessagingEffect()
    data class RequestLocationPermission(val onGranted: () -> Unit) : MessagingEffect()
    data class RequestMicrophonePermission(val onGranted: () -> Unit) : MessagingEffect()
}

// ═══════════════════════════════════════════════════════════════════════════════
// ADD FRIEND STATE
// ═══════════════════════════════════════════════════════════════════════════════

data class AddFriendState(
    val friendId: String = "",
    val isLoading: Boolean = false,
    val isScanning: Boolean = false,
    val success: String? = null,
    val error: String? = null
)

// ═══════════════════════════════════════════════════════════════════════════════
// CHAT FILTER
// ═══════════════════════════════════════════════════════════════════════════════

enum class ChatFilter {
    ALL, UNREAD, ONLINE, FAVORITES
}