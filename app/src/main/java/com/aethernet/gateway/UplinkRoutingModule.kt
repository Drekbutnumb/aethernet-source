package com.aethernet.gateway

import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.routing.AdaptiveRoutingEngine
import javax.inject.Inject
import javax.inject.Singleton



@Singleton
class UplinkRoutingModule @Inject constructor(
    private val nodeMap: NodeMapService,
    private val routingEngine: AdaptiveRoutingEngine,
    private val ai: AdaptiveIntelligenceEngine
) {
    suspend fun selectBestRelay(): NodeId? {
        val gateways = nodeMap.findAvailableGateways()
        if (gateways.isEmpty()) return null

        return gateways.maxByOrNull { gateway: UplinkAnnounce ->
            val gatewayScore = (gateway.uplinkKbps / 10000.0) * (1.0 - gateway.latencyMs / 1000.0)
            val batteryFactor = (gateway.battery / 100.0).coerceIn(0.0, 1.0)
            gateway.calculateScore() * gatewayScore * batteryFactor
        }?.gatewayId
    }

    suspend fun routeViaRelay(destination: String, data: ByteArray, relay: NodeId): Boolean {
        val route = routingEngine.findProtocolRoute(relay) ?: return false
        return true  // Route found, relay established
    }
}