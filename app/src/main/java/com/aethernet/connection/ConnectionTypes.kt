package com.aethernet.network.connection

import com.aethernet.core.TransportType



/**
 * Connection information for peers
 */
data class ConnectionInfo(
    val peerId: String,
    val connectionId: String,
    val transport: TransportInfo,
    val status: ConnectionLayerStatus,
    val establishedAt: Long,
    val lastActivity: Long,
    val bytesReceived: Long = 0,
    val bytesSent: Long = 0,
    val messagesReceived: Long = 0,
    val messagesSent: Long = 0,
    val latency: Long = 0,
    val packetLoss: Float = 0f,
    val bandwidth: Long = 0,
    val quality: ConnectionQuality = ConnectionQuality.UNKNOWN,
    val isReliable: Boolean = true,
    val isEncrypted: Boolean = false,
    val metadata: Map<String, Any> = emptyMap()
) {
    val bytesTransferred: Long
        get() = bytesReceived + bytesSent
    
    val isActive: Boolean
        get() = status == ConnectionLayerStatus.CONNECTED && 
                (System.currentTimeMillis() - lastActivity) < 60000
    
    val age: Long
        get() = System.currentTimeMillis() - establishedAt
    
    fun withUpdatedStats(
        bytesReceived: Long? = null,
        bytesSent: Long? = null,
        latency: Long? = null,
        packetLoss: Float? = null
    ): ConnectionInfo {
        return copy(
            bytesReceived = bytesReceived ?: this.bytesReceived,
            bytesSent = bytesSent ?: this.bytesSent,
            latency = latency ?: this.latency,
            packetLoss = packetLoss ?: this.packetLoss,
            lastActivity = System.currentTimeMillis()
        )
    }
}

/**
 * Transport information
 */
data class TransportInfo(
    val type: TransportType,
    val address: String,
    val port: Int = 0,
    val capabilities: Set<TransportCapability> = emptySet(),
    val parameters: Map<String, Any> = emptyMap()
)

/**
 * Transport capabilities
 */
enum class TransportCapability {
    RELIABLE,
    ORDERED,
    ENCRYPTED,
    MULTICAST,
    BROADCAST,
    STREAM,
    DATAGRAM,
    LOW_LATENCY,
    HIGH_BANDWIDTH
}

/**
 * Connection status
 */
enum class ConnectionLayerStatus {
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTING,
    DISCONNECTED,
    FAILED,
    SUSPENDED
}

/**
 * Connection quality levels
 */
enum class ConnectionQuality {
    EXCELLENT,
    GOOD,
    FAIR,
    POOR,
    CRITICAL,
    UNKNOWN
}

/**
 * Connection statistics
 */
data class ConnectionStatistics(
    val peerId: String,
    val connectionDuration: Long,
    val totalBytesReceived: Long,
    val totalBytesSent: Long,
    val totalMessagesReceived: Long,
    val totalMessagesSent: Long,
    val averageLatency: Long,
    val minLatency: Long,
    val maxLatency: Long,
    val averagePacketLoss: Float,
    val connectionAttempts: Int,
    val connectionFailures: Int,
    val disconnections: Int,
    val lastDisconnectReason: String? = null
)

/**
 * Connection requirements
 */
data class ConnectionRequirements(
    val minBandwidth: Long = 0,
    val maxLatency: Long = Long.MAX_VALUE,
    val maxPacketLoss: Float = 1.0f,
    val requireReliable: Boolean = false,
    val requireEncryption: Boolean = false,
    val requireMeshRouting: Boolean = false,
    val preferredTransports: List<TransportType> = emptyList(),
    val forbiddenTransports: List<TransportType> = emptyList(),
    val timeout: Long = 30000
)

/**
 * Connection pool configuration
 */
data class ConnectionPoolConfig(
    val maxConnections: Int = 100,
    val maxConnectionsPerPeer: Int = 3,
    val connectionTimeout: Long = 30000,
    val idleTimeout: Long = 300000,
    val keepAliveInterval: Long = 30000,
    val reconnectDelay: Long = 5000,
    val maxReconnectAttempts: Int = 5,
    val enableConnectionSharing: Boolean = true,
    val enableAutoReconnect: Boolean = true,
    val enableMultipath: Boolean = true
)

