package com.aethernet.settings.transport

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.core.TransportType
import com.aethernet.network.orchestrator.NetworkOrchestrator
import com.aethernet.telemetry.TelemetryAggregator
import com.aethernet.network.transport.TransportManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * TRANSPORT CONFIG MANAGER
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages transport layer configuration and status monitoring.
 * Integrates with existing TransportManager and NetworkOrchestrator.
 */

private val Context.transportSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "transport_settings")

data class TransportSettings(
    val wifiDirectEnabled: Boolean = true,
    val wifiDirectPriority: Int = 1,
    val bluetoothClassicEnabled: Boolean = true,
    val bluetoothClassicPriority: Int = 2,
    val bluetoothLEEnabled: Boolean = true,
    val bluetoothLEPriority: Int = 3,
    val wifiAwareEnabled: Boolean = false,
    val wifiAwarePriority: Int = 4,
    val nearbyConnectionsEnabled: Boolean = true,
    val nearbyConnectionsPriority: Int = 5,
    val hotspotEnabled: Boolean = false,
    val hotspotPriority: Int = 6,
    val autoTransportSelection: Boolean = true,
    val multiTransportEnabled: Boolean = true
)

data class TransportStatus(
    val type: String,
    val isEnabled: Boolean,
    val isConnected: Boolean,
    val healthState: String,
    val connectionCount: Int,
    val lastLatencyMs: Int,
    val successRate: Float
)

interface TransportConfigManager {
    suspend fun getSettings(): TransportSettings
    suspend fun updateSettings(settings: TransportSettings)
    suspend fun getStatuses(): List<TransportStatus>
    fun getSettingsFlow(): Flow<TransportSettings>
}

