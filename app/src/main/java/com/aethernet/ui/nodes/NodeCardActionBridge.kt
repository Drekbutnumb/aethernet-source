package com.aethernet.ui.components

import com.aethernet.models.ConnectionRequest
import com.aethernet.models.DiscoveredDevice
import com.aethernet.models.TrustedFriend
import com.aethernet.ui.discovery.DiscoveryAction

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NODE CARD ACTION BRIDGE
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Converts NodeCardAction to the legacy DiscoveryAction system.
 * This allows UniversalNodeCard to work with existing DiscoveryViewModel.
 *
 * Eventually the DiscoveryViewModel should be refactored to use FriendsService
 * directly, but this bridge allows gradual migration.
 */

/**
 * Create a handler that converts NodeCardAction to DiscoveryAction
 */
fun createNodeCardActionHandler(
    discoveredDevices: Map<String, DiscoveredDevice>,
    trustedFriends: Map<String, TrustedFriend>,
    connectionRequests: Map<String, ConnectionRequest>,
    onDiscoveryAction: (DiscoveryAction) -> Unit,
    onNavigateToProfile: (String) -> Unit
): (NodeCardAction) -> Unit {
    return { action ->
        when (action) {
            is NodeCardAction.TapCard -> {
                onNavigateToProfile(action.node.nodeId)
            }

            is NodeCardAction.ViewProfile -> {
                onNavigateToProfile(action.node.nodeId)
            }

            is NodeCardAction.SendFriendRequest -> {
                // Find the DiscoveredDevice and dispatch connect action
                discoveredDevices[action.node.nodeId]?.let { device ->
                    onDiscoveryAction(DiscoveryAction.ConnectToDevice(device))
                }
            }

            is NodeCardAction.AcceptRequest -> {
                // Find the ConnectionRequest and dispatch accept action
                connectionRequests[action.node.requestId]?.let { request ->
                    onDiscoveryAction(DiscoveryAction.AcceptRequest(request))
                } ?: connectionRequests.values.find { it.deviceId == action.node.nodeId }?.let { request ->
                    onDiscoveryAction(DiscoveryAction.AcceptRequest(request))
                }
            }

            is NodeCardAction.RejectRequest -> {
                // Find the ConnectionRequest and dispatch decline action
                connectionRequests[action.node.requestId]?.let { request ->
                    onDiscoveryAction(DiscoveryAction.DeclineRequest(request))
                } ?: connectionRequests.values.find { it.deviceId == action.node.nodeId }?.let { request ->
                    onDiscoveryAction(DiscoveryAction.DeclineRequest(request))
                }
            }

            is NodeCardAction.CancelRequest -> {
                // Cancel outgoing request
                connectionRequests[action.node.requestId]?.let { request ->
                    onDiscoveryAction(DiscoveryAction.CancelRequest(request))
                }
            }

            is NodeCardAction.Ping -> {
                // Ping friend
                trustedFriends[action.node.nodeId]?.let { friend ->
                    onDiscoveryAction(DiscoveryAction.PingFriend(friend))
                }
            }

            is NodeCardAction.RemoveFriend -> {
                // Remove friend
                trustedFriends[action.node.nodeId]?.let { friend ->
                    onDiscoveryAction(DiscoveryAction.RemoveFriend(friend))
                }
            }

            is NodeCardAction.Message -> {
                // Navigate to chat - this should be handled by onNavigateToProfile
                // but with a different destination
                onNavigateToProfile(action.node.nodeId)
            }

            is NodeCardAction.Block -> {
                // Block is not supported in legacy DiscoveryAction
                // Would need FriendsService.blockUser() - navigate to profile instead
                onNavigateToProfile(action.node.nodeId)
            }

            is NodeCardAction.Unblock -> {
                // Unblock is not supported in legacy DiscoveryAction
                onNavigateToProfile(action.node.nodeId)
            }

            else -> { /* UI-only actions: CollapseCard, ExpandCard, CopyNodeId, Report, ShareNode */ }
        }
    }
}

/**
 * Simpler version that just handles navigation and basic actions
 */
fun createSimpleNodeCardHandler(
    onDiscoveryAction: (DiscoveryAction) -> Unit,
    onNavigateToProfile: (String) -> Unit,
    findDevice: (String) -> DiscoveredDevice?,
    findFriend: (String) -> TrustedFriend?,
    findRequest: (String) -> ConnectionRequest?
): (NodeCardAction) -> Unit {
    return { action ->
        when (action) {
            is NodeCardAction.TapCard -> onNavigateToProfile(action.node.nodeId)
            is NodeCardAction.ViewProfile -> onNavigateToProfile(action.node.nodeId)

            is NodeCardAction.SendFriendRequest -> {
                findDevice(action.node.nodeId)?.let {
                    onDiscoveryAction(DiscoveryAction.ConnectToDevice(it))
                }
            }

            is NodeCardAction.AcceptRequest -> {
                findRequest(action.node.nodeId)?.let {
                    onDiscoveryAction(DiscoveryAction.AcceptRequest(it))
                }
            }

            is NodeCardAction.RejectRequest -> {
                findRequest(action.node.nodeId)?.let {
                    onDiscoveryAction(DiscoveryAction.DeclineRequest(it))
                }
            }

            is NodeCardAction.CancelRequest -> {
                findRequest(action.node.nodeId)?.let {
                    onDiscoveryAction(DiscoveryAction.CancelRequest(it))
                }
            }

            is NodeCardAction.Ping -> {
                findFriend(action.node.nodeId)?.let {
                    onDiscoveryAction(DiscoveryAction.PingFriend(it))
                }
            }

            is NodeCardAction.RemoveFriend -> {
                findFriend(action.node.nodeId)?.let {
                    onDiscoveryAction(DiscoveryAction.RemoveFriend(it))
                }
            }

            is NodeCardAction.Message -> onNavigateToProfile(action.node.nodeId)
            is NodeCardAction.Block -> onNavigateToProfile(action.node.nodeId)
            is NodeCardAction.Unblock -> onNavigateToProfile(action.node.nodeId)

            else -> { /* UI-only actions */ }
        }
    }
}