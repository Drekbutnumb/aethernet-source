package com.aethernet.settings.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.power.PowerProfileManager
import com.aethernet.telemetry.TelemetryAggregator
import com.aethernet.transport.PowerMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * POWER SETTINGS REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages power mode configuration and integrates with:
 * - PowerProfileManager for power mode control
 * - TelemetryAggregator for telemetry frequency
 * - MeshDiscoveryService for scan intervals
 */

private val Context.powerSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "power_settings")

enum class PowerModeType(val label: String, val description: String, val colorHex: Long) {
    HIGH_PERFORMANCE("Performance", "Maximum speed, highest battery usage", 0xFF00FF88),
    BALANCED("Balanced", "Default mode, optimized for most scenarios", 0xFF00E0FF),
    POWER_SAVER("Power Saver", "Reduced activity, extended battery", 0xFFFFC04D),
    ULTRA_SAVER("Ultra Saver", "Minimal activity, maximum battery life", 0xFFFF4444);
    
    val color: Color get() = Color(colorHex)
}

data class PowerSettings(
    val powerMode: PowerModeType = PowerModeType.BALANCED,
    val autoModeEnabled: Boolean = true,
    val currentBatteryLevel: Int = 100,
    val isCharging: Boolean = false,
    val telemetryFrequency: Float = 1.0f,
    val backgroundThrottle: Float = 0.5f,
    val scanIntervalSeconds: Int = 30
)

interface PowerSettingsRepository {
    fun getPowerSettingsFlow(): Flow<PowerSettings>
    suspend fun getPowerSettings(): PowerSettings
    suspend fun updatePowerMode(mode: PowerModeType)
    suspend fun setAutoModeEnabled(enabled: Boolean)
    suspend fun setTelemetryFrequency(freq: Float)
    suspend fun setBackgroundThrottle(throttle: Float)
    suspend fun setScanInterval(seconds: Int)
    suspend fun getBatteryLevel(): Int
    suspend fun isCharging(): Boolean
}

@Singleton
class PowerSettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val powerProfileManager: PowerProfileManager,
    private val telemetryAggregator: TelemetryAggregator,
    private val meshDiscoveryService: MeshDiscoveryService
) : PowerSettingsRepository {

    private val dataStore = context.powerSettingsDataStore

    private object PrefsKeys {
        val POWER_MODE = stringPreferencesKey("power_mode")
        val AUTO_MODE_ENABLED = booleanPreferencesKey("auto_mode_enabled")
        val TELEMETRY_FREQUENCY = floatPreferencesKey("telemetry_frequency")
        val BACKGROUND_THROTTLE = floatPreferencesKey("background_throttle")
        val SCAN_INTERVAL = intPreferencesKey("scan_interval")
    }

    override fun getPowerSettingsFlow(): Flow<PowerSettings> = dataStore.data.map { prefs ->
        PowerSettings(
            powerMode = PowerModeType.valueOf(
                prefs[PrefsKeys.POWER_MODE] ?: PowerModeType.BALANCED.name
            ),
            autoModeEnabled = prefs[PrefsKeys.AUTO_MODE_ENABLED] ?: true,
            currentBatteryLevel = getBatteryLevel(),
            isCharging = isCharging(),
            telemetryFrequency = prefs[PrefsKeys.TELEMETRY_FREQUENCY] ?: 1.0f,
            backgroundThrottle = prefs[PrefsKeys.BACKGROUND_THROTTLE] ?: 0.5f,
            scanIntervalSeconds = prefs[PrefsKeys.SCAN_INTERVAL] ?: 30
        )
    }

    override suspend fun getPowerSettings(): PowerSettings {
        return getPowerSettingsFlow().first()
    }

    override suspend fun updatePowerMode(mode: PowerModeType) {
        try {
            // Persist setting
            dataStore.edit { prefs ->
                prefs[PrefsKeys.POWER_MODE] = mode.name
            }

            // Apply to power profile manager
            val powerMode = when (mode) {
                PowerModeType.HIGH_PERFORMANCE -> PowerMode.HIGH_PERFORMANCE
                PowerModeType.BALANCED -> PowerMode.BALANCED
                PowerModeType.POWER_SAVER -> PowerMode.POWER_SAVER
                PowerModeType.ULTRA_SAVER -> PowerMode.ULTRA_SAVER
            }
            
            powerProfileManager.setPowerMode(powerMode)
            
            Timber.i("Power mode updated: $mode")
        } catch (e: Exception) {
            Timber.e(e, "Error updating power mode")
            throw e
        }
    }

    override suspend fun setAutoModeEnabled(enabled: Boolean) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.AUTO_MODE_ENABLED] = enabled
            }
            
            powerProfileManager.enableAutoMode(enabled)
            
            Timber.d("Auto mode enabled: $enabled")
        } catch (e: Exception) {
            Timber.e(e, "Error setting auto mode")
            throw e
        }
    }

    override suspend fun setTelemetryFrequency(freq: Float) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.TELEMETRY_FREQUENCY] = freq
            }
            
            // Apply to telemetry aggregator
            // Frequency: 1.0 = normal, 2.0 = double speed, 0.5 = half speed
            val intervalMs = (1000L / freq).toLong().coerceIn(500L, 10000L)
            telemetryAggregator.setCollectionInterval(intervalMs)
            
            Timber.d("Telemetry frequency set: $freq (${intervalMs}ms)")
        } catch (e: Exception) {
            Timber.e(e, "Error setting telemetry frequency")
            throw e
        }
    }

    override suspend fun setBackgroundThrottle(throttle: Float) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.BACKGROUND_THROTTLE] = throttle
            }
            
            // Apply throttle to background workers
            // Throttle: 0.0 = no throttle, 1.0 = maximum throttle
            powerProfileManager.setBackgroundThrottle(throttle)
            
            Timber.d("Background throttle set: $throttle")
        } catch (e: Exception) {
            Timber.e(e, "Error setting background throttle")
            throw e
        }
    }

    override suspend fun setScanInterval(seconds: Int) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.SCAN_INTERVAL] = seconds
            }
            
            // Apply to discovery service
            meshDiscoveryService.setScanInterval(seconds * 1000L) // Convert to ms
            
            Timber.d("Scan interval set: ${seconds}s")
        } catch (e: Exception) {
            Timber.e(e, "Error setting scan interval")
            throw e
        }
    }

    override suspend fun getBatteryLevel(): Int {
        return try {
            powerProfileManager.getCurrentBatteryLevel()
        } catch (e: Exception) {
            val batteryStatus = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            
            if (level != -1 && scale != -1) {
                (level * 100 / scale.toFloat()).toInt()
            } else {
                100
            }
        }
    }

    override suspend fun isCharging(): Boolean {
        return try {
            powerProfileManager.isCharging()
        } catch (e: Exception) {
            val batteryStatus = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        }
    }
}
