package com.aethernet.orchestrator

import com.aethernet.core.TransportType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlinx.coroutines.*
import timber.log.Timber



/**
 * WiFi Direct Group Owner Coordinator
 * 
 * Manages GO rotation based on battery, load, and stability
 * Uses hysteresis to prevent frequent switching
 * Never kills critical transfers
 */
@Singleton
class WifiDirectGroupOwnerCoordinator @Inject constructor() {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    data class NodeLoadInfo(
        val nodeId: String,
        var batteryLevel: Float = 1.0f,
        var isCharging: Boolean = false,
        var messagesHandled: Long = 0L,
        var bytesHandled: Long = 0L,
        var lastUpdateAt: Long = System.currentTimeMillis(),
        var consecutiveAsGO: Int = 0
    )
    
    private val nodeLoads = ConcurrentHashMap<String, NodeLoadInfo>()
    private var currentGO: String? = null
    private val lastRotationAt = AtomicLong(0)
    fun initialize() {
        // Setup group owner negotiation
    }
    // Hysteresis parameters
    // Hysteresis parameters
    private val minRotationIntervalMs = 300_000L  // 5 minutes minimum between rotations
    private val batteryDifferenceThreshold = 0.25f  // 25% battery difference required
    private val loadImbalanceFactor = 2.0  // Load must be 2x higher
    
    /**
     * Update node information
     */
    fun updateNodeInfo(
        nodeId: String,
        batteryLevel: Float,
        isCharging: Boolean,
        messagesHandled: Long = 0L,
        bytesHandled: Long = 0L
    ) {
        val info = nodeLoads.getOrPut(nodeId) { NodeLoadInfo(nodeId) }
        info.batteryLevel = batteryLevel
        info.isCharging = isCharging
        info.messagesHandled = messagesHandled
        info.bytesHandled = bytesHandled
        info.lastUpdateAt = System.currentTimeMillis()
    }
    
    /**
     * Increment GO tenure for current GO
     */
    fun incrementGOTenure(nodeId: String) {
        nodeLoads[nodeId]?.consecutiveAsGO = (nodeLoads[nodeId]?.consecutiveAsGO ?: 0) + 1
    }
    
    /**
     * Evaluate if GO rotation is needed
     * Returns candidate nodeId if rotation recommended, null otherwise
     */
    fun evaluateRotation(
        currentGOId: String,
        hasCriticalTransfers: Boolean
    ): String? {
        // Never rotate during critical transfers
        // Never rotate during critical transfers
        if (hasCriticalTransfers) {
            Timber.d("Skipping GO rotation - critical transfers in progress")
            return null
        }
        
        val now = System.currentTimeMillis()
        
        // Check minimum time since last rotation
        // Check minimum time since last rotation
        if (now - lastRotationAt.get() < minRotationIntervalMs) {
            Timber.d("Skipping GO rotation - too soon (hysteresis)")
            return null
        }
        
        val currentGOInfo = nodeLoads[currentGOId] ?: run {
            Timber.w("Current GO $currentGOId not found in node loads")
            return null
        }
        
        // Score all eligible nodes
        // Score all eligible nodes
        val eligibleNodes = nodeLoads.values.filter { node ->
            node.nodeId != currentGOId &&  // Not current GO
            node.nodeId != currentGOId &&  // Not current GO
            node.batteryLevel > 0.15f &&   // Has sufficient battery
            node.batteryLevel > 0.15f &&   // Has sufficient battery
            now - node.lastUpdateAt < 60_000  // Recently active
            now - node.lastUpdateAt < 60_000  // Recently active
        }
        
        if (eligibleNodes.isEmpty()) {
            Timber.d("No eligible nodes for GO rotation")
            return null
        }
        
        val bestCandidate = eligibleNodes.maxByOrNull { node ->
            scoreNodeAsGO(node, currentGOInfo)
        } ?: return null
        
        val bestScore = scoreNodeAsGO(bestCandidate, currentGOInfo)
        val currentScore = scoreNodeAsGO(currentGOInfo, currentGOInfo)
        
        // Candidate must be significantly better (hysteresis)
        // Candidate must be significantly better (hysteresis)
        val scoreMargin = 0.3  // 30% better required
        if (bestScore <= currentScore * (1 + scoreMargin)) {
            Timber.d("Best candidate not significantly better than current GO")
            return null
        }
        
        Timber.i("GO rotation recommended: $currentGOId -> ${bestCandidate.nodeId} (score: $currentScore -> $bestScore)")
        return bestCandidate.nodeId
    }
    
