package com.aethernet.network.transport

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import com.aethernet.network.core.ConnectionHealth
import com.aethernet.network.core.DiscoveredPeer
import com.aethernet.network.core.Transport
import com.aethernet.network.core.TransportData
import com.aethernet.core.TransportType
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import timber.log.Timber
import com.aethernet.transport.congestion.DualWindowCongestionController
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local Hotspot Transport - Full Transport implementation
 *
 * Creates a local WiFi hotspot for high-speed local communication
 * Implements complete Transport interface with:
 * - Peer discovery and connection management
 * - Bidirectional data transfer
 * - Health monitoring
 * - Power mode adaptation
 * - Error handling and recovery
 */
@Singleton
class HotspotTransport @Inject constructor(
    private val context: Context,
    private val congestionController: DualWindowCongestionController
) : Transport {

    private val wifiManager: WifiManager? = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    override val type = TransportType.HOTSPOT
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _events = MutableSharedFlow<TransportEvent>(
        replay = 10,
        extraBufferCapacity = 50
    )
    override val events: SharedFlow<TransportEvent> = _events.asSharedFlow()

    private val dataChannel = Channel<TransportData>(Channel.UNLIMITED)

    // Server socket for accepting incoming connections
    private var serverSocket: ServerSocket? = null

    // Active connections: peerId -> Socket
    private val connections = ConcurrentHashMap<String, Socket>()

    // Discovered peers
    private val discoveredPeers = ConcurrentHashMap<String, DiscoveredPeer>()

    // Connection state tracking
    private val isEnabled = AtomicBoolean(false)
    private val isHotspotAvailable = AtomicBoolean(true)
    private val isInitialized = AtomicBoolean(false)
    private val isGatewayMode = AtomicBoolean(false)  // ADD THIS

    // State machine tracking (Phase 2)
    private var currentState: TransportState = TransportState.UNINITIALIZED
    
    /**
     * Update transport state and emit StateChanged event
     */
    private fun setState(newState: TransportState) {
        if (currentState.canTransitionTo(newState)) {
            val oldState = currentState
            currentState = newState
            scope.launch {
                _events.emit(
                    TransportEvent.StateChanged(
                        transportType = type,
                        oldState = oldState,
                        newState = newState
                    )
                )
            }
            Timber.d("State transition: $oldState -> $newState")
        } else {
            Timber.w("Invalid state transition: $currentState -> $newState")
        }
    }

    // Current connected peer for point-to-point mode
    @Volatile
    private var currentPeerId: String? = null

    // Power mode
    private var currentPowerMode = TransportManagerPowerMode.NORMAL
    private var scanInterval = 5000L

    // Health metrics
    private val bytesSent = AtomicLong(0)
    private val bytesReceived = AtomicLong(0)
    private val failedSends = AtomicLong(0)
    private val successfulSends = AtomicLong(0)
    private val lastActivityTimestamp = AtomicLong(System.currentTimeMillis())
    
    // Enhanced metric tracking (Phase 2D)
    private var lastLatencyMs: Long? = null
    private var lastRssi: Int? = null
    private var lastPacketLoss: Double? = null
    private var totalPacketsSent: Long = 0
    private var totalPacketsFailed: Long = 0
    private var isHotspotOwner: Boolean? = null
    private var lastClientCount: Int = 0

    // Configuration
    private val SERVER_PORT = 8888
    private val CONNECTION_TIMEOUT_MS = 30000
    private val READ_BUFFER_SIZE = 8192
    private val MAX_RECONNECT_ATTEMPTS = 3
    fun setGatewayMode(hasInternet: Boolean) {
        isGatewayMode.set(hasInternet)
        Timber.d("HotspotTransport gateway mode: $hasInternet")
    }
    override fun initialize(): Boolean {
        return try {
            if (isInitialized.get()) {
                Timber.w("HotspotTransport already initialized")
                return true
            }

            val available = checkHotspotCapability()
            isHotspotAvailable.set(available)

            if (!available) {
                Timber.w("Hotspot not available on this device")
                return false
            }

            isInitialized.set(true)
            Timber.i("HotspotTransport initialized successfully")
            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize HotspotTransport")
            false
        }
    }

    override fun connect(peerId: String, timeoutMs: Long): Boolean {
        if (!isHotspotAvailable.get() || !isEnabled.get()) {
            Timber.w("Hotspot not available or not enabled")
            return false
        }

        if (connections.containsKey(peerId)) {
            Timber.d("Already connected to $peerId")
            currentPeerId = peerId
            return true
        }

        Timber.w("connect() requires address - use connectToPeer(peerId, address) instead")
        return false
    }

    override fun disconnect(timeoutMs: Long) {
        try {
            Timber.i("Disconnecting all hotspot connections")

            // Close all active connections
            connections.forEach { (peerId, socket) ->
                try {
                    socket.close()
                    scope.launch {
                        _events.emit(TransportEvent.Disconnected(peerId))
                    }
                } catch (e: Exception) {
                    Timber.e(e, "Error closing connection to $peerId")
                }
            }

            connections.clear()
            discoveredPeers.clear()
            currentPeerId = null

            // Cancel active coroutines
            scope.coroutineContext.cancelChildren()

            Timber.i("Hotspot transport disconnected")
        } catch (e: Exception) {
            Timber.e(e, "Error during disconnect")
        }
    }

    override fun shutdown() {
        try {
            Timber.i("Shutting down HotspotTransport")

            // Stop discovery
            runBlocking {
                stopDiscovery()
            }

            // Close all connections
            connections.values.forEach {
                try {
                    it.close()
                } catch (e: Exception) {
                    Timber.e(e, "Error closing socket during shutdown")
                }
            }
            connections.clear()
            discoveredPeers.clear()

            // Close server socket
            serverSocket?.close()
            serverSocket = null

            // Close data channel
            dataChannel.close()

            // Cancel scope
            scope.cancel()

            isEnabled.set(false)
            isInitialized.set(false)

            Timber.i("HotspotTransport shutdown complete")
        } catch (e: Exception) {
            Timber.e(e, "Error during hotspot shutdown")
        }
    }

    override fun isConnected(): Boolean {
        return connections.isNotEmpty() && currentPeerId?.let { connections.containsKey(it) } ?: false
    }

    override fun send(data: ByteArray, timeoutMs: Long): Boolean {
        val peerId = currentPeerId ?: run {
            Timber.w("No current peer for hotspot send")
            failedSends.incrementAndGet()
            return false
        }

        return runBlocking {
            sendData(peerId, data)
        }
    }

    override fun receive(timeoutMs: Long): ByteArray? {
        // Not used - data flows through receiveData() Flow
        Timber.d("receive() called but hotspot uses Flow-based receiveData()")
        return null
    }

    override fun receiveData(): Flow<TransportData> = dataChannel.receiveAsFlow()

    override fun getHealth(): ConnectionHealth {
        if (!isConnected()) {
            return ConnectionHealth.POOR
        }

        val totalSends = successfulSends.get() + failedSends.get()
        if (totalSends == 0L) {
            return ConnectionHealth.GOOD
        }

        val successRate = successfulSends.get().toDouble() / totalSends
        val timeSinceLastActivity = System.currentTimeMillis() - lastActivityTimestamp.get()

        return when {
            successRate > 0.95 && timeSinceLastActivity < 10000 -> ConnectionHealth.EXCELLENT
            successRate > 0.85 && timeSinceLastActivity < 30000 -> ConnectionHealth.GOOD
            successRate > 0.70 && timeSinceLastActivity < 60000 -> ConnectionHealth.FAIR
            else -> ConnectionHealth.POOR
        }
    }

    override fun isAvailable(): Boolean = isHotspotAvailable.get() && isEnabled.get() && isInitialized.get()

    override fun getDiscoveredPeers(): List<DiscoveredPeer> {
        return discoveredPeers.values.toList()
    }

    override fun setPowerMode(mode: TransportManagerPowerMode) {
        currentPowerMode = mode

        when (mode) {
            TransportManagerPowerMode.OFF -> {
                scope.launch {
                    stopDiscovery()
                }
                Timber.i("Hotspot transport power mode: OFF")
            }
            TransportManagerPowerMode.LOW -> {
                serverSocket?.soTimeout = 60000
                Timber.i("Hotspot transport power mode: LOW")
            }
            TransportManagerPowerMode.NORMAL -> {
                serverSocket?.soTimeout = 30000
                Timber.i("Hotspot transport power mode: NORMAL")
            }
            TransportManagerPowerMode.HIGH -> {
                serverSocket?.soTimeout = 10000
                Timber.i("Hotspot transport power mode: HIGH")
            }
        }
    }

    override fun setScanInterval(intervalMs: Long) {
        scanInterval = intervalMs
        Timber.d("Hotspot scan interval set to ${intervalMs}ms")
    }

    /**
     * Start discovery - listen for incoming connections
     */
    fun startDiscovery(): Boolean {
        if (!isHotspotAvailable.get() || !isEnabled.get()) {
            Timber.d("Hotspot not available or not enabled")
            return false
        }

        return try {
            // Start server socket for incoming connections
            if (serverSocket == null || serverSocket?.isClosed == true) {
                serverSocket = ServerSocket().apply {
                    reuseAddress = true
                    soTimeout = when (currentPowerMode) {
                        TransportManagerPowerMode.OFF -> 60000
                        TransportManagerPowerMode.LOW -> 60000
                        TransportManagerPowerMode.NORMAL -> 30000
                        TransportManagerPowerMode.HIGH -> 10000
                    }
                    bind(InetSocketAddress(SERVER_PORT))
                }

                scope.launch {
                    acceptConnections()
                }

                Timber.i("Hotspot server listening on port $SERVER_PORT")
            }
            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to start hotspot discovery")
            false
        }
    }

    /**
     * Stop discovery - close server socket
     */
    suspend fun stopDiscovery(): Boolean {
        return try {
            serverSocket?.close()
            serverSocket = null
            Timber.i("Hotspot discovery stopped")
            true
        } catch (e: Exception) {
            Timber.e(e, "Error stopping hotspot discovery")
            false
        }
    }

    /**
     * Connect to a peer at given address
     */
    suspend fun connectToPeer(peerId: String, address: String): Boolean {
        if (!isHotspotAvailable.get() || !isEnabled.get()) {
            Timber.w("Hotspot not available or not enabled")
            return false
        }

        return try {
            if (connections.containsKey(peerId)) {
                Timber.d("Already connected to $peerId via hotspot")
                currentPeerId = peerId
                return true
            }

            val socket = withContext(Dispatchers.IO) {
                Socket().apply {
                    soTimeout = CONNECTION_TIMEOUT_MS
                    keepAlive = true
                    tcpNoDelay = true
                    connect(InetSocketAddress(address, SERVER_PORT), CONNECTION_TIMEOUT_MS)
                }
            }

            connections[peerId] = socket
            currentPeerId = peerId

            val discoveredPeer = DiscoveredPeer(
                peerId = peerId,
                name = address,
                transportType = TransportType.HOTSPOT,
                signalStrength = -50,
                lastSeen = System.currentTimeMillis(),
                metadata = mapOf(
                    com.aethernet.discovery.DiscoveryMetadataKeys.Hotspot.IS_GATEWAY to isGatewayMode.get()
                )
            )
            discoveredPeers[peerId] = discoveredPeer

            _events.emit(TransportEvent.Connected(peerId))

            // Handle incoming data from this connection
            scope.launch {
                handleConnection(peerId, socket)
            }

            lastActivityTimestamp.set(System.currentTimeMillis())
            Timber.i("Connected to $peerId via hotspot at $address")
            true
        } catch (e: SocketTimeoutException) {
            Timber.e("Timeout connecting to $peerId at $address")
            false
        } catch (e: IOException) {
            Timber.e(e, "I/O error connecting to $peerId")
            false
        } catch (e: Exception) {
            Timber.e(e, "Failed to connect to $peerId via hotspot")
            false
        }
    }

    /**
     * Disconnect from a specific peer
     */
    suspend fun disconnectPeer(peerId: String): Boolean {
        return try {
            connections[peerId]?.close()
            connections.remove(peerId)
            discoveredPeers.remove(peerId)

            if (currentPeerId == peerId) {
                currentPeerId = null
            }

            _events.emit(TransportEvent.Disconnected(peerId))
            Timber.i("Disconnected from $peerId")
            true
        } catch (e: Exception) {
            Timber.e(e, "Error disconnecting from $peerId")
            false
        }
    }

    /**
     * Send data to a specific peer
     */
    override suspend fun sendData(peerId: String, data: ByteArray): Boolean {
        val startTime = System.currentTimeMillis()
        totalPacketsSent++

        // Congestion control: Check if we should throttle
        if (congestionController.shouldThrottle(type, data.size)) {
            Timber.w("Throttling Hotspot send due to congestion (${data.size} bytes)")
            congestionController.recordPacket(type, false, 0, data.size)
            failedSends.incrementAndGet()
            totalPacketsFailed++
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            return false
        }

        // Get recommended delay for pacing
        val delay = congestionController.getRecommendedDelay(type, data.size)
        if (delay > 0) {
            kotlinx.coroutines.delay(delay)
        }

        if (!isHotspotAvailable.get() || !isEnabled.get()) {
            failedSends.incrementAndGet()
            totalPacketsFailed++
            congestionController.recordPacket(type, false, 0, data.size)
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            return false
        }

        val socket = connections[peerId] ?: run {
            Timber.w("No hotspot connection to $peerId")
            failedSends.incrementAndGet()
            totalPacketsFailed++
            congestionController.recordPacket(type, false, 0, data.size)
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            return false
        }

        return try {
            withContext(Dispatchers.IO) {
                socket.getOutputStream().write(data)
                socket.getOutputStream().flush()
            }

            // Update peer last seen
            discoveredPeers[peerId]?.let { peer ->
                discoveredPeers[peerId] = peer.copy(lastSeen = System.currentTimeMillis())
            }

            bytesSent.addAndGet(data.size.toLong())
            successfulSends.incrementAndGet()
            lastActivityTimestamp.set(System.currentTimeMillis())
            
            // Update client count
            lastClientCount = connections.size

            // Record successful transmission and update latency
            val rtt = System.currentTimeMillis() - startTime
            val currentLatency = lastLatencyMs
lastLatencyMs = if (currentLatency == null) rtt else ((currentLatency + rtt) / 2)
            
            _events.emit(TransportEvent.DataSent(peerId, data.size))
            
            congestionController.recordPacket(type, true, rtt, data.size)
            
            // Update packet loss
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            
            true
        } catch (e: IOException) {
            Timber.e(e, "I/O error sending data to $peerId via hotspot")
            failedSends.incrementAndGet()
            totalPacketsFailed++

            // Connection lost - clean up
            connections.remove(peerId)
            discoveredPeers.remove(peerId)
            _events.emit(TransportEvent.PeerLost(peerId))

            if (currentPeerId == peerId) {
                currentPeerId = null
            }

            // Record failed transmission
            val rtt = System.currentTimeMillis() - startTime
            congestionController.recordPacket(type, false, rtt, data.size)

            false
        } catch (e: Exception) {
            Timber.e(e, "Failed to send data to $peerId via hotspot")
            failedSends.incrementAndGet()
            false
        }
    }

    /**
     * Accept incoming connections
     */
    private suspend fun acceptConnections() {
        val socket = serverSocket ?: return

        Timber.i("Hotspot server starting to accept connections")

        while (socket.isBound && !socket.isClosed) {
            try {
                val client = withContext(Dispatchers.IO) {
                    socket.accept()
                }

                val peerId = "hotspot_${client.inetAddress.hostAddress}"
                connections[peerId] = client
                currentPeerId = peerId

                val discoveredPeer = DiscoveredPeer(
                    peerId = peerId,
                    name = client.inetAddress.hostName ?: client.inetAddress.hostAddress ?: "unknown",
                    transportType = TransportType.HOTSPOT,
                    signalStrength = -50,
                    lastSeen = System.currentTimeMillis(),
                    metadata = mapOf(
                        com.aethernet.discovery.DiscoveryMetadataKeys.Hotspot.IS_GATEWAY to isGatewayMode.get(),
                        com.aethernet.discovery.DiscoveryMetadataKeys.Hotspot.CLIENT_COUNT to connections.size
                    )
                )
                discoveredPeers[peerId] = discoveredPeer

                _events.emit(TransportEvent.PeerDiscovered(peerId))
                Timber.i("Hotspot peer connected: $peerId from ${client.inetAddress.hostAddress}")

                // Handle incoming data from this connection
                scope.launch {
                    handleConnection(peerId, client)
                }

            } catch (e: SocketTimeoutException) {
                // Normal timeout, continue accepting
                continue
            } catch (e: Exception) {
                if (socket.isClosed) {
                    Timber.i("Server socket closed, stopping accept loop")
                    break
                }
                Timber.e(e, "Error accepting hotspot connection")
            }
        }

        Timber.i("Hotspot server stopped accepting connections")
    }

    /**
     * Handle incoming data from a connection
     */
    private suspend fun handleConnection(peerId: String, socket: Socket) {
        Timber.d("Starting to handle connection for $peerId")

        try {
            val input = socket.getInputStream()
            val buffer = ByteArray(READ_BUFFER_SIZE)

            while (socket.isConnected && !socket.isClosed) {
                val bytesRead = withContext(Dispatchers.IO) {
                    try {
                        input.read(buffer)
                    } catch (e: SocketTimeoutException) {
                        -1
                    }
                }

                if (bytesRead <= 0) {
                    Timber.d("Connection to $peerId ended (bytesRead=$bytesRead)")
                    break
                }

                val data = buffer.copyOf(bytesRead)

                // Update peer last seen
                discoveredPeers[peerId]?.let { peer ->
                    discoveredPeers[peerId] = peer.copy(lastSeen = System.currentTimeMillis())
                }

                bytesReceived.addAndGet(data.size.toLong())
                lastActivityTimestamp.set(System.currentTimeMillis())
                
                // Update client count
                lastClientCount = connections.size
                
                // Assume this device is the hotspot owner since it's accepting connections
                isHotspotOwner = true

                // Build metadata with real tracked values
                val md = mutableMapOf<String, Any>(
                    "transport_type" to type.name,
                    "bytes_transferred" to (bytesSent.get() + bytesReceived.get()),
                    "bytes_sent" to bytesSent.get(),
                    "bytes_received" to bytesReceived.get(),
                    "last_activity" to lastActivityTimestamp.get()
                )
                
                // Add optional metrics if available
                isHotspotOwner?.let { md["is_hotspot_owner"] = it }
                md["client_count"] = lastClientCount
                lastLatencyMs?.let { md["latency"] = it }
                lastPacketLoss?.let { md["packet_loss"] = it }
                lastRssi?.let { md["signal_strength"] = it }
                
                md["successful_sends"] = successfulSends.get()
                md["failed_sends"] = failedSends.get()
                md["active_connections"] = connections.size
                
                // Send to data channel with comprehensive metadata
                dataChannel.send(TransportData(
                    peerId = peerId,
                    data = data,
                    timestamp = System.currentTimeMillis(),
                    metadata = md
                ))

                _events.emit(TransportEvent.DataReceived(peerId, data.size))
            }
        } catch (e: IOException) {
            Timber.e(e, "I/O error handling hotspot connection for $peerId")
        } catch (e: Exception) {
            Timber.e(e, "Error handling hotspot connection for $peerId")
        } finally {
            // Clean up connection
            try {
                socket.close()
            } catch (e: Exception) {
                Timber.e(e, "Error closing socket for $peerId")
            }

            connections.remove(peerId)
            discoveredPeers.remove(peerId)

            if (currentPeerId == peerId) {
                currentPeerId = null
            }

            _events.emit(TransportEvent.PeerLost(peerId))
            Timber.i("Connection handler for $peerId ended")
        }
    }

    /**
     * Check if hotspot capability is available on this device
     */
    private fun checkHotspotCapability(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Check if WiFi tethering is supported
                wifiManager?.isWifiEnabled == true || wifiManager?.wifiState != WifiManager.WIFI_STATE_UNKNOWN
            } else {
                // Older APIs - assume available but may fail at runtime
                true
            }
        } catch (e: Exception) {
            Timber.w(e, "Cannot determine hotspot capability")
            false
        }
    }

    /**
     * Enable/disable hotspot transport
     */
    fun setEnabled(enabled: Boolean) {
        if (!isHotspotAvailable.get() && enabled) {
            Timber.w("Cannot enable hotspot - not available on this device")
            return
        }

        isEnabled.set(enabled)
        Timber.i("HotspotTransport ${if (enabled) "enabled" else "disabled"}")

        if (!enabled) {
            scope.launch {
                stopDiscovery()
                disconnect(5000)
            }
        }
    }

    /**
     * Get transport statistics
     */
    fun getStats(): HotspotTransportStats {
        return HotspotTransportStats(
            isEnabled = isEnabled.get(),
            isConnected = isConnected(),
            activeConnections = connections.size,
            discoveredPeers = discoveredPeers.size,
            bytesSent = bytesSent.get(),
            bytesReceived = bytesReceived.get(),
            successfulSends = successfulSends.get(),
            failedSends = failedSends.get(),
            health = getHealth()
        )
    }
}

/**
 * Hotspot transport statistics
 */
data class HotspotTransportStats(
    val isEnabled: Boolean,
    val isConnected: Boolean,
    val activeConnections: Int,
    val discoveredPeers: Int,
    val bytesSent: Long,
    val bytesReceived: Long,
    val successfulSends: Long,
    val failedSends: Long,
    val health: ConnectionHealth
)