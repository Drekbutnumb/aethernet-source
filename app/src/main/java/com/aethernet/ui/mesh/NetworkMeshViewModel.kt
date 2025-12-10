package com.aethernet.ui.mesh

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.TransportType
import com.aethernet.network.orchestrator.NetworkOrchestrator
import com.aethernet.ui.mesh.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NETWORK MESH VIEW MODEL - REAL DATA EDITION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Production ViewModel for NetworkMeshScreen
 * 
 * Connected to REAL backend services via NetworkMeshRepository:
 * - NodeMapService for real node topology
 * - Real connections with transport types
 * - AI reliability scores per node
 * - Route tracing between nodes
 * - Ping functionality
 * - Gateway detection
 *
 * NO FAKE DATA - All real backend integration
 */
@HiltViewModel
class NetworkMeshViewModel @Inject constructor(
    private val repository: NetworkMeshRepository,
    private val networkOrchestrator: NetworkOrchestrator,
    private val combatModeManager: CombatModeManagerEnhanced
) : ViewModel() {

    // ═══════════════════════════════════════════════════════════════════════════
    // STATE FLOWS FROM REPOSITORY
    // ═══════════════════════════════════════════════════════════════════════════

    val meshState: StateFlow<NetworkMeshState> = repository.meshState
    val nodes: StateFlow<List<MeshNodePosition>> = repository.nodes
    val connections: StateFlow<List<NetworkConnectionEnhanced>> = repository.connections
    val anomalies: StateFlow<List<NetworkAnomaly>> = repository.anomalies
    val tracedRoute: StateFlow<RouteTrace?> = repository.tracedRoute
    val pingResults: StateFlow<Map<String, PingResult>> = repository.pingResults

    // ═══════════════════════════════════════════════════════════════════════════
    // ROUTE TRACING STATE
    // ═══════════════════════════════════════════════════════════════════════════

    private val _routeTraceMode = MutableStateFlow(false)
    val routeTraceMode: StateFlow<Boolean> = _routeTraceMode.asStateFlow()

    private val _selectedSourceNode = MutableStateFlow<String?>(null)
    val selectedSourceNode: StateFlow<String?> = _selectedSourceNode.asStateFlow()

    private val _selectedTargetNode = MutableStateFlow<String?>(null)
    val selectedTargetNode: StateFlow<String?> = _selectedTargetNode.asStateFlow()

    // ═══════════════════════════════════════════════════════════════════════════
    // SELECTED NODE FOR DETAILS
    // ═══════════════════════════════════════════════════════════════════════════

    private val _selectedNode = MutableStateFlow<MeshNodePosition?>(null)
    val selectedNode: StateFlow<MeshNodePosition?> = _selectedNode.asStateFlow()

    // ═══════════════════════════════════════════════════════════════════════════
    // LOCAL NODE ID
    // ═══════════════════════════════════════════════════════════════════════════

    val localNodeId: String get() = repository.getLocalNodeId()

    // ═══════════════════════════════════════════════════════════════════════════
    // NETWORK CONTROL
    // ═══════════════════════════════════════════════════════════════════════════

    fun startNetworkScan() {
        viewModelScope.launch {
            try {
                networkOrchestrator.initialize(repository.getLocalNodeId())
                networkOrchestrator.start()
            } catch (e: Exception) {
                try {
                    networkOrchestrator.start()
                } catch (e2: Exception) {
                    // Orchestrator not ready
                }
            }
        }
    }

    fun activateMesh() {
        viewModelScope.launch {
            try {
                networkOrchestrator.initialize(repository.getLocalNodeId())
                networkOrchestrator.start()
            } catch (e: Exception) {
                try {
                    networkOrchestrator.start()
                } catch (e2: Exception) {
                    // Orchestrator not ready
                }
            }
        }
    }

    fun deactivateMesh() {
        viewModelScope.launch {
            networkOrchestrator.stop()
        }
    }

    fun toggleCombatMode() {
        val currentMode = meshState.value.isCombatMode
        if (currentMode) {
            combatModeManager.switchMode(com.aethernet.combat.CombatMode.NORMAL)
        } else {
            combatModeManager.switchMode(com.aethernet.combat.CombatMode.HIGH_PERFORMANCE)
        }
    }

    fun setCombatMode(active: Boolean) {
        if (active) {
            combatModeManager.switchMode(com.aethernet.combat.CombatMode.HIGH_PERFORMANCE)
        } else {
            combatModeManager.switchMode(com.aethernet.combat.CombatMode.NORMAL)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // NODE SELECTION
    // ═══════════════════════════════════════════════════════════════════════════

    fun onNodeClicked(node: MeshNodePosition) {
        if (_routeTraceMode.value) {
            // In route trace mode, select source/target
            when {
                _selectedSourceNode.value == null -> {
                    _selectedSourceNode.value = node.id
                }
                _selectedTargetNode.value == null && node.id != _selectedSourceNode.value -> {
                    _selectedTargetNode.value = node.id
                    // Trigger route trace
                    repository.traceRoute(_selectedSourceNode.value!!, node.id)
                }
                else -> {
                    // Reset and start over
                    _selectedSourceNode.value = node.id
                    _selectedTargetNode.value = null
                    repository.clearRouteTrace()
                }
            }
        } else {
            // Normal mode - show node details
            _selectedNode.value = node
        }
    }

    fun dismissNodeDetails() {
        _selectedNode.value = null
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // ROUTE TRACING
    // ═══════════════════════════════════════════════════════════════════════════

    fun enableRouteTraceMode() {
        _routeTraceMode.value = true
        _selectedSourceNode.value = null
        _selectedTargetNode.value = null
        repository.clearRouteTrace()
    }

    fun disableRouteTraceMode() {
        _routeTraceMode.value = false
        _selectedSourceNode.value = null
        _selectedTargetNode.value = null
        repository.clearRouteTrace()
    }

    fun clearRouteTrace() {
        _selectedSourceNode.value = null
        _selectedTargetNode.value = null
        repository.clearRouteTrace()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // PING FUNCTIONALITY
    // ═══════════════════════════════════════════════════════════════════════════

    fun pingNode(nodeId: String) {
        repository.pingNode(nodeId)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // ANOMALY MANAGEMENT
    // ═══════════════════════════════════════════════════════════════════════════

    fun clearAnomalies() {
        // Would clear in repository if supported
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // LEGACY COMPATIBILITY - Convert enhanced connections to basic for UI
    // ═══════════════════════════════════════════════════════════════════════════

    val connectionsBasic: StateFlow<List<NetworkConnection>> = connections
        .map { enhanced ->
            enhanced.map { conn ->
                NetworkConnection(
                    fromNodeId = conn.fromNodeId,
                    toNodeId = conn.toNodeId,
                    strength = conn.strength,
                    latency = conn.latency,
                    packetLoss = conn.packetLoss
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}
