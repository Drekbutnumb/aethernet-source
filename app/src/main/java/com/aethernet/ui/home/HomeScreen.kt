package com.aethernet.ui.home


import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*
import androidx.compose.ui.unit.width
import com.aethernet.WarningItem
import com.aethernet.WarningSeverity
import com.aethernet.AppColors
import com.aethernet.DeviceCapabilities
import com.aethernet.ThreatLevel
import com.aethernet.MeshConnectionType
import com.aethernet.NodeType
import com.aethernet.NodeStatus
import com.aethernet.PartitionWarningState
import com.aethernet.QueueStatus
import com.aethernet.PowerStatus
import com.aethernet.PowerDrainLevel
import com.aethernet.EncryptionStatus
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.DeviceProfile
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import com.aethernet.core.TransportType

import com.aethernet.ui.theme.EnhancedNodeCard
import com.aethernet.ui.theme.FriendFilterToggle
import com.aethernet.ui.theme.PartitionWarningBanner
import com.aethernet.ui.theme.StatusIndicatorsRow
import com.aethernet.ui.theme.TransportStatusChips
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import com.aethernet.combat.CombatMode

// ═══════════════════════════════════════════════════════════════
// COLOR SYSTEM
// ═══════════════════════════════════════════════════════════════

// ═══════════════════════════════════════════════════════════════
// DEVICE CAPABILITY DETECTION
// ═══════════════════════════════════════════════════════════════

// ═══════════════════════════════════════════════════════════════
// MAIN HOME SCREEN COMPOSABLE
// ═══════════════════════════════════════════════════════════════
@Composable
fun rememberDeviceCapabilities(): com.aethernet.DeviceCapabilities {
    val context = LocalContext.current
    val profile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    return remember { com.aethernet.DeviceCapabilities.fromProfile(profile) }
}

@Composable
fun AetherNetEliteDashboard(
    meshState: MeshNetworkState = MeshNetworkState(),
    systemMetrics: SystemMetrics = SystemMetrics(),
    humanNodes: List<MeshNode> = emptyList(),
    deviceNodes: List<MeshNode> = emptyList(),
    recentActivity: List<RecentActivity> = emptyList(),
    // New enhanced state parameters
    partitionWarning: PartitionWarningState = PartitionWarningState(),
    queueStatus: QueueStatus = QueueStatus(),
    powerStatus: PowerStatus = PowerStatus(),
    encryptionStatus: EncryptionStatus = EncryptionStatus(),
    activeTransports: Set<TransportType> = emptySet(),
    showFriendsOnly: Boolean = false,
    // Callbacks
    onToggleMesh: () -> Unit = {},
    onActivateCombatMode: () -> Unit = {},
    onDeactivateCombatMode: () -> Unit = {},
    onNodeClick: (MeshNode) -> Unit = {},
    onNavigate: (String) -> Unit = {},
    onToggleFriendsFilter: () -> Unit = {}
) {
    val context = LocalContext.current
    val profile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    val deviceCapabilities = remember { DeviceCapabilities.fromProfile(profile) }
    val capabilities = rememberDeviceCapabilities()
    val currentTime = remember { mutableStateOf(System.currentTimeMillis()) }

    // Get theme from centralized system
    val modeTheme = CombatTheme.forMode(
        if (meshState.isCombatMode) CombatMode.HIGH_PERFORMANCE else CombatMode.NORMAL
    )


    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            currentTime.value = System.currentTimeMillis()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (meshState.isCombatMode) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF450A0A),
                            Color(0xFF7C2D12),
                            AppColors.BackgroundDark
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            AppColors.BackgroundDark,
                            Color(0xFF050810),
                            AppColors.BackgroundDark
                        )
                    )
                }
            )
    ) {
        // Animated Background Effects
        BackgroundEffects(meshState, capabilities)

        Column(modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            // Enhanced Header
            EnhancedHeader(
                meshState = meshState,
                systemMetrics = systemMetrics,
                currentTime = currentTime.value,
                capabilities = capabilities,
                onMenuClick = { onNavigate("settings") }
            )

            // Main Scrollable Content
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Critical Status Row
                item {
                    CriticalStatusRow(
                        meshState = meshState,
                        threatLevel = meshState.threatLevel,
                        capabilities = capabilities
                    )
                }

                // ═══════════════════════════════════════════════════════════════
                // NEW ENHANCED STATUS INDICATORS
                // ═══════════════════════════════════════════════════════════════

                // Partition Warning Banner (only shows if partitioned)
                if (partitionWarning.isPartitioned) {
                    item {
                        PartitionWarningBanner(
                            partitionState = partitionWarning,
                            meshState = meshState,
                            capabilities = capabilities
                        )
                    }
                }

                // Status Indicators Row (Encryption, Power, Queue)
                item {
                    StatusIndicatorsRow(
                        queueStatus = queueStatus,
                        powerStatus = powerStatus,
                        encryptionStatus = encryptionStatus,
                        meshState = meshState,
                        capabilities = capabilities,
                        modeTheme = modeTheme
                    )
                }

                // Transport Status Chips
                if (activeTransports.isNotEmpty()) {
                    item {
                        TransportStatusChips(
                            activeTransports = activeTransports,
                            meshState = meshState,
                            modeTheme = modeTheme
                        )
                    }
                }

                // Primary Network Control
                item {
                    PrimaryNetworkControl(
                        meshState = meshState,
                        systemMetrics = systemMetrics,
                        capabilities = capabilities,
                        onToggleMesh = onToggleMesh
                    )
                }

                // Combat Mode Section
                if (!meshState.isCombatMode && meshState.isActive) {
                    item {
                        CombatModeActivationCard(
                            onActivate = onActivateCombatMode,
                            capabilities = capabilities
                        )
                    }
                } else if (meshState.isCombatMode) {
                    item {
                        ActiveCombatModeCard(
                            onDeactivate = onDeactivateCombatMode,
                            capabilities = capabilities
                        )
                    }
                }

                // System Performance Dashboard
                item {
                    SystemPerformanceDashboard(
                        systemMetrics = systemMetrics,
                        meshState = meshState,
                        capabilities = capabilities
                    )
                }

                // Connection Type & Mesh Stats
                item {
                    ConnectionTypeCard(
                        meshState = meshState,
                        systemMetrics = systemMetrics,
                        capabilities = capabilities
                    )
                }

                // ═══════════════════════════════════════════════════════════════
                // FRIEND FILTER TOGGLE
                // ═══════════════════════════════════════════════════════════════
                if (humanNodes.isNotEmpty() || deviceNodes.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "NETWORK NODES",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                letterSpacing = 1.5.sp
                            )

                            FriendFilterToggle(
                                showFriendsOnly = showFriendsOnly,
                                onToggle = onToggleFriendsFilter,
                                meshState = meshState
                            )
                        }
                    }
                }

                // Friends List (Human Nodes)
                if (humanNodes.isNotEmpty()) {
                    item {
                        HumanNodesSection(
                            nodes = humanNodes,
                            meshState = meshState,
                            capabilities = capabilities,
                            onNodeClick = onNodeClick,
                            showFriendsOnly = showFriendsOnly
                        )
                    }
                }

                // Device Nodes Section
                if (deviceNodes.isNotEmpty()) {
                    item {
                        DeviceNodesSection(
                            nodes = deviceNodes,
                            meshState = meshState,
                            capabilities = capabilities,
                            onNodeClick = onNodeClick
                        )
                    }
                }

                // Mini Map Snapshot
                if (meshState.isActive && (humanNodes.isNotEmpty() || deviceNodes.isNotEmpty())) {
                    item {
                        MiniMeshMapSnapshot(
                            allNodes = humanNodes + deviceNodes,
                            meshState = meshState,
                            capabilities = capabilities,
                            onExpandClick = { onNavigate("map") }
                        )
                    }
                }

                // Recent Activity Feed
                if (recentActivity.isNotEmpty()) {
                    item {
                        RecentActivitySection(
                            activities = recentActivity.take(5),
                            meshState = meshState,
                            capabilities = capabilities
                        )
                    }
                }

                // Quick Actions Grid
                item {
                    QuickActionsGrid(
                        meshState = meshState,
                        capabilities = capabilities,
                        onNavigate = onNavigate
                    )
                }

                item { Spacer(modifier = Modifier.height(80.dp)) }
            }
        }

        // Fixed Bottom Navigation

    }
}