    /**
     * Score a node's suitability as? Group Owner
     * Higher is better
     */
    private fun scoreNodeAsGO(node: NodeLoadInfo, currentGO: NodeLoadInfo): Double {
        // Battery score (most important)
        // Battery score (most important)
        val batteryScore = when {
            node.isCharging -> 2.0  // Charging nodes are best
            node.isCharging -> 2.0  // Charging nodes are best
            node.batteryLevel > 0.7f -> 1.5
            node.batteryLevel > 0.4f -> 1.0
            node.batteryLevel > 0.2f -> 0.5
            else -> 0.1
        }
        
        // Load score (inverse - lower load is better)
        // Load score (inverse - lower load is better)
        val relativeLoad = if (currentGO.messagesHandled > 0) {
            node.messagesHandled.toDouble() / currentGO.messagesHandled
        } else {
            1.0
        }
        val loadScore = 1.0 / (1.0 + relativeLoad)
        
        // Tenure penalty (prevent same node from always being GO)
        // Tenure penalty (prevent same node from always being GO)
        val tenurePenalty = exp(-node.consecutiveAsGO * 0.1)
        
        // Freshness score (prefer recently active nodes)
        // Freshness score (prefer recently active nodes)
        val age = System.currentTimeMillis() - node.lastUpdateAt
        val freshnessScore = exp(-age / 30_000.0)  // Decay over 30 seconds
        
        return batteryScore * 0.5 + loadScore * 0.3 + tenurePenalty * 0.1 + freshnessScore * 0.1
    }
    
    /**
     * Perform GO rotation
     * Returns true if rotation successful
     */
    suspend fun performRotation(
        oldGOId: String,
        newGOId: String,
        onRotate: suspend (String, String) -> Boolean
    ): Boolean {
        return try {
            Timber.i("Performing GO rotation: $oldGOId -> $newGOId")
            
            val success = onRotate(oldGOId, newGOId)
            
            if (success) {
                currentGO = newGOId
                lastRotationAt.set(System.currentTimeMillis())
                
                // Reset tenure for old GO
                // Reset tenure for old GO
                nodeLoads[oldGOId]?.consecutiveAsGO = 0
                
                // Increment tenure for new GO
                // Increment tenure for new GO
                incrementGOTenure(newGOId)
                
                Timber.i("GO rotation successful")
            } else {
                Timber.w("GO rotation failed, keeping $oldGOId as? GO")
            }
            
            success
        } catch (e: Exception) {
            Timber.e(e, "Exception during GO rotation")
            false
        }
    }
    
    /**
     * Reset coordinator state
     */
    fun reset() {
        nodeLoads.clear()
        currentGO = null
        lastRotationAt.set(0)
    }
    
    /**
     * Get current GO statistics
     */
    fun getStats(): Map<String, Any> {
        return mapOf(
            "currentGO" to (currentGO ?: "none"),
            "nodeCount" to nodeLoads.size,
            "lastRotationAt" to lastRotationAt.get(),
            "nodeLoads" to nodeLoads.mapValues { (_, info) ->
                mapOf(
                    "battery" to info.batteryLevel,
                    "isCharging" to info.isCharging,
                    "messagesHandled" to info.messagesHandled,
                    "consecutiveAsGO" to info.consecutiveAsGO
                )
            }
        )
    }

    fun shutdown() {
        scope.cancel()
        Timber.d("Shutdown complete")
    }

}
