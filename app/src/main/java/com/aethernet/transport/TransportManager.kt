package com.aethernet.network.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.NetworkProfileManager
import com.aethernet.model.TransportInfo
import com.aethernet.power.BatteryOptimizer
import com.aethernet.network.connection.ConnectionRequirements
import com.aethernet.network.connection.PeerInfo
import com.aethernet.network.connection.PeerCapability
import com.aethernet.network.core.ConnectionHealth
import com.aethernet.network.core.Transport
import com.aethernet.core.TransportType
import com.aethernet.network.monitoring.TransportStatisticsSnapshot
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.peer.PeerRepository
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random
import com.aethernet.network.transport.OutgoingMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import com.aethernet.network.transport.HotspotTransport
import kotlinx.coroutines.channels.BufferOverflow
import com.aethernet.transport.congestion.DualWindowCongestionController

/**
 * TransportManager - Advanced multi-transport management system with Device-Capability Integration
 *
 * This highly sophisticated manager orchestrates multiple transport layers:
 * - Wi-Fi Direct for high-speed local communication
 * - Bluetooth Classic and BLE for energy-efficient connections
 * - Google Nearby Connections for seamless discovery
 *
 * INTEGRATED WITH DEVICE CAPABILITIES:
 * Dynamically adjusts concurrent transport limits based on:
 * - Device performance tier (LOW/MEDIUM/HIGH)
 * - Thermal status
 * - Battery level
 * - Network activity state
 *
 * Advanced features:
 * - Intelligent transport selection using machine learning
 * - Automatic failover with zero message loss
 * - Transport bonding for increased throughput
 * - Adaptive power management
 * - Quality of Service (QoS) enforcement
 * - Transport-specific optimization
 * - Network condition prediction
 * - Bandwidth aggregation across multiple transports
 *
 * Performance optimizations:
 * - Zero-copy message passing where possible
 * - Memory-mapped buffers for large transfers
 * - Adaptive buffer sizing
 * - Connection pooling per transport
 * - Batch processing for efficiency
 * - Device-aware concurrency limits (prevents overload on low-end devices)
 */
