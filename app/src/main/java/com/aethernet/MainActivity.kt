package com.aethernet

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.ui.biometric.BiometricHardwareScanScreen
import androidx.activity.compose.BackHandler
import com.aethernet.security.EncryptedUserPreferences
import dagger.hilt.android.AndroidEntryPoint
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
// ═══════════════════════════════════════════════════════════════════════════════
// SCREEN IMPORTS
// ═══════════════════════════════════════════════════════════════════════════════
import com.aethernet.ui.messaging.MessagingScreen
import com.aethernet.ui.messaging.rememberMessagingIntegration
import com.aethernet.ui.discovery.DiscoveryRoute
import com.aethernet.Registration.AuthenticationScreen
import com.aethernet.friends.actions.FriendActionsHandler
import com.aethernet.navigation.friendsNavGraph
import com.aethernet.navigation.FriendsRoutes
import com.aethernet.EnhancedSettingsState
import com.aethernet.EnhancedSettingsCategory
import com.aethernet.EnhancedSettingsScreen
import com.aethernet.ui.home.HomeScreenViewModel
import com.aethernet.ui.home.HomeScreenWithDialogs
import com.aethernet.ui.home.HomeScreenEffect
import com.aethernet.ui.home.CombatModeState
import com.aethernet.ui.mesh.NetworkMeshViewModel
import com.aethernet.ui.mesh.NetworkMeshScreen
import javax.inject.Inject

// ═══════════════════════════════════════════════════════════════════════════════
// VIEWMODEL IMPORTS
// ═══════════════════════════════════════════════════════════════════════════════
import com.aethernet.ui.messaging.MessagingViewModel
import com.aethernet.ui.discovery.DiscoveryViewModel
import com.aethernet.viewmodel.EnhancedSettingsViewModel

// ═══════════════════════════════════════════════════════════════════════════════
// STATE/ACTION IMPORTS
// ═══════════════════════════════════════════════════════════════════════════════

import com.aethernet.ui.messaging.MessagingEffect
import com.aethernet.ui.messaging.MessagingAction
import com.aethernet.ui.messaging.MessagingScreen as MessagingScreenState

