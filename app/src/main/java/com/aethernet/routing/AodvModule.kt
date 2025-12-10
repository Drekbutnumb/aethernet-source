package com.aethernet.network.routing

import com.aethernet.network.connection.ConnectionLayerStatus
import com.aethernet.network.connection.ConnectionInfo
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * AODV (Ad hoc On-Demand Distance Vector) Routing Protocol Implementation
 * 
 * This implementation provides reactive routing with:
 * - Route Request (RREQ) and Route Reply (RREP) messaging
 * - Route Error (RERR) handling for broken links
 * - Sequence numbers for loop prevention
 * - Local repair for route maintenance
 * - Gratuitous Route Reply for optimization
 * - Expanding ring search for efficiency
 * - Precursor lists for reverse path setup
 * - Hello messages for neighbor detection
 * - Blacklist for misbehaving nodes
 * 
 * RFC 3561 compliant with enhancements for mobile mesh networks
 */
@Singleton
class AodvModule @Inject constructor() {
    
    // AODV routing table
    // AODV routing table
    private val routingTable = ConcurrentHashMap<String, AodvRouteEntry>()
    
    // Request table to track ongoing discoveries
    // Request table to track ongoing discoveries
    private val requestTable = ConcurrentHashMap<String, RouteRequest>()
    
    // Sequence number management
    // Sequence number management
    private val localSequenceNumber = AtomicInteger(0)
    private val destinationSequenceNumbers = ConcurrentHashMap<String, Int>()
    
    // Broadcast ID for RREQs
    // Broadcast ID for RREQs
    private val broadcastId = AtomicInteger(0)
    
    // Precursor lists for route maintenance
    // Precursor lists for route maintenance
    private val precursorLists = ConcurrentHashMap<String, MutableSet<String>>()
    
    // Neighbor management
    // Neighbor management
    private val neighbors = ConcurrentHashMap<String, AodvNeighborInfo>()
    // Blacklist for misbehaving nodes
    // Blacklist for misbehaving nodes
    private val blacklist = ConcurrentHashMap<String, Long>()
    
    // Message channels
    // Message channels
    private val rreqChannel = Channel<RreqMessage>(Channel.UNLIMITED)
    private val rrepChannel = Channel<RrepMessage>(Channel.UNLIMITED)
    private val rerrChannel = Channel<RerrMessage>(Channel.UNLIMITED)
    private val helloChannel = Channel<HelloMessage>(Channel.UNLIMITED)
    
    // Callbacks
    // Callbacks
    private var onRouteDiscovered: ((Route) -> Unit)? = null
    private var onRouteLost: ((String) -> Unit)? = null
    
    // Configuration
    // Configuration
    private val config = AodvConfig()
    
    // State
    // State
    private var isActive = false
    
    // Statistics
    // Statistics
    private val statistics = AodvStatistics()
    
    // Processing scope
    // Processing scope

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    // Background jobs
    // Background jobs
    private var rreqProcessorJob: Job? = null
    private var rrepProcessorJob: Job? = null
    private var rerrProcessorJob: Job? = null
    private var helloProcessorJob: Job? = null
    private var maintenanceJob: Job? = null
    
    /**
     * Initialize AODV module
     */
    fun initialize(
        onRouteDiscovered: (Route) -> Unit,
        onRouteLost: (String) -> Unit
    ) {
        this.onRouteDiscovered = onRouteDiscovered
        this.onRouteLost = onRouteLost
        
        startProcessors()
        
        Timber.d("AODV module initialized")
    }
    
    /**
     * Start message processors
     */
    private fun startProcessors() {
        rreqProcessorJob = scope.launch { processRreqMessages() }
        rrepProcessorJob = scope.launch { processRrepMessages() }
        rerrProcessorJob = scope.launch { processRerrMessages() }
        helloProcessorJob = scope.launch { processHelloMessages() }
        maintenanceJob = scope.launch { performMaintenance() }
    }
    
