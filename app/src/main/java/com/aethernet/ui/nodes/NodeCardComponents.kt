package com.aethernet.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.AppColors
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import com.aethernet.CyberShape
import com.aethernet.combat.CombatMode
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import com.aethernet.core.TransportType

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NODE CARD SUB-COMPONENTS
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Reusable UI components for node cards throughout the application.
 * All components respect DeviceCapabilitiesManager for performance optimization.
 */

// ═══════════════════════════════════════════════════════════════════════════════
// NODE AVATAR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NodeAvatar(
    deviceType: NodeDeviceType,
    isOnline: Boolean,
    relationship: NodeRelationship,
    avatar: String? = null,
    size: Dp = 48.dp,
    showRelationshipBadge: Boolean = true,
    combatMode: CombatMode = CombatMode.NORMAL,
    modeTheme: ModeColorScheme = CombatTheme.forMode(combatMode),
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    modifier: Modifier = Modifier
) {
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val statusColor = when {
        isSpecialMode && isOnline -> modeTheme.primary
        isOnline -> modeTheme.success
        else -> modeTheme.textMuted
    }

    val borderColor = when (relationship) {
        NodeRelationship.FRIEND -> modeTheme.success
        NodeRelationship.PENDING_INCOMING -> modeTheme.info
        NodeRelationship.PENDING_OUTGOING -> modeTheme.warning
        NodeRelationship.BLOCKED -> modeTheme.error
        NodeRelationship.STRANGER -> modeTheme.textSecondary
    }

    Box(modifier = modifier) {
        // Main avatar circle
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    if (isSpecialMode)
                        modeTheme.cardBackground
                    else
                        borderColor.copy(alpha = 0.15f)
                )
                .border(
                    width = 2.dp,
                    color = borderColor.copy(alpha = 0.6f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (avatar != null) {
                Text(
                    text = avatar,
                    fontSize = (size.value * 0.45f).sp
                )
            } else {
                Icon(
                    imageVector = deviceType.toIcon(),
                    contentDescription = null,
                    tint = borderColor,
                    modifier = Modifier.size(size * 0.5f)
                )
            }
        }

        // Online status indicator
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(size * 0.28f)
                .offset(x = 2.dp, y = 2.dp)
                .background(statusColor, CircleShape)
                .border(2.dp, AppColors.BackgroundDark, CircleShape)
        )

        // Relationship badge (top-end)
        if (showRelationshipBadge && relationship != NodeRelationship.STRANGER) {
            RelationshipBadge(
                relationship = relationship,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp),
                modeTheme = modeTheme
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// RELATIONSHIP BADGE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun RelationshipBadge(
    relationship: NodeRelationship,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    modeTheme: ModeColorScheme) {
    val (icon, color) = when (relationship) {
        NodeRelationship.FRIEND -> Icons.Outlined.Star to modeTheme.success
        NodeRelationship.PENDING_INCOMING -> Icons.Outlined.PersonAdd to modeTheme.info
        NodeRelationship.PENDING_OUTGOING -> Icons.Outlined.Schedule to modeTheme.warning
        NodeRelationship.BLOCKED -> Icons.Outlined.Block to modeTheme.error
        NodeRelationship.STRANGER -> return // No badge for strangers
    }

    Box(
        modifier = modifier
            .size(size)
            .background(color, CircleShape)
            .border(1.5.dp, AppColors.BackgroundDark, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = relationship.getDisplayName(),
            tint = Color.White,
            modifier = Modifier.size(size * 0.6f)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// TRANSPORT BADGE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun TransportBadge(
    transportType: TransportType?,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
    isCombatMode: Boolean = false,
    modeTheme: ModeColorScheme = CombatTheme.normalTheme
) {
    if (transportType == null) return

    val (icon, color, label) = getTransportInfo(transportType, modeTheme)
    val displayColor = if (isCombatMode) AppColors.CombatOrange else color

    Row(
        modifier = modifier
            .background(
                color = displayColor.copy(alpha = 0.12f),
                shape = RoundedCornerShape(6.dp)
            )
            .border(
                width = 1.dp,
                color = displayColor.copy(alpha = 0.25f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = displayColor,
            modifier = Modifier.size(14.dp)
        )
        if (showLabel) {
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                color = displayColor,
                letterSpacing = 0.3.sp
            )
        }
    }
}

private fun getTransportInfo(type: TransportType,
                             modeTheme: ModeColorScheme): Triple<ImageVector, Color, String> = when (type) {
    TransportType.WIFI_DIRECT -> Triple(Icons.Outlined.Wifi, Color(0xFF00B8D4), "WiFi")
    TransportType.WIFI_AWARE -> Triple(Icons.Outlined.Sensors, Color(0xFF00B8D4), "AWARE")
    TransportType.BLUETOOTH_LE -> Triple(Icons.Outlined.Bluetooth, Color(0xFF7AA8E8), "BLE")
    TransportType.BLUETOOTH_CLASSIC -> Triple(Icons.Outlined.Bluetooth, Color(0xFF2196F3), "BT")
    TransportType.NEARBY_CONNECTIONS -> Triple(Icons.Outlined.NearMe, Color(0xFFA890E8), "NEARBY")
    TransportType.NFC -> Triple(Icons.Outlined.Nfc, Color(0xFFFF9800), "NFC")
    TransportType.HOTSPOT -> Triple(Icons.Outlined.WifiTethering, Color(0xFF4CAF50), "HOTSPOT")
    TransportType.TCP_IP -> Triple(Icons.Outlined.SettingsEthernet, Color(0xFF9E9E9E), "TCP")
    TransportType.UDP -> Triple(Icons.Outlined.Speed, Color(0xFF9E9E9E), "UDP")
    TransportType.WEBSOCKET -> Triple(Icons.Outlined.Cloud, Color(0xFF9E9E9E), "WS")
    TransportType.QUIC -> Triple(Icons.Outlined.Bolt, Color(0xFFFFEB3B), "QUIC")
    TransportType.INTERNET -> Triple(Icons.Outlined.Public, Color(0xFF4CAF50), "NET")
    TransportType.CELLULAR -> Triple(Icons.Outlined.SignalCellularAlt, Color(0xFF9C27B0), "LTE")
}

// ═══════════════════════════════════════════════════════════════════════════════
// AI SCORE BADGE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun AiScoreBadge(
    score: Float,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    isCombatMode: Boolean = false,
    modeTheme: ModeColorScheme) {
    val scorePercent = (score * 100).toInt()
    val color = when {
        isCombatMode -> AppColors.CombatOrange
        score >= 0.8f -> modeTheme.success
        score >= 0.6f -> modeTheme.primary
        score >= 0.4f -> modeTheme.warning
        else -> modeTheme.error
    }

    Row(
        modifier = modifier
            .background(
                color = color.copy(alpha = 0.12f),
                shape = RoundedCornerShape(6.dp)
            )
            .border(
                width = 1.dp,
                color = color.copy(alpha = 0.25f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (!compact) {
            Icon(
                imageVector = Icons.Outlined.Psychology,
                contentDescription = "AI Score",
                tint = color,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = if (compact) "$scorePercent" else "$scorePercent%",
            fontSize = if (compact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SIGNAL STRENGTH BARS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun SignalStrengthBars(
    strength: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 4,
    isCombatMode: Boolean = false,
    modeTheme: ModeColorScheme) {
    val activeColor = when {
        isCombatMode -> AppColors.CombatOrange
        strength >= 0.75f -> modeTheme.success
        strength >= 0.5f -> modeTheme.primary
        strength >= 0.25f -> modeTheme.warning
        else -> modeTheme.error
    }

    val activeBars = (strength * barCount).toInt().coerceIn(0, barCount)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        repeat(barCount) { index ->
            val isActive = index < activeBars
            val height = (8 + (index * 4)).dp

            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(height)
                    .background(
                        color = if (isActive) activeColor else modeTheme.textMuted.copy(alpha = 0.3f),
                        shape = RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ONLINE STATUS INDICATOR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun OnlineStatusIndicator(
    isOnline: Boolean,
    lastSeenAt: Long,
    modifier: Modifier = Modifier,
    showText: Boolean = true,
    isCombatMode: Boolean = false,
    deviceProfile: DeviceCapabilitiesManager.DeviceProfile,
    modeTheme: ModeColorScheme) {
    val statusColor = when {
        isCombatMode && isOnline -> AppColors.CombatOrange
        isOnline -> modeTheme.success
        else -> modeTheme.textMuted
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Pulsing dot for online
        if (isOnline && deviceProfile.supportsComplexAnimations) {
            PulsingDot(color = statusColor, modeTheme = modeTheme)
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(statusColor, CircleShape)
            )
        }

        if (showText) {
            Text(
                text = if (isOnline) "Online" else formatLastSeen(lastSeenAt),
                fontSize = 11.sp,
                color = statusColor,
                fontWeight = if (isOnline) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

@Composable
fun PulsingDot(color: Color,
               modifier: Modifier = Modifier,
               modeTheme: ModeColorScheme,
               size: Dp = 8.dp) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulsingDot")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Box(
        modifier = modifier.size(size * scale),
        contentAlignment = Alignment.Center
    ) {
        // Outer glow
        Box(
            modifier = Modifier
                .size(size * 1.5f)
                .background(color.copy(alpha = 0.3f), CircleShape)
        )
        // Inner dot
        Box(
            modifier = Modifier
                .size(size)
                .background(color, CircleShape)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENCRYPTION INDICATOR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun EncryptionIndicator(
    isEncrypted: Boolean,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
    modeTheme: ModeColorScheme) {
    val color = if (isEncrypted) modeTheme.success else modeTheme.error

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isEncrypted) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
            contentDescription = if (isEncrypted) "Encrypted" else "Not Encrypted",
            tint = color,
            modifier = Modifier.size(12.dp)
        )
        if (showLabel) {
            Text(
                text = if (isEncrypted) "E2E" else "OPEN",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = color,
                letterSpacing = 0.5.sp
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// BATTERY INDICATOR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun BatteryIndicator(level: Int,
                     modifier: Modifier = Modifier,
                     modeTheme: ModeColorScheme,
                     showText: Boolean = true) {
    val color = getBatteryColor(level, modeTheme)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = when {
                level >= 90 -> Icons.Outlined.BatteryFull
                level >= 60 -> Icons.Outlined.Battery5Bar
                level >= 30 -> Icons.Outlined.Battery3Bar
                level >= 10 -> Icons.Outlined.Battery1Bar
                else -> Icons.Outlined.BatteryAlert
            },
            contentDescription = "Battery $level%",
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        if (showText) {
            Text(
                text = "$level%",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

fun getBatteryColor(level: Int,
                    modeTheme: ModeColorScheme): Color = when {
    level >= 60 -> modeTheme.success
    level >= 30 -> modeTheme.warning
    level >= 15 -> AppColors.CombatOrange
    else -> modeTheme.error
}

// ═══════════════════════════════════════════════════════════════════════════════
// LATENCY INDICATOR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun LatencyIndicator(
    latencyMs: Int,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    val color = when {
        latencyMs < 50 -> modeTheme.success
        latencyMs < 150 -> modeTheme.warning
        latencyMs < 300 -> AppColors.CombatOrange
        else -> modeTheme.error
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Speed,
            contentDescription = "Latency",
            tint = color,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = "${latencyMs}ms",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ACTION BUTTONS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NodeActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = true,
    isDanger: Boolean = false,
    isEnabled: Boolean = true,
    isLoading: Boolean = false,
    isCombatMode: Boolean = false,
    modeTheme: ModeColorScheme
) {
    val backgroundColor = when {
        !isEnabled || isLoading -> modeTheme.textMuted.copy(alpha = 0.1f)
        isDanger -> modeTheme.error.copy(alpha = 0.15f)
        isCombatMode && isPrimary -> AppColors.CombatOrange.copy(alpha = 0.2f)
        isPrimary -> modeTheme.primary.copy(alpha = 0.15f)
        else -> modeTheme.textSecondary.copy(alpha = 0.1f)
    }

    val contentColor = when {
        !isEnabled || isLoading -> modeTheme.textMuted
        isDanger -> modeTheme.error
        isCombatMode && isPrimary -> AppColors.CombatOrange
        isPrimary -> modeTheme.primary
        else -> modeTheme.textSecondary
    }

    val borderColor = when {
        !isEnabled || isLoading -> Color.Transparent
        isDanger -> modeTheme.error.copy(alpha = 0.4f)
        isCombatMode && isPrimary -> AppColors.CombatOrange.copy(alpha = 0.4f)
        isPrimary -> modeTheme.primary.copy(alpha = 0.3f)
        else -> modeTheme.textSecondary.copy(alpha = 0.2f)
    }

    Button(
        onClick = onClick,
        enabled = isEnabled && !isLoading,
        modifier = modifier.height(36.dp),
        shape = CyberShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = backgroundColor,
            contentColor = contentColor,
            disabledContainerColor = backgroundColor,
            disabledContentColor = contentColor
        ),
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "SENDING...",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// RELATIONSHIP STATUS CHIP
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun RelationshipStatusChip(
    relationship: NodeRelationship,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme) {
    val color = relationship.getColor()

    Box(
        modifier = modifier
            .background(
                color = color.copy(alpha = 0.12f),
                shape = RoundedCornerShape(4.dp)
            )
            .border(
                width = 1.dp,
                color = color.copy(alpha = 0.25f),
                shape = RoundedCornerShape(4.dp)
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = relationship.getDisplayName(),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            letterSpacing = 0.5.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// NODE ID DISPLAY
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NodeIdDisplay(
    nodeId: String,
    modifier: Modifier = Modifier,
    maxLength: Int = 12,
    modeTheme: ModeColorScheme) {
    val displayId = if (nodeId.length > maxLength) {
        "${nodeId.take(maxLength / 2)}...${nodeId.takeLast(maxLength / 2)}"
    } else nodeId

    Text(
        text = displayId,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        color = modeTheme.textMuted,
        modifier = modifier
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
// HELPER FUNCTIONS
// ═══════════════════════════════════════════════════════════════════════════════

fun NodeDeviceType.toIcon(): ImageVector = when (this) {
    NodeDeviceType.PHONE -> Icons.Outlined.PhoneAndroid
    NodeDeviceType.TABLET -> Icons.Outlined.TabletAndroid
    NodeDeviceType.LAPTOP -> Icons.Outlined.Laptop
    NodeDeviceType.WATCH -> Icons.Outlined.Watch
    NodeDeviceType.RELAY -> Icons.Outlined.Router
    NodeDeviceType.GATEWAY -> Icons.Outlined.Hub
    NodeDeviceType.UNKNOWN -> Icons.Outlined.Devices
}

fun formatLastSeen(timestamp: Long): String {
    val diff = (System.currentTimeMillis() - timestamp) / 1000
    return when {
        diff < 60 -> "Just now"
        diff < 3600 -> "${diff / 60}m ago"
        diff < 86400 -> "${diff / 3600}h ago"
        diff < 604800 -> "${diff / 86400}d ago"
        else -> "${diff / 604800}w ago"
    }
}

fun formatFriendSince(timestamp: Long): String {
    val diff = (System.currentTimeMillis() - timestamp) / 1000
    return when {
        diff < 86400 -> "Today"
        diff < 604800 -> "${diff / 86400} days"
        diff < 2592000 -> "${diff / 604800} weeks"
        diff < 31536000 -> "${diff / 2592000} months"
        else -> "${diff / 31536000} years"
    }
}