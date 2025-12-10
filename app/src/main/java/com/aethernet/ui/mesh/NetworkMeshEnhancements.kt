package com.aethernet.ui.mesh

import androidx.compose.animation.core.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.*
import com.aethernet.core.TransportType

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NETWORK MESH ENHANCEMENTS
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Enhanced UI components for NetworkMeshScreen:
 * - Transport Labels on connections
 * - Gateway Indicator (crown icon)
 * - AI Reliability Badge on nodes
 * - Ping Button with results
 * - Route Tracing UI
 * - Friend badges on map
 */

// ═══════════════════════════════════════════════════════════════════════════════
// TRANSPORT LABEL (Shows on connection lines)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun TransportLabel(
    transportType: TransportType,
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier
) {
    val (label, color) = getTransportInfo(transportType, meshState.isSpecialMode)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.8f))
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            letterSpacing = 0.5.sp
        )
    }
}

fun getTransportInfo(transport: TransportType, isSpecialMode: Boolean, modeTheme: ModeColorScheme? = null): Pair<String, Color> {
    val baseColor = modeTheme?.primary ?: if (isSpecialMode) AppColors.CombatOrange else AppColors.CyanPrimary
    return when (transport) {
        TransportType.BLUETOOTH_CLASSIC -> "BT" to Color(0xFF2196F3)
        TransportType.BLUETOOTH_LE -> "BLE" to Color(0xFF03A9F4)
        TransportType.WIFI_DIRECT -> "WiFi" to Color(0xFF4CAF50)
        TransportType.WIFI_AWARE -> "Aware" to Color(0xFF8BC34A)
        TransportType.NEARBY_CONNECTIONS -> "Nearby" to Color(0xFFFF9800)
        else -> "?" to baseColor
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// GATEWAY INDICATOR (Crown icon for internet gateways)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun GatewayIndicator(
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    val pulseAnim = rememberInfiniteTransition(label = "gatewayPulse")
    val scale by pulseAnim.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Box(
        modifier = modifier
            .size(20.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(
                if (meshState.isSpecialMode)
                    modeTheme.secondary
                else
                    Color(0xFFFFD700)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Star,
            contentDescription = "Gateway",
            tint = Color.White,
            modifier = Modifier.size(14.dp)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// AI RELIABILITY BADGE (For map nodes)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MapNodeAiBadge(
    score: Float,
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier
) {
    val modeTheme = meshState.modeTheme
    val color = when {
        score >= 0.8f -> modeTheme.success
        score >= 0.6f -> modeTheme.primary
        score >= 0.4f -> modeTheme.warning
        else -> modeTheme.error
    }

    Box(
        modifier = modifier
            .size(16.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.9f))
            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${(score * 100).toInt()}",
            fontSize = 7.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// PING BUTTON & RESULT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun PingButton(
    nodeId: String,
    pingResult: PingResult?,
    onPing: (String) -> Unit,
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier
) {
    val modeTheme = meshState.modeTheme
    val isPinging = pingResult?.status == PingStatus.PINGING

    val buttonColor = when (pingResult?.status) {
        PingStatus.SUCCESS -> modeTheme.success
        PingStatus.TIMEOUT, PingStatus.FAILED -> modeTheme.error
        else -> modeTheme.primary
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(buttonColor.copy(alpha = 0.2f))
            .border(1.dp, buttonColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .clickable(enabled = !isPinging) { onPing(nodeId) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isPinging) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = buttonColor,
                strokeWidth = 2.dp
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.NetworkPing,
                contentDescription = "Ping",
                tint = buttonColor,
                modifier = Modifier.size(16.dp)
            )
        }

        Column {
            Text(
                text = if (isPinging) "PINGING..." else "PING",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = buttonColor
            )

            if (pingResult?.status == PingStatus.SUCCESS) {
                Text(
                    text = "${pingResult.latencyMs}ms",
                    fontSize = 10.sp,
                    color = modeTheme.success
                )
            } else if (pingResult?.status == PingStatus.TIMEOUT) {
                Text(
                    text = "Timeout",
                    fontSize = 10.sp,
                    color = modeTheme.error
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ROUTE TRACING CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun RouteTraceCard(
    isEnabled: Boolean,
    sourceNode: String?,
    targetNode: String?,
    routeTrace: RouteTrace?,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onClear: () -> Unit,
    meshState: NetworkMeshState,
    nodes: List<MeshNodePosition>,
    modifier: Modifier = Modifier
) {
    val modeTheme = meshState.modeTheme
    val accentColor = modeTheme.primary

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isSpecialMode)
                modeTheme.cardBackground.copy(alpha = 0.3f)
            else
                AppColors.CardBackground
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Route,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "ROUTE TRACE",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.sp
                    )
                }

                // Toggle button
                TextButton(
                    onClick = { if (isEnabled) onDisable() else onEnable() }
                ) {
                    Text(
                        text = if (isEnabled) "CANCEL" else "START",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isEnabled) modeTheme.error else accentColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isEnabled) {
                // Instructions or status
                when {
                    sourceNode == null -> {
                        Text(
                            text = "Tap SOURCE node on map",
                            fontSize = 12.sp,
                            color = modeTheme.textSecondary
                        )
                    }
                    targetNode == null -> {
                        val sourceName = nodes.find { it.id == sourceNode }?.name ?: sourceNode
                        Text(
                            text = "Source: $sourceName\nNow tap TARGET node",
                            fontSize = 12.sp,
                            color = modeTheme.textSecondary
                        )
                    }
                    routeTrace != null -> {
                        RouteTraceResult(
                            routeTrace = routeTrace,
                            nodes = nodes,
                            meshState = meshState,
                            onClear = onClear
                        )
                    }
                }
            } else {
                Text(
                    text = "Visualize message path between two nodes",
                    fontSize = 12.sp,
                    color = modeTheme.textMuted
                )
            }
        }
    }
}

@Composable
fun RouteTraceResult(
    routeTrace: RouteTrace,
    nodes: List<MeshNodePosition>,
    meshState: NetworkMeshState,
    onClear: () -> Unit
) {
    val modeTheme = meshState.modeTheme
    val accentColor = modeTheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (routeTrace.status) {
            RouteTraceStatus.TRACING -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = accentColor,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "Tracing route...",
                        fontSize = 12.sp,
                        color = modeTheme.textSecondary
                    )
                }
            }

            RouteTraceStatus.COMPLETE -> {
                val fromName = nodes.find { it.id == routeTrace.fromNodeId }?.name ?: "?"
                val toName = nodes.find { it.id == routeTrace.toNodeId }?.name ?: "?"

                Text(
                    text = "$fromName → $toName",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                // Hops visualization
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    routeTrace.hops.forEachIndexed { index, hop ->
                        val nodeName = nodes.find { it.id == hop.nodeId }?.name?.take(6) ?: "?"
                        val (transportLabel, transportColor) = getTransportInfo(hop.transportType, meshState.isSpecialMode)

                        if (index > 0) {
                            Icon(
                                imageVector = Icons.Filled.ArrowForward,
                                contentDescription = null,
                                tint = modeTheme.textMuted,
                                modifier = Modifier.size(12.dp)
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = nodeName,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(transportColor)
                                    .padding(horizontal = 3.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = transportLabel,
                                    fontSize = 7.sp,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // Stats
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${routeTrace.hops.size} hops",
                        fontSize = 11.sp,
                        color = modeTheme.textSecondary
                    )
                    Text(
                        text = "${routeTrace.totalLatency}ms total",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = modeTheme.success
                    )
                }

                TextButton(onClick = onClear) {
                    Text(
                        text = "Clear",
                        fontSize = 11.sp,
                        color = modeTheme.textMuted
                    )
                }
            }

            RouteTraceStatus.NO_ROUTE -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = modeTheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "No route found between nodes",
                        fontSize = 12.sp,
                        color = modeTheme.error
                    )
                }
            }

            RouteTraceStatus.FAILED -> {
                Text(
                    text = "Route trace failed",
                    fontSize = 12.sp,
                    color = modeTheme.error
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// FRIEND INDICATOR ON MAP
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MapFriendBadge(
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    Box(
        modifier = modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(modeTheme.primary)
            .border(1.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Person,
            contentDescription = "Friend",
            tint = Color.White,
            modifier = Modifier.size(10.dp)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// QUICK ACTIONS BAR (For node detail sheet)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NodeQuickActions(
    node: MeshNodePosition,
    pingResult: PingResult?,
    onPing: (String) -> Unit,
    onTraceRoute: (String) -> Unit,
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier
) {
    val modeTheme = meshState.modeTheme
    val accentColor = modeTheme.primary

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Ping button
        PingButton(
            nodeId = node.id,
            pingResult = pingResult,
            onPing = onPing,
            meshState = meshState,
            modifier = Modifier.weight(1f)
        )

        // Route trace button
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(accentColor.copy(alpha = 0.2f))
                .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .clickable { onTraceRoute(node.id) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Route,
                    contentDescription = "Trace Route",
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "TRACE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED NODE INFO ROW (For detail sheet)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun EnhancedNodeInfoRow(
    node: MeshNodePosition,
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    val accentColor = modeTheme.primary

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // AI Score
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f)
        ) {
            val aiColor = when {
                node.aiReliabilityScore >= 0.8f -> modeTheme.success
                node.aiReliabilityScore >= 0.6f -> modeTheme.primary
                node.aiReliabilityScore >= 0.4f -> modeTheme.warning
                else -> modeTheme.error
            }
            Text(
                text = "${(node.aiReliabilityScore * 100).toInt()}%",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = aiColor
            )
            Text(
                text = "AI SCORE",
                fontSize = 9.sp,
                color = modeTheme.textMuted
            )
        }

        // Transport
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f)
        ) {
            val (transportLabel, transportColor) = getTransportInfo(node.primaryTransport, meshState.isSpecialMode)
            Text(
                text = transportLabel,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = transportColor
            )
            Text(
                text = "TRANSPORT",
                fontSize = 9.sp,
                color = modeTheme.textMuted
            )
        }

        // Gateway status
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f)
        ) {
            if (node.isGateway) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = Color(0xFFFFD700),
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.StarBorder,
                    contentDescription = null,
                    tint = modeTheme.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = if (node.isGateway) "GATEWAY" else "NODE",
                fontSize = 9.sp,
                color = if (node.isGateway) Color(0xFFFFD700) else modeTheme.textMuted
            )
        }

        // Encryption
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (node.isEncrypted) Icons.Filled.Lock else Icons.Outlined.LockOpen,
                contentDescription = null,
                tint = if (node.isEncrypted) modeTheme.success else modeTheme.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = if (node.isEncrypted) "SECURE" else "OPEN",
                fontSize = 9.sp,
                color = if (node.isEncrypted) modeTheme.success else modeTheme.error
            )
        }
    }
}