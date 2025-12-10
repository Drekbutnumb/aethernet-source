package com.aethernet.network.connection

import android.content.Context
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.network.core.ConnectionHealth
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.core.TransportType
import com.aethernet.network.core.Transport
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.transport.TransportManager
import com.aethernet.policy.manager.PolicyManager
import com.aethernet.telemetry.TelemetryExtensions
import com.aethernet.peer.PeerRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random
import com.aethernet.network.connection.ConnectionPoolConfig
import com.aethernet.transport.congestion.DualWindowCongestionController
/**
 * ConnectionManager - Connection lifecycle management
 * Fully integrated with existing Transport, orchestrator, and policy systems
 */
@Singleton
class ConnectionManager @Inject constructor(
    private val context: Context,
    private val eventBus: NetworkEventBus,
    private val transportManager: TransportManager,
    private val policyManager: PolicyManager,
    private val nodeMapService: NodeMapService,
    private val telemetryExtensions: TelemetryExtensions,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val metricsEngine: ConnectionMetricsEngine,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val securityEnforcement: com.aethernet.security.SecurityEnforcement,
    private val peerRepository: PeerRepository,
    private val congestionController: DualWindowCongestionController,
    private val partitionDetector: com.aethernet.network.partition.PartitionDetector,
    private val partitionQueue: com.aethernet.network.partition.PartitionAwareQueue,
    private val friendDao: com.aethernet.data.db.dao.FriendDao,
    private val messageRouter: com.aethernet.network.routing.MessageRouter  // ⭐ ADD THIS

) {
    companion object {
        const val MAX_RETRY_ATTEMPTS = 5
        private const val INITIAL_BACKOFF_MS = 1000L
        private const val MAX_BACKOFF_MS = 32000L
        private const val JITTER_RANGE = 0.2
        private const val HEALTH_CHECK_INTERVAL = 30000L
        private const val CLEANUP_INTERVAL = 60000L
        private const val METRICS_INTERVAL = 10000L
    }

    private val activeConnections = ConcurrentHashMap<String, ManagedConnection>()
    private val pendingConnections = ConcurrentHashMap<String, PendingConnection>()
    private val retryState = ConcurrentHashMap<String, ConnectionRetryState>()

    // Track detailed statistics per peer
    private val detailedStats = ConcurrentHashMap<String, ConnectionStatistics>()

    private val _connectionStates = MutableStateFlow<Map<String, ConnectionState>>(emptyMap())
    val connectionStates: StateFlow<Map<String, ConnectionState>> = _connectionStates.asStateFlow()

    private val _events = MutableSharedFlow<ConnectionEvent>(
        replay = 10,
        extraBufferCapacity = 100,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<ConnectionEvent> = _events.asSharedFlow()

    private val connectionMetrics = ConnectionMetricsInternal()
    private val connectionQueue = Channel<ConnectionRequest>(Channel.UNLIMITED)
    private val healthCache = ConcurrentHashMap<String, ConnectionHealth>()

    private var config = ConnectionPoolConfig()

    @Volatile
    private var initialized = false

    @Volatile
    private var qosEnabled = true

    private val scope = CoroutineScope(
        Dispatchers.Default + SupervisorJob() + CoroutineName("ConnectionManager")
    )

    private var connectionProcessorJob: Job? = null
    private var healthMonitorJob: Job? = null
    private var cleanupJob: Job? = null
    private var metricsCollectorJob: Job? = null

    init {
        startBackgroundJobs()
    }

    private fun startBackgroundJobs() {
        connectionProcessorJob = scope.launch { processConnectionQueue() }
        healthMonitorJob = scope.launch { monitorConnectionHealth() }
        cleanupJob = scope.launch { performPeriodicCleanup() }
        metricsCollectorJob = scope.launch { collectMetrics() }
    }

    suspend fun initialize() {
        if (initialized) return
        Timber.i("Initializing ConnectionManager")
        initialized = true
        Timber.i("ConnectionManager initialized")
    }

    suspend fun connectToPeer(
        peerInfo: PeerInfo,
        requirements: ConnectionRequirements
    ): ConnectionLayerResult {
        val peerId = peerInfo.peerId

        // FRIEND GATING: Check if peer is blocked
        if (friendDao.isBlocked(peerId)) {
            Timber.w("BLOCKED CONNECTION: Peer $peerId is blocked")
            return ConnectionLayerResult.Failure("Peer is blocked")
        }

        // Check trust level
        if (peerInfo.trustLevel == TrustLevel.BLACKLISTED) {
            Timber.w("Blocked blacklisted peer: ${peerInfo.peerId}")
            return ConnectionLayerResult.Failure("Peer is blacklisted")
        }

        // Check mesh routing capability if required
        if (requirements.requireMeshRouting &&
            !peerInfo.capabilities.contains(PeerCapability.MESH_ROUTING)) {
            Timber.w("Peer ${peerInfo.peerId} lacks mesh routing capability")
            return ConnectionLayerResult.Failure("Missing required capability")
        }

        // Store peer info
        peerRepository.put(peerInfo)

        activeConnections[peerId]?.let { existing ->
            if (existing.isHealthy()) {
                Timber.d("Using existing connection to $peerId")
                return ConnectionLayerResult.Success(existing.connectionInfo)
            } else {
                disconnectFromPeer(peerId)
            }
        }

        val retry = retryState.computeIfAbsent(peerId) { ConnectionRetryState(peerId) }

        if (!retry.canRetry()) {
            Timber.w("Max retry attempts reached for $peerId")
            return ConnectionLayerResult.Failure("Max retry attempts reached", canRetry = false)
        }

        val transportType = selectBestTransportForRequirements(requirements)
            ?: return ConnectionLayerResult.Failure("No suitable transport available")

        val transport = getTransportInstance(transportType)
            ?: return ConnectionLayerResult.Failure("Transport not available")

        val backoffMs = calculateBackoff(retry.attempts)
        if (retry.attempts > 0) {
            Timber.d("Retrying connection to $peerId after ${backoffMs}ms (attempt ${retry.attempts + 1})")
            delay(backoffMs)
        }

        // Track connection attempt timing
        val connectStartTime = System.currentTimeMillis()

        try {
            val success = withTimeoutOrNull(config.connectionTimeout) {
                transport.connect(peerId, timeoutMs = config.connectionTimeout)
            } ?: false

            val connectionLatency = System.currentTimeMillis() - connectStartTime

            if (success) {
                // Track successful connection with real latency
                ai.updateNodePerformance(peerId, success = true, latency = connectionLatency, wasRetry = retry.attempts > 0)

                // Partition: Record node seen
                scope.launch { partitionDetector.recordNodeSeen(peerId) }

                val connectionInfo = ConnectionInfo(
                    peerId = peerId,
                    connectionId = generateConnectionId(),
                    transport = TransportInfo(
                        type = transportType,
                        address = peerId,
                        port = 0
                    ),
                    status = ConnectionLayerStatus.CONNECTED,
                    establishedAt = System.currentTimeMillis(),
                    lastActivity = System.currentTimeMillis()
                )

                val managedConnection = ManagedConnection(
                    peerId = peerId,
                    transportType = transportType,
                    connectionInfo = connectionInfo,
                    transport = transport,
                    createdAt = System.currentTimeMillis()
                )

                activeConnections[peerId] = managedConnection
                retryState.remove(peerId)
                connectionMetrics.incrementConnections()

                emitEvent(ConnectionEvent.Established(peerId))
                eventBus.emit(NetworkEvent.ConnectionEstablished(peerId, transportType))

                // Partition: Check for healing and flush queued messages
                scope.launch {
                    val queuedMessages = partitionQueue.flushForNode(peerId)
                    if (queuedMessages.isNotEmpty()) {
                        Timber.i("Partition healed for $peerId, flushing ${queuedMessages.size} queued messages")

                        // Route flushed messages through MessageRouter for full delivery pipeline
                        for (queued in queuedMessages) {
                            if (!queued.isExpired()) {
                                try {
                                    val routingPriority = when (queued.priority) {
                                        com.aethernet.core.MessagePriority.CRITICAL -> com.aethernet.network.routing.RoutingMessagePriority.CRITICAL
                                        com.aethernet.core.MessagePriority.HIGH -> com.aethernet.network.routing.RoutingMessagePriority.HIGH
                                        com.aethernet.core.MessagePriority.NORMAL -> com.aethernet.network.routing.RoutingMessagePriority.NORMAL
                                        com.aethernet.core.MessagePriority.LOW -> com.aethernet.network.routing.RoutingMessagePriority.LOW
                                        com.aethernet.core.MessagePriority.BULK -> com.aethernet.network.routing.RoutingMessagePriority.LOW  // ⭐ ADD THIS
                                    }

                                    messageRouter.sendMessage(
                                        destinationId = queued.message.recipientPeerId,
                                        payload = queued.message.content,
                                        encrypted = queued.message.encrypted,
                                        priority = routingPriority
                                    )
                                    Timber.d("Resent partition-queued message ${queued.message.id} to $peerId")

                                } catch (e: Exception) {
                                    Timber.e(e, "Failed to resend partition-queued message to $peerId")
                                }
                            } else {
                                Timber.w("Dropped expired partition-queued message ${queued.message.id}")
                            }
                        }

                        // Emit partition healed event
                        eventBus.emit(NetworkEvent.PeerConnected(peerId))
                    }
                }

                // Track detailed statistics with real latency
                detailedStats[peerId] = ConnectionStatistics(
                    peerId = peerId,
                    connectionDuration = 0L,
                    totalBytesReceived = 0L,
                    totalBytesSent = 0L,
                    totalMessagesReceived = 0L,
                    totalMessagesSent = 0L,
                    averageLatency = connectionLatency,
                    minLatency = connectionLatency,
                    maxLatency = connectionLatency,
                    averagePacketLoss = 0f,
                    connectionAttempts = retry.attempts + 1,
                    connectionFailures = 0,
                    disconnections = 0,
                    lastDisconnectReason = null
                )

                Timber.i("Connected to $peerId via $transportType in ${connectionLatency}ms")

                return ConnectionLayerResult.Success(connectionInfo)

            } else {
                // Track failed connection with measured attempt latency
                ai.updateNodePerformance(peerId, success = false, latency = connectionLatency, wasRetry = retry.attempts > 0)

                // Partition: Record node failure
                scope.launch { partitionDetector.recordNodeFailure(peerId) }

                retry.recordFailure()
                emitEvent(ConnectionEvent.Failed(peerId, "Connection attempt failed"))

                return ConnectionLayerResult.Failure(
                    "Connection failed",
                    canRetry = retry.canRetry()
                )
            }

        } catch (e: Exception) {
            Timber.e(e, "Error connecting to $peerId")

            // Partition: Record node failure on exception
            scope.launch { partitionDetector.recordNodeFailure(peerId) }

            retry.recordFailure()
            emitEvent(ConnectionEvent.Failed(peerId, e.message ?: "Unknown error"))

            return ConnectionLayerResult.Failure(
                e.message ?: "Connection error",
                canRetry = retry.canRetry()
            )
        }
    }

    // OLD API for compatibility - delegates to new PeerInfo version
    suspend fun connectToPeer(
        peerId: String,
        requirements: ConnectionRequirements
    ): ConnectionLayerResult {
        val peerInfo = peerRepository.get(peerId)
        return connectToPeer(peerInfo, requirements)
    }

    suspend fun connect(peerId: String, transportType: TransportType): Boolean {
        val requirements = ConnectionRequirements(preferredTransports = listOf(transportType))
        return when (connectToPeer(peerId, requirements)) {
            is ConnectionLayerResult.Success -> true
            else -> false
        }
    }

    suspend fun disconnectFromPeer(peerId: String) {
        activeConnections.remove(peerId)?.let { connection ->
            try {
                connection.transport.disconnect()
                connectionMetrics.decrementConnections()

                // Partition: Record node failure on disconnect
                partitionDetector.recordNodeFailure(peerId)

                emitEvent(ConnectionEvent.Closed(peerId))
                eventBus.emit(NetworkEvent.ConnectionLost(peerId))
                Timber.d("Disconnected from $peerId")
            } catch (e: Exception) {
                Timber.e(e, "Error disconnecting from $peerId")
            }
        }
    }
    fun getConnectionInfo(peerId: String): ConnectionInfo? {
        return activeConnections[peerId]?.connectionInfo
    }
    fun recordActivity(peerId: String) {
        val connection = activeConnections[peerId] ?: return
        activeConnections[peerId] = connection.copy(
            connectionInfo = connection.connectionInfo.copy(
                lastActivity = System.currentTimeMillis()
            )
        )
    }
    suspend fun optimize() {
        performHealthCheck()
        cleanup()
    }
    suspend fun migrateConnection(
        peerId: String,
        newTransportType: TransportType
    ): ConnectionLayerResult {

        val existing = activeConnections[peerId]
            ?: return ConnectionLayerResult.Failure("Connection not found")

        if (existing.transportType == newTransportType) {
            return ConnectionLayerResult.Success(existing.connectionInfo)
        }

        try {
            val newTransport = getTransportInstance(newTransportType)
                ?: return ConnectionLayerResult.Failure("New transport not available")

            val success = withTimeoutOrNull(config.connectionTimeout) {
                newTransport.connect(peerId, timeoutMs = config.connectionTimeout)
            } ?: false

            if (!success) {
                return ConnectionLayerResult.Failure("Failed to establish new connection")
            }

            existing.transport.disconnect()

            val newConnectionInfo = existing.connectionInfo.copy(
                transport = TransportInfo(type = newTransportType, address = peerId, port = 0),
                lastActivity = System.currentTimeMillis()
            )

            val newConnection = existing.copy(
                transportType = newTransportType,
                connectionInfo = newConnectionInfo,
                transport = newTransport
            )

            activeConnections[peerId] = newConnection

            emitEvent(ConnectionEvent.Migrated(peerId, existing.transportType, newTransportType))
            eventBus.emit(NetworkEvent.TransportSwitched(peerId, newTransportType, existing.transportType))

            Timber.i("Migrated connection for $peerId from ${existing.transportType} to $newTransportType")

            return ConnectionLayerResult.Success(newConnectionInfo)

        } catch (e: Exception) {
            Timber.e(e, "Failed to migrate connection for $peerId")
            return ConnectionLayerResult.Failure(e.message ?: "Migration failed")
        }
    }

    suspend fun sendData(peerId: String, data: ByteArray): Boolean {
        // FRIEND GATING: Block sending to blocked users
        if (friendDao.isBlocked(peerId)) {
            Timber.w("BLOCKED SEND: Cannot send data to blocked user $peerId")
            return false
        }

        val connection = activeConnections[peerId] ?: return false
        if (!connection.isHealthy()) return false

        return try {
            withContext(Dispatchers.IO) {
                connection.transport.send(data)
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to send data to $peerId")
            false
        }
    }
    suspend fun sendData(
        peerId: String,
        data: ByteArray,
        requirements: ConnectionRequirements
    ): Boolean {
        // FRIEND GATING: Block sending to blocked users
        if (friendDao.isBlocked(peerId)) {
            Timber.w("BLOCKED SEND: Cannot send data to blocked user $peerId")
            return false
        }

        val connection = activeConnections[peerId] ?: run {
            // If no connection, create one with requirements
            val result = connectToPeer(peerId, requirements)
            if (result !is ConnectionLayerResult.Success) return false
            activeConnections[peerId] ?: return false
        }

        if (!connection.isHealthy()) return false

        return try {
            withContext(Dispatchers.IO) {
                connection.transport.send(data)
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to send data to $peerId")
            false
        }
    }

    fun getActiveConnections(): List<ManagedConnection> {
        return activeConnections.values.filter { it.isHealthy() }
    }

    fun getConnection(peerId: String): ManagedConnection? = activeConnections[peerId]
    fun isConnected(peerId: String): Boolean = activeConnections[peerId]?.isHealthy() == true
    fun setQoSEnabled(enabled: Boolean) {
        qosEnabled = enabled
        Timber.d("QoS ${if (enabled) "enabled" else "disabled"}")
    }

    /**
     * Get all connected peer IDs
     */
    fun getConnectedPeers(): Set<String> {
        return activeConnections.filter { it.value.isHealthy() }.keys
    }

    /**
     * Get the transport type used for a specific peer connection
     */
    fun getTransportFor(peerId: String): TransportType? {
        return activeConnections[peerId]?.transportType
    }

    fun getStatistics(): ConnectionManagerStatistics {
        val active = activeConnections.values.count { it.isHealthy() }
        val idle = activeConnections.values.count { !it.isHealthy() }

        return ConnectionManagerStatistics(
            activeConnections = active,
            idleConnections = idle,
            totalConnections = activeConnections.size,
            failedConnections = retryState.values.sumOf { it.failures }
        )
    }

    fun shutdown() {
        scope.cancel()
        Timber.i("ConnectionManager shutdown")
    }

    private suspend fun processConnectionQueue() {
        for (request in connectionQueue) {
            try {
                val requirements = ConnectionRequirements(preferredTransports = listOf(request.transport))
                connectToPeer(request.peerId, requirements)
            } catch (e: Exception) {
                Timber.e(e, "Error processing connection request: ${request.peerId}")
            }
        }
    }

    private suspend fun monitorConnectionHealth() {
        while (scope.isActive) {
            try {
                performHealthCheck()
                delay(HEALTH_CHECK_INTERVAL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Error in health monitoring")
                delay(HEALTH_CHECK_INTERVAL)
            }
        }
    }
    /**
     * Ping a peer with timeout
     *
     * @param peerId The peer to ping
     * @param timeoutMs Maximum time to wait for response (default 5000ms)
     * @return Round-trip time in milliseconds, or -1 if failed/timeout
     */
    suspend fun ping(peerId: String, timeoutMs: Long = 5000L): Int {
        return withTimeoutOrNull(timeoutMs) {
            try {
                val connection = getConnection(peerId)
                    ?: return@withTimeoutOrNull -1

                if (!connection.isHealthy()) {
                    return@withTimeoutOrNull -1
                }

                // Check existing stats first (fast path)
                val stats = getConnectionStatistics(peerId)
                if (stats != null && stats.averageLatency
                    > 0) {
                    return@withTimeoutOrNull stats.averageLatency
                        .toInt()
                }

                // Fallback: measure send time
                val startTime = System.currentTimeMillis()
                val success = sendData(peerId, ByteArray(8) { 0xFF.toByte() })

                if (success) {
                    (System.currentTimeMillis() - startTime).toInt()
                } else {
                    -1
                }
            } catch (e: Exception) {
                Timber.e(e, "Ping failed")
                -1
            }
        } ?: -1 // Timeout
    }
    private suspend fun performPeriodicCleanup() {
        while (scope.isActive) {
            try {
                cleanup()
                delay(CLEANUP_INTERVAL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Error in cleanup")
                delay(CLEANUP_INTERVAL)
            }
        }
    }

    private suspend fun collectMetrics() {
        while (scope.isActive) {
            try {
                activeConnections.values.forEach { connection ->
                    // Get metrics from connectionInfo instead of health
                    metricsEngine.emitConnectionMetrics(
                        peerId = connection.peerId,
                        transport = connection.transportType.name,
                        state = connection.connectionInfo.status.name,
                        rttMs = connection.connectionInfo.latency,
                        throughputBps = connection.connectionInfo.bandwidth,
                        packetLoss = connection.connectionInfo.packetLoss,
                        errorCount = 0,
                        connectionAge = connection.getAge()
                    )
                }
                delay(METRICS_INTERVAL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Error collecting metrics")
                delay(METRICS_INTERVAL)
            }
        }
    }

    private suspend fun performHealthCheck() {
        val now = System.currentTimeMillis()

        activeConnections.values.forEach { connection ->
            val age = now - connection.connectionInfo.lastActivity

            if (age > 60000) {
                Timber.w("Connection to ${connection.peerId} is stale (${age}ms)")
                if (!refreshConnection(connection)) {
                    disconnectFromPeer(connection.peerId)
                }
            }
        }
    }

    private suspend fun cleanup() {
        val idleConnections = activeConnections.values.filter { connection ->
            val age = System.currentTimeMillis() - connection.connectionInfo.lastActivity
            age > config.idleTimeout
        }

        idleConnections.forEach { connection ->
            Timber.d("Closing idle connection: ${connection.peerId}")
            disconnectFromPeer(connection.peerId)
        }

        retryState.entries.removeIf { (_, state) ->
            System.currentTimeMillis() - state.lastAttempt > 600000
        }
    }

    private suspend fun refreshConnection(connection: ManagedConnection): Boolean {
        try {
            val keepalive = "KEEPALIVE".toByteArray()
            return withContext(Dispatchers.IO) {
                connection.transport.send(keepalive)
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to refresh connection: ${connection.peerId}")
            return false
        }
    }

    private fun selectBestTransportForRequirements(requirements: ConnectionRequirements): TransportType? {
        // Use preferred transports if specified
        val preferred = requirements.preferredTransports.firstOrNull()
        if (preferred != null) return preferred

        // Get available transports
        val available = listOf(
            TransportType.WIFI_DIRECT,
            TransportType.BLUETOOTH_LE,
            TransportType.BLUETOOTH_CLASSIC,
            TransportType.NEARBY_CONNECTIONS,
            TransportType.WIFI_AWARE
        )

        // Filter out severely congested transports for new connections
        val nonCongested = available.filterNot { transportType ->
            val level = congestionController.getCongestionLevel(transportType)
            level == DualWindowCongestionController.CongestionLevel.SEVERE
        }

        // Use AI to select best transport from non-congested options (fallback to all if all congested)
        val candidates = nonCongested.ifEmpty { available }
        return ai.predictBestTransport(candidates, isHighPriority = requirements.requireReliable)
    }

    private fun getTransportInstance(type: TransportType): Transport? {
        return try {
            when (type) {
                TransportType.WIFI_DIRECT -> transportManager.wifiDirectTransport as? Transport
                TransportType.BLUETOOTH_CLASSIC -> transportManager.bluetoothTransport as? Transport
                TransportType.BLUETOOTH_LE -> transportManager.bluetoothLeTransport as? Transport
                TransportType.NEARBY_CONNECTIONS -> transportManager.nearbyTransport as? Transport
                TransportType.WIFI_AWARE -> transportManager.wifiAwareTransport as? Transport
                else -> null
            }
        } catch (e: Exception) {
            Timber.e(e, "Error getting transport instance for $type")
            null
        }
    }

    private fun calculateBackoff(attempts: Int): Long {
        val exponential = INITIAL_BACKOFF_MS * (2.0.pow(attempts)).toLong()
        val capped = min(exponential, MAX_BACKOFF_MS)
        val jitter = capped * JITTER_RANGE * (Random.nextDouble() * 2 - 1)
        return (capped + jitter).toLong().coerceAtLeast(INITIAL_BACKOFF_MS)
    }

    private fun generateConnectionId(): String {
        return "conn_${System.currentTimeMillis()}_${Random.nextInt(10000)}"
    }

    private suspend fun emitEvent(event: ConnectionEvent) {
        _events.emit(event)
    }

    // ========== NEWLY ADDED METHODS FOR UNUSED TYPE INTEGRATION ==========

    /**
     * Get detailed statistics for a specific peer connection
     */
    fun getConnectionStatistics(peerId: String): ConnectionStatistics? {
        return detailedStats[peerId]
    }

    /**
     * Get system-wide connection metrics
     */
    fun getDetailedMetrics(): ConnectionMetrics {
        val allConnections = activeConnections.values
        val active = allConnections.filter { it.connectionInfo.isActive }
        val idle = allConnections.filter { !it.connectionInfo.isActive }

        return ConnectionMetrics(
            activeConnections = active.size,
            idleConnections = idle.size,
            pendingConnections = pendingConnections.size,
            failedConnections = detailedStats.values.sumOf { it.connectionFailures },
            totalConnectionTime = allConnections.sumOf { it.connectionInfo.age },
            averageConnectionLifetime = if (allConnections.isNotEmpty()) {
                allConnections.sumOf { it.connectionInfo.age } / allConnections.size
            } else 0L,
            connectionSuccessRate = calculateSuccessRate(),
            averageLatency = allConnections.mapNotNull { it.connectionInfo.latency }
                .takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L,
            averageBandwidth = allConnections.mapNotNull { it.connectionInfo.bandwidth }
                .takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L,
            totalBytesTransferred = allConnections.sumOf { it.connectionInfo.bytesTransferred },
            errorRate = calculateErrorRate()
        )
    }

    /**
     * Select connection based on advanced criteria
     */
    fun selectConnectionAdvanced(
        peerId: String,
        criteria: ConnectionSelectionCriteria
    ): ConnectionInfo? {
        val connection = activeConnections[peerId] ?: return null
        val info = connection.connectionInfo

        // Check if connection meets criteria
        val meetsRequirements = info.quality >= criteria.minQuality &&
                (!criteria.requireEncryption || info.isEncrypted) &&
                (!criteria.preferReliability || info.isReliable) &&
                (criteria.preferredQualities.isEmpty() || info.quality in criteria.preferredQualities)

        return if (meetsRequirements) info else null
    }

    private fun calculateSuccessRate(): Float {
        val total = detailedStats.values.sumOf { it.connectionAttempts }
        if (total == 0) return 0f
        val failed = detailedStats.values.sumOf { it.connectionFailures }
        return ((total - failed).toFloat() / total)
    }

    private fun calculateErrorRate(): Float {
        // Simple error rate based on failed connections
        return 1f - calculateSuccessRate()
    }
}

data class ManagedConnection(
    val peerId: String,
    val transportType: TransportType,
    val connectionInfo: ConnectionInfo,
    val transport: Transport,
    val createdAt: Long,
    @Volatile var lastHealthCheck: Long = System.currentTimeMillis()
) {
    fun isHealthy(): Boolean {
        val age = System.currentTimeMillis() - connectionInfo.lastActivity
        return age < 60000 && connectionInfo.status == ConnectionLayerStatus.CONNECTED && transport.isConnected()
    }

    fun getAge(): Long = System.currentTimeMillis() - createdAt
}

data class ConnectionRetryState(
    val peerId: String,
    var attempts: Int = 0,
    var failures: Int = 0,
    var lastAttempt: Long = 0
) {
    fun canRetry(): Boolean = attempts < ConnectionManager.MAX_RETRY_ATTEMPTS
    fun recordFailure() {
        attempts++
        failures++
        lastAttempt = System.currentTimeMillis()
    }
}

data class PendingConnection(
    val peerId: String,
    val transport: TransportType,
    val priority: Int,
    val startTime: Long
)

data class ConnectionRequest(
    val peerId: String,
    val transport: TransportType,
    val priority: Int = 0
)

data class ConnectionMetricsInternal(
    private val connections: java.util.concurrent.atomic.AtomicInteger = java.util.concurrent.atomic.AtomicInteger(0),
    private val totalConnections: java.util.concurrent.atomic.AtomicLong = java.util.concurrent.atomic.AtomicLong(0)
) {
    fun incrementConnections() {
        connections.incrementAndGet()
        totalConnections.incrementAndGet()
    }
    fun decrementConnections() {
        connections.decrementAndGet()
    }
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    MIGRATING,
    FAILED
}

sealed class ConnectionEvent {
    data class Established(val peerId: String) : ConnectionEvent()
    data class Closed(val peerId: String) : ConnectionEvent()
    data class Failed(val peerId: String, val reason: String) : ConnectionEvent()
    data class Migrated(val peerId: String, val oldTransport: TransportType, val newTransport: TransportType) : ConnectionEvent()
}

data class ConnectionManagerStatistics(
    val activeConnections: Int,
    val idleConnections: Int,
    val totalConnections: Int,
    val failedConnections: Int
)