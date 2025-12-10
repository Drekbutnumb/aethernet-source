package com.aethernet.core


/**
 * Network Intensity Profile - Controls network behavior based on device capabilities
 * 
 * This profile system enables device-capability-driven network optimization by
 * dynamically adjusting discovery intervals, telemetry rates, transport limits,
 * and concurrency based on device performance tier.
 * 
 * Three profiles are defined:
 * - LOW_END: For low-tier devices (budget phones, older devices)
 * - BALANCED: For normal mid-range devices
 * - COMBAT: For all-out peak performance when Combat Mode is enabled
 */
data class NetworkIntensityProfile(
    // Discovery intervals (milliseconds)
    // Discovery intervals (milliseconds)
    val discoveryIdleMs: Long,
    val discoveryActiveMs: Long,
    val discoveryCombatMs: Long,
    
    // Telemetry intervals (milliseconds)
    // Telemetry intervals (milliseconds)
    val telemetryIdleMs: Long,
    val telemetryActiveMs: Long,
    val telemetryCombatMs: Long,
    
    // Concurrency limits
    // Concurrency limits
    val maxFileTransfers: Int,
    val maxActiveTransportsIdle: Int,
    val maxActiveTransportsActive: Int,
    val maxActiveTransportsCombat: Int
)

/**
 * Predefined network intensity profiles
 */
object NetworkProfiles {
    
    /**
     * LOW_END profile - Optimized for budget/older devices
     * - Slower discovery to save battery
     * - Reduced telemetry frequency
     * - Limited concurrent operations
     * - Maximum stability and battery life
     */
    val LOW_END = NetworkIntensityProfile(
        discoveryIdleMs = 7000L,
        discoveryActiveMs = 1500L,
        discoveryCombatMs = 250L,
        telemetryIdleMs = 15000L,
        telemetryActiveMs = 5000L,
        telemetryCombatMs = 2000L,
        maxFileTransfers = 1,
        maxActiveTransportsIdle = 1,
        maxActiveTransportsActive = 2,
        maxActiveTransportsCombat = 3
    )
    
    /**
     * BALANCED profile - For mid-range devices
     * - Standard discovery intervals
     * - Normal telemetry frequency
     * - Moderate concurrency
     * - Good balance of performance and efficiency
     */
    val BALANCED = NetworkIntensityProfile(
        discoveryIdleMs = 5000L,
        discoveryActiveMs = 1000L,
        discoveryCombatMs = 200L,
        telemetryIdleMs = 10000L,
        telemetryActiveMs = 4000L,
        telemetryCombatMs = 1500L,
        maxFileTransfers = 2,
        maxActiveTransportsIdle = 2,
        maxActiveTransportsActive = 3,
        maxActiveTransportsCombat = 4
    )
    
    /**
     * COMBAT profile - Maximum performance mode
     * - Aggressive discovery for fastest peer detection
     * - High-frequency telemetry for real-time metrics
     * - Maximum concurrency allowed
     * - Used when user enables Combat Mode
     */
    val COMBAT = NetworkIntensityProfile(
        discoveryIdleMs = 3000L,
        discoveryActiveMs = 500L,
        discoveryCombatMs = 150L,
        telemetryIdleMs = 8000L,
        telemetryActiveMs = 3000L,
        telemetryCombatMs = 1000L,
        maxFileTransfers = 3,
        maxActiveTransportsIdle = 3,
        maxActiveTransportsActive = 4,
        maxActiveTransportsCombat = 5
    )
    
    /**
     * PERFORMANCE profile - High-end devices with no constraints
     * - Fastest discovery intervals
     * - Maximum telemetry detail
     * - Highest concurrency limits
     * - Used for flagship devices with ample resources
     */
    val PERFORMANCE = NetworkIntensityProfile(
        discoveryIdleMs = 2500L,
        discoveryActiveMs = 400L,
        discoveryCombatMs = 100L,
        telemetryIdleMs = 7000L,
        telemetryActiveMs = 2500L,
        telemetryCombatMs = 800L,
        maxFileTransfers = 4,
        maxActiveTransportsIdle = 4,
        maxActiveTransportsActive = 5,
        maxActiveTransportsCombat = 5
    )
    
    /**
     * BATTERY profile - Maximum battery conservation
     * - Minimal discovery frequency
     * - Sparse telemetry
     * - Single transport only
     * - Used when battery is critically low or power saving mode enabled
     */
    val BATTERY = NetworkIntensityProfile(
        discoveryIdleMs = 10000L,
        discoveryActiveMs = 3000L,
        discoveryCombatMs = 500L,
        telemetryIdleMs = 20000L,
        telemetryActiveMs = 8000L,
        telemetryCombatMs = 3000L,
        maxFileTransfers = 1,
        maxActiveTransportsIdle = 1,
        maxActiveTransportsActive = 1,
        maxActiveTransportsCombat = 2
    )
    
    /**
     * EMERGENCY profile - Absolute minimum operations
     * - Extremely sparse discovery
     * - Minimal telemetry
     * - Single operation at a time
     * - Used during thermal throttling or critical battery (<5%)
     */
    val EMERGENCY = NetworkIntensityProfile(
        discoveryIdleMs = 15000L,
        discoveryActiveMs = 5000L,
        discoveryCombatMs = 1000L,
        telemetryIdleMs = 30000L,
        telemetryActiveMs = 15000L,
        telemetryCombatMs = 5000L,
        maxFileTransfers = 1,
        maxActiveTransportsIdle = 1,
        maxActiveTransportsActive = 1,
        maxActiveTransportsCombat = 1
    )
}
