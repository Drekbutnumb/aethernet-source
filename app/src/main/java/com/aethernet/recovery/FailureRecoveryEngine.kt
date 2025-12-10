package com.aethernet.recovery

import com.aethernet.network.connection.ConnectionManager
import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.routing.AdaptiveRoutingEngine
import com.aethernet.network.routing.RoutingTable

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber



@Singleton
class FailureRecoveryEngine @Inject constructor(
    private val routingEngine: AdaptiveRoutingEngine,
    private val routingTable: RoutingTable,
    private val nodeMap: NodeMapService,
    private val connectionManager: ConnectionManager,
    private val telemetry: TelemetryPipeline,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine
) {

    var enabled = false
    var deadRouteThresholdMs = 5000L  // 5s without response = dead
    var scanIntervalMs = 3000L  // Scan every 3s
    var maxRepairAttempts = 3
    
    private var scanJob: Job? = null
    private val deadNodes = mutableSetOf<String>()
    private val repairAttempts = mutableMapOf<String, Int>()
    
    fun start(scope: CoroutineScope) {
        if (!enabled) return
        
        scanJob = scope.launch {
            while (isActive) {
                try {
                    scan()
                    repairRoutes()
                    delay(scanIntervalMs)
                } catch (e: Exception) {
                    Timber.e(e, "Error in failure recovery")
                }
            }
        }
    }
    
    fun stop() {
        scanJob?.cancel()
    }

    suspend fun scan() {
        val now = System.currentTimeMillis()
        val routes = routingTable.getAllRoutes()

        routes.forEach { route ->
            val timeSinceUpdate = now - route.lastUpdated

            // Use AI to predict failure before threshold
            val failureProbability = ai.predictFailureProbability(
                transportType = com.aethernet.core.TransportType.WIFI_DIRECT,
                recentFailures = repairAttempts.getOrDefault(route.destination, 0),
                windowSize = 10
            )

            // Mark dead if timeout OR high failure probability
            if ((timeSinceUpdate > deadRouteThresholdMs || failureProbability > 0.8)
                && !deadNodes.contains(route.destination)) {
                markDead(route.destination)
            }
        }
    }

    suspend fun repairRoutes() {
        // Prioritize repairs by AI node score
        val prioritized = deadNodes.toList().sortedByDescending { ai.scoreNode(it) }

        prioritized.forEach { nodeId ->
            val attempts = repairAttempts.getOrDefault(nodeId, 0)
            if (attempts < maxRepairAttempts) {
                attemptRepair(nodeId)
                repairAttempts[nodeId] = attempts + 1
            } else {
                cleanup(nodeId)
            }
        }
    }
    
    private suspend fun markDead(nodeId: String) {
        deadNodes.add(nodeId)
        telemetry.recordEvent("node_marked_dead", mapOf("node" to nodeId))
        Timber.w("Marked node dead: $nodeId")
    }
    
    private suspend fun attemptRepair(nodeId: String) {
        try {

            routingEngine.findProtocolRoute(nodeId)
            val route = routingTable.getRoute(nodeId)
            if (route != null && System.currentTimeMillis() - route.lastUpdated < 1000) {
                deadNodes.remove(nodeId)
                repairAttempts.remove(nodeId)
                telemetry.recordEvent("route_repaired", mapOf("node" to nodeId))
                Timber.i("Repaired route to $nodeId")
            }
        } catch (e: Exception) {
            Timber.w("Repair attempt failed for $nodeId: ${e.message}")
        }
    }
    
    private suspend fun cleanup(nodeId: String) {
        routingTable.removeRoute(nodeId)
        connectionManager.disconnectFromPeer(nodeId)
        nodeMap.onPeerDisconnected(nodeId)
        deadNodes.remove(nodeId)
        repairAttempts.remove(nodeId)
        
        telemetry.recordEvent("dead_node_cleaned", mapOf("node" to nodeId))
        Timber.i("Cleaned up dead node: $nodeId")
    }
    suspend fun executeRecoveryPlan() {
        scan()
        repairRoutes()
    }
}
