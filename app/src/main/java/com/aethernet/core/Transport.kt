package com.aethernet.network.core

import com.aethernet.core.TransportType
import com.aethernet.network.transport.IntelligentTransportSelector
import com.aethernet.network.transport.TransportEvent
import com.aethernet.network.transport.TransportState
import com.aethernet.network.transport.TransportManagerPowerMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
/**
 * Base Transport Interface - SINGLE SOURCE OF TRUTH
 *
 * Defines the core contract that all transport implementations must follow.
 * This is a simplified, canonical interface - all transport implementations
 * should implement this interface.
 *
 * DO NOT create duplicate Transport interfaces elsewhere!
 */
interface Transport {
    /**
     * The type of this transport
     */
    val type: TransportType
    /**
     * Observable stream of transport events (connections, disconnections, errors)
     */
    val events: SharedFlow<TransportEvent>
    /**
     * Connect to a peer
     * @param peerId The peer identifier to connect to
     * @param timeoutMs Timeout in milliseconds (default: 30 seconds)
     * @return true if connection successful, false otherwise
     */
    fun connect(peerId: String, timeoutMs: Long = 30000L): Boolean

    /**
     * Disconnect from a peer or stop the transport
     * @param timeoutMs Timeout for graceful disconnect (default: 5 seconds)
     */
    fun disconnect(timeoutMs: Long = 5000L)
    fun getDiscoveredPeers(): List<DiscoveredPeer>

    /**
     * Send data to a specific peer
     * @param peerId Peer identifier
     * @param data Data to send
     * @return true if send successful
     */
    suspend fun sendData(peerId: String, data: ByteArray): Boolean
    /**
     * Check if transport is currently connected
     * @return true if connected, false otherwise
     */
    fun isConnected(): Boolean

    /**
     * Send data through this transport
     * @param data The data to send
     * @param timeoutMs Timeout in milliseconds (default: 10 seconds)
     * @return true if send successful, false otherwise
     */
    fun send(data: ByteArray, timeoutMs: Long = 10000L): Boolean

    /**
     * Receive data from this transport
     * @param timeoutMs Timeout in milliseconds (default: 10 seconds)
     * @return received data, or null if no data available or timeout
     */
    fun receive(timeoutMs: Long = 10000L): ByteArray?

    /**
     * Receive data as a Flow for continuous listening
     * @return Flow of TransportData containing peerId, data, and timestamp
     */
    fun receiveData(): Flow<TransportData>

    /**
     * Get current connection health
     * @return current health status
     */
    fun getHealth(): ConnectionHealth

    /**
     * Initialize and start the transport
     * @return true if initialization successful
     */
    fun initialize(): Boolean

    /**
     * Shutdown and cleanup the transport
     */
    fun shutdown()

    /**
     * Check if this transport is available on the device
     * @return true if available, false otherwise
     */
    fun isAvailable(): Boolean
    /**
     * Set power mode for this transport
     * @param mode Power mode (LOW, NORMAL, HIGH, OFF)
     */
    fun setPowerMode(mode: TransportManagerPowerMode)  // Remove IntelligentTransportSelector.
    /**
     * Set scan interval for peer discovery
     * @param intervalMs Scan interval in milliseconds
     */
    fun setScanInterval(intervalMs: Long)
}


/**
 * Discovered peer information
 */
data class DiscoveredPeer(
    val peerId: String,
    val name: String? = null,
    val transportType: TransportType,
    val signalStrength: Int = 0,
    val lastSeen: Long = System.currentTimeMillis(),
    val metadata: Map<String, Any?> = emptyMap()
)