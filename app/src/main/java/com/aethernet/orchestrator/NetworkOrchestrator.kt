package com.aethernet.network.orchestrator

import com.aethernet.network.connection.ConnectionEvent
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.network.connection.PeerInfo
import com.aethernet.network.transport.TransportManager
import com.aethernet.network.transport.TransportSelectionCriteria
import com.aethernet.peer.PeerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import com.aethernet.network.security.SecureChannel
import com.aethernet.network.connection.ConnectionInfo
import com.aethernet.network.connection.ConnectionLayerResult
import com.aethernet.network.connection.ConnectionLayerStatus
import com.aethernet.network.connection.ConnectionRequirements
import com.aethernet.core.TransportType
import com.aethernet.network.orchestrator.OrchestratorConnectionResult as ConnectionResult
import com.aethernet.network.routing.ReceivedMessage as RouterReceivedMessage
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.RoutingStatistics
import com.aethernet.network.routing.RoutingTable
import com.aethernet.network.routing.AdaptiveRoutingEngine
import com.aethernet.network.routing.RouteChangeEvent
import kotlinx.coroutines.cancel
import com.aethernet.network.routing.Route
/**
 * NetworkOrchestrator - Master coordinator for the entire network layer
 *
 * This is the main entry point that orchestrates:
 * - Network initialization and lifecycle
 * - Cross-layer coordination
 * - Message routing and delivery
 * - Network topology management
 * - Quality of Service (QoS) enforcement
 * - Network statistics and monitoring
 * - Emergency and priority handling
 * - Network-wide configuration
 * - Fault tolerance and recovery
 * - Load balancing and optimization
 */
