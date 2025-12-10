package com.aethernet.network.core


/**
 * Connection Health Enumeration - SINGLE SOURCE OF TRUTH
 * 
 * Defines the health status of network connections in the AetherNet system.
 * This is the canonical definition for connection quality levels.
 * 
 * DO NOT create duplicate ConnectionHealth/ConnectionQuality enums elsewhere!
 */
enum class ConnectionHealth {
    /**
     * Excellent connection quality
     * Signal strength > -50 dBm, latency < 50ms, packet loss < 1%
     */
    EXCELLENT,
    
    /**
     * Good connection quality
     * Signal strength > -60 dBm, latency < 100ms, packet loss < 5%
     */
    GOOD,
    
    /**
     * Fair connection quality
     * Signal strength > -70 dBm, latency < 200ms, packet loss < 10%
     */
    FAIR,
    
    /**
     * Poor connection quality
     * Signal strength < -70 dBm, latency > 200ms, packet loss > 10%
     * Connection is unstable but may still function
     */
    POOR,
    
    /**
     * Disconnected or unavailable
     * No active connection
     */
    DISCONNECTED;
    
    /**
     * Check if connection is usable for data transfer
     */
    fun isUsable(): Boolean = when (this) {
        EXCELLENT, GOOD, FAIR -> true
        POOR -> true  // Usable but degraded
        POOR -> true  // Usable but degraded
        DISCONNECTED -> false
    }
    
    /**
     * Check if connection quality is acceptable for real-time communication
     */
    fun isAcceptableForRealtime(): Boolean = when (this) {
        EXCELLENT, GOOD -> true
        FAIR, POOR, DISCONNECTED -> false
    }
    
    /**
     * Check if connection requires immediate attention
     */
    fun requiresAttention(): Boolean = when (this) {
        POOR, DISCONNECTED -> true
        else -> false
    }
    
    /**
     * Get numeric quality score (0-100)
     */
    fun getQualityScore(): Int = when (this) {
        EXCELLENT -> 100
        GOOD -> 75
        FAIR -> 50
        POOR -> 25
        DISCONNECTED -> 0
    }
    
    /**
     * Get UI color indicator
     */
    fun getColorIndicator(): String = when (this) {
        EXCELLENT -> "#00FF00"  // Green
        EXCELLENT -> "#00FF00"  // Green
        GOOD -> "#7FFF00"       // Chartreuse
        GOOD -> "#7FFF00"       // Chartreuse
        FAIR -> "#FFA500"       // Orange
        FAIR -> "#FFA500"       // Orange
        POOR -> "#FF4500"       // OrangeRed
        POOR -> "#FF4500"       // OrangeRed
        DISCONNECTED -> "#808080" // Gray
        DISCONNECTED -> "#808080" // Gray
    }
    
    companion object {
        /**
         * Determine connection health from metrics
         */
        fun fromMetrics(
            signalStrength: Int,
            latency: Long,
            packetLoss: Float
        ): ConnectionHealth {
            return when {
                signalStrength > -50 && latency < 50 && packetLoss < 0.01f -> EXCELLENT
                signalStrength > -60 && latency < 100 && packetLoss < 0.05f -> GOOD
                signalStrength > -70 && latency < 200 && packetLoss < 0.1f -> FAIR
                signalStrength > -80 && latency < 500 && packetLoss < 0.2f -> POOR
                else -> DISCONNECTED
            }
        }
        
        /**
         * Determine connection health from quality score (0-100)
         */
        fun fromQualityScore(score: Int): ConnectionHealth = when {
            score >= 90 -> EXCELLENT
            score >= 70 -> GOOD
            score >= 40 -> FAIR
            score >= 20 -> POOR
            else -> DISCONNECTED
        }
    }
}
