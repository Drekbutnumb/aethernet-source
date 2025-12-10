package com.aethernet.ui.messaging

// ═══════════════════════════════════════════════════════════════════════════════
// AETHERNET MESSAGING UI - PRODUCTION POLISHED EDITION
// Advanced P2P Mesh Network Communication Interface
// Unified Design System with Complete State Coverage
// Performance-Optimized with Device-Tier Adaptive Rendering
// ═══════════════════════════════════════════════════════════════════════════════

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import com.aethernet.AppColors
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import com.aethernet.combat.CombatMode
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.DeviceProfile
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import com.aethernet.core.TransportType as CoreTransportType
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*
import com.aethernet.ui.settings.SettingsScreen
import com.aethernet.ui.settings.SettingsViewModel
import androidx.lifecycle.viewmodel.compose.viewModel

// ═══════════════════════════════════════════════════════════════════════════════
// DATA MODELS & COMPREHENSIVE STATE ENUMS
// ═══════════════════════════════════════════════════════════════════════════════

enum class ConnectionStatus {
    ONLINE,           // Fully connected to mesh
    CONNECTING,       // Attempting to establish connection
    WEAK_SIGNAL,      // Connected but poor quality
    OFFLINE,          // Completely disconnected
    MESH_ONLY,        // Connected via mesh, no direct link
    INTERNET,         // Has internet connectivity
    NO_INTERNET       // No internet but has local mesh
}

enum class MessageDeliveryStatus {
    COMPOSING,        // Being typed
    SENDING,          // In transmission
    SENT,             // Left device
    DELIVERED,        // Reached recipient device
    READ,             // Opened by recipient
    FAILED,           // Transmission failed
    QUEUED,           // Waiting for connection
    ENCRYPTED         // End-to-end encrypted
}

enum class TransportType {
    WIFI_DIRECT,      // Wi-Fi Direct P2P
    BLUETOOTH_LE,     // Bluetooth Low Energy
    NEARBY_API,       // Google Nearby Connections
    MESH_RELAY,       // Multi-hop mesh routing
    HYBRID,           // Multiple transports
    UNKNOWN           // Not yet determined
}

enum class NodeStatus {
    ONLINE,           // Active and responsive
    AWAY,             // Connected but inactive
    BUSY,             // Active but in combat/priority mode
    OFFLINE,          // Not reachable
    CONNECTING        // Establishing connection
}

enum class NetworkType {
    MESH,             // Pure mesh network
    INTERNET,         // Internet connected
    HYBRID,           // Both mesh and internet
    OFFLINE           // No network
}

data class NodeConnectivityInfo(
    val nodeStatus: NodeStatus,
    val connectionStatus: ConnectionStatus,
    val transportType: TransportType,
    val signalStrength: Float,          // 0.0 to 1.0
    val latencyMs: Int,
    val isEncrypted: Boolean,
    val batteryLevel: Int?,             // 0-100 or null if unknown
    val lastSeenTimestamp: Long,
    val routingHops: Int = 0
)

data class ChatNode(
    val id: String,
    val name: String,
    val lastMessage: String,
    val timestamp: Long,
    val unreadCount: Int = 0,
    val connectivityInfo: NodeConnectivityInfo,
    val isPinned: Boolean = false,
    val isGroup: Boolean = false,
    val memberCount: Int = 0,
    val messageDeliveryStatus: MessageDeliveryStatus = MessageDeliveryStatus.DELIVERED
)

data class Message(
    val id: String,
    val content: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val deliveryStatus: MessageDeliveryStatus,
    val isEncrypted: Boolean
)

