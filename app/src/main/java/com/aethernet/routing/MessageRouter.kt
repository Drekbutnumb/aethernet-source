package com.aethernet.network.routing

import com.aethernet.core.NodeIdentityManager
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.network.connection.PeerInfo
import com.aethernet.network.connection.PeerCapability
import com.aethernet.network.routing.Route
import com.aethernet.network.core.Transport
import com.aethernet.core.TransportType
import com.aethernet.network.core.toTransportMetrics
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.security.KeyManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.peer.PeerRepository
import com.aethernet.security.DiscoveryAnnouncement
import com.aethernet.security.DiscoveryCodec
import com.aethernet.security.EncryptionCodec
import com.aethernet.security.ProtocolCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import com.aethernet.transport.congestion.DualWindowCongestionController
import com.aethernet.security.ProtocolMessage
import com.aethernet.security.ProtocolMessageType
import com.aethernet.security.MessageFlags
import com.aethernet.security.RouteInfo
import com.aethernet.security.RoutingCodec

// Store-and-Forward integration for offline peers
import com.aethernet.messaging.MultiTransportDuplicator
import com.aethernet.messaging.DeliveryRedundancyMode
import com.aethernet.network.routing.AdaptiveRoutingEngine 
import kotlinx.coroutines.delay
import dagger.Lazy
sealed class SendResult {
    data class Success(val sequenceNumber: Int) : SendResult()
    data class Failure(val reason: String) : SendResult()
}
/**
 * Message router handles end-to-end message delivery across the mesh network
 * Integrates protocol encoding/decoding, routing, and transport management
 */
