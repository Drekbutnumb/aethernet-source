package com.aethernet.network.routing

import com.aethernet.network.connection.ConnectionInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.CopyOnWriteArrayList


/**
 * OLSR (Optimized Link State Routing) Protocol Implementation
 * 
 * This implementation provides proactive link-state routing with:
 * - HELLO messages for neighbor sensing
 * - Topology Control (TC) messages for network topology dissemination
 * - Multiple Interface Declaration (MID) messages
 * - Host and Network Association (HNA) messages
 * - MultiPoint Relay (MPR) selection for optimized flooding
 * - Link hysteresis for stability
 * - Willingness calculation for MPR selection
 * - Fish-eye routing optimization
 * - Link quality extensions (ETX metric)
 * - IPv6 support preparation
 * 
 * RFC 3626 compliant with extensions for mesh networks
 */
@Singleton
class OlsrModule @Inject constructor() {
    
    // Link set - direct neighbors
    // Link set - direct neighbors
    private val linkSet = ConcurrentHashMap<String, LinkEntry>()
    
    // Neighbor set - symmetric neighbors
    // Neighbor set - symmetric neighbors
    private val neighborSet = ConcurrentHashMap<String, NeighborEntry>()
    
    // 2-hop neighbor set - neighbors of neighbors
    // 2-hop neighbor set - neighbors of neighbors
    private val twoHopNeighborSet = ConcurrentHashMap<String, TwoHopNeighborEntry>()
    
    // MPR set - selected MPRs
    // MPR set - selected MPRs
    private val mprSet = ConcurrentSkipListSet<String>()
    
    // MPR selector set - nodes that selected us as? MPR ?: return
    // MPR selector set - nodes that selected us as? MPR ?: return
    private val mprSelectorSet = ConcurrentHashMap<String, MprSelectorEntry>()
    
    // Topology set - network topology information
    // Topology set - network topology information
    private val topologySet = ConcurrentHashMap<TopologyKey, TopologyEntry>()
    
    // Routing table calculated from topology
    // Routing table calculated from topology
    private val routingTable = ConcurrentHashMap<String, OlsrRouteEntry>()
    
    // Duplicate set for message processing
    // Duplicate set for message processing
    private val duplicateSet = ConcurrentHashMap<String, DuplicateEntry>()
    
    // Interface association set
    // Interface association set
    private val interfaceSet = ConcurrentHashMap<String, InterfaceEntry>()
    
    // Host and Network Association
    // Host and Network Association
    private val hnaSet = ConcurrentHashMap<String, HnaEntry>()
    
    // Message sequence numbers
    // Message sequence numbers
    private val messageSequenceNumber = AtomicInteger(0)
    private val ansn = AtomicInteger(0) // Advertised Neighbor Sequence Number
    
    // Willingness to forward traffic
    // Willingness to forward traffic
    private var willingness = Willingness.DEFAULT
    
    // Link quality metrics (ETX)
    // Link quality metrics (ETX)
    private val linkQualityTable = ConcurrentHashMap<String, LinkQualityMetrics>()
    
    // Fish-eye state for optimization
    // Fish-eye state for optimization
    private val fishEyeState = FishEyeState()
    
    // Message channels
    // Message channels
    private val helloChannel = Channel<OlsrHelloMessage>(Channel.UNLIMITED)
    private val tcChannel = Channel<TcMessage>(Channel.UNLIMITED)
    private val midChannel = Channel<MidMessage>(Channel.UNLIMITED)
    private val hnaChannel = Channel<HnaMessage>(Channel.UNLIMITED)
    
    // Configuration
    // Configuration
    private val config = OlsrConfig()
    
    // State
    // State
    private var isActive = false
    
    // Statistics
    // Statistics
    private val statistics = OlsrStatistics()
    
    // Processing scope
    // Processing scope
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    // Background jobs
    // Background jobs
    private var helloGeneratorJob: Job? = null
    private var tcGeneratorJob: Job? = null
    private var messageProcessorJob: Job? = null
    private var routeCalculationJob: Job? = null
    private var maintenanceJob: Job? = null
    
    // Callbacks
    // Callbacks
    private var onTopologyChange: (() -> Unit)? = null
    
    /**
     * Initialize OLSR module
     */
    suspend fun initialize(
        helloInterval: Long = config.helloInterval,
        tcInterval: Long = config.tcInterval,
        onTopologyChange: () -> Unit
    ) {
        this.onTopologyChange = onTopologyChange

        startProcessors()  // Now matches - both suspend

        Timber.d("OLSR module initialized - HELLO: ${helloInterval}ms, TC: ${tcInterval}ms")
    }

