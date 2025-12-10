package com.aethernet.network.connection

import com.aethernet.network.orchestrator.ConnectionStatus
import com.aethernet.core.TransportType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber



/**
 * ConnectionPool - Manages a pool of reusable connections
 *
 * Features:
 * - Connection pooling for efficient resource management
 * - Automatic connection lifecycle management
 * - Connection health monitoring
 * - Idle connection cleanup
 * - Connection limits per peer and globally
 * - Connection borrowing and returning
 * - Statistics tracking
 * - Warmup and cooldown strategies
 */
@Singleton
class ConnectionPool @Inject constructor() {

    companion object {
        private const val DEFAULT_MAX_CONNECTIONS = 100
        private const val DEFAULT_MAX_IDLE_CONNECTIONS = 20
        private const val DEFAULT_MAX_CONNECTIONS_PER_PEER = 3
        private const val DEFAULT_IDLE_TIMEOUT_MS = 300000L // 5 minutes
        private const val CLEANUP_INTERVAL_MS = 60000L // 1 minute
        private const val HEALTH_CHECK_INTERVAL_MS = 30000L
    }

    // Pool configuration
    // Pool configuration
    private var config = PoolConfiguration()

    // Active connections by connection ID
    // Active connections by connection ID
    private val activeConnections = ConcurrentHashMap<String, PooledConnection>()

    // Idle connections queue
    // Idle connections queue
    private val idleConnections = ConcurrentLinkedQueue<PooledConnection>()

    // Connection count per peer
    // Connection count per peer
    private val peerConnectionCount = ConcurrentHashMap<String, AtomicInteger>()

    // Statistics
    // Statistics
    private val statistics = PoolStatistics()

    // Background jobs
    // Background jobs
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var cleanupJob: Job? = null
    private var healthCheckJob: Job? = null

    // State
    // State
    private var isRunning = false

    /**
     * Initialize the connection pool
     */
    fun initialize(config: PoolConfiguration = PoolConfiguration()) {
        if (isRunning) return

        this.config = config
        isRunning = true

        Timber.d("Initializing ConnectionPool with config: $config")

        // Start background jobs
        // Start background jobs
        startBackgroundJobs()

        Timber.i("ConnectionPool initialized")
    }

    /**
     * Get a connection from the pool
     */
    fun getConnection(peerId: String): PooledConnection? {
        // Check if we can create new connection for this peer
        // Check if we can create new connection for this peer
        if (!canCreateConnectionForPeer(peerId)) {
            Timber.w("Connection limit reached for peer: $peerId")
            return null
        }

        // Try to find idle connection for this peer
        // Try to find idle connection for this peer
        val idleConnection = findIdleConnection(peerId)
        if (idleConnection != null) {
            activateConnection(idleConnection)
            statistics.recordConnectionReused()
            return idleConnection
        }

        // Check if we can create new connection globally
        // Check if we can create new connection globally
        if (!canCreateNewConnection()) {
            Timber.w("Global connection limit reached")

            // Try to evict least recently used connection
            // Try to evict least recently used connection
            if (config.enableEviction) {
                evictLRUConnection()
            } else {
                return null
            }
        }

        // Connection will be created by caller
        // Connection will be created by caller
        statistics.recordConnectionRequested()
        return null
    }

    /**
     * Add a new connection to the pool
     */
    fun addConnection(connection: PooledConnection): Boolean {
        if (activeConnections.size >= config.maxConnections) {
            Timber.w("Cannot add connection - pool is full")
            return false
        }

        activeConnections[connection.connectionId] = connection
        incrementPeerConnectionCount(connection.peerId)

        statistics.recordConnectionAdded()

        Timber.d("Added connection ${connection.connectionId} for peer ${connection.peerId}")

        return true
    }

    /**
     * Release a connection back to the pool
     */
    fun releaseConnection(connectionId: String) {
        val connection = activeConnections[connectionId] ?: return

        if (shouldCloseConnection(connection)) {
            closeConnection(connection)
        } else {
            // Move to idle pool
            // Move to idle pool
            connection.isActive = false
            connection.lastUsedAt = System.currentTimeMillis()
            idleConnections.offer(connection)

            statistics.recordConnectionReleased()

            Timber.d("Released connection ${connection.connectionId} to idle pool")
        }
    }

    /**
     * Remove a connection from the pool
     */
    fun removeConnection(connectionId: String) {
        val connection = activeConnections.remove(connectionId)

        if (connection != null) {
            decrementPeerConnectionCount(connection.peerId)
            closeConnection(connection)

            statistics.recordConnectionRemoved()

            Timber.d("Removed connection ${connection.connectionId}")
        }
    }

