package com.aethernet.messaging

import com.aethernet.network.core.Transport
import com.aethernet.core.TransportType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber
import java.util.concurrent.CopyOnWriteArrayList


/**
 * Delivery Redundancy Mode for messages
 */
enum class DeliveryRedundancyMode {
    SINGLE,      // Normal single-transport delivery
    DUAL,        // Send via 2 transports (for CRITICAL messages)
    TRIPLE       // Send via 3 transports (for ultra-critical)
}

/**
 * Multi-Transport Duplicator
 * 
 * Sends CRITICAL messages via multiple transports for reliability
 * Deduplicates on receive side
 * Hard caps to prevent network flooding
 */
@Singleton
class MultiTransportDuplicator @Inject constructor(
    private val aiEngine: com.aethernet.ai.AdaptiveIntelligenceEngine
) {
    private var transports: List<Transport> = emptyList()

    // Deduplication tracking
    private val receivedMessageIds = ConcurrentHashMap<String, Long>()
    private val duplicateSentCount = AtomicInteger(0)

    // Safety caps
    private val maxDuplicatesPerMinute = 50
    private val deduplicationWindowMs = 60_000L  // 1 minute

    fun initialize(transportList: List<Transport>) {
        this.transports = transportList
    }

    // rest of your code...

    /**
     * Select transports for redundant sending
     * Returns list of transport types to use
     */
    fun selectTransportsForRedundancy(
        availableTransports: List<TransportType>,
        mode: DeliveryRedundancyMode,
        priority: com.aethernet.ai.AdaptiveIntelligenceEngine.AiMessagePriority    ): List<TransportType> {
        // Only allow duplication for HIGH and CRITICAL priority
        if (priority != com.aethernet.ai.AdaptiveIntelligenceEngine.AiMessagePriority.HIGH &&
            priority != com.aethernet.ai.AdaptiveIntelligenceEngine.AiMessagePriority.CRITICAL) {
            Timber.d("Redundancy only for HIGH/CRITICAL messages")
            return listOf(aiEngine.predictBestTransport(availableTransports, true))
        }
        
        // Check safety cap
        // Check safety cap
        cleanupOldDuplicates()
        if (duplicateSentCount.get() >= maxDuplicatesPerMinute) {
            Timber.w("Duplicate send cap reached, falling back to single transport")
            return listOf(aiEngine.predictBestTransport(availableTransports, true))
        }
        
        val count = when (mode) {
            DeliveryRedundancyMode.SINGLE -> 1
            DeliveryRedundancyMode.DUAL -> 2
            DeliveryRedundancyMode.TRIPLE -> 3
        }
        
        if (availableTransports.size < count) {
            Timber.d("Not enough transports for redundancy mode $mode")
            return availableTransports.take(1)
        }
        
        // Use AI to select best N transports
        // Use AI to select best N transports
        // Prefer diverse transport types for true redundancy
        // Prefer diverse transport types for true redundancy
        val selected = CopyOnWriteArrayList<TransportType>()
        val remaining = availableTransports.toMutableList()
        
        repeat(count) {
            if (remaining.isEmpty()) return@repeat
            
            val best = aiEngine.predictBestTransport(remaining, true)
            selected.add(best)
            remaining.remove(best)
            
            // Remove similar transports to ensure diversity
            // Remove similar transports to ensure diversity
            remaining.removeAll { it.getTransportFamily() == best.getTransportFamily() }
        }
        
        if (selected.size > 1) {
            duplicateSentCount.incrementAndGet()
        }
        
        Timber.i("Selected ${selected.size} transports for redundancy: $selected")
        return selected
    }
    
    /**
     * Check if message was already received (deduplication)
     * Returns true if duplicate, false if new
     */
    fun isDuplicate(messageId: String): Boolean {
        val now = System.currentTimeMillis()
        val lastReceived = receivedMessageIds[messageId]
        
        return if (lastReceived != null && now - lastReceived < deduplicationWindowMs) {
            Timber.d("Duplicate message detected: $messageId")
            true
        } else {
            receivedMessageIds[messageId] = now
            false
        }
    }

    /**
     * Cleanup old duplicate tracking entries
     */
    private fun cleanupOldDuplicates() {
        val now = System.currentTimeMillis()
        val cutoff = now - deduplicationWindowMs
        
        receivedMessageIds.entries.removeIf { it.value < cutoff }
        
        // Reset counter every minute
        // Reset counter every minute
        if (duplicateSentCount.get() > 0 && now % 60_000 < 1000) {
            duplicateSentCount.set(0)
        }
    }
    
    /**
     * Get redundancy statistics
     */
    fun getStats(): Map<String, Any> {
        return mapOf(
            "duplicatesSentThisMinute" to duplicateSentCount.get(),
            "trackedMessageIds" to receivedMessageIds.size,
            "maxDuplicatesPerMinute" to maxDuplicatesPerMinute
        )
    }
    
    /**
     * Reset state
     */
    fun reset() {
        receivedMessageIds.clear()
        duplicateSentCount.set(0)
    }
}

/**
 * Get transport family for diversity check
 */
private fun TransportType.getTransportFamily(): String = when (this) {
    TransportType.WIFI_DIRECT, TransportType.WIFI_AWARE, TransportType.HOTSPOT -> "wifi"
    TransportType.BLUETOOTH_CLASSIC, TransportType.BLUETOOTH_LE -> "bluetooth"
    TransportType.NEARBY_CONNECTIONS -> "nearby"
    else -> "other"
}
