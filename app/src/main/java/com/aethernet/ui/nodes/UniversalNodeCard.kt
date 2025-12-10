package com.aethernet.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.AppColors
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import com.aethernet.CyberShape
import com.aethernet.combat.CombatMode
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * UNIVERSAL NODE CARD
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * A unified, production-ready card component for displaying any node in the
 * AetherNet+ mesh network. Replaces all previous card implementations:
 *
 * - DiscoveredNodeCard (Discoveryscreen.kt)
 * - DiscoveredNodeCard (MessagingUIPolished.kt)
 * - EnhancedPeerCard (DiscoveryEnhancements.kt)
 * - TrustedFriendCard (Discoveryscreen.kt)
 *
 * Features:
 * - Adapts display based on NodeRelationship (stranger/friend/pending/blocked)
 * - Multiple style variants (compact, standard, expanded, avatar-only)
 * - Combat mode support
 * - DeviceCapabilitiesManager integration for performance optimization
 * - Fully wired to real backend services
 */

// ═══════════════════════════════════════════════════════════════════════════════
// MAIN UNIVERSAL NODE CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun UniversalNodeCard(
    node: UnifiedNodeData,
    onAction: (NodeCardAction) -> Unit,
    modifier: Modifier = Modifier,
    style: NodeCardStyle = NodeCardStyle.STANDARD,
    combatMode: CombatMode = CombatMode.NORMAL,
    showQuickActions: Boolean = true,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile? = null
) {
    val context = LocalContext.current
    val profile = deviceProfile ?: remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    val modeTheme = CombatTheme.forMode(combatMode)

    when (style) {
        NodeCardStyle.COMPACT -> CompactNodeCard(
            node = node,
            onAction = onAction,
            combatMode = combatMode,
            modeTheme = modeTheme,
            showQuickActions = showQuickActions,
            deviceProfile = profile,
            modifier = modifier
        )
        NodeCardStyle.STANDARD -> StandardNodeCard(
            node = node,
            onAction = onAction,
            combatMode = combatMode,
            modeTheme = modeTheme,
            showQuickActions = showQuickActions,
            deviceProfile = profile,
            modifier = modifier
        )
        NodeCardStyle.EXPANDED -> ExpandedNodeCard(
            node = node,
            onAction = onAction,
            combatMode = combatMode,
            modeTheme = modeTheme,
            deviceProfile = profile,
            modifier = modifier
        )
        NodeCardStyle.AVATAR_ONLY -> AvatarOnlyCard(
            node = node,
            onAction = onAction,
            combatMode = combatMode,
            modeTheme = modeTheme,
            deviceProfile = profile,
            modifier = modifier
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// COMPACT CARD (for horizontal scrolling lists - 170dp wide)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun CompactNodeCard(
    node: UnifiedNodeData,
    onAction: (NodeCardAction) -> Unit,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme,
    showQuickActions: Boolean,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    modifier: Modifier = Modifier
) {
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val cardBackground = if (isSpecialMode) {
        modeTheme.cardBackground
    } else {
        AppColors.CardBackground
    }

    val accentColor = when {
        isSpecialMode -> modeTheme.primary
        node.isFriend -> modeTheme.success
        node.isPendingIncoming -> modeTheme.info
        else -> modeTheme.accent
    }

    Card(
        modifier = modifier
            .width(170.dp)
            .shadow(
                elevation = if (deviceProfile.tier >= PerformanceTier.MEDIUM) 4.dp else 1.dp,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onAction(NodeCardAction.TapCard(node)) },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            cardBackground,
                            cardBackground.copy(alpha = 0.95f)
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    color = accentColor.copy(alpha = if (node.isFriend) 0.25f else 0.12f),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(12.dp)
        ) {
            // Top row: Transport + AI Score
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportBadge(
                    transportType = node.transportType,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode),
                    modeTheme = modeTheme
                )
                AiScoreBadge(
                    score = node.aiReliabilityScore,
                    compact = true,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode),
                    modeTheme = modeTheme
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Name + encryption
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = node.displayName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (node.isEncrypted) {
                    EncryptionIndicator(isEncrypted = true, modeTheme = modeTheme)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Signal + Status row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SignalStrengthBars(
                    strength = node.signalStrength,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode),
                    modeTheme = modeTheme
                )
                OnlineStatusIndicator(
                    isOnline = node.isOnline,
                    lastSeenAt = node.lastSeenAt,
                    showText = true,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode),
                    deviceProfile = deviceProfile,
                    modeTheme = modeTheme
                )
            }

            // Relationship badge
            if (node.relationship != NodeRelationship.STRANGER) {
                Spacer(modifier = Modifier.height(8.dp))
                RelationshipStatusChip(relationship = node.relationship, modeTheme = modeTheme)
            }

            // Quick actions
            if (showQuickActions) {
                Spacer(modifier = Modifier.height(10.dp))
                CompactQuickActions(
                    node = node,
                    onAction = onAction,
                    combatMode = combatMode,
                    modeTheme = modeTheme
                )
            }
        }
    }
}