// ═══════════════════════════════════════════════════════════════
// BACKGROUND EFFECTS
// ═══════════════════════════════════════════════════════════════

@Composable
fun BackgroundEffects(
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities
) {
    when (capabilities.tier) {
        DeviceCapabilities.PerformanceTier.HIGH,
        DeviceCapabilities.PerformanceTier.ULTRA -> {
            AnimatedGridPattern(meshState, capabilities)
            FloatingParticles(meshState, capabilities)
            if (meshState.isActive) {
                RadarSweepEffect(meshState, capabilities)
            }
        }
        DeviceCapabilities.PerformanceTier.MEDIUM -> {
            AnimatedGridPattern(meshState, capabilities)
        }
        DeviceCapabilities.PerformanceTier.LOW -> {
            StaticGradientOverlay()
        }
    }
}

@Composable
fun AnimatedGridPattern(meshState: MeshNetworkState, capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "gridPattern")
    val offsetY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(
            animation = tween(25000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gridOffset"
    )

    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.03f,
        targetValue = if (meshState.isCombatMode) 0.15f else 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val gridColor = if (meshState.isCombatMode)
            AppColors.CombatRed
        else
            AppColors.CyanPrimary

        val spacing = 60f

        for (i in 0..(size.height / spacing).toInt() + 2) {
            val y = (i * spacing - offsetY) % size.height
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f,
                alpha = pulseAlpha
            )
        }

        for (i in 0..(size.width / spacing).toInt()) {
            drawLine(
                color = gridColor,
                start = Offset(i * spacing, 0f),
                end = Offset(i * spacing, size.height),
                strokeWidth = 1f,
                alpha = pulseAlpha * 0.7f
            )
        }
    }
}

@Composable
fun FloatingParticles(meshState: MeshNetworkState, capabilities: DeviceCapabilities) {
    Box(modifier = Modifier.fillMaxSize()) {
        repeat(capabilities.maxParticleCount) { index ->
            FloatingParticle(index, meshState, capabilities)
        }
    }
}

@Composable
fun FloatingParticle(index: Int, meshState: MeshNetworkState, capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "particle$index")

    val offsetX by infiniteTransition.animateFloat(
        initialValue = (index * 45f) % 400f,
        targetValue = ((index * 45f) % 400f) + 30f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 4000 + (index * 200),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "particleX$index"
    )

    val offsetY by infiniteTransition.animateFloat(
        initialValue = (index * 55f) % 800f,
        targetValue = ((index * 55f) % 800f) + 120f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 5000 + (index * 300),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "particleY$index"
    )

    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "particleAlpha$index"
    )

    val particleColor = if (meshState.isCombatMode)
        AppColors.CombatOrange
    else
        AppColors.CyanPrimary

    Box(
        modifier = Modifier
            .offset(x = offsetX.dp, y = offsetY.dp)
            .size((2 + index % 4).dp)
            .clip(CircleShape)
            .alpha(alpha)
            .background(particleColor)
    )
}

@Composable
fun RadarSweepEffect(meshState: MeshNetworkState, capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "radarSweep")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (meshState.isCombatMode) 3000 else 8000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepRotation"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val centerX = size.width / 2
        val centerY = size.height / 2
        val radius = size.minDimension * 0.6f

        val angleRad = (rotation - 90) * (PI / 180).toFloat()
        val endX = centerX + cos(angleRad) * radius
        val endY = centerY + sin(angleRad) * radius

        val sweepColor = if (meshState.isCombatMode)
            AppColors.CombatRed
        else
            AppColors.CyanPrimary

        drawLine(
            color = sweepColor,
            start = Offset(centerX, centerY),
            end = Offset(endX, endY),
            strokeWidth = 2f,
            alpha = 0.12f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun StaticGradientOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        AppColors.CardBackground.copy(alpha = 0.2f),
                        Color.Transparent
                    ),
                    radius = 1000f
                )
            )
    )
}

// ═══════════════════════════════════════════════════════════════
// ENHANCED HEADER
// ═══════════════════════════════════════════════════════════════

