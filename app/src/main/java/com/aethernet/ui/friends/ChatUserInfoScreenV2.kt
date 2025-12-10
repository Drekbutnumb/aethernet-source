package com.aethernet.ui.chat

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Message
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
import com.aethernet.friends.repository.FriendRelationship
import kotlinx.coroutines.flow.collectLatest
import java.text.SimpleDateFormat
import java.util.*

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * CHAT USER INFO SCREEN - Matching MessagingScreen Theme
 * ═══════════════════════════════════════════════════════════════════════════════
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatUserInfoScreen(
    onNavigateBack: () -> Unit,
    onNavigateToChat: (String) -> Unit,
    isCombatMode: Boolean = false,
    viewModel: ChatUserInfoViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val accentColor = if (isCombatMode) AppColors.CombatRed else AppColors.CyanPrimary

    // Handle events
    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is ChatUserInfoEvent.ShowSuccess -> snackbarHostState.showSnackbar(event.message)
                is ChatUserInfoEvent.ShowError -> snackbarHostState.showSnackbar(event.message)
                is ChatUserInfoEvent.NavigateToChat -> onNavigateToChat(event.userId)
                is ChatUserInfoEvent.NavigateBack -> onNavigateBack()
            }
        }
    }

    // Confirmation dialog
    uiState.confirmDialogAction?.let { action ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissConfirmDialog() },
            title = {
                Text(
                    action.title,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    action.message,
                    color = AppColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmAction() },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (action == ConfirmAction.UNBLOCK_USER) accentColor else AppColors.ThreatHigh
                    )
                ) {
                    Text("CONFIRM", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissConfirmDialog() }) {
                    Text("CANCEL", color = AppColors.TextSecondary)
                }
            },
            containerColor = AppColors.CardBackground,
            shape = RoundedCornerShape(12.dp)
        )
    }

    Scaffold(
        topBar = {
            UserInfoTopBar(
                onNavigateBack = onNavigateBack,
                accentColor = accentColor
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = AppColors.BackgroundDark
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accentColor)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Profile Header Card
                    item {
                        ProfileHeaderCard(
                            displayName = uiState.displayName,
                            userId = uiState.userId,
                            isOnline = uiState.isOnline,
                            lastSeenAt = uiState.lastSeenAt,
                            relationship = uiState.relationship,
                            accentColor = accentColor
                        )
                    }

                    // Action Buttons
                    item {
                        ActionButtonsCard(
                            uiState = uiState,
                            viewModel = viewModel,
                            accentColor = accentColor,
                            isLoading = uiState.isActionLoading
                        )
                    }

                    // Trust & Stats (if friend)
                    if (uiState.isFriend) {
                        item {
                            TrustStatsCard(
                                trustScore = uiState.trustScore,
                                friendSince = uiState.friendSince,
                                accentColor = accentColor
                            )
                        }
                    }

                    // Connection Info
                    item {
                        ConnectionInfoCard(
                            transportType = uiState.connectionType?.name,
                            signalStrength = uiState.signalStrength,
                            latency = uiState.latency,
                            onPing = { viewModel.ping() },
                            accentColor = accentColor
                        )
                    }

                    // Shared Content (if friend)
                    if (uiState.isFriend) {
                        item {
                            SharedContentCard(
                                mediaCount = uiState.sharedMediaCount,
                                fileCount = uiState.sharedFileCount,
                                linkCount = uiState.sharedLinkCount,
                                accentColor = accentColor
                            )
                        }

                        item {
                            FriendOptionsCard(
                                isFavorite = uiState.isFavorite,
                                isMuted = uiState.isMuted,
                                onToggleFavorite = { viewModel.toggleFavorite() },
                                onToggleMute = { viewModel.toggleMute() },
                                accentColor = accentColor
                            )
                        }
                    }

                    // Danger Zone
                    item {
                        DangerZoneCard(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                    }

                    // Bottom spacing
                    item { Spacer(modifier = Modifier.height(20.dp)) }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// TOP BAR - Matches MetallicTopBar style
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun UserInfoTopBar(
    onNavigateBack: () -> Unit,
    accentColor: Color
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        AppColors.BackgroundDark,
                        AppColors.CardBackground,
                        AppColors.BackgroundSecondary,
                        AppColors.CardBackground,
                        AppColors.BackgroundDark
                    )
                )
            )
            .drawBehind {
                // Top accent line
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = 0.5f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx()
                )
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
            // Back button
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
                    text = "USER INFO",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "NODE PROFILE",
                    fontSize = 10.sp,
                    color = accentColor,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STYLED CARD - Matches EnhancedNodeCard style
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

// ═══════════════════════════════════════════════════════════════════════════════
// PROFILE HEADER CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ProfileHeaderCard(
    displayName: String,
    userId: String,
    isOnline: Boolean,
    lastSeenAt: Long?,
    relationship: FriendRelationship,
    accentColor: Color
) {
    StyledCard(accentColor = accentColor) {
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
                        text = displayName.take(2).uppercase(),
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
                            .background(AppColors.MeshActive)
                    )
                }
            }

            // Name
            Text(
                text = displayName,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )

            // User ID
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AppColors.BackgroundDark.copy(alpha = 0.6f))
                    .border(1.dp, accentColor.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = userId.take(16) + "...",
                    fontSize = 11.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    color = AppColors.TextMuted
                )
            }

            // Relationship badge
            RelationshipBadge(relationship = relationship, accentColor = accentColor)

            // Last seen
            if (!isOnline && lastSeenAt != null) {
                val formatter = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                Text(
                    text = "Last seen: ${formatter.format(Date(lastSeenAt))}",
                    fontSize = 11.sp,
                    color = AppColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun RelationshipBadge(
    relationship: FriendRelationship,
    accentColor: Color
) {
    val (text, color, icon) = when (relationship) {
        FriendRelationship.FRIEND -> Triple("FRIEND", accentColor, Icons.Outlined.CheckCircle)
        FriendRelationship.STRANGER -> Triple("STRANGER", AppColors.TextSecondary, Icons.Outlined.PersonOutline)
        FriendRelationship.PENDING_SENT -> Triple("REQUEST SENT", AppColors.WarningYellow, Icons.Outlined.Schedule)
        FriendRelationship.PENDING_RECEIVED -> Triple("REQUEST RECEIVED", AppColors.AccentBlue, Icons.Outlined.PersonAdd)
        FriendRelationship.BLOCKED -> Triple("BLOCKED", AppColors.ThreatHigh, Icons.Outlined.Block)
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
            Text(
                text = text,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = color
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ACTION BUTTONS CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ActionButtonsCard(
    uiState: ChatUserInfoUiState,
    viewModel: ChatUserInfoViewModel,
    accentColor: Color,
    isLoading: Boolean
) {
    StyledCard(accentColor = accentColor) {
        SectionHeader(
            title = "ACTIONS",
            icon = Icons.Outlined.TouchApp,
            accentColor = accentColor
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Message button (if friend)
            if (uiState.showMessageButton) {
                GradientActionButton(
                    text = "SEND MESSAGE",
                    icon = Icons.AutoMirrored.Filled.Message,
                    onClick = { viewModel.navigateToChat() },
                    gradientColors = listOf(accentColor, accentColor.copy(alpha = 0.7f))
                )
            }

            // Add Friend button (if stranger)
            if (uiState.showAddFriendButton) {
                GradientActionButton(
                    text = if (isLoading) "SENDING..." else "ADD FRIEND",
                    icon = Icons.Outlined.PersonAdd,
                    onClick = { viewModel.sendFriendRequest() },
                    enabled = !isLoading,
                    gradientColors = listOf(AppColors.GreenSuccess, AppColors.GreenSuccessDark)
                )
            }

            // Accept/Reject buttons (if pending incoming)
            if (uiState.showAcceptRejectButtons) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedActionButton(
                        text = "REJECT",
                        icon = Icons.Outlined.Close,
                        onClick = { viewModel.rejectFriendRequest() },
                        enabled = !isLoading,
                        borderColor = AppColors.ThreatHigh,
                        modifier = Modifier.weight(1f)
                    )

                    GradientActionButton(
                        text = if (isLoading) "..." else "ACCEPT",
                        icon = Icons.Outlined.Check,
                        onClick = { viewModel.acceptFriendRequest() },
                        enabled = !isLoading,
                        gradientColors = listOf(AppColors.GreenSuccess, AppColors.GreenSuccessDark),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Cancel Request button (if pending outgoing)
            if (uiState.showCancelRequestButton) {
                OutlinedActionButton(
                    text = "CANCEL REQUEST",
                    icon = Icons.Outlined.Cancel,
                    onClick = { viewModel.cancelFriendRequest() },
                    enabled = !isLoading,
                    borderColor = AppColors.TextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun GradientActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    gradientColors: List<Color>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                brush = Brush.horizontalGradient(
                    colors = if (enabled) gradientColors
                    else listOf(AppColors.TextMuted.copy(alpha = 0.3f), AppColors.TextMuted.copy(alpha = 0.2f))
                )
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = AppColors.TextPrimary, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = AppColors.TextPrimary
            )
        }
    }
}

@Composable
private fun OutlinedActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(borderColor.copy(alpha = 0.1f))
            .border(1.dp, borderColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = borderColor, modifier = Modifier.size(16.dp))
            Text(
                text = text,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = borderColor
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// INFO CARDS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun TrustStatsCard(
    trustScore: Float,
    friendSince: Long?,
    accentColor: Color
) {
    StyledCard(accentColor = accentColor) {
        SectionHeader(
            title = "TRUST & HISTORY",
            icon = Icons.Outlined.Shield,
            accentColor = accentColor
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatItem(
                label = "TRUST SCORE",
                value = "${(trustScore * 100).toInt()}%",
                color = accentColor
            )
            if (friendSince != null) {
                val formatter = SimpleDateFormat("MMM yyyy", Locale.getDefault())
                StatItem(
                    label = "FRIENDS SINCE",
                    value = formatter.format(Date(friendSince)),
                    color = AppColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun ConnectionInfoCard(
    transportType: String?,
    signalStrength: Float,
    latency: Long?,
    onPing: () -> Unit,
    accentColor: Color
) {
    StyledCard(accentColor = accentColor) {
        SectionHeader(
            title = "CONNECTION",
            icon = Icons.Outlined.Wifi,
            accentColor = accentColor
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (transportType != null) {
                    InfoRow(Icons.Outlined.Router, "Transport", transportType, accentColor)
                }
                if (latency != null) {
                    InfoRow(Icons.Outlined.Speed, "Latency", "${latency}ms", accentColor)
                }
                InfoRow(
                    Icons.Outlined.SignalCellularAlt,
                    "Signal",
                    "${(signalStrength * 100).toInt()}%",
                    accentColor
                )
            }

            // Ping button
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.15f))
                    .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onPing),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.NetworkPing,
                    contentDescription = "Ping",
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun SharedContentCard(
    mediaCount: Int,
    fileCount: Int,
    linkCount: Int,
    accentColor: Color
) {
    StyledCard(accentColor = accentColor) {
        SectionHeader(
            title = "SHARED CONTENT",
            icon = Icons.Outlined.Folder,
            accentColor = accentColor
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatItem(label = "MEDIA", value = mediaCount.toString(), color = accentColor)
            StatItem(label = "FILES", value = fileCount.toString(), color = accentColor)
            StatItem(label = "LINKS", value = linkCount.toString(), color = accentColor)
        }
    }
}

@Composable
private fun FriendOptionsCard(
    isFavorite: Boolean,
    isMuted: Boolean,
    onToggleFavorite: () -> Unit,
    onToggleMute: () -> Unit,
    accentColor: Color
) {
    StyledCard(accentColor = accentColor) {
        SectionHeader(
            title = "OPTIONS",
            icon = Icons.Outlined.Settings,
            accentColor = accentColor
        )

        Column {
            OptionRow(
                icon = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                title = "Favorite",
                subtitle = if (isFavorite) "This friend is a favorite" else "Add to favorites",
                isEnabled = isFavorite,
                onClick = onToggleFavorite,
                accentColor = accentColor
            )

            HorizontalDivider(
                color = accentColor.copy(alpha = 0.15f),
                modifier = Modifier.padding(vertical = 8.dp)
            )

            OptionRow(
                icon = if (isMuted) Icons.Filled.NotificationsOff else Icons.Outlined.Notifications,
                title = "Notifications",
                subtitle = if (isMuted) "Muted" else "Enabled",
                isEnabled = !isMuted,
                onClick = onToggleMute,
                accentColor = accentColor
            )
        }
    }
}

@Composable
private fun DangerZoneCard(
    uiState: ChatUserInfoUiState,
    viewModel: ChatUserInfoViewModel
) {
    StyledCard(accentColor = AppColors.ThreatHigh) {
        SectionHeader(
            title = "DANGER ZONE",
            icon = Icons.Outlined.Warning,
            accentColor = AppColors.ThreatHigh
        )

        Column {
            if (uiState.showRemoveFriendButton) {
                DangerOption(
                    icon = Icons.Outlined.PersonRemove,
                    title = "Remove Friend",
                    subtitle = "Remove from friends list",
                    onClick = { viewModel.showConfirmDialog(ConfirmAction.REMOVE_FRIEND) }
                )
                HorizontalDivider(
                    color = AppColors.ThreatHigh.copy(alpha = 0.15f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            if (uiState.showBlockButton) {
                DangerOption(
                    icon = Icons.Outlined.Block,
                    title = "Block User",
                    subtitle = "Prevent all communication",
                    onClick = { viewModel.showConfirmDialog(ConfirmAction.BLOCK_USER) }
                )
            } else if (uiState.showUnblockButton) {
                DangerOption(
                    icon = Icons.Outlined.RemoveCircleOutline,
                    title = "Unblock User",
                    subtitle = "Allow communication again",
                    onClick = { viewModel.showConfirmDialog(ConfirmAction.UNBLOCK_USER) },
                    isDestructive = false
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// REUSABLE COMPONENTS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun StatItem(
    label: String,
    value: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
            color = AppColors.TextMuted
        )
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    accentColor: Color
) {
    Row(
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
            color = AppColors.TextMuted
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextPrimary
        )
    }
}

@Composable
private fun OptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isEnabled: Boolean,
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
            onCheckedChange = { onClick() },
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
private fun DangerOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    isDestructive: Boolean = true
) {
    val color = if (isDestructive) AppColors.ThreatHigh else AppColors.TextSecondary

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
        Column {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = color
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = AppColors.TextMuted
            )
        }
    }
}