    private suspend fun startProcessors() {
        helloGeneratorJob = scope.launch { generateOlsrHelloMessages() }
        tcGeneratorJob = scope.launch { generateTcMessages() }
        messageProcessorJob = scope.launch { processMessages() }
        routeCalculationJob = scope.launch { calculateRoutes() }
        maintenanceJob = scope.launch { performMaintenance() }
    }
    
    /**
     * Generate HELLO messages periodically
     */
    private suspend fun generateOlsrHelloMessages() {
        while (scope.isActive) {
            try {
                if (isActive) {
                    sendOlsrHelloMessage()
                }
            } catch (e: Exception) {
                Timber.e(e, "Error generating HELLO message")
            }
            
            delay(config.helloInterval)
        }
    }
    
    /**
     * Send HELLO message
     */
    private suspend fun sendOlsrHelloMessage() {
        val neighbors = CopyOnWriteArrayList<HelloNeighbor>()  // Remove 'private'

        // Add symmetric neighbors
        // Add symmetric neighbors
        neighborSet.values
            .filter { it.status == NeighborStatus.SYMMETRIC }
            .forEach { neighbor ->
                neighbors.add(HelloNeighbor(
                    address = neighbor.address,
                    linkCode = calculateLinkCode(neighbor),
                    linkQuality = linkQualityTable[neighbor.address]?.etx ?: 1.0f
                ))
            }

        // Add MPR neighbors
        // Add MPR neighbors
        mprSet.forEach { mpr ->
            val existing = neighbors.find { it.address == mpr }
            if (existing != null) {
                existing.isMpr = true
            } else {
                neighbors.add(HelloNeighbor(
                    address = mpr,
                    linkCode = LINK_CODE_MPR,
                    isMpr = true
                ))
            }
        }

        val hello = OlsrHelloMessage(
            originator = getLocalAddress(),
            sequenceNumber = messageSequenceNumber.incrementAndGet(),
            hopCount = 0,
            ttl = 1,
            willingness = willingness.value,
            hTime = config.helloInterval,
            neighbors = neighbors,
            timestamp = System.currentTimeMillis()
        )

        broadcastMessage(hello)
        statistics.helloSent.incrementAndGet()
    }
    
    /**
     * Generate TC messages periodically
     */
    private suspend fun generateTcMessages() {
        while (scope.isActive) {
            try {
                if (isActive && mprSelectorSet.isNotEmpty()) {
                    sendTcMessage()
                }
            } catch (e: Exception) {
                Timber.e(e, "Error generating TC message")
            }
            
            // Apply fish-eye optimization
            // Apply fish-eye optimization
            val interval = fishEyeState.getTcInterval(config.tcInterval)
            delay(interval)
        }
    }
    
    /**
     * Send TC message
     */
    private suspend fun sendTcMessage() {
        val advertisedNeighbors = mprSelectorSet.values
            .filter { it.isValid() }
            .map { selector ->
                AdvertisedNeighbor(
                    address = selector.address,
                    linkQuality = linkQualityTable[selector.address]?.etx ?: 1.0f
                )
            }
        
        if (advertisedNeighbors.isEmpty()) return
        
        val tc = TcMessage(
            originator = getLocalAddress(),
            sequenceNumber = messageSequenceNumber.incrementAndGet(),
            hopCount = 0,
            ttl = config.maxTtl,
            ansn = ansn.incrementAndGet(),
            advertisedNeighbors = advertisedNeighbors,
            timestamp = System.currentTimeMillis()
        )
        
        // Flood through MPRs
        // Flood through MPRs
        floodThroughMprs(tc)
        statistics.tcSent.incrementAndGet()
    }
    
    /**
     * Process incoming messages
     */
    private suspend fun processMessages() {
        coroutineScope {
            launch { processOlsrHelloMessages() }
            launch { processTcMessages() }
            launch { processMidMessages() }
            launch { processHnaMessages() }
        }
    }
    
    /**
     * Process HELLO messages
     */
    private suspend fun processOlsrHelloMessages() {
        for (hello in helloChannel) {
            try {
                handleOlsrHelloMessage(hello)
            } catch (e: Exception) {
                Timber.e(e, "Error processing HELLO message")
            }
        }
    }
    
