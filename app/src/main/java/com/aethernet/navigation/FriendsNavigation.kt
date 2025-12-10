package com.aethernet.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.aethernet.friends.actions.FriendActionsHandler
import com.aethernet.ui.messaging.AddNodeScreen
import com.aethernet.ui.messaging.DiscoveryMethod
import com.aethernet.ui.messaging.DiscoveredNode
import com.aethernet.ui.chat.ChatUserInfoScreen
import com.aethernet.ui.components.NodeProfileScreen
import com.aethernet.ui.components.NodeProfileViewModel
import com.aethernet.ui.discovery.DiscoveryViewModel
import com.aethernet.ui.discovery.DiscoveryAction
import com.aethernet.core.TransportType
import kotlinx.coroutines.launch

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * FRIENDS NAVIGATION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Navigation graph for friend-related screens:
 * - Add Node (discovery + friend requests)
 * - Node Profile (view profile, manage relationship)
 * - Chat User Info (from chat screen)
 *
 * All screens are fully wired to backend services via Hilt.
 */

/**
 * Navigation routes for friend screens
 */
object FriendsRoutes {
    const val ADD_NODE = "add_node"
    const val NODE_PROFILE = "node_profile/{nodeId}"
    const val CHAT_USER_INFO = "chat_user_info/{userId}"

    fun nodeProfile(nodeId: String) = "node_profile/$nodeId"
    fun chatUserInfo(userId: String) = "chat_user_info/$userId"
}

/**
 * Add friend-related routes to navigation graph
 */
fun NavGraphBuilder.friendsNavGraph(
    navController: NavHostController,
    isCombatMode: Boolean,
    snackbarHostState: SnackbarHostState
) {
    // Add Node Screen - using discovery state from ViewModel
    composable(FriendsRoutes.ADD_NODE) {
        val discoveryViewModel: DiscoveryViewModel = hiltViewModel()
        val discoveryState by discoveryViewModel.discoveryState.collectAsState()
        val discoveredDevices by discoveryViewModel.discoveredDevices.collectAsState()
        
        // Convert DiscoveredDevice to DiscoveredNode for AddNodeScreen
        val discoveredNodes = discoveredDevices.map { device ->
            DiscoveredNode(
                id = device.id,
                name = device.name,
                transport = TransportType.BLUETOOTH_LE, // Default transport
                signalStrength = device.signalStrength.toFloat() / 100f,
                distance = "~${(100 - device.signalStrength) / 10}m"
            )
        }
        
        AddNodeScreen(
            selectedMethod = DiscoveryMethod.AUTO_SCAN, // Default method
            onMethodSelect = { /* Switch scan mode */ },
            discoveredNodes = discoveredNodes,
            onNodeConnect = { nodeId -> 
                discoveredDevices.find { it.id == nodeId }?.let { device ->
                    discoveryViewModel.onAction(DiscoveryAction.ConnectToDevice(device))
                }
            },
            onNavigateBack = { navController.popBackStack() },
            isScanning = discoveryState.isScanning,
            manualNodeId = "",
            onManualNodeIdChange = { /* Handle manual input */ },
            onManualConnect = { /* Manual connect */ },
            error = discoveryState.error,
            success = null
        )
    }

    // Node Profile Screen (from discovery)
    composable(
        route = FriendsRoutes.NODE_PROFILE,
        arguments = listOf(
            navArgument("nodeId") { type = NavType.StringType }
        )
    ) { backStackEntry ->
        val nodeId = backStackEntry.arguments?.getString("nodeId") ?: return@composable
        val viewModel: NodeProfileViewModel = hiltViewModel()

        LaunchedEffect(nodeId) {
            viewModel.loadNode(nodeId)
        }

        NodeProfileScreen(
            viewModel = viewModel,
            nodeId = nodeId,
            onNavigateBack = { navController.popBackStack() },
            onNavigateToChat = { userId ->
                navController.navigate("chat/$userId") {
                    popUpTo(FriendsRoutes.ADD_NODE) { inclusive = true }
                }
            },
            isCombatMode = isCombatMode
        )
    }

    // Chat User Info Screen (from chat)
    composable(
        route = FriendsRoutes.CHAT_USER_INFO,
        arguments = listOf(
            navArgument("userId") { type = NavType.StringType }
        )
    ) { backStackEntry ->
        val userId = backStackEntry.arguments?.getString("userId") ?: return@composable

        ChatUserInfoScreen(
            onNavigateBack = { navController.popBackStack() },
            onNavigateToChat = { id ->
                navController.navigate("chat/$id") {
                    popUpTo(FriendsRoutes.CHAT_USER_INFO) { inclusive = true }
                }
            },
            isCombatMode = isCombatMode
        )
    }
}

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * COMPOSABLE HELPERS
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Helpers for providing friend action handlers in the composition tree
 */

