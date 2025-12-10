package com.aethernet.network.transport

import com.aethernet.core.TransportType

/**
 * Friend status for discovered peers - used by all transport implementations
 */
enum class FriendDiscoveryStatus {
    STRANGER,           // Not in friends list
    FRIEND,             // Accepted friend
    PENDING_INCOMING,   // They sent us a request
    PENDING_OUTGOING,   // We sent them a request
    BLOCKED             // User is blocked
}

/**
 * Transport events for monitoring transport layer activities
 */
sealed class TransportEvent {
    object Initialized : TransportEvent()
    object Available : TransportEvent()
    object Unavailable : TransportEvent()
    object DiscoveryStarted : TransportEvent()
    object DiscoveryStopped : TransportEvent()
    object AdvertisingStarted : TransportEvent()
    object AdvertisingStopped : TransportEvent()

    data class Connected(val peerId: String) : TransportEvent()
    data class Disconnected(val peerId: String) : TransportEvent()
    data class ConnectionFailed(val peerId: String, val reason: String) : TransportEvent()

    data class PeerDiscovered(
        val peerId: String,
        val info: Map<String, Any> = emptyMap(),
        val friendStatus: FriendDiscoveryStatus = FriendDiscoveryStatus.STRANGER
    ) : TransportEvent()

    data class PeerLost(val peerId: String) : TransportEvent()

    data class DataReceived(
        val peerId: String,
        val size: Int
    ) : TransportEvent()

    data class DataSent(
        val peerId: String,
        val size: Int
    ) : TransportEvent()

    data class Error(val message: String) : TransportEvent()

    data class StateChanged(
        val transportType: TransportType,
        val oldState: TransportState,
        val newState: TransportState
    ) : TransportEvent()

    data class QualityChanged(
        val peerId: String,
        val quality: ConnectionQuality
    ) : TransportEvent()
}

/**
 * Canonical transport state.
 * This is the ONLY TransportState definition in the codebase.
 * 
 * State transition rules are enforced via canTransitionTo().
 */
enum class TransportState {
    UNINITIALIZED,
    INITIALIZING,
    READY,
    DISCOVERING,
    ADVERTISING,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR,
    SHUTDOWN;
    
    /**
     * Check if transition to new state is valid.
     * Helps prevent illegal state machine transitions.
     */
    fun canTransitionTo(newState: TransportState): Boolean {
        return when (this) {
            UNINITIALIZED -> newState == INITIALIZING
            INITIALIZING -> newState in setOf(READY, ERROR)
            READY -> newState in setOf(DISCOVERING, ADVERTISING, CONNECTING, SHUTDOWN, ERROR)
            DISCOVERING -> newState in setOf(READY, CONNECTING, ERROR, SHUTDOWN)
            ADVERTISING -> newState in setOf(READY, CONNECTED, ERROR, SHUTDOWN)
            CONNECTING -> newState in setOf(CONNECTED, ERROR, READY)
            CONNECTED -> newState in setOf(DISCONNECTING, ERROR)
            DISCONNECTING -> newState in setOf(READY, ERROR)
            ERROR -> newState in setOf(READY, SHUTDOWN)
            SHUTDOWN -> false
        }
    }
}

/**
 * Power modes for transport optimization
 */
enum class TransportPowerMode {
    OFF,      // Transport disabled
    // Transport disabled
    LOW,      // Minimal power usage, reduced performance
    // Minimal power usage, reduced performance
    NORMAL,   // Balanced power and performance
    // Balanced power and performance
    HIGH      // Maximum performance, higher power usage
    // Maximum performance, higher power usage
}

/**
 * Connection quality metrics
 */
data class ConnectionQuality(
    val signalStrength: Int = -70,  // dBm
    val linkSpeed: Int = 0,         // Mbps
    val latency: Long = 0,          // ms
    val packetLoss: Float = 0f,     // percentage
    val jitter: Long = 0            // ms
) {
    fun getQualityLevel(): QualityLevel {
        return when {
            signalStrength > -50 && latency < 50 && packetLoss < 0.01f -> QualityLevel.EXCELLENT
            signalStrength > -60 && latency < 100 && packetLoss < 0.05f -> QualityLevel.GOOD
            signalStrength > -70 && latency < 200 && packetLoss < 0.1f -> QualityLevel.FAIR
            else -> QualityLevel.POOR
        }
    }
}