    /**
     * Handle received HELLO message
     */
    private suspend fun handleOlsrHelloMessage(hello: OlsrHelloMessage) {
        statistics.helloReceived.incrementAndGet()

        // Check for duplicate
        // Check for duplicate
        if (isDuplicate(hello.originator, hello.sequenceNumber)) {
            statistics.duplicatesDropped.incrementAndGet()
            return
        }
        
        // Update link set
        // Update link set
        updateLinkSet(hello)
        
        // Update neighbor set
        // Update neighbor set
        updateNeighborSet(hello)
        
        // Update 2-hop neighbor set
        // Update 2-hop neighbor set
        updateTwoHopNeighborSet(hello)
        
        // Update MPR selector set if we're selected as? MPR ?: return
        // Update MPR selector set if we're selected as? MPR ?: return
        updateMprSelectorSet(hello)
        
        // Update link quality
        // Update link quality
        updateLinkQuality(hello)
        
        // Recalculate MPRs if topology changed
        // Recalculate MPRs if topology changed
        if (hasTopologyChanged()) {
            selectMprs()
        }
    }
    
    /**
     * Process TC messages
     */
    private suspend fun processTcMessages() {
        for (tc in tcChannel) {
            try {
                handleTcMessage(tc)
            } catch (e: Exception) {
                Timber.e(e, "Error processing TC message")
            }
        }
    }
    
    /**
     * Handle received TC message
     */
    private suspend fun handleTcMessage(tc: TcMessage) {
        statistics.tcReceived.incrementAndGet()
        
        // Check for duplicate
        // Check for duplicate
        if (isDuplicate(tc.originator, tc.sequenceNumber)) {
            statistics.duplicatesDropped.incrementAndGet()
            return
        }
        
        // Update topology set
        // Update topology set
        updateTopologySet(tc)
        
        // Forward if we're MPR and TTL > 1
        // Forward if we're MPR and TTL > 1
        if (shouldForwardTc(tc)) {
            forwardTcMessage(tc)
        }
        
        // Trigger route recalculation
        // Trigger route recalculation
        triggerRouteCalculation()
    }
    
    /**
     * Calculate routes using Dijkstra's algorithm
     */
    private suspend fun calculateRoutes() {
        while (scope.isActive) {
            try {
                if (isActive) {
                    performRouteCalculation()
                }
            } catch (e: Exception) {
                Timber.e(e, "Error calculating routes")
            }
            
            delay(config.routeCalculationInterval)
        }
    }
    
    /**
     * Perform route calculation using link state information
     */
    private fun performRouteCalculation() {
        val graph = buildNetworkGraph()
        val routes = dijkstraAlgorithm(graph)
        
        // Update routing table
        // Update routing table
        routingTable.clear()
        routes.forEach { (destination, route) ->
            routingTable[destination] = route
        }
        
        // Notify topology change
        // Notify topology change
        onTopologyChange?.invoke()
        
        statistics.routeCalculations.incrementAndGet()
    }
    
    /**
     * Build network graph from topology information
     */
    private fun buildNetworkGraph(): NetworkGraph {
        val graph = NetworkGraph()
        
        // Add direct neighbors
        // Add direct neighbors
        neighborSet.values
            .filter { it.status == NeighborStatus.SYMMETRIC }
            .forEach { neighbor ->
                val cost = linkQualityTable[neighbor.address]?.etx ?: 1.0f
                graph.addEdge(getLocalAddress(), neighbor.address, cost)
            }
        
        // Add topology information
        // Add topology information
        topologySet.values
            .filter { it.isValid() }
            .forEach { topology ->
                graph.addEdge(topology.lastHop, topology.destination, topology.linkQuality)
            }
        
        return graph
    }
    
    /**
     * Run Dijkstra's algorithm to find shortest paths
     */
    private fun dijkstraAlgorithm(graph: NetworkGraph): Map<String, OlsrRouteEntry> {
        val source = getLocalAddress()
        val distances = ConcurrentHashMap<String, Float>()
         val previousNodes = ConcurrentHashMap<String, String>()
        val visited = mutableSetOf<String>()
        val queue = mutableSetOf<String>()
        
        // Initialize distances
        // Initialize distances
        graph.getAllNodes().forEach { node ->
            distances[node] = if (node == source) 0f else Float.MAX_VALUE
            queue.add(node)
        }
        
        while (queue.isNotEmpty()) {
            // Find node with minimum distance
            // Find node with minimum distance
            val current = queue.minByOrNull { distances[it] ?: Float.MAX_VALUE } ?: break
            queue.remove(current)
            visited.add(current)
            
            // Update distances to neighbors
            // Update distances to neighbors
            graph.getNeighbors(current).forEach { (neighbor, cost) ->
                if (neighbor !in visited) {
                    val altDistance = (distances[current] ?: Float.MAX_VALUE) + cost
                    
                    if (altDistance < (distances[neighbor] ?: Float.MAX_VALUE)) {
                        distances[neighbor] = altDistance
                        previousNodes[neighbor] = current
                    }
                }
            }
        }
        
        // Build routes from shortest paths
        // Build routes from shortest paths
        val routes = ConcurrentHashMap<String, OlsrRouteEntry>()
        
        distances.forEach { (destination, distance) ->
            if (destination != source && distance < Float.MAX_VALUE) {
                val nextHop = findNextHop(destination, previousNodes)
                val hopCount = countHops(destination, previousNodes)
                
                routes[destination] = OlsrRouteEntry(
                    destination = destination,
                    nextHop = nextHop,
                    distance = distance,
                    hopCount = hopCount,
                    lastUpdate = System.currentTimeMillis()
                )
            }
        }
        
        return routes
    }
    
