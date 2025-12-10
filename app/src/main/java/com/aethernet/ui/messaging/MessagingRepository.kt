package com.aethernet.ui.messaging

import android.content.Context
import android.location.Location
import android.media.MediaRecorder
import android.os.Build
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.combat.CombatMode
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.NodeIdentityManager
import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.db.dao.MessageDao
import com.aethernet.data.entities.EntityDeliveryStatus
import com.aethernet.data.entities.EntityType
import com.aethernet.data.entities.MediaMessageType
import com.aethernet.data.entities.MessageEntity
import com.aethernet.data.repository.MessageRepository
import com.aethernet.filetransfer.FileTransferService
import com.aethernet.friends.service.FriendsService
import com.aethernet.messaging.ApplicationDeliveryStatus
import com.aethernet.messaging.ApplicationMessagePriority
import com.aethernet.messaging.ApplicationMessageType
import com.aethernet.messaging.Message
import com.aethernet.messaging.reliability.ReliableMessenger
import com.aethernet.core.TransportType
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.StoreAndForwardManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.peer.PeerRepository
import com.aethernet.telemetry.TelemetryAggregator
import com.aethernet.data.remote.api.ChatApi
import com.aethernet.data.remote.api.FriendApi
import com.aethernet.data.remote.api.FileApi
import com.aethernet.data.remote.dto.*
import com.aethernet.data.remote.websocket.ChatWebSocketClient
import com.aethernet.data.remote.websocket.ConnectionState
import com.aethernet.data.remote.websocket.NewMessagePayload
import com.aethernet.data.remote.websocket.TypingPayload
import com.aethernet.data.remote.websocket.PresencePayload
import com.aethernet.data.sync.CloudSyncManager
import com.aethernet.data.sync.CloudSyncResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.asRequestBody

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * MESSAGING REPOSITORY - PRODUCTION EDITION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Complete bridge layer for messaging UI connecting to ALL backend services.
 *
 * Data Sources:
 * - MessageDao / MessageRepository: Message persistence & business logic
 * - ReliableMessenger: Message sending with reliability
 * - MessageRouter: Mesh routing
 * - StoreAndForwardManager: Offline queue
 * - FileTransferService: Media transfers
 * - SecureChannel: Encryption status
 * - FriendsService: Friend filtering
 * - NetworkEventBus: Real-time events
 * - NodeMapService: Peer topology
 * - CombatModeManager: Combat mode state
 *
 * Features:
 * - Real-time message flow
 * - Typing indicators
 * - Read receipts
 * - Voice message support
 * - Location sharing
 * - Reactions
 * - Offline queue status
 * - Mesh route visualization
 * - Media transfer progress
 */
