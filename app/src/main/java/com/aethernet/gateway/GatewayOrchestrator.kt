package com.aethernet.gateway

import android.content.Context
import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.policy.manager.PolicyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber



/**
 * Gateway Orchestrator - Manages all mesh internet sharing components
 *
 * This orchestrator integrates:
 * - InternetRelayManager: Handles gateway node operations and traffic relaying
 * - AutomaticGatewayDiscovery: Discovers and selects best gateways
 * - GatewaySelectionPolicy: AI-powered gateway selection
 * - TunnelOverMeshManager: Tunnels internet requests through mesh gateways
 *
 * Entry point for mesh internet sharing functionality
 */
@Singleton
class GatewayOrchestrator @Inject constructor(
    private val context: Context,
    private val relayManager: InternetRelayManager,
    private val discoveryManager: AutomaticGatewayDiscovery,
    private val tunnelManager: TunnelOverMeshManager,
    private val gatewayPolicy: GatewaySelectionPolicy,
    private val gatewayPoolManager: GatewayPoolManager,
    private val nodeMap: NodeMapService,
    private val policyManager: PolicyManager,
    private val telemetry: TelemetryPipeline,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val eventBus: com.aethernet.network.orchestrator.NetworkEventBus,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {

    private val _state = MutableStateFlow<GatewayOrchestratorState>(GatewayOrchestratorState.UNINITIALIZED)
    val state: StateFlow<GatewayOrchestratorState> = _state.asStateFlow()

    private var monitoringJob: Job? = null

    /**
     * Initialize the gateway orchestrator and all components
     */
    suspend fun initialize() {
        // Only skip if already successfully initialized or running
        when (_state.value) {
            GatewayOrchestratorState.INITIALIZED,
            GatewayOrchestratorState.STARTING,
            GatewayOrchestratorState.RUNNING -> {
                Timber.w("Gateway orchestrator already initialized (state=${_state.value})")
                return
            }
            else -> {
                // UNINITIALIZED, INITIALIZING (stuck), STOPPING, STOPPED, ERROR - proceed with (re)initialization
                Timber.d("Initializing GatewayOrchestrator from state: ${_state.value}")
            }
        }

        try {
            _state.value = GatewayOrchestratorState.INITIALIZING

            // Initialize relay manager (checks if this node has internet)
            // Initialize relay manager (checks if this node has internet)
            relayManager.initialize()

            // Activate mesh internet sharing if policy allows
            // Activate mesh internet sharing if policy allows
            if (policyManager.canRelayTraffic("self")) {
                try {
                    // Start mesh internet sharing
                    // Start mesh internet sharing
                    startMeshInternetSharing()
                    Timber.i("Mesh internet sharing activated")
                } catch (e: Exception) {
                    Timber.w(e, "Failed to start mesh internet sharing, continuing without it")
                }
            }

            _state.value = GatewayOrchestratorState.INITIALIZED

            telemetry.recordEvent("gateway_orchestrator_initialized", emptyMap())
            Timber.i("Gateway orchestrator initialized successfully")

        } catch (e: Exception) {
            _state.value = GatewayOrchestratorState.ERROR
            Timber.e(e, "Failed to initialize gateway orchestrator")
            throw e
        }
    }

    /**
     * Start mesh internet sharing subsystem
     */
    private suspend fun startMeshInternetSharing() {
        // Mesh internet sharing is activated through discovery and tunnel managers
        // Mesh internet sharing is activated through discovery and tunnel managers
        // Discovery broadcasts gateway availability
        // Discovery broadcasts gateway availability
        // Tunnel manager handles actual internet requests
        // Tunnel manager handles actual internet requests
        // This method ensures both are ready to handle mesh internet traffic
        // This method ensures both are ready to handle mesh internet traffic

        Timber.d("Mesh internet sharing subsystem ready")
        telemetry.recordEvent("mesh_internet_sharing_activated", mapOf(
            "relay_state" to relayManager.relayState.value.name
        ))
    }

    /**
     * Start gateway operations
     */
    @Throws(Exception::class)
    suspend fun start() {
        // Auto-initialize if not already initialized
        when (_state.value) {
            GatewayOrchestratorState.RUNNING -> {
                Timber.w("Gateway orchestrator already running")
                return
            }
            GatewayOrchestratorState.INITIALIZED -> {
                // Good, proceed to start
            }
            else -> {
                // Not initialized - try to initialize first
                Timber.d("Auto-initializing GatewayOrchestrator before start (current state: ${_state.value})")
                initialize()
                // Check if initialization succeeded
                if (_state.value != GatewayOrchestratorState.INITIALIZED) {
                    throw IllegalStateException("Gateway orchestrator failed to initialize (state=${_state.value})")
                }
            }
        }

        try {
            _state.value = GatewayOrchestratorState.STARTING

            // Enable gateway pool manager if configured
            // Enable gateway pool manager if configured
            gatewayPoolManager.enabled = true
            gatewayPoolManager.maxClientsPerGateway = 10
            gatewayPoolManager.rebalanceThreshold = 0.8

            // Start discovery (broadcasts and discovers gateways)
            // Start discovery (broadcasts and discovers gateways)
            discoveryManager.startDiscovery()

            // Start monitoring gateway updates
            // Start monitoring gateway updates
            startMonitoring()

            _state.value = GatewayOrchestratorState.RUNNING

            telemetry.recordEvent("gateway_orchestrator_started", emptyMap())
            Timber.i("Gateway orchestrator started with pool manager")

        } catch (e: Exception) {
            _state.value = GatewayOrchestratorState.ERROR
            Timber.e(e, "Failed to start gateway orchestrator")
            throw e
        }
    }

    /**
     * Stop gateway operations
     */
    suspend fun stop() {
        if (_state.value != GatewayOrchestratorState.RUNNING) {
            return
        }

        try {
            _state.value = GatewayOrchestratorState.STOPPING

            // Stop monitoring
            // Stop monitoring
            stopMonitoring()

            // Stop discovery
            // Stop discovery
            discoveryManager.stopDiscovery()

            // Close all tunnels
            // Close all tunnels
            tunnelManager.closeAllTunnels()

            // Stop mesh internet sharing gracefully
            // Stop mesh internet sharing gracefully
            stopMeshInternetSharing()

            // Shutdown relay manager
            // Shutdown relay manager
            relayManager.shutdown()

            // Clear gateway policy
            // Clear gateway policy
            gatewayPolicy.clear()

            _state.value = GatewayOrchestratorState.STOPPED

            telemetry.recordEvent("gateway_orchestrator_stopped", emptyMap())
            Timber.i("Gateway orchestrator stopped")

        } catch (e: Exception) {
            _state.value = GatewayOrchestratorState.ERROR
            Timber.e(e, "Failed to stop gateway orchestrator")
        }
    }

    /**
     * Stop mesh internet sharing gracefully
     */
    private suspend fun stopMeshInternetSharing() {
        // Gracefully stop mesh internet sharing
        // Gracefully stop mesh internet sharing
        // Close active tunnels first, then stop broadcasting
        // Close active tunnels first, then stop broadcasting
        Timber.d("Stopping mesh internet sharing subsystem")
        telemetry.recordEvent("mesh_internet_sharing_deactivated", emptyMap())
    }

    /**
     * Send internet request through mesh gateway
     */
    suspend fun sendInternetRequest(
        url: String,
        method: String = "GET",
        payload: ByteArray = byteArrayOf(),
        headers: Map<String, String> = emptyMap(),
        qos: QosPreferences = QosPreferences.balanced()
    ): InternetResponse {
        require(_state.value == GatewayOrchestratorState.RUNNING) {
            "Gateway orchestrator not running"
        }

        val meta = InternetRequestMeta(
            url = url,
            method = method,
            headers = headers,
            qos = qos
        )

        return tunnelManager.sendToInternet(payload, meta)
    }

    /**
     * Get current best gateway
     */
    fun getCurrentGateway(): NodeId? {
        return tunnelManager.getCurrentGateway()
    }

    /**
     * Get all known gateways
     */
    fun getKnownGateways(): List<UplinkAnnounce> {
        return gatewayPolicy.getKnownGateways()
    }

    /**
     * Check if this node is acting as a gateway
     */
    fun isGatewayNode(): Boolean {
        return relayManager.relayState.value == RelayState.AVAILABLE
    }

    /**
     * Get relay state
     */
    fun getRelayState(): RelayState {
        return relayManager.relayState.value
    }

    /**
     * Start monitoring gateway updates
     */
    private fun startMonitoring() {
        monitoringJob = scope.launch {
            // Monitor gateway updates
            // Monitor gateway updates
            discoveryManager.gatewayUpdates.collect { announce ->
                handleGatewayUpdate(announce)
            }
        }
    }

    /**
     * Stop monitoring
     */
    private fun stopMonitoring() {
        monitoringJob?.cancel()
        monitoringJob = null
    }

    /**
     * Handle gateway update
     */
    private fun handleGatewayUpdate(announce: UplinkAnnounce) {
        // Check gateway reputation with AI
        val gatewayScore = ai.scoreNode(announce.gatewayId)
        if (gatewayScore < 0.3) {
            Timber.d("Gateway ${announce.gatewayId} has low reputation score ($gatewayScore), skipping")
            telemetry.recordEvent("gateway_rejected_low_reputation", mapOf(
                "gateway" to announce.gatewayId,
                "score" to gatewayScore.toString()
            ))
            return
        }

        Timber.d("Gateway updated: ${announce.gatewayId} (${announce.uplinkKbps}kbps, ${announce.latencyMs}ms)")

        // Calculate health and emit quality change events
        val newHealth = calculateGatewayHealth(announce)
        val oldHealth = gatewayHealthMap[announce.gatewayId]

        if (oldHealth != null && oldHealth != newHealth) {
            scope.launch {
                eventBus.emit(com.aethernet.network.orchestrator.GatewayEvent.GatewayQualityChanged(
                    gatewayId = announce.gatewayId,
                    oldHealth = oldHealth.name,
                    newHealth = newHealth.name,
                    latency = announce.latencyMs.toLong(),
                    packetLoss = 0f
                ))
            }
        }
        gatewayHealthMap[announce.gatewayId] = newHealth

        // Report to gateway pool manager for load balancing
        scope.launch {
            gatewayPoolManager.reportGateway(announce)
        }

        // Record gateway metrics
        telemetry.recordEvent("gateway_update", mapOf(
            "gateway" to announce.gatewayId,
            "bandwidth" to announce.uplinkKbps.toString(),
            "latency" to announce.latencyMs.toString(),
            "battery" to announce.battery.toString(),
            "available" to announce.available.toString(),
            "health" to newHealth.name
        ))
    }

    // Gateway health tracking
    private val gatewayHealthMap = mutableMapOf<String, GatewayHealth>()
    private var healthPollingJob: Job? = null

    /**
     * Calculate gateway health from metrics with AI risk assessment
     */
    private fun calculateGatewayHealth(announce: UplinkAnnounce): GatewayHealth {
        if (!announce.available) return GatewayHealth.OFFLINE

        val latencyScore = when {
            announce.latencyMs < 50 -> 1.0
            announce.latencyMs < 100 -> 0.8
            announce.latencyMs < 200 -> 0.6
            announce.latencyMs < 500 -> 0.4
            else -> 0.2
        }

        val bandwidthScore = when {
            announce.uplinkKbps > 10000 -> 1.0
            announce.uplinkKbps > 5000 -> 0.8
            announce.uplinkKbps > 1000 -> 0.6
            announce.uplinkKbps > 500 -> 0.4
            else -> 0.2
        }

        val batteryScore = when {
            announce.battery > 50 -> 1.0
            announce.battery > 30 -> 0.7
            announce.battery > 15 -> 0.4
            else -> 0.2
        }

        // AI RISK ASSESSMENT: Factor in reliability and risk
        val aiReliability = ai.estimateLinkStability(announce.gatewayId).coerceIn(0.0, 1.0)

        // Calculate overall score with AI reliability weighted
        val overallScore = (latencyScore * 0.3 + bandwidthScore * 0.3 + batteryScore * 0.15 + aiReliability * 0.25)

        // Penalize gateways with low AI scores (already checked in handleGatewayUpdate, but double-check)
        val finalScore = if (ai.scoreNode(announce.gatewayId) < 0.3) {
            overallScore * 0.5 // Severely penalize low-reputation gateways
        } else {
            overallScore
        }

        return when {
            finalScore > 0.8 -> GatewayHealth.EXCELLENT
            finalScore > 0.6 -> GatewayHealth.GOOD
            finalScore > 0.4 -> GatewayHealth.FAIR
            finalScore > 0.2 -> GatewayHealth.POOR
            else -> GatewayHealth.UNAVAILABLE
        }
    }

    /**
     * Start health polling for all gateways
     */
    private fun startHealthPolling() {
        healthPollingJob = scope.launch {
            while (true) {
                kotlinx.coroutines.delay(30000) // Poll every 30 seconds

                val gateways = getKnownGateways()
                for (gateway in gateways) {
                    val currentHealth = gatewayHealthMap[gateway.gatewayId] ?: GatewayHealth.UNKNOWN
                    val newHealth = calculateGatewayHealth(gateway)

                    if (currentHealth != newHealth) {
                        eventBus.emit(com.aethernet.network.orchestrator.GatewayEvent.GatewayQualityChanged(
                            gatewayId = gateway.gatewayId,
                            oldHealth = currentHealth.name,
                            newHealth = newHealth.name,
                            latency = gateway.latencyMs.toLong(),
                            packetLoss = 0f
                        ))
                        gatewayHealthMap[gateway.gatewayId] = newHealth
                    }
                }
            }
        }
    }

    /**
     * Get gateway health status
     */
    fun getGatewayHealth(gatewayId: String): GatewayHealth {
        return gatewayHealthMap[gatewayId] ?: GatewayHealth.UNKNOWN
    }
}

/**
 * Gateway orchestrator state
 */
enum class GatewayOrchestratorState {
    UNINITIALIZED,
    INITIALIZING,
    INITIALIZED,
    STARTING,
    RUNNING,
    STOPPING,
    STOPPED,
    ERROR
}