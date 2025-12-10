package com.aethernet.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import com.aethernet.core.DeviceCapabilitiesManager
import timber.log.Timber

/**
 * Energy State Provider
 * 
 * Wraps DeviceCapabilitiesManager to provide comprehensive energy state
 * including charging status and device temperature WITHOUT breaking
 * the existing DeviceCapabilitiesManager API.
 * 
 * This provider aggregates:
 * - Battery level from DeviceCapabilitiesManager
 * - Power saving mode from DeviceCapabilitiesManager
 * - Thermal status from DeviceCapabilitiesManager
 * - Charging state from BatteryManager
 * - Device temperature from BatteryManager (REAL temperature)
 */
class EnergyStateProvider(private val context: Context) {
    
    private val batteryManager: BatteryManager? = 
        context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    
    /**
     * Complete energy state for subsystems that need more than
     * what DeviceCapabilitiesManager.DynamicPerformanceState provides
     */
    data class CompleteEnergyState(
        val batteryLevel: Float,
        val isCharging: Boolean,
        val isPowerSaving: Boolean,
        val thermalStatus: DeviceCapabilitiesManager.ThermalStatus,
        val deviceTemperatureC: Float,
        val availableMemoryMB: Int
    )
    
    /**
     * Get current complete energy state
     */
    fun getCurrentEnergyState(): CompleteEnergyState {
        val dynamicState = DeviceCapabilitiesManager.dynamicState.value
        
        return CompleteEnergyState(
            batteryLevel = dynamicState.batteryLevel,
            isCharging = isCharging(),
            isPowerSaving = dynamicState.isPowerSaving,
            thermalStatus = dynamicState.thermalStatus,
            deviceTemperatureC = getDeviceTemperature(),
            availableMemoryMB = dynamicState.availableMemoryMB
        )
    }
    
    /**
     * Get battery level as percentage (0-100)
     */
    fun getBatteryPercent(): Int {
        return (DeviceCapabilitiesManager.dynamicState.value.batteryLevel * 100).toInt()
    }
    
    /**
     * Get battery level as float (0.0-1.0)
     */
    fun getBatteryLevel(): Float {
        return DeviceCapabilitiesManager.dynamicState.value.batteryLevel
    }
    
    /**
     * Check if device is charging
     */
    fun isCharging(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            batteryManager?.isCharging ?: false
        } else {
            val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = context.registerReceiver(null, intentFilter)
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
    }
    
    /**
     * Get REAL device/battery temperature in Celsius
     * Uses BatteryManager.EXTRA_TEMPERATURE which provides actual battery temperature
     * Falls back to thermal status estimation only if battery temp unavailable
     */
    fun getDeviceTemperature(): Float {
        // Try to get REAL battery temperature first
        val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, intentFilter)
        
        val temperatureTenths = batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        
        if (temperatureTenths > 0) {
            // EXTRA_TEMPERATURE is in tenths of a degree Celsius (e.g., 295 = 29.5°C)
            val realTempC = temperatureTenths / 10.0f
            Timber.v("Real battery temperature: ${realTempC}°C")
            return realTempC
        }
        
        // Fallback: estimate from thermal status if battery temp unavailable
        val thermalStatus = DeviceCapabilitiesManager.dynamicState.value.thermalStatus
        val estimatedTemp = when (thermalStatus) {
            DeviceCapabilitiesManager.ThermalStatus.NONE -> 25.0f
            DeviceCapabilitiesManager.ThermalStatus.LIGHT -> 32.0f
            DeviceCapabilitiesManager.ThermalStatus.MODERATE -> 38.0f
            DeviceCapabilitiesManager.ThermalStatus.SEVERE -> 42.0f
            DeviceCapabilitiesManager.ThermalStatus.CRITICAL -> 45.0f
        }
        Timber.v("Battery temp unavailable, using thermal status estimate: ${estimatedTemp}°C")
        return estimatedTemp
    }
    
    /**
     * Get current power saving mode
     */
    fun isPowerSaveMode(): Boolean {
        return DeviceCapabilitiesManager.dynamicState.value.isPowerSaving
    }
    
    /**
     * Get thermal status
     */
    fun getThermalStatus(): DeviceCapabilitiesManager.ThermalStatus {
        return DeviceCapabilitiesManager.dynamicState.value.thermalStatus
    }
    
    /**
     * Check if device is in critical energy state
     * (low battery, not charging, or thermal throttling)
     */
    fun isCriticalEnergyState(): Boolean {
        val state = getCurrentEnergyState()
        return (state.batteryLevel < 0.15f && !state.isCharging) ||
               state.thermalStatus >= DeviceCapabilitiesManager.ThermalStatus.SEVERE
    }
    
    /**
     * Check if device is in low power state
     */
    fun isLowPowerState(): Boolean {
        val state = getCurrentEnergyState()
        return state.isPowerSaving || 
               (state.batteryLevel < 0.20f && !state.isCharging) ||
               state.thermalStatus >= DeviceCapabilitiesManager.ThermalStatus.MODERATE
    }
    
    /**
     * Get recommended transport power mode based on current energy state
     */
    fun getRecommendedPowerMode(): com.aethernet.transport.PowerMode {
        val state = getCurrentEnergyState()
        return PowerModeMapping.fromBatteryState(
            batteryLevel = state.batteryLevel,
            isCharging = state.isCharging,
            isPowerSaveMode = state.isPowerSaving
        )
    }
    
    /**
     * Logging helper
     */
    fun logCurrentState(tag: String = "EnergyState") {
        val state = getCurrentEnergyState()
        Timber.d("[$tag] Battery: ${(state.batteryLevel * 100).toInt()}%, " +
                "Charging: ${state.isCharging}, " +
                "PowerSave: ${state.isPowerSaving}, " +
                "Thermal: ${state.thermalStatus}, " +
                "Temp: ${state.deviceTemperatureC}°C (REAL), " +
                "Memory: ${state.availableMemoryMB}MB")
    }
}