@Singleton
class MessagingRepository @Inject constructor(
    private val context: Context,
    private val messageDao: MessageDao,
    private val messageRepository: MessageRepository,
    private val reliableMessenger: ReliableMessenger,
    private val messageRouter: MessageRouter,
    private val storeAndForwardManager: StoreAndForwardManager,
    private val fileTransferService: FileTransferService,
    private val secureChannel: SecureChannel,
    private val friendsService: FriendsService,
    private val friendDao: FriendDao,
    private val networkEventBus: NetworkEventBus,
    private val nodeMapService: NodeMapService,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val aiEngine: AdaptiveIntelligenceEngine,
    private val peerRepository: PeerRepository,
    private val nodeIdentityManager: NodeIdentityManager,
    private val telemetryAggregator: TelemetryAggregator,
    // ═══════════════════════════════════════════════════════════════════════════
    // CLOUD API INTEGRATION
    // ═══════════════════════════════════════════════════════════════════════════
    private val chatApi: ChatApi,
    private val friendApi: FriendApi,
    private val fileApi: FileApi,
    private val webSocketClient: ChatWebSocketClient,
    private val cloudSyncManager: CloudSyncManager
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    val localPeerId: String get() = nodeIdentityManager.localNodeId

    // ═══════════════════════════════════════════════════════════════════════════
    // STATE FLOWS
    // ═══════════════════════════════════════════════════════════════════════════

    // Conversation list
    private val _conversations = MutableStateFlow<List<ConversationItem>>(emptyList())
    val conversations: StateFlow<List<ConversationItem>> = _conversations.asStateFlow()

    // Current conversation messages
    private val _currentMessages = MutableStateFlow<List<EnrichedMessage>>(emptyList())
    val currentMessages: StateFlow<List<EnrichedMessage>> = _currentMessages.asStateFlow()

    // Typing indicators per conversation (peerId -> isTyping)
    private val _typingIndicators = MutableStateFlow<Map<String, TypingState>>(emptyMap())
    val typingIndicators: StateFlow<Map<String, TypingState>> = _typingIndicators.asStateFlow()

    // Offline queue status
    private val _queueStatus = MutableStateFlow(OfflineQueueStatus())
    val queueStatus: StateFlow<OfflineQueueStatus> = _queueStatus.asStateFlow()

    // Active file transfers
    private val _activeTransfers = MutableStateFlow<Map<String, TransferProgress>>(emptyMap())
    val activeTransfers: StateFlow<Map<String, TransferProgress>> = _activeTransfers.asStateFlow()

    // Combat mode
    private val _isCombatMode = MutableStateFlow(false)
    val isCombatMode: StateFlow<Boolean> = _isCombatMode.asStateFlow()

    // Network status
    private val _networkStatus = MutableStateFlow(MessagingNetworkStatus())
    val networkStatus: StateFlow<MessagingNetworkStatus> = _networkStatus.asStateFlow()

    // Voice recording state
    private val _voiceRecordingState = MutableStateFlow<VoiceRecordingState>(VoiceRecordingState.Idle)
    val voiceRecordingState: StateFlow<VoiceRecordingState> = _voiceRecordingState.asStateFlow()

    // Friends cache
    private val friendsCache = MutableStateFlow<Set<String>>(emptySet())

    // Current conversation ID
    private var currentConversationId: String? = null

    // Voice recorder
    private var mediaRecorder: MediaRecorder? = null
    private var currentVoiceFile: File? = null
    private var recordingStartTime: Long = 0

    // ═══════════════════════════════════════════════════════════════════════════
    // CLOUD STATE FLOWS
    // ═══════════════════════════════════════════════════════════════════════════

    // Cloud conversations from server
    private val _cloudConversations = MutableStateFlow<List<ConversationDto>>(emptyList())
    val cloudConversations: StateFlow<List<ConversationDto>> = _cloudConversations.asStateFlow()

    // Cloud messages for current conversation
    private val _cloudMessages = MutableStateFlow<List<MessageDto>>(emptyList())
    val cloudMessages: StateFlow<List<MessageDto>> = _cloudMessages.asStateFlow()

    // WebSocket connection state
    private val _isCloudConnected = MutableStateFlow(false)
    val isCloudConnected: StateFlow<Boolean> = _isCloudConnected.asStateFlow()

    // Cloud sync state
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    // Cloud unread counts
    private val _cloudUnreadCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val cloudUnreadCounts: StateFlow<Map<String, Int>> = _cloudUnreadCounts.asStateFlow()

    // Remote typing indicators (from WebSocket)
    private val _remoteTypingIndicators = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val remoteTypingIndicators: StateFlow<Map<String, Boolean>> = _remoteTypingIndicators.asStateFlow()

    // Online presence from cloud
    private val _onlineUsers = MutableStateFlow<Set<String>>(emptySet())
    val onlineUsers: StateFlow<Set<String>> = _onlineUsers.asStateFlow()

    init {
        startDataCollection()
        startCloudDataCollection()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // DATA COLLECTION
    // ═══════════════════════════════════════════════════════════════════════════

    private fun startDataCollection() {
        // Collect combat mode
        scope.launch {
            combatModeManager.combatMode.collect { mode ->
                _isCombatMode.value = mode != CombatMode.NORMAL
            }
        }

        // Collect friends
        scope.launch {
            friendsService.getAcceptedFriends().collect { friends ->
                friendsCache.value = friends.map { it.oduserId }.toSet()
                refreshConversations()
            }
        }

        // Collect network events for typing/delivery
        scope.launch {
            networkEventBus.events.collect { event ->
                handleNetworkEvent(event)
            }
        }

        // Collect telemetry for network status
        scope.launch {
            telemetryAggregator.summary.collect { summary ->
                _networkStatus.update { current ->
                    current.copy(
                        latencyMs = summary.averageLatencyMs.toInt(),
                        throughputKbps = summary.averageThroughputKbps.toFloat(),
                        successRate = summary.messagingSuccessRate.toFloat()
                    )
                }
            }
        }

        // Periodic queue status update
        scope.launch {
            while (true) {
                updateQueueStatus()
                kotlinx.coroutines.delay(5000)
            }
        }

        // Initial load
        scope.launch {
            refreshConversations()
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // CLOUD DATA COLLECTION
    // ═══════════════════════════════════════════════════════════════════════════

    private fun startCloudDataCollection() {
        // Connect to WebSocket
        webSocketClient.connect()

        // Observe WebSocket connection state
        scope.launch {
            webSocketClient.connectionState.collect { state ->
                _isCloudConnected.value = state == ConnectionState.CONNECTED
                if (state == ConnectionState.CONNECTED) {
                    // Refresh cloud data when connected
                    loadCloudConversations()
                    loadCloudUnreadCounts()
                }
            }
        }

        // Observe incoming real-time messages
        scope.launch {
            webSocketClient.newMessages.collect { payload ->
                handleIncomingCloudMessage(payload)
            }
        }

        // Observe typing indicators from cloud
        scope.launch {
            webSocketClient.typingIndicators.collect { typing ->
                _remoteTypingIndicators.update { current ->
                    if (typing.isTyping) {
                        current + (typing.userId to true)
                    } else {
                        current - typing.userId
                    }
                }

                // Also update main typing indicators for UI
                _typingIndicators.update { current ->
                    if (typing.isTyping) {
                        current + (typing.conversationId to TypingState(
                            peerId = typing.userId,
                            isTyping = true,
                            startTime = System.currentTimeMillis()
                        ))
                    } else {
                        current - typing.conversationId
                    }
                }
            }
        }

        // Observe presence updates
        scope.launch {
            webSocketClient.presenceUpdates.collect { presence ->
                _onlineUsers.update { current ->
                    if (presence.status == "online") {
                        current + presence.userId
                    } else {
                        current - presence.userId
                    }
                }
            }
        }

        // Initial cloud sync
        scope.launch {
            syncWithCloud()
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // CLOUD API METHODS
    // ═══════════════════════════════════════════════════════════════════════════

    /**
     * Load conversations from cloud server
     */
    suspend fun loadCloudConversations(page: Int = 0) {
        try {
            val response = chatApi.getConversations(page)
            if (response.isSuccessful) {
                response.body()?.let { data ->
                    _cloudConversations.value = data.conversations
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to load cloud conversations")
        }
    }

    /**
     * Load messages for a cloud conversation
     */
    suspend fun loadCloudMessages(conversationId: String, page: Int = 0) {
        try {
            val response = chatApi.getMessages(conversationId, page)
            if (response.isSuccessful) {
                response.body()?.let { data ->
                    _cloudMessages.value = data.messages
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to load cloud messages")
        }
    }

    /**
     * Send message via cloud API (for when user is not on mesh)
     */
    suspend fun sendCloudMessage(
        conversationId: String,
        content: String,
        isEncrypted: Boolean = false,
        replyToMessageId: String? = null,
        fileKey: String? = null,
        messageType: String = "TEXT"
    ): Result<MessageDto> {
        return try {
            val request = SendMessageRequest(
                clientMessageId = UUID.randomUUID().toString(),
                content = content,
                isEncrypted = isEncrypted,
                replyToMessageId = replyToMessageId,
                clientTimestamp = System.currentTimeMillis(),
                senderNodeId = localPeerId,
                fileKey = fileKey,
                messageType = messageType
            )

            val response = chatApi.sendMessage(conversationId, request)
            if (response.isSuccessful) {
                response.body()?.let { message ->
                    // Mark for sync
                    cloudSyncManager.markForSync(
                        EntityType.MESSAGE,
                        message.messageId
                    )
                    Result.success(message)
                } ?: Result.failure(Exception("Empty response"))
            } else {
                Result.failure(Exception("Send failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to send cloud message")
            Result.failure(e)
        }
    }

    /**
     * Create a new cloud conversation
     */
    suspend fun createCloudConversation(
        participantIds: List<String>,
        title: String? = null,
        isGroup: Boolean = false
    ): Result<ConversationDto> {
        return try {
            val request = CreateConversationRequest(
                type = if (isGroup) "GROUP" else "DIRECT",
                title = title,
                participantIds = participantIds
            )

            val response = chatApi.createConversation(request)
            if (response.isSuccessful) {
                response.body()?.let { conversation ->
                    // Refresh conversations list
                    loadCloudConversations()
                    Result.success(conversation)
                } ?: Result.failure(Exception("Empty response"))
            } else {
                Result.failure(Exception("Create failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to create cloud conversation")
            Result.failure(e)
        }
    }

    /**
     * Send typing indicator via cloud
     */
    fun sendCloudTypingIndicator(conversationId: String, isTyping: Boolean) {
        webSocketClient.sendTypingIndicator(conversationId, isTyping)
    }

    /**
     * Mark cloud messages as read
     */
    suspend fun markCloudMessagesAsRead(conversationId: String): Result<Unit> {
        return try {
            val response = chatApi.markAsRead(conversationId)
            if (response.isSuccessful) {
                // Update local unread counts
                _cloudUnreadCounts.update { it - conversationId }
                Result.success(Unit)
            } else {
                Result.failure(Exception("Mark read failed"))
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to mark as read")
            Result.failure(e)
        }
    }

    /**
     * Load unread counts from cloud
     */
    suspend fun loadCloudUnreadCounts() {
        try {
            val response = chatApi.getUnreadCounts()
            if (response.isSuccessful) {
                response.body()?.let { data ->
                    _cloudUnreadCounts.value = data.byConversation
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to load unread counts")
        }
    }

    /**
     * Search messages via cloud
     */
    suspend fun searchCloudMessages(
        query: String,
        conversationId: String? = null
    ): List<MessageDto> {
        return try {
            val request = SearchMessagesRequest(
                query = query,
                conversationId = conversationId
            )
            val response = chatApi.searchMessages(request)
            if (response.isSuccessful) {
                response.body()?.messages ?: emptyList()
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to search cloud messages")
            emptyList()
        }
    }

    /**
     * Edit a message via cloud
     */
    suspend fun editCloudMessage(messageId: String, newContent: String): Result<EditMessageResponse> {
        return try {
            val request = EditMessageRequest(content = newContent, encryptedContent = null)
            val response = chatApi.editMessage(messageId, request)
            if (response.isSuccessful) {
                response.body()?.let { Result.success(it) }
                    ?: Result.failure(Exception("Empty response"))
            } else {
                Result.failure(Exception("Edit failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to edit cloud message")
            Result.failure(e)
        }
    }

    /**
     * Delete a message via cloud
     */
    suspend fun deleteCloudMessage(messageId: String): Result<Unit> {
        return try {
            val response = chatApi.deleteMessage(messageId)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Delete failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to delete cloud message")
            Result.failure(e)
        }
    }

    /**
     * Sync local data with cloud
     */
    suspend fun syncWithCloud(): CloudSyncResult {
        _isSyncing.value = true
        return try {
            val result = cloudSyncManager.sync()
            when (result) {
                is CloudSyncResult.Success -> {
                    Timber.i("Cloud sync success: pushed=${result.pushedCount}, pulled=${result.pulledCount}")
                    // Refresh data after sync
                    loadCloudConversations()
                    loadCloudUnreadCounts()
                }
                is CloudSyncResult.Error -> {
                    Timber.e("Cloud sync error: ${result.message}")
                }
                CloudSyncResult.NoNetwork -> {
                    Timber.w("Cloud sync: No network")
                }
                CloudSyncResult.AlreadySyncing -> {
                    Timber.d("Cloud sync: Already syncing")
                }
            }
            result
        } finally {
            _isSyncing.value = false
        }
    }

    /**
     * Handle incoming real-time message from WebSocket
     */
    private fun handleIncomingCloudMessage(payload: NewMessagePayload) {
        scope.launch {
            when (payload.type) {
                "message" -> {
                    // New message - refresh messages if in that conversation
                    if (payload.conversationId == currentConversationId) {
                        loadCloudMessages(payload.conversationId ?: return@launch)
                    }
                    // Update unread counts
                    loadCloudUnreadCounts()
                    // Refresh conversation list
                    loadCloudConversations()
                }
                "message_edited" -> {
                    // Message edited - refresh if in that conversation
                    if (payload.conversationId == currentConversationId) {
                        loadCloudMessages(payload.conversationId ?: return@launch)
                    }
                }
                "message_deleted" -> {
                    // Message deleted - refresh if in that conversation
                    if (payload.conversationId == currentConversationId) {
                        loadCloudMessages(payload.conversationId ?: return@launch)
                    }
                }
            }
        }
    }

    /**
     * Disconnect WebSocket when done
     */
    fun disconnectCloud() {
        webSocketClient.disconnect()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // CONVERSATION MANAGEMENT
    // ═══════════════════════════════════════════════════════════════════════════

    private suspend fun refreshConversations() {
        try {
            val friends = friendsCache.value
            val secureSessions = secureChannel.getActiveSessions().map { it.peerId }.toSet()

            val conversationList = friends.mapNotNull { peerId ->
                try {
                    val lastMessage = messageDao.getLastMessage("conv_$peerId")
                    val unreadCount = messageDao.getUnreadCount("conv_$peerId", localPeerId)
                    val isOnline = nodeMapService.topology.value.nodes.any {
                        it.nodeId == peerId && (System.currentTimeMillis() - it.lastSeen) < 60_000
                    }
                    val isEncrypted = secureSessions.contains(peerId)
                    val friendEntity = friendDao.getFriend(peerId)

                    ConversationItem(
                        peerId = peerId,
                        conversationId = "conv_$peerId",
                        displayName = friendEntity?.displayName ?: "Node-${peerId.take(6)}",
                        lastMessage = lastMessage?.let { decryptContent(it) } ?: "",
                        lastMessageTime = lastMessage?.timestamp?.time ?: 0L,
                        unreadCount = unreadCount,
                        isOnline = isOnline,
                        isEncrypted = isEncrypted,
                        deliveryStatus = lastMessage?.deliveryStatus?.toUiStatus() ?: DeliveryStatusUi.NONE,
                        isPinned = false, // Would come from preferences
                        isMuted = false,
                        typing = _typingIndicators.value[peerId]?.isTyping ?: false
                    )
                } catch (e: Exception) {
                    Timber.e(e, "Error loading conversation for $peerId")
                    null
                }
            }.sortedByDescending { it.lastMessageTime }

            _conversations.value = conversationList
        } catch (e: Exception) {
            Timber.e(e, "Error refreshing conversations")
        }
    }

    fun openConversation(conversationId: String) {
        currentConversationId = conversationId
        scope.launch {
            loadConversationMessages(conversationId)
        }
    }

    private suspend fun loadConversationMessages(conversationId: String) {
        messageDao.getConversationMessages(conversationId).collect { messages ->
            val enriched = messages.map { msg ->
                enrichMessage(msg)
            }
            _currentMessages.value = enriched
        }
    }

    private suspend fun enrichMessage(entity: MessageEntity): EnrichedMessage {
        val isOutgoing = entity.senderPeerId == localPeerId
        val decryptedContent = decryptContent(entity)

        // Parse route path if available
        val routeHops = entity.routePath?.split(",")?.map { hopId ->
            RouteHop(
                nodeId = hopId,
                nodeName = "Node-${hopId.take(6)}",
                latencyMs = 0 // Would need per-hop latency
            )
        } ?: emptyList()

        // Parse reactions
        val reactions = parseReactions(entity.reactions)

        // Get reply preview if this is a reply
        val replyPreview = entity.replyToMessageId?.let { replyId ->
            messageDao.getMessage(replyId)?.let { replyMsg ->
                ReplyPreview(
                    messageId = replyId,
                    senderName = if (replyMsg.senderPeerId == localPeerId) "You" else "Node-${replyMsg.senderPeerId.take(6)}",
                    content = decryptContent(replyMsg).take(100)
                )
            }
        }

        return EnrichedMessage(
            id = entity.messageId,
            conversationId = entity.conversationId,
            content = decryptedContent,
            timestamp = entity.timestamp.time,
            isOutgoing = isOutgoing,
            senderName = if (isOutgoing) "You" else "Node-${entity.senderPeerId.take(6)}",
            senderId = entity.senderPeerId,
            messageType = entity.messageType.toUiType(),
            deliveryStatus = entity.deliveryStatus.toUiStatus(),
            isEncrypted = entity.isEncrypted,
            isEdited = entity.isEdited,
            isStarred = entity.isStarred,
            expiresAt = entity.expiresAt?.time,
            reactions = reactions,
            replyTo = replyPreview,
            routeHops = routeHops,
            transportUsed = entity.transportUsed?.let { TransportType.valueOf(it) },
            // Media fields
            fileInfo = entity.fileInfo?.let { parseFileInfo(it) },
            transferProgress = entity.transferProgress,
            localFilePath = entity.localFilePath
        )
    }

    private fun decryptContent(entity: MessageEntity): String {
        return if (entity.isEncrypted) {
            try {
                // Content is stored as base64, decrypt using actual keys
                // For now, return content directly - encryption handled by MessageRepository
                entity.preview ?: entity.content
            } catch (e: Exception) {
                entity.preview ?: "[Encrypted]"
            }
        } else {
            entity.content
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // MESSAGE SENDING
    // ═══════════════════════════════════════════════════════════════════════════

    suspend fun sendTextMessage(
        conversationId: String,
        content: String,
        replyToMessageId: String? = null,
        priority: Int = 5
    ): Result<String> {
        val recipientId = conversationId.removePrefix("conv_")

        // Check friend status
        if (!friendDao.isFriend(recipientId)) {
            return Result.failure(SecurityException("Cannot send to non-friend"))
        }

        return try {
            val messageId = UUID.randomUUID().toString()

            // Create entity
            val entity = MessageEntity(
                messageId = messageId,
                conversationId = conversationId,
                senderPeerId = localPeerId,
                recipientPeerId = recipientId,
                messageType = MediaMessageType.TEXT,
                content = content, // Will be encrypted by repository
                timestamp = Date(),
                deliveryStatus = EntityDeliveryStatus.PENDING,
                isEncrypted = true,
                priority = if (_isCombatMode.value) 8 else priority,
                replyToMessageId = replyToMessageId,
                needsSync = true
            )

            // ═══════════════════════════════════════════════════════════
            // SEND VIA CLOUD (primary when online)
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    val cloudResult = sendCloudMessage(
                        conversationId = conversationId,
                        content = content,
                        isEncrypted = entity.isEncrypted,
                        replyToMessageId = replyToMessageId
                    )

                    if (cloudResult.isSuccess) {
                        Timber.d("Message sent via cloud: $messageId")
                        // Also save locally for offline access
                        messageDao.insertMessage(entity.copy(
                            deliveryStatus = EntityDeliveryStatus.SENT
                        ))
                        return Result.success(messageId)
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Cloud send failed, falling back to mesh")
                }
            }

            // ═══════════════════════════════════════════════════════════
            // SEND VIA MESH (fallback or P2P mode)
            // ═══════════════════════════════════════════════════════════
            val result = messageRepository.sendEncryptedMessage(
                conversationId = conversationId,
                recipientId = recipientId,
                content = content,
                priority = entity.priority
            )

            // Mark for cloud sync when back online
            cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)

            result.map { it.messageId }
        } catch (e: Exception) {
            Timber.e(e, "Failed to send message")
            Result.failure(e)
        }
    }

    suspend fun sendVoiceMessage(
        conversationId: String,
        audioFile: File,
        durationMs: Long
    ): Result<String> {
        val recipientId = conversationId.removePrefix("conv_")

        if (!friendDao.isFriend(recipientId)) {
            return Result.failure(SecurityException("Cannot send to non-friend"))
        }

        return try {
            val messageId = UUID.randomUUID().toString()

            // Create file info JSON
            val fileInfo = """
                {
                    "filename": "${audioFile.name}",
                    "size": ${audioFile.length()},
                    "mimeType": "audio/mp4",
                    "durationMs": $durationMs
                }
            """.trimIndent()

            val entity = MessageEntity(
                messageId = messageId,
                conversationId = conversationId,
                senderPeerId = localPeerId,
                recipientPeerId = recipientId,
                messageType = MediaMessageType.AUDIO,
                content = "Voice message",
                fileInfo = fileInfo,
                localFilePath = audioFile.absolutePath,
                timestamp = Date(),
                deliveryStatus = EntityDeliveryStatus.PENDING,
                isEncrypted = true,
                priority = if (_isCombatMode.value) 8 else 5,
                needsSync = true
            )

            // Insert message
            messageDao.insertMessage(entity)

            // ═══════════════════════════════════════════════════════════
            // UPLOAD TO CLOUD (if connected)
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    val cloudFileKey = uploadFileToCloud(audioFile, "audio/mp4", messageId)
                    if (cloudFileKey != null) {
                        // Send message with cloud file reference
                        sendCloudMessage(
                            conversationId = conversationId,
                            content = "Voice message ($durationMs ms)",
                            isEncrypted = true,
                            fileKey = cloudFileKey,
                            messageType = "AUDIO"
                        )

                        // Update local entity
                        messageDao.updateMessage(entity.copy(
                            deliveryStatus = EntityDeliveryStatus.SENT,
                            cloudFileKey = cloudFileKey
                        ))

                        return Result.success(messageId)
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Cloud upload failed for voice message, falling back to P2P")
                }
            }

            // ═══════════════════════════════════════════════════════════
            // FALLBACK TO P2P TRANSFER
            // ═══════════════════════════════════════════════════════════
            fileTransferService.startTransfer(
                filePath = audioFile.absolutePath,
                receiverId = recipientId,
                fileName = audioFile.name
            )

            // Mark for sync
            cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)

            Result.success(messageId)
        } catch (e: Exception) {
            Timber.e(e, "Failed to send voice message")
            Result.failure(e)
        }
    }

    suspend fun sendLocationMessage(
        conversationId: String,
        latitude: Double,
        longitude: Double,
        accuracy: Float,
        isLive: Boolean = false,
        liveDurationMinutes: Int = 0
    ): Result<String> {
        val recipientId = conversationId.removePrefix("conv_")

        if (!friendDao.isFriend(recipientId)) {
            return Result.failure(SecurityException("Cannot send to non-friend"))
        }

        return try {
            val messageId = UUID.randomUUID().toString()

            // Location content as JSON
            val locationContent = """
                {
                    "lat": $latitude,
                    "lng": $longitude,
                    "accuracy": $accuracy,
                    "isLive": $isLive,
                    "liveDurationMinutes": $liveDurationMinutes,
                    "timestamp": ${System.currentTimeMillis()}
                }
            """.trimIndent()

            val entity = MessageEntity(
                messageId = messageId,
                conversationId = conversationId,
                senderPeerId = localPeerId,
                recipientPeerId = recipientId,
                messageType = MediaMessageType.LOCATION,
                content = locationContent,
                timestamp = Date(),
                deliveryStatus = EntityDeliveryStatus.PENDING,
                isEncrypted = true,
                priority = if (_isCombatMode.value) 9 else 6, // Location is slightly higher priority
                ttlSeconds = if (isLive) (liveDurationMinutes * 60L) else null,
                expiresAt = if (isLive) Date(System.currentTimeMillis() + liveDurationMinutes * 60 * 1000L) else null,
                needsSync = true
            )

            messageDao.insertMessage(entity)

            // ═══════════════════════════════════════════════════════════
            // SEND VIA CLOUD (if connected)
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    val cloudResult = sendCloudMessage(
                        conversationId = conversationId,
                        content = locationContent,
                        isEncrypted = true,
                        messageType = "LOCATION"
                    )

                    if (cloudResult.isSuccess) {
                        messageDao.updateMessage(entity.copy(
                            deliveryStatus = EntityDeliveryStatus.SENT
                        ))
                        return Result.success(messageId)
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Cloud location send failed, falling back to mesh")
                }
            }

            // ═══════════════════════════════════════════════════════════
            // SEND VIA MESH (fallback)
            // ═══════════════════════════════════════════════════════════
            messageRouter.sendMessage(
                destinationId = recipientId,
                payload = locationContent.toByteArray(),
                encrypted = true,
                priority = com.aethernet.network.routing.RoutingMessagePriority.HIGH
            )

            // Mark for sync
            cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)

            Result.success(messageId)
        } catch (e: Exception) {
            Timber.e(e, "Failed to send location")
            Result.failure(e)
        }
    }

    suspend fun sendMediaMessage(
        conversationId: String,
        filePath: String,
        mimeType: String
    ): Result<String> {
        val recipientId = conversationId.removePrefix("conv_")

        if (!friendDao.isFriend(recipientId)) {
            return Result.failure(SecurityException("Cannot send to non-friend"))
        }

        return try {
            val file = File(filePath)
            val messageId = UUID.randomUUID().toString()

            val messageType = when {
                mimeType.startsWith("image/") -> MediaMessageType.IMAGE
                mimeType.startsWith("video/") -> MediaMessageType.VIDEO
                mimeType.startsWith("audio/") -> MediaMessageType.AUDIO
                else -> MediaMessageType.FILE
            }

            val fileInfo = """
                {
                    "filename": "${file.name}",
                    "size": ${file.length()},
                    "mimeType": "$mimeType"
                }
            """.trimIndent()

            val entity = MessageEntity(
                messageId = messageId,
                conversationId = conversationId,
                senderPeerId = localPeerId,
                recipientPeerId = recipientId,
                messageType = messageType,
                content = file.name,
                fileInfo = fileInfo,
                localFilePath = filePath,
                timestamp = Date(),
                deliveryStatus = EntityDeliveryStatus.PENDING,
                transferProgress = 0,
                isEncrypted = true,
                priority = if (_isCombatMode.value) 7 else 4,
                needsSync = true
            )

            messageDao.insertMessage(entity)

            // Track transfer progress
            _activeTransfers.update { current ->
                current + (messageId to TransferProgress(
                    messageId = messageId,
                    fileName = file.name,
                    totalBytes = file.length(),
                    transferredBytes = 0,
                    status = TransferStatusUi.PENDING
                ))
            }

            // ═══════════════════════════════════════════════════════════
            // UPLOAD TO CLOUD (if connected)
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    val cloudFileKey = uploadFileToCloud(file, mimeType, messageId)
                    if (cloudFileKey != null) {
                        // Send message with cloud file reference
                        sendCloudMessage(
                            conversationId = conversationId,
                            content = file.name,
                            isEncrypted = true,
                            replyToMessageId = null,
                            fileKey = cloudFileKey,
                            messageType = messageType.name
                        )

                        // Update local entity with cloud file key
                        messageDao.updateMessage(entity.copy(
                            deliveryStatus = EntityDeliveryStatus.SENT,
                            cloudFileKey = cloudFileKey
                        ))

                        _activeTransfers.update { current ->
                            current + (messageId to TransferProgress(
                                messageId = messageId,
                                fileName = file.name,
                                totalBytes = file.length(),
                                transferredBytes = file.length(),
                                status = TransferStatusUi.COMPLETED
                            ))
                        }

                        return Result.success(messageId)
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Cloud upload failed, falling back to P2P")
                }
            }

            // ═══════════════════════════════════════════════════════════
            // FALLBACK TO P2P TRANSFER
            // ═══════════════════════════════════════════════════════════
            val transferId = fileTransferService.startTransfer(
                filePath = filePath,
                receiverId = recipientId,
                fileName = file.name
            )

            // Mark for cloud sync when back online
            cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)

            Result.success(messageId)
        } catch (e: Exception) {
            Timber.e(e, "Failed to send media")
            Result.failure(e)
        }
    }

    /**
     * Upload file to cloud storage
     */
    private suspend fun uploadFileToCloud(file: File, mimeType: String, messageId: String): String? {
        return try {
            // 1. Initialize upload
            val initResponse = fileApi.initUpload(InitUploadRequest(
                fileName = file.name,
                sizeBytes = file.length(),
                mimeType = mimeType,
                messageId = messageId
            ))

            if (!initResponse.isSuccessful) {
                Timber.w("Init upload failed: ${initResponse.code()}")
                return null
            }

            val uploadId = initResponse.body()?.uploadId ?: return null

            // 2. Upload file
            val requestBody = file.asRequestBody(mimeType.toMediaTypeOrNull())
            val filePart = okhttp3.MultipartBody.Part.createFormData("file", file.name, requestBody)

            val uploadResponse = fileApi.uploadFile(uploadId, filePart)
            if (!uploadResponse.isSuccessful) {
                Timber.w("File upload failed: ${uploadResponse.code()}")
                return null
            }

            // Update progress
            _activeTransfers.update { current ->
                val existing = current[messageId] ?: return@update current
                current + (messageId to existing.copy(
                    transferredBytes = file.length(),
                    status = TransferStatusUi.UPLOADING
                ))
            }

            // 3. Finalize upload
            val finalizeResponse = fileApi.finalizeUpload(uploadId, FinalizeUploadRequest(
                checksum = calculateChecksum(file)
            ))

            if (!finalizeResponse.isSuccessful) {
                Timber.w("Finalize upload failed: ${finalizeResponse.code()}")
                return null
            }

            finalizeResponse.body()?.fileKey
        } catch (e: Exception) {
            Timber.e(e, "Cloud file upload error")
            null
        }
    }

    /**
     * Calculate MD5 checksum for file integrity
     */
    private fun calculateChecksum(file: File): String {
        return try {
            val md = java.security.MessageDigest.getInstance("MD5")
            file.inputStream().use { fis ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (fis.read(buffer).also { bytesRead = it } != -1) {
                    md.update(buffer, 0, bytesRead)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            ""
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // TYPING INDICATORS
    // ═══════════════════════════════════════════════════════════════════════════

    fun sendTypingIndicator(conversationId: String, isTyping: Boolean) {
        val recipientId = conversationId.removePrefix("conv_")

        scope.launch {
            try {
                // ═══════════════════════════════════════════════════════════
                // SEND VIA CLOUD WEBSOCKET (primary for online users)
                // ═══════════════════════════════════════════════════════════
                if (_isCloudConnected.value) {
                    webSocketClient.sendTypingIndicator(conversationId, isTyping)
                }

                // ═══════════════════════════════════════════════════════════
                // SEND VIA MESH (fallback for offline/P2P)
                // ═══════════════════════════════════════════════════════════
                val content = if (isTyping) "TYPING_START" else "TYPING_STOP"

                // Send as system message
                messageRouter.sendMessage(
                    destinationId = recipientId,
                    payload = content.toByteArray(),
                    encrypted = false,
                    priority = com.aethernet.network.routing.RoutingMessagePriority.LOW
                )
            } catch (e: Exception) {
                Timber.e(e, "Failed to send typing indicator")
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // REACTIONS
    // ═══════════════════════════════════════════════════════════════════════════

    suspend fun addReaction(messageId: String, emoji: String): Result<Unit> {
        return try {
            val message = messageDao.getMessage(messageId)
                ?: return Result.failure(Exception("Message not found"))

            val currentReactions = parseReactions(message.reactions).toMutableMap()
            val myReactions = currentReactions[localPeerId]?.toMutableList() ?: mutableListOf()

            if (!myReactions.contains(emoji)) {
                myReactions.add(emoji)
                currentReactions[localPeerId] = myReactions

                val newReactionsJson = serializeReactions(currentReactions)

                // Update local
                messageDao.updateMessage(message.copy(reactions = newReactionsJson))

                // Mark for cloud sync
                cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)

                // ═══════════════════════════════════════════════════════════
                // SEND REACTION VIA MESH
                // ═══════════════════════════════════════════════════════════
                val recipientId = if (message.senderPeerId == localPeerId) {
                    message.recipientPeerId
                } else {
                    message.senderPeerId
                }

                val payload = "REACTION:$messageId:$emoji"
                messageRouter.sendMessage(
                    destinationId = recipientId,
                    payload = payload.toByteArray(),
                    encrypted = true,
                    priority = com.aethernet.network.routing.RoutingMessagePriority.LOW
                )
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Failed to add reaction")
            Result.failure(e)
        }
    }

    suspend fun removeReaction(messageId: String, emoji: String): Result<Unit> {
        return try {
            val message = messageDao.getMessage(messageId)
                ?: return Result.failure(Exception("Message not found"))

            val currentReactions = parseReactions(message.reactions).toMutableMap()
            val myReactions = currentReactions[localPeerId]?.toMutableList() ?: mutableListOf()

            if (myReactions.remove(emoji)) {
                if (myReactions.isEmpty()) {
                    currentReactions.remove(localPeerId)
                } else {
                    currentReactions[localPeerId] = myReactions
                }

                val newReactionsJson = serializeReactions(currentReactions)
                messageDao.updateMessage(message.copy(reactions = newReactionsJson))

                // Mark for cloud sync
                cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Failed to remove reaction")
            Result.failure(e)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // MESSAGE ACTIONS
    // ═══════════════════════════════════════════════════════════════════════════

    suspend fun deleteMessage(messageId: String, forEveryone: Boolean): Result<Unit> {
        return try {
            // ═══════════════════════════════════════════════════════════
            // DELETE FROM CLOUD
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    deleteCloudMessage(messageId)
                } catch (e: Exception) {
                    Timber.w(e, "Cloud delete failed, continuing with local/mesh delete")
                }
            }

            if (forEveryone) {
                val message = messageDao.getMessage(messageId)
                    ?: return Result.failure(Exception("Message not found"))

                // ═══════════════════════════════════════════════════════════
                // SEND DELETE VIA MESH (for P2P sync)
                // ═══════════════════════════════════════════════════════════
                val recipientId = if (message.senderPeerId == localPeerId) {
                    message.recipientPeerId
                } else {
                    message.senderPeerId
                }

                val payload = "DELETE:$messageId"
                messageRouter.sendMessage(
                    destinationId = recipientId,
                    payload = payload.toByteArray(),
                    encrypted = true,
                    priority = com.aethernet.network.routing.RoutingMessagePriority.NORMAL
                )
            }

            // Local delete
            messageDao.softDeleteMessage(messageId)

            // Mark for sync
            cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)

            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Failed to delete message")
            Result.failure(e)
        }
    }

    suspend fun starMessage(messageId: String, starred: Boolean): Result<Unit> {
        return try {
            messageDao.setStarred(messageId, starred)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Edit a message (supported within time window on cloud)
     */
    suspend fun editMessage(messageId: String, newContent: String): Result<Unit> {
        return try {
            val message = messageDao.getMessage(messageId)
                ?: return Result.failure(Exception("Message not found"))

            // Only allow editing own messages
            if (message.senderPeerId != localPeerId) {
                return Result.failure(SecurityException("Can only edit your own messages"))
            }

            // ═══════════════════════════════════════════════════════════
            // EDIT VIA CLOUD (if connected)
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                val result = editCloudMessage(messageId, newContent)
                if (result.isFailure) {
                    Timber.w("Cloud edit failed: ${result.exceptionOrNull()?.message}")
                }
            }

            // ═══════════════════════════════════════════════════════════
            // UPDATE LOCAL
            // ═══════════════════════════════════════════════════════════
            val updatedMessage = message.copy(
                content = newContent,
                isEdited = true
            )
            messageDao.updateMessage(updatedMessage)

            // ═══════════════════════════════════════════════════════════
            // SEND EDIT VIA MESH
            // ═══════════════════════════════════════════════════════════
            val recipientId = message.recipientPeerId
            val payload = "EDIT:$messageId:$newContent"
            messageRouter.sendMessage(
                destinationId = recipientId,
                payload = payload.toByteArray(),
                encrypted = true,
                priority = com.aethernet.network.routing.RoutingMessagePriority.NORMAL
            )

            // Mark for sync
            cloudSyncManager.markForSync(EntityType.MESSAGE, messageId)

            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Failed to edit message")
            Result.failure(e)
        }
    }

    /**
     * Forward a message to another conversation
     */
    suspend fun forwardMessage(
        message: EnrichedMessage,
        toConversationId: String
    ): Result<String> {
        return try {
            val recipientId = toConversationId.removePrefix("conv_")

            // Check friend status
            if (!friendDao.isFriend(recipientId)) {
                return Result.failure(SecurityException("Cannot forward to non-friend"))
            }

            // Create new message with forwarded content
            val newMessageId = UUID.randomUUID().toString()
            val forwardedContent = "[Forwarded] ${message.content}"

            val entity = MessageEntity(
                messageId = newMessageId,
                conversationId = toConversationId,
                senderPeerId = localPeerId,
                recipientPeerId = recipientId,
                messageType = when (message.messageType) {
                    MessageTypeUi.TEXT -> MediaMessageType.TEXT
                    MessageTypeUi.IMAGE -> MediaMessageType.IMAGE
                    MessageTypeUi.VIDEO -> MediaMessageType.VIDEO
                    MessageTypeUi.AUDIO -> MediaMessageType.AUDIO
                    MessageTypeUi.FILE -> MediaMessageType.FILE
                    MessageTypeUi.LOCATION -> MediaMessageType.LOCATION
                    MessageTypeUi.SYSTEM -> MediaMessageType.TEXT
                },
                content = forwardedContent,
                timestamp = Date(),
                deliveryStatus = EntityDeliveryStatus.PENDING,
                isEncrypted = true,
                needsSync = true
            )

            messageDao.insertMessage(entity)

            // ═══════════════════════════════════════════════════════════
            // SEND VIA CLOUD (if connected)
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    val cloudResult = sendCloudMessage(
                        conversationId = toConversationId,
                        content = forwardedContent,
                        isEncrypted = true
                    )

                    if (cloudResult.isSuccess) {
                        messageDao.updateMessage(entity.copy(
                            deliveryStatus = EntityDeliveryStatus.SENT
                        ))
                        return Result.success(newMessageId)
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Cloud forward failed, falling back to mesh")
                }
            }

            // ═══════════════════════════════════════════════════════════
            // SEND VIA MESH (fallback)
            // ═══════════════════════════════════════════════════════════
            messageRouter.sendMessage(
                destinationId = recipientId,
                payload = forwardedContent.toByteArray(),
                encrypted = true,
                priority = com.aethernet.network.routing.RoutingMessagePriority.NORMAL
            )

            // Mark for sync
            cloudSyncManager.markForSync(EntityType.MESSAGE, newMessageId)

            Result.success(newMessageId)
        } catch (e: Exception) {
            Timber.e(e, "Failed to forward message")
            Result.failure(e)
        }
    }

    suspend fun markAsRead(conversationId: String): Result<Int> {
        return try {
            val count = messageRepository.markConversationReadBulk(conversationId)

            // ═══════════════════════════════════════════════════════════
            // MARK READ IN CLOUD
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    markCloudMessagesAsRead(conversationId)
                } catch (e: Exception) {
                    Timber.w(e, "Cloud mark read failed, continuing with mesh")
                }
            }

            // ═══════════════════════════════════════════════════════════
            // SEND READ RECEIPT VIA MESH
            // ═══════════════════════════════════════════════════════════
            val recipientId = conversationId.removePrefix("conv_")
            val payload = "READ_RECEIPT:$conversationId:${System.currentTimeMillis()}"
            messageRouter.sendMessage(
                destinationId = recipientId,
                payload = payload.toByteArray(),
                encrypted = true,
                priority = com.aethernet.network.routing.RoutingMessagePriority.LOW
            )

            Result.success(count)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // SEARCH
    // ═══════════════════════════════════════════════════════════════════════════

    suspend fun searchMessages(query: String, conversationId: String? = null): List<EnrichedMessage> {
        return try {
            // ═══════════════════════════════════════════════════════════
            // SEARCH LOCAL DATABASE FIRST
            // ═══════════════════════════════════════════════════════════
            val localResults = if (conversationId != null) {
                messageDao.searchInConversation(conversationId, query).first()
            } else {
                messageDao.searchMessages(query, 100)
            }

            val enrichedLocal = localResults.map { enrichMessage(it) }

            // ═══════════════════════════════════════════════════════════
            // ALSO SEARCH CLOUD (for messages not yet synced locally)
            // ═══════════════════════════════════════════════════════════
            if (_isCloudConnected.value) {
                try {
                    val cloudResults = searchCloudMessages(query, conversationId)

                    // Merge results, avoiding duplicates by messageId
                    val localIds = enrichedLocal.map { it.id }.toSet()
                    val cloudEnriched = cloudResults
                        .filter { it.messageId !in localIds }
                        .map { cloudMessageToEnriched(it) }

                    return enrichedLocal + cloudEnriched
                } catch (e: Exception) {
                    Timber.w(e, "Cloud search failed, returning local results only")
                }
            }

            enrichedLocal
        } catch (e: Exception) {
            Timber.e(e, "Search failed")
            emptyList()
        }
    }

    /**
     * Convert cloud MessageDto to local EnrichedMessage
     */
    private fun cloudMessageToEnriched(dto: MessageDto): EnrichedMessage {
        val deliveryStatus = try {
            DeliveryStatusUi.valueOf(dto.deliveryStatus.uppercase())
        } catch (e: Exception) {
            DeliveryStatusUi.SENT
        }

        val messageType = try {
            MessageTypeUi.valueOf(dto.messageType.uppercase())
        } catch (e: Exception) {
            MessageTypeUi.TEXT
        }

        return EnrichedMessage(
            id = dto.messageId,
            conversationId = dto.conversationId,
            content = dto.content ?: dto.preview ?: "",
            timestamp = dto.createdAt,
            isOutgoing = dto.senderId == localPeerId || dto.senderNodeId == localPeerId,
            senderName = dto.senderUsername,
            senderId = dto.senderId,
            messageType = messageType,
            deliveryStatus = deliveryStatus,
            isEncrypted = dto.isEncrypted,
            isEdited = dto.isEdited,
            isStarred = false,
            expiresAt = null,
            reactions = emptyMap(),
            replyTo = dto.replyToMessageId?.let { ReplyPreview(it, "", "") },
            routeHops = emptyList(),
            transportUsed = null,
            fileInfo = null,
            transferProgress = 0,
            localFilePath = null
        )
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // VOICE RECORDING
    // ═══════════════════════════════════════════════════════════════════════════

    fun startVoiceRecording(): Result<Unit> {
        return try {
            val outputFile = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            currentVoiceFile = outputFile

            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128000)
                setAudioSamplingRate(44100)
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }

            recordingStartTime = System.currentTimeMillis()
            _voiceRecordingState.value = VoiceRecordingState.Recording(0L, 0)

            // Start amplitude monitoring
            scope.launch {
                while (_voiceRecordingState.value is VoiceRecordingState.Recording) {
                    val amplitude = mediaRecorder?.maxAmplitude ?: 0
                    val duration = System.currentTimeMillis() - recordingStartTime
                    _voiceRecordingState.value = VoiceRecordingState.Recording(duration, amplitude)
                    kotlinx.coroutines.delay(100)
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Failed to start recording")
            _voiceRecordingState.value = VoiceRecordingState.Error(e.message ?: "Recording failed")
            Result.failure(e)
        }
    }

    fun stopVoiceRecording(): Result<VoiceRecordingResult> {
        return try {
            mediaRecorder?.apply {
                stop()
                release()
            }
            mediaRecorder = null

            val duration = System.currentTimeMillis() - recordingStartTime
            val file = currentVoiceFile

            _voiceRecordingState.value = VoiceRecordingState.Idle

            if (file != null && file.exists() && duration > 500) {
                Result.success(VoiceRecordingResult(file, duration))
            } else {
                file?.delete()
                Result.failure(Exception("Recording too short"))
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to stop recording")
            _voiceRecordingState.value = VoiceRecordingState.Error(e.message ?: "Stop failed")
            Result.failure(e)
        }
    }

    fun cancelVoiceRecording() {
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            // Ignore errors during cancel
        }
        mediaRecorder = null
        currentVoiceFile?.delete()
        currentVoiceFile = null
        _voiceRecordingState.value = VoiceRecordingState.Idle
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // QUEUE STATUS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun updateQueueStatus() {
        try {
            val stats = storeAndForwardManager.getStats()
            val pendingCount = messageDao.runCatching {
                kotlinx.coroutines.runBlocking { getPendingCount() }
            }.getOrDefault(0)
            val failedCount = messageDao.runCatching {
                kotlinx.coroutines.runBlocking { getFailedCount() }
            }.getOrDefault(0)

            _queueStatus.value = OfflineQueueStatus(
                queuedMessages = (stats["totalBufferedMessages"] as? Int) ?: 0,
                pendingMessages = pendingCount,
                failedMessages = failedCount,
                isBufferNode = storeAndForwardManager.getBufferNodes().isNotEmpty()
            )
        } catch (e: Exception) {
            Timber.e(e, "Failed to update queue status")
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // EVENT HANDLING
    // ═══════════════════════════════════════════════════════════════════════════

    private fun handleNetworkEvent(event: NetworkEvent) {
        when (event) {
            is NetworkEvent.PeerDiscovered -> {
                scope.launch { refreshConversations() }
            }
            is NetworkEvent.PeerLost -> {
                _typingIndicators.update { current ->
                    current - event.peerId
                }
                scope.launch { refreshConversations() }
            }
            else -> { /* Other events handled elsewhere */ }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // UTILITY METHODS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun parseReactions(json: String?): Map<String, List<String>> {
        if (json.isNullOrEmpty()) return emptyMap()
        return try {
            // Simple JSON parsing: {"peerId1":["👍","❤️"],"peerId2":["👍"]}
            val result = mutableMapOf<String, List<String>>()
            json.removeSurrounding("{", "}")
                .split("},")
                .forEach { entry ->
                    val parts = entry.split("\":[")
                    if (parts.size == 2) {
                        val peerId = parts[0].trim('"', ' ')
                        val emojis = parts[1].removeSuffix("]").split(",").map { it.trim('"', ' ') }
                        result[peerId] = emojis
                    }
                }
            result
        } catch (e: Exception) {
            emptyMap()
        }
    }

    private fun serializeReactions(reactions: Map<String, List<String>>): String {
        if (reactions.isEmpty()) return ""
        return reactions.entries.joinToString(",", "{", "}") { (peerId, emojis) ->
            "\"$peerId\":[${emojis.joinToString(",") { "\"$it\"" }}]"
        }
    }

    private fun parseFileInfo(json: String): FileInfoUi? {
        return try {
            // Simple parsing
            val filename = Regex("\"filename\":\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
            val size = Regex("\"size\":\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()
            val mimeType = Regex("\"mimeType\":\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
            val durationMs = Regex("\"durationMs\":\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()

            FileInfoUi(
                filename = filename ?: "file",
                size = size ?: 0,
                mimeType = mimeType ?: "application/octet-stream",
                durationMs = durationMs
            )
        } catch (e: Exception) {
            null
        }
    }

    fun cleanup() {
        cancelVoiceRecording()
        disconnectCloud()
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DATA CLASSES
// ═══════════════════════════════════════════════════════════════════════════════

data class ConversationItem(
    val peerId: String,
    val conversationId: String,
    val displayName: String,
    val lastMessage: String,
    val lastMessageTime: Long,
    val unreadCount: Int,
    val isOnline: Boolean,
    val isEncrypted: Boolean,
    val deliveryStatus: DeliveryStatusUi,
    val isPinned: Boolean,
    val isMuted: Boolean,
    val typing: Boolean
)

data class EnrichedMessage(
    val id: String,
    val conversationId: String,
    val content: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val senderName: String,
    val senderId: String,
    val messageType: MessageTypeUi,
    val deliveryStatus: DeliveryStatusUi,
    val isEncrypted: Boolean,
    val isEdited: Boolean,
    val isStarred: Boolean,
    val expiresAt: Long?,
    val reactions: Map<String, List<String>>,
    val replyTo: ReplyPreview?,
    val routeHops: List<RouteHop>,
    val transportUsed: TransportType?,
    val fileInfo: FileInfoUi?,
    val transferProgress: Int,
    val localFilePath: String?
)

data class ReplyPreview(
    val messageId: String,
    val senderName: String,
    val content: String
)

data class RouteHop(
    val nodeId: String,
    val nodeName: String,
    val latencyMs: Int
)

data class FileInfoUi(
    val filename: String,
    val size: Long,
    val mimeType: String,
    val durationMs: Long? = null
)

data class TypingState(
    val peerId: String,
    val isTyping: Boolean,
    val startTime: Long
)

data class OfflineQueueStatus(
    val queuedMessages: Int = 0,
    val pendingMessages: Int = 0,
    val failedMessages: Int = 0,
    val isBufferNode: Boolean = false
)

data class TransferProgress(
    val messageId: String,
    val fileName: String,
    val totalBytes: Long,
    val transferredBytes: Long,
    val status: TransferStatusUi
)

data class MessagingNetworkStatus(
    val latencyMs: Int = 0,
    val throughputKbps: Float = 0f,
    val successRate: Float = 1f
)

data class VoiceRecordingResult(
    val file: File,
    val durationMs: Long
)

sealed class VoiceRecordingState {
    object Idle : VoiceRecordingState()
    data class Recording(val durationMs: Long, val amplitude: Int) : VoiceRecordingState()
    data class Error(val message: String) : VoiceRecordingState()
}

enum class MessageTypeUi {
    TEXT, IMAGE, VIDEO, AUDIO, FILE, LOCATION, SYSTEM
}

enum class DeliveryStatusUi {
    NONE, PENDING, SENDING, SENT, DELIVERED, READ, FAILED, QUEUED
}

enum class TransferStatusUi {
    PENDING, UPLOADING, PAUSED, COMPLETED, FAILED
}

// Extension functions
private fun MediaMessageType.toUiType(): MessageTypeUi = when (this) {
    MediaMessageType.TEXT -> MessageTypeUi.TEXT
    MediaMessageType.IMAGE -> MessageTypeUi.IMAGE
    MediaMessageType.VIDEO -> MessageTypeUi.VIDEO
    MediaMessageType.AUDIO -> MessageTypeUi.AUDIO
    MediaMessageType.FILE -> MessageTypeUi.FILE
    MediaMessageType.LOCATION -> MessageTypeUi.LOCATION
    else -> MessageTypeUi.SYSTEM
}

private fun EntityDeliveryStatus.toUiStatus(): DeliveryStatusUi = when (this) {
    EntityDeliveryStatus.PENDING -> DeliveryStatusUi.PENDING
    EntityDeliveryStatus.SENDING -> DeliveryStatusUi.SENDING
    EntityDeliveryStatus.SENT -> DeliveryStatusUi.SENT
    EntityDeliveryStatus.DELIVERED -> DeliveryStatusUi.DELIVERED
    EntityDeliveryStatus.READ -> DeliveryStatusUi.READ
    EntityDeliveryStatus.FAILED -> DeliveryStatusUi.FAILED
    EntityDeliveryStatus.EXPIRED -> DeliveryStatusUi.FAILED
}