@Composable
private fun CompactQuickActions(
    node: UnifiedNodeData,
    onAction: (NodeCardAction) -> Unit,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme
) {
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val accentColor = if (isSpecialMode) modeTheme.primary else modeTheme.accent

    // Loading state for friend request action
    var isLoading by remember { mutableStateOf(false) }

    // Reset loading when relationship changes (action completed)
    LaunchedEffect(node.relationship) {
        isLoading = false
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when (node.relationship) {
            NodeRelationship.STRANGER -> {
                // Ping button
                OutlinedButton(
                    onClick = { onAction(NodeCardAction.Ping(node)) },
                    modifier = Modifier.weight(1f).height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("PING", fontSize = 10.sp, color = accentColor, fontWeight = FontWeight.Bold)
                }
                // Add Friend button with loading state
                Button(
                    onClick = {
                        isLoading = true
                        onAction(NodeCardAction.SendFriendRequest(node))
                    },
                    modifier = Modifier.weight(1f).height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                    shape = RoundedCornerShape(8.dp),
                    enabled = !isLoading
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Text("ADD", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            NodeRelationship.FRIEND -> {
                // Ping button
                OutlinedButton(
                    onClick = { onAction(NodeCardAction.Ping(node)) },
                    modifier = Modifier.weight(1f).height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, modeTheme.success.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("PING", fontSize = 10.sp, color = modeTheme.success, fontWeight = FontWeight.Bold)
                }
                // Message button
                Button(
                    onClick = { onAction(NodeCardAction.Message(node)) },
                    modifier = Modifier.weight(1f).height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = modeTheme.success),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Outlined.Chat, null, modifier = Modifier.size(14.dp))
                }
            }
            NodeRelationship.PENDING_INCOMING -> {
                // Reject button
                OutlinedButton(
                    onClick = { onAction(NodeCardAction.RejectRequest(node)) },
                    modifier = Modifier.weight(1f).height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, modeTheme.error.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Outlined.Close, null, tint = modeTheme.error, modifier = Modifier.size(14.dp))
                }
                // Accept button
                Button(
                    onClick = { onAction(NodeCardAction.AcceptRequest(node)) },
                    modifier = Modifier.weight(1f).height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = modeTheme.success),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Outlined.Check, null, modifier = Modifier.size(14.dp))
                }
            }
            NodeRelationship.PENDING_OUTGOING -> {
                // Cancel request button
                OutlinedButton(
                    onClick = { onAction(NodeCardAction.CancelRequest(node)) },
                    modifier = Modifier.fillMaxWidth().height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, modeTheme.warning.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("CANCEL", fontSize = 10.sp, color = modeTheme.warning, fontWeight = FontWeight.Bold)
                }
            }
            NodeRelationship.BLOCKED -> {
                // Unblock button
                OutlinedButton(
                    onClick = { onAction(NodeCardAction.Unblock(node)) },
                    modifier = Modifier.fillMaxWidth().height(32.dp),
                    contentPadding = PaddingValues(4.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, modeTheme.textSecondary.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("UNBLOCK", fontSize = 10.sp, color = modeTheme.textSecondary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STANDARD CARD (for vertical lists - full width)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun StandardNodeCard(
    node: UnifiedNodeData,
    onAction: (NodeCardAction) -> Unit,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme,
    showQuickActions: Boolean,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    modifier: Modifier = Modifier
) {
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val cardBackground = if (isSpecialMode) {
        modeTheme.cardBackground
    } else {
        AppColors.CardBackground
    }

    val borderColor = when {
        node.isFriend -> modeTheme.success.copy(alpha = 0.3f)
        node.isPendingIncoming -> modeTheme.info.copy(alpha = 0.3f)
        isSpecialMode -> modeTheme.primary.copy(alpha = 0.2f)
        else -> modeTheme.accent.copy(alpha = 0.12f)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (deviceProfile.tier >= PerformanceTier.MEDIUM) 3.dp else 1.dp,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onAction(NodeCardAction.TapCard(node)) },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            cardBackground,
                            cardBackground.copy(alpha = 0.97f),
                            cardBackground
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar with badges
            NodeAvatar(
                deviceType = node.deviceType,
                isOnline = node.isOnline,
                relationship = node.relationship,
                avatar = node.avatar,
                size = 52.dp,
                showRelationshipBadge = true,
                combatMode = combatMode,
                modeTheme = modeTheme,
                deviceProfile = deviceProfile
            )

            // Middle: Info column
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Name row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = node.displayName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (node.isEncrypted) {
                        EncryptionIndicator(isEncrypted = true, showLabel = true, modeTheme = modeTheme)
                    }
                }

                // Status row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OnlineStatusIndicator(
                        isOnline = node.isOnline,
                        lastSeenAt = node.lastSeenAt,
                        showText = true,
                        isCombatMode = CombatTheme.isSpecialMode(combatMode),
                        deviceProfile = deviceProfile,
                        modeTheme = modeTheme
                    )

                    node.distance?.let { dist ->
                        Text("•", fontSize = 10.sp, color = modeTheme.textMuted)
                        Text(
                            text = dist,
                            fontSize = 11.sp,
                            color = modeTheme.textSecondary
                        )
                    }
                }

                // Transport + Relationship row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TransportBadge(
                        transportType = node.transportType,
                        showLabel = true,
                        isCombatMode = CombatTheme.isSpecialMode(combatMode),
                        modeTheme = modeTheme
                    )
                    if (node.relationship != NodeRelationship.STRANGER) {
                        RelationshipStatusChip(relationship = node.relationship, modeTheme = modeTheme)
                    }
                }
            }

            // Right: Metrics column
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Signal strength
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SignalStrengthBars(
                        strength = node.signalStrength,
                        isCombatMode = CombatTheme.isSpecialMode(combatMode),
                        modeTheme = modeTheme
                    )
                    Text(
                        text = "${(node.signalStrength * 100).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = getSignalColor(node.signalStrength, modeTheme)
                    )
                }

                // AI Score
                AiScoreBadge(
                    score = node.aiReliabilityScore,
                    compact = false,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode),
                    modeTheme = modeTheme
                )

                // Battery if available
                node.batteryLevel?.let { battery ->
                    BatteryIndicator(level = battery, modeTheme = modeTheme)
                }
            }
        }

        // Quick actions row (if enabled)
        if (showQuickActions) {
            StandardQuickActions(
                node = node,
                onAction = onAction,
                combatMode = combatMode,
                modeTheme = modeTheme
            )
        }
    }
}