enum class UploadType {
    IMAGE, DOCUMENT, FILE, SOS_ALERT
}
// ═══════════════════════════════════════════════════════════════════════════════
// MAIN MESSAGING HOME SCREEN
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagingHomeScreen(
    nodes: List<ChatNode>,
    searchQuery: String,
    networkType: NetworkType,
    onSearchChange: (String) -> Unit,
    onNodeSelected: (String) -> Unit,
    onAddNodeClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    combatMode: CombatMode = CombatMode.NORMAL,
    onBackClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }

    // Get theme from centralized system
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    Scaffold(
        topBar = {
            MetallicTopBar(
                networkType = networkType,
                totalNodes = nodes.size,
                activeNodes = nodes.count { it.connectivityInfo.nodeStatus == NodeStatus.ONLINE },
                onAddNodeClick = onAddNodeClick,
                onSettingsClick = onSettingsClick,
                deviceProfile = deviceProfile,
                combatMode = combatMode,
                onBackClick = onBackClick
            )
        },
        containerColor = if (isSpecialMode) modeTheme.background else AppColors.BackgroundDark,
        modifier = modifier
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Subtle background texture
            if (deviceProfile.tier >= PerformanceTier.MEDIUM) {
                SubtleBackgroundTexture()
            }

            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Compact Status Bar
                CompactStatusBar(
                    totalNodes = nodes.size,
                    activeNodes = nodes.count { it.connectivityInfo.nodeStatus == NodeStatus.ONLINE },
                    networkType = networkType
                )

                // Professional Search Bar
                ProfessionalSearchBar(
                    searchQuery = searchQuery,
                    onSearchChange = onSearchChange,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    combatMode = combatMode
                )

                // Node List
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = nodes,
                        key = { it.id }
                    ) { node ->
                        EnhancedNodeCard(
                            node = node,
                            onNodeClick = { onNodeSelected(node.id) },
                            deviceProfile = deviceProfile,
                            combatMode = combatMode
                        )
                    }

                    // Bottom spacing
                    item {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// MESSAGING HEADER - MATCHES HOME/MESH MODULE STYLE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MetallicTopBar(
    networkType: NetworkType,
    totalNodes: Int,
    activeNodes: Int,
    onAddNodeClick: () -> Unit,
    onSettingsClick: () -> Unit,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL,
    onBackClick: (() -> Unit)? = null
) {
    // Get theme from centralized system
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val accentColor = modeTheme.primary

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (isSpecialMode)
            modeTheme.background.copy(alpha = 0.96f)
        else
            AppColors.BackgroundDark.copy(alpha = 0.96f),
        tonalElevation = if (deviceProfile.tier >= PerformanceTier.HIGH) 12.dp else 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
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
                    // Back button (optional)
                    if (onBackClick != null) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Use AetherNet animated logo with mode theming
                    com.aethernet.ui.theme.AetherNetLogoCompact(
                        size = 48.dp,
                        animated = true,
                        combatMode = combatMode,
                        enableGlow = true
                    )

                    Column {
                        // Mode-specific title
                        val title = when (combatMode) {
                            CombatMode.NORMAL -> "MESH COMMS"
                            CombatMode.HIGH_PERFORMANCE -> "COMBAT COMMS"
                            CombatMode.STEALTH -> "STEALTH COMMS"
                            CombatMode.EMERGENCY -> "EMERGENCY COMMS"
                        }
                        Text(
                            text = title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 1.8.sp
                        )
                        Text(
                            text = "$activeNodes/$totalNodes nodes active",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = accentColor
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Network Status Indicator
                    ReactiveNetworkIndicator(
                        networkType = networkType,
                        deviceProfile = deviceProfile,
                        combatMode = combatMode
                    )

                    IconButton(
                        onClick = onAddNodeClick,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PersonAdd,
                            contentDescription = "Add Node",
                            tint = modeTheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Settings",
                            tint = accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Status row matching other modules
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Pulsing status dot - speed adjusted by mode
                    val pulseAnim = rememberInfiniteTransition(label = "statusPulse")
                    val pulseAlpha by pulseAnim.animateFloat(
                        initialValue = 0.6f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween((1000 / modeTheme.animationSpeed).toInt(), easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulse"
                    )

                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                if (networkType != NetworkType.OFFLINE)
                                    modeTheme.success.copy(alpha = pulseAlpha)
                                else
                                    modeTheme.textMuted
                            )
                    )

                    Text(
                        text = when (networkType) {
                            NetworkType.MESH -> "MESH ACTIVE"
                            NetworkType.INTERNET -> "INTERNET"
                            NetworkType.HYBRID -> "HYBRID"
                            NetworkType.OFFLINE -> "OFFLINE"
                        },
                        fontSize = 12.sp,
                        color = if (networkType != NetworkType.OFFLINE)
                            modeTheme.success
                        else
                            modeTheme.textMuted,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )

                    Text("•", fontSize = 12.sp, color = modeTheme.textMuted)

                    Text(
                        text = "$activeNodes ONLINE",
                        fontSize = 12.sp,
                        color = accentColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// REACTIVE NETWORK STATUS INDICATOR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ReactiveNetworkIndicator(
    networkType: NetworkType,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    val infiniteTransition = rememberInfiniteTransition(label = "network_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = if (networkType != NetworkType.OFFLINE) 0.3f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween((2000 / modeTheme.animationSpeed).toInt(), easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val (color, icon) = when (networkType) {
        NetworkType.MESH -> modeTheme.primary to Icons.Outlined.Hub
        NetworkType.INTERNET -> (if (isSpecialMode) modeTheme.secondary else modeTheme.success) to Icons.Outlined.Cloud
        NetworkType.HYBRID -> modeTheme.primary to Icons.Outlined.CloudQueue
        NetworkType.OFFLINE -> modeTheme.textSecondary to Icons.Outlined.CloudOff
    }

    Box(
        modifier = Modifier
            .size(22.dp)
            .background(
                color = color.copy(alpha = 0.15f),
                shape = RoundedCornerShape(6.dp)
            )
            .border(
                width = 1.dp,
                color = color.copy(alpha = 0.3f),
                shape = RoundedCornerShape(6.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        // Pulsing background
        if (networkType != NetworkType.OFFLINE && deviceProfile.tier >= PerformanceTier.MEDIUM) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = color.copy(alpha = pulseAlpha),
                        shape = RoundedCornerShape(6.dp)
                    )
            )
        }

        Icon(
            imageVector = icon,
            contentDescription = "Network Status",
            tint = color,
            modifier = Modifier.size(12.dp)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// COMPACT STATUS BAR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun CompactStatusBar(
    totalNodes: Int,
    activeNodes: Int,
    networkType: NetworkType
    ,
    modeTheme: ModeColorScheme) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        AppColors.CardBackground,
                        AppColors.CardBackground,
                        AppColors.CardBackground
                    )
                )
            )
            .drawBehind {
                // Bottom accent line
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            modeTheme.primary.copy(alpha = 0.15f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Nodes
            StatusItem(label = "NODES", value = totalNodes.toString())

            Spacer(modifier = Modifier.width(16.dp))

            // Secure indicator
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Secure",
                    tint = modeTheme.success,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "SECURE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp
                    ),
                    color = modeTheme.textMuted
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            // Latency
            StatusItem(label = "LATENCY", value = "24ms")
        }
    }
}

