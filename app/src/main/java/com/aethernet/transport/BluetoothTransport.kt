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
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import com.aethernet.models.ScanMode
import com.aethernet.network.core.ConnectionHealth
import com.aethernet.network.core.DiscoveredPeer
import com.aethernet.network.core.Transport
import com.aethernet.network.core.TransportData
import com.aethernet.core.TransportType
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking  // ADD THIS
import kotlinx.coroutines.withTimeoutOrNull  // ADD THIS
import com.aethernet.transport.congestion.DualWindowCongestionController

enum class ScanMode {
    LOW_POWER,
    BALANCED,
    AGGRESSIVE
}

/**
 * Bluetooth Transport Implementation
 *
 * Provides energy-efficient communication using both Bluetooth Classic and BLE with:
 * - Dual-mode operation (Classic + BLE)
 * - GATT service for BLE communication
 * - RFCOMM for Classic Bluetooth
 * - Automatic mode selection based on data size
 * - Connection multiplexing
 * - Adaptive MTU negotiation
 * - Power-efficient scanning
 * - Background advertisement
 * - Mesh networking support via BLE
 * - Fast reconnection using cached devices
 */
@Singleton
class BluetoothTransport @Inject constructor(
    private val context: Context,
    private val eventBus: NetworkEventBus,
    private val congestionController: DualWindowCongestionController,
    private val friendDao: com.aethernet.data.db.dao.FriendDao
) : Transport {

    override val type: TransportType = TransportType.BLUETOOTH_CLASSIC

    companion object {
        // Service UUIDs
        // Service UUIDs
        private val SERVICE_UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
        private val BLE_SERVICE_UUID = UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb")
        private val CHARACTERISTIC_UUID = UUID.fromString("00002a01-0000-1000-8000-00805f9b34fb")

        // Configuration
        // Configuration
        private const val MAX_RETRY_ATTEMPTS = 3
        private const val CONNECTION_TIMEOUT = 30000L
        private const val SCAN_DURATION = 10000L
        private const val DEFAULT_MTU = 512
        private const val MAX_BLE_PACKET_SIZE = 512
        private const val SERVICE_NAME = "AetherNet"
    }

    // Bluetooth components
    // Bluetooth components
    private lateinit var bluetoothManager: BluetoothManager
    private lateinit var bluetoothAdapter: BluetoothAdapter
    private var bluetoothLeScanner: BluetoothLeScanner? = null
    private var bluetoothLeAdvertiser: BluetoothLeAdvertiser? = null

    // GATT server for BLE
    // GATT server for BLE
    private var gattServer: BluetoothGattServer? = null
    private val gattConnections = ConcurrentHashMap<String, BluetoothGatt>()

    // Classic Bluetooth server
    // Classic Bluetooth server
    private var serverSocket: BluetoothServerSocket? = null
    private var serverJob: Job? = null

    // Connection management
    // Connection management
    private val activeConnections = ConcurrentHashMap<String, BluetoothConnection>()
    private val discoveredDevices = ConcurrentHashMap<String, DiscoveredDevice>()
    private val bondedDevices = ConcurrentHashMap<String, BluetoothDevice>()

    // Scanning state
    // Scanning state
    private val isScanning = AtomicBoolean(false)
    private val isAdvertising = AtomicBoolean(false)
    private var scanJob: Job? = null

    // State management
    // State management
    private val isInitialized = AtomicBoolean(false)
    private val errorCount = AtomicInteger(0)

    // Broadcast receiver
    // Broadcast receiver
    private var broadcastReceiver: BluetoothBroadcastReceiver? = null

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

    /**
     * Check if peer is a friend or has pending friend request
     */
    suspend fun isFriendOrPending(peerId: String): Boolean {
        return friendDao.isFriend(peerId) || friendDao.isPending(peerId)
    }

    /**
     * Check if peer is an accepted friend
     */
    suspend fun isFriend(peerId: String): Boolean {
        return friendDao.isFriend(peerId)
    }

    /**
     * Check if peer is blocked
     */
    suspend fun isBlocked(peerId: String): Boolean {
        return friendDao.isBlocked(peerId)
    }

    /**
     * Get friend status for discovered peer
     */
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

    /**
     * Update friend online status when discovered
     */
    suspend fun updateFriendOnlineStatus(peerId: String, isOnline: Boolean) {
        if (friendDao.isFriend(peerId)) {
            friendDao.updateOnlineStatus(peerId, isOnline, System.currentTimeMillis())
        }
    }

    /**
     * Get prioritized connection list (friends first)
     */
    suspend fun getPrioritizedPeers(): List<String> {
        val allPeers = discoveredDevices.keys.toList()
        val friends = allPeers.filter { friendDao.isFriend(it) }
        val pending = allPeers.filter { friendDao.isPending(it) && it !in friends }
        val strangers = allPeers.filter { it !in friends && it !in pending && !friendDao.isBlocked(it) }
        return friends + pending + strangers
    }

    // Configuration
    // Configuration
    private var currentPowerMode = TransportManagerPowerMode.NORMAL
    private var scanInterval = 10000L
    private var currentMtu = DEFAULT_MTU
    private var currentScanMode = ScanMode.BALANCED  // ADD THIS
    private var currentScanSettings: android.bluetooth.le.ScanSettings? = null  // A

    // State machine tracking (Phase 2)
    private var currentState: TransportState = TransportState.UNINITIALIZED

    // Real metric tracking (Phase 2D)
    private var bytesTransferred: Long = 0L
    private var packetsTransferred: Long = 0L
    private var lastLatencyMs: Long? = null
    private var lastRssi: Int? = null
    private var lastPacketLoss: Double? = null
    private var totalPacketsSent: Long = 0L
    private var totalPacketsFailed: Long = 0L
    private var lastActivityTimestamp: Long = 0L
    private var lastMtu: Int? = null
    private var lastTxPower: Int? = null
    private var lastChannel: Int? = null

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

    // BLE scan callback
    // BLE scan callback
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: List<ScanResult>) {
            results.forEach { handleScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            Timber.e("BLE scan failed with error code: $errorCode")
            errorCount.incrementAndGet()
        }
    }


    @SuppressLint("MissingPermission")
    override fun initialize(): Boolean {
        if (isInitialized.getAndSet(true)) return true

        Timber.d("Initializing Bluetooth transport")
        setState(TransportState.INITIALIZING)

        try {
            // Initialize Bluetooth components
            bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: run {
                isInitialized.set(false)
                setState(TransportState.ERROR)
                return false
            }
            bluetoothAdapter = bluetoothManager.adapter

            if (!bluetoothAdapter.isEnabled) {
                Timber.w("Bluetooth is disabled")
                scope.launch { _events.emit(TransportEvent.Unavailable) }
                isInitialized.set(false)
                setState(TransportState.ERROR)
                return false
            }

            // Initialize BLE components
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                bluetoothLeScanner = bluetoothAdapter.bluetoothLeScanner
                bluetoothLeAdvertiser = bluetoothAdapter.bluetoothLeAdvertiser
            }

            // Register broadcast receiver
            registerBroadcastReceiver()

            // Load bonded devices
            loadBondedDevices()

            // Start GATT server for BLE
            startGattServer()

            // Start Classic Bluetooth server
            startClassicServer()

            // Start BLE advertising
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                startAdvertising()
            }

            scope.launch { _events.emit(TransportEvent.Initialized) }
            setState(TransportState.READY)

            Timber.i("Bluetooth transport initialized successfully")
            return true

        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize Bluetooth transport")
            errorCount.incrementAndGet()
            scope.launch { _events.emit(TransportEvent.Error(e.message ?: "Initialization failed")) }
            isInitialized.set(false)
            setState(TransportState.ERROR)
            return false
        }

    }
    override fun connect(peerId: String, timeoutMs: Long): Boolean {
        return runBlocking {
            withTimeoutOrNull(timeoutMs) {
                connect(peerId)
            } ?: false
        }
    }

    override fun disconnect(timeoutMs: Long) {
        activeConnections.keys.forEach { peerId ->
            runBlocking {
                disconnect(peerId)
            }
        }
    }

    override fun isConnected(): Boolean {
        return activeConnections.isNotEmpty()
    }

    override fun send(data: ByteArray, timeoutMs: Long): Boolean {
        return false
    }

    override fun receive(timeoutMs: Long): ByteArray? {
        return null
    }

    override fun isAvailable(): Boolean {
        // PERFORMANCE: Consider refactoring to use await() instead of .get()
        // PERFORMANCE: Consider refactoring to use await() instead of .get()
        return bluetoothAdapter.isEnabled && isInitialized.get()
    }

    override fun getHealth(): ConnectionHealth {
        val avgRssi = calculateAverageRssi()
        val latency = calculateAverageLatency()
        val packetLoss = calculatePacketLoss()
        val errors = errorCount.get()

        return when {
            errors > 10 || !isAvailable() -> ConnectionHealth.POOR
            avgRssi > -60 && latency < 100 && packetLoss < 0.05f -> ConnectionHealth.EXCELLENT
            avgRssi > -70 && latency < 200 && packetLoss < 0.1f -> ConnectionHealth.GOOD
            else -> ConnectionHealth.FAIR
        }
    }

    fun getCapabilities(): TransportCapabilities {
        return TransportCapabilities(
            transportType = TransportType.BLUETOOTH_CLASSIC,
            maxConcurrentConnections = 7, // Bluetooth limit
            maxBandwidth = 3_000_000, // 3 Mbps (Bluetooth 5.0)
            maxMessageSize = currentMtu,
            supportsBonding = true,
            supportsMigration = true,
            supportsMulticast = false,
            supportsEncryption = true,
            minimumAndroidVersion = Build.VERSION_CODES.JELLY_BEAN_MR2,
            requiresPermissions = listOf(
                "android.permission.BLUETOOTH",
                "android.permission.BLUETOOTH_ADMIN",
                "android.permission.BLUETOOTH_CONNECT", // Android 12+
                "android.permission.BLUETOOTH_SCAN", // Android 12+
                "android.permission.BLUETOOTH_ADVERTISE", // Android 12+
                "android.permission.ACCESS_FINE_LOCATION"
            ),
            powerConsumption = PowerConsumption.MEDIUM
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(peerId: String): Boolean {
        Timber.d("Connecting to peer: $peerId")

        // Check if already connected
        // Check if already connected
        if (activeConnections.containsKey(peerId)) {
            Timber.d("Already connected to peer: $peerId")
            return true
        }

        // Find device
        // Find device
        val device = findDevice(peerId) ?: run {
            Timber.w("Device not found: $peerId")
            return false
        }

        // Determine connection type based on device capabilities
        // Determine connection type based on device capabilities
        return if (shouldUseBle(device)) {
            connectBle(device)
        } else {
            connectClassic(device)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun disconnect(peerId: String) {
        Timber.d("Disconnecting from peer: $peerId")

        activeConnections.remove(peerId)?.close()
        gattConnections.remove(peerId)?.disconnect()

        _events.emit(TransportEvent.Disconnected(peerId))
    }

    override suspend fun sendData(peerId: String, data: ByteArray): Boolean {
        val startTime = System.currentTimeMillis()
        totalPacketsSent++

        // Congestion control: Check if we should throttle
        if (congestionController.shouldThrottle(type, data.size)) {
            Timber.w("Throttling BT send due to congestion (${data.size} bytes)")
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

        val connection = activeConnections[peerId] ?: run {
            Timber.w("No active connection to peer: $peerId")
            congestionController.recordPacket(type, false, 0, data.size)
            totalPacketsFailed++
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null
            return false
        }

        return try {
            // Fragment data if needed for BLE
            // Fragment data if needed for BLE
            if (connection.isBle && data.size > MAX_BLE_PACKET_SIZE) {
                sendFragmented(connection, data)
            } else {
                connection.send(data)
            }

            // Update metrics
            bytesTransferred += data.size
            packetsTransferred += 1
            lastActivityTimestamp = System.currentTimeMillis()

            // Record successful transmission and update latency
            val rtt = System.currentTimeMillis() - startTime
            val currentLatency = lastLatencyMs
            lastLatencyMs = if (currentLatency == null) rtt else ((currentLatency + rtt) / 2)

            congestionController.recordPacket(type, true, rtt, data.size)

            // Update packet loss
            lastPacketLoss = if (totalPacketsSent > 0) {
                totalPacketsFailed.toDouble() / totalPacketsSent.toDouble()
            } else null

            // Update MTU if available from connection
            connection.mtu?.let { lastMtu = it }

            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to send data to peer: $peerId")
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

    override fun receiveData(): Flow<TransportData> = callbackFlow {
        dataChannel.receiveAsFlow().collect { data ->
            send(data)
        }

        awaitClose { }
    }

    override fun setPowerMode(mode: TransportManagerPowerMode) {
        currentPowerMode = mode

        when (mode) {
            TransportManagerPowerMode.OFF -> {
                scope.launch {
                    stopDiscovery()
                }
                stopAdvertising()
            }
            TransportManagerPowerMode.LOW -> {
                scanInterval = 30000L
                configureLowPowerScan()
            }
            TransportManagerPowerMode.NORMAL -> {
                scanInterval = 10000L
                configureBalancedScan()
            }
            TransportManagerPowerMode.HIGH -> {
                scanInterval = 5000L
                configureAggressiveScan()
            }
        }
    }

    override fun setScanInterval(interval: Long) {
        scanInterval = interval

        if (isScanning.get()) {
            scope.launch {
                stopDiscovery()
                delay(100)
                startDiscovery()
            }
        }
    }

    suspend fun startDiscovery() {
        if (isScanning.getAndSet(true)) return

        Timber.d("Starting Bluetooth discovery")

        // Start Classic Bluetooth discovery
        // Start Classic Bluetooth discovery
        startClassicDiscovery()

        // Start BLE scanning
        // Start BLE scanning
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            startBleScanning()
        }

        // Schedule periodic scanning
        // Schedule periodic scanning
        schedulePeriodicScan()
    }

    suspend fun stopDiscovery() {
        if (!isScanning.getAndSet(false)) return

        Timber.d("Stopping Bluetooth discovery")

        scanJob?.cancel()
        stopClassicDiscovery()
        stopBleScanning()
    }

    override fun getDiscoveredPeers(): List<DiscoveredPeer> {
        return discoveredDevices.values.map { device ->
            DiscoveredPeer(
                peerId = device.address,
                name = device.name,
                transportType = TransportType.BLUETOOTH_CLASSIC,
                signalStrength = device.rssi,
                lastSeen = System.currentTimeMillis(),
                metadata = buildMap {
                    put(com.aethernet.discovery.DiscoveryMetadataKeys.Bluetooth.MANUFACTURER,
                        device.scanRecord?.deviceName ?: device.name)
                    device.scanRecord?.txPowerLevel?.let {
                        put(com.aethernet.discovery.DiscoveryMetadataKeys.Bluetooth.TX_POWER, it)
                    }
                    device.scanRecord?.serviceUuids?.let { uuids ->
                        put(com.aethernet.discovery.DiscoveryMetadataKeys.Bluetooth.SERVICE_UUIDS,
                            uuids.map { it.toString() })
                    }
                }
            )
        }
    }

    @SuppressLint("MissingPermission")
    override fun shutdown() {
        Timber.d("Shutting down Bluetooth transport")
        setState(TransportState.SHUTDOWN)

        isInitialized.set(false)
        isScanning.set(false)
        isAdvertising.set(false)

        // Close all connections
        activeConnections.values.forEach { it.close() }
        activeConnections.clear()

        gattConnections.values.forEach { it.disconnect() }
        gattConnections.clear()

        // Stop servers
        serverJob?.cancel()
        serverSocket?.close()
        gattServer?.close()

        // Stop advertising and scanning
        stopAdvertising()
        stopBleScanning()

        // Unregister receiver
        unregisterBroadcastReceiver()

        // Cancel scope
        scope.cancel()
    }

    // Private helper methods
    // Private helper methods

    private fun registerBroadcastReceiver() {
        val intentFilter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }

        broadcastReceiver = BluetoothBroadcastReceiver()
        context.registerReceiver(broadcastReceiver, intentFilter)
    }

    private fun unregisterBroadcastReceiver() {
        broadcastReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (e: Exception) {
                Timber.e(e, "Error unregistering broadcast receiver")
            }
        }
        broadcastReceiver = null
    }

    @SuppressLint("MissingPermission")
    private fun loadBondedDevices() {
        bluetoothAdapter.bondedDevices?.forEach { device ->
            bondedDevices[device.address] = device

            discoveredDevices[device.address] = DiscoveredDevice(
                address = device.address,
                name = device.name ?: "Unknown",
                rssi = -60, // Default RSSI for bonded devices
                supportsBle = device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC,
                bondState = device.bondState,
                device = device
            )
        }

        Timber.d("Loaded ${bondedDevices.size} bonded devices")
    }

    @SuppressLint("MissingPermission")
    private fun startGattServer() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return

        gattServer = bluetoothManager.openGattServer(context, gattServerCallback)

        // Create service
        // Create service
        val service = BluetoothGattService(
            BLE_SERVICE_UUID,
            BluetoothGattService.SERVICE_TYPE_PRIMARY
        )

        // Add characteristic
        // Add characteristic
        val characteristic = BluetoothGattCharacteristic(
            CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or
                    BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ or
                    BluetoothGattCharacteristic.PERMISSION_WRITE
        )

        service.addCharacteristic(characteristic)
        gattServer?.addService(service)

        Timber.d("GATT server started")
    }

    @SuppressLint("MissingPermission")
    private fun startClassicServer() {
        serverJob = scope.launch {
            try {
                serverSocket = bluetoothAdapter.listenUsingRfcommWithServiceRecord(
                    SERVICE_NAME,
                    SERVICE_UUID
                )

                Timber.d("Classic Bluetooth server started")

                while (isActive) {
                    try {
                        val socket = serverSocket?.accept() ?: break
                        handleIncomingClassicConnection(socket)
                    } catch (e: IOException) {
                        if (isActive) {
                            Timber.e(e, "Error accepting connection")
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Server error")
                errorCount.incrementAndGet()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return
        if (bluetoothLeAdvertiser == null) return
        if (isAdvertising.getAndSet(true)) return

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0)
            .build()

        val data = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(BLE_SERVICE_UUID))
            .setIncludeDeviceName(true)
            .build()

        bluetoothLeAdvertiser?.startAdvertising(settings, data, advertiseCallback)

        Timber.d("BLE advertising started")
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        if (!isAdvertising.getAndSet(false)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startClassicDiscovery() {
        if (!bluetoothAdapter.isDiscovering) {
            bluetoothAdapter.startDiscovery()
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopClassicDiscovery() {
        if (bluetoothAdapter.isDiscovering) {
            bluetoothAdapter.cancelDiscovery()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleScanning() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return

        val scanSettings = ScanSettings.Builder()
            .setScanMode(getScanMode())
            .build()

        val scanFilters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(BLE_SERVICE_UUID))
                .build()
        )

        bluetoothLeScanner?.startScan(scanFilters, scanSettings, scanCallback)
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScanning() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            bluetoothLeScanner?.stopScan(scanCallback)
        }
    }
    private suspend fun startScan() {
        startDiscovery()
    }

    private suspend fun stopScan() {
        stopBleScanning()
    }
    private fun getScanMode(): Int {
        return when (currentPowerMode) {
            TransportManagerPowerMode.LOW -> ScanSettings.SCAN_MODE_LOW_POWER
            TransportManagerPowerMode.NORMAL -> ScanSettings.SCAN_MODE_BALANCED
            TransportManagerPowerMode.HIGH -> ScanSettings.SCAN_MODE_LOW_LATENCY
            else -> ScanSettings.SCAN_MODE_BALANCED
        }
    }

    private fun configureLowPowerScan() {
        Timber.d("Configuring low power Bluetooth scan")

        try {
            currentScanMode = ScanMode.LOW_POWER

            // Configure scan settings for low power
            // Configure scan settings for low power
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                currentScanSettings = android.bluetooth.le.ScanSettings.Builder()
                    .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_POWER)
                    .setReportDelay(5000)
                    .build()
            }

            // Reapply if currently scanning
            // Reapply if currently scanning
            if (isScanning.get()) {
                scope.launch {
                    stopScan()
                    delay(500)
                    startScan()
                }
            }

            Timber.i("Low power scan configured")

        } catch (e: Exception) {
            Timber.e(e, "Failed to configure low power scan")
        }
    }

    private fun configureBalancedScan() {
        Timber.d("Configuring balanced Bluetooth scan")

        try {
            currentScanMode = ScanMode.BALANCED

            // Configure scan settings for balanced mode
            // Configure scan settings for balanced mode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                currentScanSettings = android.bluetooth.le.ScanSettings.Builder()
                    .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_BALANCED)
                    .setReportDelay(2000)
                    .build()
            }

            // Reapply if currently scanning
            // Reapply if currently scanning
            if (isScanning.get()) {
                scope.launch {
                    stopScan()
                    delay(500)
                    startScan()
                }
            }

            Timber.i("Balanced scan configured")

        } catch (e: Exception) {
            Timber.e(e, "Failed to configure balanced scan")
        }
    }

    private fun configureAggressiveScan() {
        Timber.d("Configuring aggressive Bluetooth scan")

        try {
            currentScanMode = ScanMode.AGGRESSIVE

            // Configure scan settings for aggressive mode
            // Configure scan settings for aggressive mode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                currentScanSettings = android.bluetooth.le.ScanSettings.Builder()
                    .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setReportDelay(0)
                    .build()
            }

            // Reapply if currently scanning
            // Reapply if currently scanning
            if (isScanning.get()) {
                scope.launch {
                    stopScan()
                    delay(500)
                    startScan()
                }
            }

            Timber.i("Aggressive scan configured")

        } catch (e: Exception) {
            Timber.e(e, "Failed to configure aggressive scan")
        }
    }

    private fun schedulePeriodicScan() {
        scanJob = scope.launch {
            while (isScanning.get()) {
                delay(scanInterval)

                if (isScanning.get()) {
                    // Restart discovery for Classic Bluetooth
                    // Restart discovery for Classic Bluetooth
                    stopClassicDiscovery()
                    delay(100)
                    startClassicDiscovery()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(result: ScanResult) {        val device = result.device
        val rssi = result.rssi

        // Update lastRssi immediately for discovered devices
        lastRssi = rssi

        discoveredDevices[device.address] = DiscoveredDevice(
            address = device.address,
            name = device.name ?: "Unknown",
            rssi = rssi,
            supportsBle = true,
            bondState = device.bondState,
            device = device,
            scanRecord = result.scanRecord
        )

        scope.launch {
            val friendStatus = getFriendStatus(device.address)
            updateFriendOnlineStatus(device.address, true)

            _events.emit(TransportEvent.PeerDiscovered(
                peerId = device.address,
                info = mapOf(
                    "rssi" to rssi,
                    "friendStatus" to friendStatus.name,
                    "isFriend" to (friendStatus == FriendDiscoveryStatus.FRIEND),
                    "transport" to TransportType.BLUETOOTH_CLASSIC.name,
                    "displayName" to (device.name ?: "Unknown-${device.address.takeLast(5)}")
                )
            ))
        }
    }

    private fun findDevice(peerId: String): BluetoothDevice? {
        return bondedDevices[peerId]
            ?: discoveredDevices[peerId]?.device
            ?: bluetoothAdapter.getRemoteDevice(peerId)
    }
    @SuppressLint("MissingPermission")
    private fun shouldUseBle(device: BluetoothDevice): Boolean {
        // Use BLE for low-power devices or when preferred
        // Use BLE for low-power devices or when preferred
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC &&
                    currentPowerMode == TransportManagerPowerMode.LOW
        } else {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectBle(device: BluetoothDevice): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false

        return suspendCoroutine { continuation ->
            val gatt = device.connectGatt(
                context,
                false,
                object : BluetoothGattCallback() {
                    override fun onConnectionStateChange(
                        gatt: BluetoothGatt,
                        status: Int,
                        newState: Int
                    ) {
                        when (newState) {
                            BluetoothProfile.STATE_CONNECTED -> {
                                Timber.d("BLE connected to ${device.address}")
                                gatt.discoverServices()
                            }
                            BluetoothProfile.STATE_DISCONNECTED -> {
                                Timber.d("BLE disconnected from ${device.address}")
                                handleBleDisconnection(device.address)
                            }
                        }
                    }

                    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                        if (status == BluetoothGatt.GATT_SUCCESS) {
                            handleBleServicesDiscovered(device.address, gatt)
                            continuation.resume(true)
                        } else {
                            continuation.resume(false)
                        }
                    }

                    override fun onCharacteristicWrite(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        status: Int
                    ) {
                        handleBleWrite(device.address, status)
                    }

                    override fun onCharacteristicRead(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        status: Int
                    ) {
                        if (status == BluetoothGatt.GATT_SUCCESS) {
                            handleBleData(device.address, characteristic.value)
                        }
                    }

                    override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                        if (status == BluetoothGatt.GATT_SUCCESS) {
                            currentMtu = mtu
                            Timber.d("MTU changed to $mtu for ${device.address}")
                        }
                    }
                }
            )

            gattConnections[device.address] = gatt

            // Request higher MTU for better throughput
            // Request higher MTU for better throughput
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                gatt.requestMtu(512)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectClassic(device: BluetoothDevice): Boolean {
        return try {
            val socket = device.createRfcommSocketToServiceRecord(SERVICE_UUID)
            socket.connect()

            val connection = BluetoothConnection(
                peerId = device.address,
                socket = socket,
                isBle = false,
                onDataReceived = { data ->
                    handleDataReceived(device.address, data)
                },
                onDisconnected = {
                    handleDisconnection(device.address)
                }
            )

            activeConnections[device.address] = connection
            connection.start()

            scope.launch {
                _events.emit(TransportEvent.Connected(device.address))
            }

            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to connect Classic Bluetooth to ${device.address}")
            errorCount.incrementAndGet()
            false
        }
    }

    private fun handleIncomingClassicConnection(socket: BluetoothSocket) {
        scope.launch {
            try {
                val device = socket.remoteDevice
                val peerId = device.address

                val connection = BluetoothConnection(
                    peerId = peerId,
                    socket = socket,
                    isBle = false,
                    onDataReceived = { data ->
                        handleDataReceived(peerId, data)
                    },
                    onDisconnected = {
                        handleDisconnection(peerId)
                    }
                )

                activeConnections[peerId] = connection
                connection.start()

                _events.emit(TransportEvent.Connected(peerId))

            } catch (e: Exception) {
                Timber.e(e, "Error handling incoming connection")
                socket.close()
            }
        }
    }

    private fun handleBleServicesDiscovered(address: String, gatt: BluetoothGatt) {
        val service = gatt.getService(BLE_SERVICE_UUID)
        val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)

        if (characteristic != null) {
            val connection = BluetoothConnection(
                peerId = address,
                gatt = gatt,
                characteristic = characteristic,
                isBle = true,
                onDataReceived = { data ->
                    handleDataReceived(address, data)
                },
                onDisconnected = {
                    handleDisconnection(address)
                }
            )

            activeConnections[address] = connection

            scope.launch {
                _events.emit(TransportEvent.Connected(address))
            }
        }
    }

    private fun handleBleDisconnection(address: String) {
        activeConnections.remove(address)
        gattConnections.remove(address)

        scope.launch {
            _events.emit(TransportEvent.Disconnected(address))
        }
    }

    private fun handleBleWrite(address: String, status: Int) {
        if (status == BluetoothGatt.GATT_SUCCESS) {
            Timber.v("BLE write successful to $address")
        } else {
            Timber.w("BLE write failed to $address with status $status")
            errorCount.incrementAndGet()
        }
    }

    private fun handleBleData(address: String, data: ByteArray) {
        handleDataReceived(address, data)
    }

    private fun handleDataReceived(peerId: String, data: ByteArray) {
        // Update receive metrics
        bytesTransferred += data.size
        packetsTransferred += 1
        lastActivityTimestamp = System.currentTimeMillis()

        scope.launch {
            // Gather transport-specific metrics
            val discoveredDevice = discoveredDevices[peerId]
            val rssi = discoveredDevice?.rssi

            // Update last known RSSI
            if (rssi != null) {
                lastRssi = rssi
            }

            val distance = if (rssi != null) calculateDistance(rssi) else null

            // Build metadata with real tracked values
            val md = mutableMapOf<String, Any>(
                "transport_type" to "bluetooth",
                "bytes_transferred" to bytesTransferred,
                "packets_transferred" to packetsTransferred,
                "last_activity" to lastActivityTimestamp
            )

            // Add optional metrics only if available
            lastRssi?.let { md["signal_strength"] = it }
            distance?.let { md["distance"] = it }
            lastLatencyMs?.let { md["latency"] = it }
            lastPacketLoss?.let { md["packet_loss"] = it }
            lastMtu?.let { md["mtu"] = it }
            lastTxPower?.let { md["tx_power"] = it }
            lastChannel?.let { md["channel"] = it }

            discoveredDevice?.bondState?.let { md["bond_state"] = it }
            discoveredDevice?.supportsBle?.let { md["supports_ble"] = it }
            md["error_count"] = errorCount.get()

            val transportData = TransportData(
                peerId = peerId,
                data = data,
                timestamp = System.currentTimeMillis(),
                metadata = md
            )

            dataChannel.send(transportData)
        }
    }

    private fun handleDisconnection(peerId: String) {
        activeConnections.remove(peerId)
        gattConnections.remove(peerId)

        scope.launch {
            _events.emit(TransportEvent.Disconnected(peerId))
        }
    }

    private suspend fun sendFragmented(connection: BluetoothConnection, data: ByteArray) {
        val chunks = data.toList().chunked(MAX_BLE_PACKET_SIZE)

        chunks.forEach { chunk ->
            connection.send(chunk.toByteArray())
            delay(10) // Small delay between chunks
            delay(10) // Small delay between chunks
        }
    }

    private fun calculateAverageRssi(): Int {
        val rssiValues = discoveredDevices.values.map { it.rssi }
        return if (rssiValues.isNotEmpty()) {
            rssiValues.average().toInt()
        } else {
            -70
        }
    }

    private fun calculateAverageLatency(): Long {
        return if (activeConnections.isNotEmpty()) 100L else 0L
    }

    private fun calculatePacketLoss(): Float {
        return 0.0f
    }

    private fun calculateDistance(rssi: Int): Float {
        val txPower = -59
        return Math.pow(10.0, ((txPower - rssi) / (10.0 * 2))).toFloat()
    }

    // Callbacks
    // Callbacks

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            Timber.d("BLE advertising started successfully")
        }

        override fun onStartFailure(errorCode: Int) {
            Timber.e("BLE advertising failed with error code: $errorCode")
            errorCount.incrementAndGet()
            isAdvertising.set(false)
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(
            device: BluetoothDevice,
            status: Int,
            newState: Int
        ) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    Timber.d("Device connected to GATT server: ${device.address}")
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    Timber.d("Device disconnected from GATT server: ${device.address}")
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
            if (responseNeeded) {
                gattServer?.sendResponse(
                    device,
                    requestId,
                    BluetoothGatt.GATT_SUCCESS,
                    offset,
                    value
                )
            }

            handleDataReceived(device.address, value)
        }
    }

    /**
     * Broadcast receiver for Bluetooth events
     */
    private inner class BluetoothBroadcastReceiver : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = intent.getParcelableExtra<BluetoothDevice>(
                        BluetoothDevice.EXTRA_DEVICE
                    )
                    val rssi = intent.getShortExtra(
                        BluetoothDevice.EXTRA_RSSI,
                        Short.MIN_VALUE
                    ).toInt()

                    device?.let {
                        handleDeviceFound(it, rssi)
                    }
                }

                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(
                        BluetoothAdapter.EXTRA_STATE,
                        BluetoothAdapter.ERROR
                    )
                    handleAdapterStateChanged(state)
                }

                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = intent.getParcelableExtra<BluetoothDevice>(
                        BluetoothDevice.EXTRA_DEVICE
                    )
                    val bondState = intent.getIntExtra(
                        BluetoothDevice.EXTRA_BOND_STATE,
                        BluetoothDevice.ERROR
                    )

                    device?.let {
                        handleBondStateChanged(it, bondState)
                    }
                }
            }
        }
    }
    @SuppressLint("MissingPermission")
    private fun handleDeviceFound(device: BluetoothDevice, rssi: Int) {
        discoveredDevices[device.address] = DiscoveredDevice(
            address = device.address,
            name = device.name ?: "Unknown",
            rssi = rssi,
            supportsBle = device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC,
            bondState = device.bondState,
            device = device
        )

        scope.launch {
            val friendStatus = getFriendStatus(device.address)
            updateFriendOnlineStatus(device.address, true)

            _events.emit(TransportEvent.PeerDiscovered(
                peerId = device.address,
                info = mapOf(
                    "rssi" to rssi,
                    "friendStatus" to friendStatus.name,
                    "isFriend" to (friendStatus == FriendDiscoveryStatus.FRIEND),
                    "transport" to TransportType.BLUETOOTH_CLASSIC.name,
                    "displayName" to (device.name ?: "Unknown-${device.address.takeLast(5)}")
                )
            ))
        }
    }

    // Debouncing for rapid Bluetooth state changes
    @Volatile
    private var lastBluetoothStateChange = 0L
    private val STATE_CHANGE_DEBOUNCE_MS = 2000L

    private fun handleAdapterStateChanged(state: Int) {
        val now = System.currentTimeMillis()
        if (now - lastBluetoothStateChange < STATE_CHANGE_DEBOUNCE_MS) {
            Timber.d("Ignoring rapid Bluetooth state change (debounced)")
            return
        }
        lastBluetoothStateChange = now

        scope.launch {
            when (state) {
                BluetoothAdapter.STATE_ON -> {
                    Timber.d("Bluetooth adapter turned ON")
                    _events.emit(TransportEvent.Available)
                }
                BluetoothAdapter.STATE_OFF -> {
                    Timber.d("Bluetooth adapter turned OFF")
                    _events.emit(TransportEvent.Unavailable)
                }
                BluetoothAdapter.STATE_TURNING_ON -> {
                    Timber.d("Bluetooth adapter turning on...")
                }
                BluetoothAdapter.STATE_TURNING_OFF -> {
                    Timber.d("Bluetooth adapter turning off...")
                }
            }
        }
    }

    private fun handleBondStateChanged(device: BluetoothDevice, bondState: Int) {
        if (bondState == BluetoothDevice.BOND_BONDED) {
            bondedDevices[device.address] = device
        }
    }
    private fun ensureInitialized() {
        require(::bluetoothManager.isInitialized) { "bluetoothManager not initialized" }
        require(::bluetoothAdapter.isInitialized) { "bluetoothAdapter not initialized" }
    }

    private fun checkInitialized() {
        if (!::bluetoothAdapter.isInitialized) throw IllegalStateException("bluetoothAdapter not initialized")
        if (!::bluetoothManager.isInitialized) throw IllegalStateException("bluetoothManager not initialized")
    }
}