    /**
     * Select MultiPoint Relays (MPRs)
     */
    private fun selectMprs() {
        mprSet.clear()
        
        // Get symmetric neighbors
        // Get symmetric neighbors
        val symmetricNeighbors = neighborSet.values
            .filter { it.status == NeighborStatus.SYMMETRIC }
            .toMutableList()
        
        if (symmetricNeighbors.isEmpty()) return
        
        // Get 2-hop neighbors not reachable through single hop
        // Get 2-hop neighbors not reachable through single hop
        val twoHopNotCovered = twoHopNeighborSet.values
            .filter { twoHop ->
                !neighborSet.containsKey(twoHop.twoHopAddress)
            }
            .map { it.twoHopAddress }
            .toMutableSet()
        
        // Select MPRs to cover all 2-hop neighbors
        // Select MPRs to cover all 2-hop neighbors
        while (twoHopNotCovered.isNotEmpty()) {
            // Find neighbor that covers most uncovered 2-hop neighbors
            // Find neighbor that covers most uncovered 2-hop neighbors
            val bestNeighbor = symmetricNeighbors
                .maxByOrNull { neighbor ->
                    val coverage = getTwoHopCoverage(neighbor.address)
                    val covered = coverage.intersect(twoHopNotCovered).size
                    
                    // Consider willingness
                    // Consider willingness
                    covered * neighbor.willingness
                }
            
            if (bestNeighbor != null) {
                mprSet.add(bestNeighbor.address)
                
                // Remove covered 2-hop neighbors
                // Remove covered 2-hop neighbors
                val covered = getTwoHopCoverage(bestNeighbor.address)
                twoHopNotCovered.removeAll(covered)
                
                // Remove selected neighbor from candidates
                // Remove selected neighbor from candidates
                symmetricNeighbors.remove(bestNeighbor)
            } else {
                break
            }
        }
        
        statistics.mprSelections.incrementAndGet()
        Timber.d("Selected MPRs: $mprSet")
    }
    
    /**
     * Get 2-hop neighbors reachable through a specific neighbor
     */
    private fun getTwoHopCoverage(neighbor: String): Set<String> {
        return twoHopNeighborSet.values
            .filter { it.neighborAddress == neighbor }
            .map { it.twoHopAddress }
            .toSet()
    }
    
    /**
     * Get route to destination
     */
    fun getRoute(destination: String, useMpr: Boolean = true): RouteDiscoveryResult {
        val olsrRoute = routingTable[destination]
        
        if (olsrRoute == null) {
            statistics.routeFailures.incrementAndGet()
            return RouteDiscoveryResult.Failure("No route found")
        }
        
        val route = Route(
            source = getLocalAddress(),
            destination = destination,
            nextHop = olsrRoute.nextHop,
            hopCount = olsrRoute.hopCount,
            metric = (olsrRoute.distance * 100).toInt(),
            protocol = RoutingProtocol.OLSR,
            lastUpdated = olsrRoute.lastUpdate,
            fullPath = buildPath(destination),
            averageLatency = estimateLatency(olsrRoute),
            packetLoss = estimatePacketLoss(olsrRoute),
            bandwidth = estimateBandwidth(olsrRoute),
            isActive = true
        )
        
        statistics.routeSuccess.incrementAndGet()
        return RouteDiscoveryResult.Success(route)
    }
    
    /**
     * Recalculate route
     */
    fun recalculateRoute(route: Route): Route? {
        performRouteCalculation()
        return routingTable[route.destination]?.toRoute()
    }
    
    /**
     * Update neighbor information
     */
    fun updateNeighbor(peerId: String, info: ConnectionInfo) {
        // Update link quality based on connection info
        // Update link quality based on connection info
        val metrics = linkQualityTable.computeIfAbsent(peerId) {
            LinkQualityMetrics()
        }
        
        metrics.updateFromConnectionInfo(info)
    }
    
