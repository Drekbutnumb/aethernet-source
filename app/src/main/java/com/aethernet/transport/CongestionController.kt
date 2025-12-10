package com.aethernet.network.transport

import com.aethernet.core.TransportType
import com.aethernet.network.monitoring.TelemetryPipeline
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*



@Singleton
class CongestionController @Inject constructor(
    private val telemetry: TelemetryPipeline,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    private val nodeBandwidth = ConcurrentHashMap<String, BandwidthTracker>(256)
    private val transportLoad = ConcurrentHashMap<TransportType, AtomicInteger>(8)
    private val congestionThreshold = 0.85
    
    data class BandwidthTracker(
        val bytesSent: AtomicLong = AtomicLong(0),
        val bytesReceived: AtomicLong = AtomicLong(0),
        val windowStart: AtomicLong = AtomicLong(System.currentTimeMillis()),
        val queuedMessages: AtomicInteger = AtomicInteger(0)
    ) {
        fun getCongestionLevel(): Double {
            val elapsed = System.currentTimeMillis() - windowStart.get()
            if (elapsed < 1000) return 0.0
            
            val kbps = (bytesSent.get() * 8) / elapsed
            val maxKbps = 10000.0
            return (kbps / maxKbps).coerceIn(0.0, 1.0)
        }
    }
    
    fun recordSend(nodeId: String, bytes: Int) {
        val tracker = nodeBandwidth.getOrPut(nodeId) { BandwidthTracker() }
        tracker.bytesSent.addAndGet(bytes.toLong())
        
        if (tracker.getCongestionLevel() > congestionThreshold) {
            scope.launch {
                telemetry.recordEvent("congestion_detected", mapOf(
                    "node" to nodeId,
                    "level" to tracker.getCongestionLevel().toString()
                ))
            }
        }
    }
    
    fun recordReceive(nodeId: String, bytes: Int) {
        nodeBandwidth.getOrPut(nodeId) { BandwidthTracker() }
            .bytesReceived.addAndGet(bytes.toLong())
    }
    
    fun isCongested(nodeId: String): Boolean {
        return nodeBandwidth[nodeId]?.getCongestionLevel() ?: 0.0 > congestionThreshold
    }
    
    fun getRecommendedTransport(nodeId: String, current: TransportType): TransportType {
        if (!isCongested(nodeId)) return current

        return when (current) {
            TransportType.WIFI_DIRECT -> TransportType.BLUETOOTH_LE
            TransportType.BLUETOOTH_CLASSIC -> TransportType.BLUETOOTH_LE
            else -> current
        }
    }
    
    fun incrementQueue(nodeId: String) {
        nodeBandwidth.getOrPut(nodeId) { BandwidthTracker() }
            .queuedMessages.incrementAndGet()
    }
    
    fun decrementQueue(nodeId: String) {
        nodeBandwidth[nodeId]?.queuedMessages?.decrementAndGet()
    }
    
    fun shouldBackoff(nodeId: String): Boolean {
        val tracker = nodeBandwidth[nodeId] ?: return false
        return tracker.queuedMessages.get() > 50
    }
    
    fun resetWindow() {
        nodeBandwidth.values.forEach { 
            it.bytesSent.set(0)
            it.bytesReceived.set(0)
            it.windowStart.set(System.currentTimeMillis())
        }
    }
}
