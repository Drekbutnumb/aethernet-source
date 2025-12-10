package com.aethernet.network.routing

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import javax.inject.Inject
import javax.inject.Singleton



@Singleton
class RouteCache @Inject constructor() {
    private val cache = ConcurrentHashMap<String, CachedRoute>(256)
    private val lruQueue = ConcurrentLinkedQueue<String>()
    private val maxSize = 500
    private val alternativeRoutes = ConcurrentHashMap<String, List<Route>>(128)
    
    data class CachedRoute(
        val route: Route,
        val quality: Double,
        val timestamp: Long,
        val hitCount: Int = 0
    )
    
    fun get(destination: String): Route? {
        val key = destination
        val cached = cache[key] ?: return null
        
        if (System.currentTimeMillis() - cached.timestamp > 30000) {
            cache.remove(key)
            return null
        }
        
        cache[key] = cached.copy(hitCount = cached.hitCount + 1)
        return cached.route
    }
    
    fun put(destination: String, route: Route, quality: Double) {
        val key = destination
        
        if (cache.size >= maxSize) {
            evictLRU()
        }
        
        cache[key] = CachedRoute(route, quality, System.currentTimeMillis())
        lruQueue.offer(key)
    }
    
    fun putAlternatives(destination: String, routes: List<Route>) {
        alternativeRoutes[destination] = routes.take(3)
    }
    
    fun getAlternatives(destination: String): List<Route> {
        return alternativeRoutes[destination] ?: emptyList()
    }
    
    fun invalidate(destination: String) {
        cache.remove(destination)
        alternativeRoutes.remove(destination)
    }
    
    private fun evictLRU() {
        val toRemove = lruQueue.poll()
        toRemove?.let { cache.remove(it) }
    }
    
    fun getStats(): CacheStats {
        val total = cache.values.sumOf { it.hitCount }
        return CacheStats(cache.size, total, alternativeRoutes.size)
    }
    
    data class CacheStats(val entries: Int, val totalHits: Int, val alternatives: Int)
}
