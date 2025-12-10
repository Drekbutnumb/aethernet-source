package com.aethernet.ui.discovery

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.navigation.NavController

// Models and types
import com.aethernet.models.*
import com.aethernet.DiscoveryScreen
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.navigation.FriendsRoutes

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * DISCOVERY ROUTE - NAVIGATION COMPOSABLE
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * This composable creates the ViewModel using Hilt and connects
 * all state flows to the stateless DiscoveryScreen.
 * 
 * Uses hiltViewModel() for automatic dependency injection -
 * no manual factory or context needed.
 */
@Composable
fun DiscoveryRoute(
    navController: NavController,
    onNodeClick: (String) -> Unit
) {
    // Use hiltViewModel() for automatic Hilt injection
    val viewModel: DiscoveryViewModel = hiltViewModel()

    // Collect all states from the ViewModel
    val state by viewModel.discoveryState.collectAsState()
    val discoveredNodes by viewModel.discoveredDevices.collectAsState()
    val trustedFriends by viewModel.trustedFriends.collectAsState()
    val connectionRequests by viewModel.connectionRequests.collectAsState()
    val logs by viewModel.discoveryLogs.collectAsState()
    
    // Collect control panel state from repository (via ViewModel)
    val controlState by viewModel.controlState.collectAsState()

    // Handle navigation events
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel) {
        viewModel.events
            .flowWithLifecycle(lifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .collect { event ->
                when (event) {
                    is DiscoveryEvent.NavigateToNodeProfile -> {
                        navController.navigate(FriendsRoutes.nodeProfile(event.nodeId))
                    }
                }
            }
    }

    // Pass all states and actions to the stateless UI
    DiscoveryScreen(
        state = state,
        discoveredNodes = discoveredNodes,
        trustedFriends = trustedFriends,
        connectionRequests = connectionRequests,
        logs = logs,
        onAction = viewModel::onAction,
        // Control panel state and actions
        controlState = controlState,
        onToggleCombatMode = viewModel::toggleCombatMode,
        onSetDiscoveryMode = viewModel::setDiscoveryMode,
        onStartDiscovery = viewModel::startDiscovery,
        onStopDiscovery = viewModel::stopDiscovery
    )
}