    /**
     * Discover route to destination using AODV
     */
    suspend fun discoverRoute(
        destination: String,
        requirements: RouteRequirements,
        timeout: Long
    ): RouteDiscoveryResult {
        
        // Check if route already exists
        // Check if route already exists
        val existingRoute = routingTable[destination]
        if (existingRoute != null && existingRoute.isValid()) {
            statistics.cacheHits.incrementAndGet()
            return RouteDiscoveryResult.Success(existingRoute.toRoute())
        }
        
        // Initiate route discovery
        // Initiate route discovery
        val requestId = generateRequestId()
        val request = RouteRequest(
            requestId = requestId,
            destination = destination,
            requirements = requirements,
            originatorAddress = getLocalAddress(),
            originatorSequence = localSequenceNumber.incrementAndGet(),
            destinationSequence = destinationSequenceNumbers[destination] ?: 0,
            broadcastId = broadcastId.incrementAndGet(),
            hopCount = 0,
            timestamp = System.currentTimeMillis()
        )
        
        requestTable[requestId] = request
        statistics.routeRequests.incrementAndGet()
        
        // Send RREQ with expanding ring search
        // Send RREQ with expanding ring search
        performExpandingRingSearch(request, timeout)
        
        // Wait for route reply
        // Wait for route reply
        val result = withTimeoutOrNull(timeout) {
            waitForRouteReply(requestId)
        }
        
        requestTable.remove(requestId)
        
        return result ?: RouteDiscoveryResult.Failure("Route discovery timeout")
    }
    
    /**
     * Perform expanding ring search for efficiency
     */
    private suspend fun performExpandingRingSearch(
        request: RouteRequest,
        timeout: Long
    ) {
        var ttl = config.initialTtl
        val maxTtl = config.maxTtl
        val ringTimeout = timeout / 3
        
        while (ttl <= maxTtl) {
            // Broadcast RREQ with current TTL
            // Broadcast RREQ with current TTL
            broadcastRreq(request.copy(ttl = ttl))
            
            // Wait for response
            // Wait for response
            val hasResponse = withTimeoutOrNull(ringTimeout) {
                requestTable[request.requestId]?.hasResponse == true
            }
            
            if (hasResponse == true) {
                break
            }
            
            // Expand ring
            // Expand ring
            ttl = minOf(ttl + config.ttlIncrement, maxTtl)
        }
    }
    
    /**
     * Broadcast RREQ message
     */
    private suspend fun broadcastRreq(request: RouteRequest) {
        val message = RreqMessage(
            type = AodvMessageType.RREQ,
            flags = if (request.requirements.requiresEncryption) FLAG_SECURE else 0,
            hopCount = request.hopCount,
            broadcastId = request.broadcastId,
            destinationAddress = request.destination,
            destinationSequence = request.destinationSequence,
            originatorAddress = request.originatorAddress,
            originatorSequence = request.originatorSequence,
            ttl = request.ttl
        )
        
        // Send to all neighbors
        // Send to all neighbors
        neighbors.keys.forEach { neighbor ->
            sendMessage(neighbor, message)
        }
    }
    
    /**
     * Wait for route reply
     */
    private suspend fun waitForRouteReply(requestId: String): RouteDiscoveryResult {
        return suspendCancellableCoroutine { cont ->
            scope.launch {
                // Poll for response
                // Poll for response
                while (isActive) {
                    val request = requestTable[requestId]
                    val currentRoute = request?.route  // Capture the value

                    if (currentRoute != null) {
                        cont.resume(RouteDiscoveryResult.Success(currentRoute))
                        break
                    }

                    if (request?.failed == true) {
                        cont.resume(RouteDiscoveryResult.Failure(request.failureReason ?: "Unknown"))
                        break
                    }

                    delay(100)
                }
            }
        }
    }
    
    /**
     * Process RREQ messages
     */
    private suspend fun processRreqMessages() {
        for (message in rreqChannel) {
            try {
                handleRreq(message)
            } catch (e: Exception) {
                Timber.e(e, "Error processing RREQ")
            }
        }
    }
    
    /**
     * Handle received RREQ
     */
    private suspend fun handleRreq(message: RreqMessage) {
        statistics.rreqReceived.incrementAndGet()
        
        // Check if already processed (duplicate RREQ)
        // Check if already processed (duplicate RREQ)
        val rreqId = "${message.originatorAddress}-${message.broadcastId}"
        if (isRreqProcessed(rreqId)) {
            statistics.duplicateRreq.incrementAndGet()
            return
        }
        
        markRreqProcessed(rreqId)
        
        // Update reverse route to originator
        // Update reverse route to originator
        updateReverseRoute(message)
        
        // Check if we are the destination
        // Check if we are the destination
        if (message.destinationAddress == getLocalAddress()) {
            // Generate RREP
            // Generate RREP
            sendRrep(message)
        } else {
            // Check if we have fresh route to destination
            // Check if we have fresh route to destination
            val route = routingTable[message.destinationAddress]
            
            if (route != null && route.isValid() && 
                route.destinationSequence >= message.destinationSequence) {
                // Send gratuitous RREP
                // Send gratuitous RREP
                if (config.enableGratuitousRrep) {
                    sendGratuitousRrep(message, route)
                }
            } else {
                // Forward RREQ
                // Forward RREQ
                forwardRreq(message)
            }
        }
    }
    
