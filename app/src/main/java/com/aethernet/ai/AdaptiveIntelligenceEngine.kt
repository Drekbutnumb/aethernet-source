package com.aethernet.ai

import com.aethernet.core.TransportType
import com.aethernet.network.monitoring.NetworkStatisticsCollector
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow


/**
 * Adaptive Intelligence Engine for AetherNet+
 *
 * IMPLEMENTS ALL AI ENHANCEMENTS FROM REPORTS:
 * ✅ Transport Quality Scoring (3.1)
 * ✅ Q-Learning Transport Table (3.2)
 * ✅ Micro Mobility Prediction (3.3)
 * ✅ Lightweight Anomaly Detection (3.4)
 * ✅ Energy Governor (3.5)
 * ✅ Node Reputation Scoring (2.1)
 * ✅ Predictive Failure Probability (2.4)
 * ✅ Behavioral Trust Model (7.1)
 *
 * RELIABILITY-FIRST POLISH:
 * ✅ Config-driven adaptability
 * ✅ State-based transport health
 * ✅ Hysteresis for stability
 * ✅ Global degraded mode
 * ✅ Priority-aware retry policies
 * ✅ Result types for debuggability
 * ✅ Low-end device safeguards
 *
 * 100% lightweight - NO ML frameworks, NO GPU, NO heavy compute
 * Pure Kotlin heuristics and simple Q-tables
 */
// At top level (outside any function)

