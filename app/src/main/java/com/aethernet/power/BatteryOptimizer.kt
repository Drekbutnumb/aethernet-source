package com.aethernet.power

import android.content.Context
import android.os.PowerManager

import com.aethernet.core.TransportType
import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.scheduler.NetworkTaskScheduler

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import com.aethernet.transport.PowerMode



@Singleton
class BatteryOptimizer @Inject constructor(
    private val context: Context,
    private val powerProfileManager: PowerProfileManager,
    private val scheduler: NetworkTaskScheduler,
    private val telemetry: TelemetryPipeline,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    private val powerManager: PowerManager? = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private var sleepModeActive = false
    private val scheduledWakeups = mutableListOf<Long>()
    fun getCurrentBatteryPercent(): Int {
        val ifilter = android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, ifilter)
        return batteryStatus?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: 0
    }
    fun getOptimalTransport(batteryLevel: Int, isCharging: Boolean): TransportType {
        return when {
            isCharging -> TransportType.WIFI_DIRECT
            batteryLevel < 15 -> TransportType.BLUETOOTH_LE
            batteryLevel < 30 -> TransportType.BLUETOOTH_LE
            batteryLevel < 60 -> TransportType.BLUETOOTH_CLASSIC
            else -> TransportType.WIFI_DIRECT
        }
    }

    fun shouldEnterSleepMode(): Boolean {
        return powerProfileManager.getCurrentMode() == PowerMode.ULTRA_SAVER && !powerProfileManager.isCharging()
    }

    fun enterSleepMode(durationMs: Long) {
        if (sleepModeActive) return
        sleepModeActive = true

        scheduler.submit(
            type = NetworkTaskScheduler.TaskType.MAINTENANCE,
            mode = NetworkTaskScheduler.ExecutionMode.SCHEDULED,
            timeout = durationMs + 1000,
            action = {
                exitSleepMode()
            }
        )

        telemetry.recordEvent("sleep_mode_entered", mapOf("duration" to durationMs.toString()))
    }

    fun exitSleepMode() {
        sleepModeActive = false
        telemetry.recordEvent("sleep_mode_exited", emptyMap())
    }
    
    fun scheduleWakeup(timestampMs: Long) {
        scheduledWakeups.add(timestampMs)
        scheduledWakeups.sort()
    }
    
    fun getNextWakeup(): Long? {
        val now = System.currentTimeMillis()
        return scheduledWakeups.firstOrNull { it > now }
    }
    
    fun coordinateSleepWithPeers(peers: List<String>): Long {
        val baseInterval = 30000L
        val peerHash = peers.joinToString().hashCode()
        val offset = (peerHash % baseInterval).toLong()
        return baseInterval + offset
    }

    fun getPowerBudget(): PowerBudget {
        val mode = powerProfileManager.getCurrentMode()
        return when (mode) {
            PowerMode.ULTRA_SAVER -> PowerBudget(50, 30, 20, 5000)
            PowerMode.POWER_SAVER -> PowerBudget(150, 80, 50, 15000)
            PowerMode.BALANCED -> PowerBudget(300, 150, 100, 30000)
            PowerMode.HIGH_PERFORMANCE -> PowerBudget(1000, 500, 300, 0)
        }
    }

    fun setHighPerformanceMode(enable: Boolean) {
        if (enable) {
            powerProfileManager.setPowerMode(PowerMode.HIGH_PERFORMANCE)
            telemetry.recordEvent("high_performance_enabled", mapOf("battery" to getCurrentBatteryPercent().toString()))
        } else {
            powerProfileManager.setPowerMode(PowerMode.BALANCED)
            telemetry.recordEvent("high_performance_disabled", emptyMap())
        }
    }

    /**
     * Get transport preference factor based on battery state
     * Returns 0.0 (prefer high-power) to 1.0 (prefer low-power)
     */
    fun getTransportPreference(): Double {
        val battery = getCurrentBatteryPercent()
        val isCharging = powerProfileManager.isCharging()
        
        return when {
            isCharging -> 0.0 // No preference for low power when charging
            battery < 10 -> 1.0 // Strong preference for low power
            battery < 20 -> 0.8
            battery < 30 -> 0.6
            battery < 50 -> 0.4
            else -> 0.2
        }
    }
    
    /**
     * Check if battery is in critical state
     */
    fun isCriticalBatteryState(): Boolean {
        val battery = getCurrentBatteryPercent()
        val isCharging = powerProfileManager.isCharging()
        return battery < 15 && !isCharging
    }
    
    /**
     * Get power cost for a transport type (0.0 = low, 1.0 = high)
     */
    fun getTransportPowerCost(transport: TransportType): Double {
        return when (transport) {
            TransportType.BLUETOOTH_LE -> 0.1
            TransportType.WIFI_AWARE -> 0.2
            TransportType.NFC -> 0.15
            TransportType.BLUETOOTH_CLASSIC -> 0.4
            TransportType.NEARBY_CONNECTIONS -> 0.5
            TransportType.WIFI_DIRECT -> 0.7
            TransportType.HOTSPOT -> 0.8
            TransportType.TCP_IP -> 0.3
            TransportType.UDP -> 0.25
            TransportType.WEBSOCKET -> 0.35
            TransportType.QUIC -> 0.3
            TransportType.INTERNET -> 0.4
            TransportType.CELLULAR -> 0.6
        }
    }
    
    /**
     * Select optimal transport considering battery constraints
     */
    fun selectBatteryAwareTransport(
        available: List<TransportType>,
        aiRecommendation: TransportType?
    ): TransportType? {
        if (available.isEmpty()) return null
        
        // In critical state, force low-power transport
        if (isCriticalBatteryState()) {
            return available.minByOrNull { getTransportPowerCost(it) }
        }
        
        val preference = getTransportPreference()
        
        // Score each transport
        return available.maxByOrNull { transport ->
            val aiScore = if (transport == aiRecommendation) 1.0 else 0.5
            val batteryScore = 1.0 - (getTransportPowerCost(transport) * preference)
            aiScore * 0.7 + batteryScore * 0.3
        }
    }
}


    
    data class PowerBudget(
        val maxTransmitPowerMw: Int,
        val maxReceivePowerMw: Int,
        val maxScanPowerMw: Int,
        val maxDurationMs: Long
    )

