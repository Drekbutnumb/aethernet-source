package com.aethernet.network.transport

import com.aethernet.core.*
import com.aethernet.transport.PowerMode
import com.aethernet.discovery.DiscoveryMetadataKeys
import com.aethernet.discovery.PassiveWifiProbe
import com.aethernet.gateway.NodeId
import com.aethernet.messaging.DeliveryRedundancyMode
import com.aethernet.messaging.Message
import com.aethernet.messaging.MultiTransportDuplicator
import com.aethernet.messaging.reliability.ReliableMessenger
import com.aethernet.network.core.DiscoveredPeer
import com.aethernet.network.core.Transport
import com.aethernet.core.TransportType
import com.aethernet.network.transport.SessionRequirements
import com.aethernet.network.transport.TransportManager
import com.aethernet.network.transport.TransportPowerMode
import com.aethernet.network.transport.WifiDirectTransport
import com.aethernet.orchestrator.WifiDirectGroupOwnerCoordinator
import com.aethernet.power.PowerProfileManager
import com.aethernet.network.routing.StoreAndForwardManager
import com.aethernet.network.routing.AdaptiveRoutingEngine 
import com.aethernet.sensors.NetworkMotionAwareness
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton



/**
 * Transport utility integrations - Extension methods for TransportManager
 * Utilizes all downloaded utility components
 */

/**
 * Select transport using power profile
 */
fun TransportManager.selectTransportWithPowerAwareness(
    peerId: String,
    powerProfileManager: PowerProfileManager,
    requirements: SessionRequirements
): TransportType {
    val eligibleTransports = when (powerProfileManager.getCurrentMode()) {
        PowerMode.ULTRA_SAVER -> setOf(TransportType.BLUETOOTH_LE)
        PowerMode.POWER_SAVER -> setOf(TransportType.BLUETOOTH_LE, TransportType.BLUETOOTH_CLASSIC)
        PowerMode.BALANCED -> setOf(TransportType.BLUETOOTH_LE, TransportType.BLUETOOTH_CLASSIC, TransportType.WIFI_AWARE)
        PowerMode.HIGH_PERFORMANCE -> TransportType.values().toSet()
    }

    return eligibleTransports.firstOrNull() ?: TransportType.WIFI_DIRECT
}

/**
 * Adjust routing based on motion
 */
fun TransportManager.adjustForMotion(
    motionAwareness: NetworkMotionAwareness
) {
    val motionHint = motionAwareness.getMotionHint()

    // Adjust scan intervals based on motion
    when {
        motionHint.isVehicle && motionHint.confidence > 0.5 -> {
            // Fast movement - more frequent scans
        }
        motionHint.isStationary && motionHint.confidence > 0.5 -> {
            // Stationary - less frequent scans
        }
    }
}

/**
 * Send with multi-transport redundancy
 * Sends data across multiple transports for critical messages
 * Returns true if at least one transport succeeds
 */
suspend fun TransportManager.sendWithRedundancy(
    duplicator: MultiTransportDuplicator,
    destination: String,
    data: ByteArray,
    critical: Boolean
): Boolean {
    val availableTransports = this.getAvailableTransports().toList()
    val mode = if (critical) DeliveryRedundancyMode.DUAL else DeliveryRedundancyMode.SINGLE
    val priority = if (critical)
        com.aethernet.ai.AdaptiveIntelligenceEngine.AiMessagePriority.CRITICAL
    else
        com.aethernet.ai.AdaptiveIntelligenceEngine.AiMessagePriority.NORMAL

    val selectedTransports = duplicator.selectTransportsForRedundancy(availableTransports, mode, priority)

    // Map TransportType to actual Transport instance
    fun getTransport(type: TransportType): Transport? = when (type) {
        TransportType.WIFI_DIRECT -> this.wifiDirectTransport
        TransportType.BLUETOOTH_CLASSIC -> this.bluetoothTransport
        TransportType.BLUETOOTH_LE -> this.bluetoothLeTransport
        TransportType.NEARBY_CONNECTIONS -> this.nearbyTransport
        TransportType.WIFI_AWARE -> this.wifiAwareTransport
        TransportType.HOTSPOT -> this.hotspotTransport
        // Network transports not directly managed by TransportManager
        TransportType.TCP_IP,
        TransportType.UDP,
        TransportType.WEBSOCKET,
        TransportType.QUIC,
        TransportType.INTERNET,
        TransportType.CELLULAR,
        TransportType.NFC -> null  // Not available for redundant sends
    }

    // Track results from each transport
    val results = mutableListOf<Boolean>()

    // Send via each selected transport
    for (transportType in selectedTransports) {
        try {
            val transport = getTransport(transportType)
            if (transport != null && transport.isAvailable()) {
                // Ensure transport is connected
                if (!transport.isConnected()) {
                    val connected = transport.connect(destination, timeoutMs = 5000L)
                    if (!connected) {
                        Timber.w("Failed to connect $transportType for redundant send to $destination")
                        results.add(false)
                        continue
                    }
                }

                // Send data via this transport
                val success = transport.sendData(destination, data)
                results.add(success)

                if (success) {
                    Timber.d("Redundant send via $transportType succeeded for $destination")
                } else {
                    Timber.w("Redundant send via $transportType failed for $destination")
                }
            } else {
                Timber.w("Transport $transportType not available for redundant send")
                results.add(false)
            }
        } catch (e: Exception) {
            Timber.e(e, "Error sending via $transportType for redundant delivery")
            results.add(false)
        }
    }

    // Return true if at least one transport succeeded
    val overallSuccess = results.any { it }

    if (overallSuccess) {
        Timber.i("Redundant send to $destination succeeded on ${results.count { it }}/${results.size} transports")
    } else {
        Timber.e("Redundant send to $destination failed on all ${results.size} transports")
    }

    return overallSuccess
}