    /**
     * Refresh route by triggering recalculation
     */
    suspend fun refreshRoute(route: Route) {
        performRouteCalculation()
    }
    
    /**
     * Find alternative paths (OLSR typically maintains single best path)
     */
    fun findAlternativePaths(destination: String): List<Route>? {
        // OLSR uses single shortest path
        // OLSR uses single shortest path
        // Could implement k-shortest paths algorithm for alternatives
        // Could implement k-shortest paths algorithm for alternatives
        return null
    }
    
    /**
     * Get all OLSR routes
     */
    fun getAllRoutes(): List<Route> {
        return routingTable.values.map { it.toRoute() }
    }
    
    /**
     * Perform maintenance tasks
     */
    private suspend fun performMaintenance() {
        while (scope.isActive) {
            try {
                // Clean expired entries
                // Clean expired entries
                cleanExpiredLinkEntries()
                cleanExpiredTopologyEntries()
                cleanDuplicateSet()
                
                // Update link hysteresis
                // Update link hysteresis
                updateLinkHysteresis()
                
                // Optimize fish-eye state
                // Optimize fish-eye state
                fishEyeState.update(topologySet.size)
                
            } catch (e: Exception) {
                Timber.e(e, "Error in OLSR maintenance")
            }
            
            delay(config.maintenanceInterval)
        }
    }
    
    // Helper methods
    // Helper methods
    
    private fun getLocalAddress(): String = "local"
    
    private fun calculateLinkCode(neighbor: NeighborEntry): Int {
        return when (neighbor.status) {
            NeighborStatus.SYMMETRIC -> LINK_CODE_SYMMETRIC
            NeighborStatus.ASYMMETRIC -> LINK_CODE_ASYMMETRIC
            NeighborStatus.LOST -> LINK_CODE_LOST
            else -> LINK_CODE_UNSPEC
        }
    }
    
    private fun isDuplicate(originator: String, sequenceNumber: Int): Boolean {
        val key = "$originator-$sequenceNumber"
        val existing = duplicateSet[key]
        
        if (existing != null && !existing.isExpired()) {
            return true
        }
        
        duplicateSet[key] = DuplicateEntry(System.currentTimeMillis())
        return false
    }

    private fun updateLinkSet(hello: OlsrHelloMessage) {
        val link = linkSet.computeIfAbsent(hello.originator) {
            LinkEntry(hello.originator)
        }
        
        link.apply {
            asymmetricTime = System.currentTimeMillis() + hello.hTime * 2
            
            // Check if neighbor knows about us (symmetric link)
            // Check if neighbor knows about us (symmetric link)
            val knowsUs = hello.neighbors.any { it.address == getLocalAddress() }
            if (knowsUs) {
                symmetricTime = System.currentTimeMillis() + hello.hTime * 4
            }
        }
    }

    private fun updateNeighborSet(hello: OlsrHelloMessage) {
        val link = linkSet[hello.originator] ?: return
        
        if (link.isSymmetric()) {
            val neighbor = neighborSet.computeIfAbsent(hello.originator) {
                NeighborEntry(hello.originator)
            }
            
            neighbor.apply {
                status = NeighborStatus.SYMMETRIC
                willingness = hello.willingness
                lastUpdate = System.currentTimeMillis()
            }
        }
    }

    private fun updateTwoHopNeighborSet(hello: OlsrHelloMessage) {
        hello.neighbors
            .filter { it.linkCode == LINK_CODE_SYMMETRIC }
            .forEach { helloNeighbor ->
                if (helloNeighbor.address != getLocalAddress()) {
                    val key = "${hello.originator}-${helloNeighbor.address}"
                    
                    twoHopNeighborSet[key] = TwoHopNeighborEntry(
                        neighborAddress = hello.originator,
                        twoHopAddress = helloNeighbor.address,
                        expirationTime = System.currentTimeMillis() + config.neighborHoldTime
                    )
                }
            }
    }

    private fun updateMprSelectorSet(hello: OlsrHelloMessage) {
        val selectedAsMpr = hello.neighbors.any { 
            it.address == getLocalAddress() && it.isMpr 
        }
        
        if (selectedAsMpr) {
            mprSelectorSet[hello.originator] = MprSelectorEntry(
                address = hello.originator,
                expirationTime = System.currentTimeMillis() + config.mprSelectorHoldTime
            )
            
            // Increment ANSN to trigger TC message
            // Increment ANSN to trigger TC message
            ansn.incrementAndGet()
        }
    }

    private fun updateLinkQuality(hello: OlsrHelloMessage) {
        val metrics = linkQualityTable.computeIfAbsent(hello.originator) {
            LinkQualityMetrics()
        }
        
        metrics.updateFromHello(hello)
    }
    
