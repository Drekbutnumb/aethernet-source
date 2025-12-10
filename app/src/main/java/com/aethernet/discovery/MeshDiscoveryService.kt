package com.aethernet.discovery

import android.content.Context
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.NetworkProfileManager
import com.aethernet.network.core.DiscoveredPeer
import com.aethernet.core.TransportType
import com.aethernet.network.orchestrator.NetworkEvent
import com.aethernet.network.orchestrator.MessageEvent
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.transport.TransportManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException


/**
 * MeshDiscoveryService with Device-Capability-Driven Staggered Discovery
 *
 * INTEGRATED WITH DEVICE CAPABILITIES:
 * Uses NetworkProfileManager to adjust discovery intervals based on device tier:
 * - LOW_END devices: Slower discovery to conserve battery/thermal
 * - BALANCED devices: Standard discovery intervals
 * - COMBAT mode: Maximum responsiveness
 *
 * Dynamic adjustment based on:
 * - Device performance tier (LOW/MEDIUM/HIGH)
 * - Thermal status
 * - Battery level
 * - Power save mode
 * - Network activity state
 */
@Singleton
class MeshDiscoveryService @Inject constructor(
    private val context: Context,
    private val transportManager: TransportManager,
    private val eventBus: NetworkEventBus,
    private val combatModeManager: CombatModeManagerEnhanced,
    private val networkProfileManager: NetworkProfileManager,
    private val powerProfileManager: com.aethernet.power.PowerProfileManager,
    // Optional: PassiveWifiProbe for enhanced discovery (zero overhead if not provided)
    private val passiveWifiProbe: com.aethernet.discovery.PassiveWifiProbe? = null
) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _discoveredPeers = MutableSharedFlow<DiscoveredPeer>(
        replay = 10,
        extraBufferCapacity = 100
    )
    val discoveredPeers: Flow<DiscoveredPeer> = _discoveredPeers.asSharedFlow()

    private val knownPeers = mutableSetOf<String>()
    private var discoveryJob: Job? = null

    @Volatile
    private var currentMode = ServiceDiscoveryMode.IDLE

    @Volatile
    private var isRunning = false

    /**
     * Discovery modes (now references NetworkProfileManager for intervals)
     */
    enum class ServiceDiscoveryMode {
        IDLE,
        PASSIVE,
        ACTIVE,
        AGGRESSIVE,
        COMBAT
    }

    /**
     * Start staggered discovery
     */
    @Throws(Exception::class)
    fun start() {
        if (isRunning) return

        isRunning = true

        // Start discovery loop with staggered intervals
        // Start discovery loop with staggered intervals
        discoveryJob = scope.launch {
            while (isActive && isRunning) {
                try {
                    // Determine current mode
                    // Determine current mode
                    updateDiscoveryMode()

                    // Perform discovery
                    // Perform discovery
                    performDiscovery()

                    // Wait with staggered interval
                    // Wait with staggered interval
                    val interval = calculateDiscoveryInterval()
                    delay(interval)

                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Discovery error")
                    delay(5000L) // Fallback delay on error
                    delay(5000L) // Fallback delay on error
                }
            }
        }

        // Monitor network events for activity tracking
        // Monitor network events for activity tracking
        scope.launch {
            eventBus.events.collect { event ->
                when (event) {
                    is NetworkEvent.PeerConnected,
                    is MessageEvent.MessageReceived -> {
                        // Network is active
                        if (currentMode == ServiceDiscoveryMode.IDLE) {
                            currentMode = ServiceDiscoveryMode.ACTIVE
                            Timber.d("Discovery mode: IDLE -> ACTIVE")
                        }
                    }
                    is NetworkEvent.PeerDiscoveredSimple -> {
                        handlePeerDiscovery(event.peerId, event.transportType)
                    }
                    else -> {}
                }
            }
        }

        Timber.i("Staggered discovery started in $currentMode mode")
    }

    /**
     * Stop discovery
     */
    fun stop() {
        isRunning = false
        discoveryJob?.cancel()
        Timber.i("Staggered discovery stopped")
    }

    /**
     * ENHANCEMENT 1.4: Update discovery mode based on network state
     */
    private fun updateDiscoveryMode() {
        val newMode = when {
            // Combat mode overrides everything
            // Combat mode overrides everything
            combatModeManager.isInCombatMode() -> ServiceDiscoveryMode.COMBAT

            // Check recent activity
            // Check recent activity
            hasRecentActivity() -> ServiceDiscoveryMode.ACTIVE

            // Default to idle
            // Default to idle
            else -> ServiceDiscoveryMode.IDLE
        }

        if (newMode != currentMode) {
            Timber.d("Discovery mode changed: $currentMode -> $newMode")
            currentMode = newMode
        }
    }

    /**
     * CAPABILITY-DRIVEN: Calculate discovery interval based on device tier and mode
     * Uses NetworkProfileManager to get optimal intervals for this device
     * Also respects PowerProfileManager scan interval for energy efficiency
     */
    private fun calculateDiscoveryInterval(): Long {
        val networkState = when (currentMode) {
            ServiceDiscoveryMode.IDLE -> NetworkProfileManager.ProfileNetworkState.IDLE
            ServiceDiscoveryMode.PASSIVE -> NetworkProfileManager.ProfileNetworkState.IDLE
            ServiceDiscoveryMode.ACTIVE -> NetworkProfileManager.ProfileNetworkState.ACTIVE
            ServiceDiscoveryMode.AGGRESSIVE -> NetworkProfileManager.ProfileNetworkState.ACTIVE
            ServiceDiscoveryMode.COMBAT -> NetworkProfileManager.ProfileNetworkState.COMBAT
        }

        // Get interval from profile manager (device-aware)
        val baseInterval = networkProfileManager.getDiscoveryInterval(networkState)

        // Also consider PowerProfileManager scan interval for energy efficiency
        val powerScanInterval = powerProfileManager.getScanInterval()

        // Use the longer of the two intervals (more conservative for battery)
        val effectiveInterval = maxOf(baseInterval, powerScanInterval)

        // Add jitter for non-combat modes to prevent synchronization
        if (currentMode != ServiceDiscoveryMode.COMBAT) {
            // +/- 20% jitter
            val jitter = (effectiveInterval * 0.2).toLong()
            val randomOffset = Random.nextLong(-jitter, jitter)
            return (effectiveInterval + randomOffset).coerceAtLeast(100L)
        }

        return effectiveInterval
    }

    /**
     * Perform discovery scan
     */
    private suspend fun performDiscovery() {
        try {
            Timber.d("Performing discovery scan (mode: $currentMode)")

            // Active discovery coordination happens through transport manager
            // Individual transports handle actual scanning

            // OPTIONAL: Enhanced discovery with passive WiFi probe (zero overhead if not available)
            if (passiveWifiProbe != null) {
                try {
                    val proximityHints = passiveWifiProbe.getProximityHints()
                    for (hint in proximityHints) {
                        // Emit passive discoveries as supplementary peer data
                        if (knownPeers.add(hint.ssid)) {
                            _discoveredPeers.emit(
                                DiscoveredPeer(
                                    peerId = hint.ssid,
                                    transportType = TransportType.WIFI_DIRECT,
                                    signalStrength = hint.rssi,
                                    lastSeen = hint.lastSeenAt,
                                    metadata = mapOf("passive" to true, "ssid" to hint.ssid)
                                )
                            )
                            Timber.d("Passive discovery found peer: ${hint.ssid} (RSSI: ${hint.rssi})")
                        }
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Passive discovery failed (non-critical)")
                    // Don't fail the whole discovery if passive probe fails
                }
            }

        } catch (e: Exception) {
            Timber.e(e, "Discovery scan failed")
        }
    }

    /**
     * Check if there was recent network activity
     */
    private fun hasRecentActivity(): Boolean {
        // Simple heuristic: if we have known peers, consider network active
        // Simple heuristic: if we have known peers, consider network active
        return knownPeers.size > 0
    }

    /**
     * Handle peer discovery event
     */
    private suspend fun handlePeerDiscovery(peerId: String, transportType: String) {
        if (knownPeers.add(peerId)) {
            val transport = when (transportType.uppercase()) {
                "BLUETOOTH" -> TransportType.BLUETOOTH_CLASSIC

                "BLE", "BLUETOOTH_LE" -> TransportType.BLUETOOTH_LE
                "WIFI_DIRECT" -> TransportType.WIFI_DIRECT
                "WIFI_AWARE" -> TransportType.WIFI_AWARE
                "NEARBY", "NEARBY_CONNECTIONS" -> TransportType.NEARBY_CONNECTIONS
                "HOTSPOT" -> TransportType.HOTSPOT
                else -> TransportType.BLUETOOTH_LE
            }

            _discoveredPeers.emit(
                DiscoveredPeer(
                    peerId = peerId,
                    transportType = transport,
                    lastSeen = System.currentTimeMillis(),
                    metadata = emptyMap()
                )
            )
            Timber.d("New peer discovered: $peerId via $transportType")

            // Switch to active mode on new discovery
            if (currentMode == ServiceDiscoveryMode.IDLE) {
                currentMode = ServiceDiscoveryMode.ACTIVE
            }
        }
    }

    /**
     * Get discovered peers
     */
    fun getDiscoveredPeers(): Set<String> = knownPeers.toSet()

    /**
     * Get current discovery mode
     */
    fun getCurrentMode(): ServiceDiscoveryMode = currentMode

    /**
     * Force discovery mode (for testing)
     */
    fun forceMode(mode: ServiceDiscoveryMode) {
        currentMode = mode
        Timber.d("Discovery mode forced to: $mode")
    }

    /**
     * Set discovery mode (alias for forceMode)
     */
    fun setDiscoveryMode(mode: ServiceDiscoveryMode) {
        forceMode(mode)
    }

    /**
     * Set advertise interval (alias for setScanInterval)
     */
    fun setAdvertiseInterval(intervalMs: Long) {
        setScanInterval(intervalMs)
    }

    /**
     * Get discovery statistics
     */
    fun getStats(): DiscoveryStats {
        return DiscoveryStats(
            mode = currentMode,
            knownPeers = knownPeers.size,
            isRunning = isRunning
        )
    }

    /** Custom scan interval override */
    @Volatile
    private var customScanIntervalMs: Long? = null

    /**
     * Set scan interval for peer discovery
     * @param intervalMs Scan interval in milliseconds
     */
    fun setScanInterval(intervalMs: Long) {
        customScanIntervalMs = intervalMs.coerceIn(1000L, 300000L)
        Timber.d("Scan interval set to: ${customScanIntervalMs}ms")
    }

    /**
     * Get current scan interval
     */
    fun getScanInterval(): Long {
        return customScanIntervalMs ?: powerProfileManager.getScanInterval()
    }

    fun shutdown() {
        scope.cancel()
    }

}

/**
 * Discovery statistics
 */
data class DiscoveryStats(
    val mode: MeshDiscoveryService.ServiceDiscoveryMode,
    val knownPeers: Int,
    val isRunning: Boolean
)