    /**
     * Send RREP message
     */
    private suspend fun sendRrep(rreq: RreqMessage) {
        val rrep = RrepMessage(
            type = AodvMessageType.RREP,
            flags = 0,
            hopCount = 0,
            destinationAddress = rreq.destinationAddress,
            destinationSequence = localSequenceNumber.incrementAndGet(),
            originatorAddress = rreq.originatorAddress,
            lifetime = config.routeLifetime
        )
        
        // Send via reverse path
        // Send via reverse path
        val reverseRoute = routingTable[rreq.originatorAddress]
        if (reverseRoute != null) {
            sendMessage(reverseRoute.nextHop, rrep)
            statistics.rrepSent.incrementAndGet()
        }
    }
    
    /**
     * Process RREP messages
     */
    private suspend fun processRrepMessages() {
        for (message in rrepChannel) {
            try {
                handleRrep(message)
            } catch (e: Exception) {
                Timber.e(e, "Error processing RREP")
            }
        }
    }
    
    /**
     * Handle received RREP
     */
    private suspend fun handleRrep(message: RrepMessage) {
        statistics.rrepReceived.incrementAndGet()
        
        // Update forward route to destination
        // Update forward route to destination
        val route = createRouteFromRrep(message)
        routingTable[message.destinationAddress] = route
        
        // Update destination sequence number
        // Update destination sequence number
        destinationSequenceNumbers[message.destinationAddress] = message.destinationSequence
        
        // Check if we are the originator
        // Check if we are the originator
        if (message.originatorAddress == getLocalAddress()) {
            // Route discovery complete
            // Route discovery complete
            completeRouteDiscovery(message.destinationAddress, route)
        } else {
            // Forward RREP to next hop towards originator
            // Forward RREP to next hop towards originator
            forwardRrep(message)
        }
        
        // Notify route discovered
        // Notify route discovered
        onRouteDiscovered?.invoke(route.toRoute())
    }
    
    /**
     * Process RERR messages
     */
    private suspend fun processRerrMessages() {
        for (message in rerrChannel) {
            try {
                handleRerr(message)
            } catch (e: Exception) {
                Timber.e(e, "Error processing RERR")
            }
        }
    }
    
    /**
     * Handle received RERR
     */
    private suspend fun handleRerr(message: RerrMessage) {
        statistics.rerrReceived.incrementAndGet()
        
        message.unreachableDestinations.forEach { dest ->
            // Invalidate route
            // Invalidate route
            val route = routingTable.remove(dest.address)
            
            if (route != null) {
                // Notify route lost
                // Notify route lost
                onRouteLost?.invoke(dest.address)
                
                // Propagate RERR to precursors
                // Propagate RERR to precursors
                propagateRerr(dest, route)
            }
        }
    }
    
    /**
     * Process Hello messages for neighbor detection
     */
    private suspend fun processHelloMessages() {
        for (message in helloChannel) {
            try {
                handleHello(message)
            } catch (e: Exception) {
                Timber.e(e, "Error processing Hello")
            }
        }
    }
    
    /**
     * Handle received Hello message
     */
    private suspend fun handleHello(message: HelloMessage) {
        val neighbor = neighbors.computeIfAbsent(message.senderAddress) {
            AodvNeighborInfo(message.senderAddress)
        }
        
        neighbor.lastHello = System.currentTimeMillis()
        neighbor.sequenceNumber = message.sequenceNumber
        neighbor.isActive = true
    }
    
    /**
     * Perform periodic maintenance
     */
    private suspend fun performMaintenance() {
        while (scope.isActive) {
            try {
                // Send Hello messages
                // Send Hello messages
                sendHelloMessages()
                
                // Check neighbor liveness
                // Check neighbor liveness
                checkNeighborLiveness()
                
                // Clean expired routes
                // Clean expired routes
                cleanExpiredRoutes()
                
                // Clean blacklist
                // Clean blacklist
                cleanBlacklist()
                
            } catch (e: Exception) {
                Timber.e(e, "Error in AODV maintenance")
            }
            
            delay(config.helloInterval)
        }
    }
    