@Composable
private fun StandardQuickActions(
    node: UnifiedNodeData,
    onAction: (NodeCardAction) -> Unit,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme
) {
    // Loading state for friend request action
    var isLoading by remember { mutableStateOf(false) }

    // Reset loading when relationship changes (action completed)
    LaunchedEffect(node.relationship) {
        isLoading = false
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(modeTheme.background.copy(alpha = 0.5f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (node.relationship) {
            NodeRelationship.STRANGER -> {
                NodeActionButton(
                    text = "PING",
                    icon = Icons.Outlined.Sensors,
                    onClick = { onAction(NodeCardAction.Ping(node)) },
                    isPrimary = false,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.weight(1f)
                )
                NodeActionButton(
                    text = "ADD FRIEND",
                    icon = Icons.Outlined.PersonAdd,
                    onClick = {
                        isLoading = true
                        onAction(NodeCardAction.SendFriendRequest(node))
                    },
                    isPrimary = true,
                    isLoading = isLoading,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.weight(1f)
                )
            }
            NodeRelationship.FRIEND -> {
                NodeActionButton(
                    text = "PING",
                    icon = Icons.Outlined.Sensors,
                    onClick = { onAction(NodeCardAction.Ping(node)) },
                    isPrimary = false,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.weight(1f)
                )
                NodeActionButton(
                    text = "MESSAGE",
                    icon = Icons.Outlined.Chat,
                    onClick = { onAction(NodeCardAction.Message(node)) },
                    isPrimary = true,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.weight(1f)
                )
            }
            NodeRelationship.PENDING_INCOMING -> {
                NodeActionButton(
                    text = "REJECT",
                    icon = Icons.Outlined.Close,
                    onClick = { onAction(NodeCardAction.RejectRequest(node)) },
                    isPrimary = false,
                    isDanger = true,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.weight(1f)
                )
                NodeActionButton(
                    text = "ACCEPT",
                    icon = Icons.Outlined.Check,
                    onClick = { onAction(NodeCardAction.AcceptRequest(node)) },
                    isPrimary = true,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.weight(1f)
                )
            }
            NodeRelationship.PENDING_OUTGOING -> {
                NodeActionButton(
                    text = "CANCEL REQUEST",
                    icon = Icons.Outlined.Cancel,
                    onClick = { onAction(NodeCardAction.CancelRequest(node)) },
                    isPrimary = false,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            NodeRelationship.BLOCKED -> {
                NodeActionButton(
                    text = "UNBLOCK",
                    icon = Icons.Outlined.RemoveCircleOutline,
                    onClick = { onAction(NodeCardAction.Unblock(node)) },
                    isPrimary = false,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode), modeTheme = modeTheme,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// EXPANDED CARD (for detailed view)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun ExpandedNodeCard(
    node: UnifiedNodeData,
    onAction: (NodeCardAction) -> Unit,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    modifier: Modifier = Modifier
) {
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val cardBackground = if (isSpecialMode) modeTheme.cardBackground else AppColors.CardBackground

    Card(
        modifier = modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(16.dp))
            .clickable { onAction(NodeCardAction.TapCard(node)) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Avatar + Name
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NodeAvatar(
                        deviceType = node.deviceType,
                        isOnline = node.isOnline,
                        relationship = node.relationship,
                        avatar = node.avatar,
                        size = 60.dp,
                        showRelationshipBadge = true,
                        combatMode = combatMode,
                        modeTheme = modeTheme,
                        deviceProfile = deviceProfile
                    )

                    Column {
                        Text(
                            text = node.displayName,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = modeTheme.textPrimary
                        )
                        NodeIdDisplay(nodeId = node.nodeId, modeTheme = modeTheme)
                        Spacer(Modifier.height(4.dp))
                        RelationshipStatusChip(relationship = node.relationship, modeTheme = modeTheme)
                    }
                }

                // Encryption status
                if (node.isEncrypted) {
                    EncryptionIndicator(isEncrypted = true, showLabel = true, modeTheme = modeTheme)
                }
            }

            Divider(color = modeTheme.textMuted.copy(alpha = 0.2f))

            // Metrics grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ExpandedMetric(
                    icon = Icons.Outlined.SignalCellularAlt,
                    value = "${(node.signalStrength * 100).toInt()}%",
                    label = "Signal",
                    color = getSignalColor(node.signalStrength, modeTheme),
                    modeTheme = modeTheme
                )
                ExpandedMetric(
                    icon = Icons.Outlined.Psychology,
                    value = "${(node.aiReliabilityScore * 100).toInt()}%",
                    label = "AI Trust",
                    color = if (CombatTheme.isSpecialMode(combatMode)) modeTheme.primary else modeTheme.accent,
                    modeTheme = modeTheme
                )
                node.latencyMs?.let { latency ->
                    ExpandedMetric(
                        icon = Icons.Outlined.Speed,
                        value = "${latency}ms",
                        label = "Latency",
                        color = getLatencyColor(latency, modeTheme),
                        modeTheme = modeTheme
                    )
                }
                node.batteryLevel?.let { battery ->
                    ExpandedMetric(
                        icon = Icons.Outlined.BatteryStd,
                        value = "$battery%",
                        label = "Battery",
                        color = getBatteryColor(battery, modeTheme),
                        modeTheme = modeTheme
                    )
                }
            }

            // Transport + Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportBadge(
                    transportType = node.transportType,
                    showLabel = true,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode),
                    modeTheme = modeTheme
                )
                OnlineStatusIndicator(
                    isOnline = node.isOnline,
                    lastSeenAt = node.lastSeenAt,
                    showText = true,
                    isCombatMode = CombatTheme.isSpecialMode(combatMode),
                    deviceProfile = deviceProfile,
                    modeTheme = modeTheme
                )
            }

            // Friend stats (if friend)
            if (node.isFriend && (node.messagesExchanged > 0 || node.filesShared > 0)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem(
                        value = node.messagesExchanged.toString(),
                        label = "Messages",
                        modeTheme = modeTheme
                    )
                    StatItem(
                        value = node.filesShared.toString(),
                        label = "Files",
                        modeTheme = modeTheme
                    )
                    node.friendSince?.let { since ->
                        StatItem(
                            value = formatFriendSince(since),
                            label = "Friends",
                            modeTheme = modeTheme
                        )
                    }
                }
            }

            // Actions
            StandardQuickActions(
                node = node,
                onAction = onAction,
                combatMode = combatMode,
                modeTheme = modeTheme
            )
        }
    }
}