// ═══════════════════════════════════════════════════════════════════════════════
// MAIN ACTIVITY - HILT ENTRY POINT
// ═══════════════════════════════════════════════════════════════════════════════

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var friendActionsHandler: FriendActionsHandler

    private var biometricCallback: (() -> Unit)? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    private fun requestRequiredPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            ))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES)
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val toRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (toRequest.isNotEmpty()) {
            permissionLauncher.launch(toRequest.toTypedArray())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DeviceCapabilitiesManager.startDynamicMonitoring(this)
        requestRequiredPermissions()
        val userPrefs = EncryptedUserPreferences(this)

        setContent {
            AetherNetTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AetherNetApp(
                        userPrefs = userPrefs,
                        friendActionsHandler = friendActionsHandler,
                        onShowBiometric = { callback ->
                            biometricCallback = callback
                            showBiometricPrompt()
                        }
                    )
                }
            }
        }
    }

    private fun showBiometricPrompt() {
        val executor = ContextCompat.getMainExecutor(this)

        val biometricPrompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    runOnUiThread { biometricCallback?.invoke() }
                }
                override fun onAuthenticationFailed() { super.onAuthenticationFailed() }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Combat Mode Authorization")
            .setSubtitle("Authenticate to activate maximum performance mode")
            .setDescription("This will enable all P2P radios at maximum power")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        biometricPrompt.authenticate(promptInfo)
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// MAIN APP COMPOSABLE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun AetherNetApp(
    userPrefs: EncryptedUserPreferences,
    friendActionsHandler: FriendActionsHandler,
    onShowBiometric: (callback: () -> Unit) -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "auth"
    val context = LocalContext.current
    val capabilities = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }

    // ViewModels via Hilt
    val homeViewModel: HomeScreenViewModel = hiltViewModel()
    val messagingViewModel: MessagingViewModel = hiltViewModel()
    val networkMeshViewModel: NetworkMeshViewModel = hiltViewModel()

    // Collect states
    val homeUiState by homeViewModel.uiState.collectAsState()
    val isCombatMode = homeUiState.meshState.isCombatMode
    val messagingScreenState by messagingViewModel.currentScreen.collectAsState()

    // Sync combat mode
    LaunchedEffect(isCombatMode) {
        networkMeshViewModel.setCombatMode(isCombatMode)
    }

    // Navbar visibility logic
    val isInChat = messagingScreenState is MessagingScreenState.Conversation
    val hideNavbar = currentRoute == "auth" || currentRoute == "biometric_scan" || isInChat

    // Determine if glow effects should be enabled based on tier
    val enableGlow = capabilities.tier != DeviceCapabilitiesManager.PerformanceTier.LOW

    // Background gradient
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isCombatMode) {
                    Brush.verticalGradient(
                        listOf(Color(0xFF1A0505), Color(0xFF2D0A0A), Color(0xFF0A0E12))
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(AppColors.BackgroundDark, Color(0xFF050810), AppColors.BackgroundDark)
                    )
                }
            )
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = Color.Unspecified,
            bottomBar = {
                if (!hideNavbar) {
                    CyberpunkBottomNavBar(
                        currentRoute = currentRoute,
                        isCombatMode = isCombatMode,
                        enableGlow = enableGlow,
                        onNavigate = { route ->
                            if (route != currentRoute) {
                                navController.navigate(route) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = "home",
                    modifier = Modifier.fillMaxSize()
                ) {
                    // AUTH
                    composable("auth") {
                        AuthenticationScreen(
                            onAuthSuccess = { _ ->
                                navController.navigate("home") { popUpTo("auth") { inclusive = true } }
                            },
                            onNavigateToMain = {
                                navController.navigate("home") { popUpTo("auth") { inclusive = true } }
                            }
                        )
                    }

                    // BIOMETRIC SCAN
                    composable("biometric_scan") {
                        BiometricHardwareScanScreen(
                            navController = navController,
                            onScanComplete = { _ ->
                                navController.navigate("home") { popUpTo("biometric_scan") { inclusive = true } }
                            }
                        )
                    }

                    // HOME
                    composable("home") {
                        HomeScreenRoute(
                            homeViewModel = homeViewModel,
                            navController = navController,
                            onShowBiometric = onShowBiometric
                        )
                    }

                    // DISCOVERY
                    composable("discovery") {
                        DiscoveryRoute(
                            navController = navController,
                            onNodeClick = { nodeId ->
                                navController.navigate(FriendsRoutes.nodeProfile(nodeId))
                            }
                        )
                    }

                    // MESSAGES
                    composable("messages") {
                        MessagingRoute(
                            messagingViewModel = messagingViewModel,
                            friendActionsHandler = friendActionsHandler,
                            navController = navController,
                            isCombatMode = isCombatMode
                        )
                    }

                    // MESH
                    composable("mesh") {
                        NetworkMeshRoute(
                            networkMeshViewModel = networkMeshViewModel,
                            navController = navController,
                            isCombatMode = isCombatMode
                        )
                    }

                    // SETTINGS
                    composable("settings") {
                        SettingsRoute(navController = navController)
                    }

                    // RECOVERY
                    composable("recovery") {
                        RecoveryPlaceholder(navController = navController, isCombatMode = isCombatMode)
                    }

                    // FRIENDS NAVIGATION - Add Node, Node Profile, Chat User Info
                    friendsNavGraph(
                        navController = navController,
                        isCombatMode = isCombatMode,
                        snackbarHostState = SnackbarHostState()
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CYBERPUNK BOTTOM NAVIGATION BAR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun CyberpunkBottomNavBar(
    modifier: Modifier = Modifier,
    currentRoute: String,
    isCombatMode: Boolean,
    enableGlow: Boolean,
    onNavigate: (String) -> Unit
) {
    val items = listOf(
        NavItem("home", Icons.Outlined.Home, Icons.Filled.Home, "HOME"),
        NavItem("discovery", Icons.Outlined.Radar, Icons.Filled.Radar, "SCAN"),
        NavItem("messages", Icons.Outlined.Email, Icons.Filled.Email, "COMMS"),
        NavItem("mesh", Icons.Outlined.Hub, Icons.Filled.Hub, "MESH"),
        NavItem("settings", Icons.Outlined.Settings, Icons.Filled.Settings, "CONFIG")
    )

    val infiniteTransition = rememberInfiniteTransition(label = "navbar")

    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    val combatPulse by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "combat"
    )

    val scanlineOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 72f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scanline"
    )

    val primaryColor = if (isCombatMode) AppColors.ThreatHigh else AppColors.CyanPrimary
    val effectiveGlow = if (isCombatMode) glowAlpha * combatPulse else glowAlpha

    Box(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        // Glow layer
        if (enableGlow) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(y = 6.dp)
                    .blur(24.dp)
                    .background(primaryColor.copy(alpha = 0.35f * effectiveGlow), RoundedCornerShape(32.dp))
            )
        }

        // Main container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF0A0F14).copy(alpha = 0.97f),
                            Color(0xFF0D1218).copy(alpha = 0.99f),
                            Color(0xFF080C10)
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = effectiveGlow * 0.8f),
                            primaryColor.copy(alpha = 0.1f),
                            primaryColor.copy(alpha = effectiveGlow * 0.6f),
                            primaryColor.copy(alpha = 0.1f),
                            primaryColor.copy(alpha = effectiveGlow * 0.8f)
                        )
                    ),
                    shape = RoundedCornerShape(20.dp)
                )
        ) {
            // Scanline effect
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.04f }
                    .drawBehind {
                        val lineY = scanlineOffset.dp.toPx()
                        drawLine(
                            color = Color.White,
                            start = Offset(0f, lineY),
                            end = Offset(size.width, lineY),
                            strokeWidth = 2f
                        )
                    }
            )

            // Inner glow line at top
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                primaryColor.copy(alpha = effectiveGlow * 0.5f),
                                primaryColor.copy(alpha = effectiveGlow),
                                primaryColor.copy(alpha = effectiveGlow * 0.5f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // Navigation items
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { item ->
                    CyberpunkNavItem(
                        item = item,
                        isSelected = currentRoute == item.route,
                        isCombatMode = isCombatMode,
                        enableGlow = enableGlow,
                        onClick = { onNavigate(item.route) }
                    )
                }
            }
        }

        // Corner tech accents
        val accentAlpha = effectiveGlow * 0.9f

        // Top left
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 16.dp, y = (-1).dp)
                .width(20.dp)
                .height(2.dp)
                .background(primaryColor.copy(alpha = accentAlpha))
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 14.dp, y = 1.dp)
                .width(2.dp)
                .height(12.dp)
                .background(primaryColor.copy(alpha = accentAlpha * 0.6f))
        )

        // Top right
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-16).dp, y = (-1).dp)
                .width(20.dp)
                .height(2.dp)
                .background(primaryColor.copy(alpha = accentAlpha))
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-14).dp, y = 1.dp)
                .width(2.dp)
                .height(12.dp)
                .background(primaryColor.copy(alpha = accentAlpha * 0.6f))
        )

        // Bottom accent line
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 1.dp)
                .width(80.dp)
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            primaryColor.copy(alpha = accentAlpha),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

