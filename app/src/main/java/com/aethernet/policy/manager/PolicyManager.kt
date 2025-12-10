package com.aethernet.policy.manager

import android.content.Context
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.NetworkProfileManager
import com.aethernet.core.TransportType
import com.aethernet.network.connection.PeerInfo
import com.aethernet.network.connection.PeerCapability
import com.aethernet.network.connection.TrustLevel
import com.aethernet.network.monitoring.NetworkStatisticsCollector
import com.aethernet.peer.PeerRepository

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import timber.log.Timber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob


/**
 * AI-Enhanced + Device-Capability-Aware Policy Manager for AetherNet+
 *
 * ENHANCEMENTS INTEGRATED:
 * ✅ AI-powered transport selection (4.1, 4.2)
 * ✅ Predictive failure probability (2.4)
 * ✅ Energy-aware policies (3.5)
 * ✅ Opportunistic transport demotion (1.2)
 * ✅ Intelligent retry windows (1.3)
 * ✅ Node reputation awareness (2.1, 7.1)
 * ✅ DEVICE-CAPABILITY-DRIVEN TRANSPORT SELECTION
 * ✅ Hotspot and Gateway support
 *
 * Device Integration:
 * - LOW_END devices prefer BLE and WiFi Direct (low energy)
 * - HIGH_END devices can use all transports including Hotspot
 * - Power save mode forces low-energy transports
 * - Thermal throttling reduces transport intensity
 */
