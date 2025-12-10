package com.aethernet.ui.messaging

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.AppColors
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme

import com.aethernet.combat.CombatMode
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.DeviceProfile
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier

// ═══════════════════════════════════════════════════════════════════════════════
// CONVERSATION INFO SCREEN - Chat-Specific Details
// Shows statistics, connection info, and actions for a specific conversation
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationInfoScreen(
    node: ChatNode,
    conversationStats: ConversationStats,
    onNavigateBack: () -> Unit,
    onViewSharedMedia: () -> Unit,
    onExportConversation: () -> Unit,
    onBlockNode: () -> Unit,
    onDeleteConversation: () -> Unit,
    combatMode: CombatMode = CombatMode.NORMAL,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }

    // Get theme from centralized system
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val accentColor = modeTheme.primary

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }

    // Delete Confirmation Dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = {
                Text(
                    "Delete Conversation",
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Are you sure you want to delete this conversation? This action cannot be undone.",
                    color = modeTheme.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteConversation()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = modeTheme.error)
                ) {
                    Text("DELETE", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("CANCEL", color = modeTheme.textSecondary)
                }
            },
            containerColor = AppColors.CardBackground,
            shape = RoundedCornerShape(12.dp)
        )
    }

    // Block Confirmation Dialog
    if (showBlockDialog) {
        AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            title = {
                Text(
                    "Block Node",
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Block ${node.name}? You won't receive messages from this node anymore.",
                    color = modeTheme.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBlockDialog = false
                        onBlockNode()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = modeTheme.error)
                ) {
                    Text("BLOCK", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlockDialog = false }) {
                    Text("CANCEL", color = modeTheme.textSecondary)
                }
            },
            containerColor = AppColors.CardBackground,
            shape = RoundedCornerShape(12.dp)
        )
    }

    Scaffold(
        topBar = {
            ConversationInfoTopBar(
                onNavigateBack = onNavigateBack,
                accentColor = accentColor
            )
        },
        containerColor = AppColors.BackgroundDark,
        modifier = modifier
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // ═══════════════════════════════════════════════════════════
            // PROFILE HEADER
            // ═══════════════════════════════════════════════════════════
            item {
                ConversationInfoHeader(
                    node = node,
                    accentColor = accentColor,
                    deviceProfile = deviceProfile,
                    modeTheme = modeTheme
                )
            }

            // ═══════════════════════════════════════════════════════════
            // STATISTICS GRID
            // ═══════════════════════════════════════════════════════════
            item {
                StatisticsSection(
                    stats = conversationStats,
                    accentColor = accentColor,
                    modeTheme = modeTheme
                )
            }

            // ═══════════════════════════════════════════════════════════
            // CONNECTION DETAILS
            // ═══════════════════════════════════════════════════════════
            item {
                ConnectionSection(
                    node = node,
                    accentColor = accentColor,
                    modeTheme = modeTheme
                )
            }

            // ═══════════════════════════════════════════════════════════
            // SECURITY STATUS
            // ═══════════════════════════════════════════════════════════
            item {
                SecuritySection(
                    isEncrypted = node.connectivityInfo.isEncrypted,
                    isVerified = true, // TODO: Get from node
                    accentColor = accentColor,
                    modeTheme = modeTheme
                )
            }

            // ═══════════════════════════════════════════════════════════
            // ACTIONS
            // ═══════════════════════════════════════════════════════════
            item {
                ActionsSection(
                    onViewSharedMedia = onViewSharedMedia,
                    onExportConversation = onExportConversation,
                    onBlockNode = { showBlockDialog = true },
                    onDeleteConversation = { showDeleteDialog = true },
                    accentColor = accentColor,
                    modeTheme = modeTheme
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// TOP BAR - Matching ChatUserInfoScreen Style
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ConversationInfoTopBar(
    onNavigateBack: () -> Unit,
    accentColor: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = AppColors.BackgroundDark.copy(alpha = 0.96f),
        tonalElevation = 12.dp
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
                    // Back button
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // App logo with mode theming
                    Icon(
                        imageVector = Icons.Filled.Hub,
                        contentDescription = "AetherNet",
                        tint = accentColor,
                        modifier = Modifier.size(48.dp)
                    )

                    Column {
                        Text(
                            text = "CONTACT INFO",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 1.8.sp
                        )
                        Text(
                            text = "Details",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = accentColor
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// PROFILE HEADER - Matching ChatUserInfoScreen Style
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ConversationInfoHeader(
    node: ChatNode,
    accentColor: Color,
    deviceProfile: DeviceProfile,
    modeTheme: ModeColorScheme
) {
    val isOnline = node.connectivityInfo.nodeStatus == NodeStatus.ONLINE

    StyledCard(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        modeTheme = modeTheme,
        accentColor = accentColor
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Avatar with glow
            Box(
                modifier = Modifier.size(88.dp),
                contentAlignment = Alignment.Center
            ) {
                // Glow effect
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.15f))
                        .border(2.dp, accentColor.copy(alpha = 0.4f), CircleShape)
                )

                // Avatar
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.5f),
                                    accentColor.copy(alpha = 0.2f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = node.name.take(2).uppercase(),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                }

                // Online indicator
                if (isOnline) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(AppColors.BackgroundDark)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(modeTheme.success)
                    )
                }
            }

            // Name
            Text(
                text = node.name,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )

            // Node ID badge
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AppColors.BackgroundDark.copy(alpha = 0.6f))
                    .border(1.dp, accentColor.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = node.id.take(16) + "...",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = modeTheme.textMuted
                )
            }

            // Online status badge
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (isOnline) modeTheme.success.copy(alpha = 0.15f)
                        else modeTheme.textMuted.copy(alpha = 0.15f)
                    )
                    .border(
                        1.dp,
                        if (isOnline) modeTheme.success.copy(alpha = 0.4f)
                        else modeTheme.textMuted.copy(alpha = 0.4f),
                        RoundedCornerShape(6.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (isOnline) modeTheme.success else modeTheme.textMuted
                            )
                    )
                    Text(
                        text = if (isOnline) "ONLINE" else "OFFLINE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = if (isOnline) modeTheme.success else modeTheme.textMuted
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STATISTICS SECTION
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun StatisticsSection(
    stats: ConversationStats,
    accentColor: Color,
    modeTheme: ModeColorScheme
) {
    InfoSection(
        title = "STATISTICS",
        icon = Icons.Outlined.Analytics,
        accentColor = accentColor,
        modeTheme = modeTheme
    ) {
        // 2x2 Grid
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    value = stats.messageCount.toString(),
                    label = "MESSAGES",
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )
                StatCard(
                    value = stats.filesShared.toString(),
                    label = "FILES SHARED",
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    value = "${stats.latencyMs}ms",
                    label = "LATENCY",
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )
                StatCard(
                    value = stats.connectedDuration,
                    label = "CONNECTED",
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    value: String,
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.BackgroundSecondary),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = accentColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(10.dp)
                )
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.sp,
                color = modeTheme.textMuted
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONNECTION SECTION
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ConnectionSection(
    node: ChatNode,
    accentColor: Color,
    modeTheme: ModeColorScheme
) {
    val transportName = when (node.connectivityInfo.transportType) {
        TransportType.WIFI_DIRECT -> "Wi-Fi Direct"
        TransportType.BLUETOOTH_LE -> "Bluetooth LE"
        TransportType.NEARBY_API -> "Nearby API"
        TransportType.MESH_RELAY -> "Mesh Relay"
        TransportType.HYBRID -> "Hybrid"
        TransportType.UNKNOWN -> "Unknown"
    }

    val signalText = when {
        node.connectivityInfo.signalStrength > 0.8f -> "Excellent"
        node.connectivityInfo.signalStrength > 0.6f -> "Good"
        node.connectivityInfo.signalStrength > 0.4f -> "Fair"
        node.connectivityInfo.signalStrength > 0.2f -> "Weak"
        else -> "Poor"
    }

    InfoSection(
        title = "CONNECTION",
        icon = Icons.Outlined.Hub,
        accentColor = accentColor,
        modeTheme = modeTheme
    ) {
        Column {
            InfoRow(
                icon = Icons.Outlined.Wifi,
                label = "Transport",
                value = transportName,
                accentColor = accentColor,
                modeTheme = modeTheme
            )

            HorizontalDivider(
                color = accentColor.copy(alpha = 0.15f),
                modifier = Modifier.padding(vertical = 4.dp)
            )

            InfoRow(
                icon = Icons.Outlined.SignalCellularAlt,
                label = "Signal",
                value = signalText,
                accentColor = accentColor,
                modeTheme = modeTheme
            )

            HorizontalDivider(
                color = accentColor.copy(alpha = 0.15f),
                modifier = Modifier.padding(vertical = 4.dp)
            )

            InfoRow(
                icon = Icons.Outlined.Tag,
                label = "Node ID",
                value = node.id.take(12),
                accentColor = accentColor,
                isMonospace = true,
                modeTheme = modeTheme
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SECURITY SECTION
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun SecuritySection(
    isEncrypted: Boolean,
    isVerified: Boolean,
    accentColor: Color,
    modeTheme: ModeColorScheme
) {
    InfoSection(
        title = "SECURITY",
        icon = Icons.Outlined.Shield,
        accentColor = accentColor,
        modeTheme = modeTheme
    ) {
        Column {
            InfoRow(
                icon = Icons.Outlined.Lock,
                label = "Encryption",
                value = if (isEncrypted) "Active" else "Disabled",
                valueColor = if (isEncrypted) modeTheme.success else modeTheme.error,
                accentColor = accentColor,
                modeTheme = modeTheme
            )

            HorizontalDivider(
                color = accentColor.copy(alpha = 0.15f),
                modifier = Modifier.padding(vertical = 4.dp)
            )

            InfoRow(
                icon = Icons.Outlined.VerifiedUser,
                label = "Identity",
                value = if (isVerified) "Verified" else "Unverified",
                valueColor = if (isVerified) modeTheme.success else modeTheme.textMuted,
                accentColor = accentColor,
                modeTheme = modeTheme
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ACTIONS SECTION
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ActionsSection(
    onViewSharedMedia: () -> Unit,
    onExportConversation: () -> Unit,
    onBlockNode: () -> Unit,
    onDeleteConversation: () -> Unit,
    accentColor: Color,
    modeTheme: ModeColorScheme
) {
    // Regular actions
    InfoSection(
        title = "ACTIONS",
        icon = Icons.Outlined.TouchApp,
        accentColor = accentColor,
        modeTheme = modeTheme
    ) {
        Column {
            ActionButton(
                icon = Icons.Outlined.PermMedia,
                text = "View Shared Media",
                onClick = onViewSharedMedia,
                accentColor = accentColor,
                modeTheme = modeTheme
            )

            HorizontalDivider(
                color = accentColor.copy(alpha = 0.15f),
                modifier = Modifier.padding(vertical = 4.dp)
            )

            ActionButton(
                icon = Icons.Outlined.FileDownload,
                text = "Export Conversation",
                onClick = onExportConversation,
                accentColor = accentColor,
                modeTheme = modeTheme
            )
        }
    }

    // Danger Zone
    StyledCard(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        modeTheme = modeTheme,
        accentColor = modeTheme.error
    ) {
        SectionHeader(
            title = "DANGER ZONE",
            icon = Icons.Outlined.Warning,
            accentColor = modeTheme.error,
            modeTheme = modeTheme
        )

        Column {
            ActionButton(
                icon = Icons.Outlined.Block,
                text = "Block Node",
                onClick = onBlockNode,
                accentColor = modeTheme.error,
                modeTheme = modeTheme,
                isDanger = true
            )

            HorizontalDivider(
                color = modeTheme.error.copy(alpha = 0.15f),
                modifier = Modifier.padding(vertical = 4.dp)
            )

            ActionButton(
                icon = Icons.Outlined.DeleteForever,
                text = "Delete Conversation",
                onClick = onDeleteConversation,
                accentColor = modeTheme.error,
                modeTheme = modeTheme,
                isDanger = true
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STYLED CARD - Matches ChatUserInfoScreen Style
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun StyledCard(
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme,
    accentColor: Color = modeTheme.primary,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.3f),
                        accentColor.copy(alpha = 0.1f),
                        accentColor.copy(alpha = 0.2f)
                    )
                ),
                shape = RoundedCornerShape(12.dp)
            ),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.CardBackground),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            AppColors.CardBackground,
                            AppColors.BackgroundSecondary,
                            AppColors.CardBackground
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    modeTheme: ModeColorScheme
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = accentColor
        )
    }
}

@Composable
private fun InfoSection(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    modeTheme: ModeColorScheme,
    content: @Composable ColumnScope.() -> Unit
) {
    StyledCard(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        modeTheme = modeTheme,
        accentColor = accentColor
    ) {
        SectionHeader(
            title = title,
            icon = icon,
            accentColor = accentColor,
            modeTheme = modeTheme
        )
        Column(content = content)
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    accentColor: Color,
    valueColor: Color = AppColors.TextPrimary,
    isMonospace: Boolean = false,
    modeTheme: ModeColorScheme
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = accentColor.copy(alpha = 0.7f),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = "$label:",
            fontSize = 11.sp,
            color = modeTheme.textMuted
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
            color = valueColor
        )
    }
}

@Composable
private fun ActionButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    accentColor: Color,
    modeTheme: ModeColorScheme,
    isDanger: Boolean = false
) {
    val color = if (isDanger) modeTheme.error else accentColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = color
        )
        Spacer(Modifier.weight(1f))
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = color.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DATA MODEL
// ═══════════════════════════════════════════════════════════════════════════════

data class ConversationStats(
    val messageCount: Int = 0,
    val filesShared: Int = 0,
    val latencyMs: Int = 0,
    val connectedDuration: String = "0d"
)