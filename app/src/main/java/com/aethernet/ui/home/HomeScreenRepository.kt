package com.aethernet.ui.home

import android.content.Context
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.combat.CombatMode
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.NodeIdentityManager
import com.aethernet.data.entities.FriendEntity
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.friends.service.FriendsService
import com.aethernet.core.TransportType
import com.aethernet.network.nodemap.NetworkNode
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.NetworkOrchestrator
import com.aethernet.network.orchestrator.OrchestratorNetworkState
import com.aethernet.network.partition.PartitionDetector
import com.aethernet.network.partition.PartitionStats
import com.aethernet.network.routing.StoreAndForwardManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.network.security.SessionInfo
import com.aethernet.network.transport.TransportManager
import com.aethernet.power.EnergyStateProvider
import com.aethernet.telemetry.TelemetryAggregator
import com.aethernet.telemetry.TelemetrySummary
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * HOME SCREEN REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Bridge layer between backend services and HomeScreen UI.
 * Aggregates multiple data sources into clean, UI-ready flows.
 * 
 * Data Sources:
 * - NodeMapService: Real node topology and connections
 * - TelemetryAggregator: Real metrics (latency, throughput, etc.)
 * - NetworkOrchestrator: Network state (running, stopped, etc.)
 * - NetworkEventBus: Live events for activity feed
 * - PartitionDetector: Mesh partition warnings
 * - StoreAndForwardManager: Queued message count
 * - EnergyStateProvider: Battery and power consumption
 * - SecureChannel: Encryption status per connection
 * - FriendsService: Friend vs stranger filtering
 * - AdaptiveIntelligenceEngine: AI-scored node reliability
 * - CombatModeManager: Combat mode state
 * - TransportManager: Available transports
 */