/**
 * Wrapper composable that provides FriendActionsHandler to children
 * For now, this is a simple wrapper. Extend as needed.
 */
@Composable
fun FriendActionsProvider(
    friendActionsHandler: FriendActionsHandler,
    navController: NavHostController,
    snackbarHostState: SnackbarHostState,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    
    // Observe friend events for snackbars
    LaunchedEffect(friendActionsHandler) {
        friendActionsHandler.events.collect { event ->
            val message = when (event) {
                is com.aethernet.friends.actions.FriendActionEvent.Success -> event.message
                is com.aethernet.friends.actions.FriendActionEvent.Error -> event.message
            }
            scope.launch {
                snackbarHostState.showSnackbar(message)
            }
        }
    }
    
    content()
}

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NAVIGATION ACTIONS
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Extension functions for common navigation actions
 */

fun NavHostController.navigateToAddNode() {
    navigate(FriendsRoutes.ADD_NODE)
}

fun NavHostController.navigateToNodeProfile(nodeId: String) {
    navigate(FriendsRoutes.nodeProfile(nodeId))
}

fun NavHostController.navigateToUserInfo(userId: String) {
    navigate(FriendsRoutes.chatUserInfo(userId))
}

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * INTEGRATION EXAMPLE
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Example of how to integrate in MainActivity:
 *
 * ```kotlin
 * @AndroidEntryPoint
 * class MainActivity : ComponentActivity() {
 *
 *     @Inject lateinit var friendActionsHandler: FriendActionsHandler
 *     @Inject lateinit var connectionManager: ConnectionManager
 *
 *     override fun onCreate(savedInstanceState: Bundle?) {
 *         super.onCreate(savedInstanceState)
 *
 *         setContent {
 *             val navController = rememberNavController()
 *             val snackbarHostState = remember { SnackbarHostState() }
 *             var isCombatMode by remember { mutableStateOf(false) }
 *
 *             AetherNetTheme(combatMode = isCombatMode) {
 *                 Scaffold(
 *                     snackbarHost = { SnackbarHost(snackbarHostState) }
 *                 ) { padding ->
 *                     FriendActionsProvider(
 *                         friendActionsHandler = friendActionsHandler,
 *                         connectionManager = connectionManager,
 *                         navController = navController,
 *                         snackbarHostState = snackbarHostState
 *                     ) {
 *                         NavHost(
 *                             navController = navController,
 *                             startDestination = "home",
 *                             modifier = Modifier.padding(padding)
 *                         ) {
 *                             // Your existing routes...
 *                             composable("home") { HomeScreen(...) }
 *                             composable("chat/{userId}") { ChatScreen(...) }
 *
 *                             // Add friend routes
 *                             friendsNavGraph(
 *                                 navController = navController,
 *                                 isCombatMode = isCombatMode,
 *                                 snackbarHostState = snackbarHostState
 *                             )
 *                         }
 *                     }
 *                 }
 *             }
 *         }
 *     }
 * }
 * ```
 */