@Composable
private fun CyberpunkNavItem(
    item: NavItem,
    isSelected: Boolean,
    isCombatMode: Boolean,
    enableGlow: Boolean,
    onClick: () -> Unit
) {
    val primaryColor = if (isCombatMode) AppColors.ThreatHigh else AppColors.CyanPrimary
    val inactiveColor = AppColors.TextMuted

    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.15f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 400f),
        label = "scale"
    )

    val iconAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.5f,
        animationSpec = tween(200),
        label = "alpha"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "item")
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Column(
        modifier = Modifier
            .width(60.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Selected background
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.25f),
                                    primaryColor.copy(alpha = 0.05f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            // Glow behind icon
            if (isSelected && enableGlow) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .blur(14.dp)
                        .background(primaryColor.copy(alpha = 0.5f * glowPulse), CircleShape)
                )
            }

            // Icon
            Icon(
                imageVector = if (isSelected) item.selectedIcon else item.icon,
                contentDescription = item.label,
                modifier = Modifier
                    .size(24.dp)
                    .scale(scale)
                    .alpha(iconAlpha),
                tint = if (isSelected) primaryColor else inactiveColor
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Label
        Text(
            text = item.label,
            fontSize = 8.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = if (isSelected) primaryColor else inactiveColor.copy(alpha = 0.6f),
            letterSpacing = 0.8.sp
        )

        // Selection indicator
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .width(if (isSelected) 16.dp else 0.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(
                    if (isSelected) primaryColor.copy(alpha = glowPulse)
                    else Color.Transparent
                )
        )
    }
}

