package com.aethernet.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.*
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import com.aethernet.core.TransportType
import com.aethernet.ui.home.MeshNetworkState
import com.aethernet.ui.home.MeshNode


@Composable
fun PartitionWarningBanner(
    partitionState: PartitionWarningState,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (!partitionState.isPartitioned) return

    val modeTheme = CombatTheme.forMode(meshState.networkMode)

    val pulseAnim = rememberInfiniteTransition(label = "partitionPulse")
    val pulseAlpha by pulseAnim.animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (capabilities.supportsComplexAnimations) pulseAlpha else 1f),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF7F1D1D).copy(alpha = 0.9f)
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.enableShadows) 8.dp else 0.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    2.dp,
                    Brush.horizontalGradient(
                        listOf(modeTheme.error, modeTheme.primary)
                    ),
                    RoundedCornerShape(16.dp)
                )
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Warning icon with glow
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(modeTheme.error.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = "Partition Warning",
                    tint = modeTheme.error,
                    modifier = Modifier.size(28.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "MESH PARTITION DETECTED",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = modeTheme.error,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "${partitionState.unreachableNodes} node${if (partitionState.unreachableNodes != 1) "s" else ""} unreachable • ${partitionState.partitionCount} partition${if (partitionState.partitionCount != 1) "s" else ""}",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss",
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}


@Composable
fun QueueIndicatorChip(
    queueStatus: QueueStatus,
    meshState: MeshNetworkState,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    val backgroundColor = if (meshState.isCombatMode) {
        AppColors.CombatOrange.copy(alpha = 0.12f)
    } else if (queueStatus.hasQueuedMessages) {
        modeTheme.warning.copy(alpha = 0.12f)
    } else {
        modeTheme.primary.copy(alpha = 0.12f)
    }

    val borderColor = if (meshState.isCombatMode) {
        AppColors.CombatOrange
    } else if (queueStatus.hasQueuedMessages) {
        modeTheme.warning
    } else {
        modeTheme.primary
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (queueStatus.hasQueuedMessages) Icons.Outlined.Schedule else Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = borderColor,
            modifier = Modifier.size(14.dp)
        )

        Spacer(modifier = Modifier.width(5.dp))

        Text(
            text = if (queueStatus.pendingMessages > 0) "${queueStatus.pendingMessages}Q" else "CLEAR",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = borderColor,
            letterSpacing = 0.3.sp
        )
    }
}


@Composable
fun PowerDrainIndicator(
    powerStatus: PowerStatus,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    val drainColor = when (powerStatus.estimatedDrain) {
        com.aethernet.PowerDrainLevel.EXTREME -> modeTheme.error
        com.aethernet.PowerDrainLevel.HIGH -> AppColors.CombatOrange
        com.aethernet.PowerDrainLevel.MODERATE -> modeTheme.warning
        com.aethernet.PowerDrainLevel.LOW -> modeTheme.success
        com.aethernet.PowerDrainLevel.MINIMAL -> modeTheme.textMuted
    }

    val drainText = when (powerStatus.estimatedDrain) {
        com.aethernet.PowerDrainLevel.EXTREME -> "MAX"
        com.aethernet.PowerDrainLevel.HIGH -> "HIGH"
        com.aethernet.PowerDrainLevel.MODERATE -> "MED"
        com.aethernet.PowerDrainLevel.LOW -> "LOW"
        com.aethernet.PowerDrainLevel.MINIMAL -> "MIN"
    }

    val drainIcon = when (powerStatus.estimatedDrain) {
        com.aethernet.PowerDrainLevel.EXTREME,
        com.aethernet.PowerDrainLevel.HIGH -> Icons.Filled.BatteryAlert
        com.aethernet.PowerDrainLevel.MODERATE -> Icons.Filled.Battery4Bar
        com.aethernet.PowerDrainLevel.LOW,
        com.aethernet.PowerDrainLevel.MINIMAL -> Icons.Filled.BatteryFull
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(drainColor.copy(alpha = 0.12f))
            .border(1.dp, drainColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = drainIcon,
            contentDescription = null,
            tint = drainColor,
            modifier = Modifier.size(14.dp)
        )

        Spacer(modifier = Modifier.width(5.dp))

        Text(
            text = drainText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = drainColor,
            letterSpacing = 0.3.sp
        )
    }
}

@Composable
fun EncryptionStatusBadge(
    encryptionStatus: EncryptionStatus,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    val isSecure = encryptionStatus.allEncrypted

    val glowAnim = rememberInfiniteTransition(label = "encryptGlow")
    val glowAlpha by glowAnim.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    val statusColor = if (isSecure) modeTheme.success else modeTheme.error
    val statusIcon = if (isSecure) Icons.Filled.Lock else Icons.Filled.LockOpen
    val statusText = if (isSecure) "AES-256" else "PARTIAL"

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(statusColor.copy(alpha = 0.12f))
            .border(
                1.dp,
                statusColor.copy(alpha = if (capabilities.supportsComplexAnimations) glowAlpha * 0.4f else 0.3f),
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = statusIcon,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(14.dp)
        )

        Spacer(modifier = Modifier.width(5.dp))

        Text(
            text = statusText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = statusColor,
            letterSpacing = 0.3.sp
        )
    }
}