@Singleton
class TransportConfigManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transportManager: TransportManager,
    private val orchestrator: NetworkOrchestrator,
    private val connectionManager: ConnectionManager,
    private val telemetryAggregator: TelemetryAggregator
) : TransportConfigManager {

    private val dataStore = context.transportSettingsDataStore

    private object PrefsKeys {
        val WIFI_DIRECT_ENABLED = booleanPreferencesKey("wifi_direct_enabled")
        val WIFI_DIRECT_PRIORITY = intPreferencesKey("wifi_direct_priority")
        val BT_CLASSIC_ENABLED = booleanPreferencesKey("bt_classic_enabled")
        val BT_CLASSIC_PRIORITY = intPreferencesKey("bt_classic_priority")
        val BT_LE_ENABLED = booleanPreferencesKey("bt_le_enabled")
        val BT_LE_PRIORITY = intPreferencesKey("bt_le_priority")
        val WIFI_AWARE_ENABLED = booleanPreferencesKey("wifi_aware_enabled")
        val WIFI_AWARE_PRIORITY = intPreferencesKey("wifi_aware_priority")
        val NEARBY_ENABLED = booleanPreferencesKey("nearby_enabled")
        val NEARBY_PRIORITY = intPreferencesKey("nearby_priority")
        val HOTSPOT_ENABLED = booleanPreferencesKey("hotspot_enabled")
        val HOTSPOT_PRIORITY = intPreferencesKey("hotspot_priority")
        val AUTO_TRANSPORT = booleanPreferencesKey("auto_transport")
        val MULTI_TRANSPORT = booleanPreferencesKey("multi_transport")
    }

    override fun getSettingsFlow(): Flow<TransportSettings> = dataStore.data.map { prefs ->
        TransportSettings(
            wifiDirectEnabled = prefs[PrefsKeys.WIFI_DIRECT_ENABLED] ?: true,
            wifiDirectPriority = prefs[PrefsKeys.WIFI_DIRECT_PRIORITY] ?: 1,
            bluetoothClassicEnabled = prefs[PrefsKeys.BT_CLASSIC_ENABLED] ?: true,
            bluetoothClassicPriority = prefs[PrefsKeys.BT_CLASSIC_PRIORITY] ?: 2,
            bluetoothLEEnabled = prefs[PrefsKeys.BT_LE_ENABLED] ?: true,
            bluetoothLEPriority = prefs[PrefsKeys.BT_LE_PRIORITY] ?: 3,
            wifiAwareEnabled = prefs[PrefsKeys.WIFI_AWARE_ENABLED] ?: false,
            wifiAwarePriority = prefs[PrefsKeys.WIFI_AWARE_PRIORITY] ?: 4,
            nearbyConnectionsEnabled = prefs[PrefsKeys.NEARBY_ENABLED] ?: true,
            nearbyConnectionsPriority = prefs[PrefsKeys.NEARBY_PRIORITY] ?: 5,
            hotspotEnabled = prefs[PrefsKeys.HOTSPOT_ENABLED] ?: false,
            hotspotPriority = prefs[PrefsKeys.HOTSPOT_PRIORITY] ?: 6,
            autoTransportSelection = prefs[PrefsKeys.AUTO_TRANSPORT] ?: true,
            multiTransportEnabled = prefs[PrefsKeys.MULTI_TRANSPORT] ?: true
        )
    }

    override suspend fun getSettings(): TransportSettings {
        return getSettingsFlow().first()
    }

    override suspend fun updateSettings(settings: TransportSettings) {
        try {
            // Persist settings
            dataStore.edit { prefs ->
                prefs[PrefsKeys.WIFI_DIRECT_ENABLED] = settings.wifiDirectEnabled
                prefs[PrefsKeys.WIFI_DIRECT_PRIORITY] = settings.wifiDirectPriority
                prefs[PrefsKeys.BT_CLASSIC_ENABLED] = settings.bluetoothClassicEnabled
                prefs[PrefsKeys.BT_CLASSIC_PRIORITY] = settings.bluetoothClassicPriority
                prefs[PrefsKeys.BT_LE_ENABLED] = settings.bluetoothLEEnabled
                prefs[PrefsKeys.BT_LE_PRIORITY] = settings.bluetoothLEPriority
                prefs[PrefsKeys.WIFI_AWARE_ENABLED] = settings.wifiAwareEnabled
                prefs[PrefsKeys.WIFI_AWARE_PRIORITY] = settings.wifiAwarePriority
                prefs[PrefsKeys.NEARBY_ENABLED] = settings.nearbyConnectionsEnabled
                prefs[PrefsKeys.NEARBY_PRIORITY] = settings.nearbyConnectionsPriority
                prefs[PrefsKeys.HOTSPOT_ENABLED] = settings.hotspotEnabled
                prefs[PrefsKeys.HOTSPOT_PRIORITY] = settings.hotspotPriority
                prefs[PrefsKeys.AUTO_TRANSPORT] = settings.autoTransportSelection
                prefs[PrefsKeys.MULTI_TRANSPORT] = settings.multiTransportEnabled
            }

            // Apply to transport manager
            applyToTransportLayer(settings)
            
            Timber.i("Transport settings updated and applied")
        } catch (e: Exception) {
            Timber.e(e, "Error updating transport settings")
            throw e
        }
    }

    private suspend fun applyToTransportLayer(settings: TransportSettings) {
        try {
            // Build priority map
            val priorityMap = mutableMapOf<TransportType, Int>()
            
            if (settings.wifiDirectEnabled) priorityMap[TransportType.WIFI_DIRECT] = settings.wifiDirectPriority
            if (settings.bluetoothClassicEnabled) priorityMap[TransportType.BLUETOOTH_CLASSIC] = settings.bluetoothClassicPriority
            if (settings.bluetoothLEEnabled) priorityMap[TransportType.BLUETOOTH_LE] = settings.bluetoothLEPriority
            if (settings.wifiAwareEnabled) priorityMap[TransportType.WIFI_AWARE] = settings.wifiAwarePriority
            if (settings.nearbyConnectionsEnabled) priorityMap[TransportType.NEARBY_CONNECTIONS] = settings.nearbyConnectionsPriority
            if (settings.hotspotEnabled) priorityMap[TransportType.HOTSPOT] = settings.hotspotPriority
            
            // Update transport manager configuration
            transportManager.updateTransportPriorities(priorityMap)
            transportManager.setAutoSelectionEnabled(settings.autoTransportSelection)
            transportManager.setMultiTransportEnabled(settings.multiTransportEnabled)
            
            Timber.d("Applied transport config: ${priorityMap.size} transports enabled")
        } catch (e: Exception) {
            Timber.e(e, "Error applying transport configuration")
        }
    }

    override suspend fun getStatuses(): List<TransportStatus> {
        try {
            val settings = getSettings()
            val statuses = mutableListOf<TransportStatus>()
            
            // Get real metrics from telemetry
            val metrics = telemetryAggregator.getTransportMetrics()
            val connections = connectionManager.getActiveConnections()
            
            // WiFi Direct
            if (settings.wifiDirectEnabled) {
                val wdMetrics = metrics[TransportType.WIFI_DIRECT]
                statuses.add(TransportStatus(
                    type = "WiFi Direct",
                    isEnabled = true,
                    isConnected = connections.any { it.transportType == TransportType.WIFI_DIRECT },
                    healthState = determineHealthState(wdMetrics?.successRate ?: 0f),
                    connectionCount = connections.count { it.transportType == TransportType.WIFI_DIRECT },
                    lastLatencyMs = wdMetrics?.averageLatency?.toInt() ?: 0,
                    successRate = wdMetrics?.successRate ?: 0f
                ))
            }
            
            // Bluetooth Classic
            if (settings.bluetoothClassicEnabled) {
                val btMetrics = metrics[TransportType.BLUETOOTH_CLASSIC]
                statuses.add(TransportStatus(
                    type = "Bluetooth",
                    isEnabled = true,
                    isConnected = connections.any { it.transportType == TransportType.BLUETOOTH_CLASSIC },
                    healthState = determineHealthState(btMetrics?.successRate ?: 0f),
                    connectionCount = connections.count { it.transportType == TransportType.BLUETOOTH_CLASSIC },
                    lastLatencyMs = btMetrics?.averageLatency?.toInt() ?: 0,
                    successRate = btMetrics?.successRate ?: 0f
                ))
            }
            
            // BLE
            if (settings.bluetoothLEEnabled) {
                val bleMetrics = metrics[TransportType.BLUETOOTH_LE]
                statuses.add(TransportStatus(
                    type = "BLE",
                    isEnabled = true,
                    isConnected = connections.any { it.transportType == TransportType.BLUETOOTH_LE },
                    healthState = determineHealthState(bleMetrics?.successRate ?: 0f),
                    connectionCount = connections.count { it.transportType == TransportType.BLUETOOTH_LE },
                    lastLatencyMs = bleMetrics?.averageLatency?.toInt() ?: 0,
                    successRate = bleMetrics?.successRate ?: 0f
                ))
            }
            
            // WiFi Aware
            if (settings.wifiAwareEnabled) {
                val waMetrics = metrics[TransportType.WIFI_AWARE]
                statuses.add(TransportStatus(
                    type = "WiFi Aware",
                    isEnabled = true,
                    isConnected = connections.any { it.transportType == TransportType.WIFI_AWARE },
                    healthState = determineHealthState(waMetrics?.successRate ?: 0f),
                    connectionCount = connections.count { it.transportType == TransportType.WIFI_AWARE },
                    lastLatencyMs = waMetrics?.averageLatency?.toInt() ?: 0,
                    successRate = waMetrics?.successRate ?: 0f
                ))
            }
            
            // Nearby Connections
            if (settings.nearbyConnectionsEnabled) {
                val ncMetrics = metrics[TransportType.NEARBY_CONNECTIONS]
                statuses.add(TransportStatus(
                    type = "Nearby",
                    isEnabled = true,
                    isConnected = connections.any { it.transportType == TransportType.NEARBY_CONNECTIONS },
                    healthState = determineHealthState(ncMetrics?.successRate ?: 0f),
                    connectionCount = connections.count { it.transportType == TransportType.NEARBY_CONNECTIONS },
                    lastLatencyMs = ncMetrics?.averageLatency?.toInt() ?: 0,
                    successRate = ncMetrics?.successRate ?: 0f
                ))
            }
            
            // Hotspot
            if (settings.hotspotEnabled) {
                val hsMetrics = metrics[TransportType.HOTSPOT]
                statuses.add(TransportStatus(
                    type = "Hotspot",
                    isEnabled = true,
                    isConnected = connections.any { it.transportType == TransportType.HOTSPOT },
                    healthState = determineHealthState(hsMetrics?.successRate ?: 0f),
                    connectionCount = connections.count { it.transportType == TransportType.HOTSPOT },
                    lastLatencyMs = hsMetrics?.averageLatency?.toInt() ?: 0,
                    successRate = hsMetrics?.successRate ?: 0f
                ))
            }
            
            return statuses
        } catch (e: Exception) {
            Timber.e(e, "Error getting transport statuses")
            return emptyList()
        }
    }

    private fun determineHealthState(successRate: Float): String {
        return when {
            successRate >= 0.9f -> "HEALTHY"
            successRate >= 0.7f -> "GOOD"
            successRate >= 0.5f -> "DEGRADED"
            successRate > 0f -> "POOR"
            else -> "UNKNOWN"
        }
    }
}
