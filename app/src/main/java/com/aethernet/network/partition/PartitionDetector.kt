package com.aethernet.network.partition


import com.aethernet.network.monitoring.TelemetryPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber



/**
 * Network Partition Detector
 * 
 * Detects when network splits into isolated clusters and tracks partition state.
 * Enables partition-aware message queuing and healing strategies.
 */
@Singleton
class PartitionDetector @Inject constructor(
    private val telemetry: TelemetryPipeline
) {
    
    private val mutex = Mutex()
    private val nodeReachability = mutableMapOf<NodeId, ReachabilityState>()
    private val partitions = mutableMapOf<Int, MutableSet<NodeId>>()
    private var localPartitionId = 0
    private var detectionJob: Job? = null
    
    // Configuration (opt-in)
    // Configuration (opt-in)
    var enabled = false
    var unreachableThresholdMs = 30000L  // 30 seconds
    var partitionCheckIntervalMs = 15000L  // Check every 15s

    data class ReachabilityState(
        val nodeId: NodeId,
        var lastSeen: Long,
        var consecutiveFailures: Int = 0,
        var partitionId: Int = 0,
        var isReachable: Boolean = true
    )
    
    /**
     * Start partition detection
     */
    fun start(scope: CoroutineScope) {
        if (!enabled) return
        
        detectionJob = scope.launch {
            while (isActive) {
                try {
                    detectPartitions()
                    delay(partitionCheckIntervalMs)
                } catch (e: Exception) {
                    Timber.e(e, "Error in partition detection")
                }
            }
        }
        
        Timber.i("Partition detector started")
    }
    
    /**
     * Stop partition detection
     */
    fun stop() {
        detectionJob?.cancel()
        detectionJob = null
    }
    
    /**
     * Record that a node was seen (reachable)
     */
    suspend fun recordNodeSeen(nodeId: NodeId) {
        if (!enabled) return
        
        mutex.withLock {
            val state = nodeReachability.getOrPut(nodeId) {
                ReachabilityState(nodeId, System.currentTimeMillis())
            }
            
            val wasUnreachable = !state.isReachable
            state.lastSeen = System.currentTimeMillis()
            state.consecutiveFailures = 0
            state.isReachable = true
            state.partitionId = localPartitionId
            
            if (wasUnreachable) {
                telemetry.recordEvent("partition_healed", mapOf(
                    "node" to nodeId,
                    "partition" to localPartitionId.toString()
                ))
                Timber.i("Node $nodeId reconnected, partition healed")
            }
        }
    }
    
    /**
     * Record that a node failed to respond
     */
    suspend fun recordNodeFailure(nodeId: NodeId) {
        if (!enabled) return
        
        mutex.withLock {
            val state = nodeReachability.getOrPut(nodeId) {
                ReachabilityState(nodeId, System.currentTimeMillis())
            }
            
            state.consecutiveFailures++
        }
    }
    
    /**
     * Check if node is in a different partition
     */
    suspend fun isPartitioned(nodeId: NodeId): Boolean {
        if (!enabled) return false
        
        return mutex.withLock {
            val state = nodeReachability[nodeId]
            state != null && !state.isReachable
        }
    }
    
    /**
     * Get partition ID for a node
     */
    suspend fun getPartitionId(nodeId: NodeId): Int? {
        if (!enabled) return null
        
        return mutex.withLock {
            nodeReachability[nodeId]?.partitionId
        }
    }
    
    /**
     * Get all nodes in a partition
     */
    suspend fun getPartitionNodes(partitionId: Int): Set<NodeId> {
        if (!enabled) return emptySet()
        
        return mutex.withLock {
            partitions[partitionId]?.toSet() ?: emptySet()
        }
    }
    
    /**
     * Get partition statistics
     */
    fun getStats(): PartitionStats {
        return PartitionStats(
            totalPartitions = partitions.size,
            localPartition = localPartitionId,
            totalNodes = nodeReachability.size,
            reachableNodes = nodeReachability.count { it.value.isReachable },
            unreachableNodes = nodeReachability.count { !it.value.isReachable }
        )
    }
    
    /**
     * Detect partitions based on reachability
     */
    private suspend fun detectPartitions() = mutex.withLock {
        val now = System.currentTimeMillis()
        var partitionsDetected = false
        
        // Mark unreachable nodes
        // Mark unreachable nodes
        nodeReachability.values.forEach { state ->
            val timeSinceLastSeen = now - state.lastSeen
            
            if (timeSinceLastSeen > unreachableThresholdMs && state.isReachable) {
                state.isReachable = false
                partitionsDetected = true
                
                Timber.w("Node ${state.nodeId} marked unreachable (${timeSinceLastSeen}ms)")
                
                telemetry.recordEvent("partition_detected", mapOf(
                    "node" to state.nodeId,
                    "timeSinceLastSeen" to timeSinceLastSeen.toString()
                ))
            }
        }
        
        if (partitionsDetected) {
            // Rebuild partition map
            // Rebuild partition map
            rebuildPartitions()
        }
    }
    
    /**
     * Rebuild partition clustering
     */
    private fun rebuildPartitions() {
        partitions.clear()
        
        // Group reachable nodes into local partition
        // Group reachable nodes into local partition
        val reachable = nodeReachability.filter { it.value.isReachable }
        if (reachable.isNotEmpty()) {
            partitions[localPartitionId] = reachable.keys.toMutableSet()
        }
        
        // Create separate partitions for unreachable node clusters
        // Create separate partitions for unreachable node clusters
        var nextPartitionId = localPartitionId + 1
        val unreachable = nodeReachability.filter { !it.value.isReachable }
        
        unreachable.values.forEach { state ->
            state.partitionId = nextPartitionId
        }
        
        if (unreachable.isNotEmpty()) {
            partitions[nextPartitionId] = unreachable.keys.toMutableSet()
            Timber.i("Detected ${partitions.size} partitions: ${partitions.keys}")
        }
    }
    
    /**
     * Clear all partition data
     */
    suspend fun clear() = mutex.withLock {
        nodeReachability.clear()
        partitions.clear()
        localPartitionId = 0
    }
}

/**
 * Partition statistics
 */
data class PartitionStats(
    val totalPartitions: Int,
    val localPartition: Int,
    val totalNodes: Int,
    val reachableNodes: Int,
    val unreachableNodes: Int
)