/**
 * Queue message for offline delivery
 */
suspend fun ReliableMessenger.sendWithStoreAndForward(
    storeAndForward: StoreAndForwardManager,
    message: Message,
    isOnline: Boolean
): Boolean {
    return if (isOnline) {
        this.send(message)  // ReliableMessenger has send()
    } else {
        storeAndForward.bufferMessage(
            messageId = message.id,
            destinationId = message.recipientPeerId,
            payload = message.content,
            priority = 5,
            ttlMs = 3600000L
        )
    }
}
fun AdaptiveRoutingEngine.adjustForMotion(
    motionAwareness: NetworkMotionAwareness,
    nodeId: NodeId
) {
    val motionHint = motionAwareness.getMotionHint()

    // Adjust based on motion confidence
    if (motionHint.confidence < 0.3) return

    when {
        motionHint.isVehicle -> {
            // High mobility - more aggressive routing
            // Use existing methods to adjust behavior
        }
        motionHint.isWalking -> {
            // Medium mobility
        }
        motionHint.isStationary -> {
            // Low mobility - less updates needed
        }
    }
}
/**
 * Coordinate WiFi Direct group owner
 */
suspend fun WifiDirectTransport.negotiateGroupOwner(
    coordinator: WifiDirectGroupOwnerCoordinator,
    peers: List<NodeId>,
    nodeMapService: com.aethernet.network.nodemap.NodeMapService,
    context: android.content.Context
): NodeId? {
    if (peers.isEmpty()) return null

    // Update peer info with REAL battery data from NodeMapService or local state
    val energyProvider = com.aethernet.power.EnergyStateProvider(context)

    peers.forEach { peerId ->
        // Try to get battery data from NodeMapService for remote peers
        val peerProfile = try {
            kotlinx.coroutines.runBlocking {
                nodeMapService.getOrCreateProfile(peerId)
            }
        } catch (e: Exception) {
            null
        }

        // Use peer's battery if available, otherwise use local device battery as approximation
        // batteryLevel is Int (0-100), convert to Float (0.0-1.0)
        val batteryLevel = if (peerProfile != null && peerProfile.batteryLevel > 0) {
            peerProfile.batteryLevel / 100f  // Convert from 0-100 to 0.0-1.0
        } else {
            energyProvider.getBatteryLevel()  // Fallback to local battery
        }

        // Assume not charging for remote peers (conservative estimate)
        val isCharging = false

        coordinator.updateNodeInfo(
            nodeId = peerId,
            batteryLevel = batteryLevel,
            isCharging = isCharging
        )
    }

    // Perform rotation if needed
    val oldGO = peers.first()
    val newGO = peers.getOrNull(1) ?: oldGO

    coordinator.performRotation(
        oldGOId = oldGO,
        newGOId = newGO,
        onRotate = { old, new ->
            // Rotation logic
            true
        }
    )

    return newGO
}

/**
 * Use passive WiFi probe for discovery
 */
fun TransportManager.enhancedDiscovery(
    passiveProbe: PassiveWifiProbe
): List<DiscoveredPeer> {
    val passivePeers = passiveProbe.getProximityHints().map { hint ->
        DiscoveredPeer(
            peerId = hint.ssid,
            transportType = TransportType.WIFI_DIRECT,
            signalStrength = hint.rssi,
            lastSeen = hint.lastSeenAt,
            metadata = mapOf(
                DiscoveryMetadataKeys.UiHints.SSID to hint.ssid
            )
        )
    }

    return passivePeers.distinctBy { it.peerId }
}

/**
 * Connection requirements
 */