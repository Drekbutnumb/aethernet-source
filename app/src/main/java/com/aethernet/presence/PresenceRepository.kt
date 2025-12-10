package com.aethernet.presence

import com.aethernet.core.TransportType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * PresenceInfo - Data class representing presence state of a peer
 * 
 * Contains all information about a peer's current presence including
 * location, status, available transports, and last seen timestamp.
 */
data class PresenceInfo(
    val userId: String,
    val deviceId: String,
    val latitude: Double?,
    val longitude: Double?,
    val accuracy: Float?,
    val status: String,
    val transports: List<TransportType>,
    val lastSeen: Long = System.currentTimeMillis()
)

/**
 * PresenceRepository - Central repository for peer presence management
 * 
 * Features:
 * - Thread-safe presence storage using ConcurrentHashMap
 * - Reactive updates via StateFlow
 * - Automatic cleanup of stale presence entries
 * - Support for location-based presence
 */
@Singleton
class PresenceRepository @Inject constructor() {

    // Presence storage - thread-safe concurrent map
    private val presenceMap = ConcurrentHashMap<String, PresenceInfo>()
    
    // Reactive presence flow for observers
    private val _presenceFlow = MutableStateFlow<List<PresenceInfo>>(emptyList())
    val presenceFlow: StateFlow<List<PresenceInfo>> = _presenceFlow.asStateFlow()
    
    // Stale timeout - 5 minutes by default
    private val staleTimeoutMs = 5 * 60 * 1000L
    
    /**
     * Update presence for a user
     * This is the primary method for updating peer presence state
     */
    fun updatePresence(presence: PresenceInfo) {
        presenceMap[presence.userId] = presence
        emitUpdate()
        Timber.d("Presence updated: ${presence.userId} status=${presence.status} transports=${presence.transports}")
    }
    
    /**
     * Get presence for a specific user
     */
    fun getPresence(userId: String): PresenceInfo? {
        return presenceMap[userId]
    }
    
    /**
     * Get all current presence entries
     * Filters out stale entries automatically
     */
    fun getAllPresence(): List<PresenceInfo> {
        val now = System.currentTimeMillis()
        // Filter out stale presence entries (older than 5 minutes)
        return presenceMap.values
            .filter { now - it.lastSeen < staleTimeoutMs }
            .toList()
    }
    
    /**
     * Get all online presence (status = "ONLINE")
     */
    fun getOnlinePresence(): List<PresenceInfo> {
        return getAllPresence().filter { it.status == "ONLINE" }
    }
    
    /**
     * Remove presence for a user
     */
    fun removePresence(userId: String) {
        presenceMap.remove(userId)
        emitUpdate()
        Timber.d("Presence removed: $userId")
    }
    
    /**
     * Mark user as offline without removing presence
     */
    fun markOffline(userId: String) {
        presenceMap[userId]?.let { existing ->
            presenceMap[userId] = existing.copy(
                status = "OFFLINE",
                lastSeen = System.currentTimeMillis()
            )
            emitUpdate()
            Timber.d("Presence marked offline: $userId")
        }
    }
    
    /**
     * Update location for a user
     */
    fun updateLocation(userId: String, latitude: Double, longitude: Double, accuracy: Float?) {
        presenceMap[userId]?.let { existing ->
            presenceMap[userId] = existing.copy(
                latitude = latitude,
                longitude = longitude,
                accuracy = accuracy,
                lastSeen = System.currentTimeMillis()
            )
            emitUpdate()
        }
    }
    
    /**
     * Add transport to user's available transports
     */
    fun addTransport(userId: String, transport: TransportType) {
        presenceMap[userId]?.let { existing ->
            if (!existing.transports.contains(transport)) {
                presenceMap[userId] = existing.copy(
                    transports = existing.transports + transport,
                    lastSeen = System.currentTimeMillis()
                )
                emitUpdate()
            }
        }
    }
    
    /**
     * Remove transport from user's available transports
     */
    fun removeTransport(userId: String, transport: TransportType) {
        presenceMap[userId]?.let { existing ->
            presenceMap[userId] = existing.copy(
                transports = existing.transports - transport,
                lastSeen = System.currentTimeMillis()
            )
            emitUpdate()
        }
    }
    
    /**
     * Cleanup stale presence entries (older than timeout)
     */
    fun cleanupStalePresence() {
        val now = System.currentTimeMillis()
        val staleUserIds = presenceMap.entries
            .filter { now - it.value.lastSeen > staleTimeoutMs }
            .map { it.key }
        
        staleUserIds.forEach { userId ->
            presenceMap.remove(userId)
            Timber.d("Cleaned up stale presence: $userId")
        }
        
        if (staleUserIds.isNotEmpty()) {
            emitUpdate()
        }
    }
    
    /**
     * Clear all presence data
     */
    fun clearAll() {
        presenceMap.clear()
        emitUpdate()
        Timber.d("All presence cleared")
    }
    
    /**
     * Get presence count
     */
    fun getPresenceCount(): Int = presenceMap.size
    
    /**
     * Get online count
     */
    fun getOnlineCount(): Int = getOnlinePresence().size
    
    /**
     * Check if user has presence entry
     */
    fun hasPresence(userId: String): Boolean = presenceMap.containsKey(userId)
    
    /**
     * Check if user is online
     */
    fun isOnline(userId: String): Boolean {
        return presenceMap[userId]?.status == "ONLINE"
    }
    
    // Emit update to flow observers
    private fun emitUpdate() {
        _presenceFlow.value = presenceMap.values.toList()
    }
}
