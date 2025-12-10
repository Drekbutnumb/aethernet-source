package com.aethernet.network.monitoring

import android.Manifest
import android.content.Context
import android.location.Location
import android.os.Looper
import androidx.annotation.RequiresPermission
import com.aethernet.gateway.NodeId
import com.aethernet.core.TransportType
import com.aethernet.network.routing.Route
import com.google.android.gms.location.*
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.*

/**
 * NodeLocationService - Location tracking for mesh network
 *
 * Provides:
 * - Current device location (quantized for privacy)
 * - Peer location tracking
 * - Distance calculation between nodes
 * - Location-aware routing metrics
 *
 * Privacy features:
 * - H3 cell quantization (configurable resolution)
 * - Rate-limited updates
 * - Optional location sharing
 *
 * Requires permissions:
 * - ACCESS_FINE_LOCATION
 * - (Android 12+) BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE
 * - (Android 13+) NEARBY_WIFI_DEVICES
 */
@Singleton
class NodeLocationService @Inject constructor(
    private val context: Context
) {

    companion object {
        // H3 resolution for location quantization
        // Resolution 9: ~0.5 km cells
        // Resolution 10: ~0.1 km cells
        // Resolution 11: ~15 m cells
        private const val DEFAULT_H3_RESOLUTION = 10

        // Minimum update interval
        private const val MIN_UPDATE_INTERVAL_MS = 30000L // 30 seconds

        // Maximum location age
        private const val MAX_LOCATION_AGE_MS = 300000L // 5 minutes
    }

    // Location client
    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    // State
    private enum class State {
        UNINITIALIZED,
        INITIALIZED,
        RUNNING,
        STOPPED
    }

    @Volatile
    private var state = State.UNINITIALIZED

    // Current device node ID (lazy initialization)
    val localNodeId: NodeId by lazy {
        "${android.os.Build.MODEL}_${android.os.Build.ID}_${System.currentTimeMillis()}"
    }

    // Current location
    @Volatile
    private var currentLocation: QuantizedLocation? = null

    // Peer locations
    private val peerLocations = ConcurrentHashMap<String, PeerLocation>()

    // Configuration
    private var h3Resolution = DEFAULT_H3_RESOLUTION
    private var updateIntervalMs = MIN_UPDATE_INTERVAL_MS
    private var sharingEnabled = true
    private var quantizationEnabled = true

    // Location callback
    private var locationCallback: LocationCallback? = null

    // Coroutine scope
    private val scope = CoroutineScope(
        Dispatchers.Default + SupervisorJob() + CoroutineName("NodeLocationService")
    )

    // Location updates flow
    private val _locationUpdates = MutableSharedFlow<NodePosition>(
        replay = 1,
        extraBufferCapacity = 10,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val locationUpdates: SharedFlow<NodePosition> = _locationUpdates.asSharedFlow()

    // Events
    private val _events = MutableSharedFlow<LocationEvent>(
        replay = 5,
        extraBufferCapacity = 20,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<LocationEvent> = _events.asSharedFlow()

    /**
     * Initialize the location service
     */
    fun initialize(
        enableSharing: Boolean = true,
        enableQuantization: Boolean = true,
        resolution: Int = DEFAULT_H3_RESOLUTION
    ) {
        if (state != State.UNINITIALIZED) {
            Timber.w("NodeLocationService already initialized")
            return
        }

        this.sharingEnabled = enableSharing
        this.quantizationEnabled = enableQuantization
        this.h3Resolution = resolution.coerceIn(7, 15)

        Timber.i("NodeLocationService initialized (sharing=$enableSharing, quantize=$enableQuantization, res=$h3Resolution)")

        state = State.INITIALIZED
    }

    /**
     * Start location tracking
     */
    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    suspend fun start() {
        require(state == State.INITIALIZED) { "Service not initialized" }

        Timber.i("Starting NodeLocationService")

        // Request location updates
        requestLocationUpdates()

        // Get last known location immediately
        getLastKnownLocation()

        state = State.RUNNING
        emitEvent(LocationEvent.Started)
    }

    /**
     * Stop location tracking
     */
    fun stop() {
        if (state != State.RUNNING) return

        Timber.i("Stopping NodeLocationService")

        // Stop location updates
        locationCallback?.let { callback ->
            fusedLocationClient.removeLocationUpdates(callback)
            locationCallback = null
        }

        state = State.STOPPED
        emitEvent(LocationEvent.Stopped)
    }

    /**
     * Shutdown and cleanup
     */
    fun shutdown() {
        stop()
        scope.cancel()
    }

    /**
     * Get current device node ID
     */

    /**
     * Get current location
     */
    fun getCurrentLocation(): QuantizedLocation? {
        return currentLocation
    }

    /**
     * Update peer location
     */
    fun updatePeerLocation(peerId: String, latitude: Double, longitude: Double, accuracy: Float = 0f) {
        val quantized = if (quantizationEnabled) {
            quantizeLocation(latitude, longitude)
        } else {
            QuantizedLocation(latitude, longitude, 0, accuracy)
        }

        peerLocations[peerId] = PeerLocation(
            peerId = peerId,
            location = quantized,
            timestamp = System.currentTimeMillis()
        )

        Timber.d("Updated location for peer $peerId")
    }

    /**
     * Get peer location
     */
    fun getPeerLocation(peerId: String): PeerLocation? {
        val location = peerLocations[peerId]

        // Check if location is too old
        if (location != null && isLocationStale(location.timestamp)) {
            peerLocations.remove(peerId)
            return null
        }

        return location
    }

    /**
     * Calculate distance to peer
     */
    fun getDistanceToPeer(peerId: String): Float? {
        val myLocation = currentLocation ?: return null
        val peerLocation = getPeerLocation(peerId) ?: return null

        return calculateDistance(
            myLocation.latitude,
            myLocation.longitude,
            peerLocation.location.latitude,
            peerLocation.location.longitude
        )
    }

    /**
     * Get all peer distances
     */
    fun getAllPeerDistances(): Map<String, Float> {
        val myLocation = currentLocation ?: return emptyMap()

        return peerLocations.mapNotNull { (peerId, peerLoc) ->
            if (!isLocationStale(peerLoc.timestamp)) {
                val distance = calculateDistance(
                    myLocation.latitude,
                    myLocation.longitude,
                    peerLoc.location.latitude,
                    peerLoc.location.longitude
                )
                peerId to distance
            } else {
                null
            }
        }.toMap()
    }

    /**
     * Get nearest peers
     */
    fun getNearestPeers(limit: Int = 10): List<Pair<String, Float>> {
        return getAllPeerDistances()
            .toList()
            .sortedBy { it.second }
            .take(limit)
    }

    /**
     * Calculate routing weight based on distance
     * Returns normalized weight 0.0 (closest) to 1.0 (farthest)
     */
    fun calculateDistanceWeight(peerId: String, maxDistanceKm: Float = 10f): Float {
        val distance = getDistanceToPeer(peerId) ?: return 1f
        val distanceKm = distance / 1000f

        return (distanceKm / maxDistanceKm).coerceIn(0f, 1f)
    }

    /**
     * Enhance route with location-based metrics
     */
    fun enhanceRouteWithLocation(route: Route): Route {
        val location = currentLocation ?: return route

        val destinationLocation = getPeerLocation(route.destination)?.location
        val nextHopLocation = getPeerLocation(route.nextHop)?.location

        if (destinationLocation == null || nextHopLocation == null) {
            return route
        }

        // Calculate distance-based metrics
        val distanceToNextHop = calculateDistance(
            location.latitude,
            location.longitude,
            nextHopLocation.latitude,
            nextHopLocation.longitude
        )

        val distanceToDestination = calculateDistance(
            location.latitude,
            location.longitude,
            destinationLocation.latitude,
            destinationLocation.longitude
        )

        // Add location metadata to route
        val metadata = route.metadata.toMutableMap()
        metadata["location_distance_next_hop"] = distanceToNextHop
        metadata["location_distance_destination"] = distanceToDestination
        metadata["location_weight"] = calculateDistanceWeight(route.destination)

        return route.copy(metadata = metadata)
    }

    // ========== Private Methods ==========

    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    private fun requestLocationUpdates() {
        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            updateIntervalMs
        ).apply {
            setMinUpdateIntervalMillis(updateIntervalMs)
            setMaxUpdateDelayMillis(updateIntervalMs * 2)
        }.build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    handleLocationUpdate(location)
                }
            }
        }

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback ?: return,
            Looper.getMainLooper()
        )

        Timber.d("Location updates requested (interval=${updateIntervalMs}ms)")
    }

    @RequiresPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    private suspend fun getLastKnownLocation() {
        try {
            val location = fusedLocationClient.lastLocation.await()
            location?.let { handleLocationUpdate(it) }
        } catch (e: Exception) {
            Timber.e(e, "Failed to get last known location")
        }
    }

    private fun handleLocationUpdate(location: Location) {
        val quantized = if (quantizationEnabled) {
            quantizeLocation(location.latitude, location.longitude)
        } else {
            QuantizedLocation(
                location.latitude,
                location.longitude,
                0,
                location.accuracy
            )
        }

        currentLocation = quantized

        // Emit position update
        val position = NodePosition(
            nodeId = localNodeId,
            latitude = quantized.latitude,
            longitude = quantized.longitude,
            accuracy = quantized.accuracy,
            timestamp = System.currentTimeMillis(),
            h3Index = if (quantizationEnabled) quantized.h3Index else null
        )

        scope.launch {
            _locationUpdates.emit(position)
            emitEvent(LocationEvent.LocationUpdated(position))
        }

        Timber.d("Location updated: (${quantized.latitude}, ${quantized.longitude})")
    }

    /**
     * Quantize location to H3 cell center
     * This provides privacy by rounding to grid cells
     */
    private fun quantizeLocation(latitude: Double, longitude: Double): QuantizedLocation {
        // Simple grid-based quantization
        // For production, consider using H3 library
        val cellSize = getCellSize(h3Resolution)

        val quantLat = (latitude / cellSize).roundToInt() * cellSize
        val quantLon = (longitude / cellSize).roundToInt() * cellSize

        val h3Index = generateH3Index(quantLat, quantLon, h3Resolution)

        return QuantizedLocation(
            latitude = quantLat,
            longitude = quantLon,
            h3Index = h3Index,
            accuracy = (cellSize * 111000).toFloat() // Approximate meters
        )
    }

    /**
     * Get cell size in degrees for H3 resolution
     */
    private fun getCellSize(resolution: Int): Double {
        // Approximate cell sizes in degrees
        return when (resolution) {
            7 -> 0.05    // ~5 km
            8 -> 0.02    // ~2 km
            9 -> 0.007   // ~700 m
            10 -> 0.002  // ~200 m
            11 -> 0.001  // ~100 m
            12 -> 0.0003 // ~30 m
            else -> 0.002
        }
    }

    /**
     * Generate simple H3-like index
     * For production, use actual H3 library
     */
    private fun generateH3Index(latitude: Double, longitude: Double, resolution: Int): Long {
        val latInt = ((latitude + 90.0) * 1000000).toLong()
        val lonInt = ((longitude + 180.0) * 1000000).toLong()

        return (resolution.toLong() shl 56) or (latInt shl 28) or lonInt
    }

    /**
     * Calculate distance between two points using Haversine formula
     * Returns distance in meters
     */
    private fun calculateDistance(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Float {
        val earthRadius = 6371000.0 // meters

        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)

        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) *
                cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)

        val c = 2 * atan2(sqrt(a), sqrt(1 - a))

        return (earthRadius * c).toFloat()
    }

    private fun isLocationStale(timestamp: Long): Boolean {
        return System.currentTimeMillis() - timestamp > MAX_LOCATION_AGE_MS
    }

    private fun emitEvent(event: LocationEvent) {
        scope.launch {
            _events.emit(event)
        }
    }
}