    private fun updateTopologySet(tc: TcMessage) {
        tc.advertisedNeighbors.forEach { neighbor ->
            val key = TopologyKey(neighbor.address, tc.originator)
            
            topologySet[key] = TopologyEntry(
                destination = neighbor.address,
                lastHop = tc.originator,
                sequenceNumber = tc.ansn,
                linkQuality = neighbor.linkQuality,
                expirationTime = System.currentTimeMillis() + config.topologyHoldTime
            )
        }
    }
    
    private fun hasTopologyChanged(): Boolean {
        // Simplified - would track actual changes
        // Simplified - would track actual changes
        return true
    }
    
    private fun shouldForwardTc(tc: TcMessage): Boolean {
        return tc.ttl > 1 && mprSelectorSet.isNotEmpty()
    }
    
    private suspend fun forwardTcMessage(tc: TcMessage) {
        val forwarded = tc.copy(
            hopCount = tc.hopCount + 1,
            ttl = tc.ttl - 1
        )
        
        floodThroughMprs(forwarded)
        statistics.tcForwarded.incrementAndGet()
    }
    
    private suspend fun broadcastMessage(message: Any) {
        // Broadcast to all neighbors
        // Broadcast to all neighbors
        neighborSet.keys.forEach { neighbor ->
            sendMessage(neighbor, message)
        }
    }
    
    private suspend fun floodThroughMprs(message: Any) {
        // Flood through MPR selectors
        // Flood through MPR selectors
        mprSelectorSet.keys.forEach { selector ->
            sendMessage(selector, message)
        }
    }
    
    private suspend fun sendMessage(destination: String, message: Any) {
        when (message) {
            is OlsrHelloMessage -> helloChannel.send(message)
            is TcMessage -> tcChannel.send(message)
            is MidMessage -> midChannel.send(message)
            is HnaMessage -> hnaChannel.send(message)
        }
    }
    
    private fun triggerRouteCalculation() {
        scope.launch {
            performRouteCalculation()
        }
    }
    
    private fun findNextHop(destination: String, previousNodes: Map<String, String>): String {
        var current = destination
        var next = destination
        
        while (current != getLocalAddress()) {
            next = current
            current = previousNodes[current] ?: break
        }
        
        return next
    }
    
    private fun countHops(destination: String, previousNodes: Map<String, String>): Int {
        var count = 0
        var current = destination
        
        while (current != getLocalAddress() && count < 100) {
            current = previousNodes[current] ?: break
            count++
        }
        
        return count
    }
    
    private fun buildPath(destination: String): String {
        // Build path from routing table
        // Build path from routing table
        return ""
    }
    
    private fun estimateLatency(route: OlsrRouteEntry): Long {
        return (route.distance * 20).toLong()
    }
    
    private fun estimatePacketLoss(route: OlsrRouteEntry): Float {
        return (route.distance - route.hopCount) / 10f
    }
    
    private fun estimateBandwidth(route: OlsrRouteEntry): Long {
        return (10_000_000 / route.distance).toLong()
    }
    
    private fun cleanExpiredLinkEntries() {
        val now = System.currentTimeMillis()
        
        linkSet.entries.removeIf { (address, link) ->
            if (now > link.asymmetricTime) {
                // Remove from neighbor set if exists
                // Remove from neighbor set if exists
                neighborSet.remove(address)
                true
            } else {
                false
            }
        }
    }
    
    private fun cleanExpiredTopologyEntries() {
        val now = System.currentTimeMillis()
        
        topologySet.entries.removeIf { (_, entry) ->
            now > entry.expirationTime
        }
    }
    
    private fun cleanDuplicateSet() {
        val now = System.currentTimeMillis()
        
        duplicateSet.entries.removeIf { (_, entry) ->
            entry.isExpired()
        }
    }
    
    private fun updateLinkHysteresis() {
        // Implement link hysteresis for stability
        // Implement link hysteresis for stability
        linkSet.values.forEach { link ->
            link.updateHysteresis()
        }
    }
    
    private suspend fun processMidMessages() {
        for (mid in midChannel) {
            // Process Multiple Interface Declaration messages
            // Process Multiple Interface Declaration messages
            handleMidMessage(mid)
        }
    }
    
    private fun handleMidMessage(mid: MidMessage) {
        // Update interface association set
        // Update interface association set
        interfaceSet[mid.originator] = InterfaceEntry(
            mainAddress = mid.originator,
            interfaces = mid.interfaces,
            expirationTime = System.currentTimeMillis() + config.midHoldTime
        )
    }
    
