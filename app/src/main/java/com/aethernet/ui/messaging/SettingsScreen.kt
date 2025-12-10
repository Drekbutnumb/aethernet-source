package com.aethernet.ui.settings

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aethernet.AppColors
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.DeviceProfile
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier

// ═══════════════════════════════════════════════════════════════════════════════
// SETTINGS SCREEN - TACTICAL CONFIGURATION
// Matches AetherNet Design System
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            SettingsTopBar(
                onNavigateBack = onNavigateBack,
                deviceProfile = deviceProfile
            )
        },
        containerColor = AppColors.BackgroundDark,
        modifier = modifier
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Background texture
            if (deviceProfile.tier >= PerformanceTier.MEDIUM) {
                SettingsBackgroundTexture()
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // ═══════════════════════════════════════════════════════════
                // SECURITY SECTION
                // ═══════════════════════════════════════════════════════════
                item {
                    SettingsSection(
                        title = "SECURITY",
                        icon = Icons.Outlined.Shield,
                        accentColor = AppColors.CyanPrimary
                    ) {
                        SettingToggleItem(
                            icon = Icons.Outlined.Lock,
                            title = "End-to-End Encryption",
                            subtitle = "Secure all mesh communications",
                            isEnabled = uiState.encryptionEnabled,
                            onToggle = { viewModel.toggleEncryption() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingToggleItem(
                            icon = Icons.Outlined.VerifiedUser,
                            title = "Identity Verification",
                            subtitle = "Verify node authenticity",
                            isEnabled = uiState.identityVerificationEnabled,
                            onToggle = { viewModel.toggleIdentityVerification() },
                            accentColor = AppColors.CyanPrimary
                        )
                    }
                }

                // ═══════════════════════════════════════════════════════════
                // PRIVACY SECTION
                // ═══════════════════════════════════════════════════════════
                item {
                    SettingsSection(
                        title = "PRIVACY",
                        icon = Icons.Outlined.VisibilityOff,
                        accentColor = AppColors.CyanPrimary
                    ) {
                        SettingToggleItem(
                            icon = Icons.Outlined.DoneAll,
                            title = "Read Receipts",
                            subtitle = "Let others know when you've read messages",
                            isEnabled = uiState.readReceiptsEnabled,
                            onToggle = { viewModel.toggleReadReceipts() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingToggleItem(
                            icon = Icons.Outlined.AccessTime,
                            title = "Last Seen",
                            subtitle = "Show when you were last active",
                            isEnabled = uiState.lastSeenEnabled,
                            onToggle = { viewModel.toggleLastSeen() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingToggleItem(
                            icon = Icons.Outlined.Circle,
                            title = "Online Status",
                            subtitle = "Show your online presence to others",
                            isEnabled = uiState.onlineStatusEnabled,
                            onToggle = { viewModel.toggleOnlineStatus() },
                            accentColor = AppColors.CyanPrimary
                        )
                    }
                }

                // ═══════════════════════════════════════════════════════════
                // NOTIFICATIONS SECTION
                // ═══════════════════════════════════════════════════════════
                item {
                    SettingsSection(
                        title = "NOTIFICATIONS",
                        icon = Icons.Outlined.Notifications,
                        accentColor = AppColors.CyanPrimary
                    ) {
                        SettingToggleItem(
                            icon = Icons.Outlined.Message,
                            title = "Message Notifications",
                            subtitle = "Receive alerts for new messages",
                            isEnabled = uiState.messageNotificationsEnabled,
                            onToggle = { viewModel.toggleMessageNotifications() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingToggleItem(
                            icon = Icons.Outlined.Vibration,
                            title = "Vibrate",
                            subtitle = "Vibrate on new messages",
                            isEnabled = uiState.vibrateEnabled,
                            onToggle = { viewModel.toggleVibrate() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingToggleItem(
                            icon = Icons.Outlined.VolumeUp,
                            title = "Sound",
                            subtitle = "Play sound on new messages",
                            isEnabled = uiState.soundEnabled,
                            onToggle = { viewModel.toggleSound() },
                            accentColor = AppColors.CyanPrimary
                        )
                    }
                }

                // ═══════════════════════════════════════════════════════════
                // NETWORK SECTION
                // ═══════════════════════════════════════════════════════════
                item {
                    SettingsSection(
                        title = "NETWORK",
                        icon = Icons.Outlined.Hub,
                        accentColor = AppColors.CyanPrimary
                    ) {
                        SettingToggleItem(
                            icon = Icons.Outlined.Download,
                            title = "Auto-Download Media",
                            subtitle = "Automatically download images and files",
                            isEnabled = uiState.autoDownloadEnabled,
                            onToggle = { viewModel.toggleAutoDownload() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingToggleItem(
                            icon = Icons.Outlined.Sync,
                            title = "Message Sync",
                            subtitle = "Sync messages across devices",
                            isEnabled = uiState.messageSyncEnabled,
                            onToggle = { viewModel.toggleMessageSync() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingToggleItem(
                            icon = Icons.Outlined.Router,
                            title = "Mesh Relay",
                            subtitle = "Allow routing messages through your device",
                            isEnabled = uiState.meshRelayEnabled,
                            onToggle = { viewModel.toggleMeshRelay() },
                            accentColor = AppColors.CyanPrimary
                        )
                    }
                }

                // ═══════════════════════════════════════════════════════════
                // COMBAT MODE SECTION (DANGER STYLE)
                // ═══════════════════════════════════════════════════════════
                item {
                    SettingsSection(
                        title = "COMBAT MODE",
                        icon = Icons.Outlined.FlashOn,
                        accentColor = AppColors.CombatRed
                    ) {
                        SettingToggleItem(
                            icon = Icons.Filled.FlashOn,
                            title = "Enable Combat Mode",
                            subtitle = "Activate tactical communication mode",
                            isEnabled = uiState.combatModeEnabled,
                            onToggle = { viewModel.toggleCombatMode() },
                            accentColor = AppColors.CombatRed
                        )

                        if (uiState.combatModeEnabled) {
                            SettingsDivider(color = AppColors.CombatRed)

                            SettingToggleItem(
                                icon = Icons.Outlined.LocationOff,
                                title = "Stealth Mode",
                                subtitle = "Hide your presence from non-trusted nodes",
                                isEnabled = uiState.stealthModeEnabled,
                                onToggle = { viewModel.toggleStealthMode() },
                                accentColor = AppColors.CombatRed
                            )

                            SettingsDivider(color = AppColors.CombatRed)

                            SettingToggleItem(
                                icon = Icons.Outlined.PriorityHigh,
                                title = "Priority Routing",
                                subtitle = "Prioritize your messages over relay traffic",
                                isEnabled = uiState.priorityRoutingEnabled,
                                onToggle = { viewModel.togglePriorityRouting() },
                                accentColor = AppColors.CombatRed
                            )
                        }
                    }
                }

                // ═══════════════════════════════════════════════════════════
                // DATA MANAGEMENT SECTION
                // ═══════════════════════════════════════════════════════════
                item {
                    SettingsSection(
                        title = "DATA MANAGEMENT",
                        icon = Icons.Outlined.Storage,
                        accentColor = AppColors.CyanPrimary
                    ) {
                        SettingActionItem(
                            icon = Icons.Outlined.DeleteSweep,
                            title = "Clear Cache",
                            subtitle = "Free up ${uiState.cacheSize}",
                            onClick = { viewModel.clearCache() },
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingActionItem(
                            icon = Icons.Outlined.Backup,
                            title = "Export Data",
                            subtitle = "Backup messages and settings",
                            onClick = { viewModel.exportData() },
                            accentColor = AppColors.CyanPrimary
                        )
                    }
                }

                // ═══════════════════════════════════════════════════════════
                // ABOUT SECTION
                // ═══════════════════════════════════════════════════════════
                item {
                    SettingsSection(
                        title = "ABOUT",
                        icon = Icons.Outlined.Info,
                        accentColor = AppColors.CyanPrimary
                    ) {
                        SettingInfoItem(
                            icon = Icons.Outlined.Smartphone,
                            title = "Version",
                            value = uiState.appVersion,
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingInfoItem(
                            icon = Icons.Outlined.Hub,
                            title = "Network Protocol",
                            value = uiState.protocolVersion,
                            accentColor = AppColors.CyanPrimary
                        )

                        SettingsDivider()

                        SettingInfoItem(
                            icon = Icons.Outlined.Fingerprint,
                            title = "Node ID",
                            value = uiState.nodeId,
                            accentColor = AppColors.CyanPrimary
                        )
                    }
                }

                // Bottom spacing
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SETTINGS TOP BAR - Matching ChatUserInfoScreen Style
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsTopBar(
    onNavigateBack: () -> Unit,
    deviceProfile: DeviceProfile
) {
    val accentColor = AppColors.CyanPrimary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        AppColors.BackgroundDark,
                        AppColors.CardBackground,
                        AppColors.BackgroundDark
                    )
                )
            )
            .drawBehind {
                // Bottom accent line
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = 0.3f),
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
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Back button with styled box
            IconButton(onClick = onNavigateBack) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.1f))
                        .border(1.dp, accentColor.copy(alpha = 0.3f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Title
            Column {
                Text(
                    text = "SETTINGS",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "TACTICAL CONFIGURATION",
                    fontSize = 10.sp,
                    color = accentColor,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STYLED CARD - Matches ChatUserInfoScreen Style
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun StyledCard(
    modifier: Modifier = Modifier,
    accentColor: Color = AppColors.CyanPrimary,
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
    accentColor: Color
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
private fun SettingsSection(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    StyledCard(accentColor = accentColor) {
        SectionHeader(
            title = title,
            icon = icon,
            accentColor = accentColor
        )
        Column(content = content)
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SETTING ITEM COMPONENTS - Matching ChatUserInfoScreen Style
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun SettingToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isEnabled: Boolean,
    onToggle: () -> Unit,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isEnabled) accentColor else AppColors.TextMuted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = AppColors.TextMuted
            )
        }
        Switch(
            checked = isEnabled,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = accentColor,
                checkedTrackColor = accentColor.copy(alpha = 0.3f),
                uncheckedThumbColor = AppColors.TextMuted,
                uncheckedTrackColor = AppColors.TextMuted.copy(alpha = 0.2f)
            )
        )
    }
}

@Composable
private fun SettingActionItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    accentColor: Color
) {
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
            tint = accentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = AppColors.TextMuted
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = AppColors.TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingInfoItem(
    icon: ImageVector,
    title: String,
    value: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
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
            text = "$title:",
            fontSize = 11.sp,
            color = AppColors.TextMuted
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            color = AppColors.TextPrimary
        )
    }
}

@Composable
private fun SettingsDivider(
    color: Color = AppColors.CyanPrimary
) {
    HorizontalDivider(
        color = color.copy(alpha = 0.15f),
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
// BACKGROUND TEXTURE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun SettingsBackgroundTexture() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val gridSpacing = 50.dp.toPx()
        val gridColor = AppColors.CyanPrimary.copy(alpha = 0.02f)

        var x = 0f
        while (x < size.width) {
            drawLine(
                color = gridColor,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1f
            )
            x += gridSpacing
        }

        var y = 0f
        while (y < size.height) {
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += gridSpacing
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// UI STATE
// ═══════════════════════════════════════════════════════════════════════════════

data class SettingsUiState(
    // Security
    val encryptionEnabled: Boolean = true,
    val identityVerificationEnabled: Boolean = true,

    // Privacy
    val readReceiptsEnabled: Boolean = true,
    val lastSeenEnabled: Boolean = true,
    val onlineStatusEnabled: Boolean = true,

    // Notifications
    val messageNotificationsEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true,
    val soundEnabled: Boolean = true,

    // Network
    val autoDownloadEnabled: Boolean = false,
    val messageSyncEnabled: Boolean = true,
    val meshRelayEnabled: Boolean = true,

    // Combat Mode
    val combatModeEnabled: Boolean = false,
    val stealthModeEnabled: Boolean = false,
    val priorityRoutingEnabled: Boolean = false,

    // Data
    val cacheSize: String = "24.5 MB",

    // About
    val appVersion: String = "1.0.0 (001)",
    val protocolVersion: String = "AetherNet P2P v2.0",
    val nodeId: String = "NODE-XXXX"
)