package com.aethernet.telemetry

import com.aethernet.network.monitoring.TelemetryEvent
import com.aethernet.network.monitoring.TelemetryPipeline
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber



/**
 * Extended telemetry methods for comprehensive event tracking
 * Now integrated with TelemetryAggregator for production-grade analytics
 */
@Singleton
class TelemetryExtensions @Inject constructor(
    private val telemetryPipeline: TelemetryPipeline,
    private val telemetryAggregator: TelemetryAggregator
) {
    
    // ========== Message Events ==========
    // ========== Message Events ==========
    
    suspend fun recordMessageDelivered(messageId: String, attempts: Int) {
        telemetryPipeline.recordEvent(
            TelemetryEvent.MessageSent(
                size = 0,
                latency = attempts * 1000L
            )
        )
        
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordMessage(success = true)
        
        logStructuredEvent("message_delivered", mapOf(
            "message_id" to messageId,
            "attempts" to attempts
        ))
    }
    fun recordCleanup(staleCount: Int, exhaustedCount: Int, completedCount: Int) {
        Timber.d("Cleanup: stale=$staleCount, exhausted=$exhaustedCount, completed=$completedCount")
    }
    suspend fun recordMessageFailed(messageId: String, attempts: Int) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordMessage(success = false)
        
        logStructuredEvent("message_failed", mapOf(
            "message_id" to messageId,
            "attempts" to attempts
        ))
    }
    
    /**
     * Log message delivery with success rate tracking
     */
    fun logMessageDelivery(successRate: Float, latency: Long) {
        logStructuredEvent("message_delivery_metrics", mapOf(
            "success_rate" to successRate,
            "latency_ms" to latency
        ))
    }
    
    // ========== File Transfer Events ==========
    // ========== File Transfer Events ==========
    
    suspend fun recordTransferStart(transferId: String, fileSize: Long) {
        logStructuredEvent("transfer_start", mapOf(
            "transfer_id" to transferId,
            "file_size" to fileSize
        ))
    }
    
    suspend fun recordTransferProgress(transferId: String, progress: Float) {
        if (progress % 0.1f < 0.01f) {
            logStructuredEvent("transfer_progress", mapOf(
                "transfer_id" to transferId,
                "progress" to progress
            ))
        }
    }
    
    suspend fun recordTransferComplete(transferId: String) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordTransfer(transferId, success = true)
        
        logStructuredEvent("transfer_complete", mapOf(
            "transfer_id" to transferId
        ))
    }
    
    suspend fun recordTransferFailed(transferId: String, reason: String) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordTransfer(transferId, success = false)
        
        logStructuredEvent("transfer_failed", mapOf(
            "transfer_id" to transferId,
            "reason" to reason
        ))
    }
    
    /**
     * Log transfer speed for performance monitoring
     */
    fun logTransferSpeed(peerId: String, kbps: Double) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordLatency(peerId, (1000.0 / kbps).toLong())
        
        logStructuredEvent("transfer_speed", mapOf(
            "peer_id" to peerId,
            "kbps" to kbps
        ))
    }
    
    // ========== Mode Change Events ==========
    // ========== Mode Change Events ==========
    
    fun logModeChange(mode: String, timestamp: Long = System.currentTimeMillis()) {
        logStructuredEvent("mode_change", mapOf(
            "mode" to mode,
            "timestamp" to timestamp
        ))
    }
    
    // ========== Policy Enforcement Events ==========
    // ========== Policy Enforcement Events ==========
    
    fun logPolicyEnforcement(policyId: String, allowed: Boolean) {
        logStructuredEvent("policy_enforcement", mapOf(
            "policy_id" to policyId,
            "allowed" to allowed
        ))
    }
    
    // ========== Combat Events ==========
    // ========== Combat Events ==========
    
    fun logCombatEvent(eventType: String, metadata: Map<String, Any>) {
        logStructuredEvent("combat_event", metadata + mapOf("event_type" to eventType))
    }
    
    // ========== Network Topology Events ==========
    // ========== Network Topology Events ==========
    
    fun logTopologyUpdate(nodeCount: Int, timestamp: Long = System.currentTimeMillis()) {
        logStructuredEvent("topology_update", mapOf(
            "node_count" to nodeCount,
            "timestamp" to timestamp
        ))
    }
    
    fun logPeerConnection(peerId: String, transportType: String, connected: Boolean) {
        logStructuredEvent("peer_connection", mapOf(
            "peer_id" to peerId,
            "transport_type" to transportType,
            "connected" to connected
        ))
    }
    
    // ========== Friend Events ==========
    // ========== Friend Events ==========
    
    fun logFriendRequest(requestId: String, requestType: String) {
        logStructuredEvent("friend_request", mapOf(
            "request_id" to requestId,
            "request_type" to requestType
        ))
    }
    
    fun logFriendAdded(userId: String, addMethod: String) {
        logStructuredEvent("friend_added", mapOf(
            "user_id" to userId,
            "add_method" to addMethod
        ))
    }
    
    // ========== Transfer Analytics ==========
    // ========== Transfer Analytics ==========
    
    fun logTransfer(transferId: String, bytesTransferred: Long, durationMs: Long, transportType: String) {
        val throughputKbps = if (durationMs > 0) {
            (bytesTransferred * 8 / durationMs).toDouble() // bits per ms = Kbps
            (bytesTransferred * 8 / durationMs).toDouble() // bits per ms = Kbps
        } else 0.0
        
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordTransfer(transferId, success = true, throughputKbps = throughputKbps)
        
        logStructuredEvent("transfer_analytics", mapOf(
            "transfer_id" to transferId,
            "bytes" to bytesTransferred,
            "duration_ms" to durationMs,
            "throughput_kbps" to throughputKbps,
            "transport" to transportType
        ))
    }
    
    // ========== Policy Decision Logging ==========
    // ========== Policy Decision Logging ==========
    
    fun logPolicyDecision(
        peerId: String,
        transportType: String,
        decision: String,
        reason: String,
        combatMode: String? = null
    ) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordPolicyDecision(approved = decision == "APPROVED")
        
        logStructuredEvent("policy_decision", mapOf(
            "peer_id" to peerId,
            "transport" to transportType,
            "decision" to decision,
            "reason" to reason,
            "combat_mode" to (combatMode ?: "NORMAL")
        ))
    }
    
    /**
     * Log policy enforcement event with result
     */
    fun logPolicyEvent(policyName: String, allowed: Boolean) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordPolicyDecision(approved = allowed)
        
        logStructuredEvent("policy_event", mapOf(
            "policy_name" to policyName,
            "allowed" to allowed
        ))
    }
    
    // ========== Combat Fault Tracking ==========
    // ========== Combat Fault Tracking ==========
    
    fun logCombatModeDuration(mode: String, durationMs: Long, isAbnormal: Boolean = false) {
        logStructuredEvent("combat_mode_duration", mapOf(
            "mode" to mode,
            "duration_ms" to durationMs,
            "abnormal" to isAbnormal
        ))
    }
    
    fun logCombatFault(faultType: String, severity: String, metadata: Map<String, Any> = emptyMap()) {
        logStructuredEvent("combat_fault", metadata + mapOf(
            "fault_type" to faultType,
            "severity" to severity
        ))
    }
    
    // ========== Message Resilience Metrics ==========
    // ========== Message Resilience Metrics ==========
    
    fun logMessageResilience(messageId: String, queuedTimeMs: Long, retryCount: Int) {
        logStructuredEvent("message_resilience", mapOf(
            "message_id" to messageId,
            "queued_time_ms" to queuedTimeMs,
            "retry_count" to retryCount
        ))
    }
    
    // ========== Connection Quality Metrics ==========
    // ========== Connection Quality Metrics ==========
    
    fun logConnectionMetric(
        peerId: String,
        transport: String,
        latencyMs: Long,
        throughputKbps: Double,
        packetLoss: Float,
        state: String
    ) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordLatency(peerId, latencyMs)
        
        logStructuredEvent("connection_metric", mapOf(
            "peer_id" to peerId,
            "transport" to transport,
            "latency_ms" to latencyMs,
            "throughput_kbps" to throughputKbps,
            "packet_loss" to packetLoss,
            "state" to state
        ))
    }
    
    fun logConnectionStateChange(
        peerId: String,
        oldState: String,
        newState: String,
        transport: String,
        reason: String?
    ) {
        logStructuredEvent("connection_state_change", mapOf(
            "peer_id" to peerId,
            "old_state" to oldState,
            "new_state" to newState,
            "transport" to transport,
            "reason" to (reason ?: "unknown")
        ))
    }
    
    fun logConnectionFailure(
        peerId: String,
        transport: String,
        reason: String,
        attemptNumber: Int
    ) {
        logStructuredEvent("connection_failure", mapOf(
            "peer_id" to peerId,
            "transport" to transport,
            "reason" to reason,
            "attempt_number" to attemptNumber
        ))
    }
    
    fun logConnectionQuality(
        peerId: String,
        transportType: String,
        latencyMs: Long,
        packetLoss: Float,
        bandwidth: Long
    ) {
        // Record in aggregator
        // Record in aggregator
        telemetryAggregator.recordLatency(peerId, latencyMs)
        
        logStructuredEvent("connection_quality", mapOf(
            "peer_id" to peerId,
            "transport" to transportType,
            "latency_ms" to latencyMs,
            "packet_loss" to packetLoss,
            "bandwidth" to bandwidth
        ))
    }
    
    // ========== Core Logging ==========
    // ========== Core Logging ==========
    
    private fun logStructuredEvent(eventType: String, metadata: Map<String, Any>) {
        val metadataStr = metadata.entries.joinToString(", ") { "${it.key}=${it.value}" }
        Timber.i("📊 [$eventType] $metadataStr")
    }
}
