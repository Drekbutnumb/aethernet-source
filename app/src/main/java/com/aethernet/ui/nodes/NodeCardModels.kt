package com.aethernet.ui.components

import androidx.compose.ui.graphics.Color
import com.aethernet.AppColors
import com.aethernet.core.TransportType
import com.aethernet.network.transport.FriendDiscoveryStatus
import com.aethernet.data.entities.FriendshipStatus

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NODE CARD UNIFIED DATA MODELS
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Single source of truth for node card data across the entire application.
 * These models unify:
 * - DiscoveredDevice (DiscoveryModels.kt)
 * - DiscoveredNode (MessagingUIPolished.kt)
 * - DiscoveredPeerUI (DiscoveryRepository.kt)
 * - DiscoveredPeerInfo (FriendAwareDiscoveryService.kt)
 * - TrustedFriend (DiscoveryModels.kt)
 * - TrustedFriendUI (DiscoveryRepository.kt)
 * - FriendEntity (database)
 */

// ═══════════════════════════════════════════════════════════════════════════════
// RELATIONSHIP STATUS
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Unified relationship status for any node in the network
 */
enum class NodeRelationship {
    STRANGER,           // Unknown node, can send friend request
    FRIEND,             // Accepted mutual friend
    PENDING_OUTGOING,   // We sent request, waiting for their response
    PENDING_INCOMING,   // They sent request, waiting for our decision
    BLOCKED;            // We blocked this node

    fun toFriendshipStatus(): FriendshipStatus? = when (this) {
        STRANGER -> null
        FRIEND -> FriendshipStatus.ACCEPTED
        PENDING_OUTGOING -> FriendshipStatus.PENDING_OUTGOING
        PENDING_INCOMING -> FriendshipStatus.PENDING_INCOMING
        BLOCKED -> FriendshipStatus.BLOCKED
    }

    fun getDisplayName(): String = when (this) {
        STRANGER -> "STRANGER"
        FRIEND -> "FRIEND"
        PENDING_OUTGOING -> "REQUEST SENT"
        PENDING_INCOMING -> "WANTS TO CONNECT"
        BLOCKED -> "BLOCKED"
    }

    fun getColor(): Color = when (this) {
        STRANGER -> AppColors.TextSecondary
        FRIEND -> AppColors.MeshActive
        PENDING_OUTGOING -> AppColors.ThreatLow
        PENDING_INCOMING -> AppColors.AccentBlue
        BLOCKED -> AppColors.ThreatHigh
    }

