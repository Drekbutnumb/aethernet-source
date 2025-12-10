package com.aethernet.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber
import com.aethernet.transport.PowerMode
import com.aethernet.network.transport.PowerProfile


/**
 * Power Profile Manager
 * 
 * Manages power profiles and integrates with:
 * - AI Engine (adjusts scoring weights)
 * - Orchestrator (adjusts scan frequency, concurrency)
 * - Scheduler (adjusts task frequency)
 * - Transport Manager (transport preferences)
 */
@Singleton
class PowerProfileManager @Inject constructor(
    private val context: Context,
    private val aiEngine: com.aethernet.ai.AdaptiveIntelligenceEngine
) {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    
    private var currentMode = PowerMode.BALANCED
    private var currentProfile = PowerProfile.BALANCED
    private var autoMode = true
    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    // Callbacks for profile changes
    // Callbacks for profile changes
    private val profileChangeListeners = mutableListOf<(PowerProfile) -> Unit>()
    
    /**
     * Initialize power profile manager
     */
    fun initialize() {
        // Set initial profile
        // Set initial profile
        applyProfile(PowerProfile.BALANCED)
        
        // Start battery monitoring if auto mode
        // Start battery monitoring if auto mode
        if (autoMode) {
            startBatteryMonitoring()
        }
        
        Timber.i("PowerProfileManager initialized (mode: $currentMode)")
    }
    
    /**
     * Set power mode manually
     */
    fun setPowerMode(mode: PowerMode) {
        autoMode = false
        val newProfile = when (mode) {
            PowerMode.HIGH_PERFORMANCE -> PowerProfile.HIGH_PERFORMANCE
            PowerMode.BALANCED -> PowerProfile.BALANCED
            PowerMode.POWER_SAVER -> PowerProfile.POWER_SAVER
            PowerMode.ULTRA_SAVER -> PowerProfile.ULTRA_SAVER
        }
        
        Timber.i("Manual power mode change: $currentMode -> $mode")
        currentMode = mode
        applyProfile(newProfile)
    }
    fun getCurrentBatteryLevel(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        } else {
            val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = context.registerReceiver(null, intentFilter)
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) ((level / scale.toFloat()) * 100).toInt() else 100
        }
    }

    fun isCharging(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            batteryManager.isCharging
        } else {
            val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = context.registerReceiver(null, intentFilter)
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
        }
    }
    /**
     * Enable automatic power mode based on battery level
     */
    fun enableAutoMode(enable: Boolean) {
        autoMode = enable
        
        if (enable) {
            Timber.i("Auto power mode enabled")
            startBatteryMonitoring()
            updatePowerModeFromBattery()
        } else {
            Timber.i("Auto power mode disabled")
        }
    }
    
    /**
     * Apply power profile to all subsystems
     */
    private fun applyProfile(profile: PowerProfile) {
        val oldProfile = currentProfile
        currentProfile = profile
        
        // Update AI Engine config
        // Update AI Engine config
        val aiConfig = com.aethernet.ai.AdaptiveIntelligenceEngine.AdaptiveConfig(
            aggressiveness = profile.aiAggressiveness,
            stabilityBias = profile.aiStabilityBias,
            powerSavingBias = profile.aiPowerSavingBias,
            recoverySpeed = 0.5,
            maxRetryFactor = 0.5,
            lowEndMode = (currentMode == PowerMode.ULTRA_SAVER)
        )
        aiEngine.setConfig(aiConfig)
        
        // Notify listeners (Orchestrator, Scheduler, etc.)
        // Notify listeners (Orchestrator, Scheduler, etc.)
        notifyProfileChange(profile)
        
        Timber.i("Power profile applied: scanInterval=${profile.scanIntervalMs}ms, " +
                "maxConnections=${profile.maxConcurrentConnections}, " +
                "preferredTransports=${profile.preferredTransports.size}")
    }
    
    /**
     * Register listener for profile changes
     */
    fun addProfileChangeListener(listener: (PowerProfile) -> Unit) {
        profileChangeListeners.add(listener)
    }
    
    /**
     * Notify listeners of profile change
     */
    private fun notifyProfileChange(profile: PowerProfile) {
        profileChangeListeners.forEach { listener ->
            try {
                listener(profile)
            } catch (e: Exception) {
                Timber.e(e, "Error notifying profile change listener")
            }
        }
    }
    
    /**
     * Start battery monitoring for auto mode
     */
    private fun startBatteryMonitoring() {
        scope.launch {
            while (autoMode) {
                updatePowerModeFromBattery()
                delay(60_000)  // Check every minute
                delay(60_000)  // Check every minute
            }
        }
    }
    
    /**
     * Update power mode based on battery level
     */
    private fun updatePowerModeFromBattery() {
        if (!autoMode) return
        
        val batteryStatus = getBatteryStatus()
        val batteryLevel = batteryStatus.level
        val isCharging = batteryStatus.isCharging
        val isPowerSaveMode = batteryStatus.isPowerSaveMode
        
        val newMode = when {
            // Always use ultra saver if system power save is on and battery low
            // Always use ultra saver if system power save is on and battery low
            isPowerSaveMode && batteryLevel < 0.15f -> PowerMode.ULTRA_SAVER
            
            // Ultra saver on critical battery
            // Ultra saver on critical battery
            batteryLevel < 0.10f && !isCharging -> PowerMode.ULTRA_SAVER
            
            // Power saver on low battery
            // Power saver on low battery
            batteryLevel < 0.20f && !isCharging -> PowerMode.POWER_SAVER
            
            // Balanced on medium battery or charging
            // Balanced on medium battery or charging
            batteryLevel < 0.50f && !isCharging -> PowerMode.BALANCED
            
            // High performance when charging or high battery
            // High performance when charging or high battery
            isCharging && batteryLevel > 0.50f -> PowerMode.HIGH_PERFORMANCE
            batteryLevel > 0.70f -> PowerMode.HIGH_PERFORMANCE
            
            // Default to balanced
            // Default to balanced
            else -> PowerMode.BALANCED
        }
        
        if (newMode != currentMode) {
            Timber.i("Auto power mode change: $currentMode -> $newMode " +
                    "(battery: ${(batteryLevel * 100).toInt()}%, charging: $isCharging)")
            currentMode = newMode
            applyProfile(when (newMode) {
                PowerMode.HIGH_PERFORMANCE -> PowerProfile.HIGH_PERFORMANCE
                PowerMode.BALANCED -> PowerProfile.BALANCED
                PowerMode.POWER_SAVER -> PowerProfile.POWER_SAVER
                PowerMode.ULTRA_SAVER -> PowerProfile.ULTRA_SAVER
            })
        }
    }
    
    /**
     * Get battery status
     */
    private fun getBatteryStatus(): BatteryStatus {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        
        val level = batteryIntent?.let { intent ->
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            level / scale.toFloat()
        } ?: 1.0f
        
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
        
        val isPowerSaveMode = powerManager?.isPowerSaveMode ?: false
        
        return BatteryStatus(level, isCharging, isPowerSaveMode)
    }
    
    /**
     * Get current power profile
     */
    fun getCurrentProfile(): PowerProfile = currentProfile
    
    /**
     * Get current power mode
     */
    fun getCurrentMode(): PowerMode = currentMode
    
    /**
     * Check if transport is preferred in current profile
     */
    fun isTransportPreferred(transport: com.aethernet.core.TransportType): Boolean {
        return currentProfile.preferredTransports.contains(transport)
    }
    
    /**
     * Get scan interval from current profile
     */
    fun getScanInterval(): Long = currentProfile.scanIntervalMs
    
    /**
     * Get max concurrent connections from current profile
     */
    fun getMaxConcurrentConnections(): Int = currentProfile.maxConcurrentConnections
    
    /**
     * Get telemetry frequency multiplier
     */
    fun getTelemetryFrequency(): Double = currentProfile.telemetryFrequency
    
    /**
     * Check if should throttle background task
     */
    fun shouldThrottleTask(taskPriority: Int): Boolean {
        // Higher priority tasks less affected by throttle
        // Higher priority tasks less affected by throttle
        val threshold = 1.0 - (taskPriority / 10.0)
        return currentProfile.backgroundTaskThrottle > threshold
    }
    
    /**
     * Get statistics
     */
    fun getStats(): Map<String, Any> {
        val batteryStatus = getBatteryStatus()
        return mapOf(
            "currentMode" to currentMode.name,
            "autoMode" to autoMode,
            "batteryLevel" to batteryStatus.level,
            "isCharging" to batteryStatus.isCharging,
            "isPowerSaveMode" to batteryStatus.isPowerSaveMode,
            "profile" to mapOf(
                "scanInterval" to currentProfile.scanIntervalMs,
                "maxConnections" to currentProfile.maxConcurrentConnections,
                "preferredTransports" to currentProfile.preferredTransports.size,
                "telemetryFrequency" to currentProfile.telemetryFrequency,
                "backgroundThrottle" to currentProfile.backgroundTaskThrottle
            )
        )
    }

    /** Custom background throttle override */
    @Volatile
    private var customBackgroundThrottle: Float? = null

    /**
     * Set background task throttle level
     * @param throttle Throttle level 0.0 (no throttle) to 1.0 (max throttle)
     */
    fun setBackgroundThrottle(throttle: Float) {
        customBackgroundThrottle = throttle.coerceIn(0f, 1f)
        Timber.d("Background throttle set to: $throttle")
    }

    /**
     * Get current background throttle (custom or from profile)
     */
    fun getBackgroundThrottle(): Float {
        return customBackgroundThrottle ?: currentProfile.backgroundTaskThrottle.toFloat()
    }
    
    /**
     * Shutdown
     */
    fun shutdown() {
        scope.cancel()
        profileChangeListeners.clear()
    }
}

private data class BatteryStatus(
    val level: Float,
    val isCharging: Boolean,
    val isPowerSaveMode: Boolean
)