@Singleton
class MessageRouter @Inject constructor(
    private val transports: Map<TransportType, @JvmSuppressWildcards Transport>,
    private val protocolCodec: ProtocolCodec,
    private val encryptionCodec: EncryptionCodec,
    private val identityManager: NodeIdentityManager,
    private val peerManager: PeerManager? = null,
    private val routingTable: RoutingTable? = null,
    private val connectionManager: ConnectionManager? = null,
    private val secureChannel: SecureChannel? = null,
    private val keyManager: KeyManager? = null,
    private val routingEngine: RoutingEngine? = null,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val nodeMapService: NodeMapService,
    private val securityEnforcement: com.aethernet.security.SecurityEnforcement,
    private val eventBus: com.aethernet.network.orchestrator.NetworkEventBus,
    private val peerRepository: PeerRepository,
    private val congestionController: DualWindowCongestionController,
    private val partitionDetector: com.aethernet.network.partition.PartitionDetector,
    private val partitionQueue: com.aethernet.network.partition.PartitionAwareQueue,
    private val friendDao: com.aethernet.data.db.dao.FriendDao,
    private val tunnelManager: dagger.Lazy<com.aethernet.gateway.TunnelOverMeshManager>,
    private val policyManager: com.aethernet.policy.manager.PolicyManager,  // ✅ ADDED: Policy enforcement
    // Optional utility integrations (performance-safe)
    private val storeAndForwardManager: StoreAndForwardManager? = null,
    private val multiTransportDuplicator: MultiTransportDuplicator? = null,
    // Optional: Memory pressure management
    private val memoryPressureManager: com.aethernet.memory.MemoryPressureManager? = null
) {
    private val localPeerId: String = identityManager.localNodeId

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sequenceCounter = AtomicInteger(0)
    private val pendingMessages = ConcurrentHashMap<Int, PendingMessage>()
    private val messageCache = ConcurrentHashMap<String, Long>() // De-duplication cache

    private val _receivedMessages = MutableSharedFlow<ReceivedMessage>(
        replay = 0,
        extraBufferCapacity = 100
    )
    val receivedMessages: SharedFlow<ReceivedMessage> = _receivedMessages.asSharedFlow()

    private val _routingErrors = MutableSharedFlow<RoutingError>(
        replay = 0,
        extraBufferCapacity = 50
    )
    val routingErrors: SharedFlow<RoutingError> = _routingErrors.asSharedFlow()

    private var isRunning = false
    suspend fun handleTransportSwitch(sessionId: String, oldTransport: TransportType, newTransport: TransportType) {
        // Update routing tables for transport change
        Timber.i("Router handling transport switch: $sessionId from $oldTransport to $newTransport")
    }
    /**
     * Start message router
     *
     * ENHANCEMENT: Includes memory-aware cache cleanup
     */
    fun start() {
        if (isRunning) return
        isRunning = true

        // ENHANCEMENT: Start memory-aware cache cleanup job
        if (memoryPressureManager != null) {
            scope.launch {
                while (isRunning) {
                    delay(60_000L)  // Every 60 seconds

                    // Get adaptive cache limit based on memory pressure
                    val baseCacheLimit = 1000
                    val adaptiveLimit = memoryPressureManager.getAdaptiveCacheLimit(baseCacheLimit)

                    // Trim caches if they exceed adaptive limit
                    if (messageCache.size > adaptiveLimit) {
                        val toRemove = messageCache.size - adaptiveLimit
                        val oldestEntries = messageCache.entries
                            .sortedBy { it.value }
                            .take(toRemove)
                        oldestEntries.forEach { messageCache.remove(it.key) }

                        Timber.i("Cache trimmed: removed $toRemove entries (pressure: ${memoryPressureManager.getMemoryPressure()}%)")
                    }
                }
            }
        }

        transports.values.forEach { transport ->
            scope.launch {
                transport.receiveData()
                    .catch { e ->
                        _routingErrors.emit(
                            RoutingError("Transport receive error", e.message ?: "Unknown")
                        )
                    }
                    .collect { transportData ->
                        // Phase 2B: Extract metrics and feed to AI + NodeMapService
                        try {
                            val metrics = transportData.toTransportMetrics()
                            val peerId = transportData.peerId

                            // Feed real metrics to AI for node scoring
                            ai.updateNodePerformance(
                                nodeId = peerId,
                                success = true,
                                latency = metrics.latencyMs ?: 100L,
                                wasRetry = false
                            )

                            // Feed metrics to NodeMapService for topology awareness
                            nodeMapService.ingestTransportMetrics(peerId, metrics, true)

                            // Update link-level metrics in routing engine
                            (routingEngine as? AdaptiveRoutingEngine)?.reportRouteSuccess(
                                destination = localPeerId,
                                nextHop = peerId,
                                latencyMs = metrics.latencyMs ?: 100L
                            )

                        } catch (e: Exception) {
                            Timber.w(e, "Failed to extract transport metrics")
                        }

                        handleIncomingData(transportData.data, transportData.peerId)
                    }
            }
        }
    }
    /**
     * Stop message router
     */
    fun stop() {
        isRunning = false
        scope.cancel()
        pendingMessages.clear()
        messageCache.clear()
    }

    /**
     * Send message to destination (PeerInfo-aware version with capability checks)
     */
    suspend fun sendMessage(
        peerInfo: PeerInfo,
        payload: ByteArray,
        route: Route? = null,
        encrypted: Boolean = false,
        priority: RoutingMessagePriority = RoutingMessagePriority.NORMAL
    ): SendResult {
        // ✅ Check encryption requirements
        if (encrypted && peerInfo.publicKey == null) {
            Timber.w("Cannot send encrypted message to ${peerInfo.peerId}: no public key")
            return SendResult.Failure("Peer has no encryption key")
        }

        // ✅ Check file transfer capability if payload is large (likely file chunk)
        if (payload.size > 10000 && !peerInfo.capabilities.contains(PeerCapability.FILE_TRANSFER)) {
            Timber.w("Peer ${peerInfo.peerId} doesn't support file transfer")
            return SendResult.Failure("Peer lacks file transfer capability")
        }

        // Store peer info
        peerRepository.put(peerInfo)

        // Delegate to existing sendMessage logic
        return sendMessage(
            destinationId = peerInfo.peerId,
            payload = payload,
            route = route,
            encrypted = encrypted,
            priority = priority
        )
    }

    /**
     * Send message to destination
     */
    suspend fun sendMessage(
        destinationId: String,
        payload: ByteArray,
        route: Route? = null,
        encrypted: Boolean = false,
        priority: RoutingMessagePriority = RoutingMessagePriority.NORMAL
    ): SendResult {
        val sequenceNumber = sequenceCounter.incrementAndGet()

        return try {
            // PERFORMANCE OPTIMIZATION: Check if peer is reachable BEFORE expensive signing/encryption
            // If unreachable and store-and-forward is available, queue immediately and return
            if (storeAndForwardManager != null) {
                // Check if any transport has discovered this peer (quick connectivity check)
                val peerIsDiscovered = transports.values.any { transport ->
                    transport.getDiscoveredPeers().any { it.peerId == destinationId }
                }

                if (!peerIsDiscovered) {
                    val buffered = storeAndForwardManager.bufferMessage(
                        messageId = "msg_${sequenceNumber}_${System.currentTimeMillis()}",
                        destinationId = destinationId,
                        payload = payload,
                        priority = when (priority) {
                            RoutingMessagePriority.CRITICAL -> 10
                            RoutingMessagePriority.HIGH -> 6
                            RoutingMessagePriority.NORMAL -> 5
                            RoutingMessagePriority.LOW -> 3
                        },
                        ttlMs = 3600000L  // 1 hour
                    )

                    return if (buffered) {
                        Timber.i("Message queued for undiscovered peer $destinationId (store-and-forward)")
                        SendResult.Success(sequenceNumber)  // Queued successfully
                    } else {
                        SendResult.Failure("Peer undiscovered and buffer full")
                    }
                }
            }

            // STEP 0: Intercept internet requests - route through gateway
            val payloadStr = String(payload).takeWhile { it !in setOf('\n', '|', '\u0000') }
            if (payloadStr.startsWith("http://") || payloadStr.startsWith("https://")) {
                Timber.d("Internet request detected in sendMessage: $payloadStr")

                val response = tunnelManager.get().sendToInternet(
                    payload = payload,
                    meta = com.aethernet.gateway.InternetRequestMeta(
                        url = payloadStr,
                        qos = com.aethernet.gateway.QosPreferences.balanced()
                    )
                )

                if (response.success) {
                    Timber.i("Internet request routed through gateway successfully")
                    return SendResult.Success(sequenceNumber)
                } else {
                    Timber.w("Gateway unavailable (${response.error}) - continuing to mesh routing")
                    // Fall through to mesh routing if no gateway
                }
            }

            // STEP 1: Sign the payload
            val signature = securityEnforcement.signData(payload)

            // STEP 2: Encrypt if requested and extract crypto metadata
            val encryptionResult = if (encrypted) {
                securityEnforcement.encryptMessage(payload, destinationId)
                    ?: return SendResult.Failure("Encryption failed")
            } else {
                null
            }

            val finalPayload = encryptionResult?.ciphertext ?: payload

            // STEP 3: Create protocol message with signature and crypto metadata
            val metadata = mutableMapOf<String, Any>("signature" to signature)

            // Add real crypto metadata from encryption
            encryptionResult?.let {
                metadata["iv"] = it.iv
                metadata["sequenceNumber"] = it.sequenceNumber
                metadata["sessionId"] = it.sessionId
                metadata["timestamp"] = it.timestamp
                metadata["encryptionKeyId"] = it.sessionId  // Use sessionId as keyId
            }

            val message = ProtocolMessage(
                type = ProtocolMessageType.DATA,
                sourceId = localPeerId,
                destinationId = destinationId,
                payload = finalPayload,
                sequenceNumber = sequenceNumber,
                flags = if (encrypted) MessageFlags.ENCRYPTED else MessageFlags.NONE,
                metadata = metadata
            )

            // STEP 4: Encode
            val encoded = protocolCodec.encode(message)

            // STEP 5: Determine route using AI if not provided
            val selectedRoute = route ?: selectBestRoute(destinationId)
            val nextHop = selectedRoute?.nextHop ?: destinationId

            // STEP 6: Select best transport using AI and priority
            val transport = selectTransport(nextHop, priority)
                ?: return SendResult.Failure("No available transport for $nextHop")

            // STEP 7: Ensure transport connected
            if (!transport.isConnected()) {
                val connected = transport.connect(nextHop, 5000L)
                if (!connected) {
                    reportSendResult(nextHop, transport.type, success = false, latency = 0, payloadSize = encoded.size, wasRetry = false)
                    return SendResult.Failure("Failed to connect to $nextHop")
                }
            }

            // STEP 8: Send via transport (with optional redundancy for critical messages)
            val startTime = System.currentTimeMillis()
            val success: Boolean

            // Use redundant send ONLY for CRITICAL messages (zero overhead for normal messages)
            if (multiTransportDuplicator != null && priority == RoutingMessagePriority.CRITICAL) {

                // Extract TransportTypes from available transports
                val availableTransportTypes = transports.values
                    .filter { it.isAvailable() }
                    .map { it.type }

                val mode = DeliveryRedundancyMode.DUAL  // Send on 2 transports
                val aiPriority = com.aethernet.ai.AdaptiveIntelligenceEngine.AiMessagePriority.CRITICAL

                val selectedTransportTypes = multiTransportDuplicator.selectTransportsForRedundancy(
                    availableTransportTypes, mode, aiPriority
                )

                // Try sending on each selected transport
                var anySuccess = false
                for (transportType in selectedTransportTypes) {
                    val redundantTransport = transports[transportType]
                    if (redundantTransport != null && redundantTransport.isAvailable()) {
                        if (!redundantTransport.isConnected()) {
                            redundantTransport.connect(nextHop, 5000L)
                        }
                        if (redundantTransport.send(encoded, 5000L)) {
                            anySuccess = true
                            Timber.d("Redundant send succeeded on $transportType")
                        }
                    }
                }
                success = anySuccess
                Timber.i("Critical message sent with redundancy (success: $success)")
            } else {
                // Normal send for regular messages (existing path - zero overhead)
                success = transport.send(encoded, 5000L)
            }

            val latency = System.currentTimeMillis() - startTime

            // STEP 9: Report result to AI and NodeMap
            reportSendResult(nextHop, transport.type, success, latency, encoded.size, wasRetry = false)

            // STEP 10: Cache successful route
            if (success && selectedRoute != null) {
                nodeMapService.cacheLastRoute(destinationId, listOf(nextHop))
            }

            // STEP 11: Handle result
            if (success) {
                // Track pending message if ACK required
                if ((message.flags and MessageFlags.REQUIRES_ACK) != 0) {
                    pendingMessages[sequenceNumber] = PendingMessage(
                        message = message,
                        sentAt = System.currentTimeMillis(),
                        retries = 0
                    )
                }

                // Emit delivery event
                scope.launch {
                    eventBus.emit(com.aethernet.network.orchestrator.MessageEvent.MessageDelivered(
                        messageId = sequenceNumber.toString(),
                        peerId = destinationId,
                        timestamp = System.currentTimeMillis()
                    ))
                }

                Timber.d("Message sent to $nextHop via mesh")
                SendResult.Success(sequenceNumber)
            } else {
                // Emit failure event
                scope.launch {
                    eventBus.emit(com.aethernet.network.orchestrator.MessageEvent.MessageFailed(
                        messageId = sequenceNumber.toString(),
                        peerId = destinationId,
                        error = "Transport send failed",
                        timestamp = System.currentTimeMillis()
                    ))
                }

                SendResult.Failure("Transport send failed")
            }
        } catch (e: Exception) {
            Timber.e(e, "Error in sendMessage")

            // Emit failure event
            scope.launch {
                eventBus.emit(com.aethernet.network.orchestrator.MessageEvent.MessageFailed(
                    messageId = sequenceNumber.toString(),
                    peerId = destinationId,
                    error = "Send error: ${e.message}",
                    timestamp = System.currentTimeMillis()
                ))
            }

            SendResult.Failure("Send error: ${e.message}")
        }
    }

    /**
     * Broadcast message to all peers - AI + NodeMap integrated
     */
    suspend fun broadcastMessage(
        payload: ByteArray,
        encrypted: Boolean = false
    ): BroadcastResult {
        val sequenceNumber = sequenceCounter.incrementAndGet()

        val message = ProtocolMessage(
            type = ProtocolMessageType.DATA,
            sourceId = localPeerId,
            destinationId = "broadcast",
            payload = payload,
            sequenceNumber = sequenceNumber,
            flags = MessageFlags.BROADCAST or (if (encrypted) MessageFlags.ENCRYPTED else 0)
        )

        val encoded = protocolCodec.encode(message)
        val results = mutableMapOf<String, Boolean>()

        // Get best nodes from NodeMap for broadcasting
        val bestPeers = nodeMapService.getBestNodes(limit = 20)

        transports.values.forEach { transport ->
            transport.getDiscoveredPeers().forEach { peer ->
                // Skip peers with low score unless necessary
                val nodeScore = nodeMapService.getNodeScore(peer.peerId)
                if (nodeScore < 0.3 && peer.peerId !in bestPeers) {
                    Timber.v("Skipping broadcast to low-score peer ${peer.peerId}")
                    return@forEach
                }

                val startTime = System.currentTimeMillis()
                val success = transport.sendData(peer.peerId, encoded)
                val latency = System.currentTimeMillis() - startTime

                // Report result to AI + NodeMap
                reportSendResult(peer.peerId, transport.type, success, latency, encoded.size, wasRetry = false)
                results[peer.peerId] = success
            }
        }

        val successCount = results.values.count { it }
        val totalCount = results.size

        return BroadcastResult(
            sequenceNumber = sequenceNumber,
            successCount = successCount,
            totalCount = totalCount,
            results = results
        )
    }

    /**
     * Send routing control message - AI + NodeMap integrated
     */
    suspend fun sendRoutingUpdate(
        destinationId: String,
        routes: List<RouteInfo>
    ): SendResult {
        val payload = RoutingCodec.encodeRoutingUpdate(routes)

        val message = ProtocolMessage(
            type = ProtocolMessageType.ROUTING,
            sourceId = localPeerId,
            destinationId = destinationId,
            payload = payload,
            sequenceNumber = sequenceCounter.incrementAndGet()
        )

        return try {
            val encoded = protocolCodec.encode(message)

            // Use AI to select best transport for routing messages
            val transport = selectTransport(destinationId, RoutingMessagePriority.HIGH)
                ?: return SendResult.Failure("No available transport")

            val startTime = System.currentTimeMillis()
            val success = transport.sendData(destinationId, encoded)
            val latency = System.currentTimeMillis() - startTime

            // Report result to AI + NodeMap
            reportSendResult(destinationId, transport.type, success, latency, encoded.size, wasRetry = false)

            if (success) {
                SendResult.Success(message.sequenceNumber)
            } else {
                SendResult.Failure("Transport send failed")
            }
        } catch (e: Exception) {
            SendResult.Failure("Routing update error: ${e.message}")
        }
    }

    /**
     * Send discovery announcement - AI + NodeMap integrated
     */
    suspend fun sendDiscoveryAnnouncement(announcement: DiscoveryAnnouncement) {
        val payload = DiscoveryCodec.encodeAnnouncement(announcement)

        val message = ProtocolMessage(
            type = ProtocolMessageType.DISCOVERY,
            sourceId = localPeerId,
            destinationId = "broadcast",
            payload = payload,
            sequenceNumber = sequenceCounter.incrementAndGet(),
            flags = MessageFlags.BROADCAST
        )

        val encoded = protocolCodec.encode(message)

        // Get best nodes for discovery
        val bestPeers = nodeMapService.getBestNodes(limit = 15).toSet()

        transports.values.forEach { transport ->
            transport.getDiscoveredPeers().forEach { peer ->
                scope.launch {
                    // Prioritize best peers for discovery
                    if (peer.peerId !in bestPeers && ai.scoreNode(peer.peerId) < 0.3) {
                        return@launch
                    }

                    val startTime = System.currentTimeMillis()
                    val success = transport.sendData(peer.peerId, encoded)
                    val latency = System.currentTimeMillis() - startTime

                    // Report result to AI + NodeMap
                    reportSendResult(peer.peerId, transport.type, success, latency, encoded.size, wasRetry = false)
                }
            }
        }
    }

    /**
     * Handle incoming data from transport
     */
    private suspend fun handleIncomingData(data: ByteArray, fromPeerId: String) {
        try {
            // STEP 1: Decode protocol message
            val message = protocolCodec.decode(data)

            // STEP 2: Verify signature if present
            val signature = message.metadata?.get("signature") as? ByteArray
            if (signature != null) {
                val valid = securityEnforcement.verifySignature(
                    data = message.payload,
                    signature = signature,
                    source = fromPeerId
                )

                if (!valid) {
                    Timber.w("Invalid signature from $fromPeerId - dropping message")
                    _routingErrors.emit(
                        RoutingError("Invalid signature from $fromPeerId", "Security violation")
                    )

                    // Emit security alert
                    scope.launch {
                        eventBus.emit(com.aethernet.network.orchestrator.NetworkEvent.SecurityAlert(
                            alertType = com.aethernet.network.orchestrator.SecurityAlertType.INVALID_SIGNATURE,
                            peerId = fromPeerId,
                            details = "Invalid message signature detected"
                        ))
                    }
                    return
                }
                Timber.v("Signature verified for message from $fromPeerId")
            }

            // STEP 3: Decrypt if encrypted
            val decryptedPayload = if ((message.flags and MessageFlags.ENCRYPTED) != 0) {
                val metadata = message.metadata ?: emptyMap()
                securityEnforcement.decryptMessage(
                    encryptedData = message.payload,
                    source = fromPeerId,
                    metadata = metadata
                ) ?: run {
                    Timber.w("Failed to decrypt message from $fromPeerId")
                    _routingErrors.emit(
                        RoutingError("Decryption failed from $fromPeerId", "Security error")
                    )
                    return
                }
            } else {
                message.payload
            }

            // Create new message with decrypted payload
            val processedMessage = message.copy(payload = decryptedPayload)

            // Check for duplicates
            val messageId = "${processedMessage.sourceId}-${processedMessage.sequenceNumber}"
            if (isDuplicate(messageId)) {
                return
            }
            markSeen(messageId)

            // STEP 4: INTERNET GATEWAY ROUTING - intercept internet-destined messages
            // Only route DATA messages through gateway (not control/routing messages)
            if (processedMessage.type == ProtocolMessageType.DATA) {
                val urlMatch = String(processedMessage.payload).takeWhile { it !in setOf('\n', '|', '\u0000') }

                if (urlMatch.startsWith("http://") || urlMatch.startsWith("https://")) {
                    Timber.d("Internet-destined message detected: $urlMatch - routing through gateway")

                    val response = tunnelManager.get().sendToInternet(
                        payload = processedMessage.payload,
                        meta = com.aethernet.gateway.InternetRequestMeta(
                            url = urlMatch,
                            qos = com.aethernet.gateway.QosPreferences.balanced()
                        )
                    )

                    if (response.success) {
                        // Send response back to originator
                        Timber.i("Internet request successful, sending response to $fromPeerId")
                        forwardResponseToMesh(fromPeerId, response.data ?: byteArrayOf())
                        return
                    } else {
                        // No gateway available - log and continue to mesh routing as fallback
                        Timber.w("Gateway unavailable (${response.error}) - falling back to mesh routing")
                        // Continue to normal mesh handling below
                    }
                }
            }

            // STEP 5: Handle different message types (normal mesh routing)
            when (processedMessage.type) {
                ProtocolMessageType.DATA -> handleDataMessage(processedMessage, fromPeerId)
                ProtocolMessageType.CONTROL -> handleControlMessage(processedMessage, fromPeerId)
                ProtocolMessageType.ROUTING -> handleRoutingMessage(processedMessage, fromPeerId)
                ProtocolMessageType.DISCOVERY -> handleDiscoveryMessage(processedMessage, fromPeerId)
                ProtocolMessageType.KEEPALIVE -> handleKeepAliveMessage(processedMessage, fromPeerId)
                ProtocolMessageType.ACK -> handleAckMessage(processedMessage, fromPeerId)
                ProtocolMessageType.NACK -> handleNackMessage(processedMessage, fromPeerId)
                ProtocolMessageType.HANDSHAKE -> handleHandshakeMessage(processedMessage, fromPeerId)
                ProtocolMessageType.GOODBYE -> handleGoodbyeMessage(processedMessage, fromPeerId)
            }

            // Forward if necessary
            if (processedMessage.destinationId != localPeerId &&
                processedMessage.destinationId != "broadcast") {
                forwardMessage(processedMessage, fromPeerId)
            }

        } catch (e: Exception) {
            _routingErrors.emit(
                RoutingError("Failed to process incoming data", e.message ?: "Unknown")
            )
        }
    }

    /**
     * Helper: Send response back through mesh
     */
    private suspend fun forwardResponseToMesh(peerId: String, responseData: ByteArray) {
        try {
            val success = (connectionManager as? com.aethernet.network.connection.ConnectionManager)?.sendData(peerId, responseData)
            if (success == true) {
                Timber.d("Response forwarded to $peerId")
            } else {
                Timber.w("Failed to send response to $peerId")
            }
        } catch (e: Exception) {
            Timber.e(e, "Error forwarding response to $peerId")
        }
    }

    /**
     * Handle data message
     */
    private suspend fun handleDataMessage(message: ProtocolMessage, fromPeerId: String) {
        if (message.destinationId == localPeerId ||
            message.destinationId == "broadcast") {

            _receivedMessages.emit(
                ReceivedMessage(
                    sourceId = message.sourceId,
                    payload = message.payload,
                    timestamp = message.timestamp,
                    fromPeerId = fromPeerId,
                    sequenceNumber = message.sequenceNumber
                )
            )

            // Send ACK if required
            if (message.flags and MessageFlags.REQUIRES_ACK != 0) {
                sendAck(message.sourceId, message.sequenceNumber)
            }
        }
    }

    /**
     * Handle control message
     */
    private suspend fun handleControlMessage(message: ProtocolMessage, fromPeerId: String) {
        // Control message processing
        _receivedMessages.emit(
            ReceivedMessage(
                sourceId = message.sourceId,
                payload = message.payload,
                timestamp = message.timestamp,
                fromPeerId = fromPeerId,
                sequenceNumber = message.sequenceNumber,
                isControl = true
            )
        )
    }

    /**
     * Handle routing message
     */
    private suspend fun handleRoutingMessage(message: ProtocolMessage, fromPeerId: String) {
        try {
            val routes = RoutingCodec.decodeRoutingUpdate(message.payload)
            // Emit routing update for routing module to process
            _receivedMessages.emit(
                ReceivedMessage(
                    sourceId = message.sourceId,
                    payload = message.payload,
                    timestamp = message.timestamp,
                    fromPeerId = fromPeerId,
                    sequenceNumber = message.sequenceNumber,
                    isRouting = true,
                    routeInfo = routes
                )
            )
        } catch (e: Exception) {
            _routingErrors.emit(RoutingError("Invalid routing update", e.message ?: "Unknown"))
        }
    }

    /**
     * Handle discovery message
     */
    private suspend fun handleDiscoveryMessage(message: ProtocolMessage, fromPeerId: String) {
        try {
            val announcement = DiscoveryCodec.decodeAnnouncement(message.payload)
            // Emit discovery announcement
            _receivedMessages.emit(
                ReceivedMessage(
                    sourceId = message.sourceId,
                    payload = message.payload,
                    timestamp = message.timestamp,
                    fromPeerId = fromPeerId,
                    sequenceNumber = message.sequenceNumber,
                    isDiscovery = true,
                    discoveryInfo = announcement
                )
            )
        } catch (e: Exception) {
            _routingErrors.emit(RoutingError("Invalid discovery message", e.message ?: "Unknown"))
        }
    }

    /**
     * Handle keepalive message
     */
    private suspend fun handleKeepAliveMessage(message: ProtocolMessage, fromPeerId: String) {
        scope.launch {
            try {
                peerManager?.updateLastSeen(fromPeerId, System.currentTimeMillis())
                routingTable?.refreshRoute(fromPeerId)
                connectionManager?.recordActivity(fromPeerId)
                message.metadata?.get("capabilities")?.let { caps ->
                    if (caps is List<*>) {
                        peerManager?.updateCapabilities(fromPeerId, caps.filterIsInstance<String>().toSet())
                    }
                }
                message.metadata?.get("signalStrength")?.let { strength ->
                    if (strength is Int) {
                        connectionManager?.updateSignalStrength(fromPeerId, strength)
                    }
                }
                Timber.v("Keep-alive processed from $fromPeerId")
            } catch (e: Exception) {
                Timber.e(e, "Failed to process keep-alive from $fromPeerId")
            }
        }
    }

    /**
     * Handle ACK message
     */
    private suspend fun handleAckMessage(message: ProtocolMessage, fromPeerId: String) {
        val sequenceNumber = message.sequenceNumber
        pendingMessages.remove(sequenceNumber)
    }

    /**
     * Handle NACK message
     */
    private suspend fun handleNackMessage(message: ProtocolMessage, fromPeerId: String) {
        val sequenceNumber = message.sequenceNumber
        val pending = pendingMessages[sequenceNumber]

        if (pending != null && pending.retries < 3) {
            // Retry sending
            pendingMessages[sequenceNumber] = pending.copy(retries = pending.retries + 1)
        }
    }

    /**
     * Handle handshake message
     */
    private suspend fun handleHandshakeMessage(message: ProtocolMessage, fromPeerId: String) {
        scope.launch {
            try {
                val publicKey = message.payload
                val protocolVersion = message.metadata?.get("protocolVersion") as? String ?: "1.0"
                val capabilities = message.metadata?.get("capabilities") as? List<*> ?: emptyList<Any>()
                if (!isProtocolCompatible(protocolVersion)) {
                    sendHandshakeReject(fromPeerId, "Incompatible protocol: $protocolVersion")
                    return@launch
                }

                val channel = secureChannel?.createChannel(localPeerId, fromPeerId)
                channel?.establishSession(publicKey, connectionManager?.getConnection(fromPeerId))

                peerManager?.registerPeer(fromPeerId, publicKey, capabilities.filterIsInstance<String>().toSet())
                routingTable?.addDirectRoute(fromPeerId, 1)
                sendHandshakeAck(fromPeerId)

                Timber.i("Handshake completed with $fromPeerId")
            } catch (e: Exception) {
                Timber.e(e, "Handshake failed with $fromPeerId")
                sendHandshakeReject(fromPeerId, e.message ?: "Unknown error")
            }
        }
    }

    private fun isProtocolCompatible(version: String): Boolean = version in setOf("1.0", "1.1", "2.0")

    private suspend fun sendHandshakeAck(peerId: String) {
        val publicKey = keyManager?.getPublicKey()?.encoded ?: ByteArray(0)
        val ackMessage = ProtocolMessage(
            type = ProtocolMessageType.CONTROL,
            sourceId = localPeerId,
            destinationId = peerId,
            payload = publicKey,
            sequenceNumber = sequenceCounter.incrementAndGet(),
            metadata = mapOf(
                "controlType" to "HANDSHAKE_ACK",
                "protocolVersion" to "2.0",
                "capabilities" to listOf("MESH_ROUTING", "SECURE_CHANNEL", "FILE_TRANSFER")
            ),
            ttl = 5
        )
        sendMessage(peerId, ackMessage.payload)
    }


    private suspend fun sendHandshakeReject(peerId: String, reason: String) {
        val rejectMessage = ProtocolMessage(
            type = ProtocolMessageType.CONTROL,
            sourceId = localPeerId,
            destinationId = peerId,
            payload = ByteArray(0),
            sequenceNumber = sequenceCounter.incrementAndGet(),
            metadata = mapOf("controlType" to "HANDSHAKE_REJECT", "reason" to reason),
            ttl = 5
        )
        sendMessage(peerId, rejectMessage.payload)
    }

    /**
     * Handle goodbye message
     */
    private suspend fun handleGoodbyeMessage(message: ProtocolMessage, fromPeerId: String) {
        scope.launch {
            try {
                val reason = message.metadata?.get("reason") as? String ?: "No reason"
                val graceful = message.metadata?.get("graceful") as? Boolean ?: true

                Timber.i("Goodbye from $fromPeerId: $reason (graceful=$graceful)")

                secureChannel?.invalidateSession(fromPeerId)
                routingTable?.removeRoute(fromPeerId)
                connectionManager?.disconnectPeer(fromPeerId, graceful)
                peerManager?.removePeer(fromPeerId)

                // FIX: ConcurrentHashMap.removeAll
                pendingMessages.entries.removeIf {
                    it.value.message.destinationId == fromPeerId
                }

                scope.launch {
                    routingEngine?.recomputeRoutes()
                }

                Timber.d("Peer cleanup completed: $fromPeerId")
            } catch (e: Exception) {
                Timber.e(e, "Failed to process goodbye from $fromPeerId")
            }
        }
    }
    interface RoutingEngine {
        suspend fun recomputeRoutes()
    }

    interface SecureChannel {
        fun createChannel(localPeer: String, remotePeer: String): Channel?
        fun invalidateSession(peerId: String)

        interface Channel {
            fun establishSession(publicKey: ByteArray, connection: Any?)
        }
    }

    interface KeyManager {
        fun getPublicKey(): java.security.PublicKey?
    }
    /**
     * Forward message to next hop - AI + NodeMap integrated
     * Only forwards messages from/to friends (friend-gated mesh)
     */
    private suspend fun forwardMessage(message: ProtocolMessage, receivedFrom: String) {
        // Check TTL
        if (message.ttl <= 0) {
            return
        }

        // FRIEND GATING: Only relay for friends
        // Allow friend protocol messages (0x01, 0x02, 0x03) and control messages
        val isControlOrFriendProtocol = message.type == ProtocolMessageType.CONTROL ||
                message.type == ProtocolMessageType.ROUTING ||
                message.type == ProtocolMessageType.DISCOVERY ||
                (message.payload.isNotEmpty() && message.payload[0].toInt() and 0xFF in 0x01..0x03)

        if (!isControlOrFriendProtocol) {
            // For data messages, check if source is a friend
            val isSourceFriend = friendDao.isFriend(message.sourceId)
            if (!isSourceFriend) {
                Timber.w("BLOCKED RELAY: Won't forward for non-friend ${message.sourceId}")
                return
            }
        }

        // Decrement TTL and increment hop count
        val forwardedMessage = message.copy(
            ttl = message.ttl - 1,
            hopCount = message.hopCount + 1,
            flags = message.flags or MessageFlags.RELAY
        )

        val encoded = protocolCodec.encode(forwardedMessage)

        // Use AI + NodeMap to find next hop
        val route = selectBestRoute(message.destinationId)
        val nextHop = route?.nextHop ?: findNextHop(message.destinationId, receivedFrom)

        if (nextHop != null) {
            // Select best transport using AI
            val transport = selectTransport(nextHop, RoutingMessagePriority.NORMAL)

            if (transport != null) {
                val startTime = System.currentTimeMillis()
                val success = transport.sendData(nextHop, encoded)
                val latency = System.currentTimeMillis() - startTime

                // Report result to AI + NodeMap
                reportSendResult(nextHop, transport.type, success, latency, encoded.size, wasRetry = false)

                if (success && route != null) {
                    // Cache successful forward route
                    nodeMapService.cacheLastRoute(message.destinationId, listOf(nextHop))
                }
            }
        }
    }

    /**
     * Send ACK message - AI + NodeMap integrated
     */
    private suspend fun sendAck(destinationId: String, sequenceNumber: Int) {
        val ackMessage = ProtocolMessage(
            type = ProtocolMessageType.ACK,
            sourceId = localPeerId,
            destinationId = destinationId,
            payload = ByteArray(0),
            sequenceNumber = sequenceNumber
        )

        val encoded = protocolCodec.encode(ackMessage)

        // Use AI to select best transport (ACKs are high priority)
        val transport = selectTransport(destinationId, RoutingMessagePriority.HIGH)

        if (transport != null) {
            val startTime = System.currentTimeMillis()
            val success = transport.sendData(destinationId, encoded)
            val latency = System.currentTimeMillis() - startTime

            // Report result to AI + NodeMap
            reportSendResult(destinationId, transport.type, success, latency, encoded.size, wasRetry = false)

            // Emit ACK sent event
            if (success) {
                eventBus.emit(com.aethernet.network.orchestrator.MessageEvent.AckSent(
                    destinationId = destinationId,
                    sequenceNumber = sequenceNumber,
                    transport = transport.type
                ))
            }
        }
    }

    /**
     * Check if message is duplicate
     */
    private fun isDuplicate(messageId: String): Boolean {
        val lastSeen = messageCache[messageId] ?: return false
        val age = System.currentTimeMillis() - lastSeen
        return age < 60000 // 1 minute cache
    }

    /**
     * Mark message as seen
     */
    private fun markSeen(messageId: String) {
        messageCache[messageId] = System.currentTimeMillis()

        // Clean up old entries
        if (messageCache.size > 1000) {
            val now = System.currentTimeMillis()
            messageCache.entries.removeIf { now - it.value > 60000 }
        }
    }

    /**
     * Select appropriate transport for peer
     */
    private suspend fun selectTransport(peerId: String, priority: RoutingMessagePriority = RoutingMessagePriority.NORMAL): Transport? {
        val availableTypes = transports.entries
            .filter { it.value.isAvailable() && it.value.getDiscoveredPeers().any { p -> p.peerId == peerId } }
            .map { it.key }
            .toList()

        if (availableTypes.isEmpty()) return null

        // POLICY ENFORCEMENT: Filter by allowed transports
        val allowedTypes = availableTypes.filter { transportType ->
            val allowed = policyManager.canConnect(peerId, transportType)
            if (!allowed) {
                Timber.d("Transport $transportType disallowed by policy for peer $peerId")
            }
            allowed
        }

        if (allowedTypes.isEmpty()) {
            Timber.w("No policy-allowed transports available for peer $peerId")
            return null
        }

        val isHighPriority = priority == RoutingMessagePriority.HIGH || priority == RoutingMessagePriority.CRITICAL
        val bestType = ai.predictBestTransport(
            allowedTypes,
            isHighPriority = isHighPriority
        )
        return transports[bestType]
    }

    private fun selectBestRoute(destinationId: String): Route? {
        // Detect network scenario for routing decisions
        val scenario = ai.detectNetworkScenario()

        val cachedRoute = nodeMapService.getCachedRoute(destinationId)
        if (cachedRoute != null && cachedRoute.isNotEmpty()) {
            val nextHop = cachedRoute.firstOrNull() ?: destinationId
            val hopCount = cachedRoute.size

            // In congested or partition risk, prefer cached routes to reduce discovery overhead
            if (scenario == com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.CONGESTED ||
                scenario == com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.PARTITION_RISK) {
                Timber.d("Using cached route to $destinationId: $nextHop (${hopCount} hops) - scenario=$scenario")
                return Route(
                    source = localPeerId,
                    destination = destinationId,
                    nextHop = nextHop,
                    hopCount = hopCount,
                    metric = hopCount,
                    expiresAt = System.currentTimeMillis() + 60000
                )
            }
        }

        val candidateNodes = nodeMapService.getBestNodes(limit = 5)
            .filter { it != destinationId && it != localPeerId }

        if (candidateNodes.isEmpty()) {
            Timber.d("No candidate nodes for routing to $destinationId, sending direct")
            return null
        }

        val scoredCandidates = candidateNodes.map { candidateId ->
            val nodeScore = nodeMapService.getNodeScore(candidateId)
            val aiScore = ai.scoreNode(candidateId)  // Now uses decay and risk classification
            val linkStability = ai.estimateLinkStability(candidateId)
            val metrics = nodeMapService.getNodeMetrics(candidateId)

            // Staleness penalty
            val stalenessPenalty = if (metrics != null) {
                val ageMs = System.currentTimeMillis() - metrics.lastUpdate
                (ageMs / 10000.0).coerceAtMost(0.2)
            } else {
                0.1
            }

            // Scenario-based weight adjustment
            val scenarioWeight = when (scenario) {
                com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.POWER_SAVING -> {
                    // Prefer stable nodes to avoid reconnections
                    (nodeScore * 0.2) + (aiScore * 0.3) + (linkStability * 0.5) - stalenessPenalty
                }
                com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.CONGESTED -> {
                    // Prefer high AI score (includes recent performance)
                    (nodeScore * 0.2) + (aiScore * 0.6) + (linkStability * 0.2) - stalenessPenalty
                }
                else -> {
                    // Normal: balanced
                    (nodeScore * 0.3) + (aiScore * 0.4) + (linkStability * 0.3) - stalenessPenalty
                }
            }

            candidateId to scenarioWeight
        }.sortedByDescending { it.second }

        val bestNextHop = scoredCandidates.firstOrNull()?.first ?: return null

        Timber.d("AI-selected next hop for $destinationId: $bestNextHop (score: ${scoredCandidates.first().second}, scenario=$scenario)")

        return Route(
            source = localPeerId,
            destination = destinationId,
            nextHop = bestNextHop,
            hopCount = 1,
            metric = 1,
            expiresAt = System.currentTimeMillis() + 30000
        )
    }

    private fun reportSendResult(
        peerId: String,
        transportType: TransportType,
        success: Boolean,
        latency: Long,
        payloadSize: Int,
        wasRetry: Boolean
    ) {
        ai.updateNodePerformance(peerId, success, latency, wasRetry)

        if (!success) {
            ai.applyTransportPenalty(transportType, failures = 1, timeWindow = 60000)
            scope.launch {
                partitionDetector.recordNodeFailure(peerId)
                nodeMapService.onPeerDisconnected(peerId)
            }
        } else {
            scope.launch {
                partitionDetector.recordNodeSeen(peerId)
                nodeMapService.onPeerConnected(peerId, transportType)
            }
        }

        Timber.v("Reported send result: peer=$peerId, success=$success, latency=${latency}ms, size=$payloadSize bytes")
    }

    /**
     * Find next hop for destination
     */
    private fun findNextHop(destinationId: String, avoid: String): String? {
        // This would integrate with the routing table
        // For now, return null to indicate no route found
        return null
    }

    interface PeerManager {
        fun updateLastSeen(peerId: String, timestamp: Long)
        fun updateCapabilities(peerId: String, capabilities: Set<String>)
        fun registerPeer(peerId: String, publicKey: ByteArray, capabilities: Set<String>)
        fun removePeer(peerId: String)
    }

    interface RoutingTable {
        fun refreshRoute(peerId: String)
        fun addDirectRoute(peerId: String, metric: Int)
        fun removeRoute(peerId: String)
    }

    interface ConnectionManager {
        fun recordActivity(peerId: String)
        fun updateSignalStrength(peerId: String, strength: Int)
        fun getConnection(peerId: String): Any?
        fun disconnectPeer(peerId: String, graceful: Boolean = true)
    }

    // ═══════════════════════════════════════════════════════════════════════════════
    // SETTINGS INTEGRATION METHODS
    // ═══════════════════════════════════════════════════════════════════════════════

    /** Routing configuration state */
    @Volatile
    private var maxHopCount: Int = 8
    
    @Volatile
    private var routeTimeoutMs: Long = 300000L
    
    @Volatile
    private var proactiveDiscoveryEnabled: Boolean = true
    
    @Volatile
    private var multiPathEnabled: Boolean = false
    
    @Volatile
    private var routeCacheEnabled: Boolean = true
    
    @Volatile
    private var routeCacheMaxSize: Int = 100
    
    private val processedMessageCounter = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Set maximum hop count for message routing
     */
    fun setMaxHopCount(hops: Int) {
        maxHopCount = hops.coerceIn(1, 32)
        Timber.d("Max hop count set to: $maxHopCount")
    }

    /**
     * Set route timeout in milliseconds
     */
    fun setRouteTimeout(timeoutMs: Long) {
        routeTimeoutMs = timeoutMs.coerceIn(10000L, 3600000L)
        Timber.d("Route timeout set to: ${routeTimeoutMs}ms")
    }

    /**
     * Enable/disable proactive route discovery
     */
    fun setProactiveDiscovery(enabled: Boolean) {
        proactiveDiscoveryEnabled = enabled
        Timber.d("Proactive discovery: $enabled")
    }

    /**
     * Enable/disable multi-path routing
     */
    fun setMultiPathEnabled(enabled: Boolean) {
        multiPathEnabled = enabled
        Timber.d("Multi-path routing: $enabled")
    }

    /**
     * Enable route cache with specified max size
     */
    fun enableRouteCache(maxSize: Int) {
        routeCacheEnabled = true
        routeCacheMaxSize = maxSize.coerceIn(10, 1000)
        Timber.d("Route cache enabled with max size: $routeCacheMaxSize")
    }

    /**
     * Disable route cache
     */
    fun disableRouteCache() {
        routeCacheEnabled = false
        Timber.d("Route cache disabled")
    }

    /**
     * Get count of processed messages
     */
    fun getProcessedMessageCount(): Int {
        return processedMessageCounter.get()
    }

    /**
     * Increment processed message counter (called internally)
     */
    internal fun incrementProcessedCount() {
        processedMessageCounter.incrementAndGet()
    }

    /** Getters for settings state */
    fun getMaxHopCount(): Int = maxHopCount
    fun getRouteTimeout(): Long = routeTimeoutMs
    fun isProactiveDiscoveryEnabled(): Boolean = proactiveDiscoveryEnabled
    fun isMultiPathEnabled(): Boolean = multiPathEnabled
    fun isRouteCacheEnabled(): Boolean = routeCacheEnabled
}

