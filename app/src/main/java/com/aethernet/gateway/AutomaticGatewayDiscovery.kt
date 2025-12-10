package com.aethernet.gateway


import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.scheduler.NetworkTaskScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber



@Singleton
class AutomaticGatewayDiscovery @Inject constructor(
    private val nodeMap: NodeMapService,
    private val relayManager: InternetRelayManager,
    private val gatewayPolicy: GatewaySelectionPolicy,
    private val scheduler: NetworkTaskScheduler,
    private val telemetry: TelemetryPipeline,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    private val _gatewayUpdates = MutableSharedFlow<UplinkAnnounce>(replay = 1)
    val gatewayUpdates: SharedFlow<UplinkAnnounce> = _gatewayUpdates.asSharedFlow()

    private var broadcastTaskId: Long? = null
    private var discoveryTaskId: Long? = null
    private var cleanupTaskId: Long? = null
    private var currentGateway: NodeId? = null

    fun startDiscovery() {
        // Broadcast our gateway status if we're a gateway
        // Broadcast our gateway status if we're a gateway
        broadcastTaskId = scheduler.submit(
            type = NetworkTaskScheduler.TaskType.MAINTENANCE,
            action = {
                scope.launch {
                    while (isActive) {
                        broadcastGatewayStatus()
                        delay(30000)
                    }
                }
            }
        ).hashCode().toLong()

        // Discover and select best gateway
        // Discover and select best gateway
        discoveryTaskId = scheduler.submit(
            type = NetworkTaskScheduler.TaskType.MAINTENANCE,
            action = {
                scope.launch {
                    while (isActive) {
                        selectBestGateway()
                        delay(15000)
                    }
                }
            }
        ).hashCode().toLong()

        // Cleanup stale gateways
        // Cleanup stale gateways
        cleanupTaskId = scheduler.submit(
            type = NetworkTaskScheduler.TaskType.MAINTENANCE,
            action = {
                scope.launch {
                    while (isActive) {
                        gatewayPolicy.cleanupStale()
                        delay(60000)
                    }
                }
            }
        ).hashCode().toLong()

        telemetry.recordEvent("gateway_discovery_started", emptyMap())
    }

    private suspend fun broadcastGatewayStatus() {
        val state = relayManager.relayState.value
        if (state != RelayState.AVAILABLE) return

        val localNodeId = getLocalNodeId()
        val announce = UplinkAnnounce.create(
            gatewayId = localNodeId,
            uplinkKbps = measureUplink(),
            latencyMs = measureLatency(),
            battery = getBatteryLevel(),
            powerMode = getPowerMode(),
            available = true
        )

        nodeMap.markAsGateway(localNodeId, announce)
        _gatewayUpdates.emit(announce)

        telemetry.recordEvent("gateway_announced", mapOf(
            "kbps" to announce.uplinkKbps.toString(),
            "latency" to announce.latencyMs.toString()
        ))
    }

    private suspend fun selectBestGateway() {
        // Get all known gateways from policy
        // Get all known gateways from policy
        val gateways = gatewayPolicy.getKnownGateways()

        if (gateways.isEmpty()) {
            currentGateway = null
            return
        }

        // Score gateways with AI
        val scoredGateways = gateways.map { gateway ->
            val nodeScore = ai.scoreNode(gateway.gatewayId)
            val compositeScore = gateway.calculateScore() * nodeScore
            gateway to compositeScore
        }
        // Select gateway with best composite score
        val best = scoredGateways.maxByOrNull { it.second }
        val bestGatewayId = best?.first?.gatewayId

        if (bestGatewayId != null && bestGatewayId != currentGateway) {
            currentGateway = bestGatewayId
            val announce = best.first

            _gatewayUpdates.emit(announce)

            telemetry.recordEvent("gateway_selected", mapOf(
                "gateway" to bestGatewayId,
                "score" to best.second.toString(),
                "base_score" to announce.calculateScore().toString(),
                "kbps" to announce.uplinkKbps.toString(),
                "latency" to announce.latencyMs.toString(),
                "hops" to announce.hops.toString()
            ))
        }
    }

    fun getCurrentGateway(): NodeId? = currentGateway

    fun stopDiscovery() {
        broadcastTaskId?.let { scheduler.cancel(it.toString()) }
        discoveryTaskId?.let { scheduler.cancel(it.toString()) }
        cleanupTaskId?.let { scheduler.cancel(it.toString()) }

        scope.launch {
            gatewayPolicy.clear()
        }
    }

    private fun getLocalNodeId(): NodeId = NodeIdCompanion.generate()
    private fun measureUplink(): Int = 5000
    private fun measureLatency(): Int = 50
    private fun getBatteryLevel(): Int = 80
    private fun getPowerMode(): com.aethernet.transport.PowerMode = com.aethernet.transport.PowerMode.BALANCED


    /**
     * Cleanup and cancel all coroutines
     */
    fun shutdown() {
        scope.cancel()
        Timber.d("Service shutdown complete")
    }
}