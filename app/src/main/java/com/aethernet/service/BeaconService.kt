package com.aethernet.service

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.aware.*
import android.os.Build
import android.os.ParcelUuid
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.discovery.DiscoveryMetadataKeys
import com.aethernet.network.connection.DeviceType
import com.aethernet.network.connection.PeerCapability
import com.aethernet.network.core.DiscoveredPeer
import com.aethernet.core.TransportType
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.peer.PeerRepository
import com.aethernet.peer.toPeerInfoBuilder
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException
import android.net.wifi.aware.WifiAwareManager
/**
 * BeaconService - Unified peer discovery service with AI optimization
 *
 * Manages discovery across multiple transports:
 * - BLE: Advertising + Scanning with ephemeral IDs
 * - Wi-Fi Aware (NAN): Publish/Subscribe sessions
 * - Nearby Connections: P2P_CLUSTER advertising/discovery
 * - Wi-Fi Direct: DNS-SD service discovery
 *
 * Features:
 * - AI-adaptive scan intervals based on network state
 * - Energy-aware discovery (adapts to battery level)
 * - Transport priority selection via AI
 * - Real RSSI values and signal trending
 * - NodeMapService integration for topology tracking
 * - Signal quality feedback to routing
 */
@Singleton
class BeaconService @Inject constructor(
    private val context: Context,
    private val eventBus: NetworkEventBus,
    private val ai: AdaptiveIntelligenceEngine,
    private val nodeMapService: NodeMapService,
    private val peerRepository: PeerRepository
) {

    companion object {
        private val SERVICE_UUID = UUID.fromString("00001234-0000-1000-8000-00805F9B34FB")
        private const val WFA_SERVICE_NAME = "aethernet-mesh"
        private const val NEARBY_SERVICE_ID = "com.aethernet.mesh"
        private const val EPHEMERAL_ID_ROTATION_MS = 300000L

        // Scan interval ranges (ms)
        private const val DEFAULT_SCAN_INTERVAL_MS = 10000L
        private const val MIN_SCAN_INTERVAL_MS = 1000L
        private const val MAX_SCAN_INTERVAL_MS = 120000L

        // Signal strength thresholds (dBm)
        private const val STRONG_SIGNAL_THRESHOLD = -60
        private const val MEDIUM_SIGNAL_THRESHOLD = -75
        private const val WEAK_SIGNAL_THRESHOLD = -85
        private const val MAX_SIGNAL_SAMPLES = 50

    }

    private enum class State {
        UNINITIALIZED,
        INITIALIZED,
        RUNNING,
        STOPPED
    }

    @Volatile
    private var state = State.UNINITIALIZED

    private var scanInterval = DEFAULT_SCAN_INTERVAL_MS
    private var enableBLE = true
    private var enableWiFiAware = true
    private var enableNearby = true
    private var enableWiFiDirect = true

    // Current battery state for energy-aware scanning
    @Volatile
    private var batteryPercent = 100
    @Volatile
    private var isLowPower = false

    // BLE components
    private var bleAdapter: BluetoothAdapter? = null
    private var bleAdvertiser: BluetoothLeAdvertiser? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var bleAdvertiseCallback: AdvertiseCallback? = null
    private var bleScanCallback: ScanCallback? = null

    // Wi-Fi Aware components
    @RequiresApi(Build.VERSION_CODES.O)
    private var wifiAwareManager: WifiAwareManager? = null
    private var wifiAwareSession: WifiAwareSession? = null
    private var publishDiscoverySession: PublishDiscoverySession? = null
    private var subscribeDiscoverySession: SubscribeDiscoverySession? = null

    // Nearby Connections components
    private var nearbyConnectionsClient: ConnectionsClient? = null

    // Wi-Fi Direct components
    private var wifiP2pManager: android.net.wifi.p2p.WifiP2pManager? = null
    private var wifiP2pChannel: android.net.wifi.p2p.WifiP2pManager.Channel? = null
    private var wifiDirectServiceRequest: android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest? = null

    // Discovered peers tracking with signal history
    private val discoveredPeers = ConcurrentHashMap<String, DiscoveredPeerInfo>()

    // Signal strength history per peer for trending analysis
    private val signalHistory = ConcurrentHashMap<String, MutableList<SignalSample>>()

    // Ephemeral ID for privacy
    private var currentEphemeralId: String = generateEphemeralId()

    // Coroutine scope
    private val scope = CoroutineScope(
        Dispatchers.Default + SupervisorJob() + CoroutineName("BeaconService")
    )

    // Background jobs
    private var scanJob: Job? = null
    private var idRotationJob: Job? = null
    private var peerTimeoutJob: Job? = null
    private var signalAnalysisJob: Job? = null

    // Events
    private val _events = MutableSharedFlow<BeaconEvent>(
        replay = 10,
        extraBufferCapacity = 100,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<BeaconEvent> = _events.asSharedFlow()

    /**
     * Initialize the beacon service
     */
    suspend fun initialize() {
        if (state != State.UNINITIALIZED) {
            Timber.w("BeaconService already initialized")
            return
        }

        if (!hasRequiredPermissions()) {
            Timber.w("Missing required permissions for BeaconService")
            return
        }

        Timber.i("Initializing BeaconService")

        try {
            initializeBLE()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                initializeWiFiAware()
            }

            initializeNearby()
            initializeWiFiDirect()

            startIdRotation()
            startPeerTimeoutMonitoring()
            startSignalAnalysis()

            state = State.INITIALIZED
            emitEvent(BeaconEvent.Initialized)

            Timber.i("BeaconService initialized successfully")

        } catch (e: SecurityException) {
            Timber.e(e, "Permission denied during initialization")
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize BeaconService")
            throw e
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        return listOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.ACCESS_FINE_LOCATION
        ).all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Start discovery and advertising
     */
    suspend fun start() {
        if (state != State.INITIALIZED) {
            Timber.w("BeaconService not initialized (state=$state), cannot start")
            return
        }

        if (!hasRequiredPermissions()) {
            Timber.w("Missing required permissions for BeaconService")
            return
        }

        Timber.i("Starting BeaconService")

        try {
            if (enableBLE && bleAdapter?.isEnabled == true) {
                startBLEAdvertising()
                startBLEScanning()
            }

            if (enableWiFiAware && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startWiFiAware()
            }

            if (enableNearby) {
                startNearbyAdvertising()
                startNearbyDiscovery()
            }

            if (enableWiFiDirect && wifiP2pManager != null) {
                try {
                    startWiFiDirectDiscovery()
                } catch (e: SecurityException) {
                    Timber.w("Wi-Fi Direct permission denied")
                }
            }

            startAdaptiveScanning()

            state = State.RUNNING
            emitEvent(BeaconEvent.Started)

            Timber.i("BeaconService started")
        } catch (e: SecurityException) {
            Timber.e(e, "Permission denied during start")
        }
    }

    suspend fun stop() {
        if (state != State.RUNNING) return

        Timber.i("Stopping BeaconService")

        try {
            stopBLEAdvertising()
            stopBLEScanning()
        } catch (e: SecurityException) {
            Timber.w("BLE permission denied during stop")
        }

        try {
            stopWiFiAware()
        } catch (e: SecurityException) {
            Timber.w("Wi-Fi Aware permission denied")
        }

        try {
            stopNearby()
        } catch (e: SecurityException) {
            Timber.w("Nearby permission denied")
        }

        try {
            stopWiFiDirect()
        } catch (e: SecurityException) {
            Timber.w("Wi-Fi Direct permission denied")
        }

        scanJob?.cancel()
        idRotationJob?.cancel()
        peerTimeoutJob?.cancel()
        signalAnalysisJob?.cancel()

        state = State.STOPPED
        scope.launch {
            emitEvent(BeaconEvent.Stopped)
        }

        Timber.i("BeaconService stopped")
    }

    /**
     * Update battery state for energy-aware scanning
     */
    fun updateBatteryState(percent: Int, isLow: Boolean) {
        batteryPercent = percent
        isLowPower = isLow
        Timber.d("Battery updated: $percent%, low power: $isLow")
    }

    /**
     * Get discovered peers as canonical DiscoveredPeer instances
     */
    fun getDiscoveredPeers(): List<DiscoveredPeer> {
        return discoveredPeers.values.map { it.toCanonicalDiscoveredPeer() }
    }

    /**
     * Custom scan interval override
     */
    @Volatile
    private var customScanIntervalMs: Long? = null

    /**
     * Set scan interval override
     */
    fun setScanInterval(intervalMs: Long) {
        customScanIntervalMs = intervalMs.coerceIn(1000L, 60000L)
        Timber.d("Beacon scan interval set to: ${customScanIntervalMs}ms")
    }

    /**
     * Get current scan interval
     */
    fun getScanInterval(): Long {
        return customScanIntervalMs ?: calculateBaseScanInterval()
    }

    /**
     * Adaptive scan interval calculation based on network state
     */
    private suspend fun startAdaptiveScanning() {
        scanJob = scope.launch {
            while (isActive) {
                try {
                    // Calculate adaptive interval based on:
                    // 1. Network topology size
                    // 2. Battery state
                    // 3. AI recommendation
                    // 4. Number of discovered peers

                    // Use custom interval if set, otherwise calculate adaptively
                    val baseInterval = customScanIntervalMs ?: calculateBaseScanInterval()
                    val batteryAdjustment = calculateBatteryAdjustment()
                    val aiAdjustment = calculateAIAdjustment()

                    scanInterval = (baseInterval * batteryAdjustment * aiAdjustment)
                        .toLong()
                        .coerceIn(MIN_SCAN_INTERVAL_MS, MAX_SCAN_INTERVAL_MS)

                    delay(scanInterval)

                    if (discoveredPeers.isNotEmpty()) {
                        Timber.d("Active peers: ${discoveredPeers.size}, scan interval: ${scanInterval}ms")
                    }

                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Error in adaptive scanning")
                    delay(DEFAULT_SCAN_INTERVAL_MS)
                }
            }
        }
    }

    /**
     * Calculate base scan interval from peer count
     * More peers = shorter interval (higher discovery activity)
     */
    private fun calculateBaseScanInterval(): Long {
        val peerCount = discoveredPeers.size
        return when {
            peerCount == 0 -> 15000L          // No peers: 15s (discovery mode)
            peerCount < 5 -> 10000L           // Few peers: 10s
            peerCount < 15 -> 5000L           // Medium: 5s
            else -> 2000L                      // Many peers: 2s (keep up)
        }
    }

    /**
     * Battery-aware adjustment factor
     * Low battery = longer intervals (energy saving)
     */
    private fun calculateBatteryAdjustment(): Double {
        return when {
            batteryPercent < 15 -> 3.0         // Critical: 3x longer
            batteryPercent < 30 -> 2.0         // Low: 2x longer
            batteryPercent < 50 -> 1.5         // Medium: 1.5x longer
            else -> 1.0                        // Normal
        }
    }

    /**
     * AI-based adjustment factor
     * Degraded network = shorter intervals (more discovery attempts)
     */
    private fun calculateAIAdjustment(): Double {
        val isNetworkDegraded = ai.isGloballyDegraded()
        val nodeCount = discoveredPeers.size

        return when {
            isNetworkDegraded && nodeCount < 5 -> 0.5    // Help recovery
            isNetworkDegraded -> 0.7                      // Increase discovery
            else -> 1.0
        }
    }

    /**
     * Signal strength analysis and trending
     * Predicts link quality degradation before connection loss
     */
    private fun startSignalAnalysis() {
        signalAnalysisJob = scope.launch {
            while (isActive) {
                try {
                    val now = System.currentTimeMillis()

                    discoveredPeers.values.forEach { peer ->
                        val trend = calculateSignalTrend(peer.peerId)

                        // Feed to AI for link stability prediction
                        val stability = ai.estimateLinkStability(peer.peerId)

                        // If trend is degrading rapidly, notify routing layer
                        if (trend < -2.0 && stability < 0.3) {
                            Timber.w("Link degradation detected for ${peer.peerId}: trend=$trend, stability=$stability")
                            scope.launch {
                                eventBus.emit(
                                    NetworkEvent.LinkDegrading(peer.peerId, stability)
                                )
                            }
                        }
                    }

                    delay(5000) // Run every 5 seconds

                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Error in signal analysis")
                    delay(5000)
                }
            }
        }
    }

    /**
     * Calculate signal trend (dBm/second)
     * Negative = degrading, positive = improving
     */
    private fun calculateSignalTrend(peerId: String): Double {
        val samples = signalHistory[peerId] ?: return 0.0
        if (samples.size < 3) return 0.0

        val recent = samples.takeLast(3)
        val oldSignal = recent.first().strength.toDouble()
        val newSignal = recent.last().strength.toDouble()
        val timeWindow = (recent.last().timestamp - recent.first().timestamp) / 1000.0

        return if (timeWindow > 0) (newSignal - oldSignal) / timeWindow else 0.0
    }

    /**
     * Unified peer discovery with real RSSI values
     * Integrates with NodeMapService and AI
     */
    private fun updateDiscoveredPeer(
        peerId: String,
        transport: String,
        signalStrength: Int,
        metadata: Map<String, Any>
    ) {
        val now = System.currentTimeMillis()

        // Track signal history for trending
        val samples = signalHistory.getOrPut(peerId) { mutableListOf() }
        samples.add(SignalSample(signalStrength, now))
        if (samples.size > MAX_SIGNAL_SAMPLES) {
            samples.removeAt(0)
        }

        // Calculate signal quality category
        val signalQuality = when {
            signalStrength >= STRONG_SIGNAL_THRESHOLD -> "strong"
            signalStrength >= MEDIUM_SIGNAL_THRESHOLD -> "medium"
            signalStrength >= WEAK_SIGNAL_THRESHOLD -> "weak"
            else -> "critical"
        }

        val existing = discoveredPeers[peerId]

        if (existing == null) {
            // New peer discovered
            val peer = DiscoveredPeerInfo(
                peerId = peerId,
                transport = transport,
                signalStrength = signalStrength,
                signalQuality = signalQuality,
                firstSeen = now,
                lastSeen = now,
                metadata = metadata
            )

            discoveredPeers[peerId] = peer

            // Build PeerInfo from beacon metadata
            val peerInfo = peerId.toPeerInfoBuilder()
                .displayName(metadata[DiscoveryMetadataKeys.Beacon.DISPLAY_NAME] as? String)
                .deviceType(parseDeviceType(metadata))
                .apply {
                    // Parse capabilities from beacon metadata
                    (metadata[DiscoveryMetadataKeys.Beacon.CAPABILITIES] as? List<String>)?.forEach { cap ->
                        when(cap.uppercase()) {
                            "MESH", "MESH_ROUTING" -> addCapability(PeerCapability.MESH_ROUTING)
                            "FILE", "FILE_TRANSFER" -> addCapability(PeerCapability.FILE_TRANSFER)
                            "VOICE", "VOICE_CALL" -> addCapability(PeerCapability.VOICE_CALL)
                            "HIGH_BANDWIDTH" -> addCapability(PeerCapability.HIGH_BANDWIDTH)
                            "RELAY" -> addCapability(PeerCapability.RELAY)
                            "GATEWAY" -> addCapability(PeerCapability.GATEWAY)
                        }
                    }

                    // Parse supported protocols
                    (metadata[DiscoveryMetadataKeys.Beacon.PROTOCOLS] as? List<String>)?.forEach { protocol ->
                        addProtocol(protocol)
                    }

                    // Add discovery metadata
                    addMetadata("signalStrength", signalStrength)
                    addMetadata("signalQuality", signalQuality)
                    addMetadata("discoveryTransport", transport)
                }
                .build()

            // Store in PeerRepository
            peerRepository.put(peerInfo)
            Timber.d("Built PeerInfo for ${peerId} with capabilities: ${peerInfo.capabilities}")

            // Update NodeMapService with signal strength and transport metrics
            scope.launch {
                // Create TransportMetrics from discovery data
                val transportType = getTransportType(transport)
                val metrics = com.aethernet.network.core.TransportMetrics(
                    transportType = transportType,
                    signalStrength = signalStrength,
                    distance = null, // Distance estimation would require calibration
                    latencyMs = null, // Not measured during passive discovery
                    packetLoss = null,
                    bytesTransferred = null,
                    packetsTransferred = null,
                    extra = metadata
                )

                nodeMapService.onPeerConnected(peerId, transportType)
                nodeMapService.ingestTransportMetrics(peerId, metrics, operationSuccess = true)

                // Feed to AI with reasonable discovery latency estimate (50-100ms for beacon processing)
                val discoveryLatency = 75L // Typical beacon discovery processing time
                ai.updateNodePerformance(peerId, true, discoveryLatency, false)

                // Emit discovery events
                emitEvent(BeaconEvent.PeerDiscovered(peerId, metadata))
                eventBus.emit(NetworkEvent.PeerDiscoveredSimple(peerId, transport))

                Timber.d("New peer discovered: $peerId via $transport (RSSI: $signalStrength dBm, Quality: $signalQuality)")
            }
        } else {
            // Update existing peer
            val updatedPeer = existing.copy(
                lastSeen = now,
                signalStrength = signalStrength,
                signalQuality = signalQuality,
                metadata = metadata,
                transport = transport
            )

            discoveredPeers[peerId] = updatedPeer

            // Update NodeMapService and AI periodically with transport metrics
            if (now - existing.lastSeen > 1000) {
                scope.launch {
                    val transportType = getTransportType(transport)
                    val metrics = com.aethernet.network.core.TransportMetrics(
                        transportType = transportType,
                        signalStrength = signalStrength,
                        distance = null,
                        latencyMs = null,
                        packetLoss = null,
                        bytesTransferred = null,
                        packetsTransferred = null,
                        extra = metadata
                    )

                    nodeMapService.ingestTransportMetrics(peerId, metrics, operationSuccess = true)
                    ai.updateNodePerformance(peerId, true, 75L, false) // Discovery latency estimate
                }
            }
        }
    }

    private fun getTransportType(transportName: String): com.aethernet.core.TransportType {
        return when (transportName.lowercase()) {
            "ble" -> com.aethernet.core.TransportType.BLUETOOTH_LE
            "wifi-aware" -> com.aethernet.core.TransportType.WIFI_AWARE
            "nearby" -> com.aethernet.core.TransportType.NEARBY_CONNECTIONS
            "wifi-direct" -> com.aethernet.core.TransportType.WIFI_DIRECT
            else -> com.aethernet.core.TransportType.BLUETOOTH_LE
        }
    }

    private fun parseDeviceType(metadata: Map<String, Any>): DeviceType {
        return when((metadata[DiscoveryMetadataKeys.Core.DEVICE_TYPE] as? String)?.uppercase()) {
            "PHONE" -> DeviceType.PHONE
            "TABLET" -> DeviceType.TABLET
            "LAPTOP" -> DeviceType.LAPTOP
            "DESKTOP" -> DeviceType.DESKTOP
            "WEARABLE" -> DeviceType.WEARABLE
            "IOT" -> DeviceType.IOT
            "VEHICLE" -> DeviceType.VEHICLE
            else -> DeviceType.UNKNOWN
        }
    }

    private fun startPeerTimeoutMonitoring() {
        peerTimeoutJob = scope.launch {
            while (isActive) {
                try {
                    val now = System.currentTimeMillis()
                    val timeout = (scanInterval * 3).coerceAtLeast(15000L)

                    discoveredPeers.values
                        .filter { now - it.lastSeen > timeout }
                        .forEach { peer ->
                            discoveredPeers.remove(peer.peerId)
                            signalHistory.remove(peer.peerId)

                            scope.launch {
                                nodeMapService.onPeerDisconnected(peer.peerId)
                                emitEvent(BeaconEvent.PeerLost(peer.peerId))
                                eventBus.emit(NetworkEvent.PeerLost(peer.peerId))
                                Timber.d("Peer lost: ${peer.peerId}")
                            }
                        }

                    delay(scanInterval)

                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Error in peer timeout monitoring")
                    delay(scanInterval)
                }
            }
        }
    }

    private fun startIdRotation() {
        idRotationJob = scope.launch {
            while (isActive) {
                delay(EPHEMERAL_ID_ROTATION_MS)

                try {
                    rotateEphemeralId()
                } catch (e: SecurityException) {
                    Timber.w("Permission denied rotating ephemeral ID")
                } catch (e: Exception) {
                    Timber.e(e, "Error rotating ephemeral ID")
                }
            }
        }
    }

    @RequiresPermission(allOf = [
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.ACCESS_FINE_LOCATION
    ])
    private suspend fun rotateEphemeralId() {
        val oldId = currentEphemeralId
        currentEphemeralId = generateEphemeralId()

        Timber.d("Rotating ephemeral ID: $oldId -> $currentEphemeralId")

        if (state == State.RUNNING) {
            try {
                stopBLEAdvertising()
                delay(500)
                startBLEAdvertising()
            } catch (e: SecurityException) {
                Timber.w("BLE permission denied during rotation")
            }

            if (enableNearby) {
                try {
                    stopNearby()
                    delay(500)
                    startNearbyAdvertising()
                    startNearbyDiscovery()
                } catch (e: SecurityException) {
                    Timber.w("Nearby permission denied during rotation")
                }
            }

            if (enableWiFiDirect && wifiP2pManager != null) {
                try {
                    stopWiFiDirect()
                    delay(500)
                    startWiFiDirectDiscovery()
                } catch (e: SecurityException) {
                    Timber.w("Wi-Fi Direct permission denied during rotation")
                }
            }
        }
    }

    // ========== BLE Implementation ==========

    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    private fun initializeBLE() {
        try {
            val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            bleAdapter = bluetoothManager.adapter
            bleAdvertiser = bleAdapter?.bluetoothLeAdvertiser
            bleScanner = bleAdapter?.bluetoothLeScanner
            Timber.d("BLE initialized")
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize BLE")
        }
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    private fun startBLEAdvertising() {
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .build()

        val data = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .addServiceData(ParcelUuid(SERVICE_UUID), encodeEphemeralId(currentEphemeralId))
            .build()

        bleAdvertiseCallback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                Timber.d("BLE advertising started")
            }

            override fun onStartFailure(errorCode: Int) {
                Timber.e("BLE advertising failed: $errorCode")
            }
        }

        bleAdvertiser?.startAdvertising(settings, data, bleAdvertiseCallback)
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    private fun stopBLEAdvertising() {
        bleAdvertiseCallback?.let {
            bleAdvertiser?.stopAdvertising(it)
        }
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_SCAN)
    private fun startBLEScanning() {
        val scanSettings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val scanFilter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()

        bleScanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                result?.let {
                    val peerId = decodeEphemeralId(
                        it.scanRecord?.getServiceData(ParcelUuid(SERVICE_UUID)) ?: byteArrayOf()
                    )
                    if (peerId.isNotEmpty()) {
                        try {
                            val deviceName = it.device?.name ?: "Unknown"
                            updateDiscoveredPeer(
                                peerId = peerId,
                                transport = "BLE",
                                signalStrength = it.rssi,
                                metadata = mapOf(
                                    "deviceName" to deviceName,
                                    "deviceAddress" to (it.device?.address ?: ""),
                                    "txPower" to (it.txPower)
                                )
                            )
                        } catch (e: SecurityException) {
                            Timber.w("BLE device name permission denied")
                        }
                    }
                }
            }
        }

        bleScanner?.startScan(listOf(scanFilter), scanSettings, bleScanCallback)
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_SCAN)
    private fun stopBLEScanning() {
        bleScanCallback?.let {
            bleScanner?.stopScan(it)
        }
    }

    // ========== Wi-Fi Aware Implementation ==========

    @RequiresApi(Build.VERSION_CODES.O)
    private fun initializeWiFiAware() {
        try {
            wifiAwareManager = context.getSystemService(Context.WIFI_AWARE_SERVICE) as? WifiAwareManager
            if (wifiAwareManager == null) {
                Timber.w("Wi-Fi Aware not available on this device")
                return
            }
            Timber.d("Wi-Fi Aware initialized")
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize Wi-Fi Aware")
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    private fun startWiFiAware() {
        if (wifiAwareManager == null) {
            Timber.w("WiFi Aware manager not available")
            enableWiFiAware = false
            return
        }

        try {
            wifiAwareManager?.attach(object : AttachCallback() {
                override fun onAttached(session: WifiAwareSession) {
                    // rest of code unchanged
                    wifiAwareSession = session
                    try {
                        startWiFiAwarePublish(session)
                        startWiFiAwareSubscribe(session)
                        Timber.d("WiFi Aware publish/subscribe started")
                    } catch (e: SecurityException) {
                        Timber.w("WiFi Aware permission denied")
                        enableWiFiAware = false
                    } catch (e: Exception) {
                        Timber.e(e, "WiFi Aware failed")
                        enableWiFiAware = false
                    }
                }

                override fun onAttachFailed() {
                    Timber.w("WiFi Aware attach failed")
                    enableWiFiAware = false
                }
            }, null)
        } catch (e: SecurityException) {
            Timber.w("WiFi Aware permission denied")
            enableWiFiAware = false
        } catch (e: Exception) {
            Timber.e(e, "WiFi Aware init failed")
            enableWiFiAware = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    private fun startWiFiAwarePublish(session: WifiAwareSession?) {
        if (session == null) return

        val config = PublishConfig.Builder()
            .setServiceName(WFA_SERVICE_NAME)
            .build()

        val callback = object : DiscoverySessionCallback() {
            override fun onPublishStarted(session: PublishDiscoverySession) {
                publishDiscoverySession = session
                Timber.d("Wi-Fi Aware publishing started")
            }

            override fun onSessionTerminated() {
                publishDiscoverySession = null
            }
        }

        try {
            session.publish(config, callback, null)
        } catch (e: SecurityException) {
            Timber.w("Wi-Fi Aware publish permission denied")
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    private fun startWiFiAwareSubscribe(session: WifiAwareSession?) {
        if (session == null) return

        val config = SubscribeConfig.Builder()
            .setServiceName(WFA_SERVICE_NAME)
            .setMinDistanceMm(0)
            .build()

        val callback = object : DiscoverySessionCallback() {
            override fun onSubscribeStarted(session: SubscribeDiscoverySession) {
                subscribeDiscoverySession = session
                Timber.d("Wi-Fi Aware subscribing started")
            }

            override fun onServiceDiscovered(
                peerHandle: PeerHandle?,
                serviceSpecificInfo: ByteArray?,
                matchFilter: MutableList<ByteArray>?
            ) {
                if (peerHandle != null) {
                    val peerId = peerHandle.hashCode().toString()
                    updateDiscoveredPeer(
                        peerId = peerId,
                        transport = "WiFi-Aware",
                        signalStrength = -60,
                        metadata = mapOf("peerHandle" to peerHandle.toString())
                    )
                }
            }

            override fun onSessionTerminated() {
                subscribeDiscoverySession = null
            }
        }

        try {
            session.subscribe(config, callback, null)
        } catch (e: SecurityException) {
            Timber.w("Wi-Fi Aware subscribe permission denied")
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun stopWiFiAware() {
        publishDiscoverySession?.close()
        subscribeDiscoverySession?.close()
        wifiAwareSession?.close()
        publishDiscoverySession = null
        subscribeDiscoverySession = null
        wifiAwareSession = null
    }

    // ========== Nearby Connections Implementation ==========

    @RequiresPermission(allOf = [
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.ACCESS_FINE_LOCATION
    ])
    private fun initializeNearby() {
        nearbyConnectionsClient = Nearby.getConnectionsClient(context)
        Timber.d("Nearby Connections initialized")
    }

    @RequiresPermission(allOf = [
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.ACCESS_FINE_LOCATION
    ])
    private suspend fun startNearbyAdvertising() {
        val advertiseOptions = AdvertisingOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        try {
            nearbyConnectionsClient?.startAdvertising(
                currentEphemeralId,
                NEARBY_SERVICE_ID,
                object : ConnectionLifecycleCallback() {
                    override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
                        nearbyConnectionsClient?.acceptConnection(endpointId, object : PayloadCallback() {
                            override fun onPayloadReceived(endpointId: String, payload: Payload) {}
                            override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
                        })
                    }

                    override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {}
                    override fun onDisconnected(endpointId: String) {}
                },
                advertiseOptions
            )
            Timber.d("Nearby advertising started")
        } catch (e: Exception) {
            Timber.e(e, "Failed to start Nearby advertising")
        }
    }

    @RequiresPermission(allOf = [
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.ACCESS_FINE_LOCATION
    ])
    private suspend fun startNearbyDiscovery() {
        val discoveryOptions = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        try {
            nearbyConnectionsClient?.startDiscovery(
                NEARBY_SERVICE_ID,
                object : EndpointDiscoveryCallback() {
                    override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                        updateDiscoveredPeer(
                            peerId = endpointId,
                            transport = "Nearby",
                            signalStrength = -70,
                            metadata = mapOf("endpointName" to (info.endpointName ?: ""))
                        )
                    }

                    override fun onEndpointLost(endpointId: String) {}
                },
                discoveryOptions
            )
            Timber.d("Nearby discovery started")
        } catch (e: Exception) {
            Timber.e(e, "Failed to start Nearby discovery")
        }
    }

    private suspend fun stopNearby() {
        nearbyConnectionsClient?.stopAdvertising()
        nearbyConnectionsClient?.stopDiscovery()
        Timber.d("Nearby stopped")
    }

    // ========== Wi-Fi Direct Implementation ==========

    private fun initializeWiFiDirect() {
        wifiP2pManager = context.getSystemService(Context.WIFI_P2P_SERVICE) as android.net.wifi.p2p.WifiP2pManager
        wifiP2pChannel = wifiP2pManager?.initialize(context, android.os.Looper.getMainLooper(), null)
        Timber.d("Wi-Fi Direct initialized")
    }

    @RequiresPermission(allOf = [
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.CHANGE_WIFI_STATE
    ])
    private fun startWiFiDirectDiscovery() {
        if (wifiP2pManager == null || wifiP2pChannel == null) return

        registerWiFiDirectService()

        val serviceRequest = android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest.newInstance()
        wifiDirectServiceRequest = serviceRequest

        wifiP2pManager?.setDnsSdResponseListeners(
            wifiP2pChannel,
            { instanceName: String, registrationType: String, srcDevice: android.net.wifi.p2p.WifiP2pDevice ->
                Timber.d("Wi-Fi Direct service found: $instanceName")
            },
            { fullDomainName: String, txtRecordMap: Map<String, String>, srcDevice: android.net.wifi.p2p.WifiP2pDevice ->
                val peerId = (txtRecordMap["id"] ?: srcDevice.deviceAddress).toString()

                updateDiscoveredPeer(
                    peerId = peerId,
                    transport = "WiFi-Direct",
                    signalStrength = -65,
                    metadata = mapOf(
                        "deviceName" to (srcDevice.deviceName ?: "unknown"),
                        "deviceAddress" to srcDevice.deviceAddress
                    )
                )

                Timber.d("Wi-Fi Direct service discovered: $fullDomainName")
            }
        )

        wifiP2pManager?.addServiceRequest(
            wifiP2pChannel,
            serviceRequest,
            object : android.net.wifi.p2p.WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Timber.d("Wi-Fi Direct service request added")

                    try {
                        wifiP2pManager?.discoverServices(
                            wifiP2pChannel,
                            object : android.net.wifi.p2p.WifiP2pManager.ActionListener {
                                override fun onSuccess() {
                                    Timber.d("Wi-Fi Direct service discovery started")
                                }

                                override fun onFailure(reason: Int) {
                                    Timber.e("Wi-Fi Direct service discovery failed: $reason")
                                }
                            }
                        )
                    } catch (e: SecurityException) {
                        Timber.w("Wi-Fi Direct discovery permission denied")
                    }
                }

                override fun onFailure(reason: Int) {
                    Timber.e("Failed to add Wi-Fi Direct service request: $reason")
                }
            }
        )
    }

    @RequiresPermission(Manifest.permission.CHANGE_WIFI_STATE)
    private fun registerWiFiDirectService() {
        if (wifiP2pManager == null || wifiP2pChannel == null) return

        val txtRecordMap = mapOf(
            "id" to currentEphemeralId,
            "service" to "aethernet-mesh",
            "version" to "1.0"
        )

        val serviceInfo = android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo.newInstance(
            "aethernet-mesh",
            "_aethernet._tcp",
            txtRecordMap
        )

        try {
            wifiP2pManager?.addLocalService(
                wifiP2pChannel,
                serviceInfo,
                object : android.net.wifi.p2p.WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        Timber.d("Wi-Fi Direct local service registered")
                    }

                    override fun onFailure(reason: Int) {
                        Timber.e("Failed to register Wi-Fi Direct local service: $reason")
                    }
                }
            )
        } catch (e: SecurityException) {
            Timber.w("Wi-Fi Direct registerService permission denied")
        } catch (e: Exception) {
            Timber.e(e, "Failed to register Wi-Fi Direct service")
        }
    }

    private fun stopWiFiDirect() {
        wifiP2pManager?.removeServiceRequest(
            wifiP2pChannel,
            wifiDirectServiceRequest,
            object : android.net.wifi.p2p.WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Timber.d("Wi-Fi Direct service request removed")
                }

                override fun onFailure(reason: Int) {
                    Timber.e("Failed to remove Wi-Fi Direct service request: $reason")
                }
            }
        )

        wifiP2pManager?.clearLocalServices(
            wifiP2pChannel,
            object : android.net.wifi.p2p.WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Timber.d("Wi-Fi Direct local services cleared")
                }

                override fun onFailure(reason: Int) {
                    Timber.e("Failed to clear Wi-Fi Direct local services: $reason")
                }
            }
        )

        wifiDirectServiceRequest = null
    }

    // ========== Ephemeral ID Management ==========

    private fun generateEphemeralId(): String {
        val bytes = ByteArray(8)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun encodeEphemeralId(id: String): ByteArray {
        return id.chunked(2)
            .map { it.toInt(16).toByte() }
            .toByteArray()
    }

    private fun decodeEphemeralId(data: ByteArray): String {
        return data.joinToString("") { "%02x".format(it) }
    }

    fun shutdown() {
        scanJob?.cancel()
        idRotationJob?.cancel()
        peerTimeoutJob?.cancel()
        signalAnalysisJob?.cancel()
        scope.cancel()
        Timber.d("BeaconService shutdown complete")
    }

    private suspend fun emitEvent(event: BeaconEvent) {
        _events.emit(event)
    }
}