@Composable
private fun ExpandedMetric(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    color: Color,
    modeTheme: ModeColorScheme
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = modeTheme.textMuted
        )
    }
}

@Composable
private fun StatItem(
    value: String,
    label: String,
    modeTheme: ModeColorScheme
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = modeTheme.accent
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = modeTheme.textMuted
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// AVATAR ONLY CARD (for friend circles in horizontal list)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun AvatarOnlyCard(
    node: UnifiedNodeData,
    onAction: (NodeCardAction) -> Unit,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(80.dp)
            .clickable { onAction(NodeCardAction.TapCard(node)) }
    ) {
        NodeAvatar(
            deviceType = node.deviceType,
            isOnline = node.isOnline,
            relationship = node.relationship,
            avatar = node.avatar,
            size = 56.dp,
            showRelationshipBadge = false,
            combatMode = combatMode,
            modeTheme = modeTheme,
            deviceProfile = deviceProfile
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = node.displayName,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = modeTheme.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = if (node.isOnline) "Online" else formatLastSeen(node.lastSeenAt),
            fontSize = 9.sp,
            color = if (node.isOnline) modeTheme.success else modeTheme.textMuted
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// HELPER FUNCTIONS
// ═══════════════════════════════════════════════════════════════════════════════

private fun getSignalColor(strength: Float, modeTheme: ModeColorScheme): Color = when {
    strength >= 0.75f -> modeTheme.success
    strength >= 0.5f -> modeTheme.info
    strength >= 0.25f -> modeTheme.warning
    else -> modeTheme.error
}

private fun getLatencyColor(latencyMs: Int, modeTheme: ModeColorScheme): Color = when {
    latencyMs < 50 -> modeTheme.success
    latencyMs < 150 -> modeTheme.warning
    latencyMs < 300 -> modeTheme.primary
    else -> modeTheme.error
}