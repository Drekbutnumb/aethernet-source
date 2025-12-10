package com.aethernet

// ═══════════════════════════════════════════════════════════════════════════════
// IMPORTS (These fix your "Unresolved reference" errors)
// ═══════════════════════════════════════════════════════════════════════════════

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController

// --- MODELS & VIEWMODELS (From your other files) ---
import com.aethernet.models.*

// --- CENTRAL THEME HELPERS (Must be in AppTheme.kt) ---
// (Ensure these are in your AppTheme.kt file)
import com.aethernet.AppColors
import com.aethernet.CyberShape
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import androidx.compose.foundation.BorderStroke

// --- CONTROL PANEL IMPORTS ---
import com.aethernet.ui.discovery.*
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.combat.CombatMode

// ═══════════════════════════════════════════════════════════════════════════════
// DISCOVERY ROUTE (This is the "Routing Script" you asked for)
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * This is the composable you will call from MainActivity.
 * It uses the simple factory to create your
 * ViewModel in 'test mode' automatically.
 */



// ═══════════════════════════════════════════════════════════════════════════════
// DISCOVERY SCREEN (Your original stateless UI)
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryScreen(
    // This signature is updated to accept the ViewModel's data
    state: DiscoveryState,
    discoveredNodes: List<DiscoveredDevice>,
    trustedFriends: List<TrustedFriend>,
    connectionRequests: List<ConnectionRequest>,
    logs: List<DiscoveryLog>,
    onAction: (DiscoveryAction) -> Unit,
    // NEW: Control panel state and actions
    controlState: ControlPanelState = ControlPanelState(),
    onToggleCombatMode: () -> Unit = {},
    onSetDiscoveryMode: (MeshDiscoveryService.ServiceDiscoveryMode) -> Unit = {},
    onStartDiscovery: () -> Unit = {},
    onStopDiscovery: () -> Unit = {}
) {
    val scrollState = rememberLazyListState()

    // Get theme from centralized system
    val modeTheme = CombatTheme.forMode(controlState.combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(controlState.combatMode)

    // Mode-specific background gradient
    val bgGradient = if (isSpecialMode) {
        Brush.verticalGradient(
            colors = listOf(
                modeTheme.background,
                Color(0xFF0A0208),
                AppColors.BackgroundDark
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF050810),
                AppColors.BackgroundDark,
                Color(0xFF050810)
            )
        )
    }

    Scaffold(
        topBar = {
            DiscoveryTopBarEnhanced(
                state = state,
                controlState = controlState,
                onAction = onAction,
                onToggleCombatMode = onToggleCombatMode,
                modeTheme = modeTheme
            )
        },
        containerColor = Color.Transparent
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgGradient)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                state = scrollState,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
                // NETWORK CONTROL PANEL (New - Command Center)
                item {
                    NetworkControlPanel(
                        state = controlState,
                        onToggleCombatMode = onToggleCombatMode,
                        onSetDiscoveryMode = onSetDiscoveryMode,
                        onStartDiscovery = onStartDiscovery,
                        onStopDiscovery = onStopDiscovery
                    )
                }

                // Scanning visualization (simplified, control panel handles controls)
                item {
                    ScanningSection(
                        state = state,
                        onAction = onAction,
                        modeTheme = modeTheme
                    )
                }

                if (connectionRequests.isNotEmpty()) {
                    item {
                        ConnectionRequestsSection(
                            requests = connectionRequests,
                            onAction = onAction,
                            modeTheme = modeTheme
                        )
                    }
                }

                item {
                    TrustedFriendsSection(
                        friends = trustedFriends,
                        onAction = onAction,
                        modeTheme = modeTheme
                    )
                }

                item {
                    DiscoveredNodesSection(
                        nodes = discoveredNodes,
                        state = state,
                        onAction = onAction,
                        modeTheme = modeTheme
                    )
                }

                item {
                    LogsSection(
                        logs = logs,
                        onAction = onAction,
                        modeTheme = modeTheme
                    )
                }

                // Bottom spacing
                item {
                    Spacer(modifier = Modifier.height(80.dp))
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED TOP BAR WITH MINI CONTROLS
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryTopBarEnhanced(
    state: DiscoveryState,
    controlState: ControlPanelState,
    onAction: (DiscoveryAction) -> Unit,
    onToggleCombatMode: () -> Unit,
    modeTheme: ModeColorScheme = CombatTheme.normalTheme
) {
    val isSpecialMode = CombatTheme.isSpecialMode(controlState.combatMode)
    val accentColor = modeTheme.primary

    TopAppBar(
        title = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Animated icon - speed adjusted per mode
                val rotation = rememberInfiniteTransition(label = "titleRotate")
                val angle by rotation.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween((4000 / modeTheme.animationSpeed).toInt(), easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "rotate"
                )

                // Custom themed radar icon
                Box(modifier = Modifier.size(28.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize().rotate(if (state.isScanning) angle else 0f)) {
                        val radarColor = accentColor

                        // Hexagonal radar rings
                        val hexPath1 = Path().apply {
                            val radius = size.minDimension / 2 * 0.9f
                            for (i in 0 until 6) {
                                val hexAngle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                val x = center.x + radius * kotlin.math.cos(hexAngle)
                                val y = center.y + radius * kotlin.math.sin(hexAngle)
                                if (i == 0) moveTo(x, y) else lineTo(x, y)
                            }
                            close()
                        }
                        drawPath(hexPath1, radarColor.copy(alpha = 0.3f), style = Stroke(1.dp.toPx()))

                        val hexPath2 = Path().apply {
                            val radius = size.minDimension / 2 * 0.55f
                            for (i in 0 until 6) {
                                val hexAngle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                val x = center.x + radius * kotlin.math.cos(hexAngle)
                                val y = center.y + radius * kotlin.math.sin(hexAngle)
                                if (i == 0) moveTo(x, y) else lineTo(x, y)
                            }
                            close()
                        }
                        drawPath(hexPath2, radarColor.copy(alpha = 0.5f), style = Stroke(1.dp.toPx()))

                        // Center dot
                        drawCircle(radarColor, radius = 3.dp.toPx(), center = center)

                        // Sweep line
                        val sweepEnd = Offset(
                            center.x,
                            center.y - size.minDimension / 2 * 0.9f
                        )
                        drawLine(radarColor, center, sweepEnd, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)

                        // Detection blips
                        drawCircle(radarColor.copy(alpha = 0.8f), radius = 2.dp.toPx(),
                            center = Offset(center.x + size.width * 0.25f, center.y - size.height * 0.15f))
                        drawCircle(radarColor.copy(alpha = 0.6f), radius = 1.5.dp.toPx(),
                            center = Offset(center.x - size.width * 0.2f, center.y + size.height * 0.2f))
                    }
                }

                // Mode-specific title
                val title = when (controlState.combatMode) {
                    CombatMode.NORMAL -> "DISCOVERY"
                    CombatMode.HIGH_PERFORMANCE -> "COMBAT SCAN"
                    CombatMode.STEALTH -> "COVERT SCAN"
                    CombatMode.EMERGENCY -> "SOS BROADCAST"
                }
                Text(
                    text = title,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp
                )

                // Status dot
                if (controlState.discovery.isRunning) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(modeTheme.success)
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (isSpecialMode)
                modeTheme.background.copy(alpha = 0.95f)
            else
                AppColors.BackgroundDark.copy(alpha = 0.95f)
        ),
        windowInsets = WindowInsets.statusBars,
        actions = {
            // Quick stats in top bar
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 8.dp)
            ) {
                // Peers count
                Text(
                    text = "${controlState.discovery.knownPeers}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                Icon(
                    imageVector = Icons.Outlined.People,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )

                Spacer(modifier = Modifier.width(8.dp))

                // Combat mode indicator - shows mode-specific icon
                val modeIcon = when (controlState.combatMode) {
                    CombatMode.NORMAL -> Icons.Outlined.Bolt
                    CombatMode.HIGH_PERFORMANCE -> Icons.Filled.Bolt
                    CombatMode.STEALTH -> Icons.Filled.VisibilityOff
                    CombatMode.EMERGENCY -> Icons.Filled.Warning
                }
                IconButton(
                    onClick = onToggleCombatMode,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = "Combat Mode",
                        tint = if (isSpecialMode) accentColor else modeTheme.textMuted
                    )
                }
            }
        }
    )
}


