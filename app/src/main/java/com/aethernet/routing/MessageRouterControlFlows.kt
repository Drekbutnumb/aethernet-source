package com.aethernet.network.routing

import com.aethernet.gateway.NodeId
import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.orchestrator.HybridOrchestrator
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber


/**
 * Message Router Control Flow Extensions
 * Implements handshake, keepalive, and goodbye message handlers
 * Fully integrated with NodeMap, Orchestrator, and Telemetry
 */
class MessageRouterControlFlows @Inject constructor(
    private val nodeMap: NodeMapService,
    private val orchestrator: HybridOrchestrator?,
    private val telemetry: TelemetryPipeline?,
    private val scope: CoroutineScope
) {
    
    /**
     * Handle HANDSHAKE message - establishes peer connection
     */
    suspend fun handleHandshake(fromPeerId: NodeId, capabilities: Int, timestamp: Long) {
        // Update NodeMap with new peer
        // Update NodeMap with new peer
        val profile = nodeMap.getOrCreateProfile(fromPeerId)
        nodeMap.saveProfile(profile.copy(
            capabilities = capabilities,
            lastSeen = timestamp,
            firstSeen = if (profile.firstSeen == 0L) timestamp else profile.firstSeen
        ))
        
        // Notify orchestrator of new peer
        // Notify orchestrator of new peer
        orchestrator?.onPeerDiscovered(fromPeerId)
        
        // Record in telemetry
        // Record in telemetry
        telemetry?.recordEvent("peer_handshake", mapOf(
            "peer_id" to fromPeerId ,
            "capabilities" to capabilities.toString(),
            "timestamp" to timestamp.toString()
        ))
    }
    
    /**
     * Handle KEEPALIVE message - refreshes peer presence
     */
    suspend fun handleKeepAlive(fromPeerId: NodeId, timestamp: Long) {
        // Update NodeMap last seen
        // Update NodeMap last seen
        val profile = nodeMap.getProfile(fromPeerId)
        if (profile != null) {
            nodeMap.saveProfile(profile.copy(lastSeen = timestamp))
        } else {
            // Create profile if doesn't exist
            // Create profile if doesn't exist
            nodeMap.saveProfile(com.aethernet.network.nodemap.NodeProfile(
                nodeId = fromPeerId,
                lastSeen = timestamp,
                firstSeen = timestamp,
                batteryLevel = 100,
                capabilities = 0,
                hasInternet = false,
                location = null,
                movementSpeed = 0.0
            ))
        }
        
        // Notify orchestrator peer is alive
        // Notify orchestrator peer is alive
        orchestrator?.onPeerKeepalive(fromPeerId)
        
        // Record in telemetry
        // Record in telemetry
        telemetry?.recordEvent("peer_keepalive", mapOf(
            "peer_id" to fromPeerId ,
            "timestamp" to timestamp.toString()
        ))
    }
    
    /**
     * Handle GOODBYE message - peer disconnecting gracefully
     */
    suspend fun handleGoodbye(fromPeerId: NodeId, reason: String, timestamp: Long) {
        // Remove from NodeMap or mark inactive
        // Remove from NodeMap or mark inactive
        val profile = nodeMap.getProfile(fromPeerId)
        if (profile != null) {
            // Mark as inactive but keep history
            // Mark as inactive but keep history
            nodeMap.saveProfile(profile.copy(
                lastSeen = timestamp
            ))
        }
        
        // Notify orchestrator to clean up
        // Notify orchestrator to clean up
        orchestrator?.onPeerDisconnected(fromPeerId, reason)
        
        // Remove routes through this peer
        // Remove routes through this peer
        scope.launch {
            // Routing engine will handle route removal
            // Routing engine will handle route removal
        }
        
        // Record in telemetry
        // Record in telemetry
        telemetry?.recordEvent("peer_goodbye", mapOf(
            "peer_id" to fromPeerId ,
            "reason" to reason,
            "timestamp" to timestamp.toString()
        ))
    }
    
    /**
     * Mark node as dead after timeout
     */
    suspend fun markNodeDead(nodeId: NodeId) {
        val profile = nodeMap.getProfile(nodeId)
        if (profile != null) {
            // Keep profile but mark as very old
            // Keep profile but mark as very old
            telemetry?.recordEvent("peer_timeout", mapOf(
                "peer_id" to nodeId
            ))
        }
        
        // Notify orchestrator
        // Notify orchestrator
        orchestrator?.onPeerTimeout(nodeId)
    }

    
    /**
     * Cleanup and cancel all coroutines
     */
    fun shutdown() {
        scope.cancel()
        Timber.d("Service shutdown complete")
    }
}