/**
 * Connection metrics for monitoring
 */
data class ConnectionMetrics(
    val activeConnections: Int,
    val idleConnections: Int,
    val pendingConnections: Int,
    val failedConnections: Int,
    val totalConnectionTime: Long,
    val averageConnectionLifetime: Long,
    val connectionSuccessRate: Float,
    val averageLatency: Long,
    val averageBandwidth: Long,
    val totalBytesTransferred: Long,
    val errorRate: Float
)

/**
 * Peer information
 */
data class PeerInfo(
    val peerId: String,
    val displayName: String? = null,
    val deviceType: DeviceType = DeviceType.UNKNOWN,
    val capabilities: Set<PeerCapability> = emptySet(),
    val supportedProtocols: Set<String> = emptySet(),
    val publicKey: ByteArray? = null,
    val lastSeen: Long = System.currentTimeMillis(),
    val trustLevel: TrustLevel = TrustLevel.UNKNOWN,
    val metadata: Map<String, Any> = emptyMap()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as? PeerInfo ?: return false  // ✅ Returns Boolean

        if (peerId != other.peerId) return false
        if (displayName != other.displayName) return false
        if (deviceType != other.deviceType) return false
        if (capabilities != other.capabilities) return false
        if (supportedProtocols != other.supportedProtocols) return false
        if (publicKey != null) {
            if (other.publicKey == null) return false
            if (!publicKey.contentEquals(other.publicKey)) return false
        } else if (other.publicKey != null) return false
        if (lastSeen != other.lastSeen) return false
        if (trustLevel != other.trustLevel) return false
        if (metadata != other.metadata) return false

        return true
    }

    override fun hashCode(): Int {
        var result = peerId.hashCode()
        result = 31 * result + (displayName?.hashCode() ?: 0)
        result = 31 * result + deviceType.hashCode()
        result = 31 * result + capabilities.hashCode()
        result = 31 * result + supportedProtocols.hashCode()
        result = 31 * result + (publicKey?.contentHashCode() ?: 0)
        result = 31 * result + lastSeen.hashCode()
        result = 31 * result + trustLevel.hashCode()
        result = 31 * result + metadata.hashCode()
        return result
    }
}

/**
 * Device types
 */
enum class DeviceType {
    PHONE,
    TABLET,
    LAPTOP,
    DESKTOP,
    WEARABLE,
    IOT,
    VEHICLE,
    UNKNOWN
}

/**
 * Peer capabilities
 */
enum class PeerCapability {
    RELAY,          // Can relay messages
    GATEWAY,        // Can provide internet access
    STORAGE,        // Can store data
    COMPUTE,        // Can perform computations
    SENSOR,         // Has sensor capabilities
    ACTUATOR,       // Can perform actions
    BRIDGE,         // Can bridge networks
    VALIDATOR,      // Can validate transactions
    MESH_ROUTING,   // Supports mesh routing protocols
    FILE_TRANSFER,  // Supports file transfer
    HIGH_BANDWIDTH, // Has high bandwidth capability
    VOICE_CALL      // Supports voice calls
}

/**
 * Trust levels for peers
 */
enum class TrustLevel {
    TRUSTED,
    VERIFIED,
    KNOWN,
    UNKNOWN,
    SUSPICIOUS,
    BLOCKED,
    BLACKLISTED     // Permanently blacklisted
}

/**
 * Connection establishment result
 */
sealed class ConnectionLayerResult {
    data class Success(
        val connectionInfo: ConnectionInfo
    ) : ConnectionLayerResult()  // ✅ Extends ConnectionLayerResult

    data class Failure(
        val reason: String,
        val canRetry: Boolean = true
    ) : ConnectionLayerResult()  // ✅ Fixed

    data class Timeout(
        val elapsedTime: Long
    ) : ConnectionLayerResult()  // ✅ Fixed
}

/**
 * Connection selection criteria
 */
data class ConnectionSelectionCriteria(
    val preferredQualities: List<ConnectionQuality> = emptyList(),
    val minQuality: ConnectionQuality = ConnectionQuality.POOR,
    val preferLatency: Boolean = false,
    val preferBandwidth: Boolean = false,
    val preferReliability: Boolean = true,
    val requireEncryption: Boolean = false,
    val maxConnections: Int = 1
)
