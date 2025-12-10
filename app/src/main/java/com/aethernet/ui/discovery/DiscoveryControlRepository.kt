package com.aethernet.ui.discovery

import android.content.Context
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.combat.CombatMode
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.NetworkProfileManager
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.core.TransportType
import com.aethernet.network.partition.PartitionDetector
import com.aethernet.power.EnergyStateProvider
import com.aethernet.sensors.NetworkMotionAwareness
import com.aethernet.telemetry.TelemetryAggregator
import com.aethernet.telemetry.TelemetrySummary
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.network.transport.TransportManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * DISCOVERY CONTROL REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Bridge layer providing real-time data for Discovery Control Panel.
 * Aggregates data from all network services into a single state flow.
 */
@Singleton
class DiscoveryControlRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val meshDiscoveryService: MeshDiscoveryService,
    private val transportManager: TransportManager,
    private val telemetryAggregator: TelemetryAggregator,
    private val aiEngine: AdaptiveIntelligenceEngine,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val networkProfileManager: NetworkProfileManager,
    private val energyStateProvider: EnergyStateProvider,
    private val motionAwareness: NetworkMotionAwareness,
    private val partitionDetector: PartitionDetector
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    // ═══════════════════════════════════════════════════════════════════════════
    // MAIN STATE FLOW
    // ═══════════════════════════════════════════════════════════════════════════
    
    private val _controlState = MutableStateFlow(ControlPanelState())
    val controlState: StateFlow<ControlPanelState> = _controlState.asStateFlow()
    
    init {
        startDataCollection()
    }

    private fun startDataCollection() {
        // Collect transport states
        scope.launch {
            transportManager.transportStates.collect { states ->
                _controlState.update { current ->
                    current.copy(
                        transportStatus = states.mapValues { (type, state) ->
                            TransportStatus(
                                type = type,
                                isAvailable = state == com.aethernet.network.transport.TransportManagerState.AVAILABLE,
                                isConnected = state == com.aethernet.network.transport.TransportManagerState.AVAILABLE,
                                health = if (state == com.aethernet.network.transport.TransportManagerState.AVAILABLE) 1f else 0f
                            )
                        }
                    )
                }
            }
        }

        // Collect available transports
        scope.launch {
            transportManager.availableTransports.collect { available ->
                _controlState.update { current ->
                    current.copy(activeTransports = available)
                }
            }
        }
        
        // Collect telemetry
        scope.launch {
            telemetryAggregator.summary.collect { summary ->
                _controlState.update { current ->
                    current.copy(
                        metrics = LiveMetrics(
                            latencyMs = summary.averageLatencyMs.toInt(),
                            successRate = (summary.messagingSuccessRate * 100).toInt(),
                            throughputKbps = summary.averageThroughputKbps.toFloat(),
                            messagesSent = summary.messagesSent,
                            messagesFailed = summary.messagesFailed
                        )
                    )
                }
            }
        }
        
        // Collect combat mode
        scope.launch {
            combatModeManager.combatMode.collect { mode ->
                _controlState.update { current ->
                    current.copy(
                        combatMode = mode,
                        isCombatMode = mode != CombatMode.NORMAL
                    )
                }
            }
        }
        
        // Periodic updates for non-flow data
        scope.launch {
            while (isActive) {
                updatePeriodicData()
                delay(2000) // Update every 2 seconds
            }
        }
    }
    
    private fun updatePeriodicData() {
        // Energy state
        val energyState = energyStateProvider.getCurrentEnergyState()
        
        // Motion hint
        val motionHint = motionAwareness.getMotionHint()
        
        // AI state
        val congestion = aiEngine.getNetworkCongestion()
        val isDegraded = aiEngine.isGloballyDegraded()
        val scenario = aiEngine.detectNetworkScenario()
        
        // Discovery state
        val discoveryStats = meshDiscoveryService.getStats()
        
        // Partition state
        val partitionStats = partitionDetector.getStats()
        
        // Device tier
        val deviceTier = networkProfileManager.getDeviceTier()
        
        _controlState.update { current ->
            current.copy(
                energy = EnergyStatus(
                    batteryPercent = (energyState.batteryLevel * 100).toInt(),
                    isCharging = energyState.isCharging,
                    temperatureC = energyState.deviceTemperatureC,
                    isPowerSaving = energyState.isPowerSaving,
                    isCritical = energyStateProvider.isCriticalEnergyState()
                ),
                motion = MotionStatus(
                    isStationary = motionHint.isStationary,
                    isWalking = motionHint.isWalking,
                    isVehicle = motionHint.isVehicle,
                    confidence = motionHint.confidence.toFloat(),
                    magnitude = motionHint.movementMagnitude.toFloat()
                ),
                aiStatus = AiNetworkStatus(
                    congestion = congestion.toFloat(),
                    isDegraded = isDegraded,
                    scenario = scenario,
                    healthScore = ((1f - congestion) * 100).toFloat().toInt()
                ),
                discovery = DiscoveryStatus(
                    mode = discoveryStats.mode,
                    knownPeers = discoveryStats.knownPeers,
                    isRunning = discoveryStats.isRunning
                ),
                partition = PartitionStatus(
                    totalPartitions = partitionStats.totalPartitions,
                    reachableNodes = partitionStats.reachableNodes,
                    unreachableNodes = partitionStats.unreachableNodes,
                    isPartitioned = partitionStats.totalPartitions > 1
                ),
                deviceTier = deviceTier
            )
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════
    // CONTROL ACTIONS
    // ═══════════════════════════════════════════════════════════════════════════
    
    fun startDiscovery() {
        meshDiscoveryService.start()
    }
    
    fun stopDiscovery() {
        meshDiscoveryService.stop()
    }
    
    fun setDiscoveryMode(mode: MeshDiscoveryService.ServiceDiscoveryMode) {
        meshDiscoveryService.forceMode(mode)
    }
    
    fun setCombatMode(mode: CombatMode) {
        combatModeManager.switchMode(mode)
    }

    fun toggleCombatMode() {
        val current = combatModeManager.combatMode.value
        if (current == CombatMode.NORMAL) {
            combatModeManager.switchMode(CombatMode.HIGH_PERFORMANCE)
        } else {
            combatModeManager.switchMode(CombatMode.NORMAL)
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STATE DATA CLASSES
// ═══════════════════════════════════════════════════════════════════════════════

data class ControlPanelState(
    val transportStatus: Map<TransportType, TransportStatus> = emptyMap(),
    val activeTransports: Set<TransportType> = emptySet(),
    val metrics: LiveMetrics = LiveMetrics(),
    val energy: EnergyStatus = EnergyStatus(),
    val motion: MotionStatus = MotionStatus(),
    val aiStatus: AiNetworkStatus = AiNetworkStatus(),
    val discovery: DiscoveryStatus = DiscoveryStatus(),
    val partition: PartitionStatus = PartitionStatus(),
    val combatMode: CombatMode = CombatMode.NORMAL,
    val isCombatMode: Boolean = false,
    val deviceTier: DeviceCapabilitiesManager.PerformanceTier = DeviceCapabilitiesManager.PerformanceTier.MEDIUM
)

data class TransportStatus(
    val type: TransportType,
    val isAvailable: Boolean = false,
    val isConnected: Boolean = false,
    val health: Float = 0f
)

data class LiveMetrics(
    val latencyMs: Int = 0,
    val successRate: Int = 100,
    val throughputKbps: Float = 0f,
    val messagesSent: Long = 0,
    val messagesFailed: Long = 0
)

data class EnergyStatus(
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val temperatureC: Float = 25f,
    val isPowerSaving: Boolean = false,
    val isCritical: Boolean = false
)

data class MotionStatus(
    val isStationary: Boolean = true,
    val isWalking: Boolean = false,
    val isVehicle: Boolean = false,
    val confidence: Float = 0f,
    val magnitude: Float = 0f
)

data class AiNetworkStatus(
    val congestion: Float = 0f,
    val isDegraded: Boolean = false,
    val scenario: AdaptiveIntelligenceEngine.NetworkScenario = AdaptiveIntelligenceEngine.NetworkScenario.NORMAL,    val healthScore: Int = 100
)

data class DiscoveryStatus(
    val mode: MeshDiscoveryService.ServiceDiscoveryMode = MeshDiscoveryService.ServiceDiscoveryMode.IDLE,
    val knownPeers: Int = 0,
    val isRunning: Boolean = false
)

data class PartitionStatus(
    val totalPartitions: Int = 0,
    val reachableNodes: Int = 0,
    val unreachableNodes: Int = 0,
    val isPartitioned: Boolean = false
)

// Transport manager state enum (if not already defined)
enum class TransportManagerState {
    IDLE, INITIALIZING, READY, ERROR, DISABLED
}
