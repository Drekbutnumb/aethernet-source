package com.aethernet.ui.home

import com.aethernet.NodeType
import com.aethernet.NodeStatus
import com.aethernet.ThreatLevel
import com.aethernet.MeshConnectionType

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * HOME UI MODELS - SINGLE SOURCE OF TRUTH
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Shared UI models for Home screen and related components.
 * All UI components should import from this file.
 *
 * Uses canonical types from com.aethernet for NodeType, NodeStatus, etc.
 */

/**
 * Mesh network state for dashboard display
 */
data class MeshNetworkState(
    val isActive: Boolean = false,
    val connectionType: MeshConnectionType = MeshConnectionType.OFFLINE,
    val threatLevel: ThreatLevel = ThreatLevel.NONE,
    val meshSize: Int = 0,
    val activeNodes: Int = 0,
    val uptime: Long = 0L,
    val isCombatMode: Boolean = false,
    val networkMode: com.aethernet.combat.CombatMode = com.aethernet.combat.CombatMode.NORMAL
)

/**
 * System metrics for dashboard display
 */
data class SystemMetrics(
    val signalStrength: Float = 0f,
    val latency: Int = 0,
    val meshIntegrity: Float = 1f,
    val packetLoss: Float = 0f,
    val cpuUsage: Float = 0f,
    val memoryUsage: Float = 0f,
    val batteryLevel: Int = 100,
    val bandwidth: Float = 0f
)

/**
 * Mesh node for UI display (enriched from backend data)
 */
data class MeshNode(
    val id: String,
    val name: String,
    val type: NodeType = NodeType.DEVICE,
    val status: NodeStatus = NodeStatus.OFFLINE,
    val signalStrength: Float = 0f,
    val lastSeen: Long = 0L,
    val distance: Float? = null,
    val batteryLevel: Int? = null,
    val isFriend: Boolean = false,
    val isEncrypted: Boolean = true,
    val aiReliabilityScore: Float = 0.5f
)

/**
 * Recent activity for activity feed
 */
data class RecentActivity(
    val timestamp: Long,
    val type: ActivityType,
    val message: String,
    val severity: ActivitySeverity
)

/**
 * Activity type enum for activity feed
 */
enum class ActivityType {
    JOIN, DISCONNECT, MESSAGE, ALERT, SYSTEM
}

/**
 * Activity severity for activity feed
 */
enum class ActivitySeverity {
    INFO, WARNING, CRITICAL
}