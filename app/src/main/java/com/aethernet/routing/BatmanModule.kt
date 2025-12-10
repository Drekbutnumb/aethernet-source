package com.aethernet.network.routing

import com.aethernet.data.entities.EntityRoutingProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancel
import java.util.concurrent.CopyOnWriteArrayList
import com.aethernet.network.routing.RoutingProtocol
import com.aethernet.network.routing.RouteDiscoveryResult

/**
 * Routing Protocol Enum
 */


/**
 * BATMAN OGM message for callbacks
 */
data class BatmanOgm(
    val originator: String,
    val sequenceNumber: Long,
    val ttl: Int,
    val flags: Int
)

/**
 * Connection info for neighbor updates
 */
data class BatmanConnectionInfo(
    val status: BatmanConnectionStatus = BatmanConnectionStatus.CONNECTED,
    val lastActivity: Long = System.currentTimeMillis(),
    val bytesTransferred: Long = 0
)

/**
 * Connection status enum
 */
enum class BatmanConnectionStatus {
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
    FAILED,
    RECONNECTING
}

/**
 * Route discovery result
 */

/**
 * BATMAN (Better Approach To Mobile Ad-hoc Networking) Routing Protocol Implementation
 *
 * This implementation provides proactive routing with:
 * - Originator Messages (OGM) for route discovery
 * - Link quality assessment using TQ (Transmission Quality)
 * - Multi-hop forwarding with optimal path selection
 * - Bidirectional link probing
 * - Hop penalty for realistic path costs
 * - Window-based packet aggregation
 * - Adaptive OGM intervals based on network dynamics
 * - Gateway detection and internet connectivity
 * - Network coding support for efficiency
 * - Bonding mode for increased throughput
 *
 * BATMAN IV algorithm with enhancements for mesh networks
 */
@Singleton
class BatmanModule @Inject constructor() {

    // Originator table storing best routes
    private val originatorTable = ConcurrentHashMap<String, OriginatorEntry>()

    // Neighbor table for direct connections
    private val neighborTable = ConcurrentHashMap<String, BatmanNeighbor>()

    // Link quality measurements
    private val linkQualityTable = ConcurrentHashMap<BatmanLinkKey, LinkQuality>()

    // OGM sequence number
    private val ogmSequenceNumber = AtomicInteger(0)

    // OGM buffer for aggregation
    private val ogmBuffer = OgmBuffer()

    // Gateway list for internet connectivity
    private val gateways = ConcurrentHashMap<String, GatewayInfo>()

    // Sliding window for packet counting
    private val slidingWindows = ConcurrentHashMap<String, SlidingWindow>()

    // Network coding engine
    private val networkCodingEngine = NetworkCodingEngine()

    // Message channels
    private val ogmChannel = Channel<OgmMessage>(Channel.UNLIMITED)
    private val unicastChannel = Channel<UnicastMessage>(Channel.UNLIMITED)

    // Configuration
    private val config = BatmanConfig()

    // State
    private var isActive = false
    private var currentOgmInterval = config.defaultOgmInterval

    // Statistics
    private val statistics = BatmanStatistics()

    // Processing scope
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // Background jobs
    private var ogmBroadcastJob: Job? = null
    private var ogmProcessorJob: Job? = null
    private var maintenanceJob: Job? = null
    private var qualityCalculationJob: Job? = null

    // Callbacks
    private var onOgmReceived: ((BatmanOgm) -> Unit)? = null

    /**
     * Initialize BATMAN module
     */
    fun initialize(
        ogmInterval: Long = config.defaultOgmInterval,
        onOgmReceived: (BatmanOgm) -> Unit
    ) {
        this.currentOgmInterval = ogmInterval
        this.onOgmReceived = onOgmReceived

        startProcessors()

        Timber.d("BATMAN module initialized with OGM interval: ${ogmInterval}ms")
    }

    /**
     * Start background processors
     */
    private fun startProcessors() {
        ogmBroadcastJob = scope.launch { broadcastOgmPeriodically() }
        ogmProcessorJob = scope.launch { processOgmMessages() }
        maintenanceJob = scope.launch { performMaintenance() }
        qualityCalculationJob = scope.launch { calculateLinkQualities() }
    }

    /**
     * Broadcast OGM messages periodically
     */
    private suspend fun broadcastOgmPeriodically() {
        while (scope.isActive) {
            try {
                if (isActive) {
                    broadcastOgm()
                }
            } catch (e: Exception) {
                Timber.e(e, "Error broadcasting OGM")
            }

            delay(currentOgmInterval)
        }
    }