@Composable
fun EnhancedHeader(
    meshState: MeshNetworkState,
    systemMetrics: SystemMetrics,
    currentTime: Long,
    capabilities: DeviceCapabilities,
    onMenuClick: () -> Unit
) {
    val time = remember(currentTime) {
        java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date(currentTime))
    }

    val uptime = remember(meshState.uptime) {
        val hours = meshState.uptime / 3600
        val minutes = (meshState.uptime % 3600) / 60
        val seconds = meshState.uptime % 60
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (meshState.isCombatMode)
            Color(0xFF450A0A).copy(alpha = 0.96f)
        else
            AppColors.BackgroundDark.copy(alpha = 0.96f),
        tonalElevation = if (capabilities.enableShadows) 12.dp else 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(58.dp)) {
                        if (capabilities.supportsBlur) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .blur(18.dp)
                                    .background(
                                        if (meshState.isCombatMode)
                                            AppColors.CombatRed.copy(alpha = 0.6f)
                                        else
                                            AppColors.CyanPrimary.copy(alpha = 0.6f),
                                        CircleShape
                                    )
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (meshState.isCombatMode)
                                        Brush.linearGradient(
                                            colors = listOf(
                                                AppColors.CombatRed,
                                                AppColors.CombatOrange
                                            )
                                        )
                                    else
                                        Brush.linearGradient(
                                            colors = listOf(
                                                AppColors.CyanPrimary,
                                                AppColors.BluePrimary
                                            )
                                        )
                                )
                                .border(
                                    2.dp,
                                    if (meshState.isCombatMode)
                                        AppColors.CombatRed
                                    else
                                        AppColors.CyanPrimary,
                                    RoundedCornerShape(16.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (meshState.isCombatMode)
                                    Icons.Filled.Bolt
                                else
                                    Icons.Filled.Shield,
                                contentDescription = "AetherNet",
                                modifier = Modifier.size(32.dp),
                                tint = Color.White
                            )
                        }
                    }

                    Column {
                        Text(
                            text = if (meshState.isCombatMode)
                                "COMBAT MODE"
                            else
                                "AETHERNET",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 1.8.sp
                        )
                        Text(
                            text = time,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (meshState.isCombatMode)
                                AppColors.CombatOrange
                            else
                                AppColors.CyanPrimary
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "UPTIME",
                        fontSize = 10.sp,
                        color = AppColors.TextSecondary,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = uptime,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (meshState.isActive)
                            AppColors.MeshActive
                        else
                            AppColors.TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PulsingStatusDot(
                        isActive = meshState.isActive,
                        isCombatMode = meshState.isCombatMode,
                        capabilities = capabilities
                    )

                    Text(
                        text = if (meshState.isActive)
                            "MESH ACTIVE"
                        else
                            "MESH OFFLINE",
                        fontSize = 12.sp,
                        color = if (meshState.isActive)
                            AppColors.MeshActive
                        else
                            AppColors.TextMuted,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )

                    Text("•", fontSize = 12.sp, color = AppColors.TextMuted)

                    Text(
                        text = "${meshState.activeNodes}/${meshState.meshSize} NODES",
                        fontSize = 12.sp,
                        color = if (meshState.isCombatMode)
                            AppColors.CombatYellow
                        else
                            AppColors.CyanPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SignalCellularAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = getSignalColor(systemMetrics.signalStrength)
                    )
                    Text(
                        text = "${(systemMetrics.signalStrength * 100).toInt()}%",
                        fontSize = 12.sp,
                        color = getSignalColor(systemMetrics.signalStrength),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun PulsingStatusDot(
    isActive: Boolean,
    isCombatMode: Boolean,
    capabilities: DeviceCapabilities
) {
    val infiniteTransition = rememberInfiniteTransition(label = "statusPulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val dotColor = when {
        !isActive -> AppColors.TextMuted
        isCombatMode -> AppColors.CombatRed
        else -> AppColors.MeshActive
    }

    Box(
        modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(dotColor)
            .alpha(if (isActive && capabilities.supportsComplexAnimations) alpha else 1f)
    )
}

// ═══════════════════════════════════════════════════════════════
// CRITICAL STATUS ROW
// ═══════════════════════════════════════════════════════════════

@Composable
fun CriticalStatusRow(
    meshState: MeshNetworkState,
    threatLevel: ThreatLevel,
    capabilities: DeviceCapabilities
) {
    val (backgroundColor, borderColor, textColor, threatText) = when (threatLevel) {
        ThreatLevel.NONE -> listOf(
            AppColors.MetricGood.copy(alpha = 0.12f),
            AppColors.MetricGood,
            AppColors.MetricGood,
            "SECURE"
        )
        ThreatLevel.LOW -> listOf(
            AppColors.ThreatLow.copy(alpha = 0.12f),
            AppColors.ThreatLow,
            AppColors.ThreatLow,
            "ELEVATED"
        )
        ThreatLevel.ELEVATED -> listOf(
            AppColors.ThreatHigh.copy(alpha = 0.12f),
            AppColors.ThreatHigh,
            AppColors.ThreatHigh,
            "WARNING"
        )
        ThreatLevel.CRITICAL -> listOf(
            AppColors.ThreatHigh.copy(alpha = 0.2f),
            AppColors.ThreatHigh,
            AppColors.ThreatHigh,
            "CRITICAL"
        )
        // --- THIS FIXES THE ERROR ---
        // This 'else' branch will catch 'HIGH' and any
        // other state you don't explicitly handle.
        else -> listOf(
            AppColors.ThreatHigh.copy(alpha = 0.12f),
            AppColors.ThreatHigh,
            AppColors.ThreatHigh,
            "WARNING" // Or "HIGH", "UNKNOWN", etc.
        )
        // ---------------------------------
    }

    val pulseAnim = rememberInfiniteTransition(label = "threatPulse")
    val pulseAlpha by pulseAnim.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = backgroundColor as Color
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 6.dp else 0.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, borderColor as Color, RoundedCornerShape(18.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(textColor as Color)
                        .alpha(if (capabilities.supportsComplexAnimations) pulseAlpha else 1f)
                )

                Text(
                    text = "THREAT LEVEL",
                    fontSize = 13.sp,
                    color = AppColors.TextSecondary,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = threatText as String,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = textColor as Color,
                letterSpacing = 2.sp
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// PRIMARY NETWORK CONTROL
// ═══════════════════════════════════════════════════════════════

@Composable
fun PrimaryNetworkControl(
    meshState: MeshNetworkState,
    systemMetrics: SystemMetrics,
    capabilities: DeviceCapabilities,
    onToggleMesh: () -> Unit
) {
    val pulseAnim = rememberInfiniteTransition(label = "meshPulse")
    val pulseScale by pulseAnim.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(2500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isCombatMode)
                Color(0xFF7F1D1D).copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 10.dp else 0.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (meshState.isActive)
                            "NETWORK OPERATIONAL"
                        else
                            "NETWORK OFFLINE",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (meshState.isActive)
                            AppColors.MeshActive
                        else
                            AppColors.TextMuted,
                        letterSpacing = 1.8.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "AetherNet Mesh",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "${meshState.activeNodes}/${meshState.meshSize} nodes • ${(systemMetrics.meshIntegrity * 100).toInt()}% integrity",
                        fontSize = 14.sp,
                        color = AppColors.TextSecondary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .scale(
                            if (meshState.isActive && capabilities.supportsComplexAnimations)
                                pulseScale
                            else
                                1f
                        )
                        .clip(CircleShape)
                        .background(
                            if (meshState.isActive)
                                if (meshState.isCombatMode)
                                    AppColors.CombatRed.copy(alpha = 0.2f)
                                else
                                    AppColors.CyanPrimary.copy(alpha = 0.2f)
                            else
                                AppColors.TextMuted.copy(alpha = 0.1f)
                        )
                        .border(
                            3.dp,
                            if (meshState.isActive)
                                if (meshState.isCombatMode)
                                    AppColors.CombatRed
                                else
                                    AppColors.CyanPrimary
                            else
                                AppColors.TextMuted,
                            CircleShape
                        )
                        .clickable { onToggleMesh() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (meshState.isActive)
                            Icons.Filled.Wifi
                        else
                            Icons.Filled.WifiOff,
                        contentDescription = "Toggle Mesh",
                        modifier = Modifier.size(40.dp),
                        tint = if (meshState.isActive)
                            if (meshState.isCombatMode)
                                AppColors.CombatRed
                            else
                                AppColors.CyanPrimary
                        else
                            AppColors.TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MetricChip(
                    icon = Icons.Outlined.SignalCellularAlt,
                    label = "Signal",
                    value = "${(systemMetrics.signalStrength * 100).toInt()}%",
                    color = getSignalColor(systemMetrics.signalStrength),
                    meshState = meshState
                )

                MetricChip(
                    icon = Icons.Outlined.Speed,
                    label = "Latency",
                    value = "${systemMetrics.latency}ms",
                    color = if (meshState.isCombatMode)
                        AppColors.CombatOrange
                    else
                        AppColors.BluePrimary,
                    meshState = meshState
                )

                MetricChip(
                    icon = Icons.Outlined.TrendingUp,
                    label = "Bandwidth",
                    value = "${systemMetrics.bandwidth.toInt()}MB/s",
                    color = if (meshState.isCombatMode)
                        AppColors.CombatYellow
                    else
                        AppColors.CyanPrimary,
                    meshState = meshState
                )
            }
        }
    }
}

@Composable
fun MetricChip(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    meshState: MeshNetworkState
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = color
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Text(
            text = label,
            fontSize = 10.sp,
            color = AppColors.TextMuted,
            fontWeight = FontWeight.Medium
        )
    }
}

// ═══════════════════════════════════════════════════════════════
// COMBAT MODE CARDS
// ═══════════════════════════════════════════════════════════════

@Composable
fun CombatModeActivationCard(
    onActivate: () -> Unit,
    capabilities: DeviceCapabilities
) {
    val pulseAnim = rememberInfiniteTransition(label = "combatPulse")
    val pulseAlpha by pulseAnim.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onActivate() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.CombatGradient)
                .border(
                    2.dp,
                    AppColors.CombatRed.copy(
                        alpha = if (capabilities.supportsComplexAnimations)
                            pulseAlpha
                        else
                            0.8f
                    ),
                    RoundedCornerShape(20.dp)
                )
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = Color.White
                )

                Text(
                    text = "ACTIVATE COMBAT MODE",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

@Composable
fun ActiveCombatModeCard(
    onDeactivate: () -> Unit,
    capabilities: DeviceCapabilities
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF450A0A).copy(alpha = 0.5f)
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 8.dp else 0.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, AppColors.CombatRed, RoundedCornerShape(20.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = AppColors.CombatRed
                    )

                    Text(
                        text = "COMBAT MODE ACTIVE",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.5.sp
                    )
                }

                TextButton(onClick = onDeactivate) {
                    Text(
                        text = "STOP",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.CombatRed
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Feature chips - 2x2 grid layout for better alignment
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // First row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CombatFeatureChip(
                        label = "MAX TX",
                        color = AppColors.CombatRed,
                        capabilities = capabilities,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    CombatFeatureChip(
                        label = "1s SCAN",
                        color = AppColors.CombatOrange,
                        capabilities = capabilities,
                        modifier = Modifier.weight(1f)
                    )
                }
                // Second row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CombatFeatureChip(
                        label = "PARALLEL",
                        color = AppColors.CombatYellow,
                        capabilities = capabilities,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    CombatFeatureChip(
                        label = "MIN LAT",
                        color = AppColors.MeshActive,
                        capabilities = capabilities,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun CombatFeatureChip(
    label: String,
    color: Color,
    capabilities: DeviceCapabilities,
    modifier: Modifier = Modifier
) {
    val pulseAnim = rememberInfiniteTransition(label = "feature$label")
    val pulseAlpha by pulseAnim.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.2f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(
                    color.copy(
                        alpha = if (capabilities.supportsComplexAnimations) pulseAlpha else 0.8f
                    )
                )
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            letterSpacing = 0.5.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════
// SYSTEM PERFORMANCE DASHBOARD
// ═══════════════════════════════════════════════════════════════

@Composable
fun SystemPerformanceDashboard(
    systemMetrics: SystemMetrics,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isCombatMode)
                Color(0xFF7F1D1D).copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 8.dp else 0.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "SYSTEM PERFORMANCE",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.5.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Real-time metrics",
                        fontSize = 13.sp,
                        color = AppColors.TextSecondary
                    )
                }

                Icon(
                    imageVector = Icons.Outlined.Speed,
                    contentDescription = null,
                    tint = if (meshState.isCombatMode)
                        AppColors.CombatOrange
                    else
                        AppColors.CyanPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            PerformanceMetricBar(
                label = "CPU Usage",
                value = systemMetrics.cpuUsage,
                color = getMetricColor(systemMetrics.cpuUsage),
                meshState = meshState
            )

            Spacer(modifier = Modifier.height(16.dp))

            PerformanceMetricBar(
                label = "Memory Usage",
                value = systemMetrics.memoryUsage,
                color = getMetricColor(systemMetrics.memoryUsage),
                meshState = meshState
            )

            Spacer(modifier = Modifier.height(16.dp))

            PerformanceMetricBar(
                label = "Network Integrity",
                value = systemMetrics.meshIntegrity,
                color = if (meshState.isCombatMode)
                    AppColors.CombatYellow
                else
                    AppColors.MeshActive,
                meshState = meshState
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SystemStatChip(
                    icon = Icons.Outlined.Memory,
                    label = "Packet Loss",
                    value = "${(systemMetrics.packetLoss * 100).toInt()}%",
                    color = if (systemMetrics.packetLoss > 0.05f)
                        AppColors.MetricBad
                    else
                        AppColors.MetricGood
                )

                SystemStatChip(
                    icon = Icons.Outlined.BatteryFull,
                    label = "Battery",
                    value = "${systemMetrics.batteryLevel}%",
                    color = getBatteryColor(systemMetrics.batteryLevel)
                )

                SystemStatChip(
                    icon = Icons.Outlined.NetworkCheck,
                    label = "Quality",
                    value = "${((systemMetrics.signalStrength + (1 - systemMetrics.packetLoss)) / 2 * 100).toInt()}%",
                    color = AppColors.CyanPrimary
                )
            }
        }
    }
}

