package com.aethernet.network.routing

import com.aethernet.network.connection.ConnectionManager as ActualConnectionManager
import com.aethernet.network.security.KeyManager as ActualKeyManager
import com.aethernet.network.routing.RoutingTable as ActualRoutingTable
import com.aethernet.network.routing.AdaptiveRoutingEngine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ADAPTERS FOR MessageRouter INNER INTERFACES
 * 
 * MessageRouter defines inner interfaces that don't match our actual implementations.
 * These adapters bridge the gap by implementing the inner interfaces and delegating
 * to the actual implementations.
 */

/**
 * Adapter: MessageRouter.RoutingTable → ActualRoutingTable
 */
@Singleton
class RoutingTableAdapter @Inject constructor(
    private val actualRoutingTable: ActualRoutingTable
) : MessageRouter.RoutingTable {
    
    override fun refreshRoute(peerId: String) {
        // Refresh route by getting and re-adding with updated timestamp
        val existingRoute = actualRoutingTable.getRoute(peerId)
        if (existingRoute != null) {
            kotlinx.coroutines.runBlocking {
                actualRoutingTable.addOrUpdateRoute(existingRoute.copy(lastUpdated = System.currentTimeMillis()))
            }
        }
    }
    
    override fun addDirectRoute(peerId: String, metric: Int) {
        // Create direct route
        val route = Route(
            source = "",
            destination = peerId,
            nextHop = peerId,
            hopCount = 1,
            metric = metric,
            lastUpdated = System.currentTimeMillis()
        )
        kotlinx.coroutines.runBlocking {
            actualRoutingTable.addOrUpdateRoute(route)
        }
    }
    
    override fun removeRoute(peerId: String) {
        kotlinx.coroutines.runBlocking {
            actualRoutingTable.removeRoute(peerId)
        }
    }
}

/**
 * Adapter: MessageRouter.ConnectionManager → ActualConnectionManager  
 */
@Singleton
class ConnectionManagerAdapter @Inject constructor(
    private val actualConnectionManager: ActualConnectionManager
) : MessageRouter.ConnectionManager {
    
    override fun recordActivity(peerId: String) {
        actualConnectionManager.recordActivity(peerId)
    }
    
    override fun updateSignalStrength(peerId: String, strength: Int) {
        // ConnectionManager doesn't have this method, so we'll track it internally or no-op
        // The actual signal strength tracking is done elsewhere
    }
    
    override fun getConnection(peerId: String): Any? {
        return actualConnectionManager.getConnection(peerId)
    }
    
    override fun disconnectPeer(peerId: String, graceful: Boolean) {
        kotlinx.coroutines.runBlocking {
            actualConnectionManager.disconnectFromPeer(peerId)
        }
    }
}

/**
 * Adapter: MessageRouter.KeyManager → ActualKeyManager
 */
@Singleton  
class KeyManagerAdapter @Inject constructor(
    private val actualKeyManager: ActualKeyManager
) : MessageRouter.KeyManager {
    override fun getPublicKey(): java.security.PublicKey? {
        return actualKeyManager.getIdentityKeyPair()?.public
    }
}

/**
 * Adapter: MessageRouter.RoutingEngine → AdaptiveRoutingEngine
 */
@Singleton
class RoutingEngineAdapter @Inject constructor(
    private val adaptiveRoutingEngine: AdaptiveRoutingEngine
) : MessageRouter.RoutingEngine {
    override suspend fun recomputeRoutes() {
        adaptiveRoutingEngine.recomputeAllRoutes()
    }
}