@Singleton
class HomeScreenRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val nodeMapService: NodeMapService,
    private val telemetryAggregator: TelemetryAggregator,
    private val networkOrchestrator: NetworkOrchestrator,
    private val networkEventBus: NetworkEventBus,
    private val partitionDetector: PartitionDetector,
    private val storeAndForwardManager: StoreAndForwardManager,
    private val energyStateProvider: EnergyStateProvider,
    private val secureChannel: SecureChannel,
    private val friendsService: FriendsService,
    private val aiEngine: AdaptiveIntelligenceEngine,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val transportManager: TransportManager,
    private val nodeIdentityManager: NodeIdentityManager
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    // ═══════════════════════════════════════════════════════════════════════════
    // COMBINED DASHBOARD STATE
    // ═══════════════════════════════════════════════════════════════════════════
    
    private val _dashboardState = MutableStateFlow(DashboardState())
    val dashboardState: StateFlow<DashboardState> = _dashboardState.asStateFlow()
    
    // Live events for activity feed (last 20 events)
    private val _recentEvents = MutableStateFlow<List<NetworkActivityEvent>>(emptyList())
    val recentEvents: StateFlow<List<NetworkActivityEvent>> = _recentEvents.asStateFlow()
    
    // Friend filter toggle
    private val _showFriendsOnly = MutableStateFlow(false)
    val showFriendsOnly: StateFlow<Boolean> = _showFriendsOnly.asStateFlow()
    
    // Friends cache for filtering
    private val friendsCache = MutableStateFlow<Set<String>>(emptySet())
    
    init {
        startDataCollection()
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // DATA COLLECTION - Combines all backend flows
    // ═══════════════════════════════════════════════════════════════════════════
    
    private fun startDataCollection() {
        // Collect network state
        scope.launch {
            networkOrchestrator.state.collect { state ->
                updateDashboardState { it.copy(networkState = mapNetworkState(state)) }
            }
        }
        
        // Collect topology (nodes)
        scope.launch {
            nodeMapService.topology.collect { topology ->
                val enrichedNodes = enrichNodesWithMetadata(topology.nodes)
                updateDashboardState { current ->
                    current.copy(
                        allNodes = enrichedNodes,
                        humanNodes = filterNodes(enrichedNodes, isHuman = true),
                        deviceNodes = filterNodes(enrichedNodes, isHuman = false),
                        totalNodeCount = enrichedNodes.size,
                        activeNodeCount = enrichedNodes.count { it.isOnline }
                    )
                }
            }
        }
        
        // Collect telemetry metrics
        scope.launch {
            telemetryAggregator.summary.collect { summary ->
                updateDashboardState { it.copy(metrics = mapTelemetryToMetrics(summary)) }
            }
        }
        
        // Collect combat mode state
        scope.launch {
            combatModeManager.combatMode.collect { mode ->
                updateDashboardState { it.copy(
                    isCombatMode = mode != CombatMode.NORMAL,
                    combatMode = mode
                )}
            }
        }
        
        // Collect available transports
        scope.launch {
            transportManager.availableTransports.collect { transports ->
                updateDashboardState { it.copy(activeTransports = transports) }
            }
        }
        
        // Collect network events for activity feed
        scope.launch {
            networkEventBus.events.collect { event ->
                addActivityEvent(mapNetworkEvent(event))
            }
        }
        
        // Collect friends list for filtering
        scope.launch {
            friendsService.getAcceptedFriends().collect { friends ->
                friendsCache.value = friends.map { it.oduserId }.toSet()
            }
        }
        
        // Periodic updates for non-flow data
        scope.launch {
            while (true) {
                updatePeriodicData()
                kotlinx.coroutines.delay(5000) // Update every 5 seconds
            }
        }
    }
    
    /**
     * Update data that doesn't have flows (partition, queue, energy, encryption)
     */
    private fun updatePeriodicData() {
        try {
            // Partition stats
            val partitionStats = partitionDetector.getStats()
            
            // Store-forward queue
            val queueStats = storeAndForwardManager.getStats()
            val queuedMessages = (queueStats["totalBufferedMessages"] as? Int) ?: 0
            
            // Energy state
            val energyState = energyStateProvider.getCurrentEnergyState()
            
            // Encryption sessions
            val secureSessions = secureChannel.getActiveSessions()
            val allNodesEncrypted = checkAllNodesEncrypted(secureSessions)
            
            updateDashboardState { current ->
                current.copy(
                    partitionWarning = partitionStats.totalPartitions > 1,
                    partitionStats = partitionStats,
                    queuedMessageCount = queuedMessages,
                    batteryLevel = (energyState.batteryLevel * 100).toInt(),
                    isCharging = energyState.isCharging,
                    deviceTemperature = energyState.deviceTemperatureC,
                    isPowerSaveMode = energyState.isPowerSaving,
                    allConnectionsEncrypted = allNodesEncrypted,
                    encryptedSessionCount = secureSessions.size
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "Error updating periodic data")
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // NODE ENRICHMENT - Add AI scores, friend status, encryption
    // ═══════════════════════════════════════════════════════════════════════════
    
    private suspend fun enrichNodesWithMetadata(nodes: List<NetworkNode>): List<EnrichedNode> {
        val friends = friendsCache.value
        val secureSessions = secureChannel.getActiveSessions()
        val secureNodeIds = secureSessions.map { it.peerId }.toSet()
        
        return nodes.map { node ->
            val isFriend = friends.contains(node.nodeId)
            val aiScore = aiEngine.scoreNode(node.nodeId)
            val isEncrypted = secureNodeIds.contains(node.nodeId)
            val linkReliability = aiEngine.getLinkReliability(node.nodeId)
            
            EnrichedNode(
                id = node.nodeId,
                deviceId = node.deviceId,
                name = getNodeDisplayName(node, isFriend),
                isHuman = determineIfHuman(node),
                nodeType = determineNodeType(node),
                isOnline = isNodeOnline(node),
                status = mapNodeStatus(node),
                signalStrength = calculateSignalStrength(node),
                lastSeen = node.lastSeen,
                distance = calculateDistance(node),
                batteryLevel = getBatteryLevel(node.nodeId),
                isFriend = isFriend,
                isEncrypted = isEncrypted,
                aiReliabilityScore = aiScore,
                linkReliability = linkReliability,
                transports = node.transports,
                latitude = node.location?.latitude,
                longitude = node.location?.longitude
            )
        }
    }
    
    private fun filterNodes(nodes: List<EnrichedNode>, isHuman: Boolean): List<EnrichedNode> {
        val filtered = nodes.filter { it.isHuman == isHuman }
        return if (_showFriendsOnly.value) {
            filtered.filter { it.isFriend }
        } else {
            filtered
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // HELPER METHODS
    // ═══════════════════════════════════════════════════════════════════════════
    
    private fun mapNetworkState(state: OrchestratorNetworkState): NetworkStatus {
        return when (state) {
            OrchestratorNetworkState.UNINITIALIZED -> NetworkStatus.OFFLINE
            OrchestratorNetworkState.INITIALIZING -> NetworkStatus.CONNECTING
            OrchestratorNetworkState.READY -> NetworkStatus.READY
            OrchestratorNetworkState.STARTING -> NetworkStatus.CONNECTING
            OrchestratorNetworkState.RUNNING -> NetworkStatus.ACTIVE
            OrchestratorNetworkState.STOPPING -> NetworkStatus.CONNECTING
            OrchestratorNetworkState.STOPPED -> NetworkStatus.OFFLINE
            OrchestratorNetworkState.ERROR -> NetworkStatus.ERROR
            OrchestratorNetworkState.SHUTDOWN -> NetworkStatus.OFFLINE
        }
    }
    
    private fun mapTelemetryToMetrics(summary: TelemetrySummary): RealTimeMetrics {
        return RealTimeMetrics(
            latencyMs = summary.averageLatencyMs.toInt(),
            throughputKbps = summary.averageThroughputKbps.toFloat(),
            messagingSuccessRate = summary.messagingSuccessRate.toFloat(),
            transferSuccessRate = summary.transferSuccessRate.toFloat(),
            messagesSent = summary.messagesSent,
            messagesFailed = summary.messagesFailed,
            packetLossRate = 1f - summary.messagingSuccessRate.toFloat()
        )
    }
    
    private fun mapNetworkEvent(event: NetworkEvent): NetworkActivityEvent? {
        val timestamp = event.timestamp
        return when (event) {
            is NetworkEvent.PeerDiscovered -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.JOIN,
                message = "Peer discovered: ${event.peer.id}",
                severity = ActivitySeverity.INFO
            )
            is NetworkEvent.PeerLost -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.DISCONNECT,
                message = "Peer disconnected: ${event.peerId}",
                severity = ActivitySeverity.WARNING
            )
            is NetworkEvent.ConnectionEstablished -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.JOIN,
                message = "Connected to ${event.peerId} via ${event.transport.name}",
                severity = ActivitySeverity.INFO
            )
            is NetworkEvent.ConnectionLost -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.DISCONNECT,
                message = "Lost connection to ${event.peerId}",
                severity = ActivitySeverity.WARNING
            )
            is NetworkEvent.SecurityAlert -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.ALERT,
                message = "Security: ${event.details}",
                severity = ActivitySeverity.CRITICAL
            )
            is NetworkEvent.NetworkStarted -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.SYSTEM,
                message = "Mesh network activated",
                severity = ActivitySeverity.INFO
            )
            is NetworkEvent.NetworkStopped -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.SYSTEM,
                message = "Mesh network deactivated",
                severity = ActivitySeverity.INFO
            )
            is NetworkEvent.TransportAvailable -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.SYSTEM,
                message = "${event.transport.name} transport available",
                severity = ActivitySeverity.INFO
            )
            is NetworkEvent.TransportUnavailable -> NetworkActivityEvent(
                timestamp = timestamp,
                type = ActivityType.ALERT,
                message = "${event.transport.name} transport unavailable",
                severity = ActivitySeverity.WARNING
            )
            else -> null // Ignore other events
        }
    }
    
    private fun addActivityEvent(event: NetworkActivityEvent?) {
        event?.let {
            _recentEvents.update { current ->
                (listOf(it) + current).take(20) // Keep last 20
            }
        }
    }
    
    private fun checkAllNodesEncrypted(sessions: List<SessionInfo>): Boolean {
        val connectedNodes = _dashboardState.value.allNodes.filter { it.isOnline }
        if (connectedNodes.isEmpty()) return true
        val secureIds = sessions.map { it.peerId }.toSet()
        return connectedNodes.all { secureIds.contains(it.id) }
    }
    
    private fun getNodeDisplayName(node: NetworkNode, isFriend: Boolean): String {
        // Try to get friend display name if available
        return if (isFriend) {
            // Would need to look up friend entity for display name
            node.deviceId.take(8) + "..."
        } else {
            "Node-${node.nodeId.take(6)}"
        }
    }
    
    private fun determineIfHuman(node: NetworkNode): Boolean {
        // Heuristic: nodes with certain transports are likely human devices
        return node.transports.any { 
            it == TransportType.BLUETOOTH_LE || 
            it == TransportType.WIFI_DIRECT 
        }
    }
    
    private fun determineNodeType(node: NetworkNode): NodeType {
        return when {
            node.transports.contains(TransportType.WIFI_DIRECT) && 
            node.transports.size > 2 -> NodeType.GATEWAY
            node.transports.size > 1 -> NodeType.RELAY
            else -> NodeType.DEVICE
        }
    }
    
    private fun isNodeOnline(node: NetworkNode): Boolean {
        val staleThreshold = 60_000L // 1 minute
        return (System.currentTimeMillis() - node.lastSeen) < staleThreshold
    }
    
    private fun mapNodeStatus(node: NetworkNode): NodeStatus {
        val timeSinceLastSeen = System.currentTimeMillis() - node.lastSeen
        return when {
            timeSinceLastSeen < 30_000 -> NodeStatus.ONLINE
            timeSinceLastSeen < 120_000 -> NodeStatus.IDLE
            timeSinceLastSeen < 300_000 -> NodeStatus.CRITICAL
            else -> NodeStatus.OFFLINE
        }
    }
    
    private fun calculateSignalStrength(node: NetworkNode): Float {
        // Would need actual RSSI from transport layer
        // For now, estimate based on last seen time
        val timeSinceLastSeen = System.currentTimeMillis() - node.lastSeen
        return when {
            timeSinceLastSeen < 10_000 -> 0.95f
            timeSinceLastSeen < 30_000 -> 0.75f
            timeSinceLastSeen < 60_000 -> 0.50f
            else -> 0.25f
        }
    }
    
    private fun calculateDistance(node: NetworkNode): Float? {
        // Would need location services to calculate real distance
        return null
    }
    
    private fun getBatteryLevel(nodeId: String): Int? {
        // Would need to query node profile for battery
        return null
    }
    
    private inline fun updateDashboardState(update: (DashboardState) -> DashboardState) {
        _dashboardState.update(update)
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // PUBLIC ACTIONS
    // ═══════════════════════════════════════════════════════════════════════════
    
    fun toggleFriendsFilter() {
        _showFriendsOnly.update { !it }
        // Re-filter nodes
        val current = _dashboardState.value
        updateDashboardState { it.copy(
            humanNodes = filterNodes(current.allNodes, isHuman = true),
            deviceNodes = filterNodes(current.allNodes, isHuman = false)
        )}
    }

    fun getLocalNodeId(): String = nodeIdentityManager.localNodeId

    fun getAiScoreForNode(nodeId: String): Double = aiEngine.scoreNode(nodeId)
    
    fun getLinkReliability(nodeId: String): Double = aiEngine.getLinkReliability(nodeId)
    
    suspend fun isNodeFriend(nodeId: String): Boolean = friendsService.isFriend(nodeId)
    
    fun getDevicePerformanceTier(): DeviceCapabilitiesManager.PerformanceTier {
        return DeviceCapabilitiesManager.getCurrentProfile(context).tier
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DATA CLASSES
// ═══════════════════════════════════════════════════════════════════════════════

data class DashboardState(
    // Network status
    val networkState: NetworkStatus = NetworkStatus.OFFLINE,
    val isCombatMode: Boolean = false,
    val combatMode: CombatMode = CombatMode.NORMAL,
    
    // Nodes
    val allNodes: List<EnrichedNode> = emptyList(),
    val humanNodes: List<EnrichedNode> = emptyList(),
    val deviceNodes: List<EnrichedNode> = emptyList(),
    val totalNodeCount: Int = 0,
    val activeNodeCount: Int = 0,
    
    // Metrics
    val metrics: RealTimeMetrics = RealTimeMetrics(),
    
    // Transports
    val activeTransports: Set<TransportType> = emptySet(),
    
    // Partition warning
    val partitionWarning: Boolean = false,
    val partitionStats: PartitionStats? = null,
    
    // Store-forward queue
    val queuedMessageCount: Int = 0,
    
    // Energy/Battery
    val batteryLevel: Int = 100,
    val isCharging: Boolean = false,
    val deviceTemperature: Float = 25f,
    val isPowerSaveMode: Boolean = false,
    
    // Encryption
    val allConnectionsEncrypted: Boolean = true,
    val encryptedSessionCount: Int = 0,
    
    // Timestamps
    val lastUpdate: Long = System.currentTimeMillis()
)

data class EnrichedNode(
    val id: String,
    val deviceId: String,
    val name: String,
    val isHuman: Boolean,
    val nodeType: NodeType,
    val isOnline: Boolean,
    val status: NodeStatus,
    val signalStrength: Float,
    val lastSeen: Long,
    val distance: Float?,
    val batteryLevel: Int?,
    val isFriend: Boolean,
    val isEncrypted: Boolean,
    val aiReliabilityScore: Double,
    val linkReliability: Double,
    val transports: List<TransportType>,
    val latitude: Double?,
    val longitude: Double?
)

data class RealTimeMetrics(
    val latencyMs: Int = 0,
    val throughputKbps: Float = 0f,
    val messagingSuccessRate: Float = 1f,
    val transferSuccessRate: Float = 1f,
    val messagesSent: Long = 0,
    val messagesFailed: Long = 0,
    val packetLossRate: Float = 0f
)

data class NetworkActivityEvent(
    val timestamp: Long,
    val type: ActivityType,
    val message: String,
    val severity: ActivitySeverity
)

enum class NetworkStatus {
    OFFLINE, CONNECTING, READY, ACTIVE, ERROR
}

enum class NodeType {
    HUMAN, DEVICE, RELAY, GATEWAY
}

enum class NodeStatus {
    ONLINE, IDLE, CRITICAL, OFFLINE
}