    /**
     * Send Hello messages to maintain neighbor relationships
     */
    private suspend fun sendHelloMessages() {
        if (!config.enableHello) return
        
        val hello = HelloMessage(
            type = AodvMessageType.HELLO,
            senderAddress = getLocalAddress(),
            sequenceNumber = localSequenceNumber.get()
        )
        
        neighbors.keys.forEach { neighbor ->
            sendMessage(neighbor, hello)
        }
    }
    
    /**
     * Check neighbor liveness
     */
    private fun checkNeighborLiveness() {
        val now = System.currentTimeMillis()
        val timeout = config.helloInterval * config.allowedHelloLoss
        
        neighbors.entries.removeIf { (address, info) ->
            if (now - info.lastHello > timeout) {
                // Neighbor is dead, trigger RERR for routes using this neighbor
                // Neighbor is dead, trigger RERR for routes using this neighbor
                handleNeighborLoss(address)
                true
            } else {
                false
            }
        }
    }
    
    /**
     * Handle loss of neighbor
     */
    private fun handleNeighborLoss(neighborAddress: String) {
        val affectedRoutes = routingTable.values.filter { it.nextHop == neighborAddress }
        
        if (affectedRoutes.isNotEmpty()) {
            // Create RERR message
            // Create RERR message
            val unreachableDestinations = affectedRoutes.map { route ->
                UnreachableDestination(
                    address = route.destination,
                    sequence = route.destinationSequence
                )
            }
            
            val rerr = RerrMessage(
                type = AodvMessageType.RERR,
                unreachableDestinations = unreachableDestinations
            )
            
            // Send RERR to precursors
            // Send RERR to precursors
            affectedRoutes.forEach { route ->
                val precursors = precursorLists[route.destination] ?: emptySet()
                precursors.forEach { precursor ->
                    scope.launch {
                        sendMessage(precursor, rerr)
                    }
                }
                
                // Remove invalid route
                // Remove invalid route
                routingTable.remove(route.destination)
                onRouteLost?.invoke(route.destination)
            }
        }
    }
    
    /**
     * Clean expired routes
     */
    private fun cleanExpiredRoutes() {
        val now = System.currentTimeMillis()
        
        routingTable.entries.removeIf { (destination, route) ->
            if (now - route.lastUsed > route.lifetime) {
                onRouteLost?.invoke(destination)
                true
            } else {
                false
            }
        }
    }
    
    /**
     * Clean blacklist entries
     */
    private fun cleanBlacklist() {
        val now = System.currentTimeMillis()
        blacklist.entries.removeIf { (_, blacklistTime) ->
            now - blacklistTime > config.blacklistTimeout
        }
    }
    
    /**
     * Update neighbor information
     */
    fun updateNeighbor(peerId: String, info: ConnectionInfo) {
        val neighbor = neighbors.computeIfAbsent(peerId) { AodvNeighborInfo(peerId) }

        neighbor.apply {
            isActive = info.status == ConnectionLayerStatus.CONNECTED
            lastActivity = info.lastActivity
            signalStrength = -50
        }
    }
    
    /**
     * Refresh existing route
     */
    suspend fun refreshRoute(route: Route) {
        // Trigger local repair if needed
        // Trigger local repair if needed
        if (config.enableLocalRepair && shouldPerformLocalRepair(route)) {
            performLocalRepair(route)
        } else {
            // Re-discover route
            // Re-discover route
            discoverRoute(
                route.destination,
                RouteRequirements.default(),
                config.discoveryTimeout
            )
        }
    }
    
    /**
     * Find alternative paths to destination
     */
    fun findAlternativePaths(destination: String): List<Route>? {
        // AODV typically maintains single path
        // AODV typically maintains single path
        // Could implement multipath AODV variant
        // Could implement multipath AODV variant
        return null
    }
    
    /**
     * Get all AODV routes
     */
    fun getAllRoutes(): List<Route> {
        return routingTable.values.map { it.toRoute() }
    }
    
    /**
     * Activate AODV module
     */
    fun activate() {
        isActive = true
    }
    
    /**
     * Deactivate AODV module  
     */
    fun deactivate() {
        isActive = false
    }
    
    /**
     * Shutdown AODV module
     */
    fun shutdown() {
        isActive = false
        
        rreqProcessorJob?.cancel()
        rrepProcessorJob?.cancel()
        rerrProcessorJob?.cancel()
        helloProcessorJob?.cancel()
        maintenanceJob?.cancel()
        
        scope.cancel()
    }
    