/**
 * Quality levels
 */
enum class QualityLevel {
    EXCELLENT,
    GOOD,
    FAIR,
    POOR
}

/**
 * Transport selection criteria
 */
data class TransportSelectionCriteria(
    val preferredTransports: List<TransportType> = emptyList(),
    val requiredBandwidth: Long = 0,
    val maxLatency: Long = Long.MAX_VALUE,
    val maxPacketLoss: Float = 1.0f,
    val requireEncryption: Boolean = false,
    val powerMode: TransportPowerMode = TransportPowerMode.NORMAL,

    // Advanced selection criteria
    val minBandwidth: Long = 0,
    val requireReliable: Boolean = false,
    val preferReliability: Boolean = false,
    val preferBandwidth: Boolean = false,
    val preferLatency: Boolean = false
)

/**
 * Transport metrics for monitoring
 */
data class TransportMetrics(
    val transportType: TransportType,
    val bytesReceived: Long = 0,
    val bytesSent: Long = 0,
    val packetsReceived: Long = 0,
    val packetsSent: Long = 0,
    val errorsReceived: Long = 0,
    val errorsSent: Long = 0,
    val averageLatency: Long = 0,
    val averagePacketLoss: Float = 0f,
    val uptime: Long = 0,
    val lastActivity: Long = System.currentTimeMillis()
)

/**
 * Canonical transport health metrics.
 * This is the ONLY TransportHealth definition.
 */
data class TransportHealth(
    val isAvailable: Boolean = true,
    val signalStrength: Int = -50,
    val averageLatency: Long = 0,
    val packetLoss: Float = 0f,
    val activeConnections: Int = 0,
    val errorCount: Int = 0,
    val lastError: String? = null,
    val needsRestart: Boolean = false,
    val lastHealthCheck: Long = System.currentTimeMillis()
) {
    fun getHealthScore(): Int {
        if (!isAvailable) return 0
        if (needsRestart) return 25
        
        var score = 100
        score -= when {
            signalStrength < -80 -> 30
            signalStrength < -70 -> 20
            signalStrength < -60 -> 10
            else -> 0
        }
        score -= when {
            averageLatency > 500 -> 25
            averageLatency > 200 -> 15
            averageLatency > 100 -> 5
            else -> 0
        }
        score -= (packetLoss * 25).toInt()
        score -= (errorCount * 5).coerceAtMost(20)
        return score.coerceIn(0, 100)
    }
    
    fun isHealthy(): Boolean = getHealthScore() >= 50
}

/**
 * Canonical transport capabilities.
 */
data class TransportCapabilities(
    val transportType: TransportType,
    val maxConcurrentConnections: Int,
    val maxBandwidth: Long,
    val maxMessageSize: Int,
    val supportsBonding: Boolean,
    val supportsMigration: Boolean,
    val supportsMulticast: Boolean,
    val supportsEncryption: Boolean,
    val minimumAndroidVersion: Int,
    val requiresPermissions: List<String>,
    val powerConsumption: PowerConsumption,
    val typicalLatency: Long = 100,
    val typicalRange: Int = 100
)

/**
 * Canonical power consumption classification.
 */
enum class PowerConsumption(val mwEstimate: Int) {
    VERY_LOW(10),
    LOW(50),
    MEDIUM(150),
    HIGH(300),
    VERY_HIGH(500);
    
    fun getBatteryImpactPerHour(): Float {
        return (mwEstimate / 11100f) * 100f
    }
}

/**
 * Transport capabilities query result
 */
data class TransportCapabilityQuery(
    val transportType: TransportType,
    val isAvailable: Boolean,
    val capabilities: TransportCapabilities,
    val currentHealth: TransportHealth,
    val estimatedPowerConsumption: PowerConsumption
)