@Composable
fun FriendFilterToggle(
    showFriendsOnly: Boolean,
    onToggle: () -> Unit,
    meshState: MeshNetworkState,
    modifier: Modifier = Modifier
) {
    val modeTheme = CombatTheme.forMode(meshState.networkMode)

    val backgroundColor = if (showFriendsOnly) {
        if (meshState.isCombatMode) AppColors.CombatOrange else modeTheme.primary
    } else {
        modeTheme.textMuted
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { onToggle() }
            .background(backgroundColor.copy(alpha = 0.2f))
            .border(1.dp, backgroundColor.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (showFriendsOnly) Icons.Filled.People else Icons.Outlined.PeopleOutline,
            contentDescription = null,
            tint = backgroundColor,
            modifier = Modifier.size(18.dp)
        )

        Text(
            text = if (showFriendsOnly) "Friends Only" else "All Nodes",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = backgroundColor
        )
    }
}


@Composable
fun AiReliabilityBadge(
    score: Float,
    meshState: MeshNetworkState,
    compact: Boolean = true,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    val reliabilityColor = when {
        score >= 0.8f -> modeTheme.success
        score >= 0.6f -> modeTheme.primary
        score >= 0.4f -> modeTheme.warning
        else -> modeTheme.error
    }

    val reliabilityText = when {
        score >= 0.8f -> "HIGH"
        score >= 0.6f -> "GOOD"
        score >= 0.4f -> "FAIR"
        else -> "LOW"
    }

    if (compact) {
        // Compact version for node cards
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(6.dp))
                .background(reliabilityColor.copy(alpha = 0.2f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Psychology,
                contentDescription = "AI Score",
                tint = reliabilityColor,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "${(score * 100).toInt()}%",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = reliabilityColor
            )
        }
    } else {
        // Full version
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(reliabilityColor.copy(alpha = 0.15f))
                .border(1.dp, reliabilityColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Psychology,
                contentDescription = "AI Score",
                tint = reliabilityColor,
                modifier = Modifier.size(16.dp)
            )
            Column {
                Text(
                    text = "AI SCORE",
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = modeTheme.textMuted,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = "$reliabilityText (${(score * 100).toInt()}%)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = reliabilityColor
                )
            }
        }
    }
}


@Composable
fun TransportStatusChips(
    activeTransports: Set<TransportType>,
    meshState: MeshNetworkState,
    modifier: Modifier = Modifier
    ,
    modeTheme: ModeColorScheme) {
    // All 5 transport types with their display info
    val allTransports = listOf(
        Triple(TransportType.BLUETOOTH_LE, "BLE", Icons.Outlined.Bluetooth),
        Triple(TransportType.BLUETOOTH_CLASSIC, "BT", Icons.Filled.Bluetooth),
        Triple(TransportType.WIFI_DIRECT, "WiFi", Icons.Outlined.Wifi),
        Triple(TransportType.WIFI_AWARE, "Aware", Icons.Outlined.Sensors),
        Triple(TransportType.NEARBY_CONNECTIONS, "Nearby", Icons.Outlined.NearMe)
    )

    // Container with subtle background for cohesion
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0E12).copy(alpha = 0.6f))
            .border(
                1.dp,
                if (meshState.isCombatMode) AppColors.CombatOrange.copy(alpha = 0.2f)
                else modeTheme.primary.copy(alpha = 0.15f),
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            allTransports.forEach { (type, label, icon) ->
                TransportChip(
                    type = type,
                    isActive = activeTransports.contains(type),
                    label = label,
                    icon = icon,
                    meshState = meshState,
                    modeTheme = modeTheme
                )
            }
        }
    }
}

@Composable
private fun TransportChip(
    type: TransportType,
    isActive: Boolean,
    label: String,
    icon: ImageVector,
    meshState: MeshNetworkState,
    modeTheme: ModeColorScheme) {
    val activeColor = if (meshState.isCombatMode) {
        AppColors.CombatOrange
    } else {
        modeTheme.success
    }

    val chipColor = if (isActive) activeColor else modeTheme.textMuted.copy(alpha = 0.5f)

    // Pulsing animation for active transports
    val infiniteTransition = rememberInfiniteTransition(label = "transport_$label")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_$label"
    )

    val effectiveAlpha = if (isActive) pulseAlpha else 1f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Icon container with glow effect when active
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isActive) chipColor.copy(alpha = 0.2f * effectiveAlpha)
                    else Color(0xFF1A1F25).copy(alpha = 0.5f)
                )
                .then(
                    if (isActive) Modifier.border(
                        1.dp,
                        chipColor.copy(alpha = 0.5f * effectiveAlpha),
                        RoundedCornerShape(10.dp)
                    ) else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = chipColor.copy(alpha = if (isActive) effectiveAlpha else 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }

        // Label
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
            color = chipColor.copy(alpha = if (isActive) effectiveAlpha else 0.5f),
            letterSpacing = 0.3.sp
        )

        // Active indicator dot
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(
                    if (isActive) chipColor.copy(alpha = effectiveAlpha)
                    else Color.Transparent
                )
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// FRIEND INDICATOR BADGE (For Node Cards)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun FriendBadge(
    isFriend: Boolean,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    if (!isFriend) return

    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(modeTheme.primary.copy(alpha = 0.2f))
            .border(1.dp, modeTheme.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Person,
            contentDescription = "Friend",
            tint = modeTheme.primary,
            modifier = Modifier.size(12.dp)
        )
    }
}