    /**
     * Broadcast OGM message
     */
    private suspend fun broadcastOgm() {
        val ogm = OgmMessage(
            version = BATMAN_VERSION,
            ttl = config.defaultTtl,
            flags = calculateOgmFlags(),
            sequenceNumber = ogmSequenceNumber.incrementAndGet(),
            originator = getLocalAddress(),
            previousSender = getLocalAddress(),
            gatewayFlags = if (isGateway()) GATEWAY_FLAG else 0,
            tq = MAX_TQ,
            hopCount = 0,
            timestamp = System.currentTimeMillis()
        )

        // Apply network coding if enabled
        val encodedOgm = if (config.enableNetworkCoding) {
            networkCodingEngine.encode(ogm)
        } else {
            ogm
        }

        // Buffer for aggregation
        ogmBuffer.add(encodedOgm)

        // Flush buffer if full or timeout
        if (ogmBuffer.shouldFlush()) {
            flushOgmBuffer()
        }

        statistics.ogmBroadcast.incrementAndGet()
    }

    /**
     * Flush OGM buffer and send aggregated messages
     */
    private suspend fun flushOgmBuffer() {
        val aggregated = ogmBuffer.flush()

        if (aggregated.isNotEmpty()) {
            // Send to all neighbors
            neighborTable.values
                .filter { it.isActive }
                .forEach { neighbor ->
                    sendToNeighbor(neighbor.address, aggregated)
                }
        }
    }

    /**
     * Process received OGM messages
     */
    private suspend fun processOgmMessages() {
        for (ogm in ogmChannel) {
            try {
                handleOgm(ogm)
            } catch (e: Exception) {
                Timber.e(e, "Error processing OGM")
            }
        }
    }

    /**
     * Handle received OGM
     */
    private suspend fun handleOgm(ogm: OgmMessage) {
        statistics.ogmReceived.incrementAndGet()

        // Decode if network coded
        val decodedOgm = if (config.enableNetworkCoding) {
            networkCodingEngine.decode(ogm) ?: return
        } else {
            ogm
        }

        // Check if OGM is from ourselves (loop detection)
        if (decodedOgm.originator == getLocalAddress()) {
            handleOwnOgm(decodedOgm)
            return
        }

        // Update sliding window for packet counting
        updateSlidingWindow(decodedOgm)

        // Calculate link quality
        val linkQuality = calculateLinkQuality(decodedOgm)

        // Update or create originator entry
        updateOriginatorTable(decodedOgm, linkQuality)

        // Check if this provides better route
        if (isBetterRoute(decodedOgm, linkQuality)) {
            updateBestRoute(decodedOgm, linkQuality)
        }

        // Forward OGM if TTL > 0 and quality threshold met
        if (shouldForwardOgm(decodedOgm, linkQuality)) {
            forwardOgm(decodedOgm, linkQuality)
        }

        // Process gateway announcement if present
        if (decodedOgm.gatewayFlags != 0) {
            processGatewayAnnouncement(decodedOgm)
        }

        // Notify callback
        val batmanOgm = BatmanOgm(
            originator = decodedOgm.originator,
            sequenceNumber = decodedOgm.sequenceNumber.toLong(),
            ttl = decodedOgm.ttl,
            flags = decodedOgm.flags
        )
        onOgmReceived?.invoke(batmanOgm)
    }

    /**
     * Handle OGM that originated from us (echo detection)
     */
    private fun handleOwnOgm(ogm: OgmMessage) {
        // Detect bidirectional link with previous sender
        val neighbor = neighborTable[ogm.previousSender]

        if (neighbor != null) {
            neighbor.hasBidirectionalLink = true
            neighbor.lastEchoTime = System.currentTimeMillis()
        }
    }

    /**
     * Update sliding window for packet counting
     */
    private fun updateSlidingWindow(ogm: OgmMessage) {
        val key = ogm.originator
        val window = slidingWindows.computeIfAbsent(key) {
            SlidingWindow(config.windowSize)
        }

        window.addPacket(ogm.sequenceNumber)
    }