@Composable
fun PerformanceMetricBar(
    label: String,
    value: Float,
    color: Color,
    meshState: MeshNetworkState
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                color = AppColors.TextSecondary,
                fontWeight = FontWeight.Medium
            )

            Text(
                text = "${(value * 100).toInt()}%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(AppColors.BackgroundDark)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(color.copy(alpha = 0.7f), color)
                        )
                    )
            )
        }
    }
}

@Composable
fun SystemStatChip(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AppColors.BackgroundDark)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = color
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Text(
            text = label,
            fontSize = 10.sp,
            color = AppColors.TextMuted
        )
    }
}

// ═══════════════════════════════════════════════════════════════
// CONNECTION TYPE CARD
// ═══════════════════════════════════════════════════════════════

@Composable
fun ConnectionTypeCard(
    meshState: MeshNetworkState,
    systemMetrics: SystemMetrics,
    capabilities: DeviceCapabilities
) {
    val connectionIcon = when (meshState.connectionType) {
        MeshConnectionType.WIFI_DIRECT -> Icons.Outlined.Wifi
        MeshConnectionType.WIFI_AWARE -> Icons.Outlined.WifiTethering
        MeshConnectionType.BLUETOOTH_LE -> Icons.Outlined.Bluetooth
        MeshConnectionType.HYBRID -> Icons.Outlined.CellTower
        MeshConnectionType.OFFLINE -> Icons.Outlined.WifiOff
    }

    val connectionColor = when (meshState.connectionType) {
        MeshConnectionType.WIFI_DIRECT -> AppColors.CyanPrimary
        MeshConnectionType.WIFI_AWARE -> AppColors.GreenSuccess
        MeshConnectionType.BLUETOOTH_LE -> AppColors.BluePrimary
        MeshConnectionType.HYBRID -> AppColors.MeshHybrid
        MeshConnectionType.OFFLINE -> AppColors.TextMuted
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isCombatMode)
                Color(0xFF7F1D1D).copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 6.dp else 0.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CONNECTION MODE",
                    fontSize = 11.sp,
                    color = AppColors.TextMuted,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = connectionIcon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = connectionColor
                    )

                    Text(
                        text = if (meshState.isCombatMode)
                            "COMBAT"
                        else
                            meshState.connectionType.name.replace("_", " "),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = connectionColor
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Nodes:",
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                    Text(
                        text = "${meshState.activeNodes}/${meshState.meshSize}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (meshState.isCombatMode)
                            AppColors.CombatOrange
                        else
                            AppColors.CyanPrimary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Integrity:",
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                    Text(
                        text = "${(systemMetrics.meshIntegrity * 100).toInt()}%",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.MeshActive
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// HUMAN NODES SECTION (Friends List)
// ═══════════════════════════════════════════════════════════════

@Composable
fun HumanNodesSection(
    nodes: List<MeshNode>,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    onNodeClick: (MeshNode) -> Unit,
    showFriendsOnly: Boolean = false
) {
    // Filter nodes based on friend filter
    val displayNodes = if (showFriendsOnly) {
        nodes.filter { it.isFriend }
    } else {
        nodes
    }

    if (displayNodes.isEmpty()) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isCombatMode)
                Color(0xFF7F1D1D).copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 8.dp else 0.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (showFriendsOnly) "FRIENDS" else "CONNECTED PEERS",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.5.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${displayNodes.count { it.status == NodeStatus.ONLINE }} online",
                            fontSize = 13.sp,
                            color = AppColors.MeshActive
                        )
                        if (!showFriendsOnly) {
                            val friendCount = displayNodes.count { it.isFriend }
                            if (friendCount > 0) {
                                Text(
                                    text = "• $friendCount friends",
                                    fontSize = 13.sp,
                                    color = AppColors.CyanPrimary
                                )
                            }
                        }
                    }
                }

                Icon(
                    imageVector = Icons.Outlined.People,
                    contentDescription = null,
                    tint = if (meshState.isCombatMode)
                        AppColors.CombatOrange
                    else
                        AppColors.CyanPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                displayNodes.take(4).forEach { node ->
                    EnhancedNodeCard(node, meshState, capabilities, onNodeClick)
                }
            }

            if (displayNodes.size > 4) {
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = { /* Navigate to full list */ },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "VIEW ALL ${nodes.size} FRIENDS",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (meshState.isCombatMode)
                            AppColors.CombatOrange
                        else
                            AppColors.CyanPrimary
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// DEVICE NODES SECTION
// ═══════════════════════════════════════════════════════════════

@Composable
fun DeviceNodesSection(
    nodes: List<MeshNode>,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    onNodeClick: (MeshNode) -> Unit
) {
    if (nodes.isEmpty()) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isCombatMode)
                Color(0xFF7F1D1D).copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 8.dp else 0.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MESH DEVICES",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.5.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${nodes.count { it.status == NodeStatus.ONLINE }} active",
                            fontSize = 13.sp,
                            color = AppColors.MeshActive
                        )
                        val encryptedCount = nodes.count { it.isEncrypted }
                        Text(
                            text = "• $encryptedCount encrypted",
                            fontSize = 13.sp,
                            color = AppColors.MeshActive.copy(alpha = 0.7f)
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Outlined.Devices,
                    contentDescription = null,
                    tint = if (meshState.isCombatMode)
                        AppColors.CombatYellow
                    else
                        AppColors.BluePrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                nodes.take(3).forEach { node ->
                    EnhancedNodeCard(node, meshState, capabilities, onNodeClick)
                }
            }

            if (nodes.size > 3) {
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = { /* Navigate to full list */ },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "VIEW ALL ${nodes.size} DEVICES",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (meshState.isCombatMode)
                            AppColors.CombatYellow
                        else
                            AppColors.BluePrimary
                    )
                }
            }
        }
    }
}