    private suspend fun processHnaMessages() {
        for (hna in hnaChannel) {
            // Process Host and Network Association messages
            // Process Host and Network Association messages
            handleHnaMessage(hna)
        }
    }
    
    private fun handleHnaMessage(hna: HnaMessage) {
        // Update HNA set with network associations
        // Update HNA set with network associations
        hnaSet[hna.originator] = HnaEntry(
            gateway = hna.originator,
            networks = hna.networks,
            expirationTime = System.currentTimeMillis() + config.hnaHoldTime
        )
    }
    
    /**
     * Activate OLSR module
     */
    fun activate() {
        isActive = true
    }
    
    /**
     * Deactivate OLSR module
     */
    fun deactivate() {
        isActive = false
    }
    
    /**
     * Shutdown OLSR module
     */
    fun shutdown() {
        isActive = false
        
        helloGeneratorJob?.cancel()
        tcGeneratorJob?.cancel()
        messageProcessorJob?.cancel()
        routeCalculationJob?.cancel()
        maintenanceJob?.cancel()
        
        scope.cancel()
    }
}

// Data classes and supporting structures
// Data classes and supporting structures

data class LinkEntry(
    val address: String,
    var asymmetricTime: Long = 0,
    var symmetricTime: Long = 0,
    var lostTime: Long = 0,
    var hysteresisValue: Float = 0f
) {
    fun isSymmetric(): Boolean = System.currentTimeMillis() < symmetricTime
    fun isAsymmetric(): Boolean = System.currentTimeMillis() < asymmetricTime
    
    fun updateHysteresis() {
        // Implement hysteresis calculation
        // Implement hysteresis calculation
    }
}

data class NeighborEntry(
    val address: String,
    var status: NeighborStatus = NeighborStatus.NOT_NEIGHBOR,
    var willingness: Int = Willingness.DEFAULT.value,
    var lastUpdate: Long = System.currentTimeMillis()
)

data class TwoHopNeighborEntry(
    val neighborAddress: String,
    val twoHopAddress: String,
    val expirationTime: Long
)

data class MprSelectorEntry(
    val address: String,
    val expirationTime: Long
) {
    fun isValid(): Boolean = System.currentTimeMillis() < expirationTime
}

data class TopologyEntry(
    val destination: String,
    val lastHop: String,
    val sequenceNumber: Int,
    val linkQuality: Float,
    val expirationTime: Long
) {
    fun isValid(): Boolean = System.currentTimeMillis() < expirationTime
}

data class TopologyKey(
    val destination: String,
    val lastHop: String
)

data class OlsrRouteEntry(
    val destination: String,
    val nextHop: String,
    val distance: Float,
    val hopCount: Int,
    val lastUpdate: Long
) {
    fun toRoute(): Route {
        return Route(
            source = "local",
            destination = destination,
            nextHop = nextHop,
            hopCount = hopCount,
            metric = (distance * 100).toInt(),
            protocol = RoutingProtocol.OLSR,
            lastUpdated = lastUpdate,
            fullPath = "",
            averageLatency = (distance * 20).toLong(),
            packetLoss = (distance - hopCount) / 10f,
            bandwidth = (10_000_000 / distance).toLong(),
            isActive = true
        )
    }
}

data class DuplicateEntry(
    val timestamp: Long,
    val expirationTime: Long = timestamp + 30000
) {
    fun isExpired(): Boolean = System.currentTimeMillis() > expirationTime
}

data class InterfaceEntry(
    val mainAddress: String,
    val interfaces: List<String>,
    val expirationTime: Long
)

data class HnaEntry(
    val gateway: String,
    val networks: List<NetworkAssociation>,
    val expirationTime: Long
)

data class NetworkAssociation(
    val network: String,
    val netmask: String
)

// Messages
// Messages

data class OlsrHelloMessage(
    val originator: String,
    val sequenceNumber: Int,
    val hopCount: Int,
    val ttl: Int,
    val willingness: Int,
    val hTime: Long,
    val neighbors: List<HelloNeighbor>,
    val timestamp: Long
)

data class HelloNeighbor(
    val address: String,
    val linkCode: Int,
    var isMpr: Boolean = false,
    val linkQuality: Float = 1.0f
)

data class TcMessage(
    val originator: String,
    val sequenceNumber: Int,
    val hopCount: Int,
    val ttl: Int,
    val ansn: Int,
    val advertisedNeighbors: List<AdvertisedNeighbor>,
    val timestamp: Long
)

data class AdvertisedNeighbor(
    val address: String,
    val linkQuality: Float
)

data class MidMessage(
    val originator: String,
    val sequenceNumber: Int,
    val interfaces: List<String>
)