    /**
     * Get all connections for a peer
     */
    fun getConnectionsForPeer(peerId: String): List<PooledConnection> {
        return activeConnections.values.filter { it.peerId == peerId }
    }

    /**
     * Get pool statistics
     */
    fun getStatistics(): ConnectionPoolStatistics {
        return ConnectionPoolStatistics(
            totalConnections = activeConnections.size,
            activeConnections = activeConnections.values.count { it.isActive },
            idleConnections = idleConnections.size,
            connectionsCreated = statistics.connectionsCreated,
            connectionsDestroyed = statistics.connectionsDestroyed,
            connectionsReused = statistics.connectionsReused,
            connectionRequests = statistics.connectionRequests,
            hitRate = statistics.calculateHitRate(),
            averageIdleTime = calculateAverageIdleTime(),
            peerDistribution = peerConnectionCount.mapValues { it.value.get() }
        )
    }

    /**
     * Clear all idle connections
     */
    fun clearIdleConnections() {
        while (idleConnections.isNotEmpty()) {
            idleConnections.poll()?.let { connection ->
                closeConnection(connection)
            }
        }

        Timber.d("Cleared all idle connections")
    }

    /**
     * Shutdown the pool
     */
    fun shutdown() {
        if (!isRunning) return

        isRunning = false

        Timber.d("Shutting down ConnectionPool")

        // Cancel background jobs
        // Cancel background jobs
        cleanupJob?.cancel()
        healthCheckJob?.cancel()

        // Close all connections
        // Close all connections
        activeConnections.values.forEach { closeConnection(it) }
        activeConnections.clear()

        clearIdleConnections()

        // Clear peer counts
        // Clear peer counts
        peerConnectionCount.clear()

        // Cancel scope
        // Cancel scope
        scope.cancel()

        Timber.i("ConnectionPool shutdown complete")
    }

    private fun startBackgroundJobs() {
        // Cleanup job
        // Cleanup job
        cleanupJob = scope.launch {
            performCleanup()
        }

        // Health check job
        // Health check job
        healthCheckJob = scope.launch {
            performHealthChecks()
        }
    }

    private suspend fun performCleanup() {
        while (isRunning) {
            delay(CLEANUP_INTERVAL_MS)

            try {
                cleanupIdleConnections()
                cleanupExpiredConnections()
            } catch (e: Exception) {
                Timber.e(e, "Error during cleanup")
            }
        }
    }