@Composable
fun NodeCard(
    node: MeshNode,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    onClick: (MeshNode) -> Unit
) {
    val statusColor = when (node.status) {
        NodeStatus.ONLINE -> AppColors.MeshActive
        NodeStatus.IDLE -> AppColors.ThreatLow
        NodeStatus.CRITICAL -> AppColors.MetricBad
        NodeStatus.OFFLINE -> AppColors.TextMuted
    }

    val typeIcon = when (node.type) {
        NodeType.HUMAN -> Icons.Outlined.Person
        NodeType.DEVICE -> Icons.Outlined.Devices
        NodeType.RELAY -> Icons.Outlined.Router
        NodeType.GATEWAY -> Icons.Outlined.Hub
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(node) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.BackgroundDark
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (node.status == NodeStatus.CRITICAL)
                        AppColors.MetricBad.copy(alpha = 0.5f)
                    else
                        Color.Transparent,
                    RoundedCornerShape(16.dp)
                )
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.2f))
                        .border(2.dp, statusColor.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )

                        Text(
                            text = node.status.name,
                            fontSize = 11.sp,
                            color = statusColor,
                            fontWeight = FontWeight.Bold
                        )

                        if (node.distance != null) {
                            Text("•", fontSize = 11.sp, color = AppColors.TextMuted)
                            Text(
                                text = "${node.distance.toInt()}km",
                                fontSize = 11.sp,
                                color = AppColors.TextSecondary
                            )
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SignalCellularAlt,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = getSignalColor(node.signalStrength)
                    )
                    Text(
                        text = "${(node.signalStrength * 100).toInt()}%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = getSignalColor(node.signalStrength)
                    )
                }

                if (node.batteryLevel != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BatteryFull,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = getBatteryColor(node.batteryLevel)
                        )
                        Text(
                            text = "${node.batteryLevel}%",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = getBatteryColor(node.batteryLevel)
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// MINI MESH MAP SNAPSHOT
// ═══════════════════════════════════════════════════════════════

@Composable
fun MiniMeshMapSnapshot(
    allNodes: List<MeshNode>,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    onExpandClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isCombatMode)
                Color(0xFF7F1D1D).copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 8.dp else 0.dp
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MESH TOPOLOGY",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.5.sp
                    )

                    Text(
                        text = "${allNodes.size} nodes visualized",
                        fontSize = 12.sp,
                        color = if (meshState.isCombatMode)
                            AppColors.CombatOrange
                        else
                            AppColors.CyanPrimary
                    )
                }

                IconButton(onClick = onExpandClick) {
                    Icon(
                        imageVector = Icons.Outlined.ZoomOutMap,
                        contentDescription = "Expand Map",
                        tint = if (meshState.isCombatMode)
                            AppColors.CombatOrange
                        else
                            AppColors.CyanPrimary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                MiniMeshVisualization(allNodes, meshState, capabilities)
            }
        }
    }
}