@Composable
fun StatusItem(label: String, value: String,
               modeTheme: ModeColorScheme) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp
            ),
            color = modeTheme.textMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            color = modeTheme.primary
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// PROFESSIONAL SEARCH BAR
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfessionalSearchBar(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        if (isSpecialMode) modeTheme.cardBackground else AppColors.BackgroundDark,
                        AppColors.BackgroundSecondary,
                        if (isSpecialMode) modeTheme.cardBackground else AppColors.BackgroundDark
                    )
                ),
                shape = RoundedCornerShape(8.dp)
            )
            .drawBehind {
                // Bottom accent - mode themed
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            modeTheme.primary.copy(alpha = 0.15f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(size.width * 0.2f, size.height),
                    end = Offset(size.width * 0.8f, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = if (isSpecialMode) modeTheme.primary.copy(alpha = 0.6f) else modeTheme.textMuted,
                modifier = Modifier.size(14.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            BasicTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = AppColors.TextPrimary,
                    fontSize = 13.sp
                ),
                singleLine = true,
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search conversations...",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp
                                ),
                                color = modeTheme.textMuted
                            )
                        }
                        innerTextField()
                    }
                }
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED NODE CARD WITH ALL CONNECTIVITY INFO
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun EnhancedNodeCard(
    node: ChatNode,
    onNodeClick: () -> Unit,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    var shineOffset by remember { mutableStateOf(0f) }
    val isOffline = node.connectivityInfo.nodeStatus == NodeStatus.OFFLINE

    // Soft shine animation for cards - speed varies by mode
    if (!isOffline && deviceProfile.tier >= PerformanceTier.MEDIUM) {
        LaunchedEffect(node.id) {
            // Stagger animations based on ID
            delay((node.id.hashCode() % 2000).toLong())
            while (true) {
                animate(
                    initialValue = -1.5f,
                    targetValue = 2f,
                    animationSpec = tween(
                        durationMillis = (8000 / modeTheme.animationSpeed).toInt(),
                        easing = EaseInOut
                    )
                ) { value, _ ->
                    shineOffset = value
                }
                delay(3000)
            }
        }
    }

    Card(
        onClick = onNodeClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .shadow(
                elevation = if (isOffline) 0.dp else 2.dp,
                shape = RoundedCornerShape(12.dp),
                ambientColor = modeTheme.primary.copy(alpha = 0.1f),
                spotColor = modeTheme.primary.copy(alpha = 0.05f)
            ),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isOffline) Color(0xFF14191E)
            else if (isSpecialMode) modeTheme.cardBackground.copy(alpha = 0.6f)
            else AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (isOffline) 0.dp else 1.dp,
            pressedElevation = if (isOffline) 0.dp else 2.dp
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.horizontalGradient(
                        colors = if (isOffline) {
                            listOf(
                                AppColors.BackgroundDark,
                                AppColors.BackgroundDark,
                                AppColors.BackgroundDark
                            )
                        } else if (isSpecialMode) {
                            listOf(
                                modeTheme.cardBackground,
                                modeTheme.cardBackground.copy(alpha = 0.8f),
                                modeTheme.cardBackground
                            )
                        } else {
                            listOf(
                                AppColors.CardBackground,
                                AppColors.BackgroundSecondary,
                                AppColors.CardBackground
                            )
                        }
                    )
                )
                .then(
                    if (!isOffline && deviceProfile.tier >= PerformanceTier.MEDIUM) {
                        Modifier.drawWithContent {
                            drawContent()

                            // Soft shine effect - mode colored
                            val shineWidth = size.width * 0.4f
                            val shineStart = size.width * shineOffset

                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        modeTheme.primary.copy(alpha = 0.015f),
                                        modeTheme.primary.copy(alpha = 0.04f),
                                        modeTheme.primary.copy(alpha = 0.015f),
                                        Color.Transparent
                                    ),
                                    startX = shineStart,
                                    endX = shineStart + shineWidth
                                )
                            )

                            // Top accent line - mode colored
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        modeTheme.primary.copy(alpha = 0.2f),
                                        Color.Transparent
                                    )
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (isOffline)
                        modeTheme.textMuted.copy(alpha = 0.1f)
                    else
                        modeTheme.primary.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Avatar with dual status indicators
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    modeTheme.primary.copy(alpha = 0.12f),
                                    modeTheme.primary.copy(alpha = 0.08f)
                                )
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .border(
                            width = 1.5.dp,
                            color = modeTheme.primary.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = "User",
                        tint = modeTheme.primary,
                        modifier = Modifier.size(20.dp)
                    )

                    // Dual Status Indicators
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 2.dp, y = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // Node status indicator
                        NodeStatusIndicator(
                            status = node.connectivityInfo.nodeStatus,
                            deviceProfile = deviceProfile
                        )

                        // Connectivity indicator (flashing)
                        ConnectivityFlashIndicator(
                            connectionStatus = node.connectivityInfo.connectionStatus,
                            deviceProfile = deviceProfile
                        )
                    }
                }

                // Message Info and Stats
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Name and preview
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = node.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            ),
                            color = if (isOffline) modeTheme.textSecondary else modeTheme.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = if (isOffline) "Last seen ${formatTimestamp(node.connectivityInfo.lastSeenTimestamp)}" else node.lastMessage,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp
                            ),
                            color = modeTheme.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Connection stats badges
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isOffline) {
                            // Secure badge - keep semantic green for security
                            if (node.connectivityInfo.isEncrypted) {
                                CompactBadge(
                                    icon = Icons.Outlined.Lock,
                                    label = "SECURE",
                                    color = modeTheme.success
                                )
                            }

                            // Transport type badge - use mode badge colors
                            TransportBadge(
                                transportType = node.connectivityInfo.transportType,
                                combatMode = combatMode
                            )

                            // Latency badge - use mode secondary
                            CompactBadge(
                                icon = Icons.Outlined.Speed,
                                label = "${node.connectivityInfo.latencyMs}ms",
                                color = modeTheme.secondary
                            )
                        } else {
                            // Offline badge
                            CompactBadge(
                                icon = Icons.Outlined.CloudOff,
                                label = "OFFLINE",
                                color = modeTheme.textMuted
                            )
                        }
                    }
                }

                // Time and unread
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(60.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(node.timestamp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp
                        ),
                        color = modeTheme.textMuted
                    )

                    if (node.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .height(20.dp)
                                .widthIn(min = 20.dp)
                                .background(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            modeTheme.badgePrimary,
                                            modeTheme.primaryDark
                                        )
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (node.unreadCount > 99) "99+" else node.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = modeTheme.badgeText
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// NODE STATUS INDICATOR (Online/Away/Offline)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NodeStatusIndicator(
    status: NodeStatus,
    deviceProfile: DeviceProfile,
    modifier: Modifier = Modifier,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)

    // Status colors use mode-tuned variants
    val color = when (status) {
        NodeStatus.ONLINE -> modeTheme.success
        NodeStatus.AWAY -> modeTheme.warning
        NodeStatus.BUSY -> modeTheme.warning
        NodeStatus.OFFLINE -> modeTheme.textSecondary
        NodeStatus.CONNECTING -> modeTheme.info
    }

    val infiniteTransition = rememberInfiniteTransition(label = "status_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (status == NodeStatus.ONLINE) 1.1f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween((2000 / modeTheme.animationSpeed).toInt(), easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Box(
        modifier = modifier
            .size(14.dp)
            .background(
                color = modeTheme.background.copy(alpha = 0.95f),
                shape = CircleShape
            )
            .border(
                width = 2.dp,
                color = modeTheme.background.copy(alpha = 0.95f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            color,
                            color.copy(alpha = 0.8f)
                        )
                    ),
                    shape = CircleShape
                )
                .then(
                    if (status == NodeStatus.ONLINE && deviceProfile.tier >= PerformanceTier.MEDIUM) {
                        Modifier
                            .graphicsLayer {
                                scaleX = pulseScale
                                scaleY = pulseScale
                                shadowElevation = 4.dp.toPx()
                            }
                    } else Modifier
                )
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONNECTIVITY FLASH INDICATOR (Mesh/Internet/Weak)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ConnectivityFlashIndicator(
    connectionStatus: ConnectionStatus,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)

    val (color, shouldFlash) = when (connectionStatus) {
        ConnectionStatus.ONLINE, ConnectionStatus.INTERNET -> modeTheme.info to true
        ConnectionStatus.WEAK_SIGNAL -> modeTheme.warning to true
        ConnectionStatus.CONNECTING -> modeTheme.info to true
        ConnectionStatus.MESH_ONLY, ConnectionStatus.NO_INTERNET -> modeTheme.tertiary to true
        ConnectionStatus.OFFLINE -> modeTheme.textSecondary to false
    }

    val infiniteTransition = rememberInfiniteTransition(label = "connectivity_flash")
    val flashAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = if (shouldFlash) 1f else 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (connectionStatus == ConnectionStatus.WEAK_SIGNAL) 2000 else 1500,
                easing = EaseInOut
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flash_alpha"
    )

    Box(
        modifier = Modifier
            .size(10.dp)
            .background(
                color = AppColors.BackgroundDark.copy(alpha = 0.95f),
                shape = CircleShape
            )
            .border(
                width = 1.5.dp,
                color = AppColors.BackgroundDark.copy(alpha = 0.95f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            color.copy(alpha = if (shouldFlash && deviceProfile.tier >= PerformanceTier.MEDIUM) flashAlpha else 1f),
                            color.copy(alpha = if (shouldFlash && deviceProfile.tier >= PerformanceTier.MEDIUM) flashAlpha * 0.7f else 0.7f)
                        )
                    ),
                    shape = CircleShape
                )
        )

        // Glow effect for connected states
        if (shouldFlash && connectionStatus != ConnectionStatus.OFFLINE && deviceProfile.tier >= PerformanceTier.MEDIUM) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        alpha = flashAlpha * 0.3f
                    }
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                color,
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// COMPACT BADGE COMPONENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun CompactBadge(
    icon: ImageVector,
    label: String,
    color: Color,
    modeTheme: ModeColorScheme) {
    Row(
        modifier = Modifier
            .height(18.dp)
            .background(
                color = color.copy(alpha = 0.06f),
                shape = RoundedCornerShape(4.dp)
            )
            .border(
                width = 1.dp,
                color = color.copy(alpha = 0.12f),
                shape = RoundedCornerShape(4.dp)
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(8.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp
            ),
            color = color.copy(alpha = 0.9f)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// TRANSPORT TYPE BADGE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun TransportBadge(
    transportType: TransportType,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    val (label, color, icon) = when (transportType) {
        TransportType.WIFI_DIRECT -> Triple(
            "Wi-Fi Direct",
            if (isSpecialMode) modeTheme.info else modeTheme.info,
            Icons.Outlined.Wifi
        )
        TransportType.BLUETOOTH_LE -> Triple(
            "Bluetooth LE",
            if (isSpecialMode) modeTheme.secondary else modeTheme.info,
            Icons.Outlined.Bluetooth
        )
        TransportType.NEARBY_API -> Triple(
            "Nearby API",
            if (isSpecialMode) modeTheme.success else modeTheme.success,
            Icons.Outlined.NearbyError
        )
        TransportType.MESH_RELAY -> Triple(
            "MESH",
            if (isSpecialMode) modeTheme.tertiary else modeTheme.tertiary,
            Icons.Outlined.Hub
        )
        TransportType.HYBRID -> Triple(
            "Hybrid",
            if (isSpecialMode) modeTheme.primary else modeTheme.primary,
            Icons.Outlined.SyncAlt
        )
        TransportType.UNKNOWN -> Triple(
            "Unknown",
            modeTheme.textMuted,
            Icons.Outlined.Help
        )
    }

    CompactBadge(icon = icon, label = label, color = color)
}

// ═══════════════════════════════════════════════════════════════════════════════
// SUBTLE BACKGROUND TEXTURE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun SubtleBackgroundTexture(
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .alpha(0.012f)
    ) {
        val patternSize = 60.dp.toPx()
        val strokeWidth = 1.dp.toPx()

        val paint = Paint().apply {
            color = modeTheme.primary
            this.strokeWidth = strokeWidth  // use 'this.' to refer to Paint property
            style = PaintingStyle.Stroke
        }

        // Draw cross pattern
        for (x in 0..size.width.toInt() step patternSize.toInt()) {
            drawLine(
                color = modeTheme.primary,
                start = Offset(x.toFloat(), 0f),
                end = Offset(x.toFloat(), size.height),
                strokeWidth = strokeWidth
            )
        }

        for (y in 0..size.height.toInt() step patternSize.toInt()) {
            drawLine(
                color = modeTheme.primary,
                start = Offset(0f, y.toFloat()),
                end = Offset(size.width, y.toFloat()),
                strokeWidth = strokeWidth
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// UTILITY FUNCTIONS
// ═══════════════════════════════════════════════════════════════════════════════

fun formatTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp

    return when {
        diff < 60_000 -> "Now"
        diff < 3600_000 -> "${diff / 60_000}m"
        diff < 86400_000 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
        diff < 604800_000 -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(timestamp))
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestamp))
    }
}

