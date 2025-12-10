package com.aethernet.network.orchestrator


/**
 * Configuration for HybridOrchestrator with feature flags and performance tuning
 * 
 * Use predefined profiles for common scenarios:
 * - lowEnd(): For devices with 2-3GB RAM, mid-range CPU
 * - balanced(): Default configuration for most devices
 * - combatMode(): Maximum performance for critical operations
 */
data class OrchestratorConfig(
    // Core behavior
    // Core behavior
    val enableAutoOptimization: Boolean = true,
    val monitoringIntervalMs: Long = 10000,
    val healthCheckIntervalMs: Long = 5000,
    val topologyUpdateIntervalMs: Long = 30000,
    
    // Transport management
    // Transport management
    val enableTransportSwitching: Boolean = true,
    val transportHealthThreshold: Float = 0.6f,
    val transportSwitchCooldownMs: Long = 5000,
    val maxConcurrentTransports: Int = 3,
    
    // Connection management
    // Connection management
    val connectionHealthThreshold: Float = 0.5f,
    val connectionMigrationEnabled: Boolean = true,
    val maxConnectionsPerPeer: Int = 2,
    val connectionTimeoutMs: Long = 30000,
    
    // Routing optimization
    // Routing optimization
    val routingOptimizationEnabled: Boolean = true,
    val routeMaintenanceIntervalMs: Long = 60000,
    val routeCacheSize: Int = 1000,
    val maxRouteAge: Long = 300000,
    
    // Performance tuning
    // Performance tuning
    val combatMode: Boolean = false,
    val lowEndTuning: Boolean = false,
    val maxBufferSizeKb: Int = 256,
    val messageQueueCapacity: Int = 1000,
    val workerThreads: Int = 4,
    
    // Advanced features (mostly behind flags)
    // Advanced features (mostly behind flags)
    val enableMLRouting: Boolean = false,
    val enableSwarmIntelligence: Boolean = false,
    val enableQuantumReady: Boolean = false,
    val enableAdvancedTopology: Boolean = false,
    val enableChaosEngineering: Boolean = false,
    
    // Discovery and beaconing
    // Discovery and beaconing
    val enableDiscovery: Boolean = true,
    val discoveryIntervalMs: Long = 10000,
    val beaconIntervalMs: Long = 5000,
    val discoveryBackoffMultiplier: Float = 1.5f,
    
    // Power management
    // Power management
    val powerAware: Boolean = true,
    val scanIntervalLowPowerMs: Long = 60000,
    val scanIntervalNormalMs: Long = 10000,
    val scanIntervalHighPowerMs: Long = 2000,
    
    // Memory management
    // Memory management
    val enableObjectPools: Boolean = true,
    val routePoolSize: Int = 500,
    val messagePoolSize: Int = 1000,
    val bufferPoolSize: Int = 100,
    
    // Logging and debugging
    // Logging and debugging
    val verboseLogging: Boolean = false,
    val enablePerformanceMetrics: Boolean = true,
    val enableNetworkSnapshot: Boolean = true
) {
    companion object {
        const val TIMEOUT_MS = 60000L
        const val BUFFER_SIZE = 1024
        const val MAX_BUFFER_SIZE = 65536

        /**
         * Low-end device profile (2-3GB RAM, mid CPU)
         * Optimized for minimal memory footprint and battery life
         */
        fun lowEnd() = OrchestratorConfig(
            monitoringIntervalMs = 20000,
            healthCheckIntervalMs = 10000,
            topologyUpdateIntervalMs = 60000,
            enableTransportSwitching = false, // Stick to one transport
            maxConcurrentTransports = 1,
            maxConnectionsPerPeer = 1,
            routingOptimizationEnabled = true,
            lowEndTuning = true,
            combatMode = false,
            maxBufferSizeKb = 64,
            messageQueueCapacity = 500,
            workerThreads = 2,
            enableMLRouting = false,
            enableSwarmIntelligence = false,
            enableQuantumReady = false,
            enableAdvancedTopology = false,
            discoveryIntervalMs = 30000,
            beaconIntervalMs = 15000,
            routePoolSize = 250,
            messagePoolSize = 500,
            bufferPoolSize = 50,
            verboseLogging = false
        )
        
        /**
         * Balanced profile for most devices
         * Good balance between performance and resource usage
         */
        fun balanced() = OrchestratorConfig()
        
        /**
         * Combat mode - maximum performance
         * Uses maximum resources for critical, time-sensitive operations
         */
        fun combatMode() = OrchestratorConfig(
            monitoringIntervalMs = 1000,
            healthCheckIntervalMs = 2000,
            topologyUpdateIntervalMs = 5000,
            enableTransportSwitching = true,
            transportHealthThreshold = 0.7f,
            transportSwitchCooldownMs = 1000,
            maxConcurrentTransports = 5,
            connectionMigrationEnabled = true,
            maxConnectionsPerPeer = 3,
            routingOptimizationEnabled = true,
            combatMode = true,
            lowEndTuning = false,
            maxBufferSizeKb = 512,
            messageQueueCapacity = 5000,
            workerThreads = 8,
            enableMLRouting = true,
            discoveryIntervalMs = 2000,
            beaconIntervalMs = 1000,
            discoveryBackoffMultiplier = 1.2f,
            powerAware = false, // Ignore power constraints
            scanIntervalHighPowerMs = 500,
            routePoolSize = 2000,
            messagePoolSize = 5000,
            bufferPoolSize = 500,
            enablePerformanceMetrics = true,
            verboseLogging = false
        )
        
        /**
         * High-end device profile
         * For flagship devices with 6GB+ RAM
         */
        fun highEnd() = OrchestratorConfig(
            monitoringIntervalMs = 5000,
            healthCheckIntervalMs = 3000,
            maxConcurrentTransports = 4,
            maxConnectionsPerPeer = 3,
            maxBufferSizeKb = 512,
            messageQueueCapacity = 2000,
            workerThreads = 6,
            enableMLRouting = true,
            enableSwarmIntelligence = false, // Keep it simple
            routePoolSize = 1000,
            messagePoolSize = 2000,
            bufferPoolSize = 200
        )
        
        /**
         * Debugging profile with verbose logging
         */
        fun debug() = OrchestratorConfig(
            verboseLogging = true,
            enablePerformanceMetrics = true,
            enableNetworkSnapshot = true,
            monitoringIntervalMs = 5000
        )
    }
    
    /**
     * Validate configuration parameters
     */
    fun validate(): Boolean {
        require(monitoringIntervalMs > 0) { "Monitoring interval must be positive" }
        require(transportHealthThreshold in 0f..1f) { "Health threshold must be 0-1" }
        require(maxConcurrentTransports > 0) { "Must allow at least 1 transport" }
        require(maxBufferSizeKb > 0) { "Buffer size must be positive" }
        require(messageQueueCapacity > 0) { "Queue capacity must be positive" }
        require(workerThreads > 0) { "Must have at least 1 worker thread" }
        return true
    }
}

/**
 * Power state for adaptive behavior
 */
enum class OrchestratorPowerState {
    CRITICAL,      // < 15% battery
    LOW,           // 15-30% battery
    NORMAL,        // 30-80% battery or plugged in
    PLUGGED_IN     // Charging
}