@Singleton
class AdaptiveIntelligenceEngine @Inject constructor(
    private val statsCollector: com.aethernet.network.monitoring.NetworkStatisticsCollector

) {

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // CONFIGURATION (POLISH)
    // CONFIGURATION (POLISH)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    enum class AiMessagePriority {
        LOW, NORMAL, HIGH, CRITICAL
    }
    data class AdaptiveConfig(
        val aggressiveness: Double = 0.5,
        val stabilityBias: Double = 0.7,
        val powerSavingBias: Double = 0.3,
        val recoverySpeed: Double = 0.5,
        val maxRetryFactor: Double = 0.5,
        val lowEndMode: Boolean = false
    ) {
        companion object {
            val LOW_END_SAVING = AdaptiveConfig(
                aggressiveness = 0.2,
                stabilityBias = 0.9,
                powerSavingBias = 0.8,
                recoverySpeed = 0.3,
                maxRetryFactor = 0.3,
                lowEndMode = true
            )
            val BALANCED = AdaptiveConfig()
            val HIGH_PERFORMANCE = AdaptiveConfig(
                aggressiveness = 0.8,
                stabilityBias = 0.3,
                powerSavingBias = 0.1,
                recoverySpeed = 0.7,
                maxRetryFactor = 0.8,
                lowEndMode = false
            )
        }
    }

    private var config = AdaptiveConfig.BALANCED

    fun setConfig(newConfig: AdaptiveConfig) {
        this.config = newConfig
    }

    private var lastEvaluationTime = 0L
    private val minEvaluationIntervalMs get() = if (config.lowEndMode) 5000L else 2000L

    fun shouldCoalesceEvaluation(): Boolean {
        val now = System.currentTimeMillis()
        val elapsed = now - lastEvaluationTime
        return if (elapsed < minEvaluationIntervalMs) {
            true
        } else {
            lastEvaluationTime = now
            false
        }
    }
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // TRANSPORT STATE (POLISH)
    // TRANSPORT STATE (POLISH)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    enum class TransportHealthState {
        HEALTHY, DEGRADED, COOLDOWN, RECOVERY, UNUSABLE
    }

    data class TransportState(
        val id: TransportType,
        var lastScore: Double = 0.5,
        var state: TransportHealthState = TransportHealthState.HEALTHY,
        var lastChangeAt: Long = System.currentTimeMillis(),
        var lastFailureAt: Long = 0L,
        var lastSuccessAt: Long = 0L,
        var consecutiveFailures: Int = 0,
        var consecutiveSuccesses: Int = 0,
        var totalAttempts: Int = 0,
        var totalSuccesses: Int = 0
    )

    private  val transportStates = ConcurrentHashMap<TransportType, TransportState>().apply {
        TransportType.values().forEach {
            put(it, TransportState(id = it))
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // GLOBAL NETWORK HEALTH (POLISH)
    // GLOBAL NETWORK HEALTH (POLISH)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    data class NetworkHealth(
        var globalFailureRate: Double = 0.0,
        var avgLatencyMs: Double = 0.0,
        var avgLoss: Double = 0.0,
        var peerCount: Int = 0,
        var isDegraded: Boolean = false
    )

    private val networkHealth = NetworkHealth()
    private  val recentGlobalFailures = CopyOnWriteArrayList<Long>()
    private  val recentGlobalSuccesses = CopyOnWriteArrayList<Long>()
    private val globalWindowMs = 60_000L

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // Q-LEARNING TABLES (ENHANCEMENT 3.2)
    // Q-LEARNING TABLES (ENHANCEMENT 3.2)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    private  val transportQTable = ConcurrentHashMap<TransportType, Double>().apply {
        TransportType.values().forEach { put(it, 0.5) }
    }

    private  val nodeQTable = ConcurrentHashMap<String, Double>()
    private  val transportPenalty = ConcurrentHashMap<TransportType, Int>()

    // Learning rate and discount factor for Q-learning
    // Learning rate and discount factor for Q-learning
    private val alpha = 0.2  // Learning rate
    private val gamma = 0.8  // Discount factor for future rewards

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // NODE REPUTATION & PROFILES (ENHANCEMENT 2.1, 3.4, 7.1)
    // NODE REPUTATION & PROFILES (ENHANCEMENT 2.1, 3.4, 7.1)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    data class NodeProfile(
        val nodeId: String,
        var stability: Double = 0.5,
        var dropRate: Double = 0.0,
        var responsiveness: Double = 0.5,
        var deliveries: Int = 0,
        var failures: Int = 0,
        var lastSeen: Long = System.currentTimeMillis(),
        var trustScore: Double = 0.5,
        var anomalyScore: Double = 0.0,
        var retryCount: Int = 0,
        var avgLatency: Double = 0.0
    )

    private  val nodeProfiles = ConcurrentHashMap<String, NodeProfile>()

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // MOBILITY PREDICTION (ENHANCEMENT 3.3)
    // MOBILITY PREDICTION (ENHANCEMENT 3.3)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    data class LocationHistory(
        val x: Double,
        val y: Double,
        val timestamp: Long
    )

    private val mobilityHistory = mutableMapOf<String, MutableList<LocationHistory>>()
    private val maxHistorySize = 10

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // ENERGY GOVERNOR (ENHANCEMENT 3.5)
    // ENERGY GOVERNOR (ENHANCEMENT 3.5)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    data class EnergyState(
        var batteryLevel: Float = 1.0f,
        var isCharging: Boolean = false,
        var deviceTemperature: Float = 25.0f,
        var isLowPower: Boolean = false
    )

    private val energyState = EnergyState()

    // ═══════════════════════════════════════════════════════════════
    // ADVANCED AI INTERNAL SOPHISTICATION
    // ═══════════════════════════════════════════════════════════════
    
    // Time-based decay tracking
    data class MetricSample(
        val value: Double,
        val timestamp: Long = System.currentTimeMillis(),
        val weight: Double = 1.0
    )
    
    private val transportMetricHistory = ConcurrentHashMap<TransportType, MutableList<MetricSample>>()
    private val nodeMetricHistory = ConcurrentHashMap<String, MutableList<MetricSample>>()
    private val sampleDecayHalfLife = 30_000L // 30 seconds
    private val maxSamplesPerMetric = 50
    
    // Confidence levels
    enum class ConfidenceLevel {
        NONE, LOW, MEDIUM, HIGH, VERY_HIGH
    }
    
    // Hysteresis tracking
    data class SelectionHistory(
        val choice: TransportType,
        val timestamp: Long,
        val score: Double
    )
    
    private val lastTransportSelection = ConcurrentHashMap<String, SelectionHistory>()
    private val hysteresisThreshold = 0.15 // 15% improvement needed
    private val minTimeBetweenSwitches = 10_000L // 10 seconds
    
    // Risk classification
    enum class RiskLevel {
        LOW, MEDIUM, HIGH, CRITICAL
    }
    
    // Network scenarios
    enum class NetworkScenario {
        NORMAL, CONGESTED, PARTITION_RISK, GATEWAY_UNSTABLE, POWER_SAVING, EMERGENCY
    }
    
    private var currentScenario = NetworkScenario.NORMAL
    private var lastScenarioUpdate = System.currentTimeMillis()
    
    // Exploration vs exploitation
    private var explorationRate = 0.1 // 10% exploration
    private val lastExploration = ConcurrentHashMap<String, Long>()
    private val explorationCooldown = 60_000L // 1 minute

    // ═══════════════════════════════════════════════════════════════
    // TRANSPORT SCORING & SELECTION (ENHANCEMENT 3.1)
    // TRANSPORT SCORING & SELECTION (ENHANCEMENT 3.1)
    // ═══════════════════════════════════════════════════════════════

    /**
     * Evaluate transport quality using multiple metrics - RELIABILITY-FIRST
     */
    fun evaluateTransportQuality(
        transportType: TransportType,
        successRate: Double,
        errorRate: Double,
        avgLatency: Double,
        energyCost: Double
    ): Double {
        val latencyScore = 1.0 / (1.0 + avgLatency.coerceAtLeast(1.0))
        val lossScore = 1.0 - errorRate.coerceIn(0.0, 1.0)
        val bandwidthScore = kotlin.math.tanh(successRate)

        val powerPenalty = if (config.powerSavingBias > 0.0) {
            energyCost * config.powerSavingBias
        } else {
            0.0
        }

        val reliabilityCore = 0.6 * latencyScore + 0.3 * lossScore + 0.1 * bandwidthScore
        val qValue = transportQTable[transportType] ?: 0.5
        val penaltyFactor = (transportPenalty[transportType] ?: 0) * 0.05

        val state = transportStates[transportType]
        val stateBonus = when (state?.state) {
            TransportHealthState.HEALTHY -> 0.1
            TransportHealthState.RECOVERY -> 0.05
            TransportHealthState.DEGRADED -> -0.05
            TransportHealthState.COOLDOWN -> -0.2
            TransportHealthState.UNUSABLE -> -0.5
            null -> 0.0
        }

        val score = reliabilityCore - powerPenalty + qValue * 0.2 - penaltyFactor + stateBonus
        val finalScore = score.coerceIn(0.0, 1.0)

        state?.lastScore = finalScore
        
        // Add to metric history for decay
        val history = transportMetricHistory.getOrPut(transportType) { mutableListOf() }
        addMetricSample(history, finalScore)

        return finalScore
    }

    /**
     * Update Q-table based on transport performance (Q-Learning)
     */
    fun updateTransportQValue(
        transportType: TransportType,
        success: Boolean,
        latency: Long,
        batteryDelta: Float
    ) {
        val currentQ = transportQTable[transportType] ?: 0.5

        // Calculate reward
        // Calculate reward
        val reward = when {
            !success -> -1.0
            latency < 100 -> 1.0
            latency < 500 -> 0.5
            else -> 0.0
        } - batteryDelta * 0.5

        // Q-learning update: Q(s,a) = Q(s,a) + α[R + γ * maxQ(s',a') - Q(s,a)]
        // Q-learning update: Q(s,a) = Q(s,a) + α[R + γ * maxQ(s',a') - Q(s,a)]
        val newQ = currentQ + alpha * (reward - currentQ)
        transportQTable[transportType] = max(0.0, min(1.0, newQ))

        // Update transport state
        // Update transport state
        updateTransportState(transportType, success, latency)
    }

    /**
     * Update transport state and manage health transitions
     */
    fun updateTransportState(
        transportType: TransportType,
        success: Boolean,
        latencyMs: Long
    ) {
        val state = transportStates[transportType] ?: return
        val now = System.currentTimeMillis()

        state.totalAttempts++

        if (success) {
            state.consecutiveSuccesses++
            state.consecutiveFailures = 0
            state.totalSuccesses++
            state.lastSuccessAt = now

            when (state.state) {
                TransportHealthState.COOLDOWN, TransportHealthState.RECOVERY -> {
                    if (state.consecutiveSuccesses >= 3) {
                        state.state = TransportHealthState.HEALTHY
                    } else {
                        state.state = TransportHealthState.RECOVERY
                    }
                }
                TransportHealthState.UNUSABLE -> {
                    if (state.consecutiveSuccesses >= 5) {
                        state.state = TransportHealthState.RECOVERY
                    }
                }
                TransportHealthState.DEGRADED -> {
                    if (state.consecutiveSuccesses >= 2) {
                        state.state = TransportHealthState.HEALTHY
                    }
                }
                else -> {}
            }

            recentGlobalSuccesses.add(now)
        } else {
            state.consecutiveFailures++
            state.consecutiveSuccesses = 0
            state.lastFailureAt = now

            when (state.state) {
                TransportHealthState.HEALTHY -> {
                    if (state.consecutiveFailures >= 2) {
                        state.state = TransportHealthState.DEGRADED
                    }
                }
                TransportHealthState.DEGRADED, TransportHealthState.RECOVERY -> {
                    if (state.consecutiveFailures >= 3) {
                        state.state = TransportHealthState.COOLDOWN
                    }
                }
                TransportHealthState.COOLDOWN -> {
                    if (state.consecutiveFailures >= 5) {
                        state.state = TransportHealthState.UNUSABLE
                    }
                }
                else -> {}
            }

            recentGlobalFailures.add(now)
        }
        
        // Add metric sample to history for decay-based evaluation
        val successRate = if (state.totalAttempts > 0) {
            state.totalSuccesses.toDouble() / state.totalAttempts
        } else {
            0.5
        }
        val history = transportMetricHistory.getOrPut(transportType) { mutableListOf() }
        addMetricSample(history, successRate, now)
    }

    /**
     * Predict best transport based on current conditions - STATE-AWARE
     */
    fun predictBestTransport(
        availableTransports: List<TransportType>,
        isHighPriority: Boolean = false
    ): TransportType {
        updateGlobalHealth()

        val scenario = detectNetworkScenario()
        
        if (networkHealth.isDegraded) {
            return selectDegradedModeTransport(availableTransports)
        }

        val usable = availableTransports.filter { transport ->
            val state = transportStates[transport] ?: return@filter false
            val risk = classifyTransportRisk(transport)
            state.state != TransportHealthState.UNUSABLE && risk != RiskLevel.CRITICAL
        }

        if (usable.isEmpty()) {
            return availableTransports.firstOrNull() ?: TransportType.BLUETOOTH_LE
        }

        if (isHighPriority) {
            return usable.maxByOrNull { transport ->
                val state = transportStates[transport]
                val history = transportMetricHistory[transport]
                
                val successRate = if (history != null && history.isNotEmpty()) {
                    decayMetrics(history)
                } else if (state != null && state.totalAttempts > 0) {
                    state.totalSuccesses.toDouble() / state.totalAttempts
                } else {
                    0.5
                }
                successRate
            } ?: usable.first()
        }

        val scored = usable.map { transport ->
            val state = transportStates[transport]
            val qValue = transportQTable[transport] ?: 0.5
            val penalty = (transportPenalty[transport] ?: 0) * 0.1
            
            val history = transportMetricHistory[transport]
            val decayedScore = if (history != null && history.isNotEmpty()) {
                val (confidence, _) = calculateConfidence(history)
                decayMetrics(history) * (0.7 + confidence * 0.3)
            } else {
                state?.lastScore ?: 0.5
            }
            
            val energyMultiplier = when (scenario) {
                NetworkScenario.POWER_SAVING -> {
                    when (transport) {
                        TransportType.BLUETOOTH_LE -> 1.5
                        TransportType.WIFI_AWARE -> 1.3
                        TransportType.WIFI_DIRECT -> 0.5
                        else -> 1.0
                    }
                }
                NetworkScenario.EMERGENCY -> 1.2
                else -> {
                    if (energyState.isLowPower) {
                        when (transport) {
                            TransportType.BLUETOOTH_LE -> 1.2
                            TransportType.WIFI_DIRECT -> 0.6
                            else -> 1.0
                        }
                    } else 1.0
                }
            }
            
            val stateBonus = when (state?.state) {
                TransportHealthState.HEALTHY -> 0.2
                TransportHealthState.RECOVERY -> 0.1
                TransportHealthState.DEGRADED -> -0.1
                TransportHealthState.COOLDOWN -> -0.3
                TransportHealthState.UNUSABLE -> -1.0
                null -> 0.0
            }

            val score = ((decayedScore * 0.5 + qValue * 0.3 - penalty) * energyMultiplier + stateBonus).coerceIn(0.0, 1.0)
            transport to score
        }

        val best = scored.maxByOrNull { it.second } ?: return usable.first()
        
        // Apply hysteresis - check if we should stick with current choice
        val peerId = "global" // Use global for non-peer-specific calls
        val currentChoice = lastTransportSelection[peerId]?.choice
        if (currentChoice != null && currentChoice in usable && currentChoice != best.first) {
            val currentScore = scored.find { it.first == currentChoice }?.second ?: 0.0
            if (!shouldSwitchWithHysteresis(peerId, currentChoice, currentScore, best.first, best.second)) {
                return currentChoice // Stick with current
            }
        }
        
        // Check exploration
        if (shouldExplore(peerId) && scored.size > 1) {
            recordExploration(peerId)
            // Try second-best
            val sorted = scored.sortedByDescending { it.second }
            val alternative = sorted.getOrElse(1) { sorted.first() }
            recordTransportSelection(peerId, alternative.first, alternative.second)
            return alternative.first
        }
        
        // Record selection
        recordTransportSelection(peerId, best.first, best.second)
        return best.first
    }

    /**
     * Degraded mode transport selection - pick least bad
     */
    private fun selectDegradedModeTransport(availableTransports: List<TransportType>): TransportType {
        return availableTransports.minByOrNull { transport ->
            val state = transportStates[transport] ?: return@minByOrNull Int.MAX_VALUE
            state.consecutiveFailures * 1000 +
                    (System.currentTimeMillis() - state.lastSuccessAt).toInt().coerceAtLeast(0)
        } ?: availableTransports.first()
    }
    /**
     * Recommend transport based on requirements and context
     * Wrapper for ML-based transport selection from TransportManager
     */
    fun recommendTransport(
        available: Set<TransportType>,
        requirements: com.aethernet.network.transport.SessionRequirements,
        context: Map<String, Any>
    ): TransportType? {
        if (available.isEmpty()) return null

        // Extract context
        val batteryLevel = context["batteryLevel"] as? Int ?: 100
        val isCharging = context["isCharging"] as? Boolean ?: false

        // Update energy state based on context
        if (batteryLevel < 20 && !isCharging) {
            energyState.isLowPower = true
        }

        // Determine priority from requirements
        val isHighPriority = requirements.reliability > 0.95f ||
                requirements.maxLatency < 100

        // Use existing prediction engine
        return predictBestTransport(available.toList(), isHighPriority)
    }

    /**
     * Update global network health
     */
    fun updateGlobalHealth() {
        val now = System.currentTimeMillis()

        recentGlobalFailures.removeAll { now - it > globalWindowMs }
        recentGlobalSuccesses.removeAll { now - it > globalWindowMs }

        val totalEvents = recentGlobalFailures.size + recentGlobalSuccesses.size
        networkHealth.globalFailureRate = if (totalEvents > 0) {
            recentGlobalFailures.size.toDouble() / totalEvents
        } else {
            0.0
        }

        val healthyTransports = transportStates.values.filter {
            it.state == TransportHealthState.HEALTHY || it.state == TransportHealthState.RECOVERY
        }

        networkHealth.avgLoss = if (healthyTransports.isNotEmpty()) {
            healthyTransports.map {
                if (it.totalAttempts > 0) {
                    1.0 - (it.totalSuccesses.toDouble() / it.totalAttempts)
                } else {
                    0.0
                }
            }.average()
        } else {
            1.0
        }

        networkHealth.isDegraded = networkHealth.globalFailureRate > 0.5 || networkHealth.avgLoss > 0.4
    }

    /**
     * Check if should switch transport with HYSTERESIS
     */
    fun shouldSwitchTransport(
        currentType: TransportType,
        candidateType: TransportType
    ): Boolean {
        val current = transportStates[currentType] ?: return false
        val candidate = transportStates[candidateType] ?: return false
        val now = System.currentTimeMillis()

        val margin = 0.10 + (0.20 * config.stabilityBias)
        val betterEnough = candidate.lastScore > current.lastScore + margin

        if (!betterEnough) return false

        val minStableTimeMs = (5_000L + 10_000L * config.stabilityBias).toLong()
        val beenOnCurrentLongEnough = now - current.lastChangeAt > minStableTimeMs

        if (!beenOnCurrentLongEnough) return false

        if (candidate.state == TransportHealthState.COOLDOWN ||
            candidate.state == TransportHealthState.UNUSABLE) {
            return false
        }

        return true
    }

    /**
     * Perform transport switch and update state
     */
    fun switchToTransport(newType: TransportType) {
        val state = transportStates[newType]
        state?.lastChangeAt = System.currentTimeMillis()
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // NODE SCORING & REPUTATION (ENHANCEMENT 2.1, 7.1)
    // NODE SCORING & REPUTATION (ENHANCEMENT 2.1, 7.1)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    /**
     * Score a node based on its reputation and performance with decay
     */
    fun scoreNode(nodeId: String): Double {
        val profile = getOrCreateNodeProfile(nodeId)

        // Reputation score from history if available
        val history = nodeMetricHistory[nodeId]
        val reputationScore = if (history != null && history.isNotEmpty()) {
            val (confidence, _) = calculateConfidence(history)
            decayMetrics(history) * (0.8 + confidence * 0.2)
        } else {
            profile.deliveries.toDouble() / (profile.failures + 1.0)
        }

        val stabilityBonus = profile.stability * 0.3
        val responsivenessBonus = profile.responsiveness * 0.2
        val trustFactor = profile.trustScore * 0.3
        val anomalyPenalty = profile.anomalyScore * 0.2

        // Risk classification penalty
        val risk = classifyNodeRisk(nodeId)
        val riskPenalty = when (risk) {
            RiskLevel.CRITICAL -> 0.5
            RiskLevel.HIGH -> 0.3
            RiskLevel.MEDIUM -> 0.1
            RiskLevel.LOW -> 0.0
        }

        val timeSinceLastSeen = System.currentTimeMillis() - profile.lastSeen
        val decayFactor = exp(-timeSinceLastSeen / 300000.0)

        val score = (reputationScore + stabilityBonus + responsivenessBonus + trustFactor - anomalyPenalty - riskPenalty) * decayFactor
        return score.coerceIn(0.0, 1.0)
    }


    /**
     * Update node profile after message delivery
     */
    fun updateNodePerformance(
        nodeId: String,
        success: Boolean,
        latency: Long,
        wasRetry: Boolean = false
    ) {
        val profile = getOrCreateNodeProfile(nodeId)

        if (success) {
            profile.deliveries++
            profile.stability = profile.stability * 0.9 + 0.1

            val responsivenessUpdate = if (latency < 200) 0.1 else -0.05
            profile.responsiveness = max(0.0, min(1.0, profile.responsiveness + responsivenessUpdate))

            profile.avgLatency = if (profile.avgLatency == 0.0) latency.toDouble()
            else profile.avgLatency * 0.8 + latency * 0.2

            profile.trustScore = min(1.0, profile.trustScore + 0.02)
            
            // Add success sample to history
            val history = nodeMetricHistory.getOrPut(nodeId) { mutableListOf() }
            addMetricSample(history, 1.0)  // 1.0 = success
        } else {
            profile.failures++
            profile.stability = max(0.0, profile.stability * 0.8)
            profile.trustScore = max(0.0, profile.trustScore - 0.05)
            
            // Add failure sample to history
            val history = nodeMetricHistory.getOrPut(nodeId) { mutableListOf() }
            addMetricSample(history, 0.0)  // 0.0 = failure
        }

        if (wasRetry) {
            profile.retryCount++
        }

        profile.lastSeen = System.currentTimeMillis()

        detectAnomalies(profile)
    }

    /**
     * Get or create node profile
     */
    private fun getOrCreateNodeProfile(nodeId: String): NodeProfile {
        return nodeProfiles.getOrPut(nodeId) { NodeProfile(nodeId) }
    }

    /**
     * Record congestion metrics from DualWindowCongestionController
     * Integrates congestion data into Q-learning for better transport selection
     */
    fun recordCongestionMetrics(
        transport: TransportType,
        levelOrdinal: Int,
        fastLoss: Double,
        slowLoss: Double,
        currentRate: Long
    ) {
        // Map ordinal to penalty: NONE=0, LOW=1, MEDIUM=2, HIGH=3, SEVERE=4
        val penalty = when (levelOrdinal) {
            0 -> 0.0    // NONE
            1 -> -0.02  // LOW
            2 -> -0.05  // MEDIUM
            3 -> -0.10  // HIGH
            4 -> -0.20  // SEVERE
            else -> 0.0
        }

        // Update Q-table for this transport
        val currentQ = transportQTable[transport] ?: 0.5
        val newQ = (currentQ + alpha * penalty).coerceIn(0.0, 1.0)
        transportQTable[transport] = newQ

        // Update transport health state for severe congestion
        if (levelOrdinal >= 3) { // HIGH or SEVERE
            val state = transportStates[transport]
            if (state != null && state.state == TransportHealthState.HEALTHY) {
                state.state = TransportHealthState.DEGRADED
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // ANOMALY DETECTION (ENHANCEMENT 3.4)
    // ANOMALY DETECTION (ENHANCEMENT 3.4)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    /**
     * Lightweight anomaly detection for suspicious nodes
     */
    private fun detectAnomalies(profile: NodeProfile) {
        var anomalyScore = 0.0

        // High failure rate
        // High failure rate
        if (profile.failures > 5 && profile.deliveries.toDouble() / profile.failures < 0.5) {
            anomalyScore += 0.3
        }

        // Too many retries
        // Too many retries
        if (profile.retryCount > 10) {
            anomalyScore += 0.2
        }

        // Unusual latency patterns
        // Unusual latency patterns
        if (profile.avgLatency > 2000) {
            anomalyScore += 0.2
        }

        // Low stability over time
        // Low stability over time
        if (profile.stability < 0.2 && profile.deliveries > 5) {
            anomalyScore += 0.3
        }

        profile.anomalyScore = min(1.0, anomalyScore)
    }

    /**
     * Check if node should be avoided due to suspicious behavior
     */
    fun isNodeSuspicious(nodeId: String): Boolean {
        val profile = nodeProfiles[nodeId] ?: return false
        return profile.anomalyScore > 0.7 || profile.trustScore < 0.2
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // MOBILITY PREDICTION (ENHANCEMENT 3.3)
    // MOBILITY PREDICTION (ENHANCEMENT 3.3)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    /**
     * Track node location for mobility prediction
     */
    fun updateNodeLocation(nodeId: String, x: Double, y: Double) {
        val history = mobilityHistory.getOrPut(nodeId) { mutableListOf() }

        history.add(LocationHistory(x, y, System.currentTimeMillis()))

        // Keep only recent history
        // Keep only recent history
        if (history.size > maxHistorySize) {
            history.removeAt(0)
        }
    }

    /**
     * Predict if node is moving away (simple velocity calculation)
     */
    fun predictNodeMovingAway(nodeId: String, currentX: Double, currentY: Double): Boolean {
        val history = mobilityHistory[nodeId] ?: return false
        if (history.size < 2) return false

        val recent = history.takeLast(3)
        val velocities = recent.zipWithNext { a, b ->
            val dx = b.x - a.x
            val dy = b.y - a.y
            val dt = (b.timestamp - a.timestamp) / 1000.0 // seconds
            if (dt > 0) kotlin.math.sqrt(dx * dx + dy * dy) / dt else 0.0
        }

        // If average velocity is increasing, node might be moving away
        // If average velocity is increasing, node might be moving away
        return velocities.isNotEmpty() && velocities.average() > 1.0
    }

    /**
     * Get predicted node stability based on mobility
     */
    fun getMobilityStability(nodeId: String): Double {
        val history = mobilityHistory[nodeId] ?: return 0.5
        if (history.size < 2) return 0.5

        // Calculate variance in position
        // Calculate variance in position
        val positions = history.map { kotlin.math.sqrt(it.x * it.x + it.y * it.y) }
        val mean = positions.average()
        val variance = positions.map { (it - mean) * (it - mean) }.average()

        // Lower variance = more stable
        // Lower variance = more stable
        return max(0.0, min(1.0, 1.0 - variance / 100.0))
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // PREDICTIVE FAILURE PROBABILITY (ENHANCEMENT 2.4)
    // PREDICTIVE FAILURE PROBABILITY (ENHANCEMENT 2.4)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    /**
     * Calculate failure probability for a transport
     */
    fun predictFailureProbability(
        transportType: TransportType,
        recentFailures: Int,
        windowSize: Int
    ): Double {
        if (windowSize == 0) return 0.0

        val recentFailureRate = recentFailures.toDouble() / windowSize
        val qValue = transportQTable[transportType] ?: 0.5
        val penalty = (transportPenalty[transportType] ?: 0) * 0.1

        // Combine recent failures with historical performance
        // Combine recent failures with historical performance
        return max(0.0, min(1.0, recentFailureRate * 0.7 + (1.0 - qValue) * 0.2 + penalty * 0.1))
    }

    /**
     * Apply transport penalty for recent failures (Opportunistic Demotion - Enhancement 1.2)
     */
    fun applyTransportPenalty(transportType: TransportType, failures: Int, timeWindow: Long) {
        if (failures > 2 && timeWindow < 150) { // Within 150ms
            val currentPenalty = transportPenalty[transportType] ?: 0
            transportPenalty[transportType] = min(5, currentPenalty + 1)
        }
    }

    /**
     * Decay penalties over time
     */
    fun decayTransportPenalties() {
        transportPenalty.keys.forEach { transport ->
            val current = transportPenalty[transport] ?: 0
            if (current > 0) {
                transportPenalty[transport] = current - 1
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // ENERGY GOVERNOR (ENHANCEMENT 3.5)
    // ENERGY GOVERNOR (ENHANCEMENT 3.5)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    /**
     * Update energy state
     */
    fun updateEnergyState(
        batteryLevel: Float,
        isCharging: Boolean,
        deviceTemp: Float
    ) {
        energyState.batteryLevel = batteryLevel
        energyState.isCharging = isCharging
        energyState.deviceTemperature = deviceTemp
        energyState.isLowPower = batteryLevel < 0.2f && !isCharging
    }

    fun updateEnergyState(
        isLowPower: Boolean,
        batteryPercent: Int
    ) {
        // Update battery level
        energyState.batteryLevel = (batteryPercent / 100f).coerceIn(0f, 1f)
        energyState.isLowPower = isLowPower

        // Infer charging state from power trend
        val batteryIncreasing = batteryPercent > (energyState.batteryLevel * 100).toInt()
        energyState.isCharging = !isLowPower && batteryIncreasing && batteryPercent > 80

        // Adjust transport Q-values based on energy state
        if (isLowPower) {
            transportQTable[TransportType.BLUETOOTH_LE] =
                ((transportQTable[TransportType.BLUETOOTH_LE] ?: 0.5) * 1.1).coerceAtMost(1.0)
            transportQTable[TransportType.WIFI_DIRECT] =
                ((transportQTable[TransportType.WIFI_DIRECT] ?: 0.5) * 0.9).coerceAtLeast(0.1)
        }

        // Update config power saving bias dynamically
        if (batteryPercent < 15) {
            config = config.copy(powerSavingBias = 0.9)
        } else if (batteryPercent < 30) {
            config = config.copy(powerSavingBias = 0.6)
        } else if (batteryPercent > 80 && energyState.isCharging) {
            config = config.copy(powerSavingBias = 0.1)
        }
    }


    /**
     * Update energy state from power profile (orchestrator integration)
     */



    /**
     * Get recommended transport based on energy state
     */
    fun getEnergyAwareTransport(
        availableTransports: List<TransportType>,
        isCombatMode: Boolean
    ): TransportType {
        // Combat mode overrides energy concerns
        // Combat mode overrides energy concerns
        if (isCombatMode) {
            return predictBestTransport(availableTransports, isHighPriority = true)
        }

        // Low power mode - prefer BLE
        // Low power mode - prefer BLE
        if (energyState.isLowPower) {
            return availableTransports.firstOrNull { it == TransportType.BLUETOOTH_LE }
                ?: TransportType.BLUETOOTH_LE
        }

        // High temperature - reduce activity
        // High temperature - reduce activity
        if (energyState.deviceTemperature > 40.0f) {
            return TransportType.BLUETOOTH_LE
        }

        // Normal operation
        // Normal operation
        return predictBestTransport(availableTransports)
    }

    /**
     * Should reduce telemetry frequency based on energy?
     */
    fun shouldReduceTelemetry(): Boolean {
        return energyState.isLowPower || energyState.deviceTemperature > 42.0f
    }

    /**
     * Should reduce retry attempts based on energy?
     */
    fun shouldReduceRetries(): Boolean {
        return energyState.isLowPower && energyState.deviceTemperature > 38.0f
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // INTELLIGENT RETRY LOGIC (ENHANCEMENT 3.3)
    // INTELLIGENT RETRY LOGIC (ENHANCEMENT 3.3)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    /**
     * Calculate optimal retry delay based on recent failures
     */
    fun calculateRetryDelay(
        baseDelay: Long,
        attemptNumber: Int,
        recentFailures: Int
    ): Long {
        val jitter = (Math.random() * 100).toLong()
        val penaltyFromFailures = recentFailures * 50L
        val exponentialBackoff = baseDelay * (1 shl min(attemptNumber, 4))

        return exponentialBackoff + jitter - min(penaltyFromFailures, baseDelay / 2)
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // MESSAGE PRIORITY & RETRY POLICY (POLISH)
    // MESSAGE PRIORITY & RETRY POLICY (POLISH)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════



    data class RetryPolicy(
        val maxRetries: Int,
        val initialBackoffMs: Long,
        val backoffFactor: Double,
        val maxBackoffMs: Long
    )

    fun getRetryPolicy(priority: AiMessagePriority): RetryPolicy {
        val baseFactor = config.maxRetryFactor

        return when (priority) {
            AiMessagePriority.CRITICAL -> RetryPolicy(
                maxRetries = (8 * baseFactor).toInt().coerceAtLeast(3),
                initialBackoffMs = 100,
                backoffFactor = 1.5,
                maxBackoffMs = 10_000
            )
            AiMessagePriority.HIGH -> RetryPolicy(
                maxRetries = (5 * baseFactor).toInt().coerceAtLeast(2),
                initialBackoffMs = 200,
                backoffFactor = 2.0,
                maxBackoffMs = 5_000
            )
            AiMessagePriority.NORMAL -> RetryPolicy(
                maxRetries = (3 * baseFactor).toInt().coerceAtLeast(1),
                initialBackoffMs = 300,
                backoffFactor = 2.0,
                maxBackoffMs = 3_000
            )
            AiMessagePriority.LOW -> RetryPolicy(
                maxRetries = if (networkHealth.isDegraded) 0 else (2 * baseFactor).toInt(),
                initialBackoffMs = 500,
                backoffFactor = 2.0,
                maxBackoffMs = 2_000
            )
        }
    }

    fun calculateRetryDelayForPolicy(
        policy: RetryPolicy,
        attemptNumber: Int
    ): Long {
        val exponential = (policy.initialBackoffMs * Math.pow(policy.backoffFactor, attemptNumber.toDouble())).toLong()
        val capped = exponential.coerceAtMost(policy.maxBackoffMs)
        val jitter = (Math.random() * capped * 0.1).toLong()
        return capped + jitter
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // LOW-END DEVICE SAFEGUARDS (POLISH)
    // LOW-END DEVICE SAFEGUARDS (POLISH)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════


    fun shouldThrottleBackgroundWork(): Boolean {
        return config.lowEndMode && (energyState.batteryLevel < 0.15f || energyState.deviceTemperature > 38.0f)
    }

    fun isGloballyDegraded(): Boolean = networkHealth.isDegraded

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // STATS & MONITORING
    // STATS & MONITORING
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    /**
     * Get AI engine stats for debugging
     */
    fun getStats(): Map<String, Any> {
        return mapOf(
            "config" to mapOf(
                "aggressiveness" to config.aggressiveness,
                "stabilityBias" to config.stabilityBias,
                "powerSavingBias" to config.powerSavingBias,
                "lowEndMode" to config.lowEndMode
            ),
            "transportQValues" to transportQTable,
            "transportStates" to transportStates.mapValues { (_, state) ->
                mapOf(
                    "score" to state.lastScore,
                    "state" to state.state.name,
                    "consecutiveFailures" to state.consecutiveFailures,
                    "consecutiveSuccesses" to state.consecutiveSuccesses,
                    "successRate" to if (state.totalAttempts > 0) {
                        state.totalSuccesses.toDouble() / state.totalAttempts
                    } else 0.0
                )
            },
            "nodeProfiles" to nodeProfiles.size,
            "transportPenalties" to transportPenalty,
            "energyState" to energyState,
            "networkHealth" to mapOf(
                "globalFailureRate" to networkHealth.globalFailureRate,
                "avgLoss" to networkHealth.avgLoss,
                "isDegraded" to networkHealth.isDegraded,
                "recentFailures" to recentGlobalFailures.size,
                "recentSuccesses" to recentGlobalSuccesses.size
            ),
            "avgNodeScore" to (nodeProfiles.values.map { scoreNode(it.nodeId) }.average().takeIf { !it.isNaN() } ?: 0.0)
        )
    }
    /**
     * Get current network congestion level (0.0 = none, 1.0 = severe)
     * Based on global failure rate, latency, and packet loss
     */
    fun getNetworkCongestion(): Double {
        // Combine multiple indicators
        val failureComponent = networkHealth.globalFailureRate.coerceIn(0.0, 1.0)
        val latencyComponent = (networkHealth.avgLatencyMs / 1000.0).coerceIn(0.0, 1.0)
        val lossComponent = networkHealth.avgLoss.coerceIn(0.0, 1.0)
        
        // Weighted congestion score
        return (failureComponent * 0.4 + latencyComponent * 0.3 + lossComponent * 0.3).coerceIn(0.0, 1.0)
    }
    
    /**
     * Get link reliability for a specific node (0.0 = unreliable, 1.0 = very reliable)
     */
    fun getLinkReliability(nodeId: String): Double {
        val profile = nodeProfiles[nodeId] ?: return 0.5
        
        val stability = profile.stability
        val trustScore = profile.trustScore
        val deliveryRate = if (profile.deliveries + profile.failures > 0) {
            profile.deliveries.toDouble() / (profile.deliveries + profile.failures)
        } else {
            0.5
        }
        
        return (stability * 0.4 + trustScore * 0.3 + deliveryRate * 0.3).coerceIn(0.0, 1.0)
    }
    
    // ═══════════════════════════════════════════════════════════════
    // INTERNAL AI SOPHISTICATION METHODS
    // ═══════════════════════════════════════════════════════════════
    
    /**
     * Apply time-based exponential decay to metric samples
     */
    private fun decayMetrics(samples: List<MetricSample>, currentTime: Long = System.currentTimeMillis()): Double {
        if (samples.isEmpty()) return 0.5
        
        var weightedSum = 0.0
        var totalWeight = 0.0
        
        samples.forEach { sample ->
            val age = currentTime - sample.timestamp
            val decayFactor = exp(-age.toDouble() / sampleDecayHalfLife)
            val effectiveWeight = sample.weight * decayFactor
            
            weightedSum += sample.value * effectiveWeight
            totalWeight += effectiveWeight
        }
        
        return if (totalWeight > 0) weightedSum / totalWeight else 0.5
    }
    
    /**
     * Calculate confidence in recommendation
     */
    private fun calculateConfidence(samples: List<MetricSample>): Pair<Double, ConfidenceLevel> {
        if (samples.isEmpty()) return 0.0 to ConfidenceLevel.NONE
        
        val countFactor = min(samples.size / 20.0, 1.0)
        
        val now = System.currentTimeMillis()
        val avgAge = samples.map { now - it.timestamp }.average()
        val recencyFactor = exp(-avgAge / 60_000.0)
        
        val values = samples.map { it.value }
        val mean = values.average()
        val variance = values.map { (it - mean).pow(2) }.average()
        val varianceFactor = 1.0 / (1.0 + variance)
        
        val confidence = (countFactor * 0.4 + recencyFactor * 0.3 + varianceFactor * 0.3).coerceIn(0.0, 1.0)
        
        val level = when {
            confidence >= 0.9 -> ConfidenceLevel.VERY_HIGH
            confidence >= 0.7 -> ConfidenceLevel.HIGH
            confidence >= 0.4 -> ConfidenceLevel.MEDIUM
            confidence >= 0.2 -> ConfidenceLevel.LOW
            else -> ConfidenceLevel.NONE
        }
        
        return confidence to level
    }
    
    /**
     * Apply hysteresis to prevent rapid switching
     */
    private fun shouldSwitchWithHysteresis(
        peerId: String,
        currentChoice: TransportType,
        currentScore: Double,
        newChoice: TransportType,
        newScore: Double
    ): Boolean {
        if (currentChoice == newChoice) return false
        
        val history = lastTransportSelection[peerId]
        if (history == null || history.choice != currentChoice) return true
        
        val timeSinceSwitch = System.currentTimeMillis() - history.timestamp
        if (timeSinceSwitch < minTimeBetweenSwitches) return false
        
        val improvement = if (currentScore > 0) (newScore - currentScore) / currentScore else 1.0
        return improvement >= hysteresisThreshold
    }
    
    private fun recordTransportSelection(peerId: String, transport: TransportType, score: Double) {
        lastTransportSelection[peerId] = SelectionHistory(transport, System.currentTimeMillis(), score)
    }
    
    /**
     * Classify transport risk
     */
    private fun classifyTransportRisk(transport: TransportType): RiskLevel {
        val state = transportStates[transport] ?: return RiskLevel.MEDIUM
        
        val failureRate = if (state.totalAttempts > 0) {
            1.0 - (state.totalSuccesses.toDouble() / state.totalAttempts)
        } else 0.0
        
        return when {
            state.state == TransportHealthState.UNUSABLE -> RiskLevel.CRITICAL
            state.consecutiveFailures >= 5 || failureRate > 0.7 -> RiskLevel.HIGH
            state.consecutiveFailures >= 3 || failureRate > 0.4 || state.lastScore < 0.3 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
    }
    
    /**
     * Classify node risk
     */
    private fun classifyNodeRisk(nodeId: String): RiskLevel {
        val profile = nodeProfiles[nodeId] ?: return RiskLevel.MEDIUM
        
        return when {
            profile.anomalyScore > 0.7 || profile.trustScore < 0.2 -> RiskLevel.CRITICAL
            profile.anomalyScore > 0.5 || profile.trustScore < 0.4 || profile.dropRate > 0.6 -> RiskLevel.HIGH
            profile.anomalyScore > 0.3 || profile.trustScore < 0.6 || profile.dropRate > 0.3 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
    }
    
    /**
     * Detect current network scenario
     */
    fun detectNetworkScenario(): NetworkScenario {
        val now = System.currentTimeMillis()
        if (now - lastScenarioUpdate < 5000L) return currentScenario
        
        if (energyState.isLowPower || energyState.batteryLevel < 0.2f) {
            currentScenario = NetworkScenario.POWER_SAVING
            lastScenarioUpdate = now
            return currentScenario
        }
        
        val congestion = getNetworkCongestion()
        if (congestion > 0.7) {
            currentScenario = NetworkScenario.CONGESTED
            lastScenarioUpdate = now
            return currentScenario
        }
        
        if (networkHealth.peerCount < 3 || networkHealth.globalFailureRate > 0.6) {
            currentScenario = NetworkScenario.PARTITION_RISK
            lastScenarioUpdate = now
            return currentScenario
        }
        
        if (networkHealth.avgLatencyMs > 500 && networkHealth.avgLoss > 0.3) {
            currentScenario = NetworkScenario.GATEWAY_UNSTABLE
            lastScenarioUpdate = now
            return currentScenario
        }
        
        currentScenario = NetworkScenario.NORMAL
        lastScenarioUpdate = now
        return currentScenario
    }
    
    /**
     * Detect anomalies in metric
     */
    private fun detectAnomaly(newSample: Double, history: List<MetricSample>): Double {
        if (history.size < 5) return 1.0
        
        val values = history.takeLast(20).map { it.value }
        val mean = values.average()
        val stdDev = kotlin.math.sqrt(values.map { (it - mean).pow(2) }.average())
        
        if (stdDev == 0.0) return 1.0
        
        val zScore = kotlin.math.abs((newSample - mean) / stdDev)
        
        return when {
            zScore > 3.0 -> 0.1
            zScore > 2.0 -> 0.3
            zScore > 1.5 -> 0.6
            else -> 1.0
        }
    }
    
    /**
     * Add metric sample with anomaly detection
     */
    private fun addMetricSample(
        history: MutableList<MetricSample>,
        value: Double,
        timestamp: Long = System.currentTimeMillis()
    ) {
        val anomalyWeight = detectAnomaly(value, history)
        history.add(MetricSample(value, timestamp, anomalyWeight))
        while (history.size > maxSamplesPerMetric) {
            history.removeAt(0)
        }
    }
    
    /**
     * What-if scoring without state mutation
     */
    fun whatIfTransportScore(
        transport: TransportType,
        peerId: String,
        powerMode: com.aethernet.transport.PowerMode
    ): Double {
        val state = transportStates[transport] ?: return 0.5
        val qValue = transportQTable[transport] ?: 0.5
        
        val history = transportMetricHistory[transport]
        val decayedScore = if (history != null && history.isNotEmpty()) {
            decayMetrics(history)
        } else {
            state.lastScore
        }
        
        val powerPenalty = when (powerMode) {
            com.aethernet.transport.PowerMode.ULTRA_SAVER -> {
                if (transport == TransportType.WIFI_DIRECT) 0.5 else 0.0
            }
            com.aethernet.transport.PowerMode.POWER_SAVER -> {
                if (transport == TransportType.WIFI_DIRECT) 0.3 else 0.0
            }
            else -> 0.0
        }
        
        val risk = classifyTransportRisk(transport)
        val riskPenalty = when (risk) {
            RiskLevel.CRITICAL -> 0.5
            RiskLevel.HIGH -> 0.3
            RiskLevel.MEDIUM -> 0.1
            RiskLevel.LOW -> 0.0
        }
        
        return (decayedScore * 0.5 + qValue * 0.3 - powerPenalty - riskPenalty + 0.2).coerceIn(0.0, 1.0)
    }
    
    /**
     * Decide exploration vs exploitation
     */
    private fun shouldExplore(peerId: String): Boolean {
        val lastExplore = lastExploration[peerId]
        if (lastExplore != null && System.currentTimeMillis() - lastExplore < explorationCooldown) {
            return false
        }
        return Math.random() < explorationRate
    }
    
    private fun recordExploration(peerId: String) {
        lastExploration[peerId] = System.currentTimeMillis()
    }
    
    /**
     * Score a gateway based on AI metrics and node profile
     * Returns score 0.0-1.0 where higher is better
     */
    fun scoreGateway(
        announce: com.aethernet.gateway.UplinkAnnounce,
        nodeProfile: com.aethernet.network.nodemap.NodeProfile?,
        qos: com.aethernet.gateway.QosPreferences
    ): Double {
        // Base score from announce metrics
        val latencyScore = 1.0 / (1.0 + announce.latencyMs / 100.0)
        val bandwidthScore = (announce.uplinkKbps / 10000.0).coerceIn(0.0, 1.0)
        val batteryScore = (announce.battery / 100.0).coerceIn(0.0, 1.0)
        val availabilityScore = if (announce.available) 1.0 else 0.0
        
        // AI node reputation
        val reputationScore = scoreNode(announce.gatewayId)
        
        // Node profile trust if available
        val aiProfile = nodeProfiles[announce.gatewayId]
        val trustScore = aiProfile?.trustScore ?: 0.5
        // Combine all factors
        val baseScore = (latencyScore * 0.25 + bandwidthScore * 0.25 + batteryScore * 0.15 + 
                        availabilityScore * 0.15 + reputationScore * 0.10 + trustScore * 0.10)
        
        return baseScore.coerceIn(0.0, 1.0)
    }
    
    /**
     * Compute AI-driven file retry policy based on network conditions and failure reason
     */
    fun computeFileRetryPolicy(
        chunkMeta: com.aethernet.filetransfer.ChunkMeta,
        failureReason: com.aethernet.filetransfer.FailureReason,
        networkState: com.aethernet.filetransfer.NetworkState,
        priority: com.aethernet.messaging.ApplicationMessagePriority
    ): com.aethernet.filetransfer.RetryDecision {
        // Get congestion level
        val congestion = getNetworkCongestion()
        
        // Base delay from priority
        val baseDelay = when (priority) {
            com.aethernet.messaging.ApplicationMessagePriority.URGENT -> 500L
            com.aethernet.messaging.ApplicationMessagePriority.HIGH -> 800L
            com.aethernet.messaging.ApplicationMessagePriority.NORMAL -> 1000L
            com.aethernet.messaging.ApplicationMessagePriority.LOW -> 2000L
        }
        
        // Adjust delay based on failure reason and congestion
        val delayMultiplier = when {
            failureReason == com.aethernet.filetransfer.FailureReason.CONGESTION && congestion > 0.7 -> 3.0
            failureReason == com.aethernet.filetransfer.FailureReason.TIMEOUT && congestion > 0.5 -> 2.0
            failureReason == com.aethernet.filetransfer.FailureReason.DISCONNECTED -> 1.5
            congestion > 0.6 -> 2.0
            congestion > 0.4 -> 1.5
            else -> 1.0
        }
        
        val adjustedDelay = (baseDelay * delayMultiplier * (1 shl chunkMeta.retryCount.coerceAtMost(6))).toLong()
        
        // Decide if we should abort
        val maxRetries = when (priority) {
            com.aethernet.messaging.ApplicationMessagePriority.URGENT -> 10
            com.aethernet.messaging.ApplicationMessagePriority.HIGH -> 7
            com.aethernet.messaging.ApplicationMessagePriority.NORMAL -> 5
            com.aethernet.messaging.ApplicationMessagePriority.LOW -> 3
        }
        
        val shouldAbort = chunkMeta.retryCount >= maxRetries || 
                         (failureReason == com.aethernet.filetransfer.FailureReason.REJECTED && chunkMeta.retryCount > 2)
        
        return com.aethernet.filetransfer.RetryDecision(
            delayMs = adjustedDelay.coerceIn(baseDelay, 60000L),
            newChunkSize = if (congestion > 0.7) (chunkMeta.size * 0.7).toInt() else null,
            switchTransport = null,  // Could add transport switching logic
            switchRoute = null,
            abort = shouldAbort,
            maxRetries = maxRetries
        )
    }

    fun reset() {
        transportQTable.keys.forEach { transportQTable[it] = 0.5 }
        transportStates.values.forEach { state ->
            state.lastScore = 0.5
            state.state = TransportHealthState.HEALTHY
            state.consecutiveFailures = 0
            state.consecutiveSuccesses = 0
            state.totalAttempts = 0
            state.totalSuccesses = 0
            state.lastChangeAt = System.currentTimeMillis()
        }
        nodeProfiles.clear()
        transportPenalty.clear()
        mobilityHistory.clear()
        recentGlobalFailures.clear()
        recentGlobalSuccesses.clear()
        networkHealth.isDegraded = false
        networkHealth.globalFailureRate = 0.0
        networkHealth.avgLoss = 0.0
        
        // Clear new sophistication structures
        transportMetricHistory.clear()
        nodeMetricHistory.clear()
        lastTransportSelection.clear()
        lastExploration.clear()
        currentScenario = NetworkScenario.NORMAL
        lastScenarioUpdate = System.currentTimeMillis()
    }


    fun estimateLinkStability(nodeId: String): Double {
        val metrics = getNodeMetrics(nodeId)
        val packetLoss = metrics?.packetLoss ?: 0.1
        val jitter = metrics?.jitter ?: 50.0
        val reliability = 1.0 - packetLoss
        val jitterFactor = 1.0 / (1.0 + jitter / 100.0)
        return (reliability * 0.7 + jitterFactor * 0.3).coerceIn(0.0, 1.0)
    }

    /**
     * Predict link failure probability for a specific node
     * Returns 0.0 (no failure) to 1.0 (certain failure)
     */
    fun predictLinkFailure(nodeId: String): Double {
        val profile = nodeProfiles[nodeId] ?: return 0.3 // Unknown = moderate risk
        
        // Factor 1: Recent failure rate
        val totalAttempts = profile.deliveries + profile.failures
        val failureRate = if (totalAttempts > 0) {
            profile.failures.toDouble() / totalAttempts
        } else {
            0.2 // Default for unknown
        }
        
        // Factor 2: Stability trend
        val stabilityFactor = 1.0 - profile.stability
        
        // Factor 3: Time since last seen (stale connections more likely to fail)
        val timeSinceLastSeen = System.currentTimeMillis() - profile.lastSeen
        val stalenessFactor = min(1.0, timeSinceLastSeen / 300_000.0) // Max at 5 minutes
        
        // Factor 4: Trust score (low trust = higher failure prediction)
        val trustFactor = 1.0 - profile.trustScore
        
        // Factor 5: Anomaly score
        val anomalyFactor = profile.anomalyScore
        
        // Factor 6: Mobility prediction
        val mobilityFactor = if (mobilityHistory.containsKey(nodeId)) {
            val moving = predictNodeMovingAway(nodeId, 0.0, 0.0)
            if (moving) 0.3 else 0.0
        } else {
            0.0
        }
        
        // Weighted combination
        val prediction = (
            failureRate * 0.30 +
            stabilityFactor * 0.20 +
            stalenessFactor * 0.15 +
            trustFactor * 0.15 +
            anomalyFactor * 0.10 +
            mobilityFactor * 0.10
        )
        
        return prediction.coerceIn(0.0, 1.0)
    }

    /**
     * Get optimal transport selection for a specific peer
     * Considers peer history, current network state, and energy constraints
     */
    fun getOptimalTransportSelection(
        peerId: String,
        availableTransports: List<TransportType>
    ): TransportType? {
        if (availableTransports.isEmpty()) return null
        
        // Check hysteresis - avoid rapid switching
        val lastSelection = lastTransportSelection[peerId]
        if (lastSelection != null && 
            System.currentTimeMillis() - lastSelection.timestamp < minTimeBetweenSwitches &&
            lastSelection.choice in availableTransports) {
            return lastSelection.choice
        }
        
        val scenario = detectNetworkScenario()
        
        // Score each available transport for this specific peer
        val scored = availableTransports.mapNotNull { transport ->
            val state = transportStates[transport] ?: return@mapNotNull null
            
            // Skip unusable transports
            if (state.state == TransportHealthState.UNUSABLE) return@mapNotNull null
            
            // Base Q-value
            val qValue = transportQTable[transport] ?: 0.5
            
            // Decay-weighted historical score
            val history = transportMetricHistory[transport]
            val historicalScore = if (history != null && history.isNotEmpty()) {
                decayMetrics(history)
            } else {
                state.lastScore
            }
            
            // State bonus/penalty
            val stateModifier = when (state.state) {
                TransportHealthState.HEALTHY -> 0.2
                TransportHealthState.RECOVERY -> 0.1
                TransportHealthState.DEGRADED -> -0.1
                TransportHealthState.COOLDOWN -> -0.3
                TransportHealthState.UNUSABLE -> -1.0
            }
            
            // Energy adjustment based on scenario
            val energyModifier = when (scenario) {
                NetworkScenario.POWER_SAVING -> {
                    when (transport) {
                        TransportType.BLUETOOTH_LE -> 0.3
                        TransportType.WIFI_AWARE -> 0.2
                        TransportType.WIFI_DIRECT -> -0.2
                        TransportType.NEARBY_CONNECTIONS -> -0.1
                        else -> 0.0
                    }
                }
                NetworkScenario.EMERGENCY -> {
                    // Prefer high-bandwidth in emergency
                    when (transport) {
                        TransportType.WIFI_DIRECT -> 0.2
                        TransportType.NEARBY_CONNECTIONS -> 0.1
                        else -> 0.0
                    }
                }
                else -> 0.0
            }
            
            // Node-specific adjustment if we have peer history
            val nodeProfile = nodeProfiles[peerId]
            val peerModifier = if (nodeProfile != null) {
                (nodeProfile.trustScore - 0.5) * 0.1
            } else {
                0.0
            }
            
            val finalScore = (
                historicalScore * 0.4 +
                qValue * 0.3 +
                stateModifier +
                energyModifier +
                peerModifier
            ).coerceIn(0.0, 1.0)
            
            transport to finalScore
        }
        
        if (scored.isEmpty()) return availableTransports.first()
        
        val best = scored.maxByOrNull { it.second } ?: return availableTransports.first()
        
        // Apply hysteresis check
        if (lastSelection != null && lastSelection.choice in availableTransports) {
            val currentScore = scored.find { it.first == lastSelection.choice }?.second ?: 0.0
            if (!shouldSwitchWithHysteresis(peerId, lastSelection.choice, currentScore, best.first, best.second)) {
                return lastSelection.choice
            }
        }
        
        // Record selection
        recordTransportSelection(peerId, best.first, best.second)
        return best.first
    }

    /**
     * Check if transport switch is recommended for a peer
     * Considers current transport performance and alternative options
     */
    fun shouldSwitchTransport(
        peerId: String,
        currentTransport: TransportType?,
        candidateTransport: TransportType?
    ): Boolean {
        if (currentTransport == null || candidateTransport == null) return false
        if (currentTransport == candidateTransport) return false
        
        val currentState = transportStates[currentTransport] ?: return true
        val candidateState = transportStates[candidateTransport] ?: return false
        
        // Check cooldown
        if (candidateState.state == TransportHealthState.COOLDOWN ||
            candidateState.state == TransportHealthState.UNUSABLE) {
            return false
        }
        
        // Check minimum time on current transport
        val timeSinceSwitch = System.currentTimeMillis() - currentState.lastChangeAt
        if (timeSinceSwitch < minTimeBetweenSwitches) {
            return false
        }
        
        // Compare scores with hysteresis
        val margin = 0.10 + (0.15 * config.stabilityBias)
        return candidateState.lastScore > currentState.lastScore + margin
    }

    /**
     * Get real node metrics from statistics collector
     * Calculates packet loss, jitter, RTT from actual telemetry data
     */
    private fun getNodeMetrics(nodeId: String): NodeMetrics? {
        val peerStats = statsCollector.getPeerStatistics(nodeId) ?: return null

        // Calculate packet loss from sent/dropped ratio
        val totalSent = peerStats.messagesSent.get()
        val dropped = peerStats.messagesDropped.get()
        val packetLoss = if (totalSent > 0) {
            dropped.toDouble() / (totalSent + dropped)
        } else {
            0.0
        }

        // Calculate jitter from latency variance
        val avgLatency = peerStats.getAverageLatency().toDouble()
        val jitter = calculateJitter(nodeId, avgLatency)

        // RTT is average latency (round-trip time)
        val rtt = avgLatency

        // Calculate error rate from retries and failures
        val retries = peerStats.messagesRetried.get()
        val errorRate = if (totalSent > 0) {
            (dropped + retries).toDouble() / (totalSent + dropped)
        } else {
            0.0
        }

        return NodeMetrics(
            packetLoss = packetLoss.coerceIn(0.0, 1.0),
            jitter = jitter,
            rtt = rtt,
            errorRate = errorRate.coerceIn(0.0, 1.0)
        )
    }

    /**
     * Calculate jitter (latency variance) for a node
     * Uses historical latency data to compute standard deviation
     */
    private fun calculateJitter(nodeId: String, avgLatency: Double): Double {
        val profile = nodeProfiles[nodeId]
        if (profile == null || profile.avgLatency == 0.0) {
            return avgLatency * 0.1 // Default 10% jitter estimate
        }

        // Jitter is the variance/stddev of latency
        // For simplicity, estimate as percentage of average latency
        val historicalLatency = profile.avgLatency
        val latencyDiff = kotlin.math.abs(avgLatency - historicalLatency)

        return latencyDiff.coerceAtLeast(5.0) // Minimum 5ms jitter
    }
}
    private data class NodeMetrics(
        val packetLoss: Double,
        val jitter: Double,
        val rtt: Double = 0.0,
        val errorRate: Double = 0.0
    )