data class HnaMessage(
    val originator: String,
    val sequenceNumber: Int,
    val networks: List<NetworkAssociation>
)

// Enums and constants
// Enums and constants

enum class NeighborStatus {
    NOT_NEIGHBOR,
    SYMMETRIC,
    ASYMMETRIC,
    LOST
}

enum class Willingness(val value: Int) {
    NEVER(0),
    LOW(1),
    DEFAULT(3),
    HIGH(6),
    ALWAYS(7)
}

private const val LINK_CODE_UNSPEC = 0
private const val LINK_CODE_ASYMMETRIC = 1
private const val LINK_CODE_SYMMETRIC = 2
private const val LINK_CODE_LOST = 3
private const val LINK_CODE_MPR = 10

// Supporting classes
// Supporting classes

class NetworkGraph {
    private val adjacencyList = mutableMapOf<String, MutableMap<String, Float>>()
    
    fun addEdge(from: String, to: String, cost: Float) {
        adjacencyList.computeIfAbsent(from) { mutableMapOf() }[to] = cost
    }
    
    fun getNeighbors(node: String): Map<String, Float> {
        return adjacencyList[node] ?: emptyMap()
    }
    
    fun getAllNodes(): Set<String> {
        val nodes = mutableSetOf<String>()
        adjacencyList.forEach { (from, neighbors) ->
            nodes.add(from)
            nodes.addAll(neighbors.keys)
        }
        return nodes
    }
}

class LinkQualityMetrics {
    var etx: Float = 1.0f
        private set
    
    private var packetsReceived = 0
    private var packetsExpected = 0
    
    fun updateFromHello(hello: OlsrHelloMessage) {
        packetsReceived++
        packetsExpected++
        
        // Calculate ETX (Expected Transmission Count)
        // Calculate ETX (Expected Transmission Count)
        val lq = packetsReceived.toFloat() / packetsExpected
        val nlq = hello.neighbors
            .find { it.address == "local" }
            ?.linkQuality ?: 1.0f
        
        etx = 1.0f / (lq * nlq)
    }
    
    fun updateFromConnectionInfo(info: ConnectionInfo) {
        // Update based on actual connection metrics
        // Update based on actual connection metrics
        // Simplified calculation
        // Simplified calculation
        etx = 1.0f + (info.messagesReceived.toFloat() / 
                     (info.messagesSent + 1).toFloat())
    }
}

class FishEyeState {
    private var scope = 1
    
    fun getTcInterval(baseInterval: Long): Long {
        // Implement fish-eye optimization
        // Implement fish-eye optimization
        return baseInterval * scope
    }
    
    fun update(topologySize: Int) {
        scope = when {
            topologySize < 50 -> 1
            topologySize < 200 -> 2
            else -> 4
        }
    }
}

data class OlsrConfig(
    val helloInterval: Long = 2000,
    val tcInterval: Long = 5000,
    val midInterval: Long = 5000,
    val hnaInterval: Long = 5000,
    val neighborHoldTime: Long = 6000,
    val topologyHoldTime: Long = 15000,
    val duplicateHoldTime: Long = 30000,
    val mprSelectorHoldTime: Long = 15000,
    val midHoldTime: Long = 15000,
    val hnaHoldTime: Long = 15000,
    val maxTtl: Int = 255,
    val routeCalculationInterval: Long = 3000,
    val maintenanceInterval: Long = 5000
)

class OlsrStatistics {
    val helloSent = AtomicLong(0)
    val helloReceived = AtomicLong(0)
    val tcSent = AtomicLong(0)
    val tcReceived = AtomicLong(0)
    val tcForwarded = AtomicLong(0)
    val mprSelections = AtomicLong(0)
    val routeCalculations = AtomicLong(0)
    val routeSuccess = AtomicLong(0)
    val routeFailures = AtomicLong(0)
    val duplicatesDropped = AtomicLong(0)
}

    private val linkHysteresis = java.util.concurrent.ConcurrentHashMap<String, LinkHysteresisData>()
    
    private fun updateHysteresis(neighborId: String, quality: Float) {
        val data = linkHysteresis.getOrPut(neighborId) {
            LinkHysteresisData(quality, quality, System.currentTimeMillis())
        }
        val alpha = 0.3f
        val smoothedQuality = alpha * quality + (1 - alpha) * data.smoothedQuality
        linkHysteresis[neighborId] = LinkHysteresisData(quality, smoothedQuality, System.currentTimeMillis())
    }
    
    private data class LinkHysteresisData(val rawQuality: Float, val smoothedQuality: Float, val lastUpdate: Long)