// ═══════════════════════════════════════════════════════════════════════════
// HELPER COMPOSABLES (Your existing UI code)
// ═══════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryTopBar(
    state: DiscoveryState,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    TopAppBar(
        title = { Text("Network Discovery", color = AppColors.TextPrimary) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = AppColors.BackgroundDark.copy(alpha = 0.8f)
        ),
        windowInsets = WindowInsets.statusBars,
        actions = {
            IconButton(onClick = {
                if (state.isScanning) {
                    onAction(DiscoveryAction.StopScan)
                } else {
                    onAction(DiscoveryAction.StartScan)
                }
            }) {
                Icon(
                    if (state.isScanning) Icons.Default.Close else Icons.Default.Refresh,
                    "Scan",
                    tint = modeTheme.info
                )
            }
        }
    )
}

@Composable
fun ScanningSection(
    state: DiscoveryState,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scan-pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ), label = "pulse-alpha"
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ), label = "pulse-scale"
    )

    val accentColor = modeTheme.primary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .padding(horizontal = 16.dp)
            .background(AppColors.BackgroundDark, RoundedCornerShape(24.dp))
            .border(1.dp, modeTheme.textSecondary.copy(alpha = 0.2f), RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (state.isScanning) {
            Box(
                Modifier
                    .matchParentSize()
                    .scale(pulseScale)
                    .alpha(pulseAlpha)
                    .background(accentColor.copy(alpha = 0.2f), CircleShape)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(16.dp)
        ) {
            // Custom themed radar icon
            Box(modifier = Modifier.size(56.dp)) {
                val infiniteTransition = rememberInfiniteTransition(label = "radar-spin")
                val radarRotation by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(3000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "radar-rotation"
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .rotate(if (state.isScanning) radarRotation else 0f)
                ) {
                    val radarColor = if (state.isScanning) accentColor else modeTheme.textSecondary

                    // Hexagonal radar rings
                    val hexPath1 = Path().apply {
                        val radius = size.minDimension / 2 * 0.95f
                        for (i in 0 until 6) {
                            val hexAngle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                            val x = center.x + radius * kotlin.math.cos(hexAngle)
                            val y = center.y + radius * kotlin.math.sin(hexAngle)
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                    drawPath(hexPath1, radarColor.copy(alpha = 0.3f), style = Stroke(1.5.dp.toPx()))

                    val hexPath2 = Path().apply {
                        val radius = size.minDimension / 2 * 0.6f
                        for (i in 0 until 6) {
                            val hexAngle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                            val x = center.x + radius * kotlin.math.cos(hexAngle)
                            val y = center.y + radius * kotlin.math.sin(hexAngle)
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                    drawPath(hexPath2, radarColor.copy(alpha = 0.5f), style = Stroke(1.5.dp.toPx()))

                    val hexPath3 = Path().apply {
                        val radius = size.minDimension / 2 * 0.3f
                        for (i in 0 until 6) {
                            val hexAngle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                            val x = center.x + radius * kotlin.math.cos(hexAngle)
                            val y = center.y + radius * kotlin.math.sin(hexAngle)
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                    drawPath(hexPath3, radarColor.copy(alpha = 0.7f), style = Stroke(1.dp.toPx()))

                    // Center hub
                    drawCircle(radarColor, radius = 5.dp.toPx(), center = center)
                    drawCircle(Color.White.copy(alpha = 0.8f), radius = 2.dp.toPx(), center = center)

                    // Sweep line
                    val sweepEnd = Offset(center.x, center.y - size.minDimension / 2 * 0.95f)
                    drawLine(radarColor, center, sweepEnd, strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)

                    // Detection blips
                    if (state.isScanning) {
                        drawCircle(radarColor.copy(alpha = 0.9f), radius = 3.dp.toPx(),
                            center = Offset(center.x + size.width * 0.28f, center.y - size.height * 0.18f))
                        drawCircle(radarColor.copy(alpha = 0.7f), radius = 2.5.dp.toPx(),
                            center = Offset(center.x - size.width * 0.22f, center.y + size.height * 0.25f))
                        drawCircle(radarColor.copy(alpha = 0.5f), radius = 2.dp.toPx(),
                            center = Offset(center.x + size.width * 0.1f, center.y + size.height * 0.3f))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (state.isScanning) "SCANNING NEARBY NODES" else "IDLE",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = if (state.isScanning) accentColor else AppColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = state.scanMode.name, // Use ScanMode from state
                fontSize = 12.sp,
                color = modeTheme.textSecondary
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (state.isScanning) {
                        onAction(DiscoveryAction.StopScan)
                    } else {
                        onAction(DiscoveryAction.StartScan)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isScanning) modeTheme.error.copy(alpha = 0.5f) else accentColor,
                    contentColor = if (state.isScanning) AppColors.TextPrimary else Color.Black
                ),
                shape = CircleShape
            ) {
                Text(if (state.isScanning) "Stop Scan" else "Start Scan")
            }
        }

        if (state.isScanning) {
            CircularProgressIndicator(
                progress = { state.scanProgress }, // Use lambda
                modifier = Modifier.size(200.dp),
                color = accentColor,
                trackColor = accentColor.copy(alpha = 0.2f),
                strokeWidth = 2.dp
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector,
    modeTheme: ModeColorScheme
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, title, tint = modeTheme.textSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = modeTheme.textSecondary,
            letterSpacing = 1.sp
        )
    }
}

@Composable
fun ConnectionRequestsSection(
    requests: List<ConnectionRequest>,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeader("CONNECTION REQUESTS (${requests.size})", Icons.Outlined.PersonAdd, modeTheme)
        Spacer(Modifier.height(12.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp)
        ) {
            items(requests, key = { it.id }) { request ->
                ConnectionRequestCard(request = request, onAction = onAction, modeTheme = modeTheme)
            }
        }
    }
}

@Composable
fun ConnectionRequestCard(
    request: ConnectionRequest,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.CardBackground),
        modifier = Modifier.width(240.dp),
        border = BorderStroke(1.dp, modeTheme.info.copy(alpha = 0.5f))
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = "Incoming Request",
                fontSize = 12.sp,
                color = modeTheme.info
            )
            Text(
                text = request.deviceName,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "ID: ${request.deviceId.take(12)}...",
                fontSize = 10.sp,
                color = modeTheme.textSecondary
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Button(
                    onClick = { onAction(DiscoveryAction.DeclineRequest(request)) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = modeTheme.error.copy(alpha = 0.2f),
                        contentColor = modeTheme.error
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(36.dp).weight(1f)
                ) {
                    Text("Decline", fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onAction(DiscoveryAction.AcceptRequest(request)) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = modeTheme.success.copy(alpha = 0.2f),
                        contentColor = modeTheme.success
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(36.dp).weight(1f)
                ) {
                    Text("Accept", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun DiscoveredNodesSection(
    nodes: List<DiscoveredDevice>,
    state: DiscoveryState,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeader("DISCOVERED NODES (${nodes.size})", Icons.Outlined.CellTower, modeTheme)
        Spacer(Modifier.height(12.dp))
        if (nodes.isEmpty() && !state.isScanning) { // Added check for scanning
            Text(
                "No nodes found. Start a scan to discover devices.",
                color = modeTheme.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp),
                fontSize = 14.sp
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                items(nodes, key = { it.id }) { node ->
                    DiscoveredNodeCard(node = node, onAction = onAction, modeTheme = modeTheme)
                }
            }
        }
    }
}

@Composable
fun DiscoveredNodeCard(
    node: DiscoveredDevice,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.CardBackground),
        modifier = Modifier.width(160.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = when(node.deviceType) {
                        DeviceType.PHONE -> Icons.Outlined.PhoneAndroid
                        DeviceType.TABLET -> Icons.Outlined.TabletAndroid
                        DeviceType.LAPTOP -> Icons.Outlined.Laptop
                        DeviceType.WATCH -> Icons.Outlined.Watch
                        DeviceType.RELAY -> Icons.Outlined.Router
                        DeviceType.UNKNOWN -> Icons.Outlined.Devices
                    },
                    contentDescription = node.deviceType.name,
                    tint = modeTheme.textSecondary,
                    modifier = Modifier.size(24.dp)
                )

                node.batteryLevel?.let {
                    val batteryColor = when {
                        it > 50 -> modeTheme.success
                        it > 20 -> modeTheme.warning
                        else -> modeTheme.error
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "$it%",
                            fontSize = 10.sp,
                            color = batteryColor
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.BatteryStd,
                            contentDescription = "Battery",
                            tint = batteryColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = node.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Signal: ${(node.signalStrength * 100).toInt()}%",
                fontSize = 12.sp,
                color = modeTheme.textSecondary
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onAction(DiscoveryAction.ConnectToDevice(node)) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = modeTheme.info.copy(alpha = 0.2f),
                    contentColor = modeTheme.info
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(
                    text = node.status.name.lowercase().replaceFirstChar { it.uppercase() },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun TrustedFriendsSection(
    friends: List<TrustedFriend>,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeader("TRUSTED FRIENDS (${friends.size})", Icons.Outlined.Security, modeTheme)
        Spacer(Modifier.height(12.dp))
        if (friends.isEmpty()) {
            Text(
                "No trusted friends found.",
                color = modeTheme.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp),
                fontSize = 14.sp
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                items(friends, key = { it.id }) { friend ->
                    TrustedFriendCard(friend = friend, onAction = onAction, modeTheme = modeTheme)
                }
            }
        }
    }
}

@Composable
fun TrustedFriendCard(
    friend: TrustedFriend,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(80.dp)
            .clickable { onAction(DiscoveryAction.PingFriend(friend)) }
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .background(AppColors.CardBackground, CircleShape)
                .border(2.dp, if (friend.isOnline) modeTheme.success else modeTheme.textSecondary, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(friend.avatar, fontSize = 24.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = friend.name,
            fontSize = 12.sp,
            color = AppColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (friend.isOnline) "Online" else formatLastSeen(friend.lastSeen),
            fontSize = 10.sp,
            color = if (friend.isOnline) modeTheme.success else modeTheme.textSecondary
        )
    }
}

@Composable
fun LogsSection(
    logs: List<DiscoveryLog>,
    onAction: (DiscoveryAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeader("CONNECTION LOGS", Icons.Outlined.Notes, modeTheme)
        Spacer(Modifier.height(8.dp))
        if (logs.isEmpty()) {
            Text(
                "No connection logs yet.",
                color = modeTheme.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp),
                fontSize = 14.sp
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp) // Limit height
                    .padding(horizontal = 16.dp)
                    .background(AppColors.CardBackground.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(8.dp)
            ) {
                LazyColumn(reverseLayout = true) {
                    items(logs, key = { it.id }) { log ->
                        LogItem(log = log, modeTheme = modeTheme)
                    }
                }
            }
        }
    }
}

@Composable
fun LogItem(
    log: DiscoveryLog,
    modeTheme: ModeColorScheme
) {
    val logColor = if (log.success) modeTheme.success else modeTheme.error
    val timeAgo = formatLastSeen(log.timestamp) // Assumes you have this in AppTheme.kt

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (log.success) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = logColor,
            modifier = Modifier.size(16.dp).padding(top = 2.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = "${log.action}: ${log.deviceName}",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )
            Text(
                text = timeAgo,
                fontSize = 12.sp,
                color = modeTheme.textSecondary
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// UTILITY FUNCTIONS (DELETED)
// ═══════════════════════════════════════════════════════════════════════════
//
// 'getBatteryColor' and 'formatLastSeen' have been DELETED from here.
// They must be moved to your central 'AppTheme.kt' file and imported
// (as I have done at the top of this file).
//