@Composable
fun EncryptedIndicator(
    isEncrypted: Boolean,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    val color = if (isEncrypted) modeTheme.success else modeTheme.error.copy(alpha = 0.5f)

    Icon(
        imageVector = if (isEncrypted) Icons.Filled.Lock else Icons.Outlined.LockOpen,
        contentDescription = if (isEncrypted) "Encrypted" else "Not encrypted",
        tint = color,
        modifier = modifier.size(14.dp)
    )
}


@Composable
fun StatusIndicatorsRow(
    queueStatus: QueueStatus,
    powerStatus: PowerStatus,
    encryptionStatus: EncryptionStatus,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    modifier: Modifier = Modifier
    ,
    modeTheme: ModeColorScheme) {
    // Only show full row when mesh is active - otherwise looks broken with 1 item
    if (!meshState.isActive) return

    // Container with subtle styling for cohesion
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0E12).copy(alpha = 0.4f))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Encryption status
            EncryptionStatusBadge(
                encryptionStatus = encryptionStatus,
                meshState = meshState,
                capabilities = capabilities,
                modeTheme = modeTheme
            )

            // Subtle divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(modeTheme.textMuted.copy(alpha = 0.2f))
            )

            // Power drain indicator
            PowerDrainIndicator(
                powerStatus = powerStatus,
                meshState = meshState,
                capabilities = capabilities,
                modeTheme = modeTheme
            )

            // Subtle divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(modeTheme.textMuted.copy(alpha = 0.2f))
            )

            // Queue indicator
            QueueIndicatorChip(
                queueStatus = queueStatus,
                meshState = meshState,
                modeTheme = modeTheme
            )
        }
    }
}


@Composable
fun EnhancedNodeCard(
    node: MeshNode,
    meshState: MeshNetworkState,
    capabilities: DeviceCapabilities,
    onClick: (MeshNode) -> Unit
) {
    val modeTheme = CombatTheme.forMode(meshState.networkMode)

    val statusColor = when (node.status) {
        NodeStatus.ONLINE -> modeTheme.success
        NodeStatus.IDLE -> modeTheme.warning
        NodeStatus.CRITICAL -> modeTheme.error
        NodeStatus.OFFLINE -> modeTheme.textMuted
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
                        modeTheme.error.copy(alpha = 0.5f)
                    else if (node.isFriend)
                        modeTheme.primary.copy(alpha = 0.3f)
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
                // Avatar with status and friend badge
                Box {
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

                    // Friend badge overlay
                    if (node.isFriend) {
                        FriendBadge(
                            isFriend = true,
                            modeTheme = modeTheme,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 4.dp, y = (-4).dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = node.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )

                        // Encryption indicator
                        EncryptedIndicator(isEncrypted = node.isEncrypted, modeTheme = modeTheme)
                    }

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
                            Text("•", fontSize = 11.sp, color = modeTheme.textMuted)
                            Text(
                                text = "${node.distance.toInt()}km",
                                fontSize = 11.sp,
                                color = modeTheme.textSecondary
                            )
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Signal strength
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SignalCellularAlt,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = when { node.signalStrength > 0.7f -> modeTheme.success; node.signalStrength > 0.4f -> modeTheme.warning; else -> modeTheme.error }
                    )
                    Text(
                        text = "${(node.signalStrength * 100).toInt()}%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = when { node.signalStrength > 0.7f -> modeTheme.success; node.signalStrength > 0.4f -> modeTheme.warning; else -> modeTheme.error }
                    )
                }

                // AI Reliability Badge
                AiReliabilityBadge(
                    score = node.aiReliabilityScore,
                    meshState = meshState,
                    compact = true,
                    modeTheme = modeTheme
                )

                // Battery if available
                if (node.batteryLevel != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BatteryFull,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = when { node.batteryLevel!! > 50 -> modeTheme.success; node.batteryLevel!! > 20 -> modeTheme.warning; else -> modeTheme.error }
                        )
                        Text(
                            text = "${node.batteryLevel}%",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = when { node.batteryLevel!! > 50 -> modeTheme.success; node.batteryLevel!! > 20 -> modeTheme.warning; else -> modeTheme.error }
                        )
                    }
                }
            }
        }
    }
}