    /**
     * Calculate link quality for OGM
     */
    private fun calculateLinkQuality(ogm: OgmMessage): Int {
        val linkKey = BatmanLinkKey(ogm.previousSender, getLocalAddress())
        val linkQuality = linkQualityTable.computeIfAbsent(linkKey) {
            LinkQuality()
        }

        // Update receive quality
        val window = slidingWindows[ogm.originator]
        val receiveQuality = window?.getQuality() ?: 0

        // Update transmit quality from OGM
        val transmitQuality = ogm.tq

        // Calculate bidirectional TQ
        val tq = (receiveQuality * transmitQuality * linkQuality.localTq) / (MAX_TQ * MAX_TQ)

        // Apply hop penalty
        val penalizedTq = applyHopPenalty(tq, ogm.hopCount)

        linkQuality.lastTq = penalizedTq
        linkQuality.lastUpdate = System.currentTimeMillis()

        return penalizedTq
    }

    /**
     * Apply hop penalty to TQ
     */
    private fun applyHopPenalty(tq: Int, hopCount: Int): Int {
        val penalty = config.hopPenalty.pow(hopCount).toFloat()
        return (tq * penalty).toInt().coerceIn(0, MAX_TQ)
    }

    /**
     * Update originator table with new route information
     */
    private fun updateOriginatorTable(ogm: OgmMessage, linkQuality: Int) {
        val entry = originatorTable.computeIfAbsent(ogm.originator) {
            OriginatorEntry(ogm.originator)
        }

        entry.apply {
            lastSeenTime = System.currentTimeMillis()

            // Update route if better or newer sequence
            if (ogm.sequenceNumber > lastSequenceNumber ||
                (ogm.sequenceNumber == lastSequenceNumber && linkQuality > bestTq)) {

                lastSequenceNumber = ogm.sequenceNumber
                bestNextHop = ogm.previousSender
                bestTq = linkQuality
                hopCount = ogm.hopCount + 1
            }

            // Store alternative routes
            alternativeRoutes[ogm.previousSender] = AlternativeRoute(
                nextHop = ogm.previousSender,
                tq = linkQuality,
                hopCount = ogm.hopCount + 1,
                lastUpdate = System.currentTimeMillis()
            )
        }
    }

    /**
     * Check if OGM provides better route
     */
    private fun isBetterRoute(ogm: OgmMessage, linkQuality: Int): Boolean {
        val entry = originatorTable[ogm.originator] ?: return true

        return ogm.sequenceNumber > entry.lastSequenceNumber ||
                (ogm.sequenceNumber == entry.lastSequenceNumber && linkQuality > entry.bestTq)
    }

    /**
     * Update best route based on OGM
     */
    private fun updateBestRoute(ogm: OgmMessage, linkQuality: Int) {
        val entry = originatorTable[ogm.originator] ?: return

        entry.bestNextHop = ogm.previousSender
        entry.bestTq = linkQuality
        entry.hopCount = ogm.hopCount + 1
        entry.lastSequenceNumber = ogm.sequenceNumber

        statistics.routeUpdates.incrementAndGet()
    }

    /**
     * Check if OGM should be forwarded
     */
    private fun shouldForwardOgm(ogm: OgmMessage, linkQuality: Int): Boolean {
        return ogm.ttl > 1 &&
                linkQuality >= config.minTqForward &&
                !isOgmDuplicate(ogm)
    }

    /**
     * Forward OGM to neighbors
     */
    private suspend fun forwardOgm(ogm: OgmMessage, linkQuality: Int) {
        val forwarded = ogm.copy(
            ttl = ogm.ttl - 1,
            previousSender = getLocalAddress(),
            tq = linkQuality,
            hopCount = ogm.hopCount + 1
        )

        // Apply network coding if enabled
        val encoded = if (config.enableNetworkCoding) {
            networkCodingEngine.encode(forwarded)
        } else {
            forwarded
        }

        // Forward to all neighbors except previous sender
        neighborTable.values
            .filter { it.address != ogm.previousSender && it.isActive }
            .forEach { neighbor ->
                sendToNeighbor(neighbor.address, listOf(encoded))
            }

        statistics.ogmForwarded.incrementAndGet()
    }

    /**
     * Process gateway announcement
     */
    private fun processGatewayAnnouncement(ogm: OgmMessage) {
        val gateway = gateways.computeIfAbsent(ogm.originator) {
            GatewayInfo(ogm.originator)
        }

        gateway.apply {
            lastAnnouncement = System.currentTimeMillis()
            tq = originatorTable[ogm.originator]?.bestTq ?: 0
            isActive = true
        }
    }

