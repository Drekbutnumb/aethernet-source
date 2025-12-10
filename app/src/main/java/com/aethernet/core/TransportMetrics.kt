package com.aethernet.network.core

import com.aethernet.core.TransportType

/**
 * Canonical typed transport metrics model.
 * Extracts and provides typed access to transport metadata.
 * 
 * All modules should use this instead of raw metadata maps.
 */
data class TransportMetrics(
    val transportType: TransportType,
    val signalStrength: Int? = null,
    val latencyMs: Long? = null,
    val packetLoss: Double? = null,
    val bytesTransferred: Long? = null,
    val packetsTransferred: Long? = null,
    val distance: Double? = null,
    val mtu: Int? = null,
    val txPower: Int? = null,
    val phy: String? = null,
    val channel: Int? = null,
    val isGroupOwner: Boolean? = null,
    val isHotspotOwner: Boolean? = null,
    val clientCount: Int? = null,
    val activeConnections: Int? = null,
    val advertisementType: String? = null,
    val connectable: Boolean? = null,
    val serviceId: String? = null,
    val endpointName: String? = null,
    val extra: Map<String, Any?> = emptyMap()
) {
    /**
     * Calculate overall link quality score (0.0 to 1.0)
     */
    fun getLinkQualityScore(): Double {
        var score = 0.5 // Default neutral score
        
        signalStrength?.let { rssi ->
            score += when {
                rssi > -50 -> 0.3
                rssi > -60 -> 0.2
                rssi > -70 -> 0.1
                rssi > -80 -> 0.0
                else -> -0.2
            }
        }
        
        latencyMs?.let { lat ->
            score += when {
                lat < 50 -> 0.2
                lat < 100 -> 0.1
                lat < 200 -> 0.0
                else -> -0.1
            }
        }
        
        packetLoss?.let { loss ->
            score -= loss * 0.3 // Up to 30% penalty for packet loss
        }
        
        return score.coerceIn(0.0, 1.0)
    }
    
    /**
     * Check if this link is considered healthy
     */
    fun isHealthy(): Boolean {
        return getLinkQualityScore() >= 0.5
    }
    
    /**
     * Get a human-readable quality description
     */
    fun getQualityDescription(): String {
        return when (getLinkQualityScore()) {
            in 0.8..1.0 -> "Excellent"
            in 0.6..0.8 -> "Good"
            in 0.4..0.6 -> "Fair"
            in 0.2..0.4 -> "Poor"
            else -> "Critical"
        }
    }
}

/**
 * Extension function to convert TransportData metadata to typed TransportMetrics
 */
fun TransportData.toTransportMetrics(): TransportMetrics {
    val meta = this.metadata
    
    // Extract transport type
    val typeStr = meta["transport_type"] as? String ?: "UNKNOWN"
    val transportType = try {
        TransportType.valueOf(typeStr.uppercase().replace("_", "_"))
    } catch (e: Exception) {
        // Try common mappings
        when (typeStr.lowercase()) {
            "bluetooth" -> TransportType.BLUETOOTH_CLASSIC
            "bluetooth_le", "ble" -> TransportType.BLUETOOTH_LE
            "wifi_direct" -> TransportType.WIFI_DIRECT
            "wifi_aware" -> TransportType.WIFI_AWARE
            "nearby" -> TransportType.NEARBY_CONNECTIONS
            "hotspot" -> TransportType.HOTSPOT
            else -> TransportType.BLUETOOTH_CLASSIC// Safe default
        }
    }
    
    return TransportMetrics(
        transportType = transportType,
        signalStrength = meta["signal_strength"] as? Int,
        latencyMs = (meta["latency"] as? Number)?.toLong(),
        packetLoss = (meta["packet_loss"] as? Number)?.toDouble(),
        bytesTransferred = (meta["bytes_transferred"] as? Number)?.toLong(),
        packetsTransferred = (meta["packets_transferred"] as? Number)?.toLong(),
        distance = (meta["distance"] as? Number)?.toDouble(),
        mtu = meta["mtu"] as? Int,
        txPower = meta["tx_power"] as? Int,
        phy = meta["phy"] as? String,
        channel = meta["channel"] as? Int,
        isGroupOwner = meta["is_group_owner"] as? Boolean,
        isHotspotOwner = meta["is_hotspot_owner"] as? Boolean,
        clientCount = meta["client_count"] as? Int,
        activeConnections = meta["active_connections"] as? Int,
        advertisementType = meta["advertisement_type"] as? String,
        connectable = meta["connectable"] as? Boolean,
        serviceId = meta["service_id"] as? String,
        endpointName = meta["endpoint_name"] as? String,
        extra = meta.filterKeys { key ->
            key !in setOf(
                "transport_type", "signal_strength", "latency", "packet_loss",
                "bytes_transferred", "packets_transferred", "distance", "mtu",
                "tx_power", "phy", "channel", "is_group_owner", "is_hotspot_owner",
                "client_count", "active_connections", "advertisement_type",
                "connectable", "service_id", "endpoint_name"
            )
        }
    )
}