fun formatTimestamp(timestamp: Long,
                    modeTheme: ModeColorScheme): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp

    return when {
        diff < 3600_000 -> "${diff / 60_000} min ago"
        diff < 86400_000 -> "${diff / 3600_000}h ago"
        diff < 604800_000 -> "${diff / 86400_000}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestamp))
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONVERSATION SCREEN - FULL IMPLEMENTATION
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    node: ChatNode,
    messages: List<Message>,
    messageText: String,
    onMessageTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onNavigateBack: () -> Unit,
    onMoreClick: () -> Unit,
    onAttachmentClick: (UploadType) -> Unit,
    modifier: Modifier = Modifier,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    val listState = rememberLazyListState()
    var showAttachmentMenu by remember { mutableStateOf(false) }

    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    // Auto-scroll to bottom when new messages arrive
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        topBar = {
            ConversationTopBar(
                node = node,
                onNavigateBack = onNavigateBack,
                onMoreClick = onMoreClick,
                deviceProfile = deviceProfile,
                combatMode = combatMode
            )
        },
        containerColor = if (isSpecialMode) modeTheme.background else AppColors.BackgroundDark,
        modifier = modifier
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Subtle background texture
            if (deviceProfile.tier >= PerformanceTier.MEDIUM) {
                ConversationBackgroundTexture(combatMode = combatMode)
            }

            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Connection Info Bar
                ConnectionInfoBar(
                    node = node,
                    deviceProfile = deviceProfile,
                    combatMode = combatMode
                )

                // Messages List
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    (if (isSpecialMode) modeTheme.background else AppColors.BackgroundDark).copy(alpha = 0.3f),
                                    (if (isSpecialMode) modeTheme.background else AppColors.BackgroundDark).copy(alpha = 0.2f)
                                )
                            )
                        ),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = messages,
                        key = { it.id }
                    ) { message ->
                        MessageBubble(
                            message = message,
                            deviceProfile = deviceProfile,
                            combatMode = combatMode
                        )
                    }
                }

                // Input Area
                MessageInputArea(
                    messageText = messageText,
                    onMessageTextChange = onMessageTextChange,
                    onSendMessage = onSendMessage,
                    onAttachmentClick = { showAttachmentMenu = true },
                    isOnline = node.connectivityInfo.nodeStatus != NodeStatus.OFFLINE,
                    deviceProfile = deviceProfile,
                    combatMode = combatMode
                )
            }

            // Attachment Menu
            if (showAttachmentMenu) {
                AttachmentMenu(
                    onDismiss = { showAttachmentMenu = false },
                    onAttachmentTypeClick = { type ->
                        onAttachmentClick(type)
                        showAttachmentMenu = false
                    },
                    combatMode = combatMode
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONNECTION INFO BAR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ConnectionInfoBar(
    node: ChatNode,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val isOnline = node.connectivityInfo.nodeStatus == NodeStatus.ONLINE
    val accentColor = modeTheme.primary

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (isSpecialMode) modeTheme.cardBackground.copy(alpha = 0.5f)
        else AppColors.CardBackground.copy(alpha = 0.5f)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // E2E Encryption Badge - keep semantic green for security
                if (node.connectivityInfo.isEncrypted) {
                    ConnectionBadge(
                        icon = Icons.Outlined.Lock,
                        label = "E2E",
                        color = modeTheme.success,
                        deviceProfile = deviceProfile
                    )
                }

                // Transport Type Badge - use mode color
                ConnectionBadge(
                    icon = when (node.connectivityInfo.transportType) {
                        TransportType.WIFI_DIRECT -> Icons.Outlined.Wifi
                        TransportType.BLUETOOTH_LE -> Icons.Outlined.Bluetooth
                        TransportType.NEARBY_API -> Icons.Outlined.NearMe
                        TransportType.MESH_RELAY -> Icons.Outlined.Hub
                        TransportType.HYBRID -> Icons.Outlined.SyncAlt
                        TransportType.UNKNOWN -> Icons.Outlined.Help
                    },
                    label = when (node.connectivityInfo.transportType) {
                        TransportType.WIFI_DIRECT -> "WiFi-D"
                        TransportType.BLUETOOTH_LE -> "BLE"
                        TransportType.NEARBY_API -> "Nearby"
                        TransportType.MESH_RELAY -> "Mesh"
                        TransportType.HYBRID -> "Hybrid"
                        TransportType.UNKNOWN -> "?"
                    },
                    color = accentColor,
                    deviceProfile = deviceProfile
                )

                // Latency Badge - keep semantic colors for performance indication
                if (isOnline) {
                    ConnectionBadge(
                        icon = Icons.Outlined.Speed,
                        label = "${node.connectivityInfo.latencyMs}ms",
                        color = if (node.connectivityInfo.latencyMs < 50) modeTheme.success
                        else if (node.connectivityInfo.latencyMs < 150) AppColors.WarningYellow
                        else AppColors.CombatRed,
                        deviceProfile = deviceProfile,
                        isMonospace = true
                    )
                }
            }

            // Bottom gradient line - mode colored
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor.copy(alpha = 0.15f),
                                accentColor.copy(alpha = 0.25f),
                                accentColor.copy(alpha = 0.15f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
    }
}

@Composable
private fun ConnectionBadge(icon: ImageVector,
                            label: String,
                            color: Color,
                            deviceProfile: DeviceProfile,
                            modeTheme: ModeColorScheme,
                            isMonospace: Boolean = false) {
    Row(
        modifier = Modifier
            .background(
                color = color.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            )
            .border(
                width = 1.dp,
                color = color.copy(alpha = 0.25f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = color,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (isMonospace) androidx.compose.ui.text.font.FontFamily.Monospace else null,
            letterSpacing = if (isMonospace) 0.sp else 0.5.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONVERSATION TOP BAR - MATCHES MODULE STYLE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ConversationTopBar(
    node: ChatNode,
    onNavigateBack: () -> Unit,
    onMoreClick: () -> Unit,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val accentColor = modeTheme.primary
    val isOnline = node.connectivityInfo.nodeStatus == NodeStatus.ONLINE

    // Pulsing animation for online status - speed varies by mode
    val pulseAnim = rememberInfiniteTransition(label = "statusPulse")
    val pulseAlpha by pulseAnim.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween((1000 / modeTheme.animationSpeed).toInt(), easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val pulseScale by pulseAnim.animateFloat(
        initialValue = 1f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween((1000 / modeTheme.animationSpeed).toInt(), easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (isSpecialMode) modeTheme.background.copy(alpha = 0.96f)
        else AppColors.BackgroundDark.copy(alpha = 0.96f),
        tonalElevation = if (deviceProfile.tier >= PerformanceTier.HIGH) 12.dp else 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Back button with hexagonal frame
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(onClick = onNavigateBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val hexPath = Path().apply {
                                val radius = size.minDimension / 2 * 0.85f
                                for (i in 0 until 6) {
                                    val angle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                    val x = center.x + radius * cos(angle)
                                    val y = center.y + radius * sin(angle)
                                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                close()
                            }
                            drawPath(hexPath, accentColor.copy(alpha = 0.1f))
                            drawPath(hexPath, accentColor.copy(alpha = 0.3f), style = Stroke(1.dp.toPx()))
                        }
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Avatar with animated hexagonal frame
                    Box(modifier = Modifier.size(48.dp)) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val hexPath = Path().apply {
                                val radius = size.minDimension / 2 * 0.92f
                                for (i in 0 until 6) {
                                    val angle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                    val x = center.x + radius * cos(angle)
                                    val y = center.y + radius * sin(angle)
                                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                close()
                            }

                            // Glow effect for online
                            if (isOnline) {
                                drawPath(
                                    path = hexPath,
                                    color = modeTheme.success.copy(alpha = 0.15f)
                                )
                            }

                            drawPath(
                                path = hexPath,
                                color = accentColor.copy(alpha = 0.15f)
                            )
                            drawPath(
                                path = hexPath,
                                color = if (isOnline) modeTheme.success.copy(alpha = 0.5f) else accentColor.copy(alpha = 0.4f),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }

                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = "User",
                            tint = if (isOnline) modeTheme.success else accentColor,
                            modifier = Modifier
                                .size(26.dp)
                                .align(Alignment.Center)
                        )

                        // Animated status indicator
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 2.dp, y = 2.dp)
                                .size(14.dp)
                                .then(
                                    if (isOnline && deviceProfile.tier >= PerformanceTier.MEDIUM) {
                                        Modifier.scale(pulseScale)
                                    } else Modifier
                                )
                                .background(
                                    color = when (node.connectivityInfo.nodeStatus) {
                                        NodeStatus.ONLINE -> modeTheme.success.copy(
                                            alpha = if (deviceProfile.tier >= PerformanceTier.MEDIUM) pulseAlpha else 1f
                                        )
                                        NodeStatus.AWAY, NodeStatus.BUSY -> AppColors.WarningYellow
                                        else -> modeTheme.textMuted
                                    },
                                    shape = CircleShape
                                )
                                .border(2.dp, AppColors.BackgroundDark, CircleShape)
                        )
                    }

                    // Name and connection info
                    Column {
                        Text(
                            text = node.name,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            letterSpacing = 0.5.sp
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = when (node.connectivityInfo.connectionStatus) {
                                    ConnectionStatus.ONLINE, ConnectionStatus.INTERNET -> "Online"
                                    ConnectionStatus.OFFLINE -> "Offline"
                                    else -> node.connectivityInfo.connectionStatus.name.lowercase().replace('_', ' ')
                                },
                                fontSize = 12.sp,
                                color = if (isOnline) modeTheme.success else modeTheme.textMuted,
                                fontWeight = FontWeight.SemiBold
                            )

                            if (isOnline) {
                                Text(
                                    text = "•",
                                    fontSize = 12.sp,
                                    color = modeTheme.textMuted
                                )
                                Text(
                                    text = "${node.connectivityInfo.latencyMs}ms",
                                    fontSize = 12.sp,
                                    color = accentColor,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                )
                            }
                        }
                    }
                }

                // Action buttons with hexagonal frames
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Video call button
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable { /* Video call */ },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val hexPath = Path().apply {
                                val radius = size.minDimension / 2 * 0.85f
                                for (i in 0 until 6) {
                                    val angle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                    val x = center.x + radius * cos(angle)
                                    val y = center.y + radius * sin(angle)
                                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                close()
                            }
                            drawPath(hexPath, modeTheme.success.copy(alpha = 0.1f))
                            drawPath(hexPath, modeTheme.success.copy(alpha = 0.3f), style = Stroke(1.dp.toPx()))
                        }
                        Icon(
                            imageVector = Icons.Outlined.Videocam,
                            contentDescription = "Video Call",
                            tint = modeTheme.success,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // Voice call button
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable { /* Voice call */ },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val hexPath = Path().apply {
                                val radius = size.minDimension / 2 * 0.85f
                                for (i in 0 until 6) {
                                    val angle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                    val x = center.x + radius * cos(angle)
                                    val y = center.y + radius * sin(angle)
                                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                close()
                            }
                            drawPath(hexPath, modeTheme.success.copy(alpha = 0.1f))
                            drawPath(hexPath, modeTheme.success.copy(alpha = 0.3f), style = Stroke(1.dp.toPx()))
                        }
                        Icon(
                            imageVector = Icons.Outlined.Phone,
                            contentDescription = "Voice Call",
                            tint = modeTheme.success,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // More button
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onMoreClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val hexPath = Path().apply {
                                val radius = size.minDimension / 2 * 0.85f
                                for (i in 0 until 6) {
                                    val angle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                    val x = center.x + radius * cos(angle)
                                    val y = center.y + radius * sin(angle)
                                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                close()
                            }
                            drawPath(hexPath, accentColor.copy(alpha = 0.1f))
                            drawPath(hexPath, accentColor.copy(alpha = 0.3f), style = Stroke(1.dp.toPx()))
                        }
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "More",
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Bottom accent line
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor.copy(alpha = 0.2f),
                                accentColor.copy(alpha = 0.4f),
                                accentColor.copy(alpha = 0.2f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// MESSAGE BUBBLE WITH ALL DELIVERY STATES
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MessageBubble(
    message: Message,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    var shineOffset by remember { mutableStateOf(0f) }

    // Ultra-subtle shine animation - speed varies by mode
    if (deviceProfile.tier >= PerformanceTier.HIGH) {
        LaunchedEffect(message.id) {
            delay((message.id.hashCode() % 3000).toLong())
            while (true) {
                animate(
                    initialValue = -2f,
                    targetValue = 2f,
                    animationSpec = tween(
                        durationMillis = (10000 / modeTheme.animationSpeed).toInt(),
                        easing = EaseInOut
                    )
                ) { value, _ ->
                    shineOffset = value
                }
                delay(4000)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isOutgoing) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .shadow(
                    elevation = 1.dp,
                    shape = RoundedCornerShape(14.dp),
                    ambientColor = if (message.isOutgoing) modeTheme.primary.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.1f)
                )
        ) {
            Box(
                modifier = Modifier
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = if (message.isOutgoing) {
                                if (isSpecialMode) {
                                    // Mode-specific outgoing bubble
                                    listOf(
                                        modeTheme.primary,
                                        modeTheme.primaryDark,
                                        modeTheme.secondary
                                    )
                                } else {
                                    listOf(
                                        modeTheme.success,
                                        modeTheme.success,
                                        modeTheme.info
                                    )
                                }
                            } else {
                                if (isSpecialMode) {
                                    listOf(
                                        modeTheme.cardBackground,
                                        modeTheme.cardBackground,
                                        modeTheme.cardBackground
                                    )
                                } else {
                                    listOf(
                                        AppColors.CardBackground,
                                        AppColors.CardBackground,
                                        AppColors.CardBackground
                                    )
                                }
                            }
                        ),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .then(
                        if (deviceProfile.tier >= PerformanceTier.HIGH) {
                            Modifier.drawWithContent {
                                drawContent()

                                // Ultra-subtle shine
                                val shineWidth = size.width * 0.5f
                                val shineStart = size.width * shineOffset

                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.01f),
                                            Color.White.copy(alpha = 0.03f),
                                            Color.White.copy(alpha = 0.01f),
                                            Color.Transparent
                                        ),
                                        startX = shineStart,
                                        endX = shineStart + shineWidth
                                    )
                                )
                            }
                        } else Modifier
                    )
                    .border(
                        width = 1.dp,
                        color = if (message.isOutgoing)
                            modeTheme.borderAccent
                        else
                            modeTheme.borderLight,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(10.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Message content
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            lineHeight = 18.sp
                        ),
                        color = if (message.isOutgoing) modeTheme.textOnPrimary else modeTheme.textSecondary
                    )

                    // Time and delivery status
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Encrypted indicator - keep semantic success color
                        if (message.isEncrypted) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "Encrypted",
                                tint = modeTheme.success,
                                modifier = Modifier.size(10.dp)
                            )
                        }

                        // Timestamp
                        Text(
                            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp)),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            ),
                            color = if (message.isOutgoing)
                                modeTheme.textOnPrimary.copy(alpha = 0.7f)
                            else
                                modeTheme.textMuted
                        )

                        // Delivery status (outgoing only)
                        if (message.isOutgoing) {
                            DeliveryStatusIndicator(
                                status = message.deliveryStatus,
                                deviceProfile = deviceProfile,
                                combatMode = combatMode
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DELIVERY STATUS INDICATOR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun DeliveryStatusIndicator(
    status: MessageDeliveryStatus,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)

    val (icon, color, shouldAnimate) = when (status) {
        MessageDeliveryStatus.COMPOSING -> Triple(Icons.Outlined.Edit, modeTheme.textMuted, false)
        MessageDeliveryStatus.SENDING -> Triple(Icons.Outlined.Schedule, modeTheme.textMuted, true)
        MessageDeliveryStatus.SENT -> Triple(Icons.Outlined.Check, modeTheme.textSecondary, false)
        MessageDeliveryStatus.DELIVERED -> Triple(Icons.Outlined.DoneAll, modeTheme.textSecondary, false)
        MessageDeliveryStatus.READ -> Triple(Icons.Outlined.DoneAll, modeTheme.info, false)
        MessageDeliveryStatus.FAILED -> Triple(Icons.Outlined.Error, modeTheme.error, true)
        MessageDeliveryStatus.QUEUED -> Triple(Icons.Outlined.Schedule, modeTheme.warning, true)
        MessageDeliveryStatus.ENCRYPTED -> Triple(Icons.Outlined.Lock, modeTheme.success, false)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "delivery_animation")
    val animatedAlpha by infiniteTransition.animateFloat(
        initialValue = if (shouldAnimate) 0.5f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween((1000 / modeTheme.animationSpeed).toInt(), easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Icon(
        imageVector = icon,
        contentDescription = status.name,
        tint = color.copy(alpha = if (shouldAnimate && deviceProfile.tier >= PerformanceTier.MEDIUM) animatedAlpha else 1f),
        modifier = Modifier.size(12.dp)
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
// MESSAGE INPUT AREA
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MessageInputArea(
    messageText: String,
    onMessageTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onAttachmentClick: () -> Unit,
    isOnline: Boolean,
    deviceProfile: DeviceProfile,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val accentColor = modeTheme.primary

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (isSpecialMode) modeTheme.background.copy(alpha = 0.96f)
        else AppColors.BackgroundDark.copy(alpha = 0.96f),
        tonalElevation = if (deviceProfile.tier >= PerformanceTier.HIGH) 8.dp else 0.dp
    ) {
        Column {
            // Top accent line
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor.copy(alpha = 0.3f),
                                accentColor.copy(alpha = 0.5f),
                                accentColor.copy(alpha = 0.3f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Attachment button with hexagonal frame
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clickable(enabled = isOnline, onClick = onAttachmentClick),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val hexPath = Path().apply {
                            val radius = size.minDimension / 2 * 0.88f
                            for (i in 0 until 6) {
                                val angle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                val x = center.x + radius * kotlin.math.cos(angle)
                                val y = center.y + radius * kotlin.math.sin(angle)
                                if (i == 0) moveTo(x, y) else lineTo(x, y)
                            }
                            close()
                        }
                        drawPath(hexPath, accentColor.copy(alpha = if (isOnline) 0.12f else 0.05f))
                        drawPath(hexPath, accentColor.copy(alpha = if (isOnline) 0.35f else 0.15f), style = Stroke(1.5.dp.toPx()))
                    }
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Attach",
                        tint = if (isOnline) accentColor else modeTheme.textMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Input field with top gradient accent
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp, max = 100.dp)
                ) {
                    BasicTextField(
                        value = messageText,
                        onValueChange = onMessageTextChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = if (isSpecialMode) modeTheme.cardBackground else AppColors.CardBackground,
                                shape = RoundedCornerShape(22.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = modeTheme.borderAccent,
                                shape = RoundedCornerShape(22.dp)
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = modeTheme.textPrimary,
                            fontSize = 14.sp
                        ),
                        enabled = isOnline,
                        decorationBox = { innerTextField ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (messageText.isEmpty()) {
                                        Text(
                                            text = if (isOnline) "Type a message..." else "Offline...",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                            color = modeTheme.textMuted
                                        )
                                    }
                                    innerTextField()
                                }

                                // Emoji button inside input
                                Icon(
                                    imageVector = Icons.Outlined.EmojiEmotions,
                                    contentDescription = "Emoji",
                                    tint = modeTheme.iconMuted,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clickable { /* Emoji picker */ }
                                )
                            }
                        }
                    )
                }

                // Send button with hexagonal glow
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .then(
                            if (messageText.isNotEmpty() && isOnline && deviceProfile.tier >= PerformanceTier.MEDIUM) {
                                Modifier.shadow(
                                    elevation = 8.dp,
                                    shape = CircleShape,
                                    ambientColor = modeTheme.glow,
                                    spotColor = modeTheme.glow
                                )
                            } else Modifier
                        )
                        .clickable(
                            enabled = messageText.isNotEmpty() && isOnline,
                            onClick = onSendMessage
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val hexPath = Path().apply {
                            val radius = size.minDimension / 2 * 0.92f
                            for (i in 0 until 6) {
                                val angle = (i * 60f - 90f) * (kotlin.math.PI / 180f).toFloat()
                                val x = center.x + radius * kotlin.math.cos(angle)
                                val y = center.y + radius * kotlin.math.sin(angle)
                                if (i == 0) moveTo(x, y) else lineTo(x, y)
                            }
                            close()
                        }

                        if (messageText.isNotEmpty() && isOnline) {
                            // Filled gradient hexagon
                            drawPath(
                                path = hexPath,
                                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                    colors = listOf(accentColor, modeTheme.info)
                                )
                            )
                        } else {
                            drawPath(hexPath, modeTheme.textMuted.copy(alpha = 0.1f))
                            drawPath(hexPath, modeTheme.textMuted.copy(alpha = 0.2f), style = Stroke(1.5.dp.toPx()))
                        }
                    }
                    Icon(
                        imageVector = Icons.Filled.Send,
                        contentDescription = "Send",
                        tint = if (messageText.isNotEmpty() && isOnline)
                            Color.White
                        else
                            modeTheme.textMuted,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = -45f }
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ATTACHMENT MENU
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun AttachmentMenu(
    onDismiss: () -> Unit,
    onAttachmentTypeClick: (UploadType) -> Unit,
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onDismiss)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
                .background(
                    color = if (isSpecialMode) modeTheme.cardBackground else AppColors.CardBackground,
                    shape = RoundedCornerShape(12.dp)
                )
                .border(
                    width = 1.dp,
                    color = modeTheme.primary.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AttachmentMenuItem(
                icon = Icons.Outlined.Image,
                label = "Image",
                color = if (isSpecialMode) modeTheme.secondary else modeTheme.tertiary,
                onClick = { onAttachmentTypeClick(UploadType.IMAGE) }
            )

            AttachmentMenuItem(
                icon = Icons.Outlined.Description,
                label = "Document",
                color = if (isSpecialMode) modeTheme.primary else modeTheme.info,
                onClick = { onAttachmentTypeClick(UploadType.DOCUMENT) }
            )

            AttachmentMenuItem(
                icon = Icons.Outlined.AttachFile,
                label = "File",
                color = modeTheme.success,  // Keep semantic green for files
                onClick = { onAttachmentTypeClick(UploadType.FILE) }
            )

            AttachmentMenuItem(
                icon = Icons.Outlined.Warning,
                label = "SOS Alert",
                color = modeTheme.error,  // Keep semantic red for alerts
                onClick = { onAttachmentTypeClick(UploadType.SOS_ALERT) }
            )
        }
    }
}

@Composable
fun AttachmentMenuItem(
    icon: ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = color.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            )
            .border(
                width = 1.dp,
                color = color.copy(alpha = 0.3f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = color,
            modifier = Modifier.size(24.dp)
        )

        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            ),
            color = AppColors.TextPrimary
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONVERSATION BACKGROUND TEXTURE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ConversationBackgroundTexture(
    combatMode: CombatMode = CombatMode.NORMAL
) {
    val modeTheme = CombatTheme.forMode(combatMode)

    Canvas(
        modifier = Modifier
            .fillMaxSize()
    ) {
        val gridSize = 30.dp.toPx()
        val gridColor = modeTheme.primary.copy(alpha = 0.03f)

        // Vertical lines
        var x = 0f
        while (x <= size.width) {
            drawLine(
                color = gridColor,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1f
            )
            x += gridSize
        }

        // Horizontal lines
        var y = 0f
        while (y <= size.height) {
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += gridSize
        }

        // Corner dots at intersections (every other intersection)
        x = 0f
        while (x <= size.width) {
            y = 0f
            while (y <= size.height) {
                if ((x / gridSize).toInt() % 2 == 0 && (y / gridSize).toInt() % 2 == 0) {
                    drawCircle(
                        color = modeTheme.primary.copy(alpha = 0.06f),
                        radius = 2.dp.toPx(),
                        center = Offset(x, y)
                    )
                }
                y += gridSize
            }
            x += gridSize
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SAMPLE DATA FOR PREVIEW/TESTING
// ═══════════════════════════════════════════════════════════════════════════════


// ═══════════════════════════════════════════════════════════════════════════════
// MAPPERS - Convert from Repository models to Polished UI models
// ═══════════════════════════════════════════════════════════════════════════════

fun ConversationItem.toChatNode(): ChatNode {
    return ChatNode(
        id = conversationId,
        name = displayName,
        lastMessage = lastMessage,
        timestamp = lastMessageTime,
        unreadCount = unreadCount,
        connectivityInfo = NodeConnectivityInfo(
            nodeStatus = if (isOnline) NodeStatus.ONLINE else NodeStatus.OFFLINE,
            connectionStatus = if (isOnline) ConnectionStatus.ONLINE else ConnectionStatus.OFFLINE,
            transportType = TransportType.HYBRID,
            signalStrength = if (isOnline) 0.85f else 0f,
            latencyMs = 50,
            isEncrypted = isEncrypted,
            batteryLevel = null,
            lastSeenTimestamp = lastMessageTime,
            routingHops = 0
        ),
        isPinned = isPinned,
        isGroup = false,
        memberCount = 0,
        messageDeliveryStatus = deliveryStatus.toMessageDeliveryStatus()
    )
}

fun DeliveryStatusUi.toMessageDeliveryStatus(): MessageDeliveryStatus {
    return when (this) {
        DeliveryStatusUi.NONE -> MessageDeliveryStatus.SENT
        DeliveryStatusUi.PENDING -> MessageDeliveryStatus.QUEUED
        DeliveryStatusUi.SENDING -> MessageDeliveryStatus.SENDING
        DeliveryStatusUi.SENT -> MessageDeliveryStatus.SENT
        DeliveryStatusUi.DELIVERED -> MessageDeliveryStatus.DELIVERED
        DeliveryStatusUi.READ -> MessageDeliveryStatus.READ
        DeliveryStatusUi.FAILED -> MessageDeliveryStatus.FAILED
        DeliveryStatusUi.QUEUED -> MessageDeliveryStatus.QUEUED
    }
}

fun EnrichedMessage.toMessage(): Message {
    return Message(
        id = id,
        content = content,
        timestamp = timestamp,
        isOutgoing = isOutgoing,
        deliveryStatus = deliveryStatus.toMessageDeliveryStatus(),
        isEncrypted = isEncrypted
    )
}

fun MessagingNetworkStatus.toNetworkType(): NetworkType {
    return if (successRate > 0.5f) NetworkType.MESH else NetworkType.OFFLINE
}

// ═══════════════════════════════════════════════════════════════════════════════
// MAIN ENTRY POINT - Wires ViewModel to Polished UI
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MessagingScreen(
    viewModel: MessagingViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {},
    combatMode: CombatMode = CombatMode.NORMAL  // Fallback only
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val addFriendState by viewModel.addFriendState.collectAsState()

    // Use combatMode from uiState (collected from CombatModeManager) - more reliable than parameter
    val effectiveCombatMode = uiState.combatMode

    // Convert repository models to polished UI models
    val chatNodes = remember(uiState.conversations) {
        uiState.conversations.map { it.toChatNode() }
    }

    val networkType = remember(uiState.networkStatus) {
        uiState.networkStatus.toNetworkType()
    }

    // Handle effects
    LaunchedEffect(Unit) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                is MessagingEffect.NavigateBack -> onNavigateBack()
                is MessagingEffect.ShowError -> Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                is MessagingEffect.ShowSuccess -> Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                else -> {}
            }
        }
    }

    BackHandler { viewModel.onAction(MessagingAction.BackPressed) }

    // Screen routing
    AnimatedContent(
        targetState = currentScreen,
        label = "screen_transition"
    ) { screen ->
        when (screen) {
            is MessagingScreen.ConversationList -> {
                MessagingHomeScreen(
                    nodes = chatNodes,
                    searchQuery = searchQuery,
                    networkType = networkType,
                    onSearchChange = { viewModel.onAction(MessagingAction.UpdateSearchQuery(it)) },
                    onNodeSelected = { viewModel.onAction(MessagingAction.OpenConversation(it)) },
                    onAddNodeClick = { viewModel.onAction(MessagingAction.AddFriendClicked) },
                    onSettingsClick = { viewModel.onAction(MessagingAction.OpenSettings) },
                    combatMode = effectiveCombatMode
                )
            }

            is MessagingScreen.Conversation -> {
                val currentNode = chatNodes.find { it.id == screen.conversationId }
                val messages = remember(uiState.messages) {
                    uiState.messages.map { it.toMessage() }
                }

                if (currentNode != null) {
                    ConversationScreen(
                        node = currentNode,
                        messages = messages,
                        messageText = uiState.messageText,
                        onMessageTextChange = { viewModel.onAction(MessagingAction.UpdateMessageText(it)) },
                        onSendMessage = { viewModel.onAction(MessagingAction.SendMessage) },
                        onNavigateBack = { viewModel.onAction(MessagingAction.BackPressed) },
                        onMoreClick = { viewModel.onAction(MessagingAction.OpenConversationInfo(screen.conversationId)) },
                        onAttachmentClick = { type ->
                            // TODO: Handle attachment types
                        },
                        combatMode = effectiveCombatMode
                    )
                }
            }

            is MessagingScreen.AddFriend -> {
                // Discovery state for AddNodeScreen
                var selectedMethod by remember { mutableStateOf(DiscoveryMethod.AUTO_SCAN) }

                AddNodeScreen(
                    selectedMethod = selectedMethod,
                    onMethodSelect = { selectedMethod = it },
                    discoveredNodes = emptyList(), // TODO: Wire to MeshDiscoveryService
                    onNodeConnect = { nodeId ->
                        viewModel.onAction(MessagingAction.UpdateFriendId(nodeId))
                        viewModel.onAction(MessagingAction.SubmitAddFriend)
                    },
                    onNavigateBack = { viewModel.onAction(MessagingAction.BackPressed) },
                    isScanning = addFriendState.isScanning,
                    manualNodeId = addFriendState.friendId,
                    onManualNodeIdChange = { viewModel.onAction(MessagingAction.UpdateFriendId(it)) },
                    onManualConnect = { viewModel.onAction(MessagingAction.SubmitAddFriend) },
                    error = addFriendState.error,
                    success = addFriendState.success
                )
            }

            is MessagingScreen.Search -> {
                // Use home screen with search active
                MessagingHomeScreen(
                    nodes = chatNodes,
                    searchQuery = searchQuery,
                    networkType = networkType,
                    onSearchChange = { viewModel.onAction(MessagingAction.UpdateSearchQuery(it)) },
                    onNodeSelected = { viewModel.onAction(MessagingAction.OpenConversation(it)) },
                    onAddNodeClick = { viewModel.onAction(MessagingAction.AddFriendClicked) },
                    onSettingsClick = { viewModel.onAction(MessagingAction.OpenSettings) },
                    combatMode = effectiveCombatMode
                )
            }

            is MessagingScreen.UserInfo -> {
                // TODO: User info screen - for now navigate back
                LaunchedEffect(Unit) {
                    viewModel.onAction(MessagingAction.BackPressed)
                }
            }

            is MessagingScreen.Settings -> {
                SettingsScreen(
                    onNavigateBack = { viewModel.onAction(MessagingAction.BackPressed) }
                )
            }

            is MessagingScreen.ConversationInfo -> {
                val currentNode = chatNodes.find { it.id == screen.conversationId }

                if (currentNode != null) {
                    ConversationInfoScreen(
                        node = currentNode,
                        conversationStats = ConversationStats(
                            messageCount = uiState.messages.size,
                            filesShared = uiState.messages.count { it.messageType != MessageTypeUi.TEXT },
                            latencyMs = currentNode.connectivityInfo.latencyMs,
                            connectedDuration = "1d" // Placeholder
                        ),
                        onNavigateBack = { viewModel.onAction(MessagingAction.BackPressed) },
                        onViewSharedMedia = { /* TODO: Navigate to shared media */ },
                        onExportConversation = { /* TODO: Export conversation */ },
                        onBlockNode = { viewModel.onAction(MessagingAction.BlockUser(currentNode.id)) },
                        onDeleteConversation = { /* TODO: Delete conversation */ },
                        combatMode = effectiveCombatMode
                    )
                } else {
                    LaunchedEffect(Unit) {
                        viewModel.onAction(MessagingAction.BackPressed)
                    }
                }
            }
        }
    }
}