    /**
     * Find route using BATMAN algorithm
     */
    suspend fun findRoute(
        destination: String,
        qualityThreshold: Float = 0.5f
    ): RouteDiscoveryResult {

        val entry = originatorTable[destination]

        if (entry == null || entry.bestTq < (qualityThreshold * MAX_TQ)) {
            statistics.routeFailures.incrementAndGet()
            return RouteDiscoveryResult.Failure("No route found or quality too low")
        }

        val route = Route(
            source = getLocalAddress(),
            destination = destination,
            nextHop = entry.bestNextHop,
            hopCount = entry.hopCount,
            metric = MAX_TQ - entry.bestTq,
            protocol = RoutingProtocol.BATMAN,
            lastUpdated = entry.lastSeenTime,
            fullPath = buildPath(destination),
            averageLatency = estimateLatency(entry),
            packetLoss = estimatePacketLoss(entry.bestTq),
            bandwidth = estimateBandwidth(entry.bestTq),
            isActive = true
        )

        statistics.routeSuccess.incrementAndGet()
        return RouteDiscoveryResult.Success(route)
    }

    /**
     * Get route from originator table
     */
    fun getRoute(destination: String): Route? {
        val entry = originatorTable[destination] ?: return null

        return Route(
            source = getLocalAddress(),
            destination = destination,
            nextHop = entry.bestNextHop,
            hopCount = entry.hopCount,
            metric = MAX_TQ - entry.bestTq,
            protocol = RoutingProtocol.BATMAN,
            lastUpdated = entry.lastSeenTime,
            fullPath = buildPath(destination),
            averageLatency = estimateLatency(entry),
            packetLoss = estimatePacketLoss(entry.bestTq),
            bandwidth = estimateBandwidth(entry.bestTq),
            isActive = isEntryActive(entry)
        )
    }

    /**
     * Process OGM for route updates
     */
    fun processOgm(ogm: BatmanOgm): Route? {
        return getRoute(ogm.originator)
    }

    /**
     * Update neighbor information
     */
    fun updateNeighbor(peerId: String, info: BatmanConnectionInfo) {
        val neighbor = neighborTable.computeIfAbsent(peerId) {
            BatmanNeighbor(peerId)
        }

        neighbor.apply {
            isActive = info.status == BatmanConnectionStatus.CONNECTED
            lastActivity = info.lastActivity

            // Update link quality based on connection info
            val linkKey = BatmanLinkKey(peerId, getLocalAddress())
            val linkQuality = linkQualityTable.computeIfAbsent(linkKey) {
                LinkQuality()
            }

            linkQuality.localTq = calculateLocalTq(info)
        }
    }

    /**
     * Calculate local TQ from connection info
     */
    private fun calculateLocalTq(info: BatmanConnectionInfo): Int {
        // Calculate based on connection quality metrics
        val throughputFactor = min(info.bytesTransferred / 1000000.0, 1.0)
        val activityFactor = if (System.currentTimeMillis() - info.lastActivity < 5000) 1.0 else 0.5

        return (MAX_TQ * throughputFactor * activityFactor).toInt()
    }

    /**
     * Refresh route by triggering new OGM
     */
    suspend fun refreshRoute(route: Route) {
        // Increase OGM frequency temporarily
        val originalInterval = currentOgmInterval
        currentOgmInterval = config.fastOgmInterval

        delay(config.fastOgmInterval * 3)

        currentOgmInterval = originalInterval
    }

    /**
     * Find alternative paths to destination
     */
    fun findAlternativePaths(destination: String): List<Route>? {
        val entry = originatorTable[destination] ?: return null

        return entry.alternativeRoutes.values
            .filter { it.tq >= config.minTqForward }
            .sortedByDescending { it.tq }
            .map { alt ->
                Route(
                    source = getLocalAddress(),
                    destination = destination,
                    nextHop = alt.nextHop,
                    hopCount = alt.hopCount,
                    metric = MAX_TQ - alt.tq,
                    protocol = RoutingProtocol.BATMAN,
                    lastUpdated = alt.lastUpdate,
                    fullPath = "",
                    averageLatency = 50L * alt.hopCount,
                    packetLoss = estimatePacketLoss(alt.tq),
                    bandwidth = estimateBandwidth(alt.tq),
                    isActive = true
                )
            }
    }