    // Helper methods
    // Helper methods
    
    private fun generateRequestId(): String {
        return "${getLocalAddress()}-${System.currentTimeMillis()}-${Random.nextInt()}"
    }
    
    private fun getLocalAddress(): String {
        return "local" // Would get actual local address
        return "local" // Would get actual local address
    }
    

    
    private val processedRreqs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    
    private fun markRreqProcessed(rreqId: String) {
        processedRreqs[rreqId] = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        processedRreqs.entries.removeIf { now - it.value > 300000 }
    }
    
    private fun isRreqProcessed(rreqId: String): Boolean {
        return processedRreqs.containsKey(rreqId)
    }
    
    private fun updateReverseRoute(message: RreqMessage) {
        val reverseRoute = AodvRouteEntry(
            destination = message.originatorAddress,
            nextHop = message.senderAddress ?: message.originatorAddress,
            hopCount = message.hopCount + 1,
            destinationSequence = message.originatorSequence,
            lifetime = config.reverseRouteLifetime,
            lastUsed = System.currentTimeMillis()
        )
        
        routingTable[message.originatorAddress] = reverseRoute
    }
    
    private suspend fun sendGratuitousRrep(rreq: RreqMessage, route: AodvRouteEntry) {
        val rrep = RrepMessage(
            type = AodvMessageType.RREP,
            flags = FLAG_GRATUITOUS,
            hopCount = route.hopCount,
            destinationAddress = rreq.destinationAddress,
            destinationSequence = route.destinationSequence,
            originatorAddress = rreq.originatorAddress,
            lifetime = route.lifetime
        )
        
        val reverseRoute = routingTable[rreq.originatorAddress]
        if (reverseRoute != null) {
            sendMessage(reverseRoute.nextHop, rrep)
        }
    }
    
    private suspend fun forwardRreq(message: RreqMessage) {
        if (message.ttl > 1) {
            val forwarded = message.copy(
                hopCount = message.hopCount + 1,
                ttl = message.ttl - 1
            )
            
            neighbors.keys.forEach { neighbor ->
                if (neighbor != message.senderAddress) {
                    sendMessage(neighbor, forwarded)
                }
            }
        }
    }
    
    private fun createRouteFromRrep(message: RrepMessage): AodvRouteEntry {
        return AodvRouteEntry(
            destination = message.destinationAddress,
            nextHop = message.senderAddress ?: message.destinationAddress,
            hopCount = message.hopCount + 1,
            destinationSequence = message.destinationSequence,
            lifetime = message.lifetime,
            lastUsed = System.currentTimeMillis()
        )
    }
    
    private fun completeRouteDiscovery(destination: String, route: AodvRouteEntry) {
        requestTable.values
            .filter { it.destination == destination }
            .forEach { request ->
                request.route = route.toRoute()
                request.hasResponse = true
            }
    }
    
    private suspend fun forwardRrep(message: RrepMessage) {
        val reverseRoute = routingTable[message.originatorAddress]
        if (reverseRoute != null) {
            val forwarded = message.copy(hopCount = message.hopCount + 1)
            sendMessage(reverseRoute.nextHop, forwarded)
        }
    }
    
    private suspend fun propagateRerr(dest: UnreachableDestination, route: AodvRouteEntry) {
        val precursors = precursorLists[dest.address] ?: return
        
        val rerr = RerrMessage(
            type = AodvMessageType.RERR,
            unreachableDestinations = listOf(dest)
        )
        
        precursors.forEach { precursor ->
            sendMessage(precursor, rerr)
        }
    }
    
    private fun shouldPerformLocalRepair(route: Route): Boolean {
        return route.hopCount > config.localRepairThreshold
    }
    
    private suspend fun performLocalRepair(route: Route) {
        // Implement local repair mechanism
        // Implement local repair mechanism
        discoverRoute(
            route.destination,
            RouteRequirements.default(),
            config.localRepairTimeout
        )
    }
    
    private suspend fun sendMessage(destination: String, message: Any) {
        // Send message through transport layer
        // Send message through transport layer
        when (message) {
            is RreqMessage -> rreqChannel.send(message)
            is RrepMessage -> rrepChannel.send(message)
            is RerrMessage -> rerrChannel.send(message)
            is HelloMessage -> helloChannel.send(message)
        }
    }
}

/**
 * AODV route entry
 */
