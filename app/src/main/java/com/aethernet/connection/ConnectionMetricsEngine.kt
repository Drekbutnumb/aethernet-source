package com.aethernet.network.connection

import com.aethernet.telemetry.TelemetryExtensions
import com.aethernet.network.monitoring.TelemetryPipeline
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber



/**
 * Connection Metrics Engine - Real telemetry emission
 * 
 * Pushes connection metrics to telemetry pipeline for monitoring and analysis
 */
@Singleton
class ConnectionMetricsEngine @Inject constructor(
    private val telemetryPipeline: TelemetryPipeline,
    private val telemetryExtensions: TelemetryExtensions
) {
    
    /**
     * Emit connection metrics for a managed connection
     */
    fun emitConnectionMetrics(
        peerId: String,
        transport: String,
        state: String,
        rttMs: Long,
        throughputBps: Long,
        packetLoss: Float,
        errorCount: Int,
        connectionAge: Long
    ) {
        try {
            // Log to telemetry extensions
            // Log to telemetry extensions
            telemetryExtensions.logConnectionMetric(
                peerId = peerId,
                transport = transport,
                latencyMs = rttMs,
                throughputKbps = throughputBps / 1000.0,
                packetLoss = packetLoss,
                state = state
            )
            
            // Record in telemetry pipeline
            // Record in telemetry pipeline
            telemetryPipeline.recordMetric(
                "connection.rtt",
                rttMs.toDouble(),
                mapOf(
                    "peer" to peerId,
                    "transport" to transport
                )
            )
            
            telemetryPipeline.recordMetric(
                "connection.throughput",
                (throughputBps / 1000).toDouble(), // KB/s
                mapOf(
                    "peer" to peerId,
                    "transport" to transport
                )
            )
            
            telemetryPipeline.recordMetric(
                "connection.packet_loss",
                packetLoss.toDouble(),
                mapOf(
                    "peer" to peerId,
                    "transport" to transport
                )
            )
            
            telemetryPipeline.recordMetric(
                "connection.errors",
                errorCount.toDouble(),
                mapOf(
                    "peer" to peerId,
                    "transport" to transport
                )
            )
            
            telemetryPipeline.recordMetric(
                "connection.age_seconds",
                (connectionAge / 1000).toDouble(),
                mapOf(
                    "peer" to peerId,
                    "transport" to transport
                )
            )
            
            Timber.d("Metrics emitted for connection $peerId: RTT=${rttMs}ms, Throughput=${throughputBps/1000}KB/s, Loss=${(packetLoss*100).toInt()}%")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to emit connection metrics for $peerId")
        }
    }
    
    /**
     * Emit connection state change event
     */
    fun emitConnectionStateChange(
        peerId: String,
        oldState: String,
        newState: String,
        transport: String,
        reason: String? = null
    ) {
        try {
            telemetryExtensions.logConnectionStateChange(
                peerId = peerId,
                oldState = oldState,
                newState = newState,
                transport = transport,
                reason = reason
            )
            
            telemetryPipeline.recordEvent(
                "connection.state_change",
                mapOf(
                    "peer" to peerId,
                    "old_state" to oldState,
                    "new_state" to newState,
                    "transport" to transport,
                    "reason" to (reason ?: "unknown")
                )
            )
            
            Timber.i("Connection state change: $peerId $oldState → $newState ($transport)")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to emit state change for $peerId")
        }
    }
    
    /**
     * Emit connection failure event
     */
    fun emitConnectionFailure(
        peerId: String,
        transport: String,
        reason: String,
        attemptNumber: Int
    ) {
        try {
            telemetryExtensions.logConnectionFailure(
                peerId = peerId,
                transport = transport,
                reason = reason,
                attemptNumber = attemptNumber
            )
            
            telemetryPipeline.recordEvent(
                "connection.failure",
                mapOf(
                    "peer" to peerId,
                    "transport" to transport,
                    "reason" to reason,
                    "attempt" to attemptNumber
                )
            )
            
            Timber.w("Connection failure: $peerId on $transport (attempt $attemptNumber): $reason")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to emit connection failure for $peerId")
        }
    }
    
    /**
     * Emit migration event
     */
    fun emitMigrationEvent(
        peerId: String,
        fromTransport: String,
        toTransport: String,
        reason: String,
        messagesBuffered: Int
    ) {
        try {
            telemetryPipeline.recordEvent(
                "connection.migration",
                mapOf(
                    "peer" to peerId,
                    "from_transport" to fromTransport,
                    "to_transport" to toTransport,
                    "reason" to reason,
                    "buffered_messages" to messagesBuffered
                )
            )
            
            Timber.i("Connection migrated: $peerId $fromTransport → $toTransport (reason: $reason, buffered: $messagesBuffered)")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to emit migration event for $peerId")
        }
    }
}
