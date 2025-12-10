package com.aethernet.combat

import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.core.TransportType
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.PowerMode
import com.aethernet.network.routing.AdaptiveRoutingEngine
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.discovery.MeshDiscoveryService.ServiceDiscoveryMode
import com.aethernet.network.routing.ProtocolSelectionStrategy
import com.aethernet.network.transport.TransportManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Combat Mode Manager - Controls radio activation and power modes
 *
 * COMBAT MODES:
 * - HIGH_PERFORMANCE: All radios at maximum power, aggressive discovery
 * - STEALTH: Minimal radio signature, passive discovery only
 * - NORMAL: Balanced operation
 * - EMERGENCY: Maximum reliability, all redundant paths active
 */
@Singleton
class CombatModeManagerEnhanced @Inject constructor(
    private val transportManager: dagger.Lazy<TransportManager>,
    private val meshDiscoveryService: dagger.Lazy<MeshDiscoveryService>,
    private val aiEngine: AdaptiveIntelligenceEngine,
    private val routingEngine: AdaptiveRoutingEngine,
    private val eventBus: NetworkEventBus
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _combatMode = MutableStateFlow(CombatMode.NORMAL)
    val combatMode: StateFlow<CombatMode> = _combatMode.asStateFlow()

    private val _isTransitioning = MutableStateFlow(false)
    val isTransitioning: StateFlow<Boolean> = _isTransitioning.asStateFlow()

    // Track previous mode for rollback
    private var previousMode: CombatMode = CombatMode.NORMAL

    /**
     * Check if currently in any combat mode (not NORMAL)
     */
    fun isInCombatMode(): Boolean {
        return _combatMode.value != CombatMode.NORMAL
    }

    /**
     * Switch combat mode - ACTUALLY ACTIVATES RADIOS AND CHANGES BEHAVIOR
     */
    fun switchMode(mode: CombatMode) {
        if (_isTransitioning.value) {
            Timber.w("Combat mode transition already in progress, ignoring request")
            return
        }

        if (_combatMode.value == mode) {
            Timber.d("Already in $mode mode, no change needed")
            return
        }

        previousMode = _combatMode.value
        _combatMode.value = mode
        _isTransitioning.value = true

        scope.launch {
            try {
                when (mode) {
                    CombatMode.HIGH_PERFORMANCE -> activateHighPerformanceMode()
                    CombatMode.STEALTH -> activateStealthMode()
                    CombatMode.NORMAL -> activateNormalMode()
                    CombatMode.EMERGENCY -> activateEmergencyMode()
                }

                // Emit event for UI updates and other listeners
                eventBus.emit(NetworkEvent.CombatModeChanged(mode.name))

                Timber.i("Combat mode switch complete: $previousMode -> $mode")
            } catch (e: Exception) {
                Timber.e(e, "Failed to switch combat mode to $mode, rolling back")
                _combatMode.value = previousMode
                eventBus.emit(NetworkEvent.CombatModeChangeFailed(mode.name, e.message ?: "Unknown error"))
            } finally {
                _isTransitioning.value = false
            }
        }
    }

    /**
     * HIGH PERFORMANCE MODE
     * All radios at maximum power, aggressive discovery, speed over battery
     */
    private suspend fun activateHighPerformanceMode() {
        Timber.w("⚔️ ACTIVATING HIGH PERFORMANCE MODE ⚔️")

        // 1. Enable ALL transports at maximum power
        try {
            transportManager.get().setTransportEnabled(TransportType.WIFI_DIRECT, true)
            transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_LE, true)
            transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_CLASSIC, true)
            transportManager.get().setTransportEnabled(TransportType.NEARBY_CONNECTIONS, true)
            transportManager.get().setTransportEnabled(TransportType.WIFI_AWARE, true)
            Timber.i("⚔️ All transports enabled")
        } catch (e: Exception) {
            Timber.w(e, "Some transports may not be available on this device")
        }

        // 2. Set maximum power mode
        transportManager.get().setGlobalPowerMode(PowerMode.HIGH)
        Timber.i("⚔️ Power mode set to HIGH")

        // 3. Start aggressive discovery on all transports
        transportManager.get().startDiscoveryAll()
        Timber.i("⚔️ Discovery started on all transports")

        // 4. Configure discovery service for aggressive mode
        meshDiscoveryService.get().setDiscoveryMode(ServiceDiscoveryMode.ACTIVE)
        meshDiscoveryService.get().setScanInterval(5000L) // Fast 5-second scans
        meshDiscoveryService.get().setAdvertiseInterval(3000L) // Aggressive advertising
        Timber.i("⚔️ Discovery set to AGGRESSIVE ACTIVE mode")

        // 5. Configure AI for high performance
        aiEngine.setConfig(AdaptiveIntelligenceEngine.AdaptiveConfig.HIGH_PERFORMANCE)
        Timber.i("⚔️ AI configured for HIGH_PERFORMANCE")

        // 6. Configure routing for lowest latency
        routingEngine.setSelectionStrategy(ProtocolSelectionStrategy.LOWEST_LATENCY)
        routingEngine.setRetryAggression(1.5) // More aggressive retries
        routingEngine.enableMultiPath(true) // Enable multi-path routing
        Timber.i("⚔️ Routing set to LOWEST_LATENCY with multi-path")

        Timber.w("⚔️ HIGH PERFORMANCE MODE FULLY ACTIVE - All radios at maximum power ⚔️")
    }

    /**
     * STEALTH MODE
     * Minimal radio signature, passive discovery, power conservation
     */
    private suspend fun activateStealthMode() {
        Timber.i("🥷 ACTIVATING STEALTH MODE 🥷")

        // 1. Disable high-power transports
        transportManager.get().setTransportEnabled(TransportType.WIFI_DIRECT, false)
        transportManager.get().setTransportEnabled(TransportType.NEARBY_CONNECTIONS, false)
        transportManager.get().setTransportEnabled(TransportType.WIFI_AWARE, false)
        Timber.i("🥷 High-power transports disabled")

        // 2. Keep only low-power BLE
        transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_LE, true)
        transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_CLASSIC, false) // Classic is louder
        Timber.i("🥷 Only BLE transport enabled")

        // 3. Set low power mode
        transportManager.get().setGlobalPowerMode(PowerMode.LOW)
        Timber.i("🥷 Power mode set to LOW")

        // 4. Stop active discovery - passive only
        transportManager.get().stopDiscoveryAll()

        // 5. Configure discovery for passive mode
        meshDiscoveryService.get().setDiscoveryMode(ServiceDiscoveryMode.PASSIVE)
        meshDiscoveryService.get().setScanInterval(30000L) // 30 second passive scans
        meshDiscoveryService.get().setAdvertiseInterval(60000L) // Minimal advertising
        Timber.i("🥷 Discovery set to PASSIVE mode")

        // 6. Configure AI for power saving
        aiEngine.setConfig(AdaptiveIntelligenceEngine.AdaptiveConfig.LOW_END_SAVING)
        Timber.i("🥷 AI configured for LOW_END_SAVING")

        // 7. Configure routing for reliability over speed
        routingEngine.setSelectionStrategy(ProtocolSelectionStrategy.MOST_RELIABLE)
        routingEngine.setRetryAggression(0.5) // Conservative retries
        routingEngine.enableMultiPath(false) // Single path to reduce traffic
        Timber.i("🥷 Routing set to MOST_RELIABLE, single-path")

        Timber.i("🥷 STEALTH MODE ACTIVE - Minimal radio signature 🥷")
    }

    /**
     * NORMAL MODE
     * Balanced operation - good performance with reasonable battery usage
     */
    private suspend fun activateNormalMode() {
        Timber.i("📡 ACTIVATING NORMAL MODE 📡")

        // 1. Enable primary transports
        transportManager.get().setTransportEnabled(TransportType.WIFI_DIRECT, true)
        transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_LE, true)
        transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_CLASSIC, true)
        transportManager.get().setTransportEnabled(TransportType.NEARBY_CONNECTIONS, true)
        // WiFi Aware optional - enable if available
        try {
            transportManager.get().setTransportEnabled(TransportType.WIFI_AWARE, true)
        } catch (e: Exception) {
            Timber.d("WiFi Aware not available")
        }
        Timber.i("📡 Standard transports enabled")

        // 2. Set normal power mode
        transportManager.get().setGlobalPowerMode(PowerMode.NORMAL)
        Timber.i("📡 Power mode set to NORMAL")

        // 3. Start balanced discovery
        transportManager.get().startDiscoveryAll()

        // 4. Configure discovery for active mode
        meshDiscoveryService.get().setDiscoveryMode(ServiceDiscoveryMode.ACTIVE)
        meshDiscoveryService.get().setScanInterval(10000L) // 10 second scans
        meshDiscoveryService.get().setAdvertiseInterval(5000L) // 5 second advertise
        Timber.i("📡 Discovery set to ACTIVE mode")

        // 5. Configure AI for balanced operation
        aiEngine.setConfig(AdaptiveIntelligenceEngine.AdaptiveConfig.BALANCED)
        Timber.i("📡 AI configured for BALANCED")

        // 6. Configure routing for adaptive selection
        routingEngine.setSelectionStrategy(ProtocolSelectionStrategy.ADAPTIVE)
        routingEngine.setRetryAggression(1.0) // Normal retries
        routingEngine.enableMultiPath(false) // Single path default
        Timber.i("📡 Routing set to ADAPTIVE")

        Timber.i("📡 NORMAL MODE ACTIVE - Balanced operation 📡")
    }

    /**
     * EMERGENCY MODE
     * Maximum reliability - all redundant paths, aggressive retries
     */
    private suspend fun activateEmergencyMode() {
        Timber.w("🚨 ACTIVATING EMERGENCY MODE 🚨")

        // 1. Enable ALL transports
        try {
            transportManager.get().setTransportEnabled(TransportType.WIFI_DIRECT, true)
            transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_LE, true)
            transportManager.get().setTransportEnabled(TransportType.BLUETOOTH_CLASSIC, true)
            transportManager.get().setTransportEnabled(TransportType.NEARBY_CONNECTIONS, true)
            transportManager.get().setTransportEnabled(TransportType.WIFI_AWARE, true)
        } catch (e: Exception) {
            Timber.w(e, "Some transports unavailable")
        }
        Timber.i("🚨 All available transports enabled")

        // 2. Set high power for reliability
        transportManager.get().setGlobalPowerMode(PowerMode.HIGH)
        Timber.i("🚨 Power mode set to HIGH")

        // 3. Aggressive discovery
        transportManager.get().startDiscoveryAll()
        meshDiscoveryService.get().setDiscoveryMode(ServiceDiscoveryMode.AGGRESSIVE)
        meshDiscoveryService.get().setScanInterval(3000L)
        meshDiscoveryService.get().setAdvertiseInterval(2000L)
        Timber.i("🚨 Discovery set to AGGRESSIVE")

        // 4. Configure AI for high performance but prioritize reliability
        aiEngine.setConfig(AdaptiveIntelligenceEngine.AdaptiveConfig(
            aggressiveness = 0.7,
            stabilityBias = 0.9, // High stability bias for reliability
            powerSavingBias = 0.0, // Ignore battery
            recoverySpeed = 0.8,
            maxRetryFactor = 1.0,
            lowEndMode = false
        ))
        Timber.i("🚨 AI configured for EMERGENCY (high stability)")

        // 5. Configure routing for maximum reliability with multi-path
        routingEngine.setSelectionStrategy(ProtocolSelectionStrategy.MOST_RELIABLE)
        routingEngine.setRetryAggression(2.0) // Very aggressive retries
        routingEngine.enableMultiPath(true) // Redundant paths
        routingEngine.enableLocalRepair(true) // Auto-repair broken routes
        Timber.i("🚨 Routing set to MOST_RELIABLE with multi-path and local repair")

        Timber.w("🚨 EMERGENCY MODE FULLY ACTIVE - Maximum reliability 🚨")
    }

    /**
     * Quick toggle for combat mode (cycles through modes)
     */
    fun toggleCombatMode() {
        val nextMode = when (_combatMode.value) {
            CombatMode.NORMAL -> CombatMode.HIGH_PERFORMANCE
            CombatMode.HIGH_PERFORMANCE -> CombatMode.STEALTH
            CombatMode.STEALTH -> CombatMode.EMERGENCY
            CombatMode.EMERGENCY -> CombatMode.NORMAL
        }
        switchMode(nextMode)
    }

    /**
     * Get current mode display name
     */
    fun getCurrentModeDisplayName(): String {
        return when (_combatMode.value) {
            CombatMode.HIGH_PERFORMANCE -> "⚔️ Combat"
            CombatMode.STEALTH -> "🥷 Stealth"
            CombatMode.NORMAL -> "📡 Normal"
            CombatMode.EMERGENCY -> "🚨 Emergency"
        }
    }

    /**
     * Check if current mode allows high-power operations
     */
    fun isHighPowerAllowed(): Boolean {
        return _combatMode.value == CombatMode.HIGH_PERFORMANCE ||
                _combatMode.value == CombatMode.EMERGENCY
    }

    /**
     * Check if current mode is stealthy (minimal radio)
     */
    fun isStealthActive(): Boolean {
        return _combatMode.value == CombatMode.STEALTH
    }

    /**
     * Get current combat mode configuration
     */
    fun getCurrentConfig(): CombatConfig {
        return when (_combatMode.value) {
            CombatMode.STEALTH -> CombatConfig(
                localTransportsOnly = true,
                disableOnlineChannels = true,
                reducedPower = true,
                passiveDiscoveryOnly = true
            )
            CombatMode.HIGH_PERFORMANCE -> CombatConfig(
                localTransportsOnly = false,
                disableOnlineChannels = false,
                reducedPower = false,
                passiveDiscoveryOnly = false
            )
            CombatMode.EMERGENCY -> CombatConfig(
                localTransportsOnly = false,
                disableOnlineChannels = false,
                reducedPower = false,
                passiveDiscoveryOnly = false
            )
            CombatMode.NORMAL -> CombatConfig(
                localTransportsOnly = false,
                disableOnlineChannels = false,
                reducedPower = false,
                passiveDiscoveryOnly = false
            )
        }
    }
}

/**
 * Combat mode configuration
 */
data class CombatConfig(
    val localTransportsOnly: Boolean = false,
    val disableOnlineChannels: Boolean = false,
    val reducedPower: Boolean = false,
    val passiveDiscoveryOnly: Boolean = false
)

/**
 * Combat mode enum
 */
enum class CombatMode {
    NORMAL,           // Balanced operation
    HIGH_PERFORMANCE, // Maximum speed, all radios active
    STEALTH,          // Minimal radio signature
    EMERGENCY         // Maximum reliability
}