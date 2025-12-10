package com.aethernet.core

import android.content.Context
import javax.inject.Inject
import javax.inject.Singleton



/**
 * Network Profile Manager - THE BRIDGE BETWEEN DEVICE CAPABILITIES AND NETWORK BEHAVIOR
 * 
 * This manager reads device capability tiers from DeviceCapabilitiesManager and
 * selects the appropriate NetworkIntensityProfile. It must be injected into ALL
 * network components to enable device-aware optimization.
 * 
 * MANDATORY INTEGRATION POINTS:
 * - Discovery system (interval scaling)
 * - Telemetry system (rate scaling)
 * - TransportManager (concurrency limits)
 * - FileTransferServiceImpl (safe concurrency)
 * - RoutingEngine (path selection logic)
 * - PolicyManager (transport selection)
 * - HybridOrchestrator (mode switching)
 * - CombatModeManagerEnhanced (profile activation)
 * 
 * This is NOT optional - without this integration, low-end devices will suffer.
 */
@Singleton
class NetworkProfileManager @Inject constructor(
    private val context: Context
) {
    
    // Cache the base device profile
    // Cache the base device profile
    private val baseProfile: DeviceCapabilitiesManager.DeviceProfile by lazy {
        DeviceCapabilitiesManager.getCurrentProfile(context)
    }
    
    // Access to dynamic state for thermal/battery awareness
    // Access to dynamic state for thermal/battery awareness
    private val dynamicState = DeviceCapabilitiesManager.dynamicState
    
    // Current active profile (volatile for thread-safety)
    // Current active profile (volatile for thread-safety)
    @Volatile
    private var currentProfile: NetworkIntensityProfile = determineInitialProfile()
    
    // Combat mode state
    // Combat mode state
    @Volatile
    private var isCombatModeEnabled: Boolean = false
    
    init {
        // Start monitoring dynamic state changes
        // Start monitoring dynamic state changes
        DeviceCapabilitiesManager.startDynamicMonitoring(context)
    }
    
    /**
     * Get the current active network intensity profile
     * 
     * This method is called by ALL network components to determine
     * their behavior (intervals, limits, concurrency, etc.)
     */
    fun get(): NetworkIntensityProfile {
        // Check if we need to adjust profile based on dynamic conditions
        // Check if we need to adjust profile based on dynamic conditions
        val adjustedProfile = applyDynamicAdjustments(currentProfile)
        return adjustedProfile
    }
    
    /**
     * Apply or remove Combat Mode
     * 
     * When enabled: Switches to COMBAT profile for maximum performance
     * When disabled: Returns to device-appropriate profile (LOW_END or BALANCED)
     * 
     * This MUST be called by CombatModeManagerEnhanced when combat mode toggles.
     */
    fun applyCombatMode(enabled: Boolean) {
        isCombatModeEnabled = enabled
        
        currentProfile = when {
            enabled -> NetworkProfiles.COMBAT
            baseProfile.performanceTier == DeviceCapabilitiesManager.PerformanceTier.LOW ->
                NetworkProfiles.LOW_END
            else -> NetworkProfiles.BALANCED
        }
    }
    
    /**
     * Set explicit profile (PERFORMANCE, BALANCED, BATTERY, EMERGENCY)
     * Use this for manual profile selection or testing
     */
    fun setProfile(profile: NetworkIntensityProfile) {
        currentProfile = profile
    }
    
    /**
     * Get current profile name for logging/telemetry
     */
    fun getCurrentProfileName(): String {
        val profile = get()
        return when (profile) {
            NetworkProfiles.LOW_END -> "LOW_END"
            NetworkProfiles.BALANCED -> "BALANCED"
            NetworkProfiles.COMBAT -> "COMBAT"
            NetworkProfiles.PERFORMANCE -> "PERFORMANCE"
            NetworkProfiles.BATTERY -> "BATTERY"
            NetworkProfiles.EMERGENCY -> "EMERGENCY"
            else -> "CUSTOM"
        }
    }
    
    /**
     * Get current network mode/profile
     * Alias for get() for compatibility
     */
    fun getCurrentMode(): NetworkIntensityProfile {
        return get()
    }
    
    /**
     * Get current device performance tier
     * Useful for components that need tier-specific logic
     */
    fun getDeviceTier(): DeviceCapabilitiesManager.PerformanceTier {
        return baseProfile.performanceTier
    }
    
    /**
     * Check if device is currently in low-performance state
     * (considering both static tier and dynamic conditions)
     */
    fun isLowPerformanceState(): Boolean {
        val dynamic = dynamicState.value
        return baseProfile.performanceTier == DeviceCapabilitiesManager.PerformanceTier.LOW ||
               dynamic.isPowerSaving ||
               dynamic.thermalStatus >= DeviceCapabilitiesManager.ThermalStatus.MODERATE ||
               dynamic.batteryLevel < 0.20f
    }
    
    /**
     * Check if we should reduce network load due to thermal/battery issues
     */
    fun shouldReduceNetworkLoad(): Boolean {
        val dynamic = dynamicState.value
        return dynamic.thermalStatus >= DeviceCapabilitiesManager.ThermalStatus.CRITICAL ||
               dynamic.batteryLevel < 0.10f ||
               (dynamic.isPowerSaving && dynamic.batteryLevel < 0.15f)
    }
    
    /**
     * Get recommended max concurrent transports based on current state
     */
    fun getMaxConcurrentTransports(networkState: ProfileNetworkState): Int {
        val profile = get()
        return when (networkState) {
            ProfileNetworkState.IDLE -> profile.maxActiveTransportsIdle
            ProfileNetworkState.ACTIVE -> profile.maxActiveTransportsActive
            ProfileNetworkState.COMBAT -> profile.maxActiveTransportsCombat
        }
    }
    
    /**
     * Get recommended discovery interval based on current state
     */
    fun getDiscoveryInterval(networkState: ProfileNetworkState): Long {
        val profile = get()
        return when (networkState) {
            ProfileNetworkState.IDLE -> profile.discoveryIdleMs
            ProfileNetworkState.ACTIVE -> profile.discoveryActiveMs
            ProfileNetworkState.COMBAT -> profile.discoveryCombatMs
        }
    }
    
    /**
     * Get recommended telemetry interval based on current state
     */
    fun getTelemetryInterval(networkState: ProfileNetworkState): Long {
        val profile = get()
        return when (networkState) {
            ProfileNetworkState.IDLE -> profile.telemetryIdleMs
            ProfileNetworkState.ACTIVE -> profile.telemetryActiveMs
            ProfileNetworkState.COMBAT -> profile.telemetryCombatMs
        }
    }
    
    /**
     * Get max file transfers allowed
     */
    fun getMaxFileTransfers(): Int {
        return get().maxFileTransfers
    }
    
    // Private helper methods
    // Private helper methods
    
    private fun determineInitialProfile(): NetworkIntensityProfile {
        return when (baseProfile.performanceTier) {
            DeviceCapabilitiesManager.PerformanceTier.LOW -> NetworkProfiles.LOW_END
            DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> NetworkProfiles.BALANCED
            DeviceCapabilitiesManager.PerformanceTier.HIGH -> NetworkProfiles.BALANCED
        }
    }
    
    /**
     * Apply dynamic adjustments to profile based on thermal/battery state
     * This ensures we throttle even on high-end devices if thermal/battery is critical
     */
    private fun applyDynamicAdjustments(profile: NetworkIntensityProfile): NetworkIntensityProfile {
        val dynamic = dynamicState.value
        
        // EMERGENCY state: < 5% battery or extreme thermal
        // EMERGENCY state: < 5% battery or extreme thermal
        if (dynamic.batteryLevel < 0.05f || 
            dynamic.thermalStatus == DeviceCapabilitiesManager.ThermalStatus.CRITICAL) {
            return NetworkProfiles.EMERGENCY
        }
        
        // BATTERY profile: < 10% battery or critical thermal
        // BATTERY profile: < 10% battery or critical thermal
        if (dynamic.batteryLevel < 0.10f ||
            dynamic.thermalStatus >= DeviceCapabilitiesManager.ThermalStatus.CRITICAL) {
            return NetworkProfiles.BATTERY
        }
        
        // LOW_END profile: power save mode or moderate thermal + low battery
        // LOW_END profile: power save mode or moderate thermal + low battery
        if (dynamic.isPowerSaving && !isCombatModeEnabled) {
            return NetworkProfiles.BATTERY
        }
        
        // If thermal is severe but not critical, throttle to BALANCED at most
        // If thermal is severe but not critical, throttle to BALANCED at most
        if (dynamic.thermalStatus >= DeviceCapabilitiesManager.ThermalStatus.SEVERE &&
            profile == NetworkProfiles.COMBAT) {
            return NetworkProfiles.BALANCED
        }
        
        // If thermal is severe and we're in performance mode, drop to balanced
        // If thermal is severe and we're in performance mode, drop to balanced
        if (dynamic.thermalStatus >= DeviceCapabilitiesManager.ThermalStatus.SEVERE &&
            profile == NetworkProfiles.PERFORMANCE) {
            return NetworkProfiles.BALANCED
        }
        
        // Otherwise return the profile as-is
        // Otherwise return the profile as-is
        return profile
    }
    
    /**
     * Network state enum for determining intervals/limits
     */
    enum class ProfileNetworkState {
        IDLE,    // No active operations
        ACTIVE,  // Normal operations
        COMBAT   // Combat mode enabled
    }
}