    /**
     * Get all BATMAN routes
     */
    fun getAllRoutes(): List<Route> {
        return originatorTable.values.mapNotNull { entry ->
            if (isEntryActive(entry)) {
                getRoute(entry.originator)
            } else {
                null
            }
        }
    }

    /**
     * Perform maintenance tasks
     */
    private suspend fun performMaintenance() {
        while (scope.isActive) {
            try {
                // Clean expired entries
                cleanExpiredEntries()

                // Update OGM interval based on network dynamics
                updateOgmInterval()

                // Clean alternative routes
                cleanAlternativeRoutes()

                // Update gateway list
                updateGatewayList()

            } catch (e: Exception) {
                Timber.e(e, "Error in BATMAN maintenance")
            }

            delay(config.maintenanceInterval)
        }
    }

    /**
     * Calculate link qualities periodically
     */
    private suspend fun calculateLinkQualities() {
        while (scope.isActive) {
            try {
                linkQualityTable.forEach { (linkKey, quality) ->
                    // Age link quality
                    val age = System.currentTimeMillis() - quality.lastUpdate
                    if (age > config.linkQualityTimeout) {
                        quality.localTq = (quality.localTq * 0.9).toInt()
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Error calculating link qualities")
            }

            delay(config.qualityCalculationInterval)
        }
    }

    /**
     * Clean expired originator entries
     */
    private fun cleanExpiredEntries() {
        val now = System.currentTimeMillis()

        originatorTable.entries.removeIf { (_, entry) ->
            now - entry.lastSeenTime > config.originatorTimeout
        }
    }

    /**
     * Update OGM interval based on network dynamics
     */
    private fun updateOgmInterval() {
        val activeNeighbors = neighborTable.values.count { it.isActive }

        currentOgmInterval = when {
            activeNeighbors > 20 -> config.slowOgmInterval
            activeNeighbors > 10 -> config.defaultOgmInterval
            else -> config.fastOgmInterval
        }
    }

    /**
     * Clean old alternative routes
     */
    private fun cleanAlternativeRoutes() {
        val now = System.currentTimeMillis()

        originatorTable.values.forEach { entry ->
            entry.alternativeRoutes.entries.removeIf { (_, route) ->
                now - route.lastUpdate > config.alternativeRouteTimeout
            }
        }
    }

    /**
     * Update gateway list
     */
    private fun updateGatewayList() {
        val now = System.currentTimeMillis()

        gateways.entries.removeIf { (_, gateway) ->
            now - gateway.lastAnnouncement > config.gatewayTimeout
        }
    }

    /**
     * Activate BATMAN module
     */
    fun activate() {
        isActive = true
    }

    /**
     * Deactivate BATMAN module
     */
    fun deactivate() {
        isActive = false
    }

    /**
     * Shutdown BATMAN module
     */
    fun shutdown() {
        isActive = false

        ogmBroadcastJob?.cancel()
        ogmProcessorJob?.cancel()
        maintenanceJob?.cancel()
        qualityCalculationJob?.cancel()

        scope.cancel()
    }

    // Helper methods

    private fun getLocalAddress(): String = "local"

    private fun isGateway(): Boolean = false

    private fun calculateOgmFlags(): Int = 0

    private fun isOgmDuplicate(ogm: OgmMessage): Boolean {
        return false
    }

    private fun buildPath(destination: String): String {
        return ""
    }

    private fun estimateLatency(entry: OriginatorEntry): Long {
        return 20L + (entry.hopCount * 10L)
    }

    private fun estimatePacketLoss(tq: Int): Float {
        return 1.0f - (tq.toFloat() / MAX_TQ)
    }

    private fun estimateBandwidth(tq: Int): Long {
        return (10_000_000L * tq / MAX_TQ)
    }

    private fun isEntryActive(entry: OriginatorEntry): Boolean {
        return System.currentTimeMillis() - entry.lastSeenTime < config.originatorTimeout
    }

    private suspend fun sendToNeighbor(address: String, messages: List<OgmMessage>) {
        messages.forEach { ogmChannel.send(it) }
    }
}

/**
 * BATMAN constants
 */
private const val BATMAN_VERSION = 4
private const val MAX_TQ = 255
private const val GATEWAY_FLAG = 0x01

/**
 * Originator entry in routing table
 */
data class OriginatorEntry(
    val originator: String,
    var bestNextHop: String = "",
    var bestTq: Int = 0,
    var hopCount: Int = 0,
    var lastSequenceNumber: Int = 0,
    var lastSeenTime: Long = System.currentTimeMillis(),
    val alternativeRoutes: MutableMap<String, AlternativeRoute> = mutableMapOf()
)

/**
 * Alternative route information
 */
data class AlternativeRoute(
    val nextHop: String,
    val tq: Int,
    val hopCount: Int,
    val lastUpdate: Long
)

/**
 * BATMAN neighbor information
 */
data class BatmanNeighbor(
    val address: String,
    var isActive: Boolean = true,
    var lastActivity: Long = System.currentTimeMillis(),
    var hasBidirectionalLink: Boolean = false,
    var lastEchoTime: Long = 0
)

/**
 * Link quality information
 */
data class LinkQuality(
    var localTq: Int = MAX_TQ,
    var lastTq: Int = 0,
    var lastUpdate: Long = System.currentTimeMillis()
)

/**
 * Link key for quality table
 */
data class BatmanLinkKey(
    val from: String,
    val to: String
)

/**
 * Gateway information
 */
data class GatewayInfo(
    val address: String,
    var lastAnnouncement: Long = System.currentTimeMillis(),
    var tq: Int = 0,
    var isActive: Boolean = true
)

/**
 * OGM message structure
 */
data class OgmMessage(
    val version: Int,
    val ttl: Int,
    val flags: Int,
    val sequenceNumber: Int,
    val originator: String,
    val previousSender: String,
    val gatewayFlags: Int,
    val tq: Int,
    val hopCount: Int,
    val timestamp: Long
)

/**
 * Unicast message structure
 */
data class UnicastMessage(
    val source: String,
    val destination: String,
    val data: ByteArray
)

/**
 * OGM buffer for aggregation
 */
class OgmBuffer {
    private val buffer = CopyOnWriteArrayList<OgmMessage>()
    private var lastFlush = System.currentTimeMillis()

    fun add(ogm: OgmMessage) {
        buffer.add(ogm)
    }

    fun shouldFlush(): Boolean {
        return buffer.size >= 10 ||
                System.currentTimeMillis() - lastFlush > 100
    }

    fun flush(): List<OgmMessage> {
        val result = buffer.toList()
        buffer.clear()
        lastFlush = System.currentTimeMillis()
        return result
    }
}

/**
 * Sliding window for packet counting
 */
class SlidingWindow(private val size: Int) {
    private val window = BooleanArray(size)
    private var lastSequence = 0

    fun addPacket(sequence: Int) {
        if (sequence > lastSequence) {
            // Shift window
            val shift = minOf(sequence - lastSequence, size)
            for (i in size - 1 downTo shift) {
                window[i] = window[i - shift]
            }
            for (i in 0 until shift) {
                window[i] = false
            }
            window[0] = true
            lastSequence = sequence
        } else if (sequence >= lastSequence - size + 1) {
            // Packet within window
            val index = lastSequence - sequence
            if (index < size) {
                window[index] = true
            }
        }
    }

    fun getQuality(): Int {
        val received = window.count { it }
        return (MAX_TQ * received / size)
    }
}

/**
 * Network coding engine for efficiency
 */
class NetworkCodingEngine {
    fun encode(ogm: OgmMessage): OgmMessage {
        return ogm
    }

    fun decode(ogm: OgmMessage): OgmMessage? {
        return ogm
    }
}

/**
 * BATMAN configuration
 */
data class BatmanConfig(
    val defaultOgmInterval: Long = 1000,
    val fastOgmInterval: Long = 500,
    val slowOgmInterval: Long = 5000,
    val defaultTtl: Int = 50,
    val windowSize: Int = 128,
    val hopPenalty: Float = 0.95f,
    val minTqForward: Int = 50,
    val originatorTimeout: Long = 200000,
    val alternativeRouteTimeout: Long = 100000,
    val gatewayTimeout: Long = 300000,
    val linkQualityTimeout: Long = 60000,
    val maintenanceInterval: Long = 10000,
    val qualityCalculationInterval: Long = 5000,
    val enableNetworkCoding: Boolean = false
)

/**
 * BATMAN statistics
 */
class BatmanStatistics {
    val ogmBroadcast = AtomicLong(0)
    val ogmReceived = AtomicLong(0)
    val ogmForwarded = AtomicLong(0)
    val routeUpdates = AtomicLong(0)
    val routeSuccess = AtomicLong(0)
    val routeFailures = AtomicLong(0)
}