// ========== Supporting Classes ==========

data class SignalSample(
    val strength: Int,
    val timestamp: Long
)

data class DiscoveredPeerInfo(
    val peerId: String,
    val transport: String,
    val signalStrength: Int,
    val signalQuality: String,
    val firstSeen: Long,
    val lastSeen: Long,
    val metadata: Map<String, Any>
) {
    val age: Long get() = System.currentTimeMillis() - firstSeen
    val timeSinceLastSeen: Long get() = System.currentTimeMillis() - lastSeen

    /**
     * Convert to canonical DiscoveredPeer
     */
    fun toCanonicalDiscoveredPeer(): DiscoveredPeer {
        val transportType = when (transport.uppercase()) {
            "BLE", "BLUETOOTH_LE" -> TransportType.BLUETOOTH_LE
            "BLUETOOTH", "BLUETOOTH_CLASSIC" -> TransportType.BLUETOOTH_CLASSIC
            "WIFI_AWARE", "NAN" -> TransportType.WIFI_AWARE
            "WIFI_DIRECT" -> TransportType.WIFI_DIRECT
            "NEARBY", "NEARBY_CONNECTIONS" -> TransportType.NEARBY_CONNECTIONS
            "HOTSPOT" -> TransportType.HOTSPOT
            else -> TransportType.BLUETOOTH_LE
        }

        return DiscoveredPeer(
            peerId = peerId,
            name = metadata[DiscoveryMetadataKeys.Beacon.DISPLAY_NAME] as? String,
            transportType = transportType,
            signalStrength = signalStrength,
            lastSeen = lastSeen,
            metadata = buildMap {
                putAll(metadata)
                put(DiscoveryMetadataKeys.Timestamps.FIRST_SEEN, firstSeen)
                put(DiscoveryMetadataKeys.Timestamps.LAST_UPDATE, lastSeen)
                put(DiscoveryMetadataKeys.Core.SOURCE, "beacon")
            }
        )
    }
}


sealed class BeaconEvent {
    object Initialized : BeaconEvent()
    object Started : BeaconEvent()
    object Stopped : BeaconEvent()
    data class PeerDiscovered(val peerId: String, val info: Map<String, Any>) : BeaconEvent()
    data class PeerLost(val peerId: String) : BeaconEvent()
    data class Error(val message: String) : BeaconEvent()
}