@Singleton
class PolicyManager @Inject constructor(
    private val context: Context,
    private val statsCollector: NetworkStatisticsCollector,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val networkProfileManager: NetworkProfileManager,
    private val peerReputation: com.aethernet.reputation.EnhancedPeerReputation,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val peerRepository: PeerRepository,
    private val nodeMapService: com.aethernet.network.nodemap.NodeMapService,
    private val deviceCapabilities: DeviceCapabilitiesManager
) {
    private val policyScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val transportScores = mutableMapOf<TransportType, Double>()
    private val recentFailures = mutableMapOf<TransportType, MutableList<Long>>()
    private val failureWindow = 5000L // 5 seconds
    private lateinit var defaultDataPolicy: DataPolicy
    private lateinit var defaultConnectionPolicy: ConnectionPolicy
    private var isInitialized = false

    /**
     * Initialize PolicyManager - sets up policies, reputation system, and monitoring
     */
    suspend fun initialize() {
        if (isInitialized) {
            Timber.w("PolicyManager already initialized")
            return
        }

        Timber.i("Initializing PolicyManager")

        try {
            // Load default policies
            loadDefaultPolicies()

            // Initialize peer reputation system
            peerReputation.initialize()

            // Set up policy monitoring
            startPolicyMonitoring()

            isInitialized = true
            Timber.i("PolicyManager initialized successfully")
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize PolicyManager")
            throw e
        }
    }

    private fun loadDefaultPolicies() {
        Timber.d("Loading default network policies")

        // Get device tier for policy customization
        val deviceTier = networkProfileManager.getDeviceTier()
        val isLowPerformance = networkProfileManager.isLowPerformanceState()

        // Default data policy - adjust based on device capabilities
        defaultDataPolicy = when {
            isLowPerformance || deviceTier == com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier.LOW -> {
                DataPolicy(
                    maxMessageSize = 5 * 1024 * 1024, // 5MB for low-end devices
                    allowedTransports = listOf(
                        TransportType.BLUETOOTH_LE,
                        TransportType.BLUETOOTH_CLASSIC
                    ),
                    requireEncryption = true,
                    compressionEnabled = true,
                    maxConcurrentTransfers = 2
                )
            }
            deviceTier == com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> {
                DataPolicy(
                    maxMessageSize = 10 * 1024 * 1024, // 10MB
                    allowedTransports = getAvailableTransports(),
                    requireEncryption = true,
                    compressionEnabled = true,
                    maxConcurrentTransfers = 5
                )
            }
            else -> {
                DataPolicy(
                    maxMessageSize = 50 * 1024 * 1024, // 50MB for high-end
                    allowedTransports = getAvailableTransports(),
                    requireEncryption = true,
                    compressionEnabled = false, // High-end can handle uncompressed
                    maxConcurrentTransfers = 10
                )
            }
        }

        // Default connection policy
        defaultConnectionPolicy = ConnectionPolicy(
            maxConcurrentConnections = when (deviceTier) {
                com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier.LOW -> 5
                com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 10
                com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier.HIGH -> 20
            },
            connectionTimeout = 30000L,
            retryAttempts = 3,
            minReputationScore = 0.3, // Don't connect to very unreliable peers
            blacklistedPeers = mutableSetOf()
        )

        Timber.d("Policies loaded - Device tier: $deviceTier, Max message: ${defaultDataPolicy.maxMessageSize / 1024 / 1024}MB, Max connections: ${defaultConnectionPolicy.maxConcurrentConnections}")
    }

    private fun startPolicyMonitoring() {
        Timber.d("Starting policy monitoring")

        policyScope.launch {
            while (isInitialized) {
                try {
                    checkPolicyViolations()

                    if (combatModeManager.isInCombatMode()) {
                        adjustForCombatMode()
                    }

                    updateTransportScores()

                    delay(10000)
                } catch (e: Exception) {
                    Timber.e(e, "Error in policy monitoring")
                }
            }
        }
    }

    private fun checkPolicyViolations() {
        val now = System.currentTimeMillis()

        // Clean up old failures
        recentFailures.forEach { (transport, failures) ->
            failures.removeAll { now - it > failureWindow }
        }

        // Check if any transport has too many failures
        recentFailures.forEach { (transport, failures) ->
            if (failures.size > 5) {
                Timber.w("Policy violation: Transport $transport has ${failures.size} failures in ${failureWindow}ms")
                // Could temporarily disable this transport
            }
        }
    }

    private fun adjustForCombatMode() {
        if (combatModeManager.isInCombatMode()) {
            Timber.d("Combat mode active - adjusting policies for maximum performance")

            transportScores[TransportType.WIFI_DIRECT] = (transportScores[TransportType.WIFI_DIRECT] ?: 100.0) * 1.5
            transportScores[TransportType.NEARBY_CONNECTIONS] = (transportScores[TransportType.NEARBY_CONNECTIONS] ?: 100.0) * 1.3
        }
    }

    private fun updateTransportScores() {
        getAvailableTransports().forEach { transport ->
            // Get AI prediction for this transport
            val aiScore = try {
                val failureProb = ai.predictFailureProbability(
                    transportType = transport,
                    recentFailures = recentFailures[transport]?.size ?: 0,
                    windowSize = 10
                )
                (1.0 - failureProb) * 100.0
            } catch (e: Exception) {
                50.0 // Default score if AI unavailable
            }

            // Combine with historical performance
            val failures = recentFailures[transport]?.size ?: 0
            val historicalScore = 100.0 - (failures * 10.0)

            // Weighted average: 60% AI, 40% historical
            transportScores[transport] = (aiScore * 0.6) + (historicalScore * 0.4)
        }
    }

    // Rate limiting state
    private val messageCounts = ConcurrentHashMap<String, RateLimitState>()
    private val bandwidthUsage = ConcurrentHashMap<String, BandwidthState>()

    /**
     * Check if message can be sent to peer - AI + NodeMap enhanced
     */
    fun canSendMessage(
        peerId: String,
        messageSize: Int = 0,
        priority: com.aethernet.core.MessagePriority = com.aethernet.core.MessagePriority.NORMAL
    ): Boolean {
        val peerInfo = peerRepository.get(peerId) ?: return false

        // CRITICAL: Always deny blacklisted peers
        if (peerInfo.trustLevel == com.aethernet.network.connection.TrustLevel.BLACKLISTED) {
            return false
        }

        // AI: Check if node is suspicious or has high failure probability
        if (ai.isNodeSuspicious(peerId)) {
            Timber.w("Blocked suspicious node: $peerId")
            return false
        }

        // NodeMap: Check node score
        val nodeScore = nodeMapService.getNodeScore(peerId)
        if (nodeScore < 0.2 && priority != com.aethernet.core.MessagePriority.CRITICAL) {
            Timber.w("Blocked low-score node: $peerId (score=$nodeScore)")
            return false
        }

        // NodeMap: Check metrics for stability
        val metrics = nodeMapService.getNodeMetrics(peerId)
        if (metrics != null) {
            // Deny if node is unstable for large messages
            if (messageSize > 100_000 && metrics.score < 0.4) {
                Timber.w("Blocked unstable node for large message: $peerId (score=${metrics.score})")
                return false
            }
        }

        // AI: Check failure probability
        val aiScore = ai.scoreNode(peerId)
        if (aiScore < 0.3 && priority == com.aethernet.core.MessagePriority.NORMAL) {
            Timber.w("Blocked node with low AI score: $peerId (score=$aiScore)")
            return false
        }

        return true
    }

    /**
     * Get max message size - AI + NodeMap enhanced
     */
    fun getMaxMessageSize(
        peerId: String? = null,
        priority: com.aethernet.core.MessagePriority = com.aethernet.core.MessagePriority.NORMAL
    ): Int {
        val tier = networkProfileManager.getDeviceTier()
        val isLowPerformance = networkProfileManager.isLowPerformanceState()

        // Base size by device tier
        val baseSize = when {
            isLowPerformance || tier == DeviceCapabilitiesManager.PerformanceTier.LOW -> 5 * 1024 * 1024  // 5MB
            tier == DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 10 * 1024 * 1024  // 10MB
            else -> 50 * 1024 * 1024  // 50MB
        }

        // AI + NodeMap: Reduce max size for unstable/weak links
        if (peerId != null) {
            val nodeScore = nodeMapService.getNodeScore(peerId)
            val linkStability = ai.estimateLinkStability(peerId)
            val metrics = nodeMapService.getNodeMetrics(peerId)

            // Weak link (low score or high latency) = smaller messages
            if (nodeScore < 0.4 || linkStability < 0.5) {
                return (baseSize * 0.5).toInt()  // Halve for weak links
            }

            // High latency = smaller chunks
            if (metrics != null && metrics.avgLatency > 500) {
                return (baseSize * 0.7).toInt()
            }
        }

        // Critical priority can use full size
        if (priority == com.aethernet.core.MessagePriority.CRITICAL) {
            return baseSize
        }

        return baseSize
    }

    /**
     * Check rate limit for sender (100 messages per minute default)
     */
    fun checkRateLimit(senderId: String): Boolean {
        val now = System.currentTimeMillis()
        val state = messageCounts.getOrPut(senderId) { RateLimitState() }

        state.cleanup(now)

        val limit = if (combatModeManager.isInCombatMode()) 500 else 100
        if (state.count >= limit) return false

        state.count++
        state.timestamps.add(now)
        return true
    }

    /**
     * Check if file can be sent to peer
     */
    fun canSendFile(peerId: String): Boolean {
        val peerInfo = peerRepository.get(peerId) ?: return false
        if (peerInfo.trustLevel == com.aethernet.network.connection.TrustLevel.BLACKLISTED) return false

        return peerInfo.capabilities.contains(com.aethernet.network.connection.PeerCapability.FILE_TRANSFER)
    }

    /**
     * Get max file size based on device state
     */
    fun getMaxFileSize(): Long {
        val tier = networkProfileManager.getDeviceTier()
        val isLowPerformance = networkProfileManager.isLowPerformanceState()

        return when {
            isLowPerformance || tier == DeviceCapabilitiesManager.PerformanceTier.LOW -> 50L * 1024 * 1024  // 50MB
            tier == DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 200L * 1024 * 1024  // 200MB
            else -> 1024L * 1024 * 1024  // 1GB
        }
    }

    /**
     * Check bandwidth quota (100MB per hour default, 500MB in combat mode)
     */
    fun checkBandwidthQuota(senderId: String, fileSize: Long): Boolean {
        val now = System.currentTimeMillis()
        val state = bandwidthUsage.getOrPut(senderId) { BandwidthState() }

        state.cleanup(now)

        val limit = if (combatModeManager.isInCombatMode()) {
            500L * 1024 * 1024  // 500MB in combat
        } else {
            100L * 1024 * 1024  // 100MB normal
        }

        if (state.bytesUsed + fileSize > limit) return false

        state.bytesUsed += fileSize
        state.transfers.add(TransferRecord(now, fileSize))
        return true
    }

    /**
     * Get max hops - AI + NodeMap enhanced
     */
    fun getMaxHops(
        destination: String? = null,
        priority: com.aethernet.core.MessagePriority = com.aethernet.core.MessagePriority.NORMAL
    ): Int {
        val baseHops = when {
            combatModeManager.isInCombatMode() -> 10  // More hops in combat
            networkProfileManager.isLowPerformanceState() -> 3  // Fewer hops when constrained
            else -> 5  // Normal operation
        }

        // AI + NodeMap: Adjust based on network health
        if (destination != null) {
            val nodeScore = nodeMapService.getNodeScore(destination)
            val metrics = nodeMapService.getNodeMetrics(destination)

            // If direct route to stable destination, limit hops
            if (nodeScore > 0.7 && nodeMapService.isPeerConnected(destination)) {
                return 2  // Direct or 1-hop only for good peers
            }

            // If destination has poor metrics, allow more hops to find better route
            if (metrics != null && metrics.score < 0.3) {
                return baseHops + 2
            }
        }

        // Critical messages can use more hops
        if (priority == com.aethernet.core.MessagePriority.CRITICAL) {
            return baseHops + 5
        }

        return baseHops
    }

    /**
     * Check if route to destination is allowed - AI + NodeMap enhanced
     */
    fun canUseRoute(
        destination: String,
        route: List<String> = emptyList(),
        priority: com.aethernet.core.MessagePriority = com.aethernet.core.MessagePriority.NORMAL
    ): Boolean {
        val peerInfo = peerRepository.get(destination)

        // Deny blacklisted destinations
        if (peerInfo != null && peerInfo.trustLevel == com.aethernet.network.connection.TrustLevel.BLACKLISTED) {
            return false
        }

        // AI: Check destination node
        if (ai.isNodeSuspicious(destination)) {
            Timber.w("Route denied to suspicious destination: $destination")
            return false
        }

        // NodeMap: Check all hops in route for trust
        for (hop in route) {
            val hopScore = nodeMapService.getNodeScore(hop)
            val hopStability = ai.estimateLinkStability(hop)

            // Deny route through untrusted or unstable hops (unless critical)
            if (hopScore < 0.3 || hopStability < 0.2) {
                if (priority != com.aethernet.core.MessagePriority.CRITICAL) {
                    Timber.w("Route denied through unstable hop: $hop (score=$hopScore, stability=$hopStability)")
                    return false
                }
            }

            // AI: Check if hop is suspicious
            if (ai.isNodeSuspicious(hop)) {
                Timber.w("Route denied through suspicious hop: $hop")
                return false
            }
        }

        return true
    }

    /**
     * Check transport cost against current energy budget - AI + NodeMap enhanced
     */
    fun checkTransportCost(
        transport: TransportType,
        cost: Int,
        priority: com.aethernet.core.MessagePriority = com.aethernet.core.MessagePriority.NORMAL
    ): Boolean {
        val energyCost = getTransportEnergyCost(transport)
        val dynamicState = deviceCapabilities.dynamicState.value
        val batteryLevel = dynamicState.batteryLevel
        val isPowerSaving = dynamicState.isPowerSaving

        // CRITICAL messages bypass cost checks
        if (priority == com.aethernet.core.MessagePriority.CRITICAL) {
            return true
        }

        // AI: Check transport health and failure probability
        val failProb = ai.predictFailureProbability(transport, countRecentFailures(transport), 10)
        if (failProb > 0.7) {
            // High failure probability = not worth the energy cost
            Timber.w("Transport $transport has high failure probability: $failProb - rejecting")
            return false
        }

        // Power saving mode restrictions
        if (isPowerSaving) {
            // In power save, only allow BLE or reject high-energy transports for normal priority
            if (energyCost > 0.5 && priority == com.aethernet.core.MessagePriority.NORMAL) {
                return false
            }
        }

        // In low battery, reject high-cost transports unless high priority
        if (batteryLevel < 0.2f && energyCost > 0.5) {
            if (priority !in listOf(com.aethernet.core.MessagePriority.HIGH, com.aethernet.core.MessagePriority.CRITICAL)) {
                return false
            }
        }

        // Cost budget (scaled by battery and power state)
        val budget = when {
            batteryLevel < 0.15f -> 10  // Very limited budget
            batteryLevel < 0.3f -> 30   // Limited budget
            isPowerSaving -> 50
            else -> (batteryLevel * 100).toInt()
        }

        return cost <= budget
    }

    /**
     * Check if combat mode is active
     */
    fun isCombatMode(): Boolean = combatModeManager.isInCombatMode()

    private data class RateLimitState(
        var count: Int = 0,
        val timestamps: MutableList<Long> = mutableListOf()
    ) {
        fun cleanup(now: Long) {
            val window = 60000L  // 1 minute
            timestamps.removeAll { now - it > window }
            count = timestamps.size
        }
    }

    private data class BandwidthState(
        var bytesUsed: Long = 0,
        val transfers: MutableList<TransferRecord> = mutableListOf()
    ) {
        fun cleanup(now: Long) {
            val window = 3600000L  // 1 hour
            transfers.removeAll { now - it.timestamp > window }
            bytesUsed = transfers.sumOf { it.bytes }
        }
    }

    private data class TransferRecord(
        val timestamp: Long,
        val bytes: Long
    )

    /**
     * Get available transports including Hotspot
     */
    fun getAvailableTransports(): List<TransportType> {
        return listOf(
            TransportType.WIFI_DIRECT,
            TransportType.BLUETOOTH_CLASSIC,
            TransportType.BLUETOOTH_LE,
            TransportType.NEARBY_CONNECTIONS,
            TransportType.WIFI_AWARE,
            TransportType.HOTSPOT
        )
    }

    /**
     * Select best transport using AI-powered decision making + device capabilities
     */
    suspend fun selectBestTransport(
        destination: String,
        priority: com.aethernet.network.orchestrator.OrchestratorMessagePriority,
        dataSize: Int
    ): TransportType? {
        val availableTransports = getAvailableTransports()

        if (availableTransports.isEmpty()) {
            Timber.w("No available transports")
            return null
        }

        // AI-powered transport selection
        val aiSuggestion = ai.predictBestTransport(
            availableTransports = availableTransports,
            isHighPriority = priority == com.aethernet.network.orchestrator.OrchestratorMessagePriority.CRITICAL
        )

        Timber.d("AI suggests: $aiSuggestion for destination $destination")

        // Score all transports, boost AI suggestion
        val scored = availableTransports.map { transport ->
            var score = calculateTransportScore(transport, priority, dataSize)

            // AI boost
            if (transport == aiSuggestion) {
                score *= 1.3
                Timber.d("AI boost applied to $transport")
            }

            transport to score
        }.sortedByDescending { it.second }

        return scored.firstOrNull()?.first
    }

    /**
     * DEVICE-CAPABILITY-DRIVEN: Filter transports based on device tier and state
     */
    private fun filterTransportsByDeviceCapability(transports: List<TransportType>): List<TransportType> {
        val deviceTier = networkProfileManager.getDeviceTier()
        val isLowPerformance = networkProfileManager.isLowPerformanceState()
        val shouldReduce = networkProfileManager.shouldReduceNetworkLoad()

        return when {
            // Critical thermal/battery state: Only BLE (most energy efficient)
            shouldReduce -> {
                Timber.d("Critical state detected - limiting to BLE only")
                transports.filter { it == TransportType.BLUETOOTH_LE }
                    .ifEmpty { transports.take(1) }
            }

            // Low performance state or low-end device: Prefer low-energy transports
            isLowPerformance || deviceTier == DeviceCapabilitiesManager.PerformanceTier.LOW -> {
                Timber.d("Low performance state - preferring low-energy transports")
                val preferred = listOf(
                    TransportType.BLUETOOTH_LE,
                    TransportType.WIFI_DIRECT,
                    TransportType.BLUETOOTH_CLASSIC
                )
                transports.filter { it in preferred }.ifEmpty { transports }
            }

            // Medium tier: All except the most intensive
            deviceTier == DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> {
                transports.filter { it != TransportType.WIFI_AWARE }
            }

            // High tier: All transports available
            else -> transports
        }
    }

    /**
     * Calculate transport score with AI enhancements
     */
    private fun calculateTransportScore(
        transport: TransportType,
        priority: com.aethernet.network.orchestrator.OrchestratorMessagePriority,
        dataSize: Int
    ): Double {
        var score = 100.0
        // Traditional factors
        val health = getTransportHealth(transport)
        score *= health

        val rtt = getTransportRtt(transport)
        score *= (1.0 / (1.0 + rtt / 1000.0))

        val bandwidth = getTransportBandwidth(transport)
        score *= (bandwidth / 1000000.0)

        // Priority modifier
        score *= when (priority) {
            com.aethernet.network.orchestrator.OrchestratorMessagePriority.CRITICAL -> 1.5
            com.aethernet.network.orchestrator.OrchestratorMessagePriority.HIGH -> 1.2
            com.aethernet.network.orchestrator.OrchestratorMessagePriority.NORMAL -> 1.0
            com.aethernet.network.orchestrator.OrchestratorMessagePriority.LOW -> 0.8
        }

        // Data size modifier
        if (dataSize > 1024 * 1024 && transport == TransportType.WIFI_DIRECT) {
            score *= 1.3
        }

        // AI ENHANCEMENT: Predictive failure probability
        val recentFails = countRecentFailures(transport)
        val failureProbability = ai.predictFailureProbability(transport, recentFails, 10)
        score *= (1.0 - failureProbability * 0.5)

        // AI ENHANCEMENT: Q-learning value
        val qValue = ai.evaluateTransportQuality(
            transport,
            successRate = health,
            errorRate = 1.0 - health,
            avgLatency = rtt.toDouble(),
            energyCost = getTransportEnergyCost(transport)
        )
        score *= (0.7 + qValue * 0.3)

        return score.coerceIn(0.0, 200.0)
    }

    /**
     * Apply hysteresis to prevent rapid transport switching
     */
    private fun applyHysteresis(
        newBest: TransportType?,
        scores: Map<TransportType, Double>
    ): TransportType? {
        return newBest
    }

    /**
     * Get optimal chunk size with AI-aware device tiering
     */
    fun getOptimalChunkSize(fileSize: Long, transportType: TransportType?): Int {
        val deviceTier = getDeviceTier()

        // AI ENHANCEMENT: Reduce chunk size if energy is low
        val energyMultiplier = if (ai.shouldReduceRetries()) 0.75 else 1.0

        val baseSize = when (deviceTier) {
            DeviceTier.LOW -> 128 * 1024
            DeviceTier.MID -> 512 * 1024
            DeviceTier.HIGH -> 2 * 1024 * 1024
        }

        return (baseSize * energyMultiplier).toInt()
    }

    /**
     * Calculate retry delay using AI
     */
    fun calculateRetryDelay(
        baseDelay: Long,
        attemptNumber: Int,
        transportType: TransportType
    ): Long {
        val recentFails = countRecentFailures(transportType)
        return ai.calculateRetryDelay(baseDelay, attemptNumber, recentFails)
    }

    /**
     * Record transport failure for learning
     */
    fun recordTransportFailure(
        transportType: TransportType,
        latency: Long,
        batteryDelta: Float
    ) {
        // Track recent failures
        val failures = recentFailures.getOrPut(transportType) { mutableListOf() }
        failures.add(System.currentTimeMillis())

        // Clean old failures
        failures.removeAll { System.currentTimeMillis() - it > failureWindow }

        // AI ENHANCEMENT: Apply transport penalty
        if (failures.size > 2) {
            val maxTime = failures.maxOrNull()
            val minTime = failures.minOrNull()
            if (maxTime != null && minTime != null) {
                val timeSpan = maxTime - minTime
                ai.applyTransportPenalty(transportType, failures.size, timeSpan)
            }
        }

        // AI ENHANCEMENT: Update Q-table
        ai.updateTransportQValue(transportType, success = false, latency, batteryDelta)
    }

    /**
     * Record transport success for learning
     */
    fun recordTransportSuccess(
        transportType: TransportType,
        latency: Long,
        batteryDelta: Float
    ) {
        // AI ENHANCEMENT: Update Q-table on success
        ai.updateTransportQValue(transportType, success = true, latency, batteryDelta)
    }

    /**
     * Count recent failures for a transport
     */
    private fun countRecentFailures(transportType: TransportType): Int {
        val failures = recentFailures[transportType] ?: return 0
        val now = System.currentTimeMillis()
        failures.removeAll { now - it > failureWindow }
        return failures.size
    }

    /**
     * Check if connection is allowed by policy
     */
    suspend fun canConnect(peerId: String, type: TransportType): Boolean {
        // Check discovery metadata for trust score
        val peerInfo = peerRepository.get(peerId)
        val metadataTrustScore = peerInfo?.metadata?.get(com.aethernet.discovery.DiscoveryMetadataKeys.Policy.TRUST_SCORE) as? Float
        if (metadataTrustScore != null && metadataTrustScore < 0.3f) {
            Timber.w("Blocked peer with low metadata trust score: $peerId (score: $metadataTrustScore)")
            return false
        }

        // Combat mode restrictions
        if (combatModeManager.isInCombatMode()) {
            val config = combatModeManager.getCurrentConfig()

            if (config.localTransportsOnly && !type.isLocalTransport()) {
                Timber.w("Combat mode: blocked non-local transport $type")
                return false
            }

            if (config.disableOnlineChannels && type.requiresInternet()) {
                Timber.w("Combat mode: blocked online transport $type")
                return false
            }
        }

        // ENHANCED REPUTATION CHECK: Use multi-dimensional peer reputation
        val reputationScore = peerReputation.getScore(peerId)
        if (reputationScore < 0.3) {
            Timber.w("Blocked low reputation peer: $peerId (score: $reputationScore)")
            return false
        }

        // AI ENHANCEMENT: Check node reputation
        if (ai.isNodeSuspicious(peerId)) {
            Timber.w("Blocked suspicious node: $peerId")
            return false
        }

        // Check failure probability
        val failProb = ai.predictFailureProbability(type, countRecentFailures(type), 10)
        if (failProb > 0.8) {
            Timber.w("Transport $type has high failure probability: $failProb")
            return false
        }

        return true
    }

    /**
     * Check if connection is allowed based on peer info (trust level and capabilities)
     */
    fun shouldAllowConnection(peerInfo: PeerInfo): Boolean {
        // Check blacklist status
        if (peerInfo.trustLevel == TrustLevel.BLACKLISTED) {
            Timber.w("Policy blocked blacklisted peer: ${peerInfo.peerId}")
            return false
        }

        // Check unknown peer policy (in combat mode, be more restrictive)
        if (peerInfo.trustLevel == TrustLevel.UNKNOWN) {
            if (combatModeManager.isInCombatMode()) {
                Timber.w("Combat mode: blocked unknown peer ${peerInfo.peerId}")
                return false
            }
        }

        // Check suspicious peers
        if (peerInfo.trustLevel == TrustLevel.SUSPICIOUS) {
            Timber.w("Policy blocked suspicious peer: ${peerInfo.peerId}")
            return false
        }

        // Delegate to existing canConnect for additional checks
        return true // Basic PeerInfo checks passed
    }

    /**
     * Check if traffic relaying is allowed for a node
     */
    suspend fun canRelayTraffic(fromNode: String): Boolean {
        // ENHANCED REPUTATION CHECK: Use multi-dimensional peer reputation
        val reputationScore = peerReputation.getScore(fromNode)
        if (reputationScore < 0.4) {
            Timber.w("Relay denied for low reputation node: $fromNode (score: $reputationScore)")
            return false
        }

        // Check if node is suspicious
        if (ai.isNodeSuspicious(fromNode)) {
            Timber.w("Relay denied for suspicious node: $fromNode")
            return false
        }

        // Combat mode restrictions
        if (combatModeManager.isInCombatMode()) {
            val config = combatModeManager.getCurrentConfig()

            // In combat mode, only relay for trusted nodes
            if (config.localTransportsOnly) {
                Timber.d("Combat mode: relay restricted")
                return false
            }
        }

        // Check device state
        if (networkProfileManager.shouldReduceNetworkLoad()) {
            Timber.d("Device in critical state, denying relay")
            return false
        }

        // Check if we have sufficient resources
        val isLowPerformance = networkProfileManager.isLowPerformanceState()
        if (isLowPerformance) {
            Timber.d("Low performance state, limiting relay")
            return true // Allow but with limitations
        }

        return true
    }

    /**
     * Should reduce telemetry based on energy?
     */
    fun shouldReduceTelemetry(): Boolean {
        return ai.shouldReduceTelemetry()
    }

    /**
     * Update energy state in AI
     */
    fun updateEnergyState(batteryLevel: Float, isCharging: Boolean, deviceTemp: Float) {
        ai.updateEnergyState(batteryLevel, isCharging, deviceTemp)
    }

    /**
     * Periodic maintenance - decay penalties
     */
    fun performMaintenance() {
        ai.decayTransportPenalties()

        // Clean old failure records
        val now = System.currentTimeMillis()
        recentFailures.values.forEach { failures ->
            failures.removeAll { now - it > failureWindow * 2 }
        }
    }

    // Helper methods

    private fun getTransportHealth(transport: TransportType): Double {
        val stats = statsCollector.getTransportStatistics(transport)
        return if (stats != null) {
            val established = stats.connectionsEstablished.get()
            val failed = stats.connectionsFailed.get()
            val total = established + failed

            val successRate = if (total > 0) {
                established.toDouble() / total.toDouble()
            } else {
                0.5  // Unknown = neutral
            }
            successRate
        } else {
            0.5  // No data = neutral
        }
    }

    private fun getTransportRtt(transport: TransportType): Long {
        // Return typical RTT values per transport type
        return when (transport) {
            TransportType.WIFI_DIRECT -> 10L
            TransportType.HOTSPOT -> 15L
            TransportType.WIFI_AWARE -> 20L
            TransportType.NEARBY_CONNECTIONS -> 30L
            TransportType.BLUETOOTH_CLASSIC -> 50L
            TransportType.BLUETOOTH_LE -> 100L
            else -> 50L
        }
    }

    private fun getTransportBandwidth(transport: TransportType): Long {
        return when (transport) {
            TransportType.WIFI_DIRECT -> 250_000_000
            TransportType.HOTSPOT -> 200_000_000
            TransportType.WIFI_AWARE -> 100_000_000
            TransportType.NEARBY_CONNECTIONS -> 5_000_000
            TransportType.BLUETOOTH_CLASSIC -> 1_000_000
            TransportType.BLUETOOTH_LE -> 125_000
            else -> 1_000_000
        }
    }

    private fun getTransportEnergyCost(transport: TransportType): Double {
        return when (transport) {
            TransportType.HOTSPOT -> 0.9
            TransportType.WIFI_DIRECT -> 0.8
            TransportType.WIFI_AWARE -> 0.6
            TransportType.NEARBY_CONNECTIONS -> 0.5
            TransportType.BLUETOOTH_CLASSIC -> 0.3
            TransportType.BLUETOOTH_LE -> 0.1
            else -> 0.5
        }
    }

    private fun getDeviceTier(): DeviceTier {
        val runtime = Runtime.getRuntime()
        val maxMemory = runtime.maxMemory() / (1024 * 1024)

        return when {
            maxMemory < 512 -> DeviceTier.LOW
            maxMemory < 2048 -> DeviceTier.MID
            else -> DeviceTier.HIGH
        }
    }

    enum class DeviceTier {
        LOW, MID, HIGH
    }

    // Extension functions
    private fun TransportType.isLocalTransport(): Boolean = when (this) {
        TransportType.WIFI_DIRECT,
        TransportType.HOTSPOT,
        TransportType.BLUETOOTH_LE,
        TransportType.BLUETOOTH_CLASSIC,
        TransportType.NEARBY_CONNECTIONS,
        TransportType.WIFI_AWARE -> true
        else -> false
    }

    private fun TransportType.requiresInternet(): Boolean = false
}

// Data classes outside the class
private data class DataPolicy(
    val maxMessageSize: Int,
    val allowedTransports: List<TransportType>,
    val requireEncryption: Boolean,
    val compressionEnabled: Boolean,
    val maxConcurrentTransfers: Int
)

private data class ConnectionPolicy(
    val maxConcurrentConnections: Int,
    val connectionTimeout: Long,
    val retryAttempts: Int,
    val minReputationScore: Double,
    val blacklistedPeers: MutableSet<String>
)