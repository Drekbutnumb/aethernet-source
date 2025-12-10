package com.aethernet.network.transport

import com.aethernet.core.TransportType

data class PowerProfile(
    val scanIntervalMs: Long,
    val maxConcurrentConnections: Int,
    val preferredTransports: Set<TransportType>,
    val aiAggressiveness: Double,
    val aiStabilityBias: Double,
    val aiPowerSavingBias: Double,
    val telemetryFrequency: Double,
    val backgroundTaskThrottle: Double
) {
    companion object {
        val HIGH_PERFORMANCE = PowerProfile(
            scanIntervalMs = 5000L,
            maxConcurrentConnections = 20,
            preferredTransports = setOf(
                TransportType.WIFI_DIRECT,
                TransportType.WIFI_AWARE,
                TransportType.BLUETOOTH_CLASSIC,
                TransportType.BLUETOOTH_LE,
                        TransportType.NEARBY_CONNECTIONS
            ),
            aiAggressiveness = 0.8,
            aiStabilityBias = 0.3,
            aiPowerSavingBias = 0.1,
            telemetryFrequency = 1.0,
            backgroundTaskThrottle = 0.0
        )

        val BALANCED = PowerProfile(
            scanIntervalMs = 15000L,
            maxConcurrentConnections = 10,
            preferredTransports = setOf(
                TransportType.WIFI_DIRECT,
                TransportType.BLUETOOTH_CLASSIC,
                TransportType.NEARBY_CONNECTIONS
            ),
            aiAggressiveness = 0.5,
            aiStabilityBias = 0.5,
            aiPowerSavingBias = 0.3,
            telemetryFrequency = 0.5,
            backgroundTaskThrottle = 0.2
        )

        val POWER_SAVER = PowerProfile(
            scanIntervalMs = 30000L,
            maxConcurrentConnections = 5,
            preferredTransports = setOf(
                TransportType.BLUETOOTH_LE,
                        TransportType.NEARBY_CONNECTIONS
            ),
            aiAggressiveness = 0.3,
            aiStabilityBias = 0.7,
            aiPowerSavingBias = 0.6,
            telemetryFrequency = 0.25,
            backgroundTaskThrottle = 0.5
        )

        val ULTRA_SAVER = PowerProfile(
            scanIntervalMs = 60000L,
            maxConcurrentConnections = 2,
            preferredTransports = setOf(TransportType.BLUETOOTH_LE),
            aiAggressiveness = 0.1,
            aiStabilityBias = 0.9,
            aiPowerSavingBias = 0.9,
            telemetryFrequency = 0.1,
            backgroundTaskThrottle = 0.8
        )
    }
}