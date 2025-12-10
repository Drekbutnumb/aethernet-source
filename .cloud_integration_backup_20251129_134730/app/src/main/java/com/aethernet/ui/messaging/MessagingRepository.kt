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
    private val telemetryAggregator: TelemetryAggregator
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
    
    init {
        startDataCollection()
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
            
            // Use repository for encryption + sending
            val result = messageRepository.sendEncryptedMessage(
                conversationId = conversationId,
                recipientId = recipientId,
                content = content,
                priority = entity.priority
            )
            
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
            
            // Start file transfer
            fileTransferService.startTransfer(
                filePath = audioFile.absolutePath,
                receiverId = recipientId,
                fileName = audioFile.name
            )
            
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
            
            // Send via router
            messageRouter.sendMessage(
                destinationId = recipientId,
                payload = locationContent.toByteArray(),
                encrypted = true,
                priority = com.aethernet.network.routing.RoutingMessagePriority.HIGH
            )
            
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
            
            // Start transfer
            val transferId = fileTransferService.startTransfer(
                filePath = filePath,
                receiverId = recipientId,
                fileName = file.name
            )
            
            Result.success(messageId)
        } catch (e: Exception) {
            Timber.e(e, "Failed to send media")
            Result.failure(e)
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // TYPING INDICATORS
    // ═══════════════════════════════════════════════════════════════════════════
    
    fun sendTypingIndicator(conversationId: String, isTyping: Boolean) {
        val recipientId = conversationId.removePrefix("conv_")
        
        scope.launch {
            try {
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
                
                // Send reaction to peer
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
            if (forEveryone) {
                val message = messageDao.getMessage(messageId)
                    ?: return Result.failure(Exception("Message not found"))
                
                // Send delete command to peer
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
    
    suspend fun markAsRead(conversationId: String): Result<Int> {
        return try {
            val count = messageRepository.markConversationReadBulk(conversationId)
            
            // Send read receipts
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
            val results = if (conversationId != null) {
                messageDao.searchInConversation(conversationId, query).first()
            } else {
                messageDao.searchMessages(query, 100)
            }
            
            results.map { enrichMessage(it) }
        } catch (e: Exception) {
            Timber.e(e, "Search failed")
            emptyList()
        }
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