    private suspend fun performHealthChecks() {
        while (isRunning) {
            delay(HEALTH_CHECK_INTERVAL_MS)

            try {
                activeConnections.values.forEach { connection ->
                    if (!isConnectionHealthy(connection)) {
                        Timber.w("Unhealthy connection detected: ${connection.connectionId}")
                        removeConnection(connection.connectionId)
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Error during health check")
            }
        }
    }

    private fun cleanupIdleConnections() {
        val now = System.currentTimeMillis()
        val expiredConnections = mutableListOf<PooledConnection>()

        // Find expired idle connections
        // Find expired idle connections
        idleConnections.forEach { connection ->
            if (now - connection.lastUsedAt > config.idleTimeout) {
                expiredConnections.add(connection)
            }
        }

        // Remove expired connections
        // Remove expired connections
        expiredConnections.forEach { connection ->
            idleConnections.remove(connection)
            closeConnection(connection)

            Timber.d("Cleaned up idle connection: ${connection.connectionId}")
        }
    }

    private fun cleanupExpiredConnections() {
        val now = System.currentTimeMillis()

        activeConnections.values
            .filter { now - it.establishedAt > config.maxConnectionAge }
            .forEach { connection ->
                removeConnection(connection.connectionId)

                Timber.d("Cleaned up expired connection: ${connection.connectionId}")
            }
    }

    private fun findIdleConnection(peerId: String): PooledConnection? {
        return idleConnections.find { it.peerId == peerId }?.also {
            idleConnections.remove(it)
        }
    }

    private fun activateConnection(connection: PooledConnection) {
        connection.isActive = true
        connection.lastUsedAt = System.currentTimeMillis()
        connection.reuseCount++
    }

    private fun canCreateConnectionForPeer(peerId: String): Boolean {
        val count = peerConnectionCount[peerId]?.get() ?: 0
        return count < config.maxConnectionsPerPeer
    }

    private fun canCreateNewConnection(): Boolean {
        return activeConnections.size < config.maxConnections
    }

    private fun shouldCloseConnection(connection: PooledConnection): Boolean {
        return !connection.isReusable ||
                connection.reuseCount >= config.maxReuseCount ||
                idleConnections.size >= config.maxIdleConnections ||
                !isConnectionHealthy(connection)
    }

    private fun isConnectionHealthy(connection: PooledConnection): Boolean {
        // Check connection health based on various factors
        // Check connection health based on various factors
        val age = System.currentTimeMillis() - connection.establishedAt
        val idleTime = System.currentTimeMillis() - connection.lastUsedAt

        return age < config.maxConnectionAge &&
                idleTime < config.maxIdleTime &&
                connection.errorCount < config.maxErrorCount
    }

    private fun closeConnection(connection: PooledConnection) {
        // Actual connection closure would be handled by transport
        // Actual connection closure would be handled by transport
        activeConnections.remove(connection.connectionId)
        decrementPeerConnectionCount(connection.peerId)

        statistics.recordConnectionDestroyed()
    }

    private fun evictLRUConnection() {
        // Find least recently used connection
        // Find least recently used connection
        val lru = activeConnections.values
            .filter { !it.isActive }
            .minByOrNull { it.lastUsedAt }

        lru?.let {
            removeConnection(it.connectionId)
            Timber.d("Evicted LRU connection: ${it.connectionId}")
        }
    }

    private fun incrementPeerConnectionCount(peerId: String) {
        peerConnectionCount.computeIfAbsent(peerId) { AtomicInteger(0) }.incrementAndGet()
    }

    private fun decrementPeerConnectionCount(peerId: String) {
        peerConnectionCount[peerId]?.decrementAndGet()
    }

    private fun calculateAverageIdleTime(): Long {
        val idleTimes = idleConnections.mapNotNull { connection ->
            if (!connection.isActive) {
                System.currentTimeMillis() - connection.lastUsedAt
            } else {
                null
            }
        }

        return if (idleTimes.isNotEmpty()) {
            idleTimes.average().toLong()
        } else {
            0L
        }
    }

    /**
     * Pool statistics tracker
     */
    private class PoolStatistics {
        var connectionsCreated = 0L
        var connectionsDestroyed = 0L
        var connectionsReused = 0L
        var connectionRequests = 0L
        var connectionsReleased = 0L

        fun recordConnectionAdded() {
            connectionsCreated++
        }

        fun recordConnectionRemoved() {
            connectionsDestroyed++
        }

        fun recordConnectionDestroyed() {
            connectionsDestroyed++
        }

        fun recordConnectionReused() {
            connectionsReused++
        }

        fun recordConnectionReleased() {
            connectionsReleased++
            Timber.v("Connection released - Total releases: $connectionsReleased")
        }

        fun recordConnectionRequested() {
            connectionRequests++
        }

        fun calculateHitRate(): Float {
            return if (connectionRequests > 0) {
                connectionsReused.toFloat() / connectionRequests
            } else {
                0f
            }
        }
    }
}

/**
 * Pooled connection data
 */
data class PooledConnection(
    val connectionId: String,
    val peerId: String,
    val transportType: TransportType,
    val establishedAt: Long,
    var lastUsedAt: Long = System.currentTimeMillis(),
    var isActive: Boolean = true,
    var isReusable: Boolean = true,
    var reuseCount: Int = 0,
    var errorCount: Int = 0,
    val metadata: Map<String, Any> = emptyMap()
) {
    val age: Long
        get() = System.currentTimeMillis() - establishedAt

    val idleTime: Long
        get() = if (!isActive) {
            System.currentTimeMillis() - lastUsedAt
        } else {
            0L
        }
}

/**
 * Internal pool configuration
 */
data class PoolConfiguration(
    val maxConnections: Int = 100,
    val maxIdleConnections: Int = 20,
    val maxConnectionsPerPeer: Int = 3,
    val idleTimeout: Long = 300000L,
    val maxConnectionAge: Long = 3600000L,
    val maxIdleTime: Long = 600000L,
    val maxReuseCount: Int = 100,
    val maxErrorCount: Int = 5,
    val enableEviction: Boolean = true,
    val enableWarmup: Boolean = false,
    val warmupSize: Int = 10
)

/**
 * Connection pool statistics
 */
data class ConnectionPoolStatistics(
    val totalConnections: Int,
    val activeConnections: Int,
    val idleConnections: Int,
    val connectionsCreated: Long,
    val connectionsDestroyed: Long,
    val connectionsReused: Long,
    val connectionRequests: Long,
    val hitRate: Float,
    val averageIdleTime: Long,
    val peerDistribution: Map<String, Int>
)