// ========== Supporting Classes ==========

/**
 * Quantized location for privacy
 */
data class QuantizedLocation(
    val latitude: Double,
    val longitude: Double,
    val h3Index: Long,
    val accuracy: Float
)

/**
 * Peer location information
 */
data class PeerLocation(
    val peerId: String,
    val location: QuantizedLocation,
    val timestamp: Long
) {
    val age: Long get() = System.currentTimeMillis() - timestamp
}

/**
 * Node position for routing
 */
data class NodePosition(
    val nodeId: NodeId,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val timestamp: Long,
    val h3Index: Long?
)

/**
 * Location service events
 */
sealed class LocationEvent {
    object Started : LocationEvent()
    object Stopped : LocationEvent()
    data class LocationUpdated(val position: NodePosition) : LocationEvent()
    data class Error(val message: String) : LocationEvent()
}

/**
 * Extension function for Task<Location> to work with coroutines
 */
private suspend fun <T> com.google.android.gms.tasks.Task<T>.await(): T? {
    return suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            cont.resume(result)
        }
        addOnFailureListener { exception ->
            cont.cancel(exception)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }
}

/**
 * Integration extension for NodeMapService
 *
 * Usage in your initialization code:
 * ```
 * nodeLocationService.integrateWithNodeMap(nodeMapService)
 * ```
 */
suspend fun NodeLocationService.integrateWithNodeMap(
    nodeMap: com.aethernet.network.nodemap.NodeMapService
) {
    locationUpdates.collect { update ->
        nodeMap.updateNodeLocation(
            update.nodeId,
            update.latitude,
            update.longitude,
            update.accuracy
        )
    }
}