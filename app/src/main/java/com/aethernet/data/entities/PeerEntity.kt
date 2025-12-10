package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.DateConverter
import com.aethernet.data.db.converters.TransportTypeConverter
import java.util.Date



/**
 * Room entity representing a peer in the mesh network
 * Stores all peer-related information including connection status,
 * capabilities, and network metrics
 * 
 * This entity serves as the local cache for discovered and connected peers
 * with support for offline access and synchronization
 */
@Entity(
    tableName = "peers",
    indices = [
        Index(value = ["lastSeen"]),
        Index(value = ["isOnline"]),
        Index(value = ["trustLevel"])
    ]
)
@TypeConverters(DateConverter::class, TransportTypeConverter::class)
data class PeerEntity(
    /**
     * Unique peer identifier (generated UUID or device-specific ID)
     */
    @PrimaryKey
    val peerId: String,
    
    /**
     * Human-readable name for the peer
     */
    val displayName: String,
    
    /**
     * Device model/type information
     */
    val deviceInfo: String? = null,
    
    /**
     * Public key for encryption (Base64 encoded)
     */
    val publicKey: String,
    
    /**
     * Current online status
     */
    val isOnline: Boolean = false,
    
    /**
     * Timestamp of last successful connection
     */
    val lastSeen: Date = Date(),
    
    /**
     * Primary transport type currently used
     */
    val primaryTransport: String? = null,
    
    /**
     * List of available transport types (comma-separated)
     */
    val availableTransports: String? = null,
    
    /**
     * Signal strength for current connection (-100 to 0 dBm)
     */
    val signalStrength: Int = -100,
    
    /**
     * Average latency in milliseconds
     */
    val averageLatency: Long = 0L,
    
    /**
     * Number of hops to reach this peer
     */
    val hopCount: Int = 1,
    
    /**
     * Trust level (0-100, where 100 is fully trusted)
     */
    val trustLevel: Int = 50,
    
    /**
     * Whether this peer has been verified
     */
    val isVerified: Boolean = false,
    
    /**
     * Device capabilities (JSON string)
     * Includes supported protocols, features, versions
     */
    val capabilities: String? = null,
    
    /**
     * Mesh network role (relay, endpoint, gateway)
     */
    val meshRole: String = "endpoint",
    
    /**
     * Battery level percentage (0-100)
     */
    val batteryLevel: Int? = null,
    
    /**
     * Geographic location (latitude,longitude)
     * Only stored if location sharing is enabled
     */
    val location: String? = null,
    
    /**
     * Android API level of the peer device
     */
    val apiLevel: Int? = null,
    
    /**
     * App version running on peer device
     */
    val appVersion: String? = null,
    
    /**
     * Custom metadata (JSON string)
     */
    val metadata: String? = null,
    
    /**
     * Timestamp when peer was first discovered
     */
    val discoveredAt: Date = Date(),
    
    /**
     * Timestamp of last successful sync
     */
    val lastSyncTime: Date? = null,
    
    /**
     * Whether this peer needs sync
     */
    val needsSync: Boolean = false,
    
    /**
     * Total bytes sent to this peer
     */
    val bytesSent: Long = 0L,
    
    /**
     * Total bytes received from this peer
     */
    val bytesReceived: Long = 0L,
    
    /**
     * Number of successful connections
     */
    val connectionCount: Int = 0,
    
    /**
     * Number of failed connection attempts
     */
    val failedConnectionCount: Int = 0,
    
    /**
     * Whether this peer is blocked
     */
    val isBlocked: Boolean = false,
    
    /**
     * Notes or comments about this peer
     */
    val notes: String? = null
) {
    /**
     * Check if peer is considered active (online or recently seen)
     */
    fun isActive(): Boolean {
        val thirtyMinutesAgo = System.currentTimeMillis() - (30 * 60 * 1000)
        return isOnline || lastSeen.time > thirtyMinutesAgo
    }
    
    /**
     * Check if peer is trusted for routing
     */
    fun isTrustedForRouting(): Boolean {
        return trustLevel >= 60 && !isBlocked
    }
    
    /**
     * Get connection quality score (0-100)
     */
    fun getConnectionQuality(): Int {
        return when {
            signalStrength > -50 && averageLatency < 50 -> 100
            signalStrength > -60 && averageLatency < 100 -> 80
            signalStrength > -70 && averageLatency < 200 -> 60
            signalStrength > -80 && averageLatency < 500 -> 40
            else -> 20
        }
    }
}