@Composable
fun MiniMeshVisualization(
    nodes: List<MeshNode>,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val centerX = size.width / 2
        val centerY = size.height / 2
        val radius = size.minDimension / 2 - 20

        val meshColor = if (meshState.isCombatMode)
            AppColors.CombatRed
        else
            AppColors.CyanPrimary

        // Draw center node (user)
        drawCircle(
            color = meshColor,
            radius = 10f,
            center = Offset(centerX, centerY)
        )

        drawCircle(
            color = meshColor,
            radius = 15f,
            center = Offset(centerX, centerY),
            alpha = 0.3f,
            style = Stroke(width = 2f)
        )

        // Plot other nodes
        nodes.forEachIndexed { index, node ->
            val angle = (index.toFloat() / nodes.size) * 2 * PI.toFloat()
            val distance = if (node.distance != null)
                (node.distance / 5f).coerceIn(0.3f, 1f)
            else
                0.7f

            val x = centerX + cos(angle) * radius * distance
            val y = centerY + sin(angle) * radius * distance

            val nodeColor = when (node.status) {
                NodeStatus.ONLINE -> AppColors.MeshActive
                NodeStatus.IDLE -> AppColors.ThreatLow
                NodeStatus.CRITICAL -> AppColors.MetricBad
                NodeStatus.OFFLINE -> AppColors.TextMuted
            }

            // Connection line
            if (node.status == NodeStatus.ONLINE) {
                drawLine(
                    color = nodeColor,
                    start = Offset(centerX, centerY),
                    end = Offset(x, y),
                    strokeWidth = 1.5f,
                    alpha = 0.3f
                )
            }

            // Node dot
            drawCircle(
                color = nodeColor,
                radius = 6f,
                center = Offset(x, y)
            )

            if (capabilities.supportsComplexAnimations && node.status == NodeStatus.ONLINE) {
                drawCircle(
                    color = nodeColor,
                    radius = 10f,
                    center = Offset(x, y),
                    alpha = 0.2f
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// RECENT ACTIVITY SECTION
// ═══════════════════════════════════════════════════════════════

@Composable
fun RecentActivitySection(
    activities: List<RecentActivity>,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isCombatMode)
                Color(0xFF7F1D1D).copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 8.dp else 0.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "RECENT ACTIVITY",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.5.sp
                    )

                    Text(
                        text = "Last ${activities.size} events",
                        fontSize = 13.sp,
                        color = AppColors.TextSecondary
                    )
                }

                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = if (meshState.isCombatMode)
                        AppColors.CombatOrange
                    else
                        AppColors.CyanPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                activities.forEach { activity ->
                    ActivityItem(activity, meshState)
                }
            }
        }
    }
}

