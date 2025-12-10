package com.aethernet.policy

import com.aethernet.core.MessagePriority
import com.aethernet.gateway.NodeId
import com.aethernet.core.TransportType
import com.aethernet.network.routing.Route
import com.aethernet.policy.manager.PolicyManager
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * PolicyEnforcement - Policy enforcement layer for AetherNet+
 *
 * Enforces network policies for:
 * - Messaging (size limits, rate limits, peer permissions)
 * - File transfer (size limits, bandwidth quotas, peer permissions)
 * - Routing (hop count limits, route permissions)
 * - Transport (combat mode restrictions, cost checks)
 *
 * All enforcement logic delegates to PolicyManager for decision-making.
 */
@Singleton
class PolicyEnforcement @Inject constructor(
    private val policyManager: PolicyManager
) {

    // ─────────────────────────────────────────────────────────────
    // MESSAGING
    // ─────────────────────────────────────────────────────────────

    /**
     * Backwards-compatible variant (no priority)
     */
    suspend fun enforceMessaging(
        senderId: NodeId,
        receiverId: NodeId,
        size: Int
    ): Boolean = enforceMessaging(
        senderId = senderId,
        receiverId = receiverId,
        size = size,
        priority = MessagePriority.NORMAL
    )

    /**
     * Enforce messaging policy with priority awareness.
     *
     * Checks:
     * 1. Can send message to receiver (peer reputation, capabilities, etc.)
     * 2. Message size within limits (tier / link quality aware)
     * 3. Rate limit not exceeded
     */
    suspend fun enforceMessaging(
        senderId: NodeId,
        receiverId: NodeId,
        size: Int,
        priority: MessagePriority
    ): Boolean {
        // NodeId is a String typealias, use directly
        if (!policyManager.canSendMessage(receiverId, size, priority)) return false

        // Per-peer, per-priority max size
        if (size > policyManager.getMaxMessageSize(receiverId, priority)) return false

        // Per-sender rate limiting
        return policyManager.checkRateLimit(senderId)
    }

    // ─────────────────────────────────────────────────────────────
    // FILE TRANSFER
    // ─────────────────────────────────────────────────────────────

    /**
     * Enforce file transfer policy
     *
     * Checks:
     * 1. Can send file to receiver (with error handling)
     * 2. File size within limits
     * 3. Bandwidth quota not exceeded
     */
    suspend fun enforceFileTransfer(
        senderId: NodeId,
        receiverId: NodeId,
        fileSize: Long
    ): Boolean {
        // Check if sender can send files to receiver with error handling
        try {
            if (!policyManager.canSendFile(receiverId)) return false
        } catch (e: Exception) {
            Timber.e(e, "File policy check failed")
            return false
        }

        // Check file size limits
        if (fileSize > policyManager.getMaxFileSize()) return false

        // Check bandwidth quota
        return policyManager.checkBandwidthQuota(senderId, fileSize)
    }

    // ─────────────────────────────────────────────────────────────
    // ROUTING
    // ─────────────────────────────────────────────────────────────

    /**
     * Backwards-compatible variant (no explicit priority)
     */
    suspend fun enforceRouting(route: Route): Boolean =
        enforceRouting(route, MessagePriority.NORMAL)

    /**
     * Enforce routing policy with destination-aware hop limits.
     *
     * Checks:
     * 1. Hop count within limits (can be tuned per destination)
     * 2. Route to destination is allowed
     */
    suspend fun enforceRouting(
        route: Route,
        priority: MessagePriority
    ): Boolean {
        // Destination-aware hop limit
        val maxHops = policyManager.getMaxHops(route.destination, priority)
        if (route.hopCount > maxHops) return false

        // Check if route to destination is permitted
        // route.destination is already a String, no .value needed
        return policyManager.canUseRoute(route.destination)
    }

    // ─────────────────────────────────────────────────────────────
    // TRANSPORT
    // ─────────────────────────────────────────────────────────────

    /**
     * Enforce transport policy
     *
     * Checks:
     * 1. Transport cost within budget (combat mode handled inside PolicyManager / AI)
     */
    suspend fun enforceTransport(
        transport: TransportType,
        cost: Int
    ): Boolean {
        // Let PolicyManager + AI scoring decide how combat mode affects transports.
        // We don't hard-block WIFI_DIRECT here to avoid conflicting with combat-mode boosts.
        return policyManager.checkTransportCost(transport, cost)
    }
}
