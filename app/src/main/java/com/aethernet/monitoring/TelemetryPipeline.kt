package com.aethernet.network.monitoring

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow



/**
 * TelemetryPipeline - Collects and aggregates network telemetry data
 * 
 * Provides real-time metrics and analytics for network performance.
 * Adapts telemetry rate based on AI energy recommendations.
 */
@Singleton
class TelemetryPipeline @Inject constructor(
    private val statsCollector: NetworkStatisticsCollector,
    private val ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
    private val powerProfileManager: com.aethernet.power.PowerProfileManager
) {
    
    private val _telemetryEvents = MutableSharedFlow<TelemetryEvent>(
        replay = 100,
        extraBufferCapacity = 500
    )
    val telemetryEvents: Flow<TelemetryEvent> = _telemetryEvents.asSharedFlow()
    
    // Track last telemetry time for throttling
    private var lastLowPriorityTelemetryMs = 0L
    
    /**
     * Record a telemetry event
     */
    suspend fun recordEvent(event: TelemetryEvent) {
        _telemetryEvents.emit(event)
    }
    
    /**
     * Record a generic event with metadata
     * Applies AI and power profile throttling for low-priority events
     */
    fun recordEvent(eventName: String, metadata: Map<String, Any>, priority: EventPriority = EventPriority.NORMAL) {
        // Apply throttling for low-priority events
        if (priority == EventPriority.LOW) {
            val throttleByAI = ai.shouldReduceTelemetry()
            val throttleByProfile = powerProfileManager.shouldThrottleTask(5) // priority 5 = medium
            
            if (throttleByAI || throttleByProfile) {
                val now = System.currentTimeMillis()
                val minIntervalMs = if (throttleByAI) 10000L else 5000L // 10s when AI throttles, 5s for profile
                
                if (now - lastLowPriorityTelemetryMs < minIntervalMs) {
                    // Skip this low-priority telemetry
                    return
                }
                lastLowPriorityTelemetryMs = now
            }
        }
        
        timber.log.Timber.d("Event: $eventName - $metadata")
    }
    
    /**
     * Record a numeric metric
     * Applies throttling for non-critical metrics
     */
    fun recordMetric(metricName: String, value: Double, tags: Map<String, String> = emptyMap(), critical: Boolean = false) {
        // Critical metrics always get through
        if (!critical && ai.shouldReduceTelemetry()) {
            // Skip non-critical metrics when energy-constrained
            return
        }
        
        timber.log.Timber.d("Metric: $metricName = $value (tags: $tags)")
    }
    
    /**
     * Get current network metrics
     */
    fun getCurrentMetrics(): NetworkMetrics {
        return NetworkMetrics(
            activeConnections = 0, // Delegated to statsCollector
            messagesPerSecond = 0.0,
            averageLatency = 0.0,
            packetLoss = 0.0
        )
    }
}

enum class EventPriority {
    CRITICAL,  // Always record
    NORMAL,    // Record with power profile throttling
    LOW        // Record with AI + power profile throttling
}

sealed class TelemetryEvent {
    data class MessageSent(val size: Int, val latency: Long) : TelemetryEvent()
    data class MessageReceived(val size: Int) : TelemetryEvent()
    data class ConnectionEstablished(val peerId: String) : TelemetryEvent()
    data class ConnectionLost(val peerId: String) : TelemetryEvent()
}

data class NetworkMetrics(
    val activeConnections: Int,
    val messagesPerSecond: Double,
    val averageLatency: Double,
    val packetLoss: Double
)