    companion object {
        fun fromFriendDiscoveryStatus(status: FriendDiscoveryStatus): NodeRelationship = when (status) {
            FriendDiscoveryStatus.STRANGER -> STRANGER
            FriendDiscoveryStatus.FRIEND -> FRIEND
            FriendDiscoveryStatus.PENDING_OUTGOING -> PENDING_OUTGOING
            FriendDiscoveryStatus.PENDING_INCOMING -> PENDING_INCOMING
            FriendDiscoveryStatus.BLOCKED -> BLOCKED
        }

        fun fromFriendshipStatus(status: FriendshipStatus?): NodeRelationship = when (status) {
            null -> STRANGER
            FriendshipStatus.ACCEPTED -> FRIEND
            FriendshipStatus.PENDING_OUTGOING -> PENDING_OUTGOING
            FriendshipStatus.PENDING_INCOMING -> PENDING_INCOMING
            FriendshipStatus.PENDING_CONFIRM -> PENDING_OUTGOING // Treat as pending outgoing
            FriendshipStatus.BLOCKED -> BLOCKED
            FriendshipStatus.REMOVED -> STRANGER
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// NODE DEVICE TYPE
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Type of device the node is running on
 */
enum class NodeDeviceType {
    PHONE,
    TABLET,
    LAPTOP,
    WATCH,
    RELAY,      // Infrastructure relay node
    GATEWAY,    // Internet bridge gateway
    UNKNOWN;

    fun getEmoji(): String = when (this) {
        PHONE -> "📱"
        TABLET -> "📲"
        LAPTOP -> "💻"
        WATCH -> "⌚"
        RELAY -> "📡"
        GATEWAY -> "🌐"
        UNKNOWN -> "📟"
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// UNIFIED NODE DATA
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Unified data model for any node displayed in a card.
 * Used by UniversalNodeCard across all screens.
 */
data class UnifiedNodeData(
    // Core identity
    val nodeId: String,
    val displayName: String,
    val avatar: String? = null,          // Emoji or null for default icon
    val publicKey: String? = null,       // For friend requests

    // Relationship
    val relationship: NodeRelationship = NodeRelationship.STRANGER,
    val requestId: String? = null,       // For pending requests

    // Connection info
    val isOnline: Boolean = false,
    val transportType: TransportType? = null,
    val signalStrength: Float = 0f,      // 0.0 - 1.0
    val latencyMs: Int? = null,
    val distance: String? = null,        // "12m", "1.2km", etc.

    // Device info
    val deviceType: NodeDeviceType = NodeDeviceType.UNKNOWN,
    val batteryLevel: Int? = null,       // 0-100

    // AI/Trust info
    val aiReliabilityScore: Float = 0.5f, // 0.0 - 1.0
    val isEncrypted: Boolean = true,

    // Timestamps
    val lastSeenAt: Long = System.currentTimeMillis(),
    val discoveredAt: Long = System.currentTimeMillis(),
    val friendSince: Long? = null,       // Only for friends

    // Stats (for friends)
    val messagesExchanged: Int = 0,
    val filesShared: Int = 0,

    // Flags
    val isFavorite: Boolean = false,
    val isMuted: Boolean = false
) {
    val shortId: String get() = if (nodeId.length > 8) nodeId.take(8) else nodeId

    val isStranger: Boolean get() = relationship == NodeRelationship.STRANGER
    val isFriend: Boolean get() = relationship == NodeRelationship.FRIEND
    val isPending: Boolean get() = relationship in listOf(
        NodeRelationship.PENDING_OUTGOING,
        NodeRelationship.PENDING_INCOMING
    )
    val isBlocked: Boolean get() = relationship == NodeRelationship.BLOCKED
    val isPendingIncoming: Boolean get() = relationship == NodeRelationship.PENDING_INCOMING
    val isPendingOutgoing: Boolean get() = relationship == NodeRelationship.PENDING_OUTGOING

    val canSendFriendRequest: Boolean get() = relationship == NodeRelationship.STRANGER
    val canAcceptRequest: Boolean get() = relationship == NodeRelationship.PENDING_INCOMING
    val canMessage: Boolean get() = relationship == NodeRelationship.FRIEND
    val canBlock: Boolean get() = relationship != NodeRelationship.BLOCKED
    val canUnblock: Boolean get() = relationship == NodeRelationship.BLOCKED
}

// ═══════════════════════════════════════════════════════════════════════════════
// CARD DISPLAY MODE
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * How the card should be displayed
 */
enum class NodeCardStyle {
    COMPACT,    // Small card for horizontal lists (160dp wide)
    STANDARD,   // Normal card for vertical lists (full width)
    EXPANDED,   // Large card with more details
    AVATAR_ONLY // Just the avatar circle (for friend rows)
}

// ═══════════════════════════════════════════════════════════════════════════════
// CARD ACTIONS
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Actions that can be performed from a node card
 */
sealed class NodeCardAction {
    data class TapCard(val node: UnifiedNodeData) : NodeCardAction()
    data class SendFriendRequest(val node: UnifiedNodeData) : NodeCardAction()
    data class AcceptRequest(val node: UnifiedNodeData) : NodeCardAction()
    data class RejectRequest(val node: UnifiedNodeData) : NodeCardAction()
    data class CancelRequest(val node: UnifiedNodeData) : NodeCardAction()
    data class Message(val node: UnifiedNodeData) : NodeCardAction()
    data class Ping(val node: UnifiedNodeData) : NodeCardAction()
    data class Block(val node: UnifiedNodeData) : NodeCardAction()
    data class Unblock(val node: UnifiedNodeData) : NodeCardAction()
    data class RemoveFriend(val node: UnifiedNodeData) : NodeCardAction()
    data class ViewProfile(val node: UnifiedNodeData) : NodeCardAction()
    data class CopyNodeId(val node: UnifiedNodeData) : NodeCardAction()
    data class ShareNode(val node: UnifiedNodeData) : NodeCardAction()
    data class Report(val node: UnifiedNodeData) : NodeCardAction()
    data class ExpandCard(val node: UnifiedNodeData) : NodeCardAction()
    data class CollapseCard(val node: UnifiedNodeData) : NodeCardAction()
}

// ═══════════════════════════════════════════════════════════════════════════════
// PROFILE SECTIONS
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * What sections to show in the profile based on relationship
 */
data class ProfileSections(
    val showConnectionInfo: Boolean = true,
    val showAiScore: Boolean = true,
    val showEncryptionInfo: Boolean = true,
    val showStats: Boolean = false,
    val showAddFriend: Boolean = false,
    val showAcceptReject: Boolean = false,
    val showMessageButton: Boolean = false,
    val showRemoveFriend: Boolean = false,
    val showBlockButton: Boolean = false,
    val showUnblockButton: Boolean = false,
    val showCancelRequest: Boolean = false
) {
    companion object {
        fun forRelationship(relationship: NodeRelationship): ProfileSections = when (relationship) {
            NodeRelationship.STRANGER -> ProfileSections(
                showAddFriend = true,
                showBlockButton = true
            )
            NodeRelationship.FRIEND -> ProfileSections(
                showStats = true,
                showMessageButton = true,
                showRemoveFriend = true,
                showBlockButton = true
            )
            NodeRelationship.PENDING_OUTGOING -> ProfileSections(
                showCancelRequest = true,
                showBlockButton = true
            )
            NodeRelationship.PENDING_INCOMING -> ProfileSections(
                showAcceptReject = true,
                showBlockButton = true
            )
            NodeRelationship.BLOCKED -> ProfileSections(
                showConnectionInfo = false,
                showAiScore = false,
                showEncryptionInfo = false,
                showUnblockButton = true
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONVERSION EXTENSIONS
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Extension functions to convert existing data models to UnifiedNodeData
 */

// From FriendEntity (database)
fun com.aethernet.data.entities.FriendEntity.toUnifiedNodeData(): UnifiedNodeData {
    return UnifiedNodeData(
        nodeId = oduserId,
        displayName = displayName,
        publicKey = publicKey,
        relationship = NodeRelationship.fromFriendshipStatus(status),
        requestId = requestId,
        isOnline = isOnline,
        lastSeenAt = lastSeenAt,
        friendSince = confirmedAt ?: acceptedAt,
        aiReliabilityScore = trustScore,
        isFavorite = isFavorite,
        isMuted = isMuted
    )
}

// From DiscoveredPeerInfo (FriendAwareDiscoveryService)
fun com.aethernet.discovery.DiscoveredPeerInfo.toUnifiedNodeData(
    displayName: String = "Node-${peerId.takeLast(4)}"
): UnifiedNodeData {
    val transportTypeExtracted = transportInfo["transportType"] as? TransportType
    val signalExtracted = (transportInfo["signalStrength"] as? Number)?.toFloat() ?: 0.5f

    return UnifiedNodeData(
        nodeId = peerId,
        displayName = displayName,
        relationship = NodeRelationship.fromFriendDiscoveryStatus(friendStatus),
        isOnline = isOnline,
        transportType = transportTypeExtracted,
        signalStrength = signalExtracted,
        discoveredAt = discoveredAt,
        lastSeenAt = lastSeenAt
    )
}

// From DiscoveredDevice (DiscoveryModels.kt - used by DiscoveryViewModel)
fun com.aethernet.models.DiscoveredDevice.toUnifiedNodeData(): UnifiedNodeData {
    return UnifiedNodeData(
        nodeId = id,
        displayName = name,
        relationship = if (isTrusted) NodeRelationship.FRIEND else NodeRelationship.STRANGER,
        isOnline = status == com.aethernet.models.DiscoveryStatus.CONNECTED,
        transportType = when (connectionType) {
            com.aethernet.models.ConnectionType.WIFI_DIRECT -> TransportType.WIFI_DIRECT
            com.aethernet.models.ConnectionType.BLE -> TransportType.BLUETOOTH_LE
            com.aethernet.models.ConnectionType.HYBRID -> TransportType.NEARBY_CONNECTIONS
            com.aethernet.models.ConnectionType.OFFLINE -> null
        },
        signalStrength = signalStrength,
        distance = distance?.let { "${it.toInt()}m" },
        deviceType = when (deviceType) {
            com.aethernet.models.DeviceType.PHONE -> NodeDeviceType.PHONE
            com.aethernet.models.DeviceType.TABLET -> NodeDeviceType.TABLET
            com.aethernet.models.DeviceType.LAPTOP -> NodeDeviceType.LAPTOP
            com.aethernet.models.DeviceType.WATCH -> NodeDeviceType.WATCH
            com.aethernet.models.DeviceType.RELAY -> NodeDeviceType.RELAY
            com.aethernet.models.DeviceType.UNKNOWN -> NodeDeviceType.UNKNOWN
        },
        batteryLevel = batteryLevel,
        lastSeenAt = lastSeen,
        discoveredAt = lastSeen
    )
}

// From TrustedFriend (DiscoveryModels.kt - used by DiscoveryViewModel)
fun com.aethernet.models.TrustedFriend.toUnifiedNodeData(): UnifiedNodeData {
    return UnifiedNodeData(
        nodeId = deviceId,
        displayName = name,
        avatar = avatar,
        relationship = NodeRelationship.FRIEND,
        isOnline = isOnline,
        signalStrength = signalStrength ?: 0.5f,
        lastSeenAt = lastSeen,
        isEncrypted = true,
        friendSince = lastSeen // Approximation since we don't have exact data
    )
}

// From ConnectionRequest (DiscoveryModels.kt - used by DiscoveryViewModel)
fun com.aethernet.models.ConnectionRequest.toUnifiedNodeData(): UnifiedNodeData {
    return UnifiedNodeData(
        nodeId = deviceId,
        displayName = deviceName,
        relationship = NodeRelationship.PENDING_INCOMING,
        requestId = id,
        isOnline = true, // They sent a request, so they're online
        discoveredAt = timestamp,
        lastSeenAt = timestamp
    )
}

// From DiscoveredPeerUI (DiscoveryRepository.kt)
fun com.aethernet.ui.discovery.DiscoveredPeerUI.toUnifiedNodeData(): UnifiedNodeData {
    return UnifiedNodeData(
        nodeId = id,
        displayName = name,
        relationship = NodeRelationship.STRANGER,
        isOnline = System.currentTimeMillis() - lastSeen < 60_000,
        transportType = transportType,
        signalStrength = signalStrength,
        aiReliabilityScore = aiScore,
        lastSeenAt = lastSeen
    )
}

// From TrustedFriendUI (DiscoveryRepository.kt)
fun com.aethernet.ui.discovery.TrustedFriendUI.toUnifiedNodeData(): UnifiedNodeData {
    return UnifiedNodeData(
        nodeId = id,
        displayName = name,
        avatar = avatar,
        relationship = NodeRelationship.FRIEND,
        isOnline = isOnline,
        lastSeenAt = lastSeen,
        isEncrypted = true
    )
}
