package com.aethernet.network.orchestrator

import com.aethernet.model.Peer
import com.aethernet.core.TransportType

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import timber.log.Timber

/**
 * NetworkEventBus - Central event bus for network-related events
 *
 * Facilitates communication between different network components
 * using Kotlin Coroutines Flow for reactive event handling
 */
@Singleton
class NetworkEventBus @Inject constructor() {

    // Main event flow with replay for late subscribers
    private val _events = MutableSharedFlow<NetworkEvent>(
        replay = 10,
        extraBufferCapacity = 100
    )
    val events: SharedFlow<NetworkEvent> = _events.asSharedFlow()

    // Specialized flows for high-frequency events
    private val _messageEvents = MutableSharedFlow<MessageEvent>(
        replay = 0,
        extraBufferCapacity = 50
    )
    val messageEvents: SharedFlow<MessageEvent> = _messageEvents.asSharedFlow()

    private val _routingEvents = MutableSharedFlow<RoutingEvent>(
        replay = 5,
        extraBufferCapacity = 20
    )
    val routingEvents: SharedFlow<RoutingEvent> = _routingEvents.asSharedFlow()

    // Event statistics for monitoring
    private val eventStats = ConcurrentHashMap<String, EventStatistics>()

    /**
     * Emit a network event
     */
    fun emit(event: NetworkEvent) {
        Timber.v("Emitting network event: ${event::class.simpleName}")

        // Update statistics
        updateEventStatistics(event)

        // Emit to main flow
        _events.tryEmit(event).also { success ->
            if (!success) {
                Timber.w("Failed to emit event: ${event::class.simpleName} - Buffer full")
            }
        }

        // Emit to specialized flows if applicable
        when (event) {
            is MessageEvent -> _messageEvents.tryEmit(event)
            is RoutingEvent -> _routingEvents.tryEmit(event)
            else -> { /* No specialized flow */ }
        }
    }

    /**
     * Update event statistics
     */
    private fun updateEventStatistics(event: NetworkEvent) {
        val eventName = event::class.simpleName ?: "Unknown"
        val stats = eventStats.getOrPut(eventName) { EventStatistics(eventName) }
        stats.recordEvent()
    }

    /**
     * Get event statistics
     */
    fun getEventStatistics(): Map<String, EventStatistics> = eventStats.toMap()

    /**
     * Clear event statistics
     */
    fun clearStatistics() {
        eventStats.clear()
    }

    /**
     * Get current buffer sizes
     */
    fun getBufferInfo(): BufferInfo {
        return BufferInfo(
            mainBufferSize = _events.subscriptionCount.value,
            messageBufferSize = _messageEvents.subscriptionCount.value,
            routingBufferSize = _routingEvents.subscriptionCount.value
        )
    }
}

/**
 * Base class for all network events
 */
sealed class NetworkEvent {
    abstract val timestamp: Long

