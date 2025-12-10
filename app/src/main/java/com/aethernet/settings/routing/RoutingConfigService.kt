package com.aethernet.settings.routing

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aethernet.network.orchestrator.NetworkOrchestrator
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.RouteCache
import com.aethernet.network.routing.ProtocolType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * ROUTING CONFIG SERVICE
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages routing protocol configuration and integrates with:
 * - NetworkOrchestrator for protocol selection
 * - MessageRouter for routing policies
 * - RouteCache for cache management
 */

private val Context.routingSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "routing_settings")

enum class RoutingProtocol(val label: String, val description: String) {
    ADAPTIVE("Adaptive", "AI-selected optimal protocol"),
    AODV("AODV", "Ad-hoc On-Demand Distance Vector"),
    OLSR("OLSR", "Optimized Link State Routing"),
    BATMAN("BATMAN", "Better Approach To Mobile Networking")
}

data class RoutingSettings(
    val primaryProtocol: RoutingProtocol = RoutingProtocol.ADAPTIVE,
    val fallbackProtocol: RoutingProtocol = RoutingProtocol.AODV,
    val maxHopCount: Int = 8,
    val routeTimeoutSeconds: Int = 300,
    val routeCacheEnabled: Boolean = true,
    val routeCacheSize: Int = 100,
    val proactiveDiscovery: Boolean = true,
    val multiPathEnabled: Boolean = false
)

interface RoutingConfigService {
    fun getRoutingSettingsFlow(): Flow<RoutingSettings>
    suspend fun getRoutingSettings(): RoutingSettings
    suspend fun updateRoutingSettings(settings: RoutingSettings)
}

@Singleton
class RoutingConfigServiceImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val orchestrator: NetworkOrchestrator,
    private val messageRouter: MessageRouter
) : RoutingConfigService {

    private val dataStore = context.routingSettingsDataStore

    private object PrefsKeys {
        val PRIMARY_PROTOCOL = stringPreferencesKey("primary_protocol")
        val FALLBACK_PROTOCOL = stringPreferencesKey("fallback_protocol")
        val MAX_HOP_COUNT = intPreferencesKey("max_hop_count")
        val ROUTE_TIMEOUT = intPreferencesKey("route_timeout")
        val ROUTE_CACHE_ENABLED = booleanPreferencesKey("route_cache_enabled")
        val ROUTE_CACHE_SIZE = intPreferencesKey("route_cache_size")
        val PROACTIVE_DISCOVERY = booleanPreferencesKey("proactive_discovery")
        val MULTIPATH_ENABLED = booleanPreferencesKey("multipath_enabled")
    }

    override fun getRoutingSettingsFlow(): Flow<RoutingSettings> = dataStore.data.map { prefs ->
        RoutingSettings(
            primaryProtocol = RoutingProtocol.valueOf(
                prefs[PrefsKeys.PRIMARY_PROTOCOL] ?: RoutingProtocol.ADAPTIVE.name
            ),
            fallbackProtocol = RoutingProtocol.valueOf(
                prefs[PrefsKeys.FALLBACK_PROTOCOL] ?: RoutingProtocol.AODV.name
            ),
            maxHopCount = prefs[PrefsKeys.MAX_HOP_COUNT] ?: 8,
            routeTimeoutSeconds = prefs[PrefsKeys.ROUTE_TIMEOUT] ?: 300,
            routeCacheEnabled = prefs[PrefsKeys.ROUTE_CACHE_ENABLED] ?: true,
            routeCacheSize = prefs[PrefsKeys.ROUTE_CACHE_SIZE] ?: 100,
            proactiveDiscovery = prefs[PrefsKeys.PROACTIVE_DISCOVERY] ?: true,
            multiPathEnabled = prefs[PrefsKeys.MULTIPATH_ENABLED] ?: false
        )
    }

    override suspend fun getRoutingSettings(): RoutingSettings {
        return getRoutingSettingsFlow().first()
    }

    override suspend fun updateRoutingSettings(settings: RoutingSettings) {
        try {
            // Persist settings
            dataStore.edit { prefs ->
                prefs[PrefsKeys.PRIMARY_PROTOCOL] = settings.primaryProtocol.name
                prefs[PrefsKeys.FALLBACK_PROTOCOL] = settings.fallbackProtocol.name
                prefs[PrefsKeys.MAX_HOP_COUNT] = settings.maxHopCount
                prefs[PrefsKeys.ROUTE_TIMEOUT] = settings.routeTimeoutSeconds
                prefs[PrefsKeys.ROUTE_CACHE_ENABLED] = settings.routeCacheEnabled
                prefs[PrefsKeys.ROUTE_CACHE_SIZE] = settings.routeCacheSize
                prefs[PrefsKeys.PROACTIVE_DISCOVERY] = settings.proactiveDiscovery
                prefs[PrefsKeys.MULTIPATH_ENABLED] = settings.multiPathEnabled
            }

            // Apply to routing layer
            applyToRoutingLayer(settings)
            
            Timber.i("Routing settings updated and applied: protocol=${settings.primaryProtocol}")
        } catch (e: Exception) {
            Timber.e(e, "Error updating routing settings")
            throw e
        }
    }

    private suspend fun applyToRoutingLayer(settings: RoutingSettings) {
        try {
            // Map to internal routing protocol types
            val primaryProtocol = when (settings.primaryProtocol) {
                RoutingProtocol.ADAPTIVE -> ProtocolType.CUSTOM  // ADAPTIVE maps to CUSTOM
                RoutingProtocol.AODV -> ProtocolType.AODV
                RoutingProtocol.OLSR -> ProtocolType.OLSR
                RoutingProtocol.BATMAN -> ProtocolType.BATMAN
            }
            
            val fallbackProtocol = when (settings.fallbackProtocol) {
                RoutingProtocol.ADAPTIVE -> ProtocolType.CUSTOM
                RoutingProtocol.AODV -> ProtocolType.AODV
                RoutingProtocol.OLSR -> ProtocolType.OLSR
                RoutingProtocol.BATMAN -> ProtocolType.BATMAN
            }

            // Update orchestrator routing policy
            orchestrator.setRoutingPolicy(
                primary = primaryProtocol,
                fallback = fallbackProtocol
            )

            // Update message router configuration
            messageRouter.setMaxHopCount(settings.maxHopCount)
            messageRouter.setRouteTimeout(settings.routeTimeoutSeconds * 1000L) // Convert to ms
            messageRouter.setProactiveDiscovery(settings.proactiveDiscovery)
            messageRouter.setMultiPathEnabled(settings.multiPathEnabled)

            // Configure route cache
            if (settings.routeCacheEnabled) {
                messageRouter.enableRouteCache(maxSize = settings.routeCacheSize)
            } else {
                messageRouter.disableRouteCache()
            }

            Timber.d("Applied routing config: primary=$primaryProtocol, fallback=$fallbackProtocol, maxHops=${settings.maxHopCount}")
        } catch (e: Exception) {
            Timber.e(e, "Error applying routing configuration")
        }
    }
}
