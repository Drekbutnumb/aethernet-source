// In: com.aethernet.DeviceCapabilities.kt

package com.aethernet

import android.content.Context
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.ui.AppPerformanceConfig

/**
 * Enhanced DeviceCapabilities class that supports both legacy and modern modules.
 * Provides dynamic adaptation based on hardware profiles with full messaging module support.
 */
data class DeviceCapabilities(
    // Legacy parameters (kept for backward compatibility)
    val supportsAnimations: Boolean = true,
    val supportsBlur: Boolean = true,
    val performanceTier: String = "high",

    // NEW: Enhanced animation support
    val supportsComplexAnimations: Boolean = true,
    val animationFrameRate: Int = 60,

    // NEW: Visual effects parameters
    val maxParticleCount: Int = 200,
    val enableShadows: Boolean = true,
    val enableParallax: Boolean = true,
    val enableGlow: Boolean = true,
    val enableReflections: Boolean = false,

    // NEW: Hardware capabilities
    val supportsBiometrics: Boolean = true,
    val supportsHaptics: Boolean = true,

    // NEW: Performance metrics
    val tier: PerformanceTier = PerformanceTier.MEDIUM,
    val gpuScore: Float = 1.0f,
    val cpuScore: Float = 1.0f,

    // NEW: Resource limits
    val maxConcurrentAnimations: Int = 5,
    val maxTextureSize: Int = 2048,
    val maxRenderDistance: Float = 1000f,

    // NEW: Battery and thermal awareness
    val supportsDynamicThrottling: Boolean = true,
    val supportsAdaptiveQuality: Boolean = true
) {

    /**
     * Performance tier enum that matches messaging module expectations
     */
    enum class PerformanceTier {
        LOW,
        MEDIUM,
        HIGH,
        ULTRA;

        fun toManagerTier(): DeviceCapabilitiesManager.PerformanceTier {
            return when(this) {
                LOW -> DeviceCapabilitiesManager.PerformanceTier.LOW
                MEDIUM -> DeviceCapabilitiesManager.PerformanceTier.MEDIUM
                HIGH, ULTRA -> DeviceCapabilitiesManager.PerformanceTier.HIGH
            }
        }

        companion object {
            fun fromManagerTier(tier: DeviceCapabilitiesManager.PerformanceTier): PerformanceTier {
                return when(tier) {
                    DeviceCapabilitiesManager.PerformanceTier.LOW -> LOW
                    DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> MEDIUM
                    DeviceCapabilitiesManager.PerformanceTier.HIGH -> HIGH
                }
            }
        }
    }

    companion object {
        /**
         * Get capabilities from context (backward compatible)
         * @Deprecated Use fromProfile for better performance
         */
        @Deprecated(
            "Use fromProfile with cached profile for better performance",
            ReplaceWith(
                "DeviceCapabilities.fromProfile(DeviceCapabilitiesManager.getCurrentProfile(context))",
                "com.aethernet.core.DeviceCapabilitiesManager"
            )
        )
        fun fromContext(context: Context): DeviceCapabilities {
            val profile = DeviceCapabilitiesManager.getCurrentProfile(context)
            return fromProfile(profile)
        }

        /**
         * Create from DeviceProfile with full feature detection (PREFERRED)
         */
        fun fromProfile(profile: DeviceCapabilitiesManager.DeviceProfile): DeviceCapabilities {
            val tier = PerformanceTier.fromManagerTier(profile.performanceTier)

            // Determine ULTRA tier based on advanced metrics
            val enhancedTier = if (
                tier == PerformanceTier.HIGH &&
                profile.refreshRate >= 120f &&
                profile.glesVersion >= 3.2f &&
                profile.maxMemoryMB > 8000
            ) {
                PerformanceTier.ULTRA
            } else {
                tier
            }

            // Calculate GPU and CPU scores
            val gpuScore = calculateGpuScore(profile)
            val cpuScore = calculateCpuScore(profile)

            return DeviceCapabilities(
                // Legacy parameters
                supportsAnimations = profile.supportsAnimations,
                supportsBlur = profile.supportsBlur,
                performanceTier = profile.performanceTier.name.lowercase(),

                // Enhanced animation support
                supportsComplexAnimations = when(enhancedTier) {
                    PerformanceTier.LOW -> false
                    PerformanceTier.MEDIUM -> true
                    PerformanceTier.HIGH, PerformanceTier.ULTRA -> true
                },
                animationFrameRate = when(enhancedTier) {
                    PerformanceTier.LOW -> 30
                    PerformanceTier.MEDIUM -> 60
                    PerformanceTier.HIGH -> 90
                    PerformanceTier.ULTRA -> 120
                }.coerceAtMost(profile.refreshRate.toInt()),

                // Visual effects based on tier
                maxParticleCount = when(enhancedTier) {
                    PerformanceTier.LOW -> 50
                    PerformanceTier.MEDIUM -> 200
                    PerformanceTier.HIGH -> 500
                    PerformanceTier.ULTRA -> 1000
                },
                enableShadows = enhancedTier != PerformanceTier.LOW,
                enableParallax = enhancedTier != PerformanceTier.LOW,
                enableGlow = enhancedTier != PerformanceTier.LOW,
                enableReflections = enhancedTier == PerformanceTier.ULTRA,

                // Hardware capabilities
                supportsBiometrics = profile.supportsBiometrics,
                supportsHaptics = profile.supportsHaptics,

                // Performance metrics
                tier = enhancedTier,
                gpuScore = gpuScore,
                cpuScore = cpuScore,

                // Resource limits
                maxConcurrentAnimations = when(enhancedTier) {
                    PerformanceTier.LOW -> 2
                    PerformanceTier.MEDIUM -> 5
                    PerformanceTier.HIGH -> 10
                    PerformanceTier.ULTRA -> 20
                },
                maxTextureSize = when(enhancedTier) {
                    PerformanceTier.LOW -> 1024
                    PerformanceTier.MEDIUM -> 2048
                    PerformanceTier.HIGH -> 4096
                    PerformanceTier.ULTRA -> 8192
                },
                maxRenderDistance = when(enhancedTier) {
                    PerformanceTier.LOW -> 500f
                    PerformanceTier.MEDIUM -> 1000f
                    PerformanceTier.HIGH -> 2000f
                    PerformanceTier.ULTRA -> 5000f
                },

                // Battery and thermal
                supportsDynamicThrottling = true,
                supportsAdaptiveQuality = profile.glesVersion >= 3.0f
            )
        }

        /**
         * Create adaptive capabilities based on runtime conditions
         */
        fun fromProfileWithDynamicState(
            profile: DeviceCapabilitiesManager.DeviceProfile,
            dynamicState: DeviceCapabilitiesManager.DynamicPerformanceState
        ): DeviceCapabilities {
            val base = fromProfile(profile)

            // Apply dynamic throttling based on thermal and power state
            if (dynamicState.isPowerSaving ||
                dynamicState.thermalStatus != DeviceCapabilitiesManager.ThermalStatus.NONE) {

                val throttleFactor = when(dynamicState.thermalStatus) {
                    DeviceCapabilitiesManager.ThermalStatus.LIGHT -> 0.8f
                    DeviceCapabilitiesManager.ThermalStatus.MODERATE -> 0.6f
                    DeviceCapabilitiesManager.ThermalStatus.SEVERE -> 0.4f
                    DeviceCapabilitiesManager.ThermalStatus.CRITICAL -> 0.2f
                    else -> if (dynamicState.isPowerSaving) 0.7f else 1.0f
                }

                return base.copy(
                    maxParticleCount = (base.maxParticleCount * throttleFactor).toInt(),
                    animationFrameRate = (base.animationFrameRate * throttleFactor).toInt(),
                    maxConcurrentAnimations = (base.maxConcurrentAnimations * throttleFactor).toInt(),
                    enableShadows = base.enableShadows && throttleFactor > 0.5f,
                    enableParallax = base.enableParallax && throttleFactor > 0.5f,
                    enableGlow = base.enableGlow && throttleFactor > 0.3f,
                    enableReflections = false // Always disable in throttled state
                )
            }

            return base
        }

        /**
         * Calculate GPU performance score (0.0 - 2.0)
         */
        private fun calculateGpuScore(profile: DeviceCapabilitiesManager.DeviceProfile): Float {
            var score = 1.0f

            // GLES version contribution
            score *= when {
                profile.glesVersion >= 3.2f -> 1.3f
                profile.glesVersion >= 3.1f -> 1.1f
                profile.glesVersion >= 3.0f -> 1.0f
                else -> 0.8f
            }

            // GPU renderer heuristics (simplified - you can expand this)
            val renderer = profile.gpuRenderer.lowercase()
            score *= when {
                renderer.contains("adreno 7") -> 1.5f
                renderer.contains("adreno 6") -> 1.3f
                renderer.contains("mali-g7") -> 1.4f
                renderer.contains("mali-g5") -> 1.2f
                renderer.contains("powervr") -> 1.1f
                else -> 1.0f
            }

            return score.coerceIn(0.5f, 2.0f)
        }

        /**
         * Calculate CPU performance score (0.0 - 2.0)
         */
        private fun calculateCpuScore(profile: DeviceCapabilitiesManager.DeviceProfile): Float {
            var score = 1.0f

            // Core count contribution
            score *= when {
                profile.availableProcessors >= 8 -> 1.4f
                profile.availableProcessors >= 6 -> 1.2f
                profile.availableProcessors >= 4 -> 1.0f
                else -> 0.8f
            }

            // Memory contribution
            score *= when {
                profile.maxMemoryMB > 12000 -> 1.3f
                profile.maxMemoryMB > 8000 -> 1.2f
                profile.maxMemoryMB > 4000 -> 1.0f
                else -> 0.8f
            }

            return score.coerceIn(0.5f, 2.0f)
        }

        /**
         * Create minimal capabilities for testing or fallback
         */
        fun minimal(): DeviceCapabilities {
            return DeviceCapabilities(
                supportsAnimations = false,
                supportsBlur = false,
                performanceTier = "low",
                supportsComplexAnimations = false,
                animationFrameRate = 30,
                maxParticleCount = 10,
                enableShadows = false,
                enableParallax = false,
                enableGlow = false,
                enableReflections = false,
                supportsBiometrics = false,
                supportsHaptics = false,
                tier = PerformanceTier.LOW,
                gpuScore = 0.5f,
                cpuScore = 0.5f,
                maxConcurrentAnimations = 1,
                maxTextureSize = 512,
                maxRenderDistance = 100f,
                supportsDynamicThrottling = true,
                supportsAdaptiveQuality = false
            )
        }

        /**
         * Create maximum capabilities for development/testing
         */
        fun maximum(): DeviceCapabilities {
            return DeviceCapabilities(
                supportsAnimations = true,
                supportsBlur = true,
                performanceTier = "ultra",
                supportsComplexAnimations = true,
                animationFrameRate = 120,
                maxParticleCount = 2000,
                enableShadows = true,
                enableParallax = true,
                enableGlow = true,
                enableReflections = true,
                supportsBiometrics = true,
                supportsHaptics = true,
                tier = PerformanceTier.ULTRA,
                gpuScore = 2.0f,
                cpuScore = 2.0f,
                maxConcurrentAnimations = 30,
                maxTextureSize = 8192,
                maxRenderDistance = 10000f,
                supportsDynamicThrottling = true,
                supportsAdaptiveQuality = true
            )
        }
    }

    /**
     * Helper functions for easy access
     */
    fun shouldReduceQuality(): Boolean = tier == PerformanceTier.LOW
    fun canHandleComplexEffects(): Boolean = tier >= PerformanceTier.HIGH
    fun getAnimationDurationMultiplier(): Float = when(tier) {
        PerformanceTier.LOW -> 2.0f
        PerformanceTier.MEDIUM -> 1.5f
        PerformanceTier.HIGH -> 1.0f
        PerformanceTier.ULTRA -> 0.8f
    }
}