private data class NavItem(
    val route: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val label: String
)

// ═══════════════════════════════════════════════════════════════════════════════
// SCREEN ROUTES
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun HomeScreenRoute(
    homeViewModel: HomeScreenViewModel,
    navController: NavController,
    onShowBiometric: (callback: () -> Unit) -> Unit
) {
    val combatModeState by homeViewModel.combatModeState.collectAsState()

    LaunchedEffect(combatModeState) {
        if (combatModeState is CombatModeState.BiometricAuth) {
            onShowBiometric { homeViewModel.onBiometricSuccess() }
        }
    }

    LaunchedEffect(Unit) {
        homeViewModel.effects.collect { effect ->
            when (effect) {
                is HomeScreenEffect.Navigate -> navController.navigate(effect.route)
                is HomeScreenEffect.ShowNodeDetails -> { }
                is HomeScreenEffect.ShowToast -> { }
            }
        }
    }

    HomeScreenWithDialogs(
        homeViewModel = homeViewModel,
        onShowBiometric = { onShowBiometric { homeViewModel.onBiometricSuccess() } }
    )
}

@Composable
private fun MessagingRoute(
    messagingViewModel: MessagingViewModel,
    friendActionsHandler: FriendActionsHandler,
    navController: NavController,
    isCombatMode: Boolean
) {
    // Create messaging integration with navigation support
    val integration = rememberMessagingIntegration(
        viewModel = messagingViewModel,
        friendActions = friendActionsHandler,
        onNavigateToAddFriend = {
            navController.navigate(FriendsRoutes.ADD_NODE)
        },
        snackbarHostState = null
    )

    BackHandler { integration.onAction(MessagingAction.BackPressed) }

    LaunchedEffect(Unit) {
        messagingViewModel.effects.collect { effect ->
            when (effect) {
                is MessagingEffect.NavigateBack -> navController.navigateUp()
                is MessagingEffect.ShowError -> { /* Handle error toast */ }
                is MessagingEffect.ShowSuccess -> { /* Handle success toast */ }
                is MessagingEffect.CopyToClipboard -> { /* Handle copy */ }
                is MessagingEffect.ShowForwardDialog -> { /* Handle forward */ }
                is MessagingEffect.OpenMediaPreview -> { /* Handle media preview */ }
                is MessagingEffect.RequestLocationPermission -> { /* Handle location */ }
                is MessagingEffect.RequestMicrophonePermission -> { /* Handle mic */ }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isCombatMode) Color(0xFF1A0505) else Color.Transparent)
    ) {
        MessagingScreen(
            viewModel = messagingViewModel,
            onNavigateBack = { navController.navigateUp() }
        )
    }
}

