// In: com.aethernet.ui.AppPerformanceConfig.kt (or com.aethernet.theme)
package com.aethernet.ui

import com.aethernet.core.DeviceCapabilitiesManager

/**
 * Centralizes all UI/UX decisions based on device performance.
 * This translates a "PerformanceTier" into concrete values for the UI.
 */
object AppPerformanceConfig {

    fun getMaxParticleCount(tier: DeviceCapabilitiesManager.PerformanceTier): Int {
        return when (tier) {
            DeviceCapabilitiesManager.PerformanceTier.HIGH -> 500
            DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 200
            DeviceCapabilitiesManager.PerformanceTier.LOW -> 50
        }
    }

    fun getAnimationDurationMultiplier(tier: DeviceCapabilitiesManager.PerformanceTier): Float {
        return when (tier) {
            DeviceCapabilitiesManager.PerformanceTier.HIGH -> 1.0f
            DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 1.5f
            DeviceCapabilitiesManager.PerformanceTier.LOW -> 2.0f
        }
    }

    // Add more rules here!
    fun getBlurRadius(tier: DeviceCapabilitiesManager.PerformanceTier): Int {
        return when (tier) {
            DeviceCapabilitiesManager.PerformanceTier.HIGH -> 32
            DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 16
            DeviceCapabilitiesManager.PerformanceTier.LOW -> 0 // No blur
        }
    }
}