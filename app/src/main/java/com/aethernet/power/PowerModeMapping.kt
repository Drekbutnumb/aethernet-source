package com.aethernet.power

import com.aethernet.transport.PowerMode as TransportPowerMode
import com.aethernet.network.orchestrator.PowerMode as OrchestratorPowerMode

/**
 * Unified Power Mode Mapping
 * 
 * Maps between transport.PowerMode (4 levels) and orchestrator.PowerMode (3 levels)
 * Ensures consistent power mode interpretation across the entire system.
 */
object PowerModeMapping {
    
    /**
     * Convert transport PowerMode to orchestrator PowerMode
     */
    fun transportToOrchestrator(mode: TransportPowerMode): OrchestratorPowerMode {
        return when (mode) {
            TransportPowerMode.HIGH_PERFORMANCE -> OrchestratorPowerMode.HIGH
            TransportPowerMode.BALANCED -> OrchestratorPowerMode.NORMAL
            TransportPowerMode.POWER_SAVER -> OrchestratorPowerMode.LOW
            TransportPowerMode.ULTRA_SAVER -> OrchestratorPowerMode.LOW
        }
    }
    
    /**
     * Convert orchestrator PowerMode to transport PowerMode
     */
    fun orchestratorToTransport(mode: OrchestratorPowerMode): TransportPowerMode {
        return when (mode) {
            OrchestratorPowerMode.HIGH -> TransportPowerMode.HIGH_PERFORMANCE
            OrchestratorPowerMode.NORMAL -> TransportPowerMode.BALANCED
            OrchestratorPowerMode.LOW -> TransportPowerMode.POWER_SAVER
        }
    }
    
    /**
     * Get transport PowerMode from battery level and charging state
     */
    fun fromBatteryState(batteryLevel: Float, isCharging: Boolean, isPowerSaveMode: Boolean): TransportPowerMode {
        return when {
            // System power save mode + low battery = ULTRA_SAVER
            isPowerSaveMode && batteryLevel < 0.15f -> TransportPowerMode.ULTRA_SAVER
            
            // Critical battery = ULTRA_SAVER
            batteryLevel < 0.10f && !isCharging -> TransportPowerMode.ULTRA_SAVER
            
            // Low battery = POWER_SAVER
            batteryLevel < 0.20f && !isCharging -> TransportPowerMode.POWER_SAVER
            
            // Medium battery or mild power save = BALANCED
            batteryLevel < 0.50f || (isPowerSaveMode && batteryLevel < 0.50f) -> TransportPowerMode.BALANCED
            
            // High battery and charging = HIGH_PERFORMANCE
            isCharging && batteryLevel > 0.50f -> TransportPowerMode.HIGH_PERFORMANCE
            
            // High battery not charging = BALANCED to preserve battery
            batteryLevel > 0.70f && !isCharging -> TransportPowerMode.BALANCED
            
            // Very high battery not charging = still BALANCED (don't waste battery)
            batteryLevel > 0.80f -> TransportPowerMode.HIGH_PERFORMANCE
            
            // Default
            else -> TransportPowerMode.BALANCED
        }
    }
}
