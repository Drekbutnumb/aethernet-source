package com.aethernet.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.*
import timber.log.Timber



/**
 * Network Motion Awareness - SENSOR FAILSAFE DESIGN
 * 
 * CRITICAL SAFETY RULES:
 * - Sensors are OPTIONAL and NON-CRITICAL
 * - If sensors fail/missing/insane -> auto-disable
 * - Network operates identically without sensors
 * - Only provides soft hints to AI engine
 * - NEVER affects routing, transport selection, or critical paths
 * - AI ignores hints when confidence < 0.3
 */
@Singleton
class NetworkMotionAwareness @Inject constructor(
    private val context: Context
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    // Sensor state
    // Sensor state
    private val sensorsEnabled = AtomicBoolean(false)
    private val sensorsHealthy = AtomicBoolean(false)
    private var lastSensorErrorAt = 0L
    private var consecutiveSensorErrors = 0
    
    // Motion data (with smoothing)
    private val accelHistory = ArrayDeque<Triple<Float, Float, Float>>()
    private val gyroHistory = ArrayDeque<Triple<Float, Float, Float>>()
    private var lastAccelUpdateAt = 0L
    private var lastGyroUpdateAt = 0L
    
    // Derived motion hints
    // Derived motion hints
    data class MotionHint(
        val isStationary: Boolean,
        val isWalking: Boolean,
        val isVehicle: Boolean,
        val confidence: Double,  // 0.0-1.0, AI ignores if < 0.3
        val movementMagnitude: Double  // 0.0-1.0
    )
    
    private var currentMotionHint = MotionHint(
        isStationary = true,
        isWalking = false,
        isVehicle = false,
        confidence = 0.0,
        movementMagnitude = 0.0
    )
    
    /**
     * Initialize sensors (non-critical, safe to fail)
     */
    fun initialize(): Boolean {
        return try {
            // Check if sensors exist
            // Check if sensors exist
            if (sensorManager == null) {
                Timber.w("SensorManager not available, motion awareness disabled")
                return false
            }
            
            if (accelerometer == null && gyroscope == null) {
                Timber.w("No motion sensors available, motion awareness disabled")
                return false
            }
            
            // Try to register listeners
            // Try to register listeners
            val accelRegistered = accelerometer?.let {
                sensorManager.registerListener(
                    this,
                    it,
                    SensorManager.SENSOR_DELAY_NORMAL
                )
            } ?: false
            
            val gyroRegistered = gyroscope?.let {
                sensorManager.registerListener(
                    this,
                    it,
                    SensorManager.SENSOR_DELAY_NORMAL
                )
            } ?: false
            
            if (accelRegistered || gyroRegistered) {
                sensorsEnabled.set(true)
                sensorsHealthy.set(true)
                Timber.i("Motion awareness initialized (accelerometer=$accelRegistered, gyro=$gyroRegistered)")
                
                // Start health monitoring
                // Start health monitoring
                startHealthMonitoring()
                return true
            } else {
                Timber.w("Failed to register sensor listeners, motion awareness disabled")
                return false
            }
        } catch (e: Exception) {
            Timber.e(e, "Exception initializing sensors, motion awareness disabled")
            sensorsEnabled.set(false)
            sensorsHealthy.set(false)
            false
        }
    }
    
    /**
     * Monitor sensor health and auto-disable if unhealthy
     */
    private fun startHealthMonitoring() {
        scope.launch {
            // PERFORMANCE: Consider refactoring to use await() instead of .get()
            // PERFORMANCE: Consider refactoring to use await() instead of .get()
            while (sensorsEnabled.get()) {
                delay(30_000)  // Check every 30 seconds
                delay(30_000)  // Check every 30 seconds
                
                val now = System.currentTimeMillis()
                
                // Check if sensors have stopped updating
                // Check if sensors have stopped updating
                val accelStale = accelerometer != null && now - lastAccelUpdateAt > 60_000
                val gyroStale = gyroscope != null && now - lastGyroUpdateAt > 60_000
                
                if (accelStale || gyroStale) {
                    Timber.w("Sensors stale, disabling motion awareness")
                    disableSensors("stale_sensors")
                    break
                }
                
                // Check for excessive errors
                // Check for excessive errors
                if (consecutiveSensorErrors > 10) {
                    Timber.w("Too many sensor errors, disabling motion awareness")
                    disableSensors("excessive_errors")
                    break
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!sensorsEnabled.get() || event == null) return

        try {
            val now = System.currentTimeMillis()

            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    // Sanity check values
                    // Sanity check values
                    if (isInsaneValue(event.values)) {
                        handleSensorError("insane_accelerometer_values")
                        return
                    }

                    accelHistory.addLast(Triple(event.values[0], event.values[1], event.values[2]))
                    if (accelHistory.size > 10) accelHistory.removeFirst()
                    lastAccelUpdateAt = now
                    consecutiveSensorErrors = 0  // Reset on successful read
                    consecutiveSensorErrors = 0  // Reset on successful read
                }

                Sensor.TYPE_GYROSCOPE -> {
                    // Sanity check values
                    // Sanity check values
                    if (isInsaneValue(event.values)) {
                        handleSensorError("insane_gyroscope_values")
                        return
                    }

                    gyroHistory.addLast(Triple(event.values[0], event.values[1], event.values[2]))
                    if (gyroHistory.size > 10) gyroHistory.removeFirst()
                    lastGyroUpdateAt = now
                    consecutiveSensorErrors = 0  // Reset on successful read
                    consecutiveSensorErrors = 0  // Reset on successful read
                }
            }

            // Update motion hint
            // Update motion hint
            updateMotionHint()

        } catch (e: Exception) {
            handleSensorError("exception: ${e.message}")
        }
    }
    
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // If accuracy becomes unreliable, lower confidence
        // If accuracy becomes unreliable, lower confidence
        if (accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) {
            Timber.w("Sensor accuracy unreliable: ${sensor?.name}")
            sensorsHealthy.set(false)
        }
    }
    
    /**
     * Check if sensor values are insane
     */
    private fun isInsaneValue(values: FloatArray): Boolean {
        return values.any { value ->
            value.isNaN() || value.isInfinite() || value > 1000f || value < -1000f
        }
    }
    
    /**
     * Handle sensor error
     */
    private fun handleSensorError(reason: String) {
        consecutiveSensorErrors++
        lastSensorErrorAt = System.currentTimeMillis()
        
        Timber.w("Sensor error ($consecutiveSensorErrors): $reason")
        
        if (consecutiveSensorErrors >= 5) {
            disableSensors("consecutive_errors")
        }
    }
    
    /**
     * Disable sensors permanently
     */
    private fun disableSensors(reason: String) {
        if (!sensorsEnabled.compareAndSet(true, false)) return
        
        try {
            sensorManager?.unregisterListener(this)
            Timber.w("Sensors disabled permanently: $reason")
        } catch (e: Exception) {
            Timber.e(e, "Error disabling sensors")
        }
        
        // Set confidence to 0 so AI ignores hints
        // Set confidence to 0 so AI ignores hints
        currentMotionHint = currentMotionHint.copy(confidence = 0.0)
    }
    
    /**
     * Update motion hint based on sensor data
     */
    private fun updateMotionHint() {
        if (accelHistory.size < 3) {
            // Not enough data yet
            // Not enough data yet
            currentMotionHint = currentMotionHint.copy(confidence = 0.1)
            return
        }
        
        // Calculate smoothed acceleration magnitude
        // Calculate smoothed acceleration magnitude
        val avgAccel = accelHistory.map { (x, y, z) ->
            sqrt(x * x + y * y + z * z)
        }.average().toFloat()
        
        // Calculate movement variance (for stability detection)
        // Calculate movement variance (for stability detection)
        val accelVariance = accelHistory.map { (x, y, z) ->
            val mag = sqrt(x * x + y * y + z * z)
            (mag - avgAccel) * (mag - avgAccel)
        }.average()
        
        // Classify motion
        // Classify motion
        val isStationary = avgAccel < 10.5f && accelVariance < 0.5
        val isWalking = avgAccel in 10.5f..13.0f && accelVariance > 0.5
        val isVehicle = avgAccel > 13.0f || accelVariance > 2.0
        
        // Calculate confidence based on data quality
        // Calculate confidence based on data quality
        val confidence = when {
            accelHistory.size < 5 -> 0.2  // Not enough data
            !sensorsHealthy.get() -> 0.1  // Sensors unhealthy
            lastAccelUpdateAt < System.currentTimeMillis() - 5000 -> 0.1  // Stale data
            else -> 0.8  // Good data
        }
        
        // Normalize movement magnitude
        // Normalize movement magnitude
        val movementMagnitude = ((avgAccel - 9.8f) / 10f).coerceIn(0f, 1f).toDouble()
        
        currentMotionHint = MotionHint(
            isStationary = isStationary,
            isWalking = isWalking,
            isVehicle = isVehicle,
            confidence = confidence,
            movementMagnitude = movementMagnitude
        )
    }
    
    /**
     * Get current motion hint
     * Returns hint with confidence
     * AI should ignore if confidence < 0.3
     */
    fun getMotionHint(): MotionHint {
        return if (sensorsEnabled.get()) {
            currentMotionHint
        } else {
            // Sensors disabled - return neutral hint with 0 confidence
            // Sensors disabled - return neutral hint with 0 confidence
            MotionHint(
                isStationary = true,
                isWalking = false,
                isVehicle = false,
                confidence = 0.0,
                movementMagnitude = 0.0
            )
        }
    }
    
    /**
     * Check if sensors are available and healthy
     */
    fun areSensorsHealthy(): Boolean = sensorsEnabled.get() && sensorsHealthy.get()
    
    /**
     * Get sensor statistics
     */
    fun getStats(): Map<String, Any> {
        return mapOf(
            "sensorsEnabled" to sensorsEnabled.get(),
            "sensorsHealthy" to sensorsHealthy.get(),
            "accelerometerAvailable" to (accelerometer != null),
            "gyroscopeAvailable" to (gyroscope != null),
            "consecutiveErrors" to consecutiveSensorErrors,
            "currentHint" to mapOf(
                "isStationary" to currentMotionHint.isStationary,
                "isWalking" to currentMotionHint.isWalking,
                "isVehicle" to currentMotionHint.isVehicle,
                "confidence" to currentMotionHint.confidence,
                "movementMagnitude" to currentMotionHint.movementMagnitude
            )
        )
    }
    
    /**
     * Shutdown sensors
     */
    fun shutdown() {
        try {
            sensorsEnabled.set(false)
            sensorManager?.unregisterListener(this)
            scope.cancel()
        } catch (e: Exception) {
            Timber.e(e, "Error shutting down sensors")
        }
    }
}
