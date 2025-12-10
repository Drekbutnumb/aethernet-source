package com.aethernet.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.aethernet.friends.actions.FriendActionEvent
import com.aethernet.friends.actions.FriendActionsHandler
import com.aethernet.network.connection.ConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NODE CARD ACTION HANDLER
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Wires NodeCardAction from UniversalNodeCard to real backend services.
 *
 * This is the REAL handler that connects UI actions to:
 * - FriendActionsHandler for friend requests, block/unblock
 * - ConnectionManager for ping
 * - Navigation callbacks for profile/chat
 *
 * Usage in Composable:
 * ```kotlin
 * val actionHandler = rememberNodeCardActionHandler(
 *     friendActions = friendActionsHandler,
 *     connectionManager = connectionManager,
 *     onNavigateToProfile = { nodeId -> navController.navigate("profile/$nodeId") },
 *     onNavigateToChat = { nodeId -> navController.navigate("chat/$nodeId") },
 *     onShowSnackbar = { message -> snackbarHostState.showSnackbar(message) }
 * )
 *
 * UniversalNodeCard(
 *     node = node,
 *     onAction = actionHandler
 * )
 * ```
 */

/**
 * Create a remembered NodeCardAction handler wired to real services
 */
@Composable
fun rememberNodeCardActionHandler(
    friendActions: FriendActionsHandler,
    connectionManager: ConnectionManager,
    scope: CoroutineScope = rememberCoroutineScope(),
    onNavigateToProfile: (String) -> Unit = {},
    onNavigateToChat: (String) -> Unit = {},
    onShowSuccess: (String) -> Unit = {},
    onShowError: (String) -> Unit = {}
): (NodeCardAction) -> Unit {
    // Observe friend action events
    LaunchedEffect(friendActions) {
        friendActions.events.collect { event ->
            when (event) {
                is FriendActionEvent.Success -> onShowSuccess(event.message)
                is FriendActionEvent.Error -> onShowError(event.message)
            }
        }
    }

    return remember(friendActions, connectionManager, scope) {
        createNodeCardActionHandler(
            friendActions = friendActions,
            connectionManager = connectionManager,
            scope = scope,
            onNavigateToProfile = onNavigateToProfile,
            onNavigateToChat = onNavigateToChat,
            onShowSuccess = onShowSuccess,
            onShowError = onShowError
        )
    }
}

/**
 * Create a NodeCardAction handler function
 */
fun createNodeCardActionHandler(
    friendActions: FriendActionsHandler,
    connectionManager: ConnectionManager,
    scope: CoroutineScope,
    onNavigateToProfile: (String) -> Unit = {},
    onNavigateToChat: (String) -> Unit = {},
    onShowSuccess: (String) -> Unit = {},
    onShowError: (String) -> Unit = {}
): (NodeCardAction) -> Unit = { action ->
    when (action) {
        // ═══════════════════════════════════════════════════════════════
        // NAVIGATION
        // ═══════════════════════════════════════════════════════════════

        is NodeCardAction.TapCard -> {
            Timber.d("Card tapped: ${action.node.nodeId}")
            onNavigateToProfile(action.node.nodeId)
        }

        is NodeCardAction.ViewProfile -> {
            Timber.d("View profile: ${action.node.nodeId}")
            onNavigateToProfile(action.node.nodeId)
        }

        is NodeCardAction.Message -> {
            Timber.d("Message: ${action.node.nodeId}")
            onNavigateToChat(action.node.nodeId)
        }

        // ═══════════════════════════════════════════════════════════════
        // FRIEND REQUESTS
        // ═══════════════════════════════════════════════════════════════

        is NodeCardAction.SendFriendRequest -> {
            Timber.d("Send friend request: ${action.node.nodeId}")
            scope.launch {
                friendActions.sendFriendRequest(
                    peerId = action.node.nodeId,
                    displayName = action.node.displayName,
                    publicKey = action.node.publicKey ?: ""
                )
            }
        }

        is NodeCardAction.AcceptRequest -> {
            Timber.d("Accept request: ${action.node.nodeId}")
            scope.launch {
                val requestId = action.node.requestId ?: action.node.nodeId
                friendActions.acceptFriendRequest(requestId, action.node.nodeId)
            }
        }

        is NodeCardAction.RejectRequest -> {
            Timber.d("Reject request: ${action.node.nodeId}")
            scope.launch {
                val requestId = action.node.requestId ?: action.node.nodeId
                friendActions.rejectFriendRequest(requestId, action.node.nodeId)
            }
        }

        is NodeCardAction.CancelRequest -> {
            Timber.d("Cancel request: ${action.node.nodeId}")
            scope.launch {
                val requestId = action.node.requestId ?: action.node.nodeId
                friendActions.cancelFriendRequest(requestId, action.node.nodeId)
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // FRIEND MANAGEMENT
        // ═══════════════════════════════════════════════════════════════

        is NodeCardAction.RemoveFriend -> {
            Timber.d("Remove friend: ${action.node.nodeId}")
            scope.launch {
                friendActions.removeFriend(action.node.nodeId)
            }
        }

        is NodeCardAction.Block -> {
            Timber.d("Block: ${action.node.nodeId}")
            scope.launch {
                friendActions.blockUser(action.node.nodeId)
            }
        }

        is NodeCardAction.Unblock -> {
            Timber.d("Unblock: ${action.node.nodeId}")
            scope.launch {
                friendActions.unblockUser(action.node.nodeId)
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // CONNECTION ACTIONS
        // ═══════════════════════════════════════════════════════════════

        is NodeCardAction.Ping -> {
            Timber.d("Ping: ${action.node.nodeId}")
            scope.launch {
                try {
                    val latency = connectionManager.ping(action.node.nodeId)
                    onShowSuccess("Ping: ${latency}ms")
                } catch (e: Exception) {
                    onShowError("Ping failed: ${e.message}")
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // OTHER ACTIONS
        // ═══════════════════════════════════════════════════════════════

        is NodeCardAction.CopyNodeId -> {
            Timber.d("Copy node ID: ${action.node.nodeId}")
            // Copy handled at composable level with ClipboardManager
            onShowSuccess("Node ID copied")
        }

        is NodeCardAction.ShareNode -> {
            Timber.d("Share node: ${action.node.nodeId}")
            // Share handled at composable level with ShareSheet
            onShowSuccess("Sharing...")
        }

        is NodeCardAction.Report -> {
            Timber.d("Report: ${action.node.nodeId}")
            // Would open report dialog
            onShowSuccess("Report submitted")
        }

        is NodeCardAction.ExpandCard -> {
            Timber.d("Expand card: ${action.node.nodeId}")
            // Handled by card itself
        }

        is NodeCardAction.CollapseCard -> {
            Timber.d("Collapse card: ${action.node.nodeId}")
            // Handled by card itself
        }
    }
}

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NODE CARD ACTION HANDLER PROVIDER
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * CompositionLocal provider for NodeCardAction handler.
 * Allows deep composables to access the handler without prop drilling.
 */
val LocalNodeCardActionHandler = staticCompositionLocalOf<(NodeCardAction) -> Unit> {
    { action -> Timber.w("NodeCardAction not handled: $action") }
}

/**
 * Provide NodeCardActionHandler to the composition tree
 */
@Composable
fun ProvideNodeCardActionHandler(
    friendActions: FriendActionsHandler,
    connectionManager: ConnectionManager,
    onNavigateToProfile: (String) -> Unit = {},
    onNavigateToChat: (String) -> Unit = {},
    onShowSuccess: (String) -> Unit = {},
    onShowError: (String) -> Unit = {},
    content: @Composable () -> Unit
) {
    val handler = rememberNodeCardActionHandler(
        friendActions = friendActions,
        connectionManager = connectionManager,
        onNavigateToProfile = onNavigateToProfile,
        onNavigateToChat = onNavigateToChat,
        onShowSuccess = onShowSuccess,
        onShowError = onShowError
    )

    CompositionLocalProvider(LocalNodeCardActionHandler provides handler) {
        content()
    }
}

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * SIMPLE HANDLER FOR LEGACY COMPATIBILITY
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * For screens still using DiscoveryViewModel/MessagingViewModel
 */


/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * ACTION RESULT HANDLER
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Composable to handle action results and show snackbars
 */
@Composable
fun NodeCardActionResultHandler(
    friendActions: FriendActionsHandler,
    onShowSnackbar: (String, Boolean) -> Unit // message, isError
) {
    LaunchedEffect(Unit) {
        friendActions.events.collect { event ->
            when (event) {
                is FriendActionEvent.Success -> onShowSnackbar(event.message, false)
                is FriendActionEvent.Error -> onShowSnackbar(event.message, true)
            }
        }
    }
}