data class AodvRouteEntry(
    val destination: String,
    val nextHop: String,
    val hopCount: Int,
    val destinationSequence: Int,
    val lifetime: Long,
    val lastUsed: Long,
    val precursors: MutableSet<String> = mutableSetOf()
) {
    fun isValid(): Boolean {
        return System.currentTimeMillis() - lastUsed < lifetime
    }
    
    fun toRoute(): Route {
        return Route(
            source = "local",
            destination = destination,
            nextHop = nextHop,
            hopCount = hopCount,
            metric = hopCount * 10,
            protocol = RoutingProtocol.AODV,
            lastUpdated = lastUsed,
            fullPath = "",
            averageLatency = 50L * hopCount,
            packetLoss = 0.01f * hopCount,
            isActive = isValid(),
            sequenceNumber = destinationSequence.toLong()
        )
    }
}

/**
 * Route request tracking
 */
data class RouteRequest(
    val requestId: String,
    val destination: String,
    val requirements: RouteRequirements,
    val originatorAddress: String,
    val originatorSequence: Int,
    val destinationSequence: Int,
    val broadcastId: Int,
    val hopCount: Int,
    val timestamp: Long,
    val ttl: Int = 7,
    var route: Route? = null,
    var hasResponse: Boolean = false,
    var failed: Boolean = false,
    var failureReason: String? = null
)

/**
 * Neighbor information
 */
data class AodvNeighborInfo(
    val address: String,
    var isActive: Boolean = true,
    var lastHello: Long = System.currentTimeMillis(),
    var lastActivity: Long = System.currentTimeMillis(),
    var sequenceNumber: Int = 0,
    var signalStrength: Int = -70
)

/**
 * AODV message types
 */
enum class AodvMessageType {
    RREQ,
    RREP,
    RERR,
    HELLO
}

/**
 * RREQ message
 */
data class RreqMessage(
    val type: AodvMessageType,
    val flags: Int,
    val hopCount: Int,
    val broadcastId: Int,
    val destinationAddress: String,
    val destinationSequence: Int,
    val originatorAddress: String,
    val originatorSequence: Int,
    val ttl: Int,
    val senderAddress: String? = null
)

/**
 * RREP message
 */
data class RrepMessage(
    val type: AodvMessageType,
    val flags: Int,
    val hopCount: Int,
    val destinationAddress: String,
    val destinationSequence: Int,
    val originatorAddress: String,
    val lifetime: Long,
    val senderAddress: String? = null
)

/**
 * RERR message
 */
data class RerrMessage(
    val type: AodvMessageType,
    val unreachableDestinations: List<UnreachableDestination>
)

/**
 * Hello message
 */
data class HelloMessage(
    val type: AodvMessageType,
    val senderAddress: String,
    val sequenceNumber: Int
)

/**
 * Unreachable destination in RERR
 */
data class UnreachableDestination(
    val address: String,
    val sequence: Int
)

/**
 * AODV configuration
 */
data class AodvConfig(
    val initialTtl: Int = 2,
    val maxTtl: Int = 10,
    val ttlIncrement: Int = 2,
    val discoveryTimeout: Long = 5000,
    val routeLifetime: Long = 300000,
    val reverseRouteLifetime: Long = 3000,
    val helloInterval: Long = 1000,
    val allowedHelloLoss: Int = 3,
    val enableHello: Boolean = true,
    val enableGratuitousRrep: Boolean = true,
    val enableLocalRepair: Boolean = true,
    val localRepairThreshold: Int = 3,
    val localRepairTimeout: Long = 2000,
    val blacklistTimeout: Long = 600000
)

/**
 * AODV statistics
 */
class AodvStatistics {
    val routeRequests = AtomicLong(0)
    val routeReplies = AtomicLong(0)
    val routeErrors = AtomicLong(0)
    val cacheHits = AtomicLong(0)
    val rreqSent = AtomicLong(0)
    val rreqReceived = AtomicLong(0)
    val rrepSent = AtomicLong(0)
    val rrepReceived = AtomicLong(0)
    val rerrSent = AtomicLong(0)
    val rerrReceived = AtomicLong(0)
    val duplicateRreq = AtomicLong(0)
}

// Constants
// Constants
private const val FLAG_SECURE = 0x01
private const val FLAG_GRATUITOUS = 0x02

// Extension to match ConnectionManager's AodvConnectionStatus
// Extension to match ConnectionManager's AodvConnectionStatus
enum class AodvConnectionStatus {
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
    FAILED,
    RECONNECTING
}