/**
 * Bluetooth connection wrapper
 */
private class BluetoothConnection(
    val peerId: String,
    val socket: BluetoothSocket? = null,
    val gatt: BluetoothGatt? = null,
    val characteristic: BluetoothGattCharacteristic? = null,
    val isBle: Boolean,
    val onDataReceived: (ByteArray) -> Unit,
    val onDisconnected: () -> Unit
) {
    private var inputJob: Job? = null
    private var outputJob: Job? = null
    private val sendChannel = Channel<ByteArray>(Channel.UNLIMITED)
    var mtu: Int = 512
        private set

    init {
        mtu = if (isBle) 23 else 512
    }

    fun updateMtu(newMtu: Int) {
        mtu = newMtu
    }
    fun start() {
        if (!isBle) {
            inputJob = CoroutineScope(Dispatchers.IO).launch {
                handleClassicInput()
            }

            outputJob = CoroutineScope(Dispatchers.IO).launch {
                handleClassicOutput()
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun send(data: ByteArray) {
        if (isBle) {
            characteristic?.value = data
            gatt?.writeCharacteristic(characteristic)
        } else {
            sendChannel.send(data)
        }
    }

    @SuppressLint("MissingPermission")
    fun close() {
        inputJob?.cancel()
        outputJob?.cancel()
        sendChannel.close()

        if (isBle) {
            gatt?.disconnect()
            gatt?.close()
        } else {
            try {
                socket?.close()
            } catch (e: Exception) {
                // Ignore
                // Ignore
            }
        }

        onDisconnected()
    }

    private suspend fun handleClassicInput() {
        try {
            val input = socket?.inputStream ?: return
            val buffer = ByteArray(1024)

            while (true) {
                val bytesRead = input.read(buffer)

                if (bytesRead == -1) {
                    break
                }

                val data = buffer.copyOf(bytesRead)
                onDataReceived(data)
            }
        } catch (e: Exception) {
            Timber.e(e, "Input error for peer: $peerId")
        } finally {
            close()
        }
    }

    private suspend fun handleClassicOutput() {
        try {
            val output = socket?.outputStream ?: return

            for (data in sendChannel) {
                output.write(data)
                output.flush()
            }
        } catch (e: Exception) {
            Timber.e(e, "Output error for peer: $peerId")
        }
    }




}

/**
 * Discovered device information
 */
private data class DiscoveredDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val supportsBle: Boolean,
    val bondState: Int,
    val device: BluetoothDevice,
    val scanRecord: ScanRecord? = null
)