@Composable
private fun NetworkMeshRoute(
    networkMeshViewModel: NetworkMeshViewModel,
    navController: NavController,
    isCombatMode: Boolean
) {
    val meshState by networkMeshViewModel.meshState.collectAsState()
    val nodes by networkMeshViewModel.nodes.collectAsState()
    val connections by networkMeshViewModel.connections.collectAsState()
    val anomalies by networkMeshViewModel.anomalies.collectAsState()
    val tracedRoute by networkMeshViewModel.tracedRoute.collectAsState()
    val pingResults by networkMeshViewModel.pingResults.collectAsState()
    val routeTraceMode by networkMeshViewModel.routeTraceMode.collectAsState()
    val selectedSourceNode by networkMeshViewModel.selectedSourceNode.collectAsState()
    val selectedTargetNode by networkMeshViewModel.selectedTargetNode.collectAsState()

    DisposableEffect(Unit) {
        networkMeshViewModel.activateMesh()
        onDispose { }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isCombatMode) Color(0xFF1A0505) else Color.Transparent)
    ) {
        NetworkMeshScreen(
            meshState = meshState,
            nodes = nodes,
            connectionsEnhanced = connections,
            anomalies = anomalies,
            routeTraceMode = routeTraceMode,
            selectedSourceNode = selectedSourceNode,
            selectedTargetNode = selectedTargetNode,
            tracedRoute = tracedRoute,
            pingResults = pingResults,
            onNodeClick = { node -> networkMeshViewModel.onNodeClicked(node) },
            onRefreshScan = { networkMeshViewModel.startNetworkScan() },
            onToggleViewMode = { },
            onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
            onEnableRouteTrace = { networkMeshViewModel.enableRouteTraceMode() },
            onDisableRouteTrace = { networkMeshViewModel.disableRouteTraceMode() },
            onClearRouteTrace = { networkMeshViewModel.clearRouteTrace() },
            onPingNode = { nodeId -> networkMeshViewModel.pingNode(nodeId) }
        )
    }
}

@Composable
private fun SettingsRoute(navController: NavController) {
    val viewModel: EnhancedSettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()

    EnhancedSettingsScreen(
        state = state,
        onCategorySelected = { viewModel.selectCategory(it) },
        onSettingChanged = { key, value -> viewModel.onSettingChanged(key, value) },
        onNavigateBack = { navController.navigateUp() },
        onNavigateToProfile = { },
        onAvatarSelected = { viewModel.uploadAvatar(it) },
        onChangePassword = { c, n, cf -> viewModel.changePassword(c, n, cf) },
        onResendVerificationEmail = { viewModel.resendVerificationEmail() },
        onLogout = {
            viewModel.logout()
            navController.navigate("auth") { popUpTo(0) { inclusive = true } }
        },
        onExportAccount = { viewModel.exportAccount() },
        onDeleteAccount = { viewModel.deleteAccount() },
        onClearCache = { viewModel.clearCache(it) },
        onExportData = { viewModel.exportData() },
        onImportData = { viewModel.importData() },
        onResetAILearning = { viewModel.resetAILearning() },
        onExportLogs = { },
        onResetSettings = { }
    )

    if (state.isLoading || state.isSaving) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = AppColors.CyanPrimary)
        }
    }
}

@Composable
private fun RecoveryPlaceholder(navController: NavController, isCombatMode: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isCombatMode) Color(0xFF1A0505) else Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "ACCOUNT RECOVERY",
                color = if (isCombatMode) AppColors.WarningYellow else AppColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "[ COMING SOON ]",
                color = AppColors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 3.sp
            )
            Spacer(modifier = Modifier.height(24.dp))
            TextButton(onClick = { navController.navigateUp() }) {
                Text(
                    "← RETURN",
                    color = if (isCombatMode) AppColors.ThreatHigh else AppColors.CyanPrimary,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}