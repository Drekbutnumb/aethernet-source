package com.aethernet.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aethernet.AppColors
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import com.aethernet.CyberShape
import com.aethernet.combat.CombatMode
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import kotlinx.coroutines.flow.collectLatest

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NODE PROFILE SCREEN
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Full profile screen for any node in the mesh network.
 * Displays different content based on the relationship:
 *
 * STRANGER:
 * - Node ID, transport, signal, discovered time
 * - AI reliability score
 * - [ADD FRIEND] and [BLOCK] buttons
 *
 * FRIEND:
 * - Full profile with name, avatar, friend since
 * - Message/file stats
 * - Encryption status
 * - [MESSAGE], [REMOVE], [BLOCK] buttons
 *
 * PENDING_INCOMING:
 * - Request info
 * - [ACCEPT], [REJECT], [BLOCK] buttons
 *
 * PENDING_OUTGOING:
 * - Request sent info
 * - [CANCEL REQUEST], [BLOCK] buttons
 *
 * BLOCKED:
 * - Blocked info
 * - [UNBLOCK] button
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeProfileScreen(
    nodeId: String,
    onNavigateBack: () -> Unit,
    onNavigateToChat: (String) -> Unit,
    combatMode: CombatMode = CombatMode.NORMAL,
    viewModel: NodeProfileViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val isCombatMode = combatMode != CombatMode.NORMAL

    // Load node on first composition
    LaunchedEffect(nodeId) {
        viewModel.loadNode(nodeId)
    }

    // Handle events
    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is NodeProfileEvent.ShowSuccess -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is NodeProfileEvent.ShowError -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is NodeProfileEvent.NavigateToChat -> {
                    onNavigateToChat(event.nodeId)
                }
                is NodeProfileEvent.NavigateBack -> {
                    onNavigateBack()
                }
            }
        }
    }

    val accentColor = when {
        isSpecialMode -> modeTheme.primary
        uiState.nodeData?.isFriend == true -> modeTheme.success
        else -> modeTheme.primary
    }

    Scaffold(
        topBar = {
            ProfileTopBar(
                title = uiState.nodeData?.let {
                    when (it.relationship) {
                        NodeRelationship.FRIEND -> "FRIEND PROFILE"
                        NodeRelationship.STRANGER -> "NODE INTEL"
                        NodeRelationship.PENDING_INCOMING -> "INCOMING REQUEST"
                        NodeRelationship.PENDING_OUTGOING -> "NODE INTEL"  // Keep neutral title
                        NodeRelationship.BLOCKED -> "BLOCKED NODE"
                    }
                } ?: "NODE PROFILE",
                onNavigateBack = onNavigateBack,
                isCombatMode = isCombatMode,
                modeTheme = modeTheme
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
            // Background
            if (deviceProfile.tier >= PerformanceTier.MEDIUM) {
                ProfileBackground(accentColor = accentColor)
            }

            when {
                uiState.isLoading -> {
                    LoadingState(isCombatMode = isCombatMode, modeTheme = modeTheme)
                }
                uiState.error != null -> {
                    ErrorState(
                        error = uiState.error!!,
                        onRetry = { viewModel.loadNode(nodeId) },
                        modeTheme = modeTheme
                    )
                }
                uiState.nodeData != null -> {
                    ProfileContent(
                        node = uiState.nodeData!!,
                        sections = uiState.sections,
                        isActionLoading = uiState.isActionLoading,
                        isCombatMode = isCombatMode,
                        deviceProfile = deviceProfile,
                        onAction = { viewModel.onAction(it) },
                        onShowConfirmDialog = { viewModel.showConfirmDialog(it) },
                        modeTheme = modeTheme
                    )
                }
            }

            // Loading overlay for actions
            if (uiState.isActionLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accentColor)
                }
            }
        }
    }

    // Confirmation dialog
    uiState.confirmDialog?.let { action ->
        ConfirmationDialog(
            action = action,
            onConfirm = { viewModel.confirmAction() },
            onDismiss = { viewModel.dismissConfirmDialog() },
            modeTheme = modeTheme
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// TOP BAR
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileTopBar(
    title: String,
    onNavigateBack: () -> Unit,
    isCombatMode: Boolean,
    modeTheme: ModeColorScheme
) {
    val accentColor = if (isCombatMode) AppColors.CombatOrange else modeTheme.primary

    TopAppBar(
        title = {
            Text(
                text = title,
                color = accentColor,
                fontSize = 14.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Bold
            )
        },
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = modeTheme.textSecondary
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = AppColors.BackgroundDark.copy(alpha = 0.95f)
        )
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
// BACKGROUND
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ProfileBackground(accentColor: Color) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.05f),
                        AppColors.BackgroundDark
                    ),
                    radius = 800f
                )
            )
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
// PROFILE CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ProfileContent(
    node: UnifiedNodeData,
    sections: ProfileSections,
    isActionLoading: Boolean,
    isCombatMode: Boolean,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    onAction: (NodeCardAction) -> Unit,
    onShowConfirmDialog: (ConfirmableAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header Card
        item {
            ProfileHeaderCard(
                node = node,
                isCombatMode = isCombatMode,
                deviceProfile = deviceProfile,
                modeTheme = modeTheme
            )
        }

        // Connection Info Card
        if (sections.showConnectionInfo) {
            item {
                ConnectionInfoCard(
                    node = node,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme
                )
            }
        }

        // AI Score Card
        if (sections.showAiScore) {
            item {
                AiScoreCard(
                    score = node.aiReliabilityScore,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme
                )
            }
        }

        // Encryption Card
        if (sections.showEncryptionInfo && node.isFriend) {
            item {
                EncryptionInfoCard(
                    isEncrypted = node.isEncrypted,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme
                )
            }
        }

        // Stats Card (for friends)
        if (sections.showStats && node.isFriend) {
            item {
                FriendStatsCard(
                    node = node,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme
                )
            }
        }

        // Actions Card
        item {
            ActionsCard(
                node = node,
                sections = sections,
                isLoading = isActionLoading,
                isCombatMode = isCombatMode,
                onAction = onAction,
                onShowConfirmDialog = onShowConfirmDialog,
                modeTheme = modeTheme
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// HEADER CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ProfileHeaderCard(
    node: UnifiedNodeData,
    isCombatMode: Boolean,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    modeTheme: ModeColorScheme
) {
    val accentColor = when {
        isCombatMode -> AppColors.CombatOrange
        node.isFriend -> modeTheme.success
        else -> modeTheme.primary
    }

    ProfileSectionCard(
        borderColor = accentColor,
        isCombatMode = isCombatMode,
        modeTheme = modeTheme
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Large Avatar
            NodeAvatar(
                deviceType = node.deviceType,
                isOnline = node.isOnline,
                relationship = node.relationship,
                avatar = node.avatar,
                size = 80.dp,
                showRelationshipBadge = true,
                deviceProfile = deviceProfile,
                modeTheme = modeTheme
            )

            // Name
            Text(
                text = node.displayName,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            // Node ID
            NodeIdDisplay(nodeId = node.nodeId, maxLength = 20, modeTheme = modeTheme)

            // Status
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OnlineStatusIndicator(
                    isOnline = node.isOnline,
                    lastSeenAt = node.lastSeenAt,
                    showText = true,
                    isCombatMode = isCombatMode,
                    deviceProfile = deviceProfile,
                    modeTheme = modeTheme
                )
            }

            // Relationship badge
            RelationshipStatusChip(relationship = node.relationship, modeTheme = modeTheme)

            // Friend since (if applicable)
            node.friendSince?.let { since ->
                Text(
                    text = "Friends for ${formatFriendSince(since)}",
                    fontSize = 12.sp,
                    color = modeTheme.textSecondary
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONNECTION INFO CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ConnectionInfoCard(
    node: UnifiedNodeData,
    isCombatMode: Boolean,
    modeTheme: ModeColorScheme
) {
    ProfileSectionCard(
        title = "CONNECTION INFO",
        icon = Icons.Outlined.NetworkCheck,
        isCombatMode = isCombatMode,
        modeTheme = modeTheme
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Transport
            ProfileInfoRow(
                modeTheme = modeTheme,
                icon = Icons.Outlined.SwapHoriz,
                label = "Transport",
                content = {
                    TransportBadge(
                        transportType = node.transportType,
                        showLabel = true,
                        isCombatMode = isCombatMode,
                        modeTheme = modeTheme
                    )
                }
            )

            // Signal
            ProfileInfoRow(
                modeTheme = modeTheme,
                icon = Icons.Outlined.SignalCellularAlt,
                label = "Signal Strength",
                content = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SignalStrengthBars(
                            strength = node.signalStrength,
                            isCombatMode = isCombatMode,
                            modeTheme = modeTheme
                        )
                        Text(
                            text = "${(node.signalStrength * 100).toInt()}%",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            )

            // Latency
            node.latencyMs?.let { latency ->
                ProfileInfoRow(
                    modeTheme = modeTheme,
                    icon = Icons.Outlined.Speed,
                    label = "Latency",
                    content = {
                        LatencyIndicator(latencyMs = latency, modeTheme = modeTheme)
                    }
                )
            }

            // Distance
            node.distance?.let { distance ->
                ProfileInfoRow(
                    modeTheme = modeTheme,
                    icon = Icons.Outlined.LocationOn,
                    label = "Distance",
                    value = distance
                )
            }

            // Battery
            node.batteryLevel?.let { battery ->
                ProfileInfoRow(
                    modeTheme = modeTheme,
                    icon = Icons.Outlined.BatteryStd,
                    label = "Remote Battery",
                    content = {
                        BatteryIndicator(level = battery, modeTheme = modeTheme)
                    }
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// AI SCORE CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun AiScoreCard(
    score: Float,
    isCombatMode: Boolean,
    modeTheme: ModeColorScheme
) {
    val scorePercent = (score * 100).toInt()
    val color = when {
        isCombatMode -> AppColors.CombatOrange
        score >= 0.8f -> modeTheme.success
        score >= 0.6f -> modeTheme.primary
        score >= 0.4f -> modeTheme.warning
        else -> modeTheme.error
    }

    val assessment = when {
        score >= 0.8f -> "Highly Reliable"
        score >= 0.6f -> "Reliable"
        score >= 0.4f -> "Moderate"
        else -> "Use Caution"
    }

    ProfileSectionCard(
        title = "AI RELIABILITY",
        icon = Icons.Outlined.Psychology,
        isCombatMode = isCombatMode,
        modeTheme = modeTheme
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Score circle
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.15f))
                    .border(3.dp, color, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$scorePercent%",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = color
                )
            }

            Text(
                text = assessment,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = color
            )

            Text(
                text = "Based on network behavior, message delivery success, and routing reliability",
                fontSize = 11.sp,
                color = modeTheme.textMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENCRYPTION INFO CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun EncryptionInfoCard(
    isEncrypted: Boolean,
    isCombatMode: Boolean,
    modeTheme: ModeColorScheme
) {
    ProfileSectionCard(
        title = "SECURITY",
        icon = Icons.Outlined.Security,
        isCombatMode = isCombatMode,
        modeTheme = modeTheme
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isEncrypted) modeTheme.success.copy(alpha = 0.15f) else modeTheme.error.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isEncrypted) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = null,
                    tint = if (isEncrypted) modeTheme.success else modeTheme.error,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column {
                Text(
                    text = if (isEncrypted) "End-to-End Encrypted" else "Not Encrypted",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isEncrypted) modeTheme.success else modeTheme.error
                )
                Text(
                    text = if (isEncrypted) "AES-256 encryption with verified key exchange" else "Messages are not encrypted",
                    fontSize = 11.sp,
                    color = modeTheme.textMuted
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// FRIEND STATS CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun FriendStatsCard(
    node: UnifiedNodeData,
    isCombatMode: Boolean,
    modeTheme: ModeColorScheme
) {
    ProfileSectionCard(
        title = "SHARED ACTIVITY",
        icon = Icons.Outlined.Analytics,
        isCombatMode = isCombatMode,
        modeTheme = modeTheme
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatColumn(
                value = node.messagesExchanged.toString(),
                label = "Messages",
                icon = Icons.Outlined.Chat,
                modeTheme = modeTheme
            )
            StatColumn(
                value = node.filesShared.toString(),
                label = "Files",
                icon = Icons.Outlined.Folder,
                modeTheme = modeTheme
            )
            StatColumn(
                value = node.friendSince?.let { formatFriendSince(it) } ?: "N/A",
                label = "Friends",
                icon = Icons.Outlined.Groups,
                modeTheme = modeTheme
            )
        }
    }
}

@Composable
private fun StatColumn(
    value: String,
    label: String,
    icon: ImageVector,
    modeTheme: ModeColorScheme
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = modeTheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = modeTheme.textMuted
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ACTIONS CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ActionsCard(
    node: UnifiedNodeData,
    sections: ProfileSections,
    isLoading: Boolean,
    isCombatMode: Boolean,
    onAction: (NodeCardAction) -> Unit,
    onShowConfirmDialog: (ConfirmableAction) -> Unit,
    modeTheme: ModeColorScheme
) {
    ProfileSectionCard(
        title = "ACTIONS",
        icon = Icons.Outlined.TouchApp,
        isCombatMode = isCombatMode,
        modeTheme = modeTheme
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Primary actions
            if (sections.showAddFriend) {
                NodeActionButton(
                    text = "ADD FRIEND",
                    icon = Icons.Outlined.PersonAdd,
                    onClick = { onAction(NodeCardAction.SendFriendRequest(node)) },
                    isPrimary = true,
                    isEnabled = !isLoading,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (sections.showAcceptReject) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NodeActionButton(
                        text = "REJECT",
                        icon = Icons.Outlined.Close,
                        onClick = { onAction(NodeCardAction.RejectRequest(node)) },
                        isPrimary = false,
                        isDanger = true,
                        isEnabled = !isLoading,
                        isCombatMode = isCombatMode,
                        modeTheme = modeTheme,
                        modifier = Modifier.weight(1f)
                    )
                    NodeActionButton(
                        text = "ACCEPT",
                        icon = Icons.Outlined.Check,
                        onClick = { onAction(NodeCardAction.AcceptRequest(node)) },
                        isPrimary = true,
                        isEnabled = !isLoading,
                        isCombatMode = isCombatMode,
                        modeTheme = modeTheme,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (sections.showMessageButton) {
                NodeActionButton(
                    text = "SEND MESSAGE",
                    icon = Icons.Outlined.Chat,
                    onClick = { onAction(NodeCardAction.Message(node)) },
                    isPrimary = true,
                    isEnabled = !isLoading,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (sections.showCancelRequest) {
                NodeActionButton(
                    text = "CANCEL REQUEST",
                    icon = Icons.Outlined.Cancel,
                    onClick = { onAction(NodeCardAction.CancelRequest(node)) },
                    isPrimary = false,
                    isEnabled = !isLoading,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (sections.showUnblockButton) {
                NodeActionButton(
                    text = "UNBLOCK USER",
                    icon = Icons.Outlined.RemoveCircleOutline,
                    onClick = { onShowConfirmDialog(ConfirmableAction.UnblockUser) },
                    isPrimary = true,
                    isEnabled = !isLoading,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Divider before danger zone
            if (sections.showRemoveFriend || sections.showBlockButton) {
                Divider(
                    color = modeTheme.textMuted.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }

            // Danger zone actions
            if (sections.showRemoveFriend) {
                NodeActionButton(
                    text = "REMOVE FRIEND",
                    icon = Icons.Outlined.PersonRemove,
                    onClick = { onShowConfirmDialog(ConfirmableAction.RemoveFriend) },
                    isPrimary = false,
                    isDanger = true,
                    isEnabled = !isLoading,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (sections.showBlockButton) {
                NodeActionButton(
                    text = "BLOCK USER",
                    icon = Icons.Outlined.Block,
                    onClick = { onShowConfirmDialog(ConfirmableAction.BlockUser) },
                    isPrimary = false,
                    isDanger = true,
                    isEnabled = !isLoading,
                    isCombatMode = isCombatMode,
                    modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// HELPER COMPOSABLES
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ProfileSectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    modeTheme: ModeColorScheme,
    borderColor: Color = modeTheme.primary.copy(alpha = 0.2f),
    isCombatMode: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardBackground = if (isCombatMode) Color(0xFF1A0F0F) else AppColors.CardBackground

    Card(
        modifier = modifier
            .fillMaxWidth()
            .shadow(2.dp, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBackground),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            if (title != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isCombatMode) AppColors.CombatOrange else modeTheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = title,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCombatMode) AppColors.CombatOrange else modeTheme.primary,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
            content()
        }
    }
}

@Composable
private fun ProfileInfoRow(
    icon: ImageVector,
    label: String,
    modeTheme: ModeColorScheme,
    value: String? = null,
    content: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = modeTheme.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 13.sp,
                color = modeTheme.textSecondary
            )
        }

        if (value != null) {
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }

        content?.invoke()
    }
}

@Composable
private fun LoadingState(
    isCombatMode: Boolean,
    modeTheme: ModeColorScheme
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            color = if (isCombatMode) AppColors.CombatOrange else modeTheme.primary
        )
    }
}

@Composable
private fun ErrorState(
    error: String,
    onRetry: () -> Unit,
    modeTheme: ModeColorScheme
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Error,
            contentDescription = null,
            tint = modeTheme.error,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = error,
            color = modeTheme.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) {
            Text("Retry")
        }
    }
}

@Composable
private fun ConfirmationDialog(
    action: ConfirmableAction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modeTheme: ModeColorScheme
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = action.title,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(text = action.message)
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (action.isDanger) modeTheme.error else modeTheme.primary
                )
            ) {
                Text(action.confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        containerColor = AppColors.CardBackground
    )
}