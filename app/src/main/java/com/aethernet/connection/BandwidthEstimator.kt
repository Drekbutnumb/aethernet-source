package com.aethernet.network.connection

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.max
import timber.log.Timber



/**
 * Real Bandwidth Estimator
 * 
 * Uses sliding window approach with weighted moving average
 * to estimate actual throughput based on packet size, RTT, and success rate.
 */
class BandwidthEstimator {
    
    private data class Sample(
        val timestamp: Long,
        val bytesTransferred: Long,
        val durationMs: Long,
        val rttMs: Long,
        val success: Boolean
    )
    
    private val samples = ConcurrentLinkedQueue<Sample>()
    private val maxSamples = 100
    private val windowMs = 60000L // 1 minute window
    
    /**
     * Record a data transfer sample
     */
    fun recordTransfer(
        bytesTransferred: Long,
        durationMs: Long,
        rttMs: Long,
        success: Boolean
    ) {
        val sample = Sample(
            timestamp = System.currentTimeMillis(),
            bytesTransferred = bytesTransferred,
            durationMs = max(durationMs, 1L), // Avoid division by zero
            rttMs = rttMs,
            success = success
        )
        
        samples.offer(sample)
        
        // Keep only recent samples
        // Keep only recent samples
        while (samples.size > maxSamples) {
            samples.poll()
        }
        
        // Remove old samples outside window
        // Remove old samples outside window
        val now = System.currentTimeMillis()
        while (samples.peek()?.let { now - it.timestamp > windowMs } == true) {
            samples.poll()
        }
    }
    
    /**
     * Estimate current throughput in bytes per second
     * 
     * Algorithm:
     * 1. Filter samples within time window
     * 2. Weight recent samples more heavily
     * 3. Factor in success rate
     * 4. Apply RTT penalty for high-latency connections
     */
    fun estimateThroughput(): Long {
        val recentSamples = samples.toList()
        
        if (recentSamples.isEmpty()) {
            return 100_000L // Default 100 KB/s for new connections
        }
        
        val now = System.currentTimeMillis()
        var totalWeightedThroughput = 0.0
        var totalWeight = 0.0
        
        recentSamples.forEach { sample ->
            if (!sample.success) return@forEach // Skip failed transfers
            
            // Calculate raw throughput for this sample
            // Calculate raw throughput for this sample
            val throughputBps = (sample.bytesTransferred * 1000.0) / sample.durationMs
            
            // Time-based weight (more recent = higher weight)
            // Time-based weight (more recent = higher weight)
            val age = now - sample.timestamp
            val timeWeight = kotlin.math.exp(-age / 10000.0) // Exponential decay
            
            // RTT penalty (high RTT = lower effective throughput)
            // RTT penalty (high RTT = lower effective throughput)
            val rttPenalty = 1.0 / (1.0 + sample.rttMs / 1000.0)
            
            val weight = timeWeight * rttPenalty
            totalWeightedThroughput += throughputBps * weight
            totalWeight += weight
        }
        
        val estimatedThroughput = if (totalWeight > 0) {
            (totalWeightedThroughput / totalWeight).toLong()
        } else {
            100_000L // Fallback
            100_000L // Fallback
        }
        
        // Apply success rate adjustment
        // Apply success rate adjustment
        val successRate = calculateSuccessRate()
        val adjusted = (estimatedThroughput * successRate).toLong()
        
        Timber.d("Bandwidth estimate: ${adjusted / 1000} KB/s (success rate: ${(successRate * 100).toInt()}%)")
        
        return max(adjusted, 10_000L) // Minimum 10 KB/s
    }
    
    /**
     * Calculate packet loss rate
     */
    fun estimatePacketLoss(): Float {
        val recentSamples = samples.toList()
        
        if (recentSamples.isEmpty()) return 0.0f
        
        val totalPackets = recentSamples.size
        val failedPackets = recentSamples.count { !it.success }
        
        return failedPackets.toFloat() / totalPackets
    }
    
    /**
     * Get average RTT from recent samples
     */
    fun getAverageRtt(): Long {
        val recentSamples = samples.filter { it.success }.toList()
        
        if (recentSamples.isEmpty()) return 100L // Default RTT
        
        return recentSamples.map { it.rttMs }.average().toLong()
    }
    
    private fun calculateSuccessRate(): Double {
        val recentSamples = samples.toList()
        
        if (recentSamples.isEmpty()) return 1.0
        
        val successCount = recentSamples.count { it.success }
        return successCount.toDouble() / recentSamples.size
    }
    
    /**
     * Clear all samples (e.g., after transport switch)
     */
    fun reset() {
        samples.clear()
    }
}