@Composable
fun ActivityItem(activity: RecentActivity, meshState: MeshNetworkState) {
    val activityIcon = when (activity.type) {
        ActivityType.JOIN -> Icons.Outlined.PersonAdd
        ActivityType.DISCONNECT -> Icons.Outlined.PersonRemove
        ActivityType.MESSAGE -> Icons.Outlined.Message
        ActivityType.ALERT -> Icons.Outlined.Warning
        ActivityType.SYSTEM -> Icons.Outlined.Settings
    }

    val severityColor = when (activity.severity) {
        ActivitySeverity.INFO -> AppColors.CyanPrimary
        ActivitySeverity.WARNING -> AppColors.ThreatLow
        ActivitySeverity.CRITICAL -> AppColors.ThreatHigh
    }

    val timeAgo = remember(activity.timestamp) {
        val diff = (System.currentTimeMillis() - activity.timestamp) / 1000
        when {
            diff < 60 -> "${diff}s ago"
            diff < 3600 -> "${diff / 60}m ago"
            else -> "${diff / 3600}h ago"
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AppColors.BackgroundDark)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = activityIcon,
            contentDescription = null,
            tint = severityColor,
            modifier = Modifier.size(20.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = activity.message,
                fontSize = 13.sp,
                color = Color.White,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = timeAgo,
                fontSize = 11.sp,
                color = AppColors.TextMuted
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// QUICK ACTIONS GRID
// ═══════════════════════════════════════════════════════════════

@Composable
fun QuickActionsGrid(
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    onNavigate: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "QUICK ACTIONS",
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            letterSpacing = 1.5.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickActionButton(
                icon = Icons.Outlined.Refresh,
                label = "Reconnect",
                gradient = if (meshState.isCombatMode)
                    Brush.linearGradient(listOf(AppColors.CombatRed, AppColors.CombatOrange))
                else
                    Brush.linearGradient(listOf(AppColors.CyanPrimary, AppColors.BluePrimary)),
                onClick = { /* Reconnect action */ },
                modifier = Modifier.weight(1f)
            )

            QuickActionButton(
                icon = Icons.Outlined.Security,
                label = "Secure",
                gradient = if (meshState.isCombatMode)
                    Brush.linearGradient(listOf(AppColors.CombatOrange, AppColors.CombatYellow))
                else
                    Brush.linearGradient(listOf(AppColors.MeshActive, Color(0xFF059669))),
                onClick = { /* Security action */ },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickActionButton(
                icon = Icons.Outlined.Radar,
                label = "Scan",
                gradient = if (meshState.isCombatMode)
                    Brush.linearGradient(listOf(AppColors.CombatYellow, AppColors.MeshActive))
                else
                    Brush.linearGradient(listOf(AppColors.BluePrimary, AppColors.MeshHybrid)),
                onClick = { onNavigate("scan") },
                modifier = Modifier.weight(1f)
            )

            QuickActionButton(
                icon = Icons.Outlined.Settings,
                label = "Settings",
                gradient = Brush.linearGradient(
                    listOf(AppColors.MeshHybrid, Color(0xFF7C3AED))
                ),
                onClick = { onNavigate("settings") },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun QuickActionButton(
    icon: ImageVector,
    label: String,
    gradient: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .height(100.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(32.dp),
                    tint = Color.White
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = label.uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    letterSpacing = 1.5.sp
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// ENHANCED BOTTOM NAVIGATION
// ═══════════════════════════════════════════════════════════════


// ═══════════════════════════════════════════════════════════════════════════════
// COMBAT MODE WARNING DIALOGS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun CombatModeWarning1Dialog(
    viewModel: HomeScreenViewModel,
    onDismiss: () -> Unit
) {
    val warning = viewModel.getWarning1Content()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A0A0A),
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = AppColors.CombatRed,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = warning.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AppColors.CombatRed,
                        letterSpacing = 1.5.sp
                    )
                }
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.heightIn(max = 400.dp)
            ) {
                items(warning.warnings) { item ->
                    WarningItemCard(item)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { viewModel.onWarning1Continue() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.CombatRed
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "CONTINUE",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.onWarning1Cancel() }) {
                Text(
                    text = "CANCEL",
                    color = AppColors.TextSecondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
fun CombatModeWarning2Dialog(
    viewModel: HomeScreenViewModel,
    onDismiss: () -> Unit
) {
    val warning = viewModel.getWarning2Content()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0A1A0A),
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = AppColors.CombatYellow,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = warning.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AppColors.CombatYellow,
                        letterSpacing = 1.5.sp
                    )
                }
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.heightIn(max = 400.dp)
            ) {
                items(warning.warnings) { item ->
                    WarningItemCard(item)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { viewModel.onWarning2Activate() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.CombatYellow
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "ACTIVATE",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = Color.Black
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.onWarning2Back() }) {
                Text(
                    text = "BACK",
                    color = AppColors.TextSecondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
fun WarningItemCard(item: WarningItem) {
    val severityColor = when (item.severity) {
        WarningSeverity.CRITICAL -> AppColors.CombatRed
        WarningSeverity.HIGH -> AppColors.CombatOrange
        WarningSeverity.MEDIUM -> AppColors.CombatYellow
        WarningSeverity.INFO -> AppColors.CyanPrimary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = severityColor.copy(alpha = 0.1f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = item.icon,
                fontSize = 24.sp,
                modifier = Modifier.align(Alignment.Top)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = severityColor
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = item.description,
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
fun CombatModeActivatingScreen(progress: Float) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF450A0A),
                        Color(0xFF7C2D12),
                        Color(0xFF450A0A)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = null,
                tint = AppColors.CombatRed,
                modifier = Modifier
                    .size(80.dp)
                    .rotate(progress * 360f)
            )

            Text(
                text = when {
                    progress < 0.3f -> "SCANNING..."
                    progress < 0.7f -> "OPTIMIZING..."
                    else -> "READY"
                },
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = AppColors.CombatRed,
                letterSpacing = 3.sp
            )

            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .width(200.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = AppColors.CombatRed,
                trackColor = AppColors.CombatRed.copy(alpha = 0.2f)
            )

            Text(
                text = "${(progress * 100).toInt()}%",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.CombatOrange
            )
        }
    }
}
@Composable
fun HomeScreenWithDialogs(
    homeViewModel: HomeScreenViewModel,
    onShowBiometric: () -> Unit
) {
    val uiState by homeViewModel.uiState.collectAsState()
    val combatModeState by homeViewModel.combatModeState.collectAsState()
    val showFriendsOnly by homeViewModel.showFriendsOnly.collectAsState()

    // Toast state for showing messages
    var toastMessage by remember { mutableStateOf<String?>(null) }

    // Collect effects and handle them
    LaunchedEffect(Unit) {
        homeViewModel.effects.collect { effect ->
            when (effect) {
                is HomeScreenEffect.ShowToast -> {
                    toastMessage = effect.message
                }
                is HomeScreenEffect.Navigate -> {
                    // Navigation handled elsewhere
                }
                is HomeScreenEffect.ShowNodeDetails -> {
                    // Node details handled elsewhere
                }
            }
        }
    }

    // Show toast when message is set
    toastMessage?.let { message ->
        LaunchedEffect(message) {
            // Auto-dismiss after 3 seconds
            kotlinx.coroutines.delay(3000)
            toastMessage = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Main dashboard with all enhanced features
        AetherNetEliteDashboard(
            meshState = uiState.meshState,
            systemMetrics = uiState.systemMetrics,
            humanNodes = uiState.humanNodes,
            deviceNodes = uiState.deviceNodes,
            recentActivity = uiState.recentActivity,
            // New enhanced state
            partitionWarning = uiState.partitionWarning,
            queueStatus = uiState.queueStatus,
            powerStatus = uiState.powerStatus,
            encryptionStatus = uiState.encryptionStatus,
            activeTransports = uiState.activeTransports,
            showFriendsOnly = showFriendsOnly,
            // Callbacks
            onToggleMesh = { homeViewModel.onAction(HomeScreenAction.ToggleMesh) },
            onActivateCombatMode = { homeViewModel.onAction(HomeScreenAction.ActivateCombatMode) },
            onDeactivateCombatMode = { homeViewModel.onAction(HomeScreenAction.DeactivateCombatMode) },
            onNodeClick = { node -> homeViewModel.onAction(HomeScreenAction.NodeClicked(node)) },
            onNavigate = { route -> homeViewModel.onAction(HomeScreenAction.NavigateTo(route)) },
            onToggleFriendsFilter = { homeViewModel.onAction(HomeScreenAction.ToggleFriendsFilter) }
        )

        // Combat mode dialogs
        when (combatModeState) {
            is CombatModeState.Warning1 -> {
                CombatModeWarning1Dialog(
                    viewModel = homeViewModel,
                    onDismiss = { homeViewModel.onWarning1Cancel() }
                )
            }
            is CombatModeState.Warning2 -> {
                CombatModeWarning2Dialog(
                    viewModel = homeViewModel,
                    onDismiss = { homeViewModel.onWarning2Back() }
                )
            }
            is CombatModeState.Activating -> {
                val progress = (combatModeState as CombatModeState.Activating).progress
                CombatModeActivatingScreen(progress = progress)
            }
            else -> { /* Nothing */ }
        }

        // Toast overlay at bottom of screen
        toastMessage?.let { message ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 100.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.CardBackground)
                        .border(1.dp, AppColors.CyanPrimary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                ) {
                    Text(
                        text = message,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        color = AppColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
// ═══════════════════════════════════════════════════════════════
// UTILITY FUNCTIONS
// ═══════════════════════════════════════════════════════════════

fun getSignalColor(strength: Float): Color {
    return when {
        strength > 0.7f -> AppColors.MetricGood
        strength > 0.4f -> AppColors.ThreatLow
        else -> AppColors.MetricBad
    }
}

fun getBatteryColor(level: Int): Color {
    return when {
        level > 50 -> AppColors.MetricGood
        level > 20 -> AppColors.ThreatLow
        else -> AppColors.MetricBad
    }
}

fun getMetricColor(usage: Float): Color {
    return when {
        usage < 0.6f -> AppColors.MetricGood
        usage < 0.8f -> AppColors.ThreatLow
        else -> AppColors.MetricBad
    }
}

// ═══════════════════════════════════════════════════════════════
// PREVIEW FOR DEVELOPMENT
// ═══════════════════════════════════════════════════════════════

/*
@Preview(showBackground = true, backgroundColor = 0xFF0A0E12)
@Composable
fun PreviewAetherNetHomeDashboard() {
    val sampleHumanNodes = listOf(
        MeshNode(
            id = "node_1",
            name = "Alice Cooper",
            type = NodeType.HUMAN,
            status = NodeStatus.ONLINE,
            signalStrength = 0.92f,
            lastSeen = System.currentTimeMillis() - 5000,
            distance = 0.3f,
            batteryLevel = 87
        ),
        MeshNode(
            id = "node_2",
            name = "Bob Johnson",
            type = NodeType.HUMAN,
            status = NodeStatus.ONLINE,
            signalStrength = 0.78f,
            lastSeen = System.currentTimeMillis() - 3000,
            distance = 1.2f,
            batteryLevel = 64
        ),
        MeshNode(
            id = "node_3",
            name = "Charlie Davis",
            type = NodeType.HUMAN,
            status = NodeStatus.IDLE,
            signalStrength = 0.45f,
            lastSeen = System.currentTimeMillis() - 30000,
            distance = 4.5f,
            batteryLevel = 22
        )
    )

    val sampleDeviceNodes = listOf(
        MeshNode(
            id = "device_1",
            name = "Relay Station Alpha",
            type = NodeType.RELAY,
            status = NodeStatus.ONLINE,
            signalStrength = 0.95f,
            lastSeen = System.currentTimeMillis() - 1000,
            distance = 0.8f,
            batteryLevel = null
        ),
        MeshNode(
            id = "device_2",
            name = "Gateway Node",
            type = NodeType.GATEWAY,
            status = NodeStatus.ONLINE,
            signalStrength = 0.88f,
            lastSeen = System.currentTimeMillis() - 2000,
            distance = 1.5f,
            batteryLevel = 91
        )
    )

    val sampleActivity = listOf(
        RecentActivity(
            timestamp = System.currentTimeMillis() - 120000,
            type = ActivityType.JOIN,
            message = "Alice Cooper joined the mesh network",
            severity = ActivitySeverity.INFO
        ),
        RecentActivity(
            timestamp = System.currentTimeMillis() - 300000,
            type = ActivityType.ALERT,
            message = "Charlie Davis battery critical (22%)",
            severity = ActivitySeverity.WARNING
        ),
        RecentActivity(
            timestamp = System.currentTimeMillis() - 480000,
            type = ActivityType.SYSTEM,
            message = "Encryption key rotation successful",
            severity = ActivitySeverity.INFO
        ),
        RecentActivity(
            timestamp = System.currentTimeMillis() - 720000,
            type = ActivityType.MESSAGE,
            message = "New broadcast from Gateway Node",
            severity = ActivitySeverity.INFO
        )
    )

    AetherNetHomeDashboard(
        meshState = MeshNetworkState(
            isActive = true,
            connectionType = MeshConnectionType.HYBRID,
            threatLevel = ThreatLevel.NONE,
            meshSize = 8,
            activeNodes = 5,
            uptime = 14532L,
            isCombatMode = false
        ),
        systemMetrics = SystemMetrics(
            signalStrength = 0.87f,
            latency = 42,
            meshIntegrity = 0.94f,
            packetLoss = 0.02f,
            cpuUsage = 0.45f,
            memoryUsage = 0.62f,
            batteryLevel = 76,
            bandwidth = 2.4f
        ),
        humanNodes = sampleHumanNodes,
        deviceNodes = sampleDeviceNodes,
        recentActivity = sampleActivity
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF450A0A)
@Composable
fun PreviewAetherNetHomeDashboardCombatMode() {
    val sampleHumanNodes = listOf(
        MeshNode(
            id = "node_1",
            name = "Alpha Team Lead",
            type = NodeType.HUMAN,
            status = NodeStatus.ONLINE,
            signalStrength = 0.96f,
            lastSeen = System.currentTimeMillis() - 2000,
            distance = 0.2f,
            batteryLevel = 92
        ),
        MeshNode(
            id = "node_2",
            name = "Bravo Support",
            type = NodeType.HUMAN,
            status = NodeStatus.ONLINE,
            signalStrength = 0.91f,
            lastSeen = System.currentTimeMillis() - 1500,
            distance = 0.5f,
            batteryLevel = 78
        )
    )

    val sampleDeviceNodes = listOf(
        MeshNode(
            id = "device_1",
            name = "Tactical Relay",
            type = NodeType.RELAY,
            status = NodeStatus.ONLINE,
            signalStrength = 0.98f,
            lastSeen = System.currentTimeMillis() - 500,
            distance = 0.3f,
            batteryLevel = null
        )
    )

    AetherNetHomeDashboard(
        meshState = MeshNetworkState(
            isActive = true,
            connectionType = MeshConnectionType.HYBRID,
            threatLevel = ThreatLevel.ELEVATED,
            meshSize = 3,
            activeNodes = 3,
            uptime = 1847L,
            isCombatMode = true
        ),
        systemMetrics = SystemMetrics(
            signalStrength = 0.96f,
            latency = 12,
            meshIntegrity = 0.98f,
            packetLoss = 0.01f,
            cpuUsage = 0.82f,
            memoryUsage = 0.75f,
            batteryLevel = 54,
            bandwidth = 4.8f
        ),
        humanNodes = sampleHumanNodes,
        deviceNodes = sampleDeviceNodes,
        recentActivity = emptyList()
    )
}
*/