@Singleton
class NetworkOrchestrator @Inject constructor(
    private val connectionManager: ConnectionManager,
    private val routingEngine: AdaptiveRoutingEngine,
    private val transportManager: TransportManager,
    private val secureChannel: SecureChannel,
    private val eventBus: NetworkEventBus,
    private val messageRouter: com.aethernet.network.routing.MessageRouter,
    private val routingTable: RoutingTable,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val orchestratorLifecycle: com.aethernet.orchestrator.OrchestratorLifecycle,// ADD THIS
    private val securityEnforcement: com.aethernet.security.SecurityEnforcement,  // ADD THIS
    private val peerRepository: PeerRepository

) {

    companion object {
        private const val NETWORK_VERSION = "1.0.0"
        private const val HEARTBEAT_INTERVAL = 30000L
        private const val TOPOLOGY_UPDATE_INTERVAL = 60000L
        private const val STATISTICS_UPDATE_INTERVAL = 5000L
        private const val MAX_MESSAGE_RETRIES = 3
        private const val MESSAGE_TIMEOUT = 30000L
    }

    // Network state
    // Network state
    private var networkState = OrchestratorNetworkState.UNINITIALIZED
    private val stateFlow = MutableStateFlow(networkState)

    // Local node information
    // Local node information
    private data class ActivePeer(
        val peerId: String,
        val connectionInfo: ConnectionInfo?,
        val connectedAt: Long,
        var lastActivity: Long
    )
    private lateinit var localNodeId: String
    private lateinit var localNodeInfo: NodeInfo

    // Network topology
    // Network topology
    private val networkTopology = NetworkTopology()

    // Active peers
    // Active peers
    private val activePeers = ConcurrentHashMap<String, PeerSession>()

    // Transport health tracking (MOVED FROM HYBRID)
    private val transportHealthScores = ConcurrentHashMap<TransportType, HealthScore>()
    private val lastTransportSwitch = ConcurrentHashMap<String, Long>()

    // Message queue and routing
    // Message queue and routing
    private val messageQueue = MessageQueue()
    private val pendingMessages = ConcurrentHashMap<String, PendingMessage>()

    // QoS manager
    // QoS manager
    private val qosManager = OrchestratorQoSManager()

    // Network configuration
    // Network configuration
    private var networkConfig = NetworkConfiguration()

    // Statistics collector
    // Statistics collector
    private val statisticsCollector = OrchestratorNetworkStatisticsCollector()

    // Emergency mode
    // Emergency mode
    private var emergencyMode = false

    // Background jobs
    // Background jobs
    private val orchestratorScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var heartbeatJob: Job? = null
    private var topologyJob: Job? = null
    private var statisticsJob: Job? = null
    private var messageProcessorJob: Job? = null

    // Public state flow
    // Public state flow
    val state: StateFlow<OrchestratorNetworkState> = stateFlow.asStateFlow()

    // Network events flow
    // Network events flow
    private val _networkEvents = MutableSharedFlow<NetworkOrchestratorEvent>(
        replay = 10,
        extraBufferCapacity = 50
    )
    val networkEvents: SharedFlow<NetworkOrchestratorEvent> = _networkEvents.asSharedFlow()

    /**
     * Initialize the network
     */
    suspend fun initialize(
        nodeId: String,
        config: NetworkConfiguration = NetworkConfiguration()
    ) {
        // Only skip if already successfully initialized
        when (networkState) {
            OrchestratorNetworkState.READY,
            OrchestratorNetworkState.STARTING,
            OrchestratorNetworkState.RUNNING -> {
                Timber.w("Network already initialized (state=$networkState)")
                return
            }
            else -> {
                // UNINITIALIZED, INITIALIZING (stuck), ERROR, STOPPED - proceed with (re)initialization
                Timber.d("Initializing network from state: $networkState")
            }
        }

        Timber.i("Initializing network orchestrator for node: $nodeId")

        updateNetworkState(OrchestratorNetworkState.INITIALIZING)

        try {
            // Store configuration
            // Store configuration
            this.networkConfig = config
            this.localNodeId = nodeId
            this.localNodeInfo = createLocalNodeInfo(nodeId)

            // Initialize components in order
            // Initialize components in order
            initializeTransportLayer()
            initializeConnectionLayer()
            initializeRoutingLayer()
            initializeSecurityLayer()

            // Start background jobs
            // Start background jobs
            startBackgroundJobs()

            // Subscribe to component events
            // Subscribe to component events
            subscribeToEvents()

            updateNetworkState(OrchestratorNetworkState.READY)

            // Emit initialization event
            // Emit initialization event
            emitEvent(NetworkOrchestratorEvent.NetworkInitialized(localNodeId))

            Timber.i("Network orchestrator initialized successfully")

        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize network")
            updateNetworkState(OrchestratorNetworkState.ERROR)
            throw NetworkInitializationException("Network initialization failed", e)
        }
    }

    /**
     * Start the network
     */
    @Throws(Exception::class)
    suspend fun start() {
        // Auto-initialize if not already ready
        when (networkState) {
            OrchestratorNetworkState.RUNNING -> {
                Timber.w("Network already running")
                return
            }
            OrchestratorNetworkState.READY -> {
                // Good, proceed to start
            }
            else -> {
                // Not ready - cannot auto-initialize without nodeId
                // The caller should have called initialize() first
                throw IllegalStateException(
                    "Network must be initialized before starting (state=$networkState). " +
                            "Call initialize(nodeId, config) first."
                )
            }
        }

        Timber.i("Starting network orchestrator")
        updateNetworkState(OrchestratorNetworkState.STARTING)

        // Start background monitoring jobs
        orchestratorScope.launch {
            updateTopology()
        }

        // ADD THIS:
        orchestratorScope.launch {
            updateStatistics()
        }

        orchestratorScope.launch {
            heartbeatTask()
        }

        subscribeToEvents()

        updateNetworkState(OrchestratorNetworkState.RUNNING)
        emitEvent(NetworkOrchestratorEvent.NetworkStarted)

        Timber.i("Network orchestrator started")
    }

    /**
     * Stop the network
     */
    suspend fun stop() {
        if (networkState != OrchestratorNetworkState.RUNNING) {
            return
        }

        Timber.i("Stopping network")

        updateNetworkState(OrchestratorNetworkState.STOPPING)

        // Stop discovery
        // Stop discovery
        transportManager.stopDiscoveryAll()

        // Disconnect all peers
        // Disconnect all peers
        activePeers.keys.forEach { peerId ->
            disconnectPeer(peerId)
        }

        // Stop routing
        // Stop routing
        routingEngine.stop()

        updateNetworkState(OrchestratorNetworkState.STOPPED)

        emitEvent(NetworkOrchestratorEvent.NetworkStopped)

        Timber.i("Network stopped")
    }

    /**
     * Connect to a peer
     */
    suspend fun connectToPeer(
        peerId: String,
        requirements: ConnectionRequirements = ConnectionRequirements()
    ): ConnectionResult {

        if (networkState != OrchestratorNetworkState.RUNNING) {
            return ConnectionResult.Failure("Network not running")
        }

        Timber.d("Connecting to peer: $peerId")

        // Check if already connected
        if (activePeers.containsKey(peerId)) {
            val info = activePeers[peerId]?.connectionInfo
            return if (info != null) {
                ConnectionResult.Success(info)
            } else {
                ConnectionResult.Failure("Connection exists but info missing")
            }
        }

        // AI-based transport selection
        val availableTransports = transportManager.getAvailableTransports().toList()
        val bestTransport = ai.predictBestTransport(
            availableTransports = availableTransports,
            isHighPriority = requirements.requireReliable,
        )

        // AI-optimized connection requirements
        val nodeScore = ai.scoreNode(peerId)
        val aiOptimizedReqs = if (nodeScore < 0.4) {
            // Low reliability peer - use most reliable settings
            Timber.d("AI: Low node score ($nodeScore) for $peerId, using high-reliability connection")
            requirements.copy(
                requireReliable = true,
                preferredTransports = listOf(bestTransport) + requirements.preferredTransports,
                maxLatency = minOf(requirements.maxLatency, 200)
            )
        } else {
            // Good reliability - add AI-suggested transport to preferences
            Timber.d("AI: Node score ($nodeScore) for $peerId, suggesting transport: $bestTransport")
            requirements.copy(
                preferredTransports = listOf(bestTransport) + requirements.preferredTransports
            )
        }

        // Establish connection with AI-optimized requirements
        val peerInfo = peerRepository.get(peerId)
        val result = connectionManager.connectToPeer(peerInfo, aiOptimizedReqs)

        if (result is ConnectionLayerResult.Success) {
            // Create peer session
            val session = PeerSession(
                peerId = peerId,
                connectionInfo = result.connectionInfo,
                establishedAt = System.currentTimeMillis()
            )

            activePeers[peerId] = session

            // Establish secure channel if required
            if (aiOptimizedReqs.requireEncryption) {
                Timber.d("Encryption requested for $peerId")
            }
            // Update topology
            networkTopology.addPeer(peerId)

            // Exchange routing information
            exchangeRoutingInfo(peerId)

            emitEvent(NetworkOrchestratorEvent.PeerConnected(peerId, result.connectionInfo.transport.type))
        }

        return when (result) {
            is ConnectionLayerResult.Success -> ConnectionResult.Success(result.connectionInfo)
            is ConnectionLayerResult.Failure -> ConnectionResult.Failure(result.reason)
            is ConnectionLayerResult.Timeout -> ConnectionResult.Failure("Connection timeout")
        }
    }

    /**
     * Disconnect from a peer
     */
    suspend fun disconnectPeer(peerId: String) {
        Timber.d("Disconnecting from peer: $peerId")

        activePeers.remove(peerId)?.let { session ->
            // Close secure channel
            // Close secure channel
            secureChannel.removeSession(peerId)

            // Disconnect at connection layer
            // Disconnect at connection layer
            connectionManager.disconnectFromPeer(peerId)

            // Update topology
            // Update topology
            networkTopology.removePeer(peerId)

            // Update routing
            // Update routing
            routingEngine.handlePeerDisconnected(peerId)

            emitEvent(NetworkOrchestratorEvent.PeerDisconnected(peerId))
        }
    }

    /**
     * Send a message to a destination
     */
    suspend fun sendMessage(
        destinationId: String,
        message: NetworkMessage,
        options: MessageOptions = MessageOptions()
    ): MessageResult {

        if (networkState != OrchestratorNetworkState.RUNNING ||
            orchestratorLifecycle.getState() != com.aethernet.orchestrator.OrchestratorState.RUNNING) {
            return MessageResult.Failure("Network not running")
        }

        Timber.d("Sending message to $destinationId: ${message.type}")

        // Apply QoS
        val qosApplied = qosManager.applyQoS(message, options)

        // AI-based optimization: adjust options based on destination reliability
        val nodeScore = ai.scoreNode(destinationId)
        val aiOptimized = if (nodeScore < 0.5) {
            // Low reliability destination - enhance message options
            Timber.d("AI: Low node score ($nodeScore) for $destinationId, enhancing reliability")
            qosApplied.copy(
                reliable = true,
                priority = when (qosApplied.priority) {
                    OrchestratorMessagePriority.LOW -> OrchestratorMessagePriority.NORMAL
                    OrchestratorMessagePriority.NORMAL -> OrchestratorMessagePriority.HIGH
                    else -> qosApplied.priority
                }
            )
        } else if (nodeScore > 0.8 && !qosApplied.reliable) {
            // High reliability destination - can relax options for performance
            Timber.d("AI: High node score ($nodeScore) for $destinationId, optimizing for speed")
            qosApplied
        } else {
            qosApplied
        }

        // Find route
        val route = routingEngine.findProtocolRoute(destinationId) ?: run {
            Timber.w("No route to $destinationId")
            return MessageResult.NoRoute
        }

        // Create pending message with AI-optimized options
        val pendingId = generateMessageId()
        val pending = PendingMessage(
            id = pendingId,
            message = message,
            destination = destinationId,
            route = route,
            options = aiOptimized,  // Use AI-optimized options
            attempts = 0,
            createdAt = System.currentTimeMillis()
        )

        pendingMessages[pendingId] = pending

        // Queue or send immediately based on priority
        if (aiOptimized.priority == OrchestratorMessagePriority.CRITICAL || emergencyMode) {
            return sendMessageImmediately(pending)
        } else {
            messageQueue.enqueue(pending)
            return MessageResult.Queued(pendingId)
        }
    }
    suspend fun broadcastMessage(
        message: NetworkMessage,
        options: MessageOptions = MessageOptions()
    ): BroadcastResult {

        if (networkState != OrchestratorNetworkState.RUNNING) {
            return BroadcastResult(0, 0, "Network not running")
        }

        // AI-powered peer selection: rank by reliability
        val rankedPeers = activePeers.keys
            .map { peerId -> peerId to ai.scoreNode(peerId) }
            .sortedByDescending { it.second }
            .map { it.first }

        // Limit to top 10 most reliable peers for efficiency
        val targetPeers = if (options.priority == OrchestratorMessagePriority.CRITICAL) {
            rankedPeers // Send to all in critical mode
        } else {
            rankedPeers.take(10) // Top 10 for normal broadcasts
        }

        Timber.d("AI: Broadcasting to ${targetPeers.size} peers (${rankedPeers.size} available)")

        var successCount = 0
        var failureCount = 0

        targetPeers.forEach { peerId ->
            val result = sendMessage(peerId, message, options)
            when (result) {
                is MessageResult.Success, is MessageResult.Queued -> successCount++
                else -> failureCount++
            }
        }

        return BroadcastResult(
            successCount = successCount,
            totalPeers = targetPeers.size,
            message = if (successCount == targetPeers.size) "Broadcast successful"
            else "Partial broadcast: $successCount/${targetPeers.size} succeeded"
        )
    }

    data class BroadcastResult(
        val successCount: Int,
        val totalPeers: Int,
        val message: String
    )
    /**
     * Receive messages flow
     */
    fun receiveMessages(filter: MessageFilter = MessageFilter.All): Flow<OrchestratorReceivedMessage> {
        return messageRouter.receivedMessages
            .map { routerMsg: RouterReceivedMessage ->
                OrchestratorReceivedMessage(
                    message = NetworkMessage(
                        type = OrchestratorMessageType.DATA,
                        payload = routerMsg.payload,
                        timestamp = routerMsg.timestamp
                    ),
                    fromPeer = routerMsg.fromPeerId,
                    receivedAt = routerMsg.timestamp
                )
            }
            .filter { msg -> filter.matches(msg.message) }
    }

    /**
     * Get network topology
     */
    fun getNetworkTopology(): NetworkTopologySnapshot {
        return networkTopology.getSnapshot()
    }

    /**
     * Get network statistics
     */
    fun getNetworkStatistics(): NetworkStatistics {
        return NetworkStatistics(
            nodeId = localNodeId,
            uptime = statisticsCollector.getUptime(),
            state = networkState,
            connectedPeers = activePeers.size,
            totalPeersDiscovered = networkTopology.getTotalNodes(),
            routingTableSize = routingEngine.getRoutingTableSize(),
            messagesQueued = messageQueue.size(),
            messagesSent = statisticsCollector.messagesSent,
            messagesReceived = statisticsCollector.messagesReceived,
            bytesTransferred = statisticsCollector.bytesTransferred,
            averageLatency = statisticsCollector.getAverageLatency(),
            packetLossRate = statisticsCollector.getPacketLossRate()
        )
    }

    /**
     * Enable emergency mode
     */
    suspend fun enableEmergencyMode() {
        emergencyMode = true

        qosManager.enableEmergencyMode()
        routingEngine.enableEmergencyMode()

        // ADD THIS: Notify all peers of emergency mode
        val emergencyAnnouncement = NetworkMessage(
            type = OrchestratorMessageType.EMERGENCY,
            payload = "Emergency mode activated".toByteArray()
        )
        broadcastMessage(emergencyAnnouncement, MessageOptions(priority = OrchestratorMessagePriority.CRITICAL))

        emitEvent(NetworkOrchestratorEvent.EmergencyModeEnabled)

        Timber.w("Emergency mode enabled")
    }

    suspend fun disableEmergencyMode() {
        emergencyMode = false

        qosManager.disableEmergencyMode()
        routingEngine.disableEmergencyMode()

        emitEvent(NetworkOrchestratorEvent.EmergencyModeDisabled)

        Timber.i("Emergency mode disabled")
    }

    /**
     * Update network configuration
     */
    suspend fun updateConfiguration(config: NetworkConfiguration) {
        networkConfig = config

        // Apply configuration to components
        // Apply configuration to components
        applyConfiguration(config)

        emitEvent(NetworkOrchestratorEvent.ConfigurationUpdated)
    }

    /**
     * Get current configuration
     */
    fun getConfiguration(): NetworkConfiguration {
        return networkConfig
    }

    /**
     * Shutdown the network
     */
    suspend fun shutdown() {
        Timber.i("Shutting down network orchestrator")

        // Stop network if running
        // Stop network if running
        if (networkState == OrchestratorNetworkState.RUNNING) {
            stop()
        }

        // Cancel background jobs
        // Cancel background jobs
        heartbeatJob?.cancel()
        topologyJob?.cancel()
        statisticsJob?.cancel()
        messageProcessorJob?.cancel()

        // Shutdown components
        // Shutdown components
        connectionManager.shutdown()
        routingEngine.stop()
        transportManager.shutdown()

        // Cancel scope
        // Cancel scope
        orchestratorScope.cancel()

        updateNetworkState(OrchestratorNetworkState.SHUTDOWN)

        Timber.i("Network orchestrator shut down")
    }

    // Private methods
    // Private methods

    private suspend fun initializeTransportLayer() {
        transportManager.initialize()
        transportManager.setGlobalPowerMode(PowerMode.NORMAL)
    }

    private suspend fun initializeConnectionLayer() {
        connectionManager.initialize()
    }

    private suspend fun initializeRoutingLayer() {
        routingEngine.initialize()
    }

    private suspend fun initializeSecurityLayer() {
        Timber.d("Initializing security layer")
        try {
            // Security channel ready (initialization happens in constructor)
            Timber.i("Security layer initialized")
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize security layer")
            throw SecurityException("Security initialization failed", e)
        }
    }

    private fun startBackgroundJobs() {
        heartbeatJob = orchestratorScope.launch {
            performHeartbeat()
        }

        topologyJob = orchestratorScope.launch {
            updateTopology()
        }

        statisticsJob = orchestratorScope.launch {
            updateStatistics()
        }

        messageProcessorJob = orchestratorScope.launch {
            processMessageQueue()
        }
    }

    private suspend fun performHeartbeat() {
        while (networkState == OrchestratorNetworkState.RUNNING) {
            delay(HEARTBEAT_INTERVAL)

            // Send heartbeat to all connected peers
            // Send heartbeat to all connected peers
            activePeers.values.forEach { session ->
                sendHeartbeat(session.peerId)
            }

            // Check for stale connections
            // Check for stale connections
            checkStaleConnections()
        }
    }

    private suspend fun updateTopology() {
        while (networkState == OrchestratorNetworkState.RUNNING) {
            delay(TOPOLOGY_UPDATE_INTERVAL)

            val routes = routingTable.getAllRoutes()
            val connections = connectionManager.getActiveConnections()
                .map { it.connectionInfo }

            networkTopology.update(routes, connections)

            emitEvent(NetworkOrchestratorEvent.TopologyUpdated(networkTopology.getSnapshot()))
        }
    }

    private suspend fun updateStatistics() {
        while (networkState == OrchestratorNetworkState.RUNNING) {
            delay(STATISTICS_UPDATE_INTERVAL)

            // Existing statistics update
            statisticsCollector.update(
                connectionStats = connectionManager.getStatistics(),
                routingStats = routingEngine.getStatistics(),
                transportStats = transportManager.getStatistics()
            )

            // ADDED: Update transport health scores
            updateTransportHealth()

            // ADDED: Check connection health and migrate if needed
            checkConnectionHealth(networkConfig)

            // ADD THIS: AI-based network health monitoring
            val health = assessNetworkHealth()
            if (health == NetworkHealthStatus.CRITICAL) {
                Timber.w("Network health is CRITICAL, consider enabling emergency mode")
                // Could auto-trigger emergency mode
            } else if (health == NetworkHealthStatus.DEGRADED) {
                Timber.w("Network health is DEGRADED")
            }
        }
    }
    private suspend fun heartbeatTask() {
        while (networkState == OrchestratorNetworkState.RUNNING) {
            delay(HEARTBEAT_INTERVAL) // 30 seconds

            try {
                val now = System.currentTimeMillis()
                val deadPeers = mutableListOf<String>()

                activePeers.forEach { (peerId, session) ->
                    val timeSinceActivity = now - session.lastActivity

                    // AI-based health prediction
                    val nodeScore = ai.scoreNode(peerId)
                    val predictedFailure = ai.predictFailureProbability(
                        transportType = TransportType.WIFI_DIRECT,
                        recentFailures = statisticsCollector.getFailureCount(peerId),
                        windowSize = 10
                    )

                    // Smart timeout: reliable nodes get more time
                    val timeout = if (nodeScore > 0.7) {
                        HEARTBEAT_INTERVAL * 3 // 90s for reliable nodes
                    } else {
                        HEARTBEAT_INTERVAL * 2 // 60s for normal nodes
                    }

                    if (timeSinceActivity > timeout || predictedFailure > 0.85) {
                        Timber.w("AI: Peer $peerId unhealthy (inactive: ${timeSinceActivity}ms, score: $nodeScore, failure prob: $predictedFailure)")
                        deadPeers.add(peerId)
                    } else {
                        // Send heartbeat
                        try {
                            val heartbeat = NetworkMessage(
                                type = OrchestratorMessageType.DATA,
                                payload = "heartbeat".toByteArray()
                            )

                            // Lower priority for unreliable nodes
                            val priority = if (nodeScore < 0.4) {
                                OrchestratorMessagePriority.LOW
                            } else {
                                OrchestratorMessagePriority.NORMAL
                            }

                            sendMessage(peerId, heartbeat, MessageOptions(priority = priority))

                            // Update activity timestamp on successful send
                            session.lastActivity = now
                            orchestratorLifecycle.onPeerKeepalive(peerId)

                            Timber.v("AI: Heartbeat to $peerId (score: $nodeScore)")
                        } catch (e: Exception) {
                            Timber.w(e, "Failed heartbeat to $peerId")
                            deadPeers.add(peerId)
                        }
                    }
                }

                // Clean up dead peers
                // Clean up dead peers
                deadPeers.forEach { peerId ->
                    Timber.i("AI: Removing dead peer $peerId")
                    orchestratorLifecycle.onPeerTimeout(peerId)

                    activePeers.remove(peerId)
                    networkTopology.removePeer(peerId)
                    connectionManager.disconnectFromPeer(peerId)
                    emitEvent(NetworkOrchestratorEvent.PeerDisconnected(peerId))
                }

                // Network health assessment
                val health = assessNetworkHealth()
                Timber.d("AI: Network health = $health (${activePeers.size} peers)")

            } catch (e: Exception) {
                Timber.e(e, "Error in heartbeat task")
            }
        }
    }
    private suspend fun processMessageQueue() {
        while (networkState == OrchestratorNetworkState.RUNNING) {
            val pending = messageQueue.dequeue()

            if (pending != null) {
                sendMessageImmediately(pending)
            } else {
                delay(100)
            }
        }
    }

    private suspend fun sendMessageImmediately(pending: PendingMessage): MessageResult {
        return try {
            // Prepare message data
            // Prepare message data
            val data = serializeMessage(pending.message)
            val nextHop = pending.route.fullPath.split(",").getOrNull(1) ?: pending.destination
            // Encrypt if required
            // Encrypt if required
            val finalData = if (pending.options.encrypt) {
                secureChannel.encrypt(nextHop, data) ?: data
            } else {
                data
            }

            // Send through connection layer
            // Send through connection layer
            val sent = connectionManager.sendData(
                nextHop,
                finalData as ByteArray,
                convertToSendRequirements(pending.options)
            )

            if (sent) {
                pendingMessages.remove(pending.id)
                statisticsCollector.recordMessageSent(pending.message)
                MessageResult.Success(pending.id)
            } else {
                handleSendFailure(pending)
            }

        } catch (e: Exception) {
            Timber.e(e, "Failed to send message ${pending.id}")
            handleSendFailure(pending)
        }
    }

    private suspend fun handleSendFailure(pending: PendingMessage): MessageResult {
        pending.attempts++

        // AI-driven retry decision
        val failureProbability = ai.predictFailureProbability(
            transportType = TransportType.WIFI_DIRECT, // Can be dynamic based on route
            recentFailures = pending.attempts,
            windowSize = 10
        )

        val nodeScore = ai.scoreNode(pending.destination)

        // Smart retry logic
        val shouldRetry = when {
            // Don't retry if AI predicts very high failure probability
            failureProbability > 0.9 -> {
                Timber.w("AI: High failure probability ($failureProbability) for ${pending.destination}, stopping retries")
                false
            }
            // Don't retry if node score is very low and multiple attempts failed
            nodeScore < 0.3 && pending.attempts >= 2 -> {
                Timber.w("AI: Low node score ($nodeScore) and ${pending.attempts} attempts, stopping retries")
                false
            }
            // Allow more retries for high-value nodes
            nodeScore > 0.7 && pending.attempts < MAX_MESSAGE_RETRIES + 2 -> {
                Timber.d("AI: High node score ($nodeScore), allowing extended retries")
                true
            }
            // Standard retry limit
            pending.attempts < MAX_MESSAGE_RETRIES -> true
            else -> false
        }

        if (shouldRetry) {
            // Re-queue for retry
            messageQueue.enqueue(pending)
            Timber.d("AI: Retrying message ${pending.id} (attempt ${pending.attempts}, failure prob: $failureProbability)")
            return MessageResult.Retrying(pending.id, pending.attempts)
        } else {
            pendingMessages.remove(pending.id)
            Timber.w("AI: Giving up on message ${pending.id} after ${pending.attempts} attempts")
            return MessageResult.Failure("Max retries exceeded or high failure probability")
        }
    }
    private fun assessNetworkHealth(): NetworkHealthStatus {
        if (activePeers.isEmpty()) {
            return NetworkHealthStatus.CRITICAL
        }

        // Calculate average AI score across all peers
        val avgNodeScore = activePeers.keys
            .map { ai.scoreNode(it) }
            .average()

        // Get statistics-based metrics
        val packetLoss = statisticsCollector.getPacketLossRate()
        val avgLatency = statisticsCollector.getAverageLatency()

        // Combined health assessment
        val healthScore = (avgNodeScore * 0.5) +
                ((1.0 - packetLoss) * 0.3) +
                (if (avgLatency < 100) 0.2 else if (avgLatency < 500) 0.1 else 0.0)

        return when {
            healthScore > 0.8 -> NetworkHealthStatus.EXCELLENT
            healthScore > 0.6 -> NetworkHealthStatus.GOOD
            healthScore > 0.4 -> NetworkHealthStatus.DEGRADED
            else -> NetworkHealthStatus.CRITICAL
        }.also {
            Timber.d("AI: Network health = $it (score: $healthScore, avgNodeScore: $avgNodeScore)")
        }
    }

    enum class NetworkHealthStatus {
        EXCELLENT,
        GOOD,
        DEGRADED,
        CRITICAL
    }

    // ========== Transport Health Management (MOVED FROM HYBRID) ==========

    /**
     * Update transport health scores
     */
    private suspend fun updateTransportHealth() {
        TransportType.values().forEach { type ->
            val transport = when (type) {
                TransportType.WIFI_DIRECT -> transportManager.wifiDirectTransport
                TransportType.BLUETOOTH_CLASSIC -> transportManager.bluetoothTransport
                TransportType.BLUETOOTH_LE -> transportManager.bluetoothLeTransport
                TransportType.NEARBY_CONNECTIONS -> transportManager.nearbyTransport
                TransportType.WIFI_AWARE -> transportManager.wifiAwareTransport
                TransportType.HOTSPOT -> transportManager.hotspotTransport
                else -> null
            } as? com.aethernet.network.core.Transport

            if (transport != null) {
                val health = com.aethernet.network.transport.TransportHealth(
                    isAvailable = true,
                    signalStrength = -50,
                    averageLatency = 0L,
                    packetLoss = 0f,
                    activeConnections = activePeers.values.count {
                        // Count connections using this transport type
                        true // Simplified - would need transport type tracking in PeerSession
                    },
                    errorCount = 0,
                    lastError = null,
                    needsRestart = false
                )

                val score = calculateHealthScore(health)

                transportHealthScores[type] = HealthScore(
                    value = score,
                    timestamp = System.currentTimeMillis(),
                    health = health
                )
            }
        }
    }

    /**
     * Calculate normalized health score
     */
    private fun calculateHealthScore(health: com.aethernet.network.transport.TransportHealth): Float {
        if (!health.isAvailable) return 0f

        val latencyScore = (1f - (health.averageLatency / 1000f)).coerceIn(0f, 1f)
        val lossScore = 1f - health.packetLoss.coerceIn(0f, 1f)
        val errorScore = (1f - (health.errorCount / 100f)).coerceIn(0f, 1f)

        return (latencyScore * 0.4f + lossScore * 0.4f + errorScore * 0.2f)
    }

    /**
     * Migrate connection to better transport
     */
    suspend fun migrateConnection(peerId: String, config: NetworkConfiguration): Boolean {
        val session = activePeers[peerId] ?: return false

        // Check cooldown
        val lastSwitch = lastTransportSwitch[peerId] ?: 0
        if (System.currentTimeMillis() - lastSwitch < config.transportSwitchCooldownMs) {
            return false
        }

        // AI: Use predictive transport selection
        val availableTypes = transportManager.getAvailableTransports().mapNotNull { transport ->
            when (transport) {
                is com.aethernet.network.transport.WifiDirectTransport -> TransportType.WIFI_DIRECT
                is com.aethernet.network.transport.BluetoothTransport -> TransportType.BLUETOOTH_CLASSIC
                is com.aethernet.network.transport.BluetoothLeTransport -> TransportType.BLUETOOTH_LE
                is com.aethernet.network.transport.NearbyTransport -> TransportType.NEARBY_CONNECTIONS
                is com.aethernet.network.transport.WifiAwareTransport -> TransportType.WIFI_AWARE
                is com.aethernet.network.transport.HotspotTransport -> TransportType.HOTSPOT
                else -> null
            }
        }

        val predictedTransport = if (availableTypes.isNotEmpty()) {
            ai.predictBestTransport(availableTypes, isHighPriority = false)
        } else null

        val betterTransport = predictedTransport ?: return false

        Timber.i("Migrating $peerId to $betterTransport (AI predicted)")

        val result = connectionManager.migrateConnection(peerId, betterTransport)

        if (result is ConnectionLayerResult.Success) {
            // Update session with new transport info
            activePeers[peerId] = session.copy(
                connectionInfo = result.connectionInfo
            )

            lastTransportSwitch[peerId] = System.currentTimeMillis()

            statisticsCollector.recordTransportMigration(peerId, betterTransport)

            return true
        }

        return false
    }

    /**
     * Get transport health scores for external monitoring
     */
    fun getTransportHealthScores(): Map<TransportType, HealthScore> {
        return transportHealthScores.toMap()
    }

    /**
     * Select best transport (MOVED FROM HYBRID)
     */
    suspend fun selectBestTransport(
        peerId: String? = null,
        requirements: ConnectionRequirements,
        config: NetworkConfiguration
    ): TransportType? {

        val availableTransports = transportManager.getAvailableTransports()
        if (availableTransports.isEmpty()) return null

        val activeTransportCounts = activePeers.values
            .groupingBy { it.connectionInfo.transport.type }
            .eachCount()

        // AI: Use ML routing if enabled
        if (config.enableMLRouting) {
            val availableTypes = availableTransports.mapNotNull { transport ->
                when (transport) {
                    is com.aethernet.network.transport.WifiDirectTransport -> TransportType.WIFI_DIRECT
                    is com.aethernet.network.transport.BluetoothTransport -> TransportType.BLUETOOTH_CLASSIC
                    is com.aethernet.network.transport.BluetoothLeTransport -> TransportType.BLUETOOTH_LE
                    is com.aethernet.network.transport.NearbyTransport -> TransportType.NEARBY_CONNECTIONS
                    is com.aethernet.network.transport.WifiAwareTransport -> TransportType.WIFI_AWARE
                    is com.aethernet.network.transport.HotspotTransport -> TransportType.HOTSPOT
                    else -> null
                }
            }

            // Get AI prediction
            val aiPrediction = if (availableTypes.isNotEmpty()) {
                ai.predictBestTransport(
                    availableTypes,
                    isHighPriority = requirements.requireReliable
                )
            } else null

            if (aiPrediction != null) {
                // Use advanced transport selection with AI guidance
                val criteria = TransportSelectionCriteria(
                    preferredTransports = listOf(aiPrediction),
                    requiredBandwidth = requirements.minBandwidth,
                    maxLatency = requirements.maxLatency,
                    requireEncryption = requirements.requireEncryption,
                    requireReliable = requirements.requireReliable,
                    preferReliability = requirements.requireReliable,
                    preferLatency = requirements.maxLatency < 100L
                )

                val advancedTransport = transportManager.selectTransportAdvanced("", criteria)
                if (advancedTransport != null) {
                    Timber.d("AI + Advanced selection: ${advancedTransport.type}")
                    return advancedTransport.type
                }
            }

            // Try peer-aware selection if we have peer info
            val peerInfo = if (peerId != null) peerRepository.getOrNull(peerId) else null
            return if (peerInfo != null) {
                transportManager.selectTransportForPeer(peerInfo, requirements)
            } else {
                transportManager.selectTransportML(requirements)
            }
        }

        // Map Transport to TransportType
        val transportMap = availableTransports.associateWith { transport ->
            when {
                transport is com.aethernet.network.transport.WifiDirectTransport -> TransportType.WIFI_DIRECT
                transport is com.aethernet.network.transport.BluetoothTransport -> TransportType.BLUETOOTH_CLASSIC
                transport is com.aethernet.network.transport.BluetoothLeTransport -> TransportType.BLUETOOTH_LE
                transport is com.aethernet.network.transport.NearbyTransport -> TransportType.NEARBY_CONNECTIONS
                transport is com.aethernet.network.transport.WifiAwareTransport -> TransportType.WIFI_AWARE
                transport is com.aethernet.network.transport.HotspotTransport -> TransportType.HOTSPOT
                else -> null
            }
        }

        // AI: Use predictive transport selection for high priority connections
        if (requirements.requireReliable) {
            val availableTypes = transportMap.values.filterNotNull()
            val predicted = ai.predictBestTransport(
                availableTypes,
                isHighPriority = true
            )
            if (predicted != null && (activeTransportCounts[predicted] ?: 0) < config.maxConcurrentTransports) {
                Timber.d("AI predicted best transport: $predicted")
                return predicted
            }
        }

        return transportMap.entries
            .filter { (_, type) ->
                type != null &&
                        transportHealthScores[type]?.value ?: 0f >= config.transportHealthThreshold &&
                        (activeTransportCounts[type] ?: 0) < config.maxConcurrentTransports
            }
            .maxByOrNull { (_, type) ->
                transportHealthScores[type]?.value ?: 0f
            }
            ?.value
    }

    /**
     * Check connection health and migrate if needed (MOVED FROM HYBRID)
     */
    suspend fun checkConnectionHealth(config: NetworkConfiguration) {
        activePeers.values.forEach { session ->
            val health = getConnectionHealth(session)

            if (health < config.connectionHealthThreshold && config.connectionMigrationEnabled) {
                Timber.w("Connection to ${session.peerId} unhealthy: $health")
                migrateConnection(session.peerId, config)
            }
        }
    }

    /**
     * Get connection health score (MOVED FROM HYBRID)
     */
    private fun getConnectionHealth(session: PeerSession): Float {
        val info = session.connectionInfo
        val age = System.currentTimeMillis() - session.lastActivity

        if (age > 30000) return 0.3f

        val latencyScore = (1f - (info.latency / 1000f)).coerceIn(0f, 1f)
        val lossScore = 1f - info.packetLoss.coerceIn(0f, 1f)

        return (latencyScore * 0.5f + lossScore * 0.5f)
    }

    private suspend fun sendHeartbeat(peerId: String) {
        val heartbeat = NetworkMessage(
            type = OrchestratorMessageType.HEARTBEAT,
            payload = ByteArray(0),
            timestamp = System.currentTimeMillis()
        )

        sendMessage(peerId, heartbeat, MessageOptions(priority = OrchestratorMessagePriority.LOW))
    }

    private fun checkStaleConnections() {
        val now = System.currentTimeMillis()

        activePeers.entries.removeIf { (peerId, session) ->
            if (now - session.lastActivity > networkConfig.connectionTimeout) {
                Timber.w("Removing stale connection: $peerId")
                orchestratorScope.launch {
                    disconnectPeer(peerId)
                }
                true
            } else {
                false
            }
        }
    }

    private suspend fun exchangeRoutingInfo(peerId: String) {
        val localRoutes = routingTable.getAllRoutes()
        val routingInfo = NetworkMessage(
            type = OrchestratorMessageType.ROUTING_UPDATE,
            payload = serializeRoutes(localRoutes)
        )

        sendMessage(peerId, routingInfo)
    }

    private fun subscribeToEvents() {
        // Connection events (LOW-LEVEL RUNTIME)
        orchestratorScope.launch {
            connectionManager.events.collect { event ->
                handleConnectionEvent(event)
            }
        }

        // Routing events (LOW-LEVEL RUNTIME)
        orchestratorScope.launch {
            routingEngine.events.collect { event: RouteChangeEvent ->
                handleRouteChangeEvent(event)
            }
        }

        // Transport events (LOW-LEVEL RUNTIME)
        orchestratorScope.launch {
            transportManager.events.collect { event ->
                handleTransportEvent(event)
            }
        }
    }

    private suspend fun handleConnectionEvent(event: ConnectionEvent) {
        when (event) {
            is ConnectionEvent.Established -> {
                Timber.i("Connection established: ${event.peerId}")

                // Add to active peers
                val peerInfo = PeerSession(
                    peerId = event.peerId,
                    connectionInfo = connectionManager.getConnectionInfo(event.peerId) ?: return,
                    establishedAt = System.currentTimeMillis(),
                    lastActivity = System.currentTimeMillis()
                )
                activePeers[event.peerId] = peerInfo

                // Update statistics
                statisticsCollector.recordPeerConnected(event.peerId)

                // Notify lifecycle manager
                orchestratorLifecycle.onPeerDiscovered(event.peerId)

                // Exchange routing information
                exchangeRoutingInfo(event.peerId)

                // Update network topology
                networkTopology.addPeer(event.peerId)

                // Emit orchestrator event with transport type
                emitEvent(NetworkOrchestratorEvent.PeerConnected(event.peerId, peerInfo.connectionInfo.transport.type))
            }

            is ConnectionEvent.Closed -> {
                Timber.i("Connection closed: ${event.peerId}")

                // Remove from active peers
                activePeers.remove(event.peerId)

                // Update statistics
                statisticsCollector.recordPeerDisconnected(event.peerId)

                // Notify lifecycle manager
                orchestratorLifecycle.onPeerDisconnected(event.peerId, "connection_closed")

                // Remove from topology
                networkTopology.removePeer(event.peerId)

                // Invalidate routes through this peer
                orchestratorScope.launch {
                    routingTable.invalidateRoutesThrough(event.peerId)
                }

                // Emit orchestrator event
                emitEvent(NetworkOrchestratorEvent.PeerDisconnected(event.peerId))
            }

            is ConnectionEvent.Failed -> {
                Timber.w("Connection failed: ${event.peerId} - ${event.reason}")

                // Remove if was active
                activePeers.remove(event.peerId)

                // Record failure
                statisticsCollector.recordConnectionFailure(event.peerId, event.reason)

                // Notify lifecycle manager
                orchestratorLifecycle.onPeerDisconnected(event.peerId, event.reason)

                // Trigger recovery if appropriate
                if (shouldAttemptRecovery(event.peerId)) {
                    orchestratorScope.launch {
                        delay(5000) // Wait before retry
                        attemptReconnection(event.peerId)
                    }
                }

                // Emit orchestrator event (transport unknown for connection failures)
                emitEvent(NetworkOrchestratorEvent.ConnectionFailed(event.peerId, event.reason, attemptedTransport = null))
            }

            is ConnectionEvent.Migrated -> {
                Timber.i("Transport migrated for ${event.peerId} to ${event.newTransport}")

                // Update peer info
                activePeers[event.peerId]?.let { peer ->
                    connectionManager.getConnectionInfo(event.peerId)?.let { newInfo ->
                        activePeers[event.peerId] = peer.copy(
                            connectionInfo = newInfo,
                            lastActivity = System.currentTimeMillis()
                        )
                    }
                }

                statisticsCollector.recordTransportMigration(event.peerId, event.newTransport)
                emitEvent(NetworkOrchestratorEvent.TransportChanged(event.peerId, event.oldTransport, event.newTransport))
            }
        }
    }

    private suspend fun handleRouteChangeEvent(event: RouteChangeEvent) {
        when (event) {
            is RouteChangeEvent.RouteAdded -> {
                Timber.d("Route added to ${event.destination} (${event.hops} hops)")

                // Update topology
                networkTopology.updateRoute(event.destination, event.hops)

                // Update statistics
                statisticsCollector.recordRouteDiscovery(event.destination, event.hops, 0)

                // Process queued messages for this destination
                processQueuedMessages(event.destination)

                // Emit event
                emitEvent(NetworkOrchestratorEvent.RouteDiscovered(event.destination))
            }

            is RouteChangeEvent.RouteRemoved -> {
                Timber.d("Route removed to ${event.destination}")

                // Update topology
                networkTopology.removeRoute(event.destination)

                // Update statistics
                statisticsCollector.recordRouteFailure(event.destination)

                // Queue messages destined for this peer
                queueMessagesForDestination(event.destination)

                // Emit event
                emitEvent(NetworkOrchestratorEvent.RouteLost(event.destination))
            }

            is RouteChangeEvent.RouteUpdated -> {
                Timber.d("Route updated to ${event.destination} (${event.hops} hops)")

                // Update topology
                networkTopology.updateRoute(event.destination, event.hops)

                // Update statistics
                statisticsCollector.recordRouteRepair(event.destination)

                // Emit event
                emitEvent(NetworkOrchestratorEvent.RouteUpdated(event.destination))
            }

            is RouteChangeEvent.RouteFailed -> {
                Timber.w("Route failed to ${event.destination}")

                // Update statistics
                statisticsCollector.recordRouteFailure(event.destination)

                // Trigger route discovery
                orchestratorScope.launch {
                    routingEngine.findProtocolRoute(event.destination)
                }

                // Emit event
                emitEvent(NetworkOrchestratorEvent.RouteFailed(event.destination))
            }
        }
    }

    private suspend fun handleTransportEvent(event: com.aethernet.network.transport.TransportEvent) {
        when (event) {
            is com.aethernet.network.transport.TransportEvent.Available -> {
                Timber.i("Transport available")
                // Update transport health tracking
                updateTransportHealth()
            }
            is com.aethernet.network.transport.TransportEvent.Unavailable -> {
                Timber.w("Transport unavailable")
                // Update transport health tracking
                updateTransportHealth()
            }
            is com.aethernet.network.transport.TransportEvent.Connected -> {
                Timber.i("Transport connected: ${event.peerId}")
            }
            is com.aethernet.network.transport.TransportEvent.Disconnected -> {
                Timber.w("Transport disconnected: ${event.peerId}")
            }
            is com.aethernet.network.transport.TransportEvent.ConnectionFailed -> {
                Timber.e("Transport connection failed: ${event.peerId} - ${event.reason}")
            }
            else -> {}
        }
    }

    private fun shouldAttemptRecovery(peerId: String): Boolean {
        if (emergencyMode || networkState != OrchestratorNetworkState.RUNNING) {
            return false
        }

        // Use AI node score to decide recovery
        val nodeScore = ai.scoreNode(peerId)
        if (nodeScore < 0.3) {
            Timber.w("Node $peerId has low AI score ($nodeScore), skipping recovery")
            return false
        }

        val failures = statisticsCollector.getFailureCount(peerId)
        if (failures > 5) {
            Timber.w("Too many failures for $peerId ($failures), skipping recovery")
            return false
        }

        val wasRecentPeer = activePeers.containsKey(peerId) ||
                (System.currentTimeMillis() - statisticsCollector.getLastDisconnectTime(peerId)) < 60000

        return wasRecentPeer
    }

    private suspend fun attemptReconnection(peerId: String) {
        Timber.i("Attempting reconnection to $peerId")

        try {
            val result = connectToPeer(peerId, ConnectionRequirements())

            when (result) {
                is ConnectionResult.Success -> {
                    Timber.i("Successfully reconnected to $peerId")
                }
                is ConnectionResult.Failure -> {
                    Timber.w("Failed to reconnect to $peerId: ${result.reason}")
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Error during reconnection attempt to $peerId")
        }
    }

    private suspend fun processQueuedMessages(destination: String) {
        Timber.d("Processing queued messages for $destination")

        try {
            // Get all pending messages for this destination
            val messagesToSend = pendingMessages.values
                .filter { it.destination == destination }
                .sortedBy { it.createdAt }

            if (messagesToSend.isEmpty()) {
                Timber.d("No queued messages for $destination")
                return
            }

            Timber.i("Found ${messagesToSend.size} queued messages for $destination")

            // Attempt to send each message
            messagesToSend.forEach { pending ->
                try {
                    val result = sendMessageImmediately(pending)

                    when (result) {
                        is MessageResult.Success -> {
                            Timber.d("Sent queued message ${pending.id} to $destination")
                        }
                        is MessageResult.Failure -> {
                            Timber.w("Failed to send queued message ${pending.id}: ${result.reason}")
                        }
                        else -> {
                            Timber.d("Message ${pending.id} result: $result")
                        }
                    }

                    // Small delay between messages to avoid overwhelming the network
                    delay(50)

                } catch (e: Exception) {
                    Timber.e(e, "Error sending queued message ${pending.id}")
                }
            }

        } catch (e: Exception) {
            Timber.e(e, "Error processing queued messages for $destination")
        }
    }

    private suspend fun queueMessagesForDestination(destination: String) {
        Timber.d("Route lost to $destination, messages will be queued automatically")

        // Messages are already in pendingMessages map
        // When route is restored, processQueuedMessages will send them

        val queuedCount = pendingMessages.values.count { it.destination == destination }
        if (queuedCount > 0) {
            Timber.i("$queuedCount messages queued for $destination awaiting route recovery")
        }
    }
    private fun createLocalNodeInfo(nodeId: String): NodeInfo {
        return NodeInfo(
            nodeId = nodeId,
            version = NETWORK_VERSION,
            capabilities = determineCapabilities(),
            resources = determineResources()
        )
    }

    private fun determineCapabilities(): Set<NodeCapability> {
        return setOf(
            NodeCapability.ROUTING,
            NodeCapability.RELAY,
            NodeCapability.STORAGE
        )
    }

    private fun determineResources(): NodeResources {
        // Get real battery level from DeviceCapabilitiesManager
        val batteryLevel = com.aethernet.core.DeviceCapabilitiesManager.dynamicState.value.batteryLevel

        return NodeResources(
            cpuCores = Runtime.getRuntime().availableProcessors(),
            memoryMB = Runtime.getRuntime().maxMemory() / 1048576,
            batteryLevel = batteryLevel
        )
    }

    private fun updateNetworkState(newState: OrchestratorNetworkState) {
        val oldState = networkState
        networkState = newState
        stateFlow.value = newState

        Timber.d("Network state changed: $oldState -> $newState")
    }

    private suspend fun emitEvent(event: NetworkOrchestratorEvent) {
        _networkEvents.emit(event)
    }

    private fun applyConfiguration(config: NetworkConfiguration) {
        // Apply configuration to components
        transportManager.setGlobalPowerMode(config.powerMode)
    }

    private fun generateMessageId(): String {
        return "msg_${System.currentTimeMillis()}_${kotlin.random.Random.nextInt()}"
    }

    private fun serializeMessage(message: NetworkMessage): ByteArray {
        // Serialize message to bytes
        // Serialize message to bytes
        return message.payload // Simplified
        return message.payload // Simplified
    }

    private fun parseMessage(data: ByteArray, fromPeer: String): NetworkMessage {
        // Parse message from bytes
        // Parse message from bytes
        return NetworkMessage(
            type = OrchestratorMessageType.DATA,
            payload = data
        )
    }

    private fun serializeRoutes(routes: List<com.aethernet.network.routing.Route>): ByteArray {
        val builder = StringBuilder()
        routes.forEach { route ->
            builder.append("${route.destination},${route.nextHop},${route.metric};")
        }
        return builder.toString().toByteArray()
    }

    private fun serializeEncrypted(encrypted: ByteArray): ByteArray {
        // Encrypted data is already in byte form
        return encrypted
    }

    private fun convertToSendRequirements(options: MessageOptions): ConnectionRequirements {
        return ConnectionRequirements(
            requireReliable = options.reliable,
            minBandwidth = when (options.priority) {
                OrchestratorMessagePriority.CRITICAL -> 10000000
                OrchestratorMessagePriority.HIGH -> 5000000
                OrchestratorMessagePriority.NORMAL -> 1000000
                OrchestratorMessagePriority.LOW -> 500000
            },
            maxLatency = when (options.priority) {
                OrchestratorMessagePriority.CRITICAL -> 50
                OrchestratorMessagePriority.HIGH -> 100
                OrchestratorMessagePriority.NORMAL -> 500
                OrchestratorMessagePriority.LOW -> 1000
            },
            preferredTransports = if (options.priority == OrchestratorMessagePriority.CRITICAL) {
                listOf(TransportType.WIFI_DIRECT, TransportType.NEARBY_CONNECTIONS)
            } else {
                emptyList()
            }
        )
    }

    // ═══════════════════════════════════════════════════════════════════════════════
    // SETTINGS INTEGRATION METHODS
    // ═══════════════════════════════════════════════════════════════════════════════

    /** Current routing protocol configuration */
    private var primaryRoutingProtocol: com.aethernet.network.routing.ProtocolType =
        com.aethernet.network.routing.ProtocolType.AODV
    private var fallbackRoutingProtocol: com.aethernet.network.routing.ProtocolType? = null

    /**
     * Set routing policy (protocol selection)
     * @param primary Primary routing protocol to use
     * @param fallback Optional fallback protocol
     */
    fun setRoutingPolicy(
        primary: com.aethernet.network.routing.ProtocolType,
        fallback: com.aethernet.network.routing.ProtocolType? = null
    ) {
        primaryRoutingProtocol = primary
        fallbackRoutingProtocol = fallback
        Timber.i("Routing policy updated: primary=$primary, fallback=$fallback")
    }

    /**
     * Get current routing policy
     */
    fun getRoutingPolicy(): Pair<com.aethernet.network.routing.ProtocolType, com.aethernet.network.routing.ProtocolType?> {
        return primaryRoutingProtocol to fallbackRoutingProtocol
    }

}

// Supporting classes and enums
// Supporting classes and enums

/**
 * Network state
 */
enum class OrchestratorNetworkState {
    UNINITIALIZED,
    INITIALIZING,
    READY,
    STARTING,
    RUNNING,
    STOPPING,
    STOPPED,
    ERROR,
    SHUTDOWN
}


/**
 * Network configuration
 */
data class NetworkConfiguration(
    val nodeId: String = "",
    val powerMode: com.aethernet.network.orchestrator.PowerMode = com.aethernet.network.orchestrator.PowerMode.NORMAL,
    val routingConfig: com.aethernet.network.routing.RoutingConfig = com.aethernet.network.routing.RoutingConfig(),
    val connectionTimeout: Long = 300000,
    val enableEncryption: Boolean = true,
    val enableCompression: Boolean = true,
    val messageTimeout: Long = 30000L,
    val enableMLRouting: Boolean = true,
    val enableAutoOptimization: Boolean = true,
    val maxConcurrentTransports: Int = 3,
    val transportHealthThreshold: Float = 0.6f,
    val connectionHealthThreshold: Float = 0.5f,
    val transportSwitchCooldownMs: Long = 5000L,
    val connectionMigrationEnabled: Boolean = true
)

/**
 * Network message
 */
data class NetworkMessage(
    val type: OrchestratorMessageType,
    val payload: ByteArray,
    val headers: Map<String, String> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as? NetworkMessage ?: return false

        if (type != other.type) return false
        if (!payload.contentEquals(other.payload)) return false
        if (headers != other.headers) return false
        if (timestamp != other.timestamp) return false

        return true
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + headers.hashCode()
        result = 31 * result + timestamp.hashCode()
        return result
    }
}

/**
 * Message types
 */
enum class OrchestratorMessageType {
    DATA,
    CONTROL,
    HEARTBEAT,
    ROUTING_UPDATE,
    TOPOLOGY_UPDATE,
    EMERGENCY
}

/**
 * Message options
 */
data class MessageOptions(
    val priority: OrchestratorMessagePriority = OrchestratorMessagePriority.NORMAL,
    val reliable: Boolean = true,
    val ordered: Boolean = true,
    val encrypt: Boolean = false,
    val compress: Boolean = false,
    val ttl: Int = 64,
    val timeout: Long = MESSAGE_TIMEOUT
)

/**
 * Message priority
 */
enum class OrchestratorMessagePriority {
    CRITICAL,
    HIGH,
    NORMAL,
    LOW
}

/**
 * Message result
 */
sealed class MessageResult {
    data class Success(val messageId: String) : MessageResult()
    data class Queued(val messageId: String) : MessageResult()
    data class Retrying(val messageId: String, val attempt: Int) : MessageResult()
    object NoRoute : MessageResult()
    data class Failure(val reason: String) : MessageResult()
}

/**
 * Received message
 */
data class OrchestratorReceivedMessage(
    val message: NetworkMessage,
    val fromPeer: String,
    val receivedAt: Long
)

/**
 * Message filter
 */
sealed class MessageFilter {
    object All : MessageFilter()
    data class ByType(val types: Set<OrchestratorMessageType>) : MessageFilter()
    data class ByPeer(val peerIds: Set<String>) : MessageFilter()

    fun matches(message: NetworkMessage): Boolean {
        return when (this) {
            is All -> true
            is ByType -> message.type in types
            is ByPeer -> false // Would need peer info
            is ByPeer -> false // Would need peer info
        }
    }
}

/**
 * Network orchestrator events
 */
sealed class NetworkOrchestratorEvent {
    data class NetworkInitialized(val nodeId: String) : NetworkOrchestratorEvent()
    object NetworkStarted : NetworkOrchestratorEvent()
    object NetworkStopped : NetworkOrchestratorEvent()
    data class PeerConnected(val peerId: String, val transport: TransportType) : NetworkOrchestratorEvent()
    data class PeerDisconnected(val peerId: String) : NetworkOrchestratorEvent()
    data class TopologyUpdated(val topology: NetworkTopologySnapshot) : NetworkOrchestratorEvent()
    object ConfigurationUpdated : NetworkOrchestratorEvent()
    object EmergencyModeEnabled : NetworkOrchestratorEvent()
    object EmergencyModeDisabled : NetworkOrchestratorEvent()
    data class ConnectionFailed(val peerId: String, val reason: String, val attemptedTransport: TransportType?) : NetworkOrchestratorEvent()
    data class TransportChanged(val peerId: String, val oldTransport: TransportType, val newTransport: TransportType) : NetworkOrchestratorEvent()
    data class RouteDiscovered(val destination: String) : NetworkOrchestratorEvent()
    data class RouteLost(val destination: String) : NetworkOrchestratorEvent()
    data class RouteUpdated(val destination: String) : NetworkOrchestratorEvent()
    data class RouteFailed(val destination: String) : NetworkOrchestratorEvent()

}

/**
 * Node information
 */
data class NodeInfo(
    val nodeId: String,
    val version: String,
    val capabilities: Set<NodeCapability>,
    val resources: NodeResources
)

/**
 * Node capabilities
 */
enum class NodeCapability {
    ROUTING,
    RELAY,
    GATEWAY,
    STORAGE,
    COMPUTE,
    SENSOR
}

/**
 * Node resources
 */
data class NodeResources(
    val cpuCores: Int,
    val memoryMB: Long,
    val batteryLevel: Float
)

/**
 * Peer session
 */
private data class PeerSession(
    val peerId: String,
    val connectionInfo: ConnectionInfo,
    val establishedAt: Long,
    var lastActivity: Long = System.currentTimeMillis()
)

/**
 * Pending message
 */
private data class PendingMessage(
    val id: String,
    val message: NetworkMessage,
    val destination: String,
    val route: Route,
    val options: MessageOptions,
    var attempts: Int,
    val createdAt: Long
)

/**
 * Message queue
 */
private class MessageQueue {
    private val queues = mapOf(
        OrchestratorMessagePriority.CRITICAL to mutableListOf<PendingMessage>(),
        OrchestratorMessagePriority.HIGH to mutableListOf<PendingMessage>(),
        OrchestratorMessagePriority.NORMAL to mutableListOf<PendingMessage>(),
        OrchestratorMessagePriority.LOW to mutableListOf<PendingMessage>()
    )

    fun enqueue(message: PendingMessage) {
        queues[message.options.priority]?.add(message)
    }

    fun dequeue(): PendingMessage? {
        for (priority in listOf(
            OrchestratorMessagePriority.CRITICAL,
            OrchestratorMessagePriority.HIGH,
            OrchestratorMessagePriority.NORMAL,
            OrchestratorMessagePriority.LOW
        )) {
            val queue = queues[priority]
            if (!queue.isNullOrEmpty()) {
                return queue.removeAt(0)
            }
        }
        return null
    }

    fun size(): Int = queues.values.sumOf { it.size }
    fun getMessages(destination: String): List<PendingMessage> {
        return queues.values.flatten().filter { it.destination == destination }
    }
}

/**
 * QoS Manager
 */
private class OrchestratorQoSManager {
    private var emergencyMode = false

    fun applyQoS(message: NetworkMessage, options: MessageOptions): MessageOptions {
        return if (emergencyMode && message.type == OrchestratorMessageType.EMERGENCY) {
            options.copy(priority = OrchestratorMessagePriority.CRITICAL)
        } else {
            options
        }
    }

    fun enableEmergencyMode() {
        emergencyMode = true
    }

    fun disableEmergencyMode() {
        emergencyMode = false
    }
}

/**
 * Network topology
 */
private class NetworkTopology {
    private val nodes = mutableSetOf<String>()
    private val edges = mutableSetOf<Pair<String, String>>()

    fun addPeer(peerId: String) {
        nodes.add(peerId)
    }

    fun removePeer(peerId: String) {
        nodes.remove(peerId)
        edges.removeIf { it.first == peerId || it.second == peerId }
    }
    fun updateRoute(destination: String, hops: Int) {
        // Add destination node
        nodes.add(destination)
        Timber.d("Route updated: $destination with $hops hops")
    }

    fun removeRoute(destination: String) {
        // Remove edges to this destination
        edges.removeIf { it.second == destination }
        Timber.d("Route removed: $destination")
    }
    fun update(routes: List<com.aethernet.network.routing.Route>, connections: List<ConnectionInfo>) {
        Timber.d("Updating topology from ${routes.size} routes and ${connections.size} connections")

        try {
            // Update nodes from active connections
            val activeNodes = mutableSetOf<String>()
            connections.forEach { conn ->
                when (conn.status) {
                    ConnectionLayerStatus.CONNECTED -> {
                        activeNodes.add(conn.peerId)
                        nodes.add(conn.peerId)
                    }
                    else -> {}
                }
            }

            // Update edges from routes
            val newEdges = mutableSetOf<Pair<String, String>>()
            routes.forEach { route ->
                val source = route.source
                val nextHop = route.nextHop

                if (source != nextHop && activeNodes.contains(nextHop)) {
                    newEdges.add(Pair(source, nextHop))
                }
            }

            edges.clear()
            edges.addAll(newEdges)

            // Remove inactive nodes
            val inactiveNodes = nodes.filter { !activeNodes.contains(it) }
            inactiveNodes.forEach { removePeer(it) }

            Timber.d("Topology updated: ${nodes.size} nodes, ${edges.size} edges")

        } catch (e: Exception) {
            Timber.e(e, "Error updating topology")
        }
    }

    fun getTotalNodes(): Int = nodes.size

    fun getSnapshot(): NetworkTopologySnapshot {
        return NetworkTopologySnapshot(
            nodes = nodes.toSet(),
            edges = edges.toSet(),
            timestamp = System.currentTimeMillis()
        )
    }
}

/**
 * Network topology snapshot
 */
data class NetworkTopologySnapshot(
    val nodes: Set<String>,
    val edges: Set<Pair<String, String>>,
    val timestamp: Long
)

/**
 * Network statistics collector
 */
private class OrchestratorNetworkStatisticsCollector {
    private val startTime = System.currentTimeMillis()
    var messagesSent = 0L
    var messagesReceived = 0L
    var bytesTransferred = 0L
    private var totalLatency = 0L
    private var latencyCount = 0L
    private var packetsLost = 0L
    private var packetsSent = 0L

    // Peer connection tracking
    private val peerConnections = ConcurrentHashMap<String, Long>() // peerId -> connect time
    private val peerDisconnections = ConcurrentHashMap<String, Long>() // peerId -> disconnect time
    private val connectionFailures = ConcurrentHashMap<String, MutableList<ConnectionFailureRecord>>()
    private var totalPeerConnections = 0L
    private var totalPeerDisconnections = 0L

    // Transport tracking
    private val transportMigrations = mutableListOf<TransportMigrationRecord>()

    // Route tracking
    private val routeDiscoveries = ConcurrentHashMap<String, RouteDiscoveryRecord>()
    private val routeFailures = ConcurrentHashMap<String, MutableList<Long>>()
    private var totalRouteDiscoveries = 0L
    private var totalRouteFailures = 0L
    private var totalRouteRepairs = 0L

    fun getUptime(): Long = System.currentTimeMillis() - startTime

    fun getAverageLatency(): Long {
        return if (latencyCount > 0) totalLatency / latencyCount else 0
    }

    fun getPacketLossRate(): Float {
        return if (packetsSent > 0) packetsLost.toFloat() / packetsSent else 0f
    }

    fun recordMessageSent(message: NetworkMessage) {
        messagesSent++
        bytesTransferred += message.payload.size
        packetsSent++
    }

    fun recordPeerConnected(peerId: String) {
        val now = System.currentTimeMillis()
        peerConnections[peerId] = now
        totalPeerConnections++
        Timber.d("Stats: Peer connected - $peerId (Total: $totalPeerConnections)")
    }
    fun getFailureCount(peerId: String): Int {
        return connectionFailures[peerId]?.size ?: 0
    }

    fun getLastDisconnectTime(peerId: String): Long {
        return peerDisconnections[peerId] ?: 0L
    }
    fun recordPeerDisconnected(peerId: String) {
        val now = System.currentTimeMillis()
        val connectTime = peerConnections[peerId]
        val sessionDuration = if (connectTime != null) now - connectTime else 0L

        peerDisconnections[peerId] = now
        peerConnections.remove(peerId)
        totalPeerDisconnections++

        Timber.d("Stats: Peer disconnected - $peerId (Session: ${sessionDuration}ms)")
    }

    fun recordConnectionFailure(peerId: String, reason: String) {
        val now = System.currentTimeMillis()
        val failures = connectionFailures.getOrPut(peerId) { mutableListOf() }
        failures.add(ConnectionFailureRecord(now, reason))

        // Keep only last 10 failures per peer
        if (failures.size > 10) {
            failures.removeAt(0)
        }

        packetsLost++
        Timber.w("Stats: Connection failed - $peerId: $reason (Total failures: ${failures.size})")
    }

    fun recordTransportMigration(peerId: String, transport: com.aethernet.core.TransportType) {
        val now = System.currentTimeMillis()
        transportMigrations.add(TransportMigrationRecord(peerId, transport, now))

        // Keep only last 100 migrations
        if (transportMigrations.size > 100) {
            transportMigrations.removeAt(0)
        }

        Timber.d("Stats: Transport migrated - $peerId to $transport")
    }

    fun recordRouteDiscovery(destination: String, hops: Int, discoveryTime: Long) {
        val now = System.currentTimeMillis()
        routeDiscoveries[destination] = RouteDiscoveryRecord(
            destination = destination,
            hops = hops,
            discoveryTime = discoveryTime,
            timestamp = now
        )
        totalRouteDiscoveries++

        Timber.d("Stats: Route discovered - $destination ($hops hops, ${discoveryTime}ms)")
    }

    fun recordRouteFailure(destination: String) {
        val now = System.currentTimeMillis()
        val failures = routeFailures.getOrPut(destination) { mutableListOf() }
        failures.add(now)

        // Keep only last 10 failures per destination
        if (failures.size > 10) {
            failures.removeAt(0)
        }

        totalRouteFailures++
        routeDiscoveries.remove(destination)

        Timber.w("Stats: Route failed - $destination (Total failures: ${failures.size})")
    }

    fun recordRouteRepair(destination: String) {
        totalRouteRepairs++

        // Clear failure history on successful repair
        routeFailures[destination]?.clear()

        Timber.i("Stats: Route repaired - $destination (Total repairs: $totalRouteRepairs)")
    }

    // Get statistics for AI
    fun getPeerReliability(peerId: String): Float {
        val failures = connectionFailures[peerId]?.size ?: 0
        val connections = if (peerConnections.containsKey(peerId) || peerDisconnections.containsKey(peerId)) 1 else 0

        return if (connections + failures > 0) {
            connections.toFloat() / (connections + failures)
        } else {
            1.0f
        }
    }

    fun getRouteReliability(destination: String): Float {
        val failures = routeFailures[destination]?.size ?: 0
        val hasActiveRoute = routeDiscoveries.containsKey(destination)

        return if (failures == 0 && hasActiveRoute) {
            1.0f
        } else if (failures > 0) {
            1.0f / (1 + failures)
        } else {
            0.5f
        }
    }

    fun getStatisticsSummary(): Map<String, Any> {
        return mapOf(
            "uptime" to getUptime(),
            "messagesSent" to messagesSent,
            "messagesReceived" to messagesReceived,
            "bytesTransferred" to bytesTransferred,
            "averageLatency" to getAverageLatency(),
            "packetLossRate" to getPacketLossRate(),
            "activePeers" to peerConnections.size,
            "totalPeerConnections" to totalPeerConnections,
            "totalPeerDisconnections" to totalPeerDisconnections,
            "activeRoutes" to routeDiscoveries.size,
            "totalRouteDiscoveries" to totalRouteDiscoveries,
            "totalRouteFailures" to totalRouteFailures,
            "totalRouteRepairs" to totalRouteRepairs,
            "transportMigrations" to transportMigrations.size
        )
    }

    fun update(
        connectionStats: com.aethernet.network.connection.ConnectionManagerStatistics,
        routingStats: RoutingStatistics,
        transportStats: Map<com.aethernet.core.TransportType, com.aethernet.network.monitoring.TransportStatisticsSnapshot>
    ) {
        Timber.v("Updating network statistics")

        try {
            // Aggregate transport statistics
            transportStats.values.forEach { stat ->
                bytesTransferred += stat.bytesSent + stat.bytesReceived
                packetsSent += stat.connectionsEstablished
                packetsLost += stat.failures
            }

            // Track connection failures
            packetsLost += connectionStats.failedConnections

            Timber.v("Stats updated - Loss rate: ${getPacketLossRate()}%")

        } catch (e: Exception) {
            Timber.e(e, "Error updating statistics")
        }
    }

    private data class ConnectionFailureRecord(
        val timestamp: Long,
        val reason: String
    )

    private data class TransportMigrationRecord(
        val peerId: String,
        val transport: com.aethernet.core.TransportType,
        val timestamp: Long
    )

    private data class RouteDiscoveryRecord(
        val destination: String,
        val hops: Int,
        val discoveryTime: Long,
        val timestamp: Long
    )
}

/**
 * Network statistics
 */
data class NetworkStatistics(
    val nodeId: String,
    val uptime: Long,
    val state: OrchestratorNetworkState,
    val connectedPeers: Int,
    val totalPeersDiscovered: Int,
    val routingTableSize: Int,
    val messagesQueued: Int,
    val messagesSent: Long,
    val messagesReceived: Long,
    val bytesTransferred: Long,
    val averageLatency: Long,
    val packetLossRate: Float
)

/**
 * Network initialization exception
 */
class NetworkInitializationException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Health score for transport tracking (MOVED FROM HYBRID)
 */
data class HealthScore(
    val value: Float,
    val timestamp: Long,
    val health: com.aethernet.network.transport.TransportHealth
)

// Message timeout constant
// Message timeout constant
private const val MESSAGE_TIMEOUT = 30000L