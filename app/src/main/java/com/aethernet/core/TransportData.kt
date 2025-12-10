package com.aethernet.network.core

/**
 * Canonical transport data container for received messages.
 * This is the ONLY TransportData definition - all transports must use this.
 * 
 * IMPORTANT: The metadata field is for transport-specific information.
 * All transports MUST populate this field (even if empty map) for consistency.
 */
data class TransportData(
    /**
     * Peer identifier who sent this data
     */
    val peerId: String,
    
    /**
     * Raw binary payload
     */
    val data: ByteArray,
    
    /**
     * Timestamp when data was received (milliseconds since epoch)
     */
    val timestamp: Long = System.currentTimeMillis(),
    
    /**
     * Optional metadata for transport-specific information.
     * Common keys: "transport_type", "signal_strength", "latency", "priority"
     * 
     * CRITICAL: This field was added during migration. Old code may not set it.
     * Always provide at minimum emptyMap() to maintain compatibility.
     */
    val metadata: Map<String, Any> = emptyMap()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as TransportData
        if (peerId != other.peerId) return false
        if (!data.contentEquals(other.data)) return false
        if (timestamp != other.timestamp) return false
        if (metadata != other.metadata) return false
        return true
    }

    override fun hashCode(): Int {
        var result = peerId.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + timestamp.hashCode()
        result = 31 * result + metadata.hashCode()
        return result
    }
    
    /**
     * Create a copy with additional metadata
     */
    fun withMetadata(key: String, value: Any): TransportData {
        return copy(metadata = metadata + (key to value))
    }
    
    /**
     * Create a copy with multiple metadata entries
     */
    fun withMetadata(additionalMetadata: Map<String, Any>): TransportData {
        return copy(metadata = metadata + additionalMetadata)
    }
}