/**
 * Pending message awaiting ACK
 */
data class PendingMessage(
    val message: ProtocolMessage,
    val sentAt: Long,
    val retries: Int
)

/**
 * Received message
 */
data class ReceivedMessage(
    val sourceId: String,
    val payload: ByteArray,
    val timestamp: Long,
    val fromPeerId: String,
    val sequenceNumber: Int,
    val isControl: Boolean = false,
    val isRouting: Boolean = false,
    val isDiscovery: Boolean = false,
    val routeInfo: List<RouteInfo>? = null,
    val discoveryInfo: DiscoveryAnnouncement? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as ReceivedMessage
        if (!payload.contentEquals(other.payload)) return false
        if (timestamp != other.timestamp) return false
        if (fromPeerId != other.fromPeerId) return false
        if (sequenceNumber != other.sequenceNumber) return false
        return true
    }

    override fun hashCode(): Int {
        var result = sourceId.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + timestamp.hashCode()
        result = 31 * result + fromPeerId.hashCode()
        result = 31 * result + sequenceNumber
        return result
    }
}

/**
 * Send result
 */
sealed class RoutingSendResult {
    data class Success(val sequenceNumber: Int) : SendResult()
    data class Failure(val reason: String) : SendResult()
}

/**
 * Broadcast result
 */
data class BroadcastResult(
    val sequenceNumber: Int,
    val successCount: Int,
    val totalCount: Int,
    val results: Map<String, Boolean>
)

/**
 * Routing error
 */
data class RoutingError(
    val message: String,
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Message priority
 */
