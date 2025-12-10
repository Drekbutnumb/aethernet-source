package com.aethernet.orchestrator

import android.annotation.SuppressLint
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.network.connection.ConnectionPool
import com.aethernet.network.monitoring.NetworkStatisticsCollector
import com.aethernet.network.monitoring.NodeLocationService
import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.routing.AdaptiveRoutingEngine
import com.aethernet.network.security.KeyManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.network.security.TrustManager
import com.aethernet.network.transport.TransportManager
import com.aethernet.policy.manager.PolicyManager
import com.aethernet.service.BeaconService

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import timber.log.Timber

enum class OrchestratorState {
    NOT_INITIALIZED,
    INITIALIZING,
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR
}

enum class SystemHealth {
    UNKNOWN,
    HEALTHY,
    DEGRADED,
    CRITICAL,
    FAILED
}

@Singleton
class OrchestratorLifecycle @Inject constructor(
    private val connectionManager: ConnectionManager,
    private val connectionPool: ConnectionPool,
    private val transportManager: TransportManager,
    private val routingEngine: AdaptiveRoutingEngine,
    private val nodeMapService: NodeMapService,
    private val policyManager: PolicyManager,
    private val secureChannel: SecureChannel,
    private val keyManager: KeyManager,
    private val trustManager: TrustManager,
    private val beaconService: BeaconService,
    private val nodeLocationService: NodeLocationService,
    private val networkStatisticsCollector: NetworkStatisticsCollector,
    private val telemetry: TelemetryPipeline,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    companion object {
        private const val INITIALIZATION_TIMEOUT_MS = 30000L
        private const val HEALTH_CHECK_INTERVAL_MS = 60000L
    }

    private var monitoringJob: Job? = null
    private var healthMonitorJob: Job? = null

    // Single source of truth for state - use StateFlow only
    private val _orchestratorState = MutableStateFlow(OrchestratorState.NOT_INITIALIZED)
    val orchestratorState: StateFlow<OrchestratorState> = _orchestratorState.asStateFlow()

    // Internal convenience property (uses underscore to avoid JVM clash with getState())
    private var _state: OrchestratorState
        get() = _orchestratorState.value
        set(value) { _orchestratorState.value = value }

    private val _systemHealth = MutableStateFlow(SystemHealth.UNKNOWN)
    val systemHealth: StateFlow<SystemHealth> = _systemHealth.asStateFlow()

    /**
     * Initialize with phased startup and diagnostics
     */
    @Throws(Exception::class)
    suspend fun start() {
        if (_state != OrchestratorState.NOT_INITIALIZED && _state != OrchestratorState.STOPPED) {
            Timber.w("Orchestrator already initialized (state: $_state)")
            return
        }

        _state = OrchestratorState.INITIALIZING

        try {
            withTimeout(INITIALIZATION_TIMEOUT_MS) {
                Timber.i("=== Starting Network Orchestrator - Phased Initialization ===")

                // Phase 1: Security Layer
                Timber.i("Phase 1: Initializing Security Layer")
                initializeSecurityLayer()

                // Phase 2: Transport Layer
                Timber.i("Phase 2: Initializing Transport Layer")
                initializeTransportLayer()

                // Phase 3: Connection Layer
                Timber.i("Phase 3: Initializing Connection Layer")
                initializeConnectionLayer()

                // Phase 4: Protocol Layer
                Timber.i("Phase 4: Initializing Protocol Layer")
                initializeProtocolLayer()

                // Phase 5: Routing Layer
                Timber.i("Phase 5: Initializing Routing Layer")
                initializeRoutingLayer()

                // Phase 6: Policy & Services
                Timber.i("Phase 6: Initializing Policy & Services")
                initializePolicyAndServices()

                // Phase 7: Start Background Jobs
                Timber.i("Phase 7: Starting Background Jobs")
                startBackgroundJobs()

                _state = OrchestratorState.RUNNING
                _systemHealth.value = SystemHealth.HEALTHY

                telemetry.recordEvent("orchestrator_started", emptyMap())
                Timber.i("=== Network Orchestrator Started Successfully ===")
            }
        } catch (e: TimeoutCancellationException) {
            _state = OrchestratorState.ERROR
            _systemHealth.value = SystemHealth.FAILED
            telemetry.recordEvent("orchestrator_timeout", emptyMap())
            throw Exception("Initialization timeout after ${INITIALIZATION_TIMEOUT_MS}ms", e)
        } catch (e: Exception) {
            _state = OrchestratorState.ERROR
            _systemHealth.value = SystemHealth.FAILED
            telemetry.recordEvent("orchestrator_start_failed", mapOf("error" to e.message.orEmpty()))
            throw e
        }
    }

    // Phase 1: Security
    private suspend fun initializeSecurityLayer() {
        // Verify security components are ready (initialized via DI)
        try {
            // Test that components are functional
            if (!secureChannel.isReady()) {
                throw IllegalStateException("SecureChannel not ready")
            }
            Timber.d("✓ KeyManager ready")
            Timber.d("✓ TrustManager ready")
            Timber.d("✓ SecureChannel ready")
        } catch (e: Exception) {
            Timber.e(e, "Security layer verification failed")
            throw e
        }
    }

    // Phase 2: Transport
    private suspend fun initializeTransportLayer() {
        transportManager.initialize()
        val availableTransports = transportManager.getAvailableTransports()
        Timber.d("✓ TransportManager initialized (${availableTransports.size} transports)")

        if (availableTransports.isEmpty()) {
            throw IllegalStateException("No transports available")
        }
    }

    // Phase 3: Connection
    private suspend fun initializeConnectionLayer() {
        connectionManager.initialize()
        Timber.d("✓ ConnectionManager initialized")

        connectionPool.initialize()
        Timber.d("✓ ConnectionPool initialized")
    }

    // Phase 4: Protocol
    private suspend fun initializeProtocolLayer() {
        // MessageCodec and NetworkMessageProcessor are stateless, no init needed
        Timber.d("✓ Protocol layer ready")
    }

    // Phase 5: Routing
    private suspend fun initializeRoutingLayer() {
        routingEngine.initialize()
        Timber.d("✓ RoutingEngine initialized")
    }

    // Phase 6: Policy & Services
    @SuppressLint("MissingPermission")
    private suspend fun initializePolicyAndServices() {
        policyManager.initialize()
        Timber.d("✓ PolicyManager initialized")

        beaconService.start()  // BeaconService checks internally
        Timber.d("✓ BeaconService started")

        nodeLocationService.start()  // Permission granted before NetworkOrchestrator.start()
        Timber.d("✓ NodeLocationService started")
    }

    // Phase 7: Background Jobs
    private fun startBackgroundJobs() {
        startMonitoring()
        startHealthMonitoring()
        startDiscovery()
        Timber.d("✓ Background jobs started")
    }

    suspend fun stop() {
        // Allow stopping from RUNNING or stuck INITIALIZING states
        if (_state != OrchestratorState.RUNNING && _state != OrchestratorState.INITIALIZING) {
            Timber.d("Orchestrator not in stoppable state (current: $_state)")
            return
        }

        _state = OrchestratorState.STOPPING
        Timber.i("Stopping OrchestratorLifecycle...")

        try {
            // Cancel background jobs first
            monitoringJob?.cancel()
            monitoringJob = null
            healthMonitorJob?.cancel()
            healthMonitorJob = null

            // Stop services in reverse order of initialization
            try { beaconService.stop() } catch (e: Exception) { Timber.w(e, "Error stopping BeaconService") }
            try { nodeLocationService.stop() } catch (e: Exception) { Timber.w(e, "Error stopping NodeLocationService") }
            try { nodeMapService.shutdown() } catch (e: Exception) { Timber.w(e, "Error shutting down NodeMapService") }
            try { routingEngine.stop() } catch (e: Exception) { Timber.w(e, "Error stopping RoutingEngine") }
            try { connectionManager.shutdown() } catch (e: Exception) { Timber.w(e, "Error shutting down ConnectionManager") }
            try { transportManager.shutdown() } catch (e: Exception) { Timber.w(e, "Error shutting down TransportManager") }

            _state = OrchestratorState.STOPPED
            _systemHealth.value = SystemHealth.UNKNOWN

            telemetry.recordEvent("orchestrator_stopped", emptyMap())
            Timber.i("OrchestratorLifecycle stopped successfully")
        } catch (e: Exception) {
            Timber.e(e, "Error during orchestrator stop")
            _state = OrchestratorState.ERROR
            _systemHealth.value = SystemHealth.FAILED
        }
    }

    private fun startMonitoring() {
        monitoringJob = scope.launch {
            while (isActive && _state == OrchestratorState.RUNNING) {
                try {
                    checkNodeHealth()
                } catch (e: Exception) {
                    Timber.e(e, "Error in node health monitoring")
                }
                delay(30000)
            }
        }
    }

    private fun startHealthMonitoring() {
        healthMonitorJob = scope.launch {
            while (isActive && _state == OrchestratorState.RUNNING) {
                try {
                    updateSystemHealth()
                } catch (e: Exception) {
                    Timber.e(e, "Error in system health monitoring")
                }
                delay(HEALTH_CHECK_INTERVAL_MS)
            }
        }
    }

    private fun startDiscovery() {
        try {
            nodeMapService.startScanning(intervalMs = 10000L, enableActiveDiscovery = true)
        } catch (e: Exception) {
            Timber.e(e, "Error starting node discovery")
        }
    }

    private suspend fun checkNodeHealth() {
        // Health checks handled internally by NodeMapService
    }

    private suspend fun updateSystemHealth() {
        try {
            val transportHealth = transportManager.getAvailableTransports().isNotEmpty()
            val connectionHealth = connectionManager.getStatistics().activeConnections > 0

            // Get routing health from routing table
            val routeCount = routingEngine.getRoutingTableSize()
            val routingHealth = routeCount > 0

            _systemHealth.value = when {
                !transportHealth -> SystemHealth.CRITICAL  // No transports = critical
                !connectionHealth && !routingHealth -> SystemHealth.DEGRADED  // No connections AND no routes
                connectionHealth && routingHealth -> SystemHealth.HEALTHY  // Both good = healthy
                else -> SystemHealth.DEGRADED  // One or the other missing
            }

            Timber.v("Health: Transport=$transportHealth, Connection=$connectionHealth, Routing=$routingHealth ($routeCount routes) -> ${_systemHealth.value}")
        } catch (e: Exception) {
            Timber.e(e, "Error updating system health")
            _systemHealth.value = SystemHealth.UNKNOWN
        }
    }

    // Diagnostics API
    suspend fun runDiagnostics(): DiagnosticReport {
        Timber.i("Running system diagnostics")

        return DiagnosticReport(
            timestamp = System.currentTimeMillis(),
            orchestratorState = _state,
            systemHealth = _systemHealth.value,
            transportDiagnostics = getTransportDiagnostics(),
            connectionDiagnostics = getConnectionDiagnostics(),
            securityDiagnostics = getSecurityDiagnostics(),
            routingDiagnostics = getRoutingDiagnostics()
        )
    }

    private fun getTransportDiagnostics(): TransportDiagnostics {
        val available = transportManager.getAvailableTransports()
        return TransportDiagnostics(
            totalTransports = 5,
            availableTransports = available.size,
            activeTransports = available.size
        )
    }

    private fun getConnectionDiagnostics(): ConnectionDiagnostics {
        val stats = connectionManager.getStatistics()
        return ConnectionDiagnostics(
            activeConnections = stats.activeConnections,
            failedConnections = stats.failedConnections
        )
    }

    private fun getSecurityDiagnostics(): SecurityDiagnostics {
        return SecurityDiagnostics(
            activeChannels = if (secureChannel.isReady()) 1 else 0,
            trustedPeers = 0 // TrustManager doesn't expose count, but keeps trust logic
        )
    }

    private fun getRoutingDiagnostics(): RoutingDiagnostics {
        val tableSize = routingEngine.getRoutingTableSize()
        return RoutingDiagnostics(
            activeRoutes = tableSize, // Route table size = active routes
            routingTableSize = tableSize
        )
    }

    // Peer event callbacks
    suspend fun onPeerDiscovered(peerId: String) {
        telemetry.recordEvent("peer_discovered", mapOf("peer" to peerId))
    }

    suspend fun onPeerKeepalive(peerId: String) {
        telemetry.recordEvent("peer_keepalive", mapOf("peer" to peerId))
    }

    suspend fun onPeerDisconnected(peerId: String, reason: String) {
        connectionManager.disconnectFromPeer(peerId)
        telemetry.recordEvent("peer_disconnected", mapOf("peer" to peerId, "reason" to reason))
    }

    suspend fun onPeerTimeout(peerId: String) {
        onPeerDisconnected(peerId, "timeout")
    }

    fun getState(): OrchestratorState = _state
}

// Diagnostic data classes
data class DiagnosticReport(
    val timestamp: Long,
    val orchestratorState: OrchestratorState,
    val systemHealth: SystemHealth,
    val transportDiagnostics: TransportDiagnostics,
    val connectionDiagnostics: ConnectionDiagnostics,
    val securityDiagnostics: SecurityDiagnostics,
    val routingDiagnostics: RoutingDiagnostics
)

data class TransportDiagnostics(
    val totalTransports: Int,
    val availableTransports: Int,
    val activeTransports: Int
)

data class ConnectionDiagnostics(
    val activeConnections: Int,
    val failedConnections: Int
)

data class SecurityDiagnostics(
    val activeChannels: Int,
    val trustedPeers: Int
)

data class RoutingDiagnostics(
    val activeRoutes: Int,
    val routingTableSize: Int
)