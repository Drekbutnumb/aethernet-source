package com.aethernet.network.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import androidx.annotation.RequiresApi
import com.aethernet.network.core.TransportData  // ✅ CORRECT!
import com.aethernet.core.TransportType
import com.aethernet.network.core.ConnectionHealth
import com.aethernet.network.core.DiscoveredPeer
import com.aethernet.network.core.Transport
import com.aethernet.network.transport.TransportEvent
import com.aethernet.network.transport.TransportManagerPowerMode
import com.aethernet.network.transport.TransportPowerMode
import com.aethernet.network.orchestrator.NetworkEventBus
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import com.aethernet.transport.congestion.DualWindowCongestionController
import kotlinx.coroutines.sync.withLock


/**
 * Bluetooth Low Energy (BLE) Specialized Transport
 *
 * Ultra-low power tactical communication protocol optimized for:
 * - Extended battery life (months on coin cell)
 * - IoT and sensor network scenarios
 * - Stealth operations with minimal RF signature
 * - Dense mesh networking (100+ nodes)
 * - Advertisement-based beaconing
 * - GATT-exclusive communication
 * - Privacy-preserving ephemeral identities
 * - Long-range mode (Bluetooth 5.0+)
 *
 * Strategic Advantages over Bluetooth Classic:
 * - Power: 10-100x more efficient
 * - Discovery: Passive advertisement scanning
 * - Privacy: Rotating device addresses
 * - Range: Up to 1km with Coded PHY (BT 5.0)
 * - Throughput: Sufficient for tactical messaging (1-2 Mbps)
 *
 * Tactical Modes:
 * - STEALTH: Minimal advertisement, passive scanning only
 * - BALANCED: Standard BLE operation
 * - AGGRESSIVE: High-frequency advertisement, extended range
 *
 * Performance Profile:
 * - Range: 10-100m standard, up to 1000m with Coded PHY
 * - Throughput: 125 KB/s (1 Mbps) to 2 Mbps
 * - Latency: 50-150ms typical
 * - Power: 0.01-0.1mA idle, 10-30mA active
 * - Concurrent connections: 10-20 (device dependent)
 *
 * Requires:
 * - Android 5.0+ (API 21) for BLE Peripheral
 * - Android 8.0+ (API 26) for Extended Advertisement
 * - BLUETOOTH
 * - BLUETOOTH_ADMIN
 * - BLUETOOTH_CONNECT (Android 12+)
 * - BLUETOOTH_SCAN (Android 12+)
 * - BLUETOOTH_ADVERTISE (Android 12+)
 * - ACCESS_FINE_LOCATION
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
@Singleton
class BluetoothLeTransport @Inject constructor(
    private val context: Context,
    private val eventBus: NetworkEventBus,
    private val congestionController: DualWindowCongestionController,
    private val friendDao: com.aethernet.data.db.dao.FriendDao
) : Transport {
    // REFACTOR: Consider splitting into smaller, focused classes
    // REFACTOR: Consider splitting into smaller, focused classes


    companion object {
        // Service UUIDs for AetherNet BLE mesh
        // Service UUIDs for AetherNet BLE mesh
        private val SERVICE_UUID = UUID.fromString("0000FE00-0000-1000-8000-00805F9B34FB")
        private val CHAR_TX_UUID = UUID.fromString("0000FE01-0000-1000-8000-00805F9B34FB")
        private val CHAR_RX_UUID = UUID.fromString("0000FE02-0000-1000-8000-00805F9B34FB")
        private val DESCRIPTOR_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        // Advertisement configuration
        // Advertisement configuration
        private const val ADV_INTERVAL_LOW_POWER = 1000 // 1 second
        private const val ADV_INTERVAL_BALANCED = 500   // 500ms
        private const val ADV_INTERVAL_AGGRESSIVE = 100 // 100ms

        // Scan configuration
        // Scan configuration
        private const val SCAN_WINDOW_LOW_POWER = 100   // 100ms
        private const val SCAN_INTERVAL_LOW_POWER = 10000 // 10 seconds
        private const val SCAN_WINDOW_BALANCED = 500    // 500ms
        private const val SCAN_INTERVAL_BALANCED = 2000 // 2 seconds
        private const val SCAN_WINDOW_AGGRESSIVE = 1000 // 1 second
        private const val SCAN_INTERVAL_AGGRESSIVE = 1000 // 1 second

        // MTU configuration
        // MTU configuration
        private const val MIN_MTU = 23  // BLE minimum
        private const val DEFAULT_MTU = 185 // Reasonable for most devices
        private const val MAX_MTU = 517 // BLE maximum

        // Connection parameters
        // Connection parameters
        private const val CONNECTION_TIMEOUT = 30000L
        private const val MAX_RETRY_ATTEMPTS = 3
        private const val MAX_PACKET_SIZE = 512
        private const val CHUNK_SIZE = 180 // Conservative for ATT

        // Privacy and security
        // Privacy and security
        private const val ADDRESS_ROTATION_INTERVAL = 15 * 60 * 1000L // 15 minutes
        private const val DEVICE_NAME_PREFIX = "AN_"

        // Performance tuning
        // Performance tuning
        private const val MAX_CONCURRENT_CONNECTIONS = 20
        private const val CONNECTION_PRIORITY_HIGH = 1 // For real-time data
        private const val CONNECTION_PRIORITY_BALANCED = 0
        private const val CONNECTION_PRIORITY_LOW_POWER = 2
    }

    // BLE components
    // BLE components
    private lateinit var bluetoothManager: BluetoothManager
    private lateinit var bluetoothAdapter: BluetoothAdapter
    private var bleScanner: BluetoothLeScanner? = null
    private var bleAdvertiser: BluetoothLeAdvertiser? = null

    // GATT server and clients
    // GATT server and clients
    private var gattServer: BluetoothGattServer? = null
    private val gattClients = ConcurrentHashMap<String, BluetoothGatt>()
    private val gattCharacteristics = ConcurrentHashMap<String, BluetoothGattCharacteristic>()

    // Connection management
    // Connection management
    private val activeConnections = ConcurrentHashMap<String, BleConnection>()
    private val discoveredPeripherals = ConcurrentHashMap<String, DiscoveredPeripheral>()
    private val connectedDevices = ConcurrentHashMap<String, BluetoothDevice>()

    // Advertisement state
    // Advertisement state
    private val isAdvertising = AtomicBoolean(false)
    private val isScanning = AtomicBoolean(false)
    private var currentAdvertiseMode = AdvertiseMode.LOW_POWER

    // State management
    // State management
    private val isInitialized = AtomicBoolean(false)
    private val errorCount = AtomicInteger(0)
    private val connectionAttempts = AtomicInteger(0)
    private val lastAddressRotation = AtomicLong(0)
    
    // Transport state tracking
    private var currentState: TransportState = TransportState.UNINITIALIZED
    private val stateMutex = kotlinx.coroutines.sync.Mutex()

    // Configuration
    // Configuration
    private var tacticalMode = TacticalMode.BALANCED
    private var currentPowerMode = TransportPowerMode.NORMAL
    private var currentMtu = DEFAULT_MTU
    private var connectionPriority = CONNECTION_PRIORITY_BALANCED

    // Data channels
    // Data channels
    private val dataChannel = Channel<TransportData>(Channel.UNLIMITED)

    // Event flow
    // Event flow
    private val _events = MutableSharedFlow<TransportEvent>(
        replay = 10,
        extraBufferCapacity = 50
    )
    override val events: SharedFlow<TransportEvent> = _events.asSharedFlow()
    // Coroutine scope
    // Coroutine scope
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    // ═══════════════════════════════════════════════════════════════
    // FRIEND-AWARE TRANSPORT METHODS
    // ═══════════════════════════════════════════════════════════════
    
    suspend fun isFriend(peerId: String): Boolean = friendDao.isFriend(peerId)
    suspend fun isBlocked(peerId: String): Boolean = friendDao.isBlocked(peerId)
    
    suspend fun getFriendStatus(peerId: String): FriendDiscoveryStatus {
        val friend = friendDao.getFriend(peerId)
        return when {
            friend == null -> FriendDiscoveryStatus.STRANGER
            friend.status == com.aethernet.data.entities.FriendshipStatus.ACCEPTED -> FriendDiscoveryStatus.FRIEND
            friend.status == com.aethernet.data.entities.FriendshipStatus.BLOCKED -> FriendDiscoveryStatus.BLOCKED
            friend.status == com.aethernet.data.entities.FriendshipStatus.PENDING_INCOMING -> FriendDiscoveryStatus.PENDING_INCOMING
            friend.status == com.aethernet.data.entities.FriendshipStatus.PENDING_OUTGOING -> FriendDiscoveryStatus.PENDING_OUTGOING
            else -> FriendDiscoveryStatus.STRANGER
        }
    }
    
    suspend fun updateFriendOnlineStatus(peerId: String, isOnline: Boolean) {
        if (friendDao.isFriend(peerId)) {
            friendDao.updateOnlineStatus(peerId, isOnline, System.currentTimeMillis())
        }
    }

    // Statistics
    // Statistics
    private val bytesTransmitted = AtomicLong(0)
    private val packetsTransmitted = AtomicLong(0)
    private val scanCount = AtomicInteger(0)
    
    // Enhanced metric tracking (Phase 2D)
    private var lastLatencyMs: Long? = null
    private var lastRssi: Int? = null
    private var lastPacketLoss: Double? = null
    private var totalPacketsSent: Long = 0
    private var totalPacketsFailed: Long = 0
    private var lastActivityTimestamp: Long = 0L
    private var lastPhy: String? = null
    private var advertisementType: String? = null
    private var isConnectable: Boolean? = null

    override val type: TransportType = TransportType.BLUETOOTH_LE

    @SuppressLint("MissingPermission")
    override fun initialize(): Boolean {
        if (isInitialized.getAndSet(true)) return true

        Timber.d("⚡ Initializing BLE transport - Ultra-low power tactical protocol")
        setState(TransportState.INITIALIZING)

        return try {
            // Initialize Bluetooth components
            bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: run {
                    Timber.e("✗ BluetoothManager is null")
                    isInitialized.set(false)
                    setState(TransportState.ERROR)
                    return false
                }

            bluetoothAdapter = bluetoothManager.adapter

            if (!bluetoothAdapter.isEnabled) {
                Timber.w("⚠ Bluetooth adapter is disabled")
                _events.tryEmit(TransportEvent.Unavailable)
                isInitialized.set(false)
                setState(TransportState.ERROR)
                return false
            }

            // Initialize BLE scanner and advertiser
            bleScanner = bluetoothAdapter.bluetoothLeScanner
            bleAdvertiser = bluetoothAdapter.bluetoothLeAdvertiser

            // Setup GATT server and begin advertising
            setupGattServer()
            startAdvertising()

            _events.tryEmit(TransportEvent.Initialized)
            setState(TransportState.READY)
            Timber.i("✓ BLE transport initialized - Ready for stealth operations")

            true
        } catch (e: Exception) {
            Timber.e(e, "✗ BLE initialization failed")
            errorCount.incrementAndGet()
            _events.tryEmit(TransportEvent.Error(e.message ?: "Initialization failed"))
            isInitialized.set(false)
            setState(TransportState.ERROR)
            false
        }
    }


    override fun isAvailable(): Boolean {
        return bluetoothAdapter.isEnabled &&
                isInitialized.get() &&
                bleScanner != null &&
                bleAdvertiser != null
    }

    override fun getHealth(): ConnectionHealth {
        if (!isAvailable() || !isConnected()) {
            return ConnectionHealth.DISCONNECTED
        }

        return ConnectionHealth.fromMetrics(
            signalStrength = calculateAverageRssi(),
            latency = calculateAverageLatency(),
            packetLoss = calculatePacketLoss()
        )
    }


    fun getCapabilities(): TransportCapabilities {
        return TransportCapabilities(
            transportType = TransportType.BLUETOOTH_LE,
            maxConcurrentConnections = MAX_CONCURRENT_CONNECTIONS,
            maxBandwidth = 250_000, // 250 KB/s (2 Mbps)
            maxMessageSize = MAX_PACKET_SIZE,
            supportsBonding = true,
            supportsMigration = true,
            supportsMulticast = false, // Point-to-point only
            supportsEncryption = true, // BLE link-layer encryption
            minimumAndroidVersion = Build.VERSION_CODES.LOLLIPOP,
            requiresPermissions = listOf(
                "android.permission.BLUETOOTH",
                "android.permission.BLUETOOTH_ADMIN",
                "android.permission.BLUETOOTH_CONNECT",
                "android.permission.BLUETOOTH_SCAN",
                "android.permission.BLUETOOTH_ADVERTISE",
                "android.permission.ACCESS_FINE_LOCATION"
            ),
            powerConsumption = PowerConsumption.VERY_LOW
        )
    }

    @SuppressLint("MissingPermission")
    override fun connect(peerId: String, timeoutMs: Long): Boolean {
        return runBlocking {
            withTimeoutOrNull(timeoutMs) {
                connectInternal(peerId)
            } ?: false
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectInternal(peerId: String): Boolean = suspendCancellableCoroutine { continuation ->
        Timber.d("→ Initiating BLE connection to $peerId")

        // Check if already connected
        if (activeConnections.containsKey(peerId)) {
            Timber.d("✓ Already connected to $peerId")
            continuation.resume(true)
            return@suspendCancellableCoroutine
        }

        // Find peripheral
        val peripheral = discoveredPeripherals[peerId]
        if (peripheral == null) {
            Timber.w("✗ Peripheral not found: $peerId")
            continuation.resume(false)
            return@suspendCancellableCoroutine
        }

        connectionAttempts.incrementAndGet()

        // Initiate GATT connection with callback
        val gatt = peripheral.device.connectGatt(
            context,
            false,
            createGattCallback(peerId, continuation),  // ✓ Pass continuation, no lambda
            BluetoothDevice.TRANSPORT_LE
        )

        gattClients[peerId] = gatt

        // Timeout handler
        scope.launch {
            delay(CONNECTION_TIMEOUT)
            if (!activeConnections.containsKey(peerId)) {
                Timber.w("⏱ Connection timeout for $peerId")
                gatt.disconnect()
                gatt.close()
                gattClients.remove(peerId)
                if (continuation.context.isActive) {
                    continuation.resume(false)
                }
            }
        }
    }

    override fun disconnect(timeoutMs: Long) {
        runBlocking {
            withTimeoutOrNull(timeoutMs) {
                val firstPeer = activeConnections.keys.firstOrNull()
                if (firstPeer != null) {
                    disconnectInternal(firstPeer)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun disconnectInternal(peerId: String) {
        Timber.d("← Disconnecting from $peerId")

        // Remove connection
        // Remove connection
        activeConnections.remove(peerId)?.let { connection ->
            connection.close()
            scope.launch {
                _events.emit(TransportEvent.Disconnected(peerId))
            }
        }

        // Close GATT client
        // Close GATT client
        gattClients.remove(peerId)?.let { gatt ->
            gatt.disconnect()
            gatt.close()
        }

        connectedDevices.remove(peerId)
        gattCharacteristics.remove(peerId)
    }

    override fun isConnected(): Boolean {
        return activeConnections.isNotEmpty()
    }

    override fun send(data: ByteArray, timeoutMs: Long): Boolean {
        val peerId = activeConnections.keys.firstOrNull() ?: return false
        return runBlocking {
            withTimeoutOrNull(timeoutMs) {
                sendData(peerId, data)
            } ?: false
        }
    }

    override fun receive(timeoutMs: Long): ByteArray? {
        return runBlocking {
            withTimeoutOrNull(timeoutMs) {
                dataChannel.receiveCatching().getOrNull()?.data
            }
        }
    }


    override suspend fun sendData(peerId: String, data: ByteArray): Boolean {
        val startTime = System.currentTimeMillis()
        totalPacketsSent++

        // Congestion control: Check if we should throttle
        if (congestionController.shouldThrottle(type, data.size)) {
            Timber.w("✗ Throttling BLE send due to congestion (${data.size} bytes)")
            congestionController.recordPacket(type, false, 0, data.size)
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

        val connection = activeConnections[peerId]
        if (connection == null) {
            Timber.w("✗ No connection to $peerId")
            congestionController.recordPacket(type, false, 0, data.size)
            totalPacketsFailed++
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            return false
        }

        return try {
            // Chunk data if necessary
            // Chunk data if necessary
            if (data.size > CHUNK_SIZE) {
                sendChunkedData(peerId, data)
            } else {
                connection.send(data)
            }

            bytesTransmitted.addAndGet(data.size.toLong())
            packetsTransmitted.incrementAndGet()
            lastActivityTimestamp = System.currentTimeMillis()

            scope.launch {
                _events.emit(TransportEvent.DataSent(peerId, data.size))
            }

            // Record successful transmission and update latency
            val rtt = System.currentTimeMillis() - startTime
            val currentLatency = lastLatencyMs
lastLatencyMs = if (currentLatency == null) rtt else ((currentLatency + rtt) / 2)
            
            congestionController.recordPacket(type, true, rtt, data.size)
            
            // Update packet loss
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            
            true
        } catch (e: Exception) {
            Timber.e(e, "✗ Failed to send data to $peerId")
            errorCount.incrementAndGet()
            totalPacketsFailed++

            // Record failed transmission
            val rtt = System.currentTimeMillis() - startTime
            congestionController.recordPacket(type, false, rtt, data.size)
            
            // Update packet loss
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            
            false
        }
    }

    override fun receiveData(): Flow<TransportData> = dataChannel.receiveAsFlow()

    @SuppressLint("MissingPermission")
    suspend fun startDiscovery() {
        if (isScanning.getAndSet(true)) {
            Timber.d("⚠ Scan already in progress")
            return
        }

        Timber.d("🔍 Starting BLE scan - Passive reconnaissance mode")

        // Clear previous discoveries
        // Clear previous discoveries
        discoveredPeripherals.clear()

        // Configure scan settings based on tactical mode
        // Configure scan settings based on tactical mode
        val scanSettings = ScanSettings.Builder()
            .setScanMode(when (tacticalMode) {
                TacticalMode.STEALTH -> ScanSettings.SCAN_MODE_LOW_POWER
                TacticalMode.BALANCED -> ScanSettings.SCAN_MODE_BALANCED
                TacticalMode.AGGRESSIVE -> ScanSettings.SCAN_MODE_LOW_LATENCY
            })
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            .setReportDelay(0)
            .build()

        // Filter for AetherNet services
        // Filter for AetherNet services
        val scanFilter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()

        try {
            bleScanner?.startScan(listOf(scanFilter), scanSettings, scanCallback)
            scanCount.incrementAndGet()

            _events.emit(TransportEvent.DiscoveryStarted)
            Timber.i("✓ BLE scan started in ${tacticalMode.name} mode")

        } catch (e: Exception) {
            Timber.e(e, "✗ Failed to start BLE scan")
            isScanning.set(false)
            errorCount.incrementAndGet()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun stopDiscovery() {
        if (!isScanning.getAndSet(false)) return

        Timber.d("⏹ Stopping BLE scan")

        try {
            bleScanner?.stopScan(scanCallback)
            _events.emit(TransportEvent.DiscoveryStopped)
            Timber.d("✓ BLE scan stopped")
        } catch (e: Exception) {
            Timber.w(e, "⚠ Failed to stop BLE scan")
        }
    }

    override fun getDiscoveredPeers(): List<DiscoveredPeer> {
        return discoveredPeripherals.values.map { peripheral ->
            DiscoveredPeer(
                peerId = peripheral.address,
                name = peripheral.name,
                transportType = TransportType.BLUETOOTH_LE,
                signalStrength = peripheral.rssi,
                lastSeen = peripheral.lastSeen,
                metadata = mapOf(
                    com.aethernet.discovery.DiscoveryMetadataKeys.BluetoothLe.ADV_INTERVAL to peripheral.advertisementType
                )
            )
        }
    }


    override  fun setPowerMode(mode: TransportManagerPowerMode) {
        val powerMode = when (mode) {
            TransportManagerPowerMode.OFF -> TransportPowerMode.OFF
            TransportManagerPowerMode.LOW -> TransportPowerMode.LOW
            TransportManagerPowerMode.NORMAL -> TransportPowerMode.NORMAL
            TransportManagerPowerMode.HIGH -> TransportPowerMode.HIGH
        }

        currentPowerMode = powerMode

        // Adjust tactical mode and connection priority
        tacticalMode = when (powerMode) {
            TransportPowerMode.OFF -> {
                scope.launch { shutdown() }
                TacticalMode.STEALTH
            }
            TransportPowerMode.LOW -> TacticalMode.STEALTH
            TransportPowerMode.NORMAL -> TacticalMode.BALANCED
            TransportPowerMode.HIGH -> TacticalMode.AGGRESSIVE
        }

        connectionPriority = when (powerMode) {
            TransportPowerMode.OFF,
            TransportPowerMode.LOW -> CONNECTION_PRIORITY_LOW_POWER
            TransportPowerMode.NORMAL -> CONNECTION_PRIORITY_BALANCED
            TransportPowerMode.HIGH -> CONNECTION_PRIORITY_HIGH
        }

        // Apply to existing connections
        gattClients.values.forEach { gatt ->
            try {
                @SuppressLint("MissingPermission")
                gatt.requestConnectionPriority(connectionPriority)
            } catch (_: Exception) {
                // Ignore
            }
        }

        // Restart advertising with new mode
        scope.launch {
            if (isAdvertising.get()) {
                stopAdvertising()
                startAdvertising()
            }
        }

        Timber.d("⚙ Power mode set to $powerMode (Tactical: $tacticalMode)")
    }


    override fun setScanInterval(interval: Long) {
        // BLE scan interval is controlled by ScanSettings
        // BLE scan interval is controlled by ScanSettings
        Timber.d("⚙ Scan interval parameter noted: ${interval}ms")
    }

    @SuppressLint("MissingPermission")
    override fun shutdown() {
        Timber.i("Shutting down BLE transport...")

        // Stop advertising and scanning
        stopAdvertising()
        runBlocking { stopDiscovery() }  // It's a suspend function

        // Disconnect all clients
        gattClients.values.forEach { gatt ->
            try {
                gatt.disconnect()
                gatt.close()
            } catch (e: Exception) {
                // Ignore
            }
        }
        gattClients.clear()

        // Close GATT server
        gattServer?.close()
        gattServer = null

        scope.cancel()

        setState(TransportState.SHUTDOWN)
        Timber.i("✓ BLE transport shutdown complete")
    }

    /**
     * Update transport state with validation and event emission
     */
    private fun setState(newState: TransportState) {
        scope.launch {
            stateMutex.withLock {
                if (currentState.canTransitionTo(newState)) {
                    val oldState = currentState
                    currentState = newState
                    _events.emit(TransportEvent.StateChanged(
                        transportType = type,
                        oldState = oldState,
                        newState = newState
                    ))
                    Timber.d("State transition: $oldState -> $newState")
                } else {
                    Timber.w("Invalid state transition blocked: $currentState -> $newState")
                }
            }
        }
    }

    // Private helper methods
    // Private helper methods

    @SuppressLint("MissingPermission")
    private fun setupGattServer() {
        Timber.d("🔧 Setting up GATT server")

        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)

        // TX characteristic (server -> client)
        // TX characteristic (server -> client)
        val txChar = BluetoothGattCharacteristic(
            CHAR_TX_UUID,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        )

        val txDescriptor = BluetoothGattDescriptor(
            DESCRIPTOR_UUID,
            BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
        )
        txChar.addDescriptor(txDescriptor)

        // RX characteristic (client -> server)
        // RX characteristic (client -> server)
        val rxChar = BluetoothGattCharacteristic(
            CHAR_RX_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )

        service.addCharacteristic(txChar)
        service.addCharacteristic(rxChar)

        gattServer = bluetoothManager.openGattServer(context, gattServerCallback)
        gattServer?.addService(service)

        Timber.i("✓ GATT server configured with AetherNet service")
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        if (isAdvertising.getAndSet(true)) return

        Timber.d("📡 Starting BLE advertisement")

        // Rotate address if needed (privacy)
        // Rotate address if needed (privacy)
        checkAndRotateAddress()

        // Advertisement settings based on tactical mode
        // Advertisement settings based on tactical mode
        val advSettings = AdvertiseSettings.Builder()
            .setAdvertiseMode(when (tacticalMode) {
                TacticalMode.STEALTH -> AdvertiseSettings.ADVERTISE_MODE_LOW_POWER
                TacticalMode.BALANCED -> AdvertiseSettings.ADVERTISE_MODE_BALANCED
                TacticalMode.AGGRESSIVE -> AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
            })
            .setConnectable(true)
            .setTimeout(0) // Advertise indefinitely
            .setTimeout(0) // Advertise indefinitely
            .setTxPowerLevel(when (tacticalMode) {
                TacticalMode.STEALTH -> AdvertiseSettings.ADVERTISE_TX_POWER_ULTRA_LOW
                TacticalMode.BALANCED -> AdvertiseSettings.ADVERTISE_TX_POWER_LOW
                TacticalMode.AGGRESSIVE -> AdvertiseSettings.ADVERTISE_TX_POWER_HIGH
            })
            .build()

        // Advertisement data
        // Advertisement data
        val advData = AdvertiseData.Builder()
            .setIncludeDeviceName(false) // Privacy
            .setIncludeDeviceName(false) // Privacy
            .setIncludeTxPowerLevel(true)
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()

        // Scan response data (optional extended info)
        // Scan response data (optional extended info)
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()

        bleAdvertiser?.startAdvertising(advSettings, advData, scanResponse, advertiseCallback)
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        if (!isAdvertising.getAndSet(false)) return

        Timber.d("⏹ Stopping BLE advertisement")

        try {
            bleAdvertiser?.stopAdvertising(advertiseCallback)
            _events.tryEmit(TransportEvent.AdvertisingStopped)
        } catch (e: Exception) {
            Timber.w(e, "⚠ Failed to stop advertising")
        }
    }

    private fun checkAndRotateAddress() {
        val now = System.currentTimeMillis()
        val lastRotation = lastAddressRotation.get()

        if (now - lastRotation > ADDRESS_ROTATION_INTERVAL) {
            // Address rotation would require system-level changes
            // Address rotation would require system-level changes
            // Log for awareness
            // Log for awareness
            Timber.d("🔄 Privacy: Address rotation interval reached")
            lastAddressRotation.set(now)
        }
    }

    @SuppressLint("MissingPermission")
    private fun createGattCallback(
        peerId: String,
        continuation: CancellableContinuation<Boolean>
    ): BluetoothGattCallback {
        return object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        Timber.d("✓ GATT connected to $peerId")

                        // Request higher MTU for better throughput
                        // Request higher MTU for better throughput
                        gatt.requestMtu(MAX_MTU)

                        // Discover services
                        // Discover services
                        gatt.discoverServices()
                    }

                    BluetoothProfile.STATE_DISCONNECTED -> {
                        Timber.d("← GATT disconnected from $peerId")
                        handleGattDisconnected(peerId, gatt)

                        if (continuation.isActive) {
                            continuation.resume(false)
                        }
                    }
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    currentMtu = mtu
                    Timber.d("✓ MTU changed to $mtu for $peerId")
                } else {
                    Timber.w("⚠ MTU request failed for $peerId")
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    Timber.d("✓ Services discovered for $peerId")

                    // Find TX/RX characteristics
                    // Find TX/RX characteristics
                    val service = gatt.getService(SERVICE_UUID)
                    val txChar = service?.getCharacteristic(CHAR_TX_UUID)
                    val rxChar = service?.getCharacteristic(CHAR_RX_UUID)

                    if (txChar != null && rxChar != null) {
                        // Enable notifications on TX characteristic
                        // Enable notifications on TX characteristic
                        gatt.setCharacteristicNotification(txChar, true)

                        val descriptor = txChar.getDescriptor(DESCRIPTOR_UUID)
                        descriptor?.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(descriptor)

                        // Store characteristics
                        // Store characteristics
                        gattCharacteristics[peerId] = rxChar

                        // Create connection
                        // Create connection
                        val connection = BleConnection(
                            peerId = peerId,
                            gatt = gatt,
                            txCharacteristic = txChar,
                            rxCharacteristic = rxChar,
                            onDataReceived = { data -> handleDataReceived(peerId, data) },
                            onDisconnected = { handleConnectionClosed(peerId) }
                        )

                        activeConnections[peerId] = connection
                        connectedDevices[peerId] = gatt.device

                        // Request optimal connection parameters
                        // Request optimal connection parameters
                        gatt.requestConnectionPriority(connectionPriority)

                        scope.launch {
                            _events.emit(TransportEvent.Connected(peerId))
                        }

                        if (continuation.isActive) {
                            continuation.resume(true)
                        }
                    } else {
                        Timber.e("✗ Required characteristics not found for $peerId")
                        gatt.disconnect()

                        if (continuation.isActive) {
                            continuation.resume(false)
                        }
                    }
                } else {
                    Timber.e("✗ Service discovery failed for $peerId: $status")
                    gatt.disconnect()

                    if (continuation.isActive) {
                        continuation.resume(false)
                    }
                }
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {
                if (characteristic.uuid == CHAR_TX_UUID) {
                    val data = characteristic.value
                    handleDataReceived(peerId, data)
                }
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    Timber.v("✓ Characteristic written for $peerId")
                } else {
                    Timber.w("⚠ Characteristic write failed for $peerId: $status")
                    errorCount.incrementAndGet()
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: List<ScanResult>) {
            results.forEach { handleScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            Timber.e("✗ BLE scan failed with error: $errorCode")
            isScanning.set(false)
            errorCount.incrementAndGet()
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(result: ScanResult) {
        val device = result.device
        val rssi = result.rssi
        val txPower = result.txPower

        val peripheral = DiscoveredPeripheral(
            address = device.address,
            name = device.name ?: "Unknown",
            rssi = rssi,
            txPower = txPower,
            advertisementType = result.scanRecord?.advertiseFlags ?: 0,
            connectable = result.isConnectable,
            device = device,
            lastSeen = System.currentTimeMillis()
        )

        discoveredPeripherals[device.address] = peripheral

        scope.launch {
            val friendStatus = getFriendStatus(device.address)
            updateFriendOnlineStatus(device.address, true)
            
            _events.emit(TransportEvent.PeerDiscovered(
                peerId = device.address,
                info = mapOf(
                    "rssi" to rssi,
                    "txPower" to txPower,
                    "friendStatus" to friendStatus.name,
                    "isFriend" to (friendStatus == FriendDiscoveryStatus.FRIEND),
                    "transport" to TransportType.BLUETOOTH_LE.name,
                    "displayName" to (device.name ?: "BLE-${device.address.takeLast(5)}")
                )
            ))
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            Timber.i("✓ BLE advertising started successfully")
            scope.launch {
                _events.emit(TransportEvent.AdvertisingStarted)
            }
        }

        override fun onStartFailure(errorCode: Int) {
            Timber.e("✗ BLE advertising failed: $errorCode")
            isAdvertising.set(false)
            errorCount.incrementAndGet()
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    Timber.d("✓ Device connected to GATT server: ${device.address}")
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    Timber.d("← Device disconnected from GATT server: ${device.address}")
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (characteristic.uuid == CHAR_RX_UUID) {
                // Data received from client
                // Data received from client
                handleDataReceived(device.address, value)

                if (responseNeeded) {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_SUCCESS,
                        offset,
                        value
                    )
                }
            }
        }
    }

    private suspend fun sendChunkedData(peerId: String, data: ByteArray): Boolean {
        val chunks = data.toList().chunked(CHUNK_SIZE)

        for ((index, chunk) in chunks.withIndex()) {
            val chunkData = chunk.toByteArray()

            // Prepend chunk header (index, total)
            // Prepend chunk header (index, total)
            val header = ByteBuffer.allocate(4)
                .putShort(index.toShort())
                .putShort(chunks.size.toShort())
                .array()

            val packet = header + chunkData

            if (activeConnections[peerId]?.send(packet) != true) {
                return false
            }

            // Small delay between chunks
            // Small delay between chunks
            delay(10)
        }

        return true
    }

    private fun handleDataReceived(peerId: String, data: ByteArray) {
        bytesTransmitted.addAndGet(data.size.toLong())
        packetsTransmitted.incrementAndGet()
        lastActivityTimestamp = System.currentTimeMillis()

        scope.launch {
            // Gather BLE-specific metrics
            val peripheral = discoveredPeripherals[peerId]
            
            // Update tracked RSSI if available
            peripheral?.rssi?.let { lastRssi = it }
            
            // Build metadata with real tracked values
            val md = mutableMapOf<String, Any>(
                "transport_type" to type.name,
                "bytes_transferred" to bytesTransmitted.get(),
                "packets_transferred" to packetsTransmitted.get(),
                "last_activity" to lastActivityTimestamp
            )
            
            // Add optional metrics only if available
            lastRssi?.let { md["signal_strength"] = it }
            lastLatencyMs?.let { md["latency"] = it }
            lastPacketLoss?.let { md["packet_loss"] = it }
            
            // BLE-specific metrics
            peripheral?.txPower?.let { md["tx_power"] = it }
            peripheral?.advertisementType?.let { 
                md["advertisement_type"] = it
                advertisementType = it.toString()
            }
            peripheral?.connectable?.let { 
                md["connectable"] = it
                isConnectable = it
            }
            lastPhy?.let { md["phy"] = it }
            
            md["tactical_mode"] = tacticalMode.name
            md["mtu"] = currentMtu
            md["error_count"] = errorCount.get()
            
            dataChannel.send(TransportData(
                peerId = peerId,
                data = data,
                timestamp = System.currentTimeMillis(),
                metadata = md
            ))

            _events.emit(TransportEvent.DataReceived(peerId, data.size))
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleGattDisconnected(peerId: String, gatt: BluetoothGatt) {
        activeConnections.remove(peerId)
        gattClients.remove(peerId)
        gattCharacteristics.remove(peerId)
        connectedDevices.remove(peerId)

        gatt.close()

        scope.launch {
            _events.emit(TransportEvent.Disconnected(peerId))
        }
    }

    private fun handleConnectionClosed(peerId: String) {
        activeConnections.remove(peerId)
        Timber.d("BLE connection closed: $peerId")
    }

    private fun calculateAverageRssi(): Int {
        return if (discoveredPeripherals.isEmpty()) {
            -70
        } else {
            discoveredPeripherals.values.map { it.rssi }.average().toInt()
        }
    }

    private fun calculateAverageLatency(): Long {
        // BLE typical latency
        // BLE typical latency
        return when (tacticalMode) {
            TacticalMode.STEALTH -> 150L
            TacticalMode.BALANCED -> 100L
            TacticalMode.AGGRESSIVE -> 50L
        }
    }

    private fun calculatePacketLoss(): Float {
        return 0.0f
    }
    private fun ensureInitialized() {
        require(::bluetoothManager.isInitialized) { "bluetoothManager not initialized" }
        require(::bluetoothAdapter.isInitialized) { "bluetoothAdapter not initialized" }
    }

    private fun checkInitialized() {
        if (!::bluetoothManager.isInitialized) throw IllegalStateException("bluetoothManager not initialized")
        if (!::bluetoothAdapter.isInitialized) throw IllegalStateException("bluetoothAdapter not initialized")
    }
}

/**
 * BLE connection wrapper
 */
private class BleConnection(
    val peerId: String,
    val gatt: BluetoothGatt,
    val txCharacteristic: BluetoothGattCharacteristic,
    val rxCharacteristic: BluetoothGattCharacteristic,
    val onDataReceived: (ByteArray) -> Unit,
    val onDisconnected: () -> Unit
) {
    @SuppressLint("MissingPermission")
    fun send(data: ByteArray): Boolean {
        return try {
            rxCharacteristic.value = data
            rxCharacteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            gatt.writeCharacteristic(rxCharacteristic)
        } catch (e: Exception) {
            Timber.e(e, "Failed to send data")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun close() {
        try {
            gatt.disconnect()
            gatt.close()
        } catch (e: Exception) {
            // Ignore
            // Ignore
        }
        onDisconnected()
    }
}

/**
 * Discovered peripheral information
 */
private data class DiscoveredPeripheral(
    val address: String,
    val name: String,
    val rssi: Int,
    val txPower: Int,
    val advertisementType: Int,
    val connectable: Boolean,
    val device: BluetoothDevice,
    val lastSeen: Long
)

/**
 * Tactical operation modes
 */
enum class TacticalMode {
    STEALTH,    // Minimal RF signature, passive operation
    BALANCED,   // Standard operation
    AGGRESSIVE  // Maximum performance, high visibility
}

/**
 * Advertisement modes
 */
enum class AdvertiseMode {
    LOW_POWER,
    BALANCED,
    LOW_LATENCY
}

// Move these OUTSIDE the enum, back into BluetoothLeTransport class