    // Peer discovery events
    data class PeerDiscovered(
        val peer: Peer,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class PeerDiscoveredSimple(
        val peerId: String,
        val transportType: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class PeerLost(
        val peerId: String,
        val reason: String? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class PeerUpdated(
        val peer: Peer,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class PeerConnected(
        val peerId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    // Connection events
    data class ConnectionEstablished(
        val peerId: String,
        val transport: TransportType,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class ConnectionLost(
        val peerId: String,
        val reason: String? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class ConnectionFailed(
        val peerId: String,
        val error: String? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class LinkDegrading(
        val peerId: String,
        val stability: Double,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    // Discovery events
    data class DiscoveryStarted(
        val transportTypes: Set<TransportType>,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class DiscoveryStopped(
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    // Transport events
    data class TransportAvailable(
        val transport: TransportType,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class TransportUnavailable(
        val transport: TransportType,
        val reason: String? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class TransportSwitched(
        val peerId: String,
        val newTransport: TransportType,
        val previousTransport: TransportType? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    // Network state events
    data class NetworkStarted(
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class NetworkStopped(
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class StateChanged(
        val newState: NetworkState,
        val previousState: NetworkState? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class NetworkError(
        val error: String,
        val severity: ErrorSeverity,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    // Sync events
    data class SyncStarted(
        val syncType: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class SyncCompleted(
        val syncType: String,
        val itemsSynced: Int,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class SyncFailed(
        val syncType: String,
        val error: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class SyncCompletedDetailed(
        val synced: Int,
        val conflicts: Int,
        val failed: Int,
        val durationMs: Long,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class SyncManualConflict(
        val entityId: String,
        val entityType: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class SyncConflictResolved(
        val syncId: String,
        val usedLocalVersion: Boolean,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class SyncMetadataCleanup(
        val deletedCount: Int,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    // Security events
    data class SecurityAlert(
        val alertType: SecurityAlertType,
        val peerId: String? = null,
        val details: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class KeyRotation(
        val keyType: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    // Combat mode events
    data class CombatModeChanged(
        val mode: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()

    data class CombatModeChangeFailed(
        val mode: String,
        val error: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : NetworkEvent()
}

/**
 * Message-specific events
 */
sealed class MessageEvent : NetworkEvent() {
    data class MessageSent(
        val messageId: String,
        val peerId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class MessageReceived(
        val messageId: String,
        val peerId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class MessageDelivered(
        val messageId: String,
        val peerId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class MessageFailed(
        val messageId: String,
        val peerId: String,
        val error: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class MessageRetrying(
        val messageId: String,
        val attempt: Int,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class AckSent(
        val destinationId: String,
        val sequenceNumber: Int,
        val transport: com.aethernet.core.TransportType,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class AckReceived(
        val messageId: String,
        val fromPeerId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class DeliveryStatusChanged(
        val messageId: String,
        val peerId: String,
        val status: String,
        val retryCount: Int = 0,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class ConversationRead(
        val conversationId: String,
        val messageCount: Int,
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()

    data class MessagesDeleted(
        val count: Int,
        val scope: String = "conversation",
        override val timestamp: Long = System.currentTimeMillis()
    ) : MessageEvent()
}

/**
 * Routing-specific events
 */
sealed class RoutingEvent : NetworkEvent() {
    data class RouteDiscovered(
        val destinationPeerId: String,
        val hopCount: Int,
        val protocol: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : RoutingEvent()

    data class RouteUpdated(
        val destinationPeerId: String,
        val newHopCount: Int,
        override val timestamp: Long = System.currentTimeMillis()
    ) : RoutingEvent()

    data class RouteLost(
        val destinationPeerId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : RoutingEvent()

    data class RoutingTableUpdated(
        val entriesAdded: Int,
        val entriesRemoved: Int,
        val entriesUpdated: Int,
        override val timestamp: Long = System.currentTimeMillis()
    ) : RoutingEvent()

    data class ProtocolSwitched(
        val fromProtocol: String,
        val toProtocol: String,
        val reason: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : RoutingEvent()

    data class RouteMetricsUpdated(
        val routeId: String,
        val destinationPeerId: String,
        val latencyMs: Long,
        val qualityScore: Int,
        override val timestamp: Long = System.currentTimeMillis()
    ) : RoutingEvent()

    data class RouteInvalidated(
        val destinationPeerId: String,
        val reason: String = "expired",
        override val timestamp: Long = System.currentTimeMillis()
    ) : RoutingEvent()
}

/**
 * Friend-specific events
 */
sealed class FriendEvent : NetworkEvent() {
    data class FriendRequestReceived(
        val fromUserId: String,
        val displayName: String,
        val requestId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()

    data class FriendRequestSent(
        val toUserId: String,
        val displayName: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()

    data class FriendRequestAccepted(
        val userId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()

    data class FriendRequestRejected(
        val userId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()

    data class FriendAdded(
        val userId: String,
        val displayName: String,
        val method: String,  // "MUTUAL_REQUEST", "ACCEPTED", "CONFIRMED", etc.
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()

    data class FriendRemoved(
        val userId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()

    data class FriendBlocked(
        val userId: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()

    data class FriendOnlineStatusChanged(
        val userId: String,
        val isOnline: Boolean,
        override val timestamp: Long = System.currentTimeMillis()
    ) : FriendEvent()
}

// ═══════════════════════════════════════════════════════════════════════════
// GATEWAY EVENTS
// ═══════════════════════════════════════════════════════════════════════════

/**
 * Gateway-related events for mesh internet sharing
 */
sealed class GatewayEvent : NetworkEvent() {

    data class GatewayDiscovered(
        val gatewayId: String,
        val latency: Long,
        val bandwidth: Long,
        override val timestamp: Long = System.currentTimeMillis()
    ) : GatewayEvent()

    data class GatewayQualityChanged(
        val gatewayId: String,
        val oldHealth: String,
        val newHealth: String,
        val latency: Long,
        val packetLoss: Float,
        override val timestamp: Long = System.currentTimeMillis()
    ) : GatewayEvent()

    data class GatewayLost(
        val gatewayId: String,
        val reason: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : GatewayEvent()

    data class GatewaySwitched(
        val oldGatewayId: String?,
        val newGatewayId: String,
        val reason: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : GatewayEvent()

    data class GatewayBecameAvailable(
        override val timestamp: Long = System.currentTimeMillis()
    ) : GatewayEvent()

    data class GatewayBecameUnavailable(
        val reason: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : GatewayEvent()
}

/**
 * Network state enum
 */
enum class NetworkState {
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR
}

/**
 * Error severity levels
 */
enum class ErrorSeverity {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}

/**
 * Security alert types
 */
enum class SecurityAlertType {
    INVALID_SIGNATURE,
    UNTRUSTED_PEER,
    TAMPERING_DETECTED,
    ENCRYPTION_FAILURE,
    KEY_COMPROMISE,
    SUSPICIOUS_ACTIVITY
}

/**
 * Event statistics for monitoring
 */
data class EventStatistics(
    val eventName: String,
    var count: Long = 0,
    var firstOccurrence: Long = 0,
    var lastOccurrence: Long = 0
) {
    fun recordEvent() {
        count++
        val now = System.currentTimeMillis()
        if (firstOccurrence == 0L) {
            firstOccurrence = now
        }
        lastOccurrence = now
    }

    fun getEventsPerMinute(): Float {
        if (firstOccurrence == 0L) return 0f
        val durationMinutes = (lastOccurrence - firstOccurrence) / 60000f
        return if (durationMinutes > 0) count / durationMinutes else count.toFloat()
    }
}

/**
 * Buffer information
 */
data class BufferInfo(
    val mainBufferSize: Int,
    val messageBufferSize: Int,
    val routingBufferSize: Int
)