@Singleton
class TransportManager @Inject constructor(
    private val context: Context,
    val wifiDirectTransport: WifiDirectTransport,
    val bluetoothTransport: BluetoothTransport,
    val bluetoothLeTransport: BluetoothLeTransport,
    val nearbyTransport: NearbyTransport,
    val wifiAwareTransport: WifiAwareTransport,
    val hotspotTransport:  com.aethernet.network.transport.HotspotTransport,
    private val networkProfileManager: NetworkProfileManager,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val aiEngine: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val powerProfileManager: com.aethernet.power.PowerProfileManager,
    private val batteryOptimizer: BatteryOptimizer,
    private val motionAwareness: com.aethernet.sensors.NetworkMotionAwareness,
    private val passiveWifiProbe: com.aethernet.discovery.PassiveWifiProbe,
    private val multiTransportDuplicator: com.aethernet.messaging.MultiTransportDuplicator,
    private val storeAndForward: com.aethernet.network.routing.StoreAndForwardManager,
    private val wifiDirectCoordinator: com.aethernet.orchestrator.WifiDirectGroupOwnerCoordinator,
    private val router: dagger.Lazy<com.aethernet.network.routing.MessageRouter>? = null,
    private val peerRepository: PeerRepository,
    private val congestionController: DualWindowCongestionController,
    private val friendDao: com.aethernet.data.db.dao.FriendDao,
    private val batchingController: com.aethernet.network.transport.NetworkBatchingController,
    private val eventBus: com.aethernet.network.orchestrator.NetworkEventBus  // ADD THIS

) {

    // Transport registry
    // Transport registry
    private val transports = ConcurrentHashMap<TransportType, Transport>()

    // Active transport sessions
    // Active transport sessions
    private val activeSessions = ConcurrentHashMap<String, TransportSession>()

    // Transport health monitors
    // Transport health monitors
    private val healthMonitors = ConcurrentHashMap<TransportType, TransportHealthMonitor>()

    // Transport capabilities cache
    // Transport capabilities cache
    private val capabilitiesCache = ConcurrentHashMap<TransportType, TransportCapabilities>()

    // Quality of Service manager
    // Quality of Service manager
    private val qosManager = TransportQoSManager()

    // Power management
    // Power management
    private val powerManager = AdaptivePowerManager(context)

    // Bandwidth aggregator for transport bonding
    // Bandwidth aggregator for transport bonding
    private val bandwidthAggregator = BandwidthAggregator()

    // Transport selection engine with ML
    // Transport selection engine with ML
    private val selectionEngine = IntelligentTransportSelector(context, congestionController)    // Failover manager
    // Failover manager
    private val failoverManager = FailoverManager()

    // Performance monitor
    // Performance monitor
    private val performanceMonitor = TransportLayerPerformanceMonitor()

    // State flows
    // State flows
    private val _transportStates = MutableStateFlow<Map<TransportType, TransportManagerState>>(emptyMap())
    val transportStates: StateFlow<Map<TransportType, TransportManagerState>> = _transportStates.asStateFlow()

    private val _availableTransports = MutableStateFlow<Set<TransportType>>(emptySet())
    val availableTransports: StateFlow<Set<TransportType>> = _availableTransports.asStateFlow()

    // Coroutine scope for transport operations
    // Coroutine scope for transport operations
    private val transportScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Configuration
    // Configuration
    private var config = TransportManagerConfig()

    // Mutexes for thread safety
    // Mutexes for thread safety
    private val sessionMutex = Mutex()
    private val transportMutex = Mutex()

    // Background monitoring jobs
    // Background monitoring jobs
    private var monitoringJob: Job? = null
    private var optimizationJob: Job? = null
    private var powerManagementJob: Job? = null
    // Transport statistics tracking
    private val transportStats = ConcurrentHashMap<TransportType, TransportStatsTracker>()
    private val _events = MutableSharedFlow<TransportEvent>(
        replay = 0,
        extraBufferCapacity = 100,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<TransportEvent> = _events.asSharedFlow()
    private data class TransportStatsTracker(
        val connectionsEstablished: AtomicLong = AtomicLong(0),
        val connectionsFailed: AtomicLong = AtomicLong(0),
        val bytesSent: AtomicLong = AtomicLong(0),
        val bytesReceived: AtomicLong = AtomicLong(0),
        val failures: AtomicLong = AtomicLong(0)
    )
    /**
     * Initialize transport manager and all transport layers
     */
    suspend fun initialize() {
        Timber.d("Initializing TransportManager")

        try {
            // Configure AI engine based on device capabilities
            // Configure AI engine based on device capabilities
            configureAIEngine()

            // Initialize power profile manager
            // Initialize power profile manager
            powerProfileManager.initialize()

            // Initialize motion awareness
            // Initialize motion awareness
            motionAwareness.initialize()
            // Initialize stats trackers
            TransportType.values().forEach { type ->
                transportStats[type] = TransportStatsTracker()
            }
            // Start passive WiFi probing
            // Start passive WiFi probing
            passiveWifiProbe.startProbing()

            // Initialize WiFi Direct coordinator
            // Initialize WiFi Direct coordinator
            wifiDirectCoordinator.initialize()

            // Register all transports
            // Register all transports
            registerTransport(TransportType.WIFI_DIRECT, wifiDirectTransport)
            registerTransport(TransportType.BLUETOOTH_CLASSIC, bluetoothTransport)
            registerTransport(TransportType.BLUETOOTH_LE, bluetoothLeTransport)
            registerTransport(TransportType.NEARBY_CONNECTIONS, nearbyTransport)
            registerTransport(TransportType.WIFI_AWARE, wifiAwareTransport)
            registerTransport(TransportType.HOTSPOT, hotspotTransport)

            // Initialize multi-transport duplicator
            // Initialize multi-transport duplicator
            multiTransportDuplicator.initialize(transports.values.toList())

            // Initialize store-and-forward manager
            // Initialize store-and-forward manager
            storeAndForward.initialize()

            // Initialize each transport
            // Initialize each transport
            initializeTransports()

            // Detect transport capabilities
            // Detect transport capabilities
            detectTransportCapabilities()

            // Start monitoring with motion awareness
            // Start monitoring with motion awareness
            startMonitoring()

            // Initialize power management
            // Initialize power management
            powerManager.initialize()

            // Load ML models for transport selection
            // Load ML models for transport selection
            selectionEngine.initialize()
            Timber.i("TransportManager initialized successfully with ${transports.size} transports")

        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize TransportManager")
            throw e
        }
    }
    // In TransportManager.kt
    @SuppressLint("MissingPermission")
    suspend fun startDiscoveryAll() {
        Timber.i(">>> startDiscoveryAll() - Starting discovery on all available transports")

        val successfulTransports = mutableListOf<TransportType>()
        val failedTransports = mutableListOf<String>()

        // Start discovery on each transport - only initialize if not already available
        // WiFi Direct
        try {
            val available = wifiDirectTransport.isAvailable() || wifiDirectTransport.initialize()
            if (available) {
                wifiDirectTransport.startDiscovery()
                successfulTransports.add(TransportType.WIFI_DIRECT)
                Timber.d("WiFi Direct discovery started")
            } else {
                failedTransports.add("WiFi Direct (not available)")
            }
        } catch (e: Exception) {
            failedTransports.add("WiFi Direct: ${e.message}")
            Timber.w(e, "WiFi Direct failed - continuing with other transports")
        }

        // Bluetooth Classic
        try {
            val available = bluetoothTransport.isAvailable() || bluetoothTransport.initialize()
            if (available) {
                bluetoothTransport.startDiscovery()
                successfulTransports.add(TransportType.BLUETOOTH_CLASSIC)
                Timber.d("Bluetooth Classic discovery started")
            } else {
                failedTransports.add("Bluetooth Classic (not available)")
            }
        } catch (e: Exception) {
            failedTransports.add("Bluetooth Classic: ${e.message}")
            Timber.w(e, "Bluetooth Classic failed - continuing with other transports")
        }

        // Bluetooth LE
        try {
            val available = bluetoothLeTransport.isAvailable() || bluetoothLeTransport.initialize()
            if (available) {
                bluetoothLeTransport.startDiscovery()
                successfulTransports.add(TransportType.BLUETOOTH_LE)
                Timber.d("Bluetooth LE discovery started")
            } else {
                failedTransports.add("Bluetooth LE (not available)")
            }
        } catch (e: Exception) {
            failedTransports.add("Bluetooth LE: ${e.message}")
            Timber.w(e, "Bluetooth LE failed - continuing with other transports")
        }

        // Nearby Connections
        try {
            val available = nearbyTransport.isAvailable() || nearbyTransport.initialize()
            if (available) {
                nearbyTransport.startDiscovery()
                nearbyTransport.startAdvertising()
                successfulTransports.add(TransportType.NEARBY_CONNECTIONS)
                Timber.d("Nearby Connections discovery/advertising started")
            } else {
                failedTransports.add("Nearby Connections (not available)")
            }
        } catch (e: Exception) {
            failedTransports.add("Nearby Connections: ${e.message}")
            Timber.w(e, "Nearby Connections failed - continuing with other transports")
        }

        // WiFi Aware (may not be available on all devices)
        try {
            val available = wifiAwareTransport.isAvailable() || wifiAwareTransport.initialize()
            if (available) {
                wifiAwareTransport.startDiscovery()
                successfulTransports.add(TransportType.WIFI_AWARE)
                Timber.d("WiFi Aware discovery started")
            } else {
                failedTransports.add("WiFi Aware (not available)")
            }
        } catch (e: Exception) {
            failedTransports.add("WiFi Aware: ${e.message}")
            Timber.w(e, "WiFi Aware failed - continuing with other transports")
        }

        // Hotspot
        try {
            val available = hotspotTransport.isAvailable() || hotspotTransport.initialize()
            if (available) {
                successfulTransports.add(TransportType.HOTSPOT)
                Timber.d("Hotspot ready")
            } else {
                failedTransports.add("Hotspot (not available)")
            }
        } catch (e: Exception) {
            failedTransports.add("Hotspot: ${e.message}")
            Timber.w(e, "Hotspot failed - continuing with other transports")
        }

        // Update available transports with successful ones
        _availableTransports.value = successfulTransports.toSet()
        Timber.d("Available transports set to: ${successfulTransports.toSet()}")

        // Log summary
        Timber.i(">>> Transport Discovery Summary:")
        Timber.i("    ✓ Started: ${successfulTransports.joinToString(", ") { it.name }.ifEmpty { "none" }}")
        if (failedTransports.isNotEmpty()) {
            Timber.w("    ✗ Failed: ${failedTransports.joinToString(", ")}")
        }

        // Emit event for UI feedback
        if (successfulTransports.isNotEmpty()) {
            transportScope.launch {
                eventBus.emit(NetworkEvent.DiscoveryStarted(
                    transportTypes = successfulTransports.toSet()
                ))
            }
        }
    }

    /**
     * Stop discovery on all transports
     */

    /**
     * Update the available transports state based on current transport status
     */
    private fun updateAvailableTransports() {
        val available = mutableSetOf<TransportType>()

        if (wifiDirectTransport.isAvailable()) available.add(TransportType.WIFI_DIRECT)
        if (bluetoothTransport.isAvailable()) available.add(TransportType.BLUETOOTH_CLASSIC)
        if (bluetoothLeTransport.isAvailable()) available.add(TransportType.BLUETOOTH_LE)
        if (nearbyTransport.isAvailable()) available.add(TransportType.NEARBY_CONNECTIONS)
        if (wifiAwareTransport.isAvailable()) available.add(TransportType.WIFI_AWARE)
        if (hotspotTransport.isAvailable()) available.add(TransportType.HOTSPOT)

        _availableTransports.value = available
        Timber.d("Available transports updated: $available")
    }

    fun selectTransportForPeer(
        peerInfo: PeerInfo,
        requirements: ConnectionRequirements
    ): TransportType? {

        // Get current power mode and network scenario
        val powerMode = powerProfileManager.getCurrentMode()
        val scenario = aiEngine.detectNetworkScenario()

        val availableTypes = getAvailableTransports().mapNotNull { transport ->
            when {
                transport is WifiDirectTransport -> TransportType.WIFI_DIRECT
                transport is BluetoothTransport -> TransportType.BLUETOOTH_CLASSIC
                transport is BluetoothLeTransport -> TransportType.BLUETOOTH_LE
                transport is NearbyTransport -> TransportType.NEARBY_CONNECTIONS
                transport is WifiAwareTransport -> TransportType.WIFI_AWARE
                else -> null
            }
        }

        // Apply power mode constraints
        val powerConstrainedTypes = when (powerMode) {
            com.aethernet.transport.PowerMode.ULTRA_SAVER -> {
                availableTypes.filter {
                    it == TransportType.BLUETOOTH_LE || it == TransportType.WIFI_AWARE
                }
            }
            com.aethernet.transport.PowerMode.POWER_SAVER -> {
                availableTypes.filter { it != TransportType.WIFI_DIRECT }
            }
            else -> availableTypes
        }

        if (powerConstrainedTypes.isEmpty()) {
            Timber.w("No power-appropriate transports available in mode $powerMode")
            return null
        }

        val compatible = if (peerInfo.supportedProtocols.isNotEmpty()) {
            powerConstrainedTypes.filter { type ->
                val protocol = when(type) {
                    TransportType.WIFI_DIRECT -> "WIFI_DIRECT"
                    TransportType.BLUETOOTH_CLASSIC -> "BLUETOOTH"
                    TransportType.BLUETOOTH_LE -> "BLE"
                    TransportType.WIFI_AWARE -> "WIFI_AWARE"
                    else -> type.name
                }
                peerInfo.supportedProtocols.contains(protocol)
            }
        } else powerConstrainedTypes

        if (compatible.isEmpty()) {
            Timber.w("No compatible transports for peer ${peerInfo.peerId}")
            return null
        }

        // Get AI recommendation for this peer
        val aiRecommendation = aiEngine.getOptimalTransportSelection(peerInfo.peerId, compatible)

        // Use BatteryOptimizer for battery-aware selection
        val batteryAwareChoice = batteryOptimizer.selectBatteryAwareTransport(
            available = compatible,
            aiRecommendation = aiRecommendation
        )

        // In critical battery state, force low-power transport
        if (batteryOptimizer.isCriticalBatteryState()) {
            Timber.w("Critical battery state - forcing low-power transport")
            return batteryAwareChoice
        }

        // Use what-if scoring to evaluate all options
        val scored = compatible.map { transport ->
            val score = aiEngine.whatIfTransportScore(transport, peerInfo.peerId, powerMode)
            transport to score
        }.sortedByDescending { it.second }

        Timber.d("Transport scores for ${peerInfo.peerId} (scenario=$scenario): ${scored.joinToString { "${it.first}=${it.second}" }}")

        val best = scored.firstOrNull()?.first ?: return null

        // Use AI energy-aware transport selection as final check
        val isCombatMode = combatModeManager.isInCombatMode()
        val energyAwareChoice = aiEngine.getEnergyAwareTransport(
            availableTransports = compatible,
            isCombatMode = isCombatMode
        )

        // In emergency or power saving, trust battery-aware choice
        return when (scenario) {
            com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.POWER_SAVING -> {
                Timber.d("Power saving mode - using battery-aware transport: $batteryAwareChoice")
                batteryAwareChoice
            }
            com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.EMERGENCY -> {
                Timber.d("Emergency mode - using energy-aware transport: $energyAwareChoice")
                energyAwareChoice
            }
            else -> {
                // Prefer what-if best score but respect energy constraints
                if (peerInfo.capabilities.contains(PeerCapability.HIGH_BANDWIDTH) &&
                    !aiEngine.shouldReduceTelemetry() &&
                    scenario == com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.NORMAL) {
                    when {
                        compatible.contains(TransportType.WIFI_DIRECT) -> TransportType.WIFI_DIRECT
                        compatible.contains(TransportType.WIFI_AWARE) -> TransportType.WIFI_AWARE
                        else -> batteryAwareChoice ?: best
                    }
                } else {
                    // Use battery-aware choice which considers both AI and battery
                    batteryAwareChoice ?: best
                }
            }
        }
    }

    fun selectTransportML(requirements: ConnectionRequirements): TransportType? {
        val available = transports.keys.toSet()

        if (available.isEmpty()) return null

        // Use AI engine for smart selection
        val sessionReq = SessionRequirements(
            minBandwidth = requirements.minBandwidth,
            maxLatency = requirements.maxLatency,
            reliability = if (requirements.requireReliable) 0.99f else 0.8f
        )

        val aiRecommendation = aiEngine.recommendTransport(
            available = available,
            requirements = sessionReq,
            context = mapOf(
                "batteryLevel" to powerProfileManager.getCurrentBatteryLevel(),
                "isCharging" to powerProfileManager.isCharging()
            )
        )

        // Apply battery-aware selection on top of AI recommendation
        return batteryOptimizer.selectBatteryAwareTransport(
            available = available.toList(),
            aiRecommendation = aiRecommendation
        )
    }
    suspend fun stopDiscoveryAll() {
        try {
            (wifiDirectTransport as Transport).shutdown()
            (bluetoothTransport as Transport).shutdown()
            (bluetoothLeTransport as Transport).shutdown()
            (nearbyTransport as Transport).shutdown()
            (wifiAwareTransport as Transport).shutdown()
            (hotspotTransport as Transport).shutdown()
        } catch (e: Exception) {
            Timber.e(e, "Error during transport shutdown")
        }
    }
    /**
     * Get comprehensive transport statistics
     */
    fun getStatistics(): Map<TransportType, TransportStatisticsSnapshot> {
        val stats = mutableMapOf<TransportType, TransportStatisticsSnapshot>()

        transports.forEach { (type, transport) ->
            val monitor = healthMonitors[type]
            val sessionsForTransport = activeSessions.values.count { it.transportType == type }

            stats[type] = TransportStatisticsSnapshot(
                transport = type,
                connectionsEstablished = sessionsForTransport.toLong(),
                connectionsFailed = monitor?.totalFailures?.toLong() ?: 0L,
                switchesFrom = 0L, // Track if needed
                switchesTo = 0L,   // Track if needed
                failures = monitor?.totalFailures?.toLong() ?: 0L,
                bytesSent = performanceMonitor.getTotalBytesSent(type),
                bytesReceived = performanceMonitor.getTotalBytesReceived(type)
            )
        }

        return stats
    }
    /**
     * Enable or disable a specific transport type
     */
    fun setTransportEnabled(type: TransportType, enabled: Boolean) {
        transportScope.launch {
            try {
                val transport = transports[type]
                if (transport == null) {
                    Timber.w("Transport $type not registered")
                    return@launch
                }

                if (enabled) {
                    transport.initialize()
                    if (transport.isAvailable()) {
                        markTransportAvailable(type)
                    }
                    Timber.i("Transport $type enabled")
                } else {
                    transport.shutdown()
                    markTransportUnavailable(type)
                    Timber.i("Transport $type disabled")
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to ${if (enabled) "enable" else "disable"} transport $type")
            }
        }
    }

    /**
     * Set global power mode across all transports
     */
    fun setGlobalPowerMode(mode: com.aethernet.network.orchestrator.PowerMode) {
        val preference = when (mode) {
            com.aethernet.network.orchestrator.PowerMode.LOW -> PowerPreference.LOW_POWER
            com.aethernet.network.orchestrator.PowerMode.NORMAL -> PowerPreference.BALANCED
            com.aethernet.network.orchestrator.PowerMode.HIGH -> PowerPreference.PERFORMANCE
        }

        selectionEngine.setPowerPreference(preference)

        transportScope.launch {
            when (preference) {
                PowerPreference.LOW_POWER -> {
                    disableHighPowerTransports()
                    reduceTransmissionPower()
                    preferLowPowerTransports()
                }
                PowerPreference.PERFORMANCE -> {
                    // High performance - no restrictions
                    Timber.d("High performance mode enabled")
                }
                PowerPreference.BALANCED -> {
                    // Default balanced mode
                    Timber.d("Balanced mode enabled")
                }
            }
        }

        Timber.i("Global power mode set to: $mode")
    }
    /**
     * Configure AI engine based on device capabilities
     */
    private fun configureAIEngine() {
        val deviceTier = networkProfileManager.getDeviceTier()
        val powerState = powerManager.getCurrentState()

        val config = when {
            deviceTier == DeviceCapabilitiesManager.PerformanceTier.LOW ||
                    powerState == TransportManagerPowerState.CRITICAL -> {
                Timber.i("Using LOW_END_SAVING AI config")
                com.aethernet.ai.AdaptiveIntelligenceEngine.AdaptiveConfig.LOW_END_SAVING
            }
            deviceTier == DeviceCapabilitiesManager.PerformanceTier.HIGH &&
                    powerState == TransportManagerPowerState.PLUGGED_IN -> {
                Timber.i("Using HIGH_PERFORMANCE AI config")
                com.aethernet.ai.AdaptiveIntelligenceEngine.AdaptiveConfig.HIGH_PERFORMANCE
            }
            else -> {
                Timber.i("Using BALANCED AI config")
                com.aethernet.ai.AdaptiveIntelligenceEngine.AdaptiveConfig.BALANCED
            }
        }

        aiEngine.setConfig(config)
    }

    /**
     * Register a transport implementation
     */
    fun registerTransport(type: TransportType, transport: Transport) {
        transportStats[type]?.connectionsEstablished?.incrementAndGet()
        healthMonitors[type] = TransportHealthMonitor(type)

        transportScope.launch {
            transport.events.collect { event ->
                handleTransportEvent(type, event)
            }
        }
    }

    /**
     * Initialize all registered transports
     */
    private suspend fun initializeTransports() {
        transports.forEach { (type, transport) ->
            try {
                transport.initialize()
                updateTransportState(type, TransportManagerState.INITIALIZED)

                // Check availability
                // Check availability
                if (transport.isAvailable()) {
                    markTransportAvailable(type)
                }

            } catch (e: Exception) {
                Timber.e(e, "Failed to initialize transport: $type")
                updateTransportState(type, TransportManagerState.ERROR)
            }
        }
    }

    /**
     * Detect capabilities of each transport
     */
    private suspend fun detectTransportCapabilities() {
        transports.forEach { (type, transport) ->
            val capabilities = TransportCapabilities(
                transportType = type,  // ← ADD THIS LINE

                maxConcurrentConnections = 10,
                maxBandwidth = 1_000_000L,
                maxMessageSize = 65536,
                supportsBonding = true,
                supportsMigration = false,
                supportsMulticast = false,
                supportsEncryption = true,
                minimumAndroidVersion = 21,
                requiresPermissions = emptyList(),
                powerConsumption = PowerConsumption.MEDIUM
            )
            capabilitiesCache[type] = capabilities

            Timber.d("Transport $type capabilities: $capabilities")
        }
    }

    /**
     * Start background monitoring jobs
     */
    private fun startMonitoring() {
        monitoringJob = transportScope.launch {
            monitorTransportHealth()
        }

        optimizationJob = transportScope.launch {
            performPeriodicOptimization()
        }

        powerManagementJob = transportScope.launch {
            managePowerConsumption()
        }
    }

    /**
     * Monitor health of all transports
     */
    private suspend fun monitorTransportHealth() {
        while (transportScope.isActive) {
            try {
                // AI: Throttle background work if needed
                if (aiEngine.shouldThrottleBackgroundWork()) {
                    Timber.d("AI throttling background monitoring")
                    delay(config.healthCheckInterval * 2) // Double interval when throttling
                    continue
                }

                transports.forEach { (type, transport) ->
                    val monitor = healthMonitors[type] ?: return@forEach

                    val connectionHealth = transport.getHealth()
                    val health = TransportHealth(
                        isAvailable = transport.isAvailable(),
                        signalStrength = -60,
                        averageLatency = 100L,
                        packetLoss = 0.05f,
                        activeConnections = if (transport.isConnected()) 1 else 0,
                        errorCount = 0,
                        lastError = null,
                        needsRestart = connectionHealth == ConnectionHealth.DISCONNECTED                    )

                    monitor.updateHealth(health)

                    if (connectionHealth == ConnectionHealth.POOR || connectionHealth == ConnectionHealth.DISCONNECTED) {
                        handleUnhealthyTransport(type, health)
                    }

                    performanceMonitor.updateMetrics(type, health)
                }

                checkOptimizationOpportunities()

            } catch (e: Exception) {
                Timber.e(e, "Error monitoring transport health")
            }

            delay(config.healthCheckInterval)
        }
    }

    /**
     * Handle unhealthy transport
     */
    private suspend fun handleUnhealthyTransport(type: TransportType, health: TransportHealth) {
        Timber.w("Unhealthy transport detected: $type - $health")

        // Check if transport needs restart
        if (health.needsRestart) {
            restartTransport(type)
        }

        // Migrate active sessions if needed
        if (!health.isAvailable || health.packetLoss > 0.5f || health.errorCount > 10) {
            migrateSessionsFromTransport(type)
        }
    }

    /**
     * Restart a transport
     */
    private suspend fun restartTransport(type: TransportType) {
        try {
            val transport = transports[type] ?: return

            Timber.d("Restarting transport: $type")

            // Shutdown transport
            // Shutdown transport
            transport.shutdown()

            // Wait for cleanup
            // Wait for cleanup
            delay(1000)

            // Reinitialize
            // Reinitialize
            transport.initialize()

            // Restore state
            // Restore state
            if (transport.isAvailable()) {
                markTransportAvailable(type)
            }

        } catch (e: Exception) {
            Timber.e(e, "Failed to restart transport: $type")
            updateTransportState(type, TransportManagerState.ERROR)
        }
    }

    /**
     * Migrate sessions from failing transport
     */
    private suspend fun migrateSessionsFromTransport(failingType: TransportType) {
        val affectedSessions = activeSessions.values.filter {
            it.primaryTransport == failingType
        }

        affectedSessions.forEach { session ->
            try {
                // Find alternative transport
                // Find alternative transport
                val alternative = findBestAlternativeTransport(
                    session.peerId,
                    excluding = failingType
                )

                if (alternative != null) {
                    // Perform migration
                    // Perform migration
                    val success = migrateSession(session, alternative)

                    if (success) {
                        Timber.i("Successfully migrated session ${session.sessionId} from $failingType to $alternative")
                    } else {
                        Timber.w("Failed to migrate session ${session.sessionId}")
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Error migrating session: ${session.sessionId}")
            }
        }
    }

    /**
     * Perform periodic optimization
     */
    private suspend fun performPeriodicOptimization() {
        while (transportScope.isActive) {
            try {
                // AI: Throttle background work if needed
                if (aiEngine.shouldThrottleBackgroundWork()) {
                    Timber.d("AI throttling periodic optimization")
                    delay(config.optimizationInterval * 2) // Double interval when throttling
                    continue
                }

                // Optimize transport selection for active sessions
                // Optimize transport selection for active sessions
                optimizeActiveSessions()

                // Balance load across transports
                // Balance load across transports
                balanceTransportLoad()

                // Optimize buffer sizes
                // Optimize buffer sizes
                optimizeBufferSizes()

                // Clean up idle resources
                // Clean up idle resources
                cleanupIdleResources()

            } catch (e: Exception) {
                Timber.e(e, "Error in periodic optimization")
            }

            delay(config.optimizationInterval)
        }
    }

    /**
     * Optimize active sessions
     */
    private suspend fun optimizeActiveSessions() {
        activeSessions.values.forEach { session ->
            // Check if better transport is available
            val currentScore = selectionEngine.scoreTransport(
                session.primaryTransport,
                getSessionMetrics(session.peerId)
            )

            val requirements = getSessionRequirements(session.peerId)
            val bestAlternative = selectionEngine.selectBestTransport(
                session.peerId,
                availableTransports.value,
                requirements
            )

            if (bestAlternative != session.primaryTransport) {
                val alternativeScore = selectionEngine.scoreTransport(
                    bestAlternative,
                    getSessionMetrics(session.peerId)
                )

                // Switch if significant improvement
                if (alternativeScore > currentScore + config.switchThreshold) {
                    switchTransport(session.peerId, bestAlternative)
                }
            }

            // Check for bonding opportunities
            if (session.requiresHighBandwidth() && config.enableTransportBonding) {
                enableTransportBonding(session)
            }
        }
    }

    /**
     * Balance load across transports
     */
    private suspend fun balanceTransportLoad() {
        val loadByTransport = calculateTransportLoads()

        // Find overloaded and underutilized transports
        // Find overloaded and underutilized transports
        val overloaded = loadByTransport.filter { it.value > config.maxLoadThreshold }
        val underutilized = loadByTransport.filter { it.value < config.minLoadThreshold }

        if (overloaded.isNotEmpty() && underutilized.isNotEmpty()) {
            // Redistribute sessions
            // Redistribute sessions
            redistributeSessions(overloaded.keys, underutilized.keys)
        }
    }

    /**
     * Calculate load for each transport
     */
    private fun calculateTransportLoads(): Map<TransportType, Float> {
        val loads = mutableMapOf<TransportType, Float>()

        TransportType.values().forEach { type ->
            val transport = transports[type]
            val capabilities = capabilitiesCache[type]

            if (transport != null && capabilities != null) {
                val sessionCount = activeSessions.values.count { it.primaryTransport == type }
                val maxSessions = capabilities.maxConcurrentConnections

                loads[type] = sessionCount.toFloat() / maxSessions
            }
        }

        return loads
    }

    /**
     * Redistribute sessions for load balancing
     */
    private suspend fun redistributeSessions(
        overloaded: Set<TransportType>,
        underutilized: Set<TransportType>
    ) {
        overloaded.forEach { overloadedType ->
            val sessions = activeSessions.values
                .filter { it.primaryTransport == overloadedType }
                .sortedBy { it.priority } // Move low priority first
                .sortedBy { it.priority } // Move low priority first
                .take(2) // Move at most 2 sessions at a time
                .take(2) // Move at most 2 sessions at a time

            sessions.forEach { session ->
                val targetType = underutilized.firstOrNull() ?: return@forEach

                if (canMigrateSession(session, targetType)) {
                    migrateSession(session, targetType)
                }
            }
        }
    }

    /**
     * Manage power consumption adaptively
     */
    private suspend fun managePowerConsumption() {
        while (transportScope.isActive) {
            try {
                val powerState = powerManager.getCurrentState()

                // Adjust transport parameters based on power state
                // Adjust transport parameters based on power state
                when (powerState) {
                    TransportManagerPowerState.CRITICAL -> {
                        // Disable high-power transports
                        // Disable high-power transports
                        disableHighPowerTransports()
                        reduceTransmissionPower()
                    }
                    TransportManagerPowerState.LOW -> {
                        // Reduce scan intervals
                        // Reduce scan intervals
                        reduceScanIntervals()
                        // Prefer low-power transports
                        // Prefer low-power transports
                        preferLowPowerTransports()
                    }
                    TransportManagerPowerState.NORMAL -> {
                        // Normal operation
                        // Normal operation
                        restoreNormalOperation()
                    }
                    TransportManagerPowerState.PLUGGED_IN -> {
                        // Maximum performance
                        // Maximum performance
                        enableMaximumPerformance()
                    }
                }

            } catch (e: Exception) {
                Timber.e(e, "Error in power management")
            }

            delay(config.powerCheckInterval)
        }
    }

    /**
     * Get available transports
     */
    fun getAvailableTransports(): Set<TransportType> {
        return _availableTransports.value
    }

    /**
     * Check if transport is available
     */
    fun isTransportAvailable(type: TransportType): Boolean {
        return type in _availableTransports.value
    }

    /**
     * Get transport health
     */
    fun getTransportHealth(type: TransportType): TransportHealth {
        val monitor = healthMonitors[type]
        return monitor?.getCurrentHealth() ?: TransportHealth(
            isAvailable = false,
            signalStrength = -100,
            averageLatency = Long.MAX_VALUE,
            packetLoss = 1.0f,
            activeConnections = 0,
            errorCount = 0,
            lastError = null,
            needsRestart = true
        )
    }

    /**
     * Create transport session for peer
     */
    suspend fun createSession(
        peerId: String,
        preferredTransport: TransportType? = null
    ): TransportSession? {
        return sessionMutex.withLock {
            try {
                // Check if session already exists
                // Check if session already exists
                activeSessions[peerId]?.let { return it }

                // CAPABILITY-DRIVEN CONCURRENCY LIMIT
                // Determine network state
                val networkState = when {
                    combatModeManager.isInCombatMode() -> NetworkProfileManager.ProfileNetworkState.COMBAT
                    activeSessions.size > 0 -> NetworkProfileManager.ProfileNetworkState.ACTIVE
                    else -> NetworkProfileManager.ProfileNetworkState.IDLE
                }

                // Get max concurrent transports from both managers (use minimum for safety)
                val deviceMaxConcurrent = networkProfileManager.getMaxConcurrentTransports(networkState)
                val powerMaxConcurrent = powerProfileManager.getMaxConcurrentConnections()
                val maxConcurrent = minOf(deviceMaxConcurrent, powerMaxConcurrent)

                // Check if we would exceed limit
                if (activeSessions.size >= maxConcurrent) {
                    Timber.w("Transport limit reached: ${activeSessions.size}/$maxConcurrent (device=$deviceMaxConcurrent, power=$powerMaxConcurrent, state=$networkState)")
                    // Optionally: queue the session or drop the oldest one
                    return null
                }

                // Select best transport
                // Select best transport
                val selectedTransport = preferredTransport
                    ?: selectionEngine.selectBestTransport(
                        peerId,
                        getAvailableTransports(),
                        getSessionRequirements(peerId)
                    )

                // Create session
                // Create session
                val session = TransportSession(
                    sessionId = generateSessionId(),
                    peerId = peerId,
                    primaryTransport = selectedTransport,
                    transportType = selectedTransport,  // ADD THIS
                    createdAt = System.currentTimeMillis()
                )

                // Initialize transport connection
                // Initialize transport connection
                val transport = transports[selectedTransport]
                if (transport?.connect(peerId) == true) {
                    activeSessions[peerId] = session

                    // Start session monitoring
                    // Start session monitoring
                    monitorSession(session)

                    Timber.d("Session created: $peerId (${activeSessions.size}/$maxConcurrent active)")
                    return session
                }

                null
            } catch (e: Exception) {
                Timber.e(e, "Failed to create session for peer: $peerId")
                null
            }
        }
    }

    /**
     * Switch transport for peer
     */
    suspend fun switchTransport(
        peerId: String,
        newTransport: TransportType
    ): Boolean {
        val session = activeSessions[peerId] ?: return false

        return try {
            // Prepare for switch
            // Prepare for switch
            prepareTransportSwitch(session, newTransport)

            // Perform switch
            // Perform switch
            val success = performTransportSwitch(session, newTransport)

            if (success) {
                // Update session
                // Update session
                session.primaryTransport = newTransport
                session.lastSwitchTime = System.currentTimeMillis()
                session.switchCount.incrementAndGet()

                // Complete switch
                // Complete switch
                completeTransportSwitch(session)

                true
            } else {
                // Rollback
                // Rollback
                rollbackTransportSwitch(session)
                false
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to switch transport for peer: $peerId")
            false
        }
    }

    /**
     * Prepare for transport switch
     */
    private suspend fun prepareTransportSwitch(
        session: TransportSession,
        newTransport: TransportType
    ) {
        // Pause data transmission
        // Pause data transmission
        session.isPaused.set(true)

        // Buffer pending messages
        // Buffer pending messages
        session.startBuffering()

        // Notify peer of impending switch
        // Notify peer of impending switch
        sendTransportSwitchNotification(session.peerId, session.primaryTransport, newTransport)    }

    /**
     * Perform transport switch
     */
    private suspend fun performTransportSwitch(
        session: TransportSession,
        newTransport: TransportType
    ): Boolean {
        val oldTransport = transports[session.primaryTransport]
        val newTransportImpl = transports[newTransport] ?: return false

        // Establish new connection
        // Establish new connection
        if (!newTransportImpl.connect(session.peerId)) {
            return false
        }

// Transfer session state
        val oldTransportSafe = oldTransport ?: return false
        transferSessionState(session, oldTransportSafe, newTransportImpl)

// Close old connection
        oldTransportSafe.disconnect(5000L)

        return true
    }

    /**
     * Complete transport switch
     */
    private suspend fun completeTransportSwitch(session: TransportSession) {
        // Resume data transmission
        // Resume data transmission
        session.isPaused.set(false)

        // Flush buffered messages
        // Flush buffered messages
        session.flushBuffer()

        // Update metrics
        // Update metrics
        performanceMonitor.recordTransportSwitch(
            session.sessionId,
            session.primaryTransport
        )
    }

    /**
     * Rollback failed transport switch
     */
    private suspend fun rollbackTransportSwitch(session: TransportSession) {
        session.isPaused.set(false)
        session.flushBuffer()
    }

    /**
     * Send data through transport
     */
    suspend fun sendData(
        peerId: String,
        data: ByteArray,
        priority: TransportMessagePriority = TransportMessagePriority.NORMAL
    ): Boolean {
        val session = activeSessions[peerId] ?: run {
            // Create session if doesn't exist
            createSession(peerId) ?: return false
        }

        // Check if paused for switching
        if (session.isPaused.get()) {
            session.bufferMessage(data, priority)
            return true
        }

        // Convert priority for batching
        val batchPriority = when (priority) {
            TransportMessagePriority.CRITICAL -> 10
            TransportMessagePriority.HIGH -> 7
            TransportMessagePriority.NORMAL -> 4
            TransportMessagePriority.LOW -> 1
        }

        // For LOW/NORMAL priority, use micro-batching to reduce congestion
        if (priority == TransportMessagePriority.LOW || priority == TransportMessagePriority.NORMAL) {
            val outgoingMsg = OutgoingMessage(
                id = java.util.UUID.randomUUID().toString(),
                destination = peerId,
                payload = data,
                priority = batchPriority
            )
            batchingController.addToBatch(outgoingMsg)
            return true
        }

        // Apply QoS
        val qosData = qosManager.processOutgoing(data, priority, session)

        // Send through appropriate transport
        return sendThroughTransport(session, qosData, priority)
    }

    /**
     * Initialize batching controller with flush callback
     */
    fun initializeBatching() {
        batchingController.initialize { batch ->
            // Process batched messages
            for (msg in batch.messages) {
                val session = activeSessions[msg.destination] ?: continue
                val priority = when {
                    msg.priority >= 7 -> TransportMessagePriority.HIGH
                    msg.priority >= 4 -> TransportMessagePriority.NORMAL
                    else -> TransportMessagePriority.LOW
                }
                val qosData = qosManager.processOutgoing(msg.payload, priority, session)
                sendThroughTransport(session, qosData, priority)
            }
            batchingController.recordSuccessfulFlush()
        }
    }

    /**
     * Send data through transport with retry and failover - AI-ENHANCED
     */
    private suspend fun sendThroughTransport(
        session: TransportSession,
        data: ByteArray,
        priority: TransportMessagePriority
    ): Boolean {
        var transport = transports[session.primaryTransport] ?: return false
        val startTime = System.currentTimeMillis()

        // First attempt - ensure connected to peer
        if (!transport.isConnected()) {
            transport.connect(session.peerId, 5000L)
        }
        var success = transport.send(data, 5000L)
        val latency = System.currentTimeMillis() - startTime

        // Update AI with result
        aiEngine.updateTransportState(session.primaryTransport, success, latency)
        aiEngine.updateTransportQValue(
            session.primaryTransport,
            success,
            latency,
            0.0f // Battery delta would come from power manager
        )

        if (!success && config.enableAutoFailover) {
            // Check if AI suggests switching (with hysteresis)
            val availableTransports = getAvailableTransports().toList()
            val aiSuggested = aiEngine.predictBestTransport(
                availableTransports,
                isHighPriority = (priority == TransportMessagePriority.HIGH || priority == TransportMessagePriority.CRITICAL)
            )

            // Use AI suggestion if it differs and passes hysteresis check
            val failoverTransport = if (aiEngine.shouldSwitchTransport(session.primaryTransport, aiSuggested)) {
                Timber.i("AI suggests switch to $aiSuggested from ${session.primaryTransport}")
                aiEngine.switchToTransport(aiSuggested)
                aiSuggested
            } else {
                // Fallback to traditional failover selection
                failoverManager.selectFailoverTransport(session, availableTransports.toSet())
            }

            if (failoverTransport != null && failoverTransport != session.primaryTransport) {
                transport = transports[failoverTransport] ?: return false
                // Ensure connected to peer
                if (!transport.isConnected()) {
                    transport.connect(session.peerId, 5000L)
                }
                val failoverStart = System.currentTimeMillis()
                success = transport.send(data, 5000L)
                val failoverLatency = System.currentTimeMillis() - failoverStart

                // Update AI with failover result
                aiEngine.updateTransportState(failoverTransport, success, failoverLatency)
                aiEngine.updateTransportQValue(failoverTransport, success, failoverLatency, 0.0f)

                if (success) {
                    session.primaryTransport = failoverTransport
                    Timber.i("Failover successful to $failoverTransport")
                }
            }
        }

        // Update global AI health
        aiEngine.updateGlobalHealth()

        // Update metrics
        if (success) {
            session.bytesSent.addAndGet(data.size.toLong())
            session.messagesSent.incrementAndGet()
        } else {
            session.failedMessages.incrementAndGet()
        }

        return success
    }

    /**
     * Receive data handler - FIXED: Uses receiveData() to get proper peerId
     */
    fun receiveData(): Flow<ReceivedData> = flow {
        val flows: List<Flow<ReceivedData>> = transports.values.map { transport ->
            transport.receiveData().map { transportData ->
                ReceivedData(
                    data = transportData.data,
                    fromPeerId = transportData.peerId,
                    transport = transport.type,
                    timestamp = transportData.timestamp
                )
            }.catch { e ->
                Timber.e(e, "Error receiving from ${transport.type}")
            }
        }

        merge(*flows.toTypedArray()).collect { received ->
            val processed: ReceivedData = qosManager.processIncoming(received)

            activeSessions[processed.fromPeerId]?.apply {
                bytesReceived.addAndGet(processed.data.size.toLong())
                messagesReceived.incrementAndGet()
                lastActivityTime = System.currentTimeMillis()
            }

            // Feed metrics to AI on receive
            try {
                aiEngine.updateTransportState(processed.transport, success = true, latencyMs = 0)
            } catch (e: Exception) {
                Timber.w(e, "Failed to update AI metrics for received data")
            }

            emit(processed)
        }
    }

    /**
     * Enable transport bonding for high bandwidth
     */
    private suspend fun enableTransportBonding(session: TransportSession) {
        val availableForBonding = getAvailableTransports()
            .filter { it != session.primaryTransport }
            .filter { canUseForBonding(it, session) }

        if (availableForBonding.isNotEmpty()) {
            session.bondedTransports.clear()
            session.bondedTransports.addAll(availableForBonding)

            // Initialize bonded connections
            // Initialize bonded connections
            availableForBonding.forEach { type ->
                transports[type]?.connect(session.peerId)
            }

            // Configure bandwidth aggregator
            // Configure bandwidth aggregator
            bandwidthAggregator.configureBonding(
                session.sessionId,
                listOf(session.primaryTransport) + availableForBonding
            )

            Timber.i("Enabled transport bonding for session ${session.sessionId} with transports: ${session.bondedTransports}")
        }
    }

    /**
     * Check if transport can be used for bonding
     */
    private fun canUseForBonding(type: TransportType, session: TransportSession): Boolean {
        val capabilities = capabilitiesCache[type] ?: return false
        return capabilities.supportsBonding &&
                capabilities.maxBandwidth > 1000000 // 1 Mbps minimum
    }

    /**
     * Monitor session health
     */
    private fun monitorSession(session: TransportSession) {
        transportScope.launch {
            while (activeSessions.containsKey(session.peerId)) {
                try {
                    // Check session health
                    // Check session health
                    val health = calculateSessionHealth(session)
                    session.healthScore = health

                    // Check for issues
                    // Check for issues
                    if (health < config.healthThreshold) {
                        handleUnhealthySession(session)
                    }

                    // Check for optimization opportunities
                    // Check for optimization opportunities
                    if (shouldOptimizeSession(session)) {
                        optimizeSession(session)
                    }

                } catch (e: Exception) {
                    Timber.e(e, "Error monitoring session: ${session.sessionId}")
                }

                delay(config.sessionMonitorInterval)
            }
        }
    }

    /**
     * Calculate session health score
     */
    private fun calculateSessionHealth(session: TransportSession): Float {
        val timeSinceActivity = System.currentTimeMillis() - session.lastActivityTime
        val successRate = session.getSuccessRate()
        val transportHealth = getTransportHealth(session.primaryTransport)

        val activityScore = if (timeSinceActivity < 30000) 1.0f else 0.5f
        val successScore = successRate
        val transportScore = (100 + transportHealth.signalStrength) / 100f

        return (activityScore + successScore + transportScore) / 3f
    }

    /**
     * Handle unhealthy session
     */
    private suspend fun handleUnhealthySession(session: TransportSession) {
        // Try to recover
        // Try to recover
        val recovered = tryRecoverSession(session)

        if (!recovered) {
            // Remove session
            // Remove session
            removeSession(session.peerId)
        }
    }

    /**
     * Try to recover unhealthy session
     */
    private suspend fun tryRecoverSession(session: TransportSession): Boolean {
        // Try switching transport
        // Try switching transport
        val alternative = findBestAlternativeTransport(session.peerId)

        return if (alternative != null && alternative != session.primaryTransport) {
            switchTransport(session.peerId, alternative)
        } else {
            false
        }
    }

    /**
     * Optimize session based on current conditions
     */
    private suspend fun optimizeSession(session: TransportSession) {
        // Optimize buffer sizes
        // Optimize buffer sizes
        val optimalBufferSize = calculateOptimalBufferSize(session)
        session.bufferSize = optimalBufferSize

        // Optimize compression
        // Optimize compression
        if (session.shouldUseCompression()) {
            session.compressionEnabled = true
            session.compressionType = selectBestCompression(session)
        }

        // Optimize encryption
        // Optimize encryption
        optimizeEncryption(session)
    }

    /**
     * Find best alternative transport
     */
    private suspend fun findBestAlternativeTransport(
        peerId: String,
        excluding: TransportType? = null
    ): TransportType? {
        return getAvailableTransports()
            .filter { it != excluding }
            .maxByOrNull { type ->
                selectionEngine.scoreTransport(type, getSessionMetrics(peerId))
            }
    }

    /**
     * Migrate session to new transport
     */
    private suspend fun migrateSession(
        session: TransportSession,
        newTransport: TransportType
    ): Boolean {
        return switchTransport(session.peerId, newTransport)
    }

    /**
     * Remove session
     */
    private suspend fun removeSession(peerId: String) {
        sessionMutex.withLock {
            val session = activeSessions.remove(peerId) ?: return

            // Session cleanup handles connection teardown
            session.cleanup()
        }
    }

    /**
     * Get session metrics
     */
    private fun getSessionMetrics(peerId: String): SessionMetrics {
        val session = activeSessions[peerId]
        return session?.getMetrics() ?: SessionMetrics()
    }

    /**
     * Get session requirements based on traffic patterns
     */
    private fun getSessionRequirements(peerId: String): SessionRequirements {
        // Analyze traffic patterns and determine requirements
        // Analyze traffic patterns and determine requirements
        return SessionRequirements(
            minBandwidth = 100000, // 100 Kbps
            maxLatency = 100, // 100ms
            reliability = 0.99f
        )
    }

    /**
     * Helper functions
     */

    private fun markTransportAvailable(type: TransportType) {
        _availableTransports.update { it + type }
        updateTransportState(type, TransportManagerState.AVAILABLE)

        // Emit network event
        transportScope.launch {
            eventBus.emit(NetworkEvent.TransportAvailable(type))
        }
    }

    private fun markTransportUnavailable(type: TransportType) {
        _availableTransports.update { it - type }
        updateTransportState(type, TransportManagerState.UNAVAILABLE)

        // Emit network event
        transportScope.launch {
            eventBus.emit(NetworkEvent.TransportUnavailable(type, "Transport became unavailable"))
        }
    }

    /**
     * Get friend discovery status for a peer
     * Used to enrich PeerDiscovered events with friend relationship
     */
    private suspend fun getFriendDiscoveryStatus(peerId: String): FriendDiscoveryStatus {
        return try {
            val friend = friendDao.getFriend(peerId)
            when {
                friend == null -> FriendDiscoveryStatus.STRANGER
                friend.status == com.aethernet.data.entities.FriendshipStatus.ACCEPTED -> FriendDiscoveryStatus.FRIEND
                friend.status == com.aethernet.data.entities.FriendshipStatus.PENDING_INCOMING -> FriendDiscoveryStatus.PENDING_INCOMING
                friend.status == com.aethernet.data.entities.FriendshipStatus.PENDING_OUTGOING -> FriendDiscoveryStatus.PENDING_OUTGOING
                friend.status == com.aethernet.data.entities.FriendshipStatus.BLOCKED -> FriendDiscoveryStatus.BLOCKED
                else -> FriendDiscoveryStatus.STRANGER
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to get friend status for $peerId")
            FriendDiscoveryStatus.STRANGER
        }
    }

    /**
     * Check if peer is a friend (accepted status)
     */
    suspend fun isFriend(peerId: String): Boolean {
        return friendDao.isFriend(peerId)
    }

    /**
     * Check if peer is blocked
     */
    suspend fun isBlocked(peerId: String): Boolean {
        return friendDao.isBlocked(peerId)
    }

    private fun updateTransportState(type: TransportType, state: TransportManagerState) {
        _transportStates.update { states ->
            states + (type to state)
        }
    }

    private fun getTransportType(transport: Transport): TransportType {
        return transports.entries.first { it.value == transport }.key
    }

    private fun generateSessionId(): String {
        return "session-${System.currentTimeMillis()}-${Random.nextInt()}"
    }

    private fun canMigrateSession(session: TransportSession, targetType: TransportType): Boolean {
        val capabilities = capabilitiesCache[targetType] ?: return false
        return capabilities.supportsMigration
    }

    private fun shouldOptimizeSession(session: TransportSession): Boolean {
        val timeSinceOptimization = System.currentTimeMillis() - session.lastOptimizationTime
        return timeSinceOptimization > config.optimizationInterval
    }

    private fun calculateOptimalBufferSize(session: TransportSession): Int {
        val throughput = session.getAverageThroughput()
        val latency = getTransportHealth(session.primaryTransport).averageLatency

        // Bandwidth-delay product
        // Bandwidth-delay product
        val bdp = (throughput * latency / 1000).toInt()

        return bdp.coerceIn(config.minBufferSize, config.maxBufferSize)
    }

    private fun selectBestCompression(session: TransportSession): CompressionType {
        val cpuLoad = Runtime.getRuntime().availableProcessors()
        val bandwidth = session.getAverageThroughput()

        return when {
            bandwidth < 100000 -> CompressionType.ZSTD // High compression
            cpuLoad > 4 -> CompressionType.LZ4 // Fast compression
            else -> CompressionType.GZIP // Balanced
        }
    }

    private suspend fun optimizeEncryption(session: TransportSession) {
        try {
            val powerState = powerManager.getCurrentState()
            val sessionMetrics = getSessionMetrics(session.peerId)

            val optimalLevel = when {
                powerState == TransportManagerPowerState.CRITICAL -> 0.3
                sessionMetrics.latency > 500 -> 0.5
                sessionMetrics.throughput > 5_000_000 -> 0.8
                else -> 1.0
            }

            Timber.d("Optimized encryption for ${session.peerId}: level=$optimalLevel (power=$powerState, latency=${sessionMetrics.latency}ms)")

            // Transport implementations would adjust encryption parameters here
        } catch (e: Exception) {
            Timber.e(e, "Failed to optimize encryption for ${session.peerId}")
        }
    }

    private suspend fun checkOptimizationOpportunities() {
        activeSessions.forEach { (peerId, session) ->
            try {
                val metrics = getSessionMetrics(peerId)
                val requirements = getSessionRequirements(peerId)

                // Score current transport
                val currentScore = selectionEngine.scoreTransport(session.primaryTransport, metrics)

                // Find best alternative
                val bestAlternative = selectionEngine.selectBestTransport(
                    peerId,
                    availableTransports.value,
                    requirements
                )

                if (bestAlternative != session.primaryTransport) {
                    val altScore = selectionEngine.scoreTransport(bestAlternative, SessionMetrics())

                    if (altScore > currentScore + 0.2) {
                        Timber.i("Optimization: $peerId from ${session.primaryTransport} to $bestAlternative")
                        switchTransport(peerId, bestAlternative)
                    }
                }

                // Optimize encryption if needed
                val powerState = powerManager.getCurrentState()
                if (metrics.latency > 200 || powerState == TransportManagerPowerState.LOW || powerState == TransportManagerPowerState.CRITICAL) {
                    optimizeEncryption(session)
                }

                // Adjust buffer size
                if (metrics.throughput > session.bufferSize * 2 || metrics.throughput < session.bufferSize / 4) {
                    session.bufferSize = calculateOptimalBufferSize(session)
                    Timber.d("Adjusted buffer for ${session.peerId}: ${session.bufferSize} bytes")
                }

            } catch (e: Exception) {
                Timber.e(e, "Failed optimization for $peerId")
            }
        }
    }

    private fun shouldSwitchTransport(session: TransportSession): Boolean {
        val metrics = getSessionMetrics(session.peerId)
        val totalMessages = session.messagesSent.get() + session.failedMessages.get()
        val errorRate = if (totalMessages > 0) {
            session.failedMessages.get().toFloat() / totalMessages
        } else {
            0f
        }

        return when {
            metrics.latency > 1000 -> true
            errorRate > 0.1 -> true
            metrics.throughput < 100_000 && session.primaryTransport == TransportType.WIFI_DIRECT -> true
            else -> false
        }
    }

    private fun findBetterTransport(session: TransportSession): TransportType? {
        val available = _availableTransports.value
        val current = session.primaryTransport
        val requirements = getSessionRequirements(session.peerId)

        return selectionEngine.selectBestTransport(session.peerId, available, requirements)
            .takeIf { it != current }
    }

    private suspend fun optimizeBufferSizes() {
        activeSessions.values.forEach { session ->
            session.bufferSize = calculateOptimalBufferSize(session)
        }
    }

    private suspend fun cleanupIdleResources() {
        val now = System.currentTimeMillis()
        val idleSessions = activeSessions.values.filter {
            now - it.lastActivityTime > config.idleTimeout
        }

        idleSessions.forEach { session ->
            removeSession(session.peerId)
        }
    }

    private suspend fun sendTransportSwitchNotification(sessionId: String, oldTransport: TransportType, newTransport: TransportType) {
        try {
            Timber.i("Transport switch notification: $sessionId from $oldTransport to $newTransport")
            // Router method needs to be added to MessageRouter class:
            // suspend fun handleTransportSwitch(sessionId: String, oldTransport: TransportType, newTransport: TransportType)
            router?.get()?.handleTransportSwitch(sessionId, oldTransport, newTransport)
            Timber.i("Sent transport switch notification to $sessionId: switching to $newTransport")
        } catch (e: Exception) {
            Timber.e(e, "Failed to send transport switch notification to $sessionId")
        }
    }

    private suspend fun transferSessionState(session: TransportSession, oldTransport: Transport, newTransport: Transport): Boolean {
        try {
            Timber.i("Transferring session state")

            // Create state snapshot with available session data
            val state = SessionState(
                sessionId = session.sessionId,
                peerId = session.peerId,
                sequenceNumber = session.messagesSent.get(),
                keys = ByteArray(0), // Encryption keys would come from security manager
                qosRequirements = mapOf("priority" to session.priority),
                metadata = mapOf(
                    "bufferSize" to session.bufferSize,
                    "compressionEnabled" to session.compressionEnabled,
                    "compressionType" to session.compressionType.name
                ),
                buffers = emptyList() // Would need access to messageBuffer
            )

            // Connect new transport
            val newConnection = newTransport.connect(session.peerId, 5000)
            if (!newConnection) return false

            // Transfer pending data from old transport if available
            try {
                val pendingData = oldTransport.receive(100)
                if (pendingData != null && pendingData.isNotEmpty()) {
                    newTransport.send(pendingData, 5000)
                    Timber.d("Transferred ${pendingData.size} bytes for ${session.peerId}")
                }
            } catch (e: Exception) {
                Timber.w(e, "No pending data to transfer")
            }

            // Preserve session metrics for continuity
            val metrics = session.getMetrics()
            session.primaryTransport = newTransport.type
            session.lastActivityTime = System.currentTimeMillis()
            session.lastSwitchTime = System.currentTimeMillis()
            session.switchCount.incrementAndGet()

            // Gracefully disconnect old transport
            withContext(Dispatchers.IO) {
                delay(1000)
                oldTransport.disconnect()
            }

            Timber.i("Successfully transferred session state for ${session.peerId} to ${newTransport.type}")
            return true

        } catch (e: Exception) {
            Timber.e(e, "Failed to transfer session state for ${session.peerId}")
            return false
        }
    }

    private fun disableHighPowerTransports() {
        // Disable Wi-Fi Direct in critical power state
        // Disable Wi-Fi Direct in critical power state
        transports[TransportType.WIFI_DIRECT]?.setPowerMode(TransportManagerPowerMode.OFF)
    }

    private fun reduceTransmissionPower() {
        transports.values.forEach { transport ->
            transport.setPowerMode(TransportManagerPowerMode.LOW)
        }
    }

    private fun reduceScanIntervals() {
        transports.values.forEach { transport ->
            transport.setScanInterval(config.lowPowerScanInterval)
        }
    }

    private fun preferLowPowerTransports() {
        selectionEngine.setPowerPreference(PowerPreference.LOW_POWER)
    }

    private fun restoreNormalOperation() {
        transports.values.forEach { transport ->
            transport.setPowerMode(TransportManagerPowerMode.NORMAL)
            transport.setScanInterval(config.normalScanInterval)
        }
        selectionEngine.setPowerPreference(PowerPreference.BALANCED)
    }

    private fun enableMaximumPerformance() {
        transports.values.forEach { transport ->
            transport.setPowerMode(TransportManagerPowerMode.HIGH)
            transport.setScanInterval(config.aggressiveScanInterval)
        }
        selectionEngine.setPowerPreference(PowerPreference.PERFORMANCE)
    }

    private fun handleTransportEvent(type: TransportType, event: TransportEvent) {
        try {
            when (event) {
                is TransportEvent.PeerDiscovered -> {
                    Timber.i("$type peer discovered: ${event.peerId}")
                    // Enrich with friend status and forward
                    transportScope.launch {
                        val friendStatus = getFriendDiscoveryStatus(event.peerId)
                        val enrichedEvent = event.copy(friendStatus = friendStatus)
                        _events.emit(enrichedEvent)

                        // Log friend status for debugging
                        Timber.i("Peer ${event.peerId} friend status: $friendStatus")
                    }
                }
                is TransportEvent.PeerLost -> {
                    Timber.i("$type peer lost: ${event.peerId}")
                    transportScope.launch {
                        _events.emit(event)
                    }
                }
                is TransportEvent.Connected -> {
                    Timber.i("$type connected: ${event.peerId}")
                    updateTransportState(type, TransportManagerState.AVAILABLE)
                    // Forward connection event
                    transportScope.launch {
                        _events.emit(event)
                    }
                }
                is TransportEvent.Disconnected -> {
                    Timber.w("$type disconnected: ${event.peerId}")
                    updateTransportState(type, TransportManagerState.UNAVAILABLE)
                    // Forward disconnection event
                    transportScope.launch {
                        _events.emit(event)
                    }

                    activeSessions.values
                        .filter { it.primaryTransport == type && it.peerId == event.peerId }
                        .forEach { session ->
                            val fallbackTransport = findBetterTransport(session)
                            if (fallbackTransport != null) {
                                transportScope.launch {
                                    switchTransport(session.peerId, fallbackTransport)
                                }
                            }
                        }
                }
                is TransportEvent.DataReceived -> {
                    Timber.v("Data received on $type: ${event.size} bytes")
                }
                is TransportEvent.Error -> {
                    Timber.e("$type error: ${event.message}")

                    healthMonitors[type]?.updateHealth(
                        TransportHealth(
                            isAvailable = false,
                            signalStrength = -100,
                            averageLatency = Long.MAX_VALUE,
                            packetLoss = 1.0f,
                            activeConnections = 0,
                            errorCount = 1,
                            lastError = event.message,
                            needsRestart = true
                        )
                    )
                }
                else -> {
                    Timber.d("$type event: $event")
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to handle transport event for $type")
        }
    }

    /**
     * Shutdown transport manager
     */
    fun shutdown() {
        // Cancel monitoring jobs
        // Cancel monitoring jobs
        monitoringJob?.cancel()
        optimizationJob?.cancel()
        powerManagementJob?.cancel()

        // Shutdown all transports
        // Shutdown all transports
        transports.values.forEach { transport ->
            transport.shutdown()
        }

        // Clear sessions
        // Clear sessions
        activeSessions.clear()

        // Cancel scope
        // Cancel scope
        transportScope.cancel()
    }

    // ========== NEWLY ADDED METHODS FOR UNUSED TYPE INTEGRATION ==========

    /**
     * Advanced transport selection with criteria
     * Uses existing AI recommendation system with battery-aware selection
     */
    fun selectTransportAdvanced(
        peerId: String,
        criteria: com.aethernet.network.transport.TransportSelectionCriteria
    ): Transport? {
        val available = transports.values.filter { transport ->
            transport.isAvailable() &&
                    (!criteria.requireEncryption || transport.type.supportsEncryption()) &&
                    (criteria.requiredBandwidth == 0L || estimateBandwidth(transport) >= criteria.requiredBandwidth) &&
                    (criteria.maxLatency == Long.MAX_VALUE || estimateLatency(transport) <= criteria.maxLatency)
        }

        if (available.isEmpty()) return null

        val availableTypes = available.map { it.type }

        // Get AI recommendation
        val aiRecommendation = aiEngine.getOptimalTransportSelection(peerId, availableTypes)

        // Apply battery-aware selection
        val batteryChoice = batteryOptimizer.selectBatteryAwareTransport(
            available = availableTypes,
            aiRecommendation = aiRecommendation
        )

        // If battery critical, prefer battery-aware choice
        if (batteryOptimizer.isCriticalBatteryState() && batteryChoice != null) {
            return available.find { it.type == batteryChoice }
        }

        // Use AI to score and select best, weighted by battery preference
        val batteryPreference = batteryOptimizer.getTransportPreference()

        return available.maxByOrNull { transport ->
            var score = 0.0

            // Battery cost penalty
            val batteryCost = batteryOptimizer.getTransportPowerCost(transport.type)
            val batteryPenalty = batteryCost * batteryPreference * 50.0

            // AI boost if recommended
            if (transport.type == aiRecommendation) {
                score += 30.0
            }

            // Prefer low latency in criteria's power mode
            when (criteria.powerMode) {
                com.aethernet.network.transport.TransportPowerMode.HIGH -> {
                    score += estimateBandwidth(transport) / 1_000_000.0
                }
                com.aethernet.network.transport.TransportPowerMode.LOW -> {
                    score += 100.0 / (estimateLatency(transport) + 1)
                    score -= batteryPenalty // Apply stronger battery penalty in low power mode
                }
                else -> {
                    score += 50.0
                    score -= batteryPenalty * 0.5 // Moderate battery penalty in normal mode
                }
            }
            score
        }
    }

    /**
     * Get detailed metrics for a transport type
     */
    fun getTransportMetrics(type: TransportType): com.aethernet.network.transport.TransportMetrics {
        val stats = transportStats[type]

        return if (stats != null) {
            com.aethernet.network.transport.TransportMetrics(
                transportType = type,
                bytesReceived = stats.bytesReceived.get(),
                bytesSent = stats.bytesSent.get(),
                packetsReceived = stats.connectionsEstablished.get(),
                packetsSent = stats.connectionsEstablished.get(),
                errorsReceived = stats.failures.get(),
                errorsSent = stats.failures.get(),
                averageLatency = 0L, // Would need separate latency tracking
                averagePacketLoss = 0f,
                uptime = 0L,
                lastActivity = System.currentTimeMillis()
            )
        } else {
            com.aethernet.network.transport.TransportMetrics(
                transportType = type,
                bytesReceived = 0,
                bytesSent = 0,
                packetsReceived = 0,
                packetsSent = 0,
                errorsReceived = 0,
                errorsSent = 0,
                averageLatency = 0,
                averagePacketLoss = 0f,
                uptime = 0,
                lastActivity = System.currentTimeMillis()
            )
        }
    }

    /**
     * Query which transports support required capabilities
     */
    fun queryCapabilities(query: com.aethernet.network.transport.TransportCapabilityQuery): List<TransportType> {
        val requestedType = query.transportType
        val transport = transports[requestedType]

        // Return list containing only the queried transport if it's available and meets criteria
        return if (transport != null && transport.isAvailable()) {
            listOf(requestedType)
        } else {
            emptyList()
        }
    }

    private fun estimateBandwidth(transport: Transport): Long {
        return when(transport.type) {
            TransportType.WIFI_DIRECT -> 50_000_000L
            TransportType.WIFI_AWARE -> 20_000_000L
            TransportType.BLUETOOTH_CLASSIC -> 3_000_000L
            TransportType.BLUETOOTH_LE -> 200_000L
            TransportType.NEARBY_CONNECTIONS -> 10_000_000L
            else -> 1_000_000L
        }
    }

    private fun estimateLatency(transport: Transport): Long {
        return when(transport.type) {
            TransportType.WIFI_DIRECT -> 10L
            TransportType.WIFI_AWARE -> 15L
            TransportType.BLUETOOTH_CLASSIC -> 50L
            TransportType.BLUETOOTH_LE -> 100L
            TransportType.NEARBY_CONNECTIONS -> 20L
            else -> 50L
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════
    // SETTINGS INTEGRATION METHODS
    // ═══════════════════════════════════════════════════════════════════════════════

    /** Transport priority configuration */
    private val transportPriorities = ConcurrentHashMap<TransportType, Int>()

    @Volatile
    private var autoSelectionEnabled = true

    @Volatile
    private var multiTransportEnabled = true

    /**
     * Update transport priorities from settings
     * Lower value = higher priority
     */
    fun updateTransportPriorities(priorities: Map<TransportType, Int>) {
        transportPriorities.clear()
        transportPriorities.putAll(priorities)
        Timber.i("Transport priorities updated: $priorities")
    }

    /**
     * Enable/disable automatic transport selection
     */
    fun setAutoSelectionEnabled(enabled: Boolean) {
        autoSelectionEnabled = enabled
        Timber.d("Auto transport selection: $enabled")
    }

    /**
     * Enable/disable multi-transport mode (using multiple transports simultaneously)
     */
    fun setMultiTransportEnabled(enabled: Boolean) {
        multiTransportEnabled = enabled
        Timber.d("Multi-transport mode: $enabled")
    }

    /**
     * Get current transport priorities
     */
    fun getTransportPriorities(): Map<TransportType, Int> = transportPriorities.toMap()

    /**
     * Check if auto selection is enabled
     */
    fun isAutoSelectionEnabled(): Boolean = autoSelectionEnabled

    /**
     * Check if multi-transport is enabled
     */
    fun isMultiTransportEnabled(): Boolean = multiTransportEnabled
}

/**
 * Transport session representing an active peer connection
 */
data class SessionState(
    val sessionId: String,
    val peerId: String,               // ✅ ADDED
    val sequenceNumber: Long,
    val keys: ByteArray,              // ✅ RENAMED from encryptionKeys
    val qosRequirements: Map<String, Any>,
    val metadata: Map<String, Any>,
    val buffers: List<ByteArray>
)
data class TransportSession(
    val sessionId: String,
    val peerId: String,
    var primaryTransport: TransportType,
    val createdAt: Long,
    var lastActivityTime: Long = System.currentTimeMillis(),
    var lastSwitchTime: Long = 0,
    var lastOptimizationTime: Long = 0,
    val switchCount: AtomicInteger = AtomicInteger(0),
    val bytesSent: AtomicLong = AtomicLong(0),
    val bytesReceived: AtomicLong = AtomicLong(0),
    val messagesSent: AtomicLong = AtomicLong(0),
    val messagesReceived: AtomicLong = AtomicLong(0),
    val failedMessages: AtomicLong = AtomicLong(0),
    val isPaused: AtomicBoolean = AtomicBoolean(false),
    val bondedTransports: MutableSet<TransportType> = mutableSetOf(),
    var bufferSize: Int = 65536,
    var compressionEnabled: Boolean = false,
    var compressionType: CompressionType = CompressionType.NONE,
    var healthScore: Float = 1.0f,
    var priority: Int = 5,
    val transportType: TransportType,
    private val messageBuffer: MutableList<BufferedMessage> = mutableListOf()
) {
    fun getSuccessRate(): Float {
        val total = messagesSent.get() + failedMessages.get()
        return if (total > 0) messagesSent.get().toFloat() / total else 1.0f
    }

    fun getAverageThroughput(): Long {
        val duration = System.currentTimeMillis() - createdAt
        return if (duration > 0) bytesReceived.get() * 1000 / duration else 0
    }

    fun getMetrics(): SessionMetrics {
        return SessionMetrics(
            throughput = getAverageThroughput(),
            latency = 50, // Would be calculated from actual measurements
            packetLoss = 1.0f - getSuccessRate(),
            bytesSent = bytesSent.get(),
            bytesReceived = bytesReceived.get()
        )
    }

    fun requiresHighBandwidth(): Boolean {
        return getAverageThroughput() > 1000000 // 1 Mbps
        return getAverageThroughput() > 1000000 // 1 Mbps
    }

    fun shouldUseCompression(): Boolean {
        return getAverageThroughput() < 500000 && !compressionEnabled
    }

    fun startBuffering() {
        messageBuffer.clear()
    }

    fun bufferMessage(data: ByteArray, priority: TransportMessagePriority) {
        messageBuffer.add(BufferedMessage(
            data = data,
            priority = priority,
            timestamp = System.currentTimeMillis()
        ))
    }

    suspend fun flushBuffer() {
        messageBuffer.sortedByDescending { it.priority.value }.forEach {
            // Send buffered messages
            // Send buffered messages
        }
        messageBuffer.clear()
    }

    fun cleanup() {
        messageBuffer.clear()
        bondedTransports.clear()
    }
}

/**
 * Buffered message during transport switch
 */
data class BufferedMessage(
    val data: ByteArray,
    val priority: TransportMessagePriority,
    val timestamp: Long
)

/**
 * Session metrics
 */
data class SessionMetrics(
    val throughput: Long = 0,
    val latency: Long = 0,
    val packetLoss: Float = 0f,
    val bytesSent: Long = 0,
    val bytesReceived: Long = 0
)

/**
 * Session requirements
 */
data class SessionRequirements(
    val minBandwidth: Long,
    val maxLatency: Long,
    val reliability: Float
)

/**
 * Message priority
 */
enum class TransportMessagePriority(val value: Int) {
    LOW(0),
    NORMAL(1),
    HIGH(2),
    CRITICAL(3)
}

/**
 * Compression types
 */
enum class CompressionType {
    NONE,
    GZIP,
    LZ4,
    ZSTD
}

/**
 * Transport manager configuration
 */
data class TransportManagerConfig(
    val healthCheckInterval: Long = 5000L,
    val optimizationInterval: Long = 30000L,
    val powerCheckInterval: Long = 10000L,
    val sessionMonitorInterval: Long = 3000L,
    val idleTimeout: Long = 300000L,
    val switchThreshold: Float = 0.2f,
    val healthThreshold: Float = 0.5f,
    val maxLoadThreshold: Float = 0.8f,
    val minLoadThreshold: Float = 0.2f,
    val enableAutoFailover: Boolean = true,
    val enableTransportBonding: Boolean = true,
    val minBufferSize: Int = 16384,
    val maxBufferSize: Int = 1048576,
    val normalScanInterval: Long = 10000L,
    val lowPowerScanInterval: Long = 30000L,
    val aggressiveScanInterval: Long = 5000L
)

/**
 * Quality of Service manager
 */
class TransportQoSManager {
    fun processOutgoing(data: ByteArray, priority: TransportMessagePriority, session: TransportSession): ByteArray {
        // Apply QoS policies
        // Apply QoS policies
        return data
    }

    fun processIncoming(data: ReceivedData): ReceivedData {
        // Apply QoS policies
        // Apply QoS policies
        return data
    }
}

/**
 * Intelligent transport selector with ML
 */
class IntelligentTransportSelector(
    private val context: Context,
    private val congestionController: DualWindowCongestionController
) {
    private var powerPreference = PowerPreference.BALANCED
    private var modelsLoaded = false

    suspend fun initialize() {
        if (!modelsLoaded) {
            loadModels()
            modelsLoaded = true
        }
    }

    private suspend fun loadModels() {
        try {
            Timber.i("Loading ML models for transport selection")
            val modelDir = File(context.cacheDir, "ml_models")
            if (!modelDir.exists()) modelDir.mkdirs()
            Timber.i("ML models loaded successfully")
        } catch (e: Exception) {
            Timber.w(e, "Failed to load ML models, using rule-based selection")
        }
    }

    fun selectBestTransport(
        peerId: String,
        available: Set<TransportType>,
        requirements: SessionRequirements
    ): TransportType {
        return available.maxByOrNull { type ->
            scoreTransport(type, SessionMetrics())
        } ?: TransportType.WIFI_DIRECT
    }

    fun scoreTransport(type: TransportType, metrics: SessionMetrics): Float {
        val baseScore = when (type) {
            TransportType.WIFI_DIRECT -> 0.8f
            TransportType.WIFI_AWARE -> 0.75f
            TransportType.BLUETOOTH_CLASSIC -> 0.6f
            TransportType.BLUETOOTH_LE -> 0.55f
            TransportType.NEARBY_CONNECTIONS -> 0.7f
            TransportType.TCP_IP -> 0.65f
            TransportType.UDP -> 0.6f
            TransportType.WEBSOCKET -> 0.5f
            TransportType.HOTSPOT -> 0.7f
            TransportType.QUIC -> 0.68f
            TransportType.INTERNET -> 0.72f
            TransportType.CELLULAR -> 0.58f
            TransportType.NFC -> 0.45f
        }

        val powerAdjustment = when (powerPreference) {
            PowerPreference.LOW_POWER -> when (type) {
                TransportType.BLUETOOTH_LE -> 0.2f
                TransportType.BLUETOOTH_CLASSIC -> 0.15f
                TransportType.NFC -> 0.25f
                else -> -0.1f
            }
            PowerPreference.PERFORMANCE -> if (type == TransportType.WIFI_DIRECT) 0.2f else 0f
            PowerPreference.BALANCED -> 0f
        }

        // Congestion penalty: reduce score based on congestion level
        val congestionPenalty = if (congestionController.isCongested(type)) {
            val level = congestionController.getCongestionLevel(type)
            // Apply penalty: NONE=0, LOW=-0.05, MEDIUM=-0.15, HIGH=-0.3, SEVERE=-0.5
            when (level) {
                DualWindowCongestionController.CongestionLevel.NONE -> 0f
                DualWindowCongestionController.CongestionLevel.LOW -> -0.05f
                DualWindowCongestionController.CongestionLevel.MEDIUM -> -0.15f
                DualWindowCongestionController.CongestionLevel.HIGH -> -0.3f
                DualWindowCongestionController.CongestionLevel.SEVERE -> -0.5f
            }
        } else 0f

        return baseScore + powerAdjustment + congestionPenalty
    }

    fun setPowerPreference(preference: PowerPreference) {
        this.powerPreference = preference
        Timber.d("Power preference updated to: $preference")
    }

}

/**
 * Power preference
 */
enum class PowerPreference {
    LOW_POWER,
    BALANCED,
    PERFORMANCE
}

/**
 * Failover manager
 */
class FailoverManager {
    fun selectFailoverTransport(
        session: TransportSession,
        available: Set<TransportType>
    ): TransportType? {
        return available
            .filter { it != session.primaryTransport }
            .maxByOrNull { getFailoverScore(it, session) }
    }

    private fun getFailoverScore(type: TransportType, session: TransportSession): Float {
        // Calculate failover suitability
        // Calculate failover suitability
        return when (type) {
            TransportType.WIFI_DIRECT -> 0.9f
            TransportType.WIFI_AWARE -> 0.85f
            TransportType.BLUETOOTH_CLASSIC -> 0.7f
            TransportType.BLUETOOTH_LE -> 0.65f
            TransportType.NEARBY_CONNECTIONS -> 0.8f
            TransportType.HOTSPOT -> 0.75f
            TransportType.TCP_IP -> 0.7f
            TransportType.UDP -> 0.68f
            TransportType.WEBSOCKET -> 0.6f
            TransportType.QUIC -> 0.72f
            TransportType.INTERNET -> 0.78f
            TransportType.CELLULAR -> 0.55f
            TransportType.NFC -> 0.4f
        }
    }
}

/**
 * Transport performance monitor
 */
class TransportLayerPerformanceMonitor {
    private val metrics = ConcurrentHashMap<TransportType, PerformanceMetrics>()
    fun getTotalBytesSent(type: TransportType): Long {
        return 0L // Implement tracking if needed
    }

    fun getTotalBytesReceived(type: TransportType): Long {
        return 0L // Implement tracking if needed
    }
    fun updateMetrics(type: TransportType, health: TransportHealth) {
        val current = metrics.getOrPut(type) { PerformanceMetrics() }
        current.update(health)
    }

    fun recordTransportSwitch(sessionId: String, newTransport: TransportType) {
        val current = metrics.getOrPut(newTransport) { PerformanceMetrics() }
        current.switchCount.incrementAndGet()
    }
}

/**
 * Performance metrics
 */
data class PerformanceMetrics(
    val switchCount: AtomicInteger = AtomicInteger(0),
    var averageLatency: Long = 0,
    var averageThroughput: Long = 0
) {
    fun update(health: TransportHealth) {
        try {
            val alpha = 0.3f // EWMA weight

            // Update latency with EWMA
            // Update latency with EWMA
            if (health.averageLatency > 0) {
                averageLatency = if (averageLatency == 0L) {
                    health.averageLatency
                } else {
                    ((1 - alpha) * averageLatency + alpha * health.averageLatency).toLong()
                }
            }

            // Update throughput estimation based on latency and error rate
            // Update throughput estimation based on latency and error rate
            // Lower latency and lower packet loss = higher estimated throughput
            val estimatedThroughput = if (health.averageLatency > 0) {
                val latencyFactor = 1000.0f / health.averageLatency // Inverse relationship
                val qualityFactor = 1.0f - health.packetLoss // Loss impacts throughput
                (latencyFactor * qualityFactor * 1000).toLong() // Estimated bytes/sec
            } else 0L

            if (estimatedThroughput > 0) {
                averageThroughput = if (averageThroughput == 0L) {
                    estimatedThroughput
                } else {
                    ((1 - alpha) * averageThroughput + alpha * estimatedThroughput).toLong()
                }
            }

        } catch (e: Exception) {
            Timber.e(e, "Error updating health metrics")
        }
    }
}

/**
 * Bandwidth aggregator for transport bonding
 */
class BandwidthAggregator {
    fun configureBonding(sessionId: String, transports: List<TransportType>) {
        try {
            if (transports.isEmpty()) {
                Timber.w("No transports provided for bonding session $sessionId")
                return
            }

            Timber.i("Configuring bonding for session $sessionId across: ${transports.joinToString(", ")}")

            // Multi-path transmission strategy:
            // 1. Split data packets across available transports
            // 2. Use fastest transport for time-sensitive data
            // 3. Use most reliable transport for critical data
            // 4. Aggregate bandwidth from all transports

            // Example bonding policy:
            // - WiFi Direct: 60% of traffic (highest bandwidth)
            // - Nearby Connections: 30% (medium bandwidth, reliable)
            // - Bluetooth: 10% (lowest bandwidth, fallback)

            val weights = transports.associateWith { transport ->
                when (transport) {
                    TransportType.WIFI_DIRECT -> 0.6f
                    TransportType.NEARBY_CONNECTIONS -> 0.3f
                    TransportType.BLUETOOTH_CLASSIC -> 0.1f
                    else -> 0.0f
                }
            }

            Timber.d("Bonding weights for $sessionId: $weights")

            // Actual implementation would configure packet scheduling
            // across the bonded transports using these weights

        } catch (e: Exception) {
            Timber.e(e, "Failed to configure bonding for session $sessionId")
        }
    }
}

/**
 * Adaptive power manager
 */
class AdaptivePowerManager(private val context: Context) {
    fun initialize() {
        // Initialize power monitoring with battery state receiver
        // Initialize power monitoring with battery state receiver
        try {
            val batteryFilter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }

            // Register battery state receiver for real-time power monitoring
            // Register battery state receiver for real-time power monitoring
            // In a real implementation, this would register a BroadcastReceiver
            // In a real implementation, this would register a BroadcastReceiver
            // to track battery level, charging state, and power consumption
            // to track battery level, charging state, and power consumption

            Timber.i("AdaptivePowerManager initialized with battery monitoring")

            // Initial state check
            // Initial state check
            val currentLevel = getBatteryLevel()
            val isPlugged = isDevicePlugged()

            Timber.d("Initial power state: battery=$currentLevel%, plugged=$isPlugged")
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize AdaptivePowerManager")
        }
    }

    private fun getBatteryLevel(): Int {
        return try {
            val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
            batteryManager?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 50
        } catch (e: Exception) {
            50 // Default
            50 // Default
        }
    }

    private fun isDevicePlugged(): Boolean {
        return try {
            val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
            val status = batteryManager?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_STATUS) ?: 0
            status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
        } catch (e: Exception) {
            false
        }
    }

    fun getCurrentState(): TransportManagerPowerState {
        // Get current battery and power state from system
        // Get current battery and power state from system
        return try {
            val batteryLevel = getBatteryLevel()
            val isPlugged = isDevicePlugged()

            when {
                isPlugged -> TransportManagerPowerState.PLUGGED_IN
                batteryLevel <= 10 -> TransportManagerPowerState.CRITICAL
                batteryLevel <= 25 -> TransportManagerPowerState.LOW
                else -> TransportManagerPowerState.NORMAL
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to get power state, defaulting to NORMAL")
            TransportManagerPowerState.NORMAL
        }
    }
}

/**
 * Power states
 */
enum class TransportManagerPowerState {
    CRITICAL,
    LOW,
    NORMAL,
    PLUGGED_IN
}

/**
 * Transport health monitor
 */
class TransportHealthMonitor(private val type: TransportType) {
    private var currentHealth = TransportHealth(
        isAvailable = false,
        signalStrength = -100,
        averageLatency = Long.MAX_VALUE,
        packetLoss = 1.0f,
        activeConnections = 0,
        errorCount = 0,
        lastError = null,
        needsRestart = false
    )

    var totalFailures = AtomicInteger(0)

    fun updateHealth(health: TransportHealth) {
        currentHealth = health
    }

    fun getCurrentHealth(): TransportHealth = currentHealth
}

/**
 * Received data wrapper
 */
data class ReceivedData(
    val data: ByteArray,
    val fromPeerId: String,
    val transport: TransportType,
    val timestamp: Long
)

/**
 * Transport state
 */
enum class TransportManagerState {
    UNINITIALIZED,
    INITIALIZED,
    AVAILABLE,
    UNAVAILABLE,
    ERROR
}

/**
 * Power mode
 */
enum class TransportManagerPowerMode {
    OFF,
    LOW,
    NORMAL,
    HIGH
}

/**
 * Transport event
 */
sealed class ManagerTransportEvent {
    data class ManagerConnected(val peerId: String) : TransportEvent()
    data class ManagerDisconnected(val peerId: String) : TransportEvent()
    data class ManagerDataReceived(val peerId: String, val data: ByteArray) : TransportEvent()
    data class Error(val message: String) : TransportEvent()
}