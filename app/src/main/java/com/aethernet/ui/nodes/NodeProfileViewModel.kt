package com.aethernet.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.data.entities.FriendEntity
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.discovery.FriendAwareDiscoveryService
import com.aethernet.discovery.DiscoveredPeerInfo
import com.aethernet.friends.service.FriendsService
import com.aethernet.core.TransportType
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.transport.FriendDiscoveryStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NODE PROFILE VIEW MODEL
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * ViewModel for the NodeProfileScreen. Provides:
 * - Node data loading from multiple sources
 * - Friend request actions (send, accept, reject, cancel)
 * - Block/unblock functionality
 * - Friend removal
 * - Real-time online status updates
 *
 * Fully wired to backend services:
 * - FriendsService: Friend management
 * - FriendAwareDiscoveryService: Discovery status
 * - AdaptiveIntelligenceEngine: AI scoring
 * - NodeMapService: Network topology
 * - ConnectionManager: Connectivity info
 */
@HiltViewModel
class NodeProfileViewModel @Inject constructor(
    private val friendsService: FriendsService,
    private val friendAwareDiscovery: FriendAwareDiscoveryService,
    private val aiEngine: AdaptiveIntelligenceEngine,
    private val nodeMapService: NodeMapService,
    private val connectionManager: ConnectionManager
) : ViewModel() {

    // ═══════════════════════════════════════════════════════════════
    // STATE
    // ═══════════════════════════════════════════════════════════════

    private val _uiState = MutableStateFlow(NodeProfileUiState())
    val uiState: StateFlow<NodeProfileUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<NodeProfileEvent>()
    val events: SharedFlow<NodeProfileEvent> = _events.asSharedFlow()

    // ═══════════════════════════════════════════════════════════════
    // LOAD NODE DATA
    // ═══════════════════════════════════════════════════════════════

    /**
     * Load complete node data from all available sources
     */
    fun loadNode(nodeId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            try {
                // Try to get from friends database first
                val friendEntity = friendsService.getFriend(nodeId)

                // Get from discovery service
                val discoveredPeer = friendAwareDiscovery.discoveredPeers.value[nodeId]

                // Get AI score
                val aiScore = try {
                    aiEngine.scoreNode(nodeId).toFloat()
                } catch (e: Exception) {
                    0.5f
                }

                // Get connection info from NodeMapService
                val nodeInfo = nodeMapService.topology.value.nodes.find { it.nodeId == nodeId }

                // Build unified node data
                val nodeData = buildUnifiedNodeData(
                    nodeId = nodeId,
                    friendEntity = friendEntity,
                    discoveredPeer = discoveredPeer,
                    aiScore = aiScore,
                    transportType = nodeInfo?.let { extractTransportType(it) },
                    signalStrength = (discoveredPeer?.transportInfo?.get("signalStrength") as? Number)?.toFloat()?.div(100f) ?: 0.5f,
                    latencyMs = nodeMapService.getNodeMetrics(nodeId)?.avgLatency?.toInt(),
                    isOnline = discoveredPeer?.isOnline ?: friendEntity?.isOnline ?: false
                )

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        nodeData = nodeData,
                        sections = ProfileSections.forRelationship(nodeData.relationship)
                    )
                }

                // Start observing real-time updates
                observeNodeUpdates(nodeId)

            } catch (e: Exception) {
                Timber.e(e, "Failed to load node: $nodeId")
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Failed to load node: ${e.message}"
                    )
                }
            }
        }
    }

    private fun buildUnifiedNodeData(
        nodeId: String,
        friendEntity: FriendEntity?,
        discoveredPeer: DiscoveredPeerInfo?,
        aiScore: Float,
        transportType: TransportType?,
        signalStrength: Float,
        latencyMs: Int?,
        isOnline: Boolean
    ): UnifiedNodeData {
        return UnifiedNodeData(
            nodeId = nodeId,
            displayName = friendEntity?.displayName
                ?: discoveredPeer?.let { "Node-${it.peerId.takeLast(4)}" }
                ?: "Node-${nodeId.takeLast(4)}",
            publicKey = friendEntity?.publicKey,
            relationship = when {
                friendEntity != null -> NodeRelationship.fromFriendshipStatus(friendEntity.status)
                discoveredPeer != null -> NodeRelationship.fromFriendDiscoveryStatus(discoveredPeer.friendStatus)
                else -> NodeRelationship.STRANGER
            },
            requestId = friendEntity?.requestId,
            isOnline = isOnline,
            transportType = transportType,
            signalStrength = signalStrength,
            latencyMs = latencyMs,
            aiReliabilityScore = aiScore,
            isEncrypted = friendEntity?.status == FriendshipStatus.ACCEPTED,
            lastSeenAt = friendEntity?.lastSeenAt ?: discoveredPeer?.lastSeenAt ?: System.currentTimeMillis(),
            discoveredAt = discoveredPeer?.discoveredAt ?: System.currentTimeMillis(),
            friendSince = friendEntity?.confirmedAt ?: friendEntity?.acceptedAt,
            isFavorite = friendEntity?.isFavorite ?: false,
            isMuted = friendEntity?.isMuted ?: false
        )
    }

    private fun extractTransportType(nodeInfo: Any): TransportType? {
        // NodeInfo might have transport field - check dynamically
        return try {
            val transportField = nodeInfo::class.java.getDeclaredField("transport")
            transportField.isAccessible = true
            transportField.get(nodeInfo) as? TransportType
        } catch (e: Exception) {
            null
        }
    }

    private fun observeNodeUpdates(nodeId: String) {
        // Observe discovery updates
        viewModelScope.launch {
            friendAwareDiscovery.discoveredPeers.collect { peers ->
                val peer = peers[nodeId]
                if (peer != null) {
                    _uiState.update { state ->
                        state.nodeData?.let { current ->
                            state.copy(
                                nodeData = current.copy(
                                    isOnline = peer.isOnline,
                                    lastSeenAt = peer.lastSeenAt
                                )
                            )
                        } ?: state
                    }
                }
            }
        }

        // Observe friend status changes
        viewModelScope.launch {
            friendsService.friendEvents.collect { event ->
                // Refresh node data when friend status changes
                loadNode(nodeId)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ACTIONS
    // ═══════════════════════════════════════════════════════════════

    fun onAction(action: NodeCardAction) {
        viewModelScope.launch {
            when (action) {
                is NodeCardAction.SendFriendRequest -> sendFriendRequest(action.node)
                is NodeCardAction.AcceptRequest -> acceptFriendRequest(action.node)
                is NodeCardAction.RejectRequest -> rejectFriendRequest(action.node)
                is NodeCardAction.CancelRequest -> cancelFriendRequest(action.node)
                is NodeCardAction.RemoveFriend -> removeFriend(action.node)
                is NodeCardAction.Block -> blockNode(action.node)
                is NodeCardAction.Unblock -> unblockNode(action.node)
                is NodeCardAction.Ping -> pingNode(action.node)
                is NodeCardAction.Message -> _events.emit(NodeProfileEvent.NavigateToChat(action.node.nodeId))
                is NodeCardAction.ViewProfile -> { /* Already on profile */ }
                is NodeCardAction.TapCard -> { /* Handled by UI */ }
                else -> { /* UI-only actions: CollapseCard, ExpandCard, CopyNodeId, Report, ShareNode */ }
            }
        }
    }

    private suspend fun sendFriendRequest(node: UnifiedNodeData) {
        _uiState.update { it.copy(isActionLoading = true) }

        val result = friendsService.sendFriendRequest(
            targetUserId = node.nodeId,
            targetDisplayName = node.displayName,
            targetPublicKey = node.publicKey ?: ""
        )

        result.fold(
            onSuccess = { requestId ->
                Timber.i("Friend request sent successfully: $requestId")
                _events.emit(NodeProfileEvent.ShowSuccess("Friend request sent!"))
                loadNode(node.nodeId) // Refresh to show pending status
            },
            onFailure = { error ->
                Timber.e(error, "Failed to send friend request")
                _events.emit(NodeProfileEvent.ShowError("Failed to send request: ${error.message}"))
            }
        )

        _uiState.update { it.copy(isActionLoading = false) }
    }

    private suspend fun acceptFriendRequest(node: UnifiedNodeData) {
        val requestId = node.requestId
        if (requestId == null) {
            _events.emit(NodeProfileEvent.ShowError("No request to accept"))
            return
        }

        _uiState.update { it.copy(isActionLoading = true) }

        val result = friendsService.acceptFriendRequest(requestId)

        result.fold(
            onSuccess = {
                Timber.i("Friend request accepted: $requestId")
                _events.emit(NodeProfileEvent.ShowSuccess("Friend added!"))
                loadNode(node.nodeId)
            },
            onFailure = { error ->
                Timber.e(error, "Failed to accept friend request")
                _events.emit(NodeProfileEvent.ShowError("Failed to accept: ${error.message}"))
            }
        )

        _uiState.update { it.copy(isActionLoading = false) }
    }

    private suspend fun rejectFriendRequest(node: UnifiedNodeData) {
        val requestId = node.requestId
        if (requestId == null) {
            _events.emit(NodeProfileEvent.ShowError("No request to reject"))
            return
        }

        _uiState.update { it.copy(isActionLoading = true) }

        val result = friendsService.rejectFriendRequest(requestId)

        result.fold(
            onSuccess = {
                Timber.i("Friend request rejected: $requestId")
                _events.emit(NodeProfileEvent.ShowSuccess("Request rejected"))
                loadNode(node.nodeId)
            },
            onFailure = { error ->
                Timber.e(error, "Failed to reject friend request")
                _events.emit(NodeProfileEvent.ShowError("Failed to reject: ${error.message}"))
            }
        )

        _uiState.update { it.copy(isActionLoading = false) }
    }

    private suspend fun cancelFriendRequest(node: UnifiedNodeData) {
        // Canceling outgoing request is same as rejecting
        rejectFriendRequest(node)
    }

    private suspend fun removeFriend(node: UnifiedNodeData) {
        _uiState.update { it.copy(isActionLoading = true) }

        val result = friendsService.removeFriend(node.nodeId)

        result.fold(
            onSuccess = {
                Timber.i("Friend removed: ${node.nodeId}")
                _events.emit(NodeProfileEvent.ShowSuccess("Friend removed"))
                loadNode(node.nodeId)
            },
            onFailure = { error ->
                Timber.e(error, "Failed to remove friend")
                _events.emit(NodeProfileEvent.ShowError("Failed to remove: ${error.message}"))
            }
        )

        _uiState.update { it.copy(isActionLoading = false) }
    }

    private suspend fun blockNode(node: UnifiedNodeData) {
        _uiState.update { it.copy(isActionLoading = true) }

        val result = friendsService.blockUser(node.nodeId)

        result.fold(
            onSuccess = {
                Timber.i("User blocked: ${node.nodeId}")
                _events.emit(NodeProfileEvent.ShowSuccess("User blocked"))
                loadNode(node.nodeId)
            },
            onFailure = { error ->
                Timber.e(error, "Failed to block user")
                _events.emit(NodeProfileEvent.ShowError("Failed to block: ${error.message}"))
            }
        )

        _uiState.update { it.copy(isActionLoading = false) }
    }

    private suspend fun unblockNode(node: UnifiedNodeData) {
        _uiState.update { it.copy(isActionLoading = true) }

        // Unblock by removing the blocked record
        val result = friendsService.removeFriend(node.nodeId)

        result.fold(
            onSuccess = {
                Timber.i("User unblocked: ${node.nodeId}")
                _events.emit(NodeProfileEvent.ShowSuccess("User unblocked"))
                loadNode(node.nodeId)
            },
            onFailure = { error ->
                Timber.e(error, "Failed to unblock user")
                _events.emit(NodeProfileEvent.ShowError("Failed to unblock: ${error.message}"))
            }
        )

        _uiState.update { it.copy(isActionLoading = false) }
    }

    private suspend fun pingNode(node: UnifiedNodeData) {
        _uiState.update { it.copy(isActionLoading = true) }

        try {
            val latency = connectionManager.ping(node.nodeId)
            _events.emit(NodeProfileEvent.ShowSuccess("Ping: ${latency}ms"))

            // Update latency in state
            _uiState.update { state ->
                state.nodeData?.let { current ->
                    state.copy(nodeData = current.copy(latencyMs = latency.toInt()))
                } ?: state
            }
        } catch (e: Exception) {
            Timber.e(e, "Ping failed")
            _events.emit(NodeProfileEvent.ShowError("Ping failed: ${e.message}"))
        }

        _uiState.update { it.copy(isActionLoading = false) }
    }

    // ═══════════════════════════════════════════════════════════════
    // DIALOG ACTIONS
    // ═══════════════════════════════════════════════════════════════

    fun showConfirmDialog(action: ConfirmableAction) {
        _uiState.update { it.copy(confirmDialog = action) }
    }

    fun dismissConfirmDialog() {
        _uiState.update { it.copy(confirmDialog = null) }
    }

    fun confirmAction() {
        viewModelScope.launch {
            val action = _uiState.value.confirmDialog
            dismissConfirmDialog()

            when (action) {
                is ConfirmableAction.RemoveFriend -> {
                    _uiState.value.nodeData?.let { removeFriend(it) }
                }
                is ConfirmableAction.BlockUser -> {
                    _uiState.value.nodeData?.let { blockNode(it) }
                }
                is ConfirmableAction.UnblockUser -> {
                    _uiState.value.nodeData?.let { unblockNode(it) }
                }
                null -> {}
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// UI STATE
// ═══════════════════════════════════════════════════════════════════════════════

data class NodeProfileUiState(
    val isLoading: Boolean = false,
    val isActionLoading: Boolean = false,
    val error: String? = null,
    val nodeData: UnifiedNodeData? = null,
    val sections: ProfileSections = ProfileSections(),
    val confirmDialog: ConfirmableAction? = null
)

// ═══════════════════════════════════════════════════════════════════════════════
// EVENTS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class NodeProfileEvent {
    data class ShowSuccess(val message: String) : NodeProfileEvent()
    data class ShowError(val message: String) : NodeProfileEvent()
    data class NavigateToChat(val nodeId: String) : NodeProfileEvent()
    object NavigateBack : NodeProfileEvent()
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONFIRMABLE ACTIONS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class ConfirmableAction(
    val title: String,
    val message: String,
    val confirmText: String,
    val isDanger: Boolean
) {
    object RemoveFriend : ConfirmableAction(
        title = "Remove Friend",
        message = "Are you sure you want to remove this friend? You won't be able to message them until you add them again.",
        confirmText = "Remove",
        isDanger = true
    )

    object BlockUser : ConfirmableAction(
        title = "Block User",
        message = "This user won't be able to send you friend requests or messages. You can unblock them later.",
        confirmText = "Block",
        isDanger = true
    )

    object UnblockUser : ConfirmableAction(
        title = "Unblock User",
        message = "This user will be able to send you friend requests again.",
        confirmText = "Unblock",
        isDanger = false
    )
}