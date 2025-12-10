package com.aethernet.ui.messaging

import androidx.compose.runtime.*
import androidx.compose.material3.SnackbarHostState

import com.aethernet.friends.actions.FriendActionEvent
import com.aethernet.friends.actions.FriendActionsHandler
import com.aethernet.friends.repository.FriendActionResult
import com.aethernet.ui.discovery.DiscoveryAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * MESSAGING INTEGRATION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Bridge layer that connects the old MessagingViewModel to the new friend services.
 * This allows gradual migration from mock implementations to real backend services.
 *
 * Usage:
 * ```kotlin
 * @Composable
 * fun MessagingScreenWithRealFriends(
 *     viewModel: MessagingViewModel,
 *     friendActions: FriendActionsHandler
 * ) {
 *     val integration = rememberMessagingIntegration(
 *         viewModel = viewModel,
 *         friendActions = friendActions
 *     )
 *
 *     // Use integration.onAction instead of viewModel.onAction
 *     ChatListScreen(
 *         onAddFriend = { integration.onAction(MessagingAction.AddFriendClicked) },
 *         // ...
 *     )
 * }
 * ```
 */

/**
 * Integration state holder
 */
class MessagingIntegration(
    private val viewModel: MessagingViewModel,
    private val friendActions: FriendActionsHandler,
    private val scope: CoroutineScope,
    private val onNavigateToAddFriend: () -> Unit = {},
    private val onShowSnackbar: (String) -> Unit = {}
) {
    /**
     * Handle MessagingAction - routes to real services where available
     */
    fun onAction(action: MessagingAction) {
        when (action) {
            // Friend-related actions - route to FriendActionsHandler
            is MessagingAction.SubmitAddFriend -> {
                handleSubmitAddFriend()
            }

            // Navigation to add friend screen
            is MessagingAction.AddFriendClicked -> {
                onNavigateToAddFriend()
            }

            // All other actions - pass to original ViewModel
            else -> {
                viewModel.onAction(action)
            }
        }
    }

    private fun handleSubmitAddFriend() {
        val friendId = viewModel.addFriendState.value.friendId.trim()
        if (friendId.isBlank()) {
            onShowSnackbar("Please enter a node ID")
            return
        }

        scope.launch {
            // Update loading state via ViewModel
            viewModel.onAction(MessagingAction.SubmitAddFriend)

            // But use real service for the actual request
            val result = friendActions.sendFriendRequest(
                peerId = friendId,
                displayName = "Node-${friendId.takeLast(4)}"
            )

            when (result) {
                is FriendActionResult.Success -> {
                    onShowSnackbar(result.message)
                }
                is FriendActionResult.Error -> {
                    onShowSnackbar(result.message)
                }
            }
        }
    }
}

/**
 * Remember MessagingIntegration in composition
 */
@Composable
fun rememberMessagingIntegration(
    viewModel: MessagingViewModel,
    friendActions: FriendActionsHandler,
    onNavigateToAddFriend: () -> Unit = {},
    snackbarHostState: SnackbarHostState? = null
): MessagingIntegration {
    val scope = rememberCoroutineScope()

    // Observe friend events for snackbars
    LaunchedEffect(friendActions) {
        friendActions.events.collect { event ->
            val message = when (event) {
                is FriendActionEvent.Success -> event.message
                is FriendActionEvent.Error -> event.message
            }
            snackbarHostState?.showSnackbar(message)
        }
    }

    return remember(viewModel, friendActions, onNavigateToAddFriend) {
        MessagingIntegration(
            viewModel = viewModel,
            friendActions = friendActions,
            scope = scope,
            onNavigateToAddFriend = onNavigateToAddFriend,
            onShowSnackbar = { message ->
                scope.launch {
                    snackbarHostState?.showSnackbar(message)
                }
            }
        )
    }
}

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * DISCOVERY ACTION BRIDGE
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Bridge for DiscoveryAction to real friend services.
 * Used by Discovery screen which still uses DiscoveryViewModel.
 */

/**
 * Create a DiscoveryAction handler that uses real friend services
 */
fun createRealDiscoveryActionHandler(
    friendActions: FriendActionsHandler,
    scope: CoroutineScope,
    onNavigateToProfile: (String) -> Unit = {},
    onShowSnackbar: (String) -> Unit = {}
): (DiscoveryAction) -> Unit = { action ->
    when (action) {
        is DiscoveryAction.ConnectToDevice -> {
            // Send friend request
            scope.launch {
                val result = friendActions.sendFriendRequest(
                    peerId = action.device.id,
                    displayName = action.device.name,
                    publicKey = "" // Would come from device
                )
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is DiscoveryAction.AcceptRequest -> {
            scope.launch {
                val result = friendActions.acceptFriendRequest(action.request.id)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is DiscoveryAction.DeclineRequest -> {
            scope.launch {
                val result = friendActions.rejectFriendRequest(action.request.id)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is DiscoveryAction.RemoveFriend -> {
            scope.launch {
                val result = friendActions.removeFriend(action.friend.id)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is DiscoveryAction.BlockUser -> {
            scope.launch {
                val result = friendActions.blockUser(action.userId)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is DiscoveryAction.AddFriendById -> {
            scope.launch {
                val result = friendActions.sendFriendRequest(
                    peerId = action.id,
                    displayName = "Node-${action.id.takeLast(4)}"
                )
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is DiscoveryAction.ViewNodeProfile -> {
            onNavigateToProfile(action.nodeId)
        }

        // Pass through actions that don't need real services
        else -> {
            Timber.d("DiscoveryAction not handled by real services: $action")
        }
    }
}

/**
 * Composable helper for Discovery screen integration
 */
@Composable
fun rememberRealDiscoveryActionHandler(
    friendActions: FriendActionsHandler,
    onNavigateToProfile: (String) -> Unit = {},
    snackbarHostState: SnackbarHostState? = null
): (DiscoveryAction) -> Unit {
    val scope = rememberCoroutineScope()

    return remember(friendActions) {
        createRealDiscoveryActionHandler(
            friendActions = friendActions,
            scope = scope,
            onNavigateToProfile = onNavigateToProfile,
            onShowSnackbar = { message ->
                scope.launch {
                    snackbarHostState?.showSnackbar(message)
                }
            }
        )
    }
}

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * CHAT USER INFO INTEGRATION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Bridge for ChatUserInfo actions to real friend services.
 */

/**
 * Actions available on ChatUserInfo screen
 */
sealed class ChatUserAction {
    data class SendMessage(val userId: String) : ChatUserAction()
    data class SendFriendRequest(val userId: String, val displayName: String) : ChatUserAction()
    data class AcceptRequest(val userId: String, val requestId: String?) : ChatUserAction()
    data class RejectRequest(val userId: String, val requestId: String?) : ChatUserAction()
    data class CancelRequest(val userId: String, val requestId: String?) : ChatUserAction()
    data class RemoveFriend(val userId: String) : ChatUserAction()
    data class BlockUser(val userId: String) : ChatUserAction()
    data class UnblockUser(val userId: String) : ChatUserAction()
    data class Ping(val userId: String) : ChatUserAction()
}

/**
 * Create handler for ChatUserInfo actions
 */
fun createChatUserActionHandler(
    friendActions: FriendActionsHandler,
    scope: CoroutineScope,
    onNavigateToChat: (String) -> Unit = {},
    onShowSnackbar: (String) -> Unit = {}
): (ChatUserAction) -> Unit = { action ->
    when (action) {
        is ChatUserAction.SendMessage -> {
            onNavigateToChat(action.userId)
        }

        is ChatUserAction.SendFriendRequest -> {
            scope.launch {
                val result = friendActions.sendFriendRequest(
                    peerId = action.userId,
                    displayName = action.displayName
                )
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is ChatUserAction.AcceptRequest -> {
            scope.launch {
                val requestId = action.requestId ?: action.userId
                val result = friendActions.acceptFriendRequest(requestId, action.userId)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is ChatUserAction.RejectRequest -> {
            scope.launch {
                val requestId = action.requestId ?: action.userId
                val result = friendActions.rejectFriendRequest(requestId, action.userId)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is ChatUserAction.CancelRequest -> {
            scope.launch {
                val requestId = action.requestId ?: action.userId
                val result = friendActions.cancelFriendRequest(requestId, action.userId)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is ChatUserAction.RemoveFriend -> {
            scope.launch {
                val result = friendActions.removeFriend(action.userId)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is ChatUserAction.BlockUser -> {
            scope.launch {
                val result = friendActions.blockUser(action.userId)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is ChatUserAction.UnblockUser -> {
            scope.launch {
                val result = friendActions.unblockUser(action.userId)
                when (result) {
                    is FriendActionResult.Success -> onShowSnackbar(result.message)
                    is FriendActionResult.Error -> onShowSnackbar(result.message)
                }
            }
        }

        is ChatUserAction.Ping -> {
            // Ping handled separately with ConnectionManager
            Timber.d("Ping action: ${action.userId}")
        }
    }
}

/**
 * Composable helper for ChatUserInfo integration
 */
@Composable
fun rememberChatUserActionHandler(
    friendActions: FriendActionsHandler,
    onNavigateToChat: (String) -> Unit = {},
    snackbarHostState: SnackbarHostState? = null
): (ChatUserAction) -> Unit {
    val scope = rememberCoroutineScope()

    return remember(friendActions) {
        createChatUserActionHandler(
            friendActions = friendActions,
            scope = scope,
            onNavigateToChat = onNavigateToChat,
            onShowSnackbar = { message ->
                scope.launch {
                    snackbarHostState?.showSnackbar(message)
                }
            }
        )
    }
}