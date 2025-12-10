package com.aethernet.ui.mesh

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.aethernet.ui.theme.*
import com.aethernet.DeviceCapabilities
import com.aethernet.core.DeviceCapabilitiesManager
import androidx.compose.ui.platform.LocalContext
import kotlin.math.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import com.aethernet.AppColors
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import com.aethernet.combat.CombatMode

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import com.aethernet.NodeStatus
import com.aethernet.NodeType
import com.aethernet.WarningSeverity
import com.aethernet.ui.mesh.*
import com.aethernet.core.TransportType
import com.aethernet.getBatteryColor
import com.aethernet.getLatencyColor
import com.aethernet.getSignalColor
import com.aethernet.isSpecialMode
import com.aethernet.rememberDeviceCapabilitiesForMesh


// ═══════════════════════════════════════════════════════════════════
// DEVICE CAPABILITIES COMPOSABLE
// ═══════════════════════════════════════════════════════════════════



// ═══════════════════════════════════════════════════════════════════
// DATA MODELS
// ═══════════════════════════════════════════════════════════════════

data class NetworkMeshState(
    val isActive: Boolean = false,
    val isCombatMode: Boolean = false,
    val networkMode: CombatMode = CombatMode.NORMAL,
    val meshDensity: Float = 0f,
    val totalNodes: Int = 0,
    val activeNodes: Int = 0,
    val avgLatency: Int = 0,
    val totalThroughput: Float = 0f,
    val meshIntegrity: Float = 0f,
    val lastScanTime: Long = 0L,
    val anomalyCount: Int = 0,
    val packetLoss: Float = 0f,
    val signalQuality: Float = 0f
)

data class MeshNodePosition(
    val id: String,
    val name: String,
    val type: NodeType,
    val status: NodeStatus,
    val x: Float,
    val y: Float,
    val signalStrength: Float,
    val batteryLevel: Int?,
    val latency: Int,
    val bandwidth: Float,
    val distance: Float?,
    val bearing: Float?,
    val role: String,
    val connectedTo: List<String> = emptyList(),
    val isGateway: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis(),
    // Enhanced fields for real backend integration
    val isFriend: Boolean = false,
    val isEncrypted: Boolean = true,
    val aiReliabilityScore: Float = 0.5f,
    val primaryTransport: com.aethernet.core.TransportType = com.aethernet.core.TransportType.BLUETOOTH_LE
)

data class NetworkConnection(
    val fromNodeId: String,
    val toNodeId: String,
    val strength: Float,
    val latency: Int,
    val packetLoss: Float
)

data class NetworkAnomaly(
    val id: String,
    val type: AnomalyType,
    val severity: WarningSeverity,
    val x: Float,
    val y: Float,
    val radius: Float,
    val message: String
)

enum class AnomalyType { INTERFERENCE, CONGESTION, WEAK_SIGNAL, DISCONNECTION }

sealed class MeshViewMode {
    object Topology : MeshViewMode()
    object Geographic : MeshViewMode()
    object Performance : MeshViewMode()
}

// ═══════════════════════════════════════════════════════════════════
// MAIN NETWORK MESH SCREEN
// ═══════════════════════════════════════════════════════════════════

@Composable
fun NetworkMeshScreen(
    meshState: NetworkMeshState = NetworkMeshState(),
    nodes: List<MeshNodePosition> = emptyList(),
    connections: List<NetworkConnection> = emptyList(),
    connectionsEnhanced: List<NetworkConnectionEnhanced> = emptyList(),
    anomalies: List<NetworkAnomaly> = emptyList(),
    // Route tracing
    routeTraceMode: Boolean = false,
    selectedSourceNode: String? = null,
    selectedTargetNode: String? = null,
    tracedRoute: RouteTrace? = null,
    // Ping results
    pingResults: Map<String, PingResult> = emptyMap(),
    // Combat mode theming
    combatMode: CombatMode = CombatMode.NORMAL,
    // Callbacks
    onNodeClick: (MeshNodePosition) -> Unit = {},
    onRefreshScan: () -> Unit = {},
    onToggleViewMode: () -> Unit = {},
    onNavigate: (String) -> Unit = {},
    onEnableRouteTrace: () -> Unit = {},
    onDisableRouteTrace: () -> Unit = {},
    onClearRouteTrace: () -> Unit = {},
    onPingNode: (String) -> Unit = {}
) {
    // CRITICAL: Use passed combatMode, not meshState.networkMode (which may be stale)
    // Create effective state with correct mode for extension functions
    val effectiveMeshState = meshState.copy(
        networkMode = combatMode,
        isCombatMode = combatMode != CombatMode.NORMAL
    )

    // Get theme from centralized system
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    val capabilities = rememberDeviceCapabilitiesForMesh()
    var selectedNode by remember { mutableStateOf<MeshNodePosition?>(null) }
    var viewMode by remember { mutableStateOf<MeshViewMode>(MeshViewMode.Topology) }
    var showMetricsOverlay by remember { mutableStateOf(true) }
    var zoomLevel by remember { mutableStateOf(1f) }
    var isRadarExpanded by remember { mutableStateOf(true) }
    var radarOffsetX by remember { mutableStateOf(0f) }
    var radarOffsetY by remember { mutableStateOf(0f) }

    val radarHeight by animateDpAsState(
        targetValue = if (isRadarExpanded) 500.dp else 120.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "radarHeight"
    )
    val listState = rememberLazyListState()

    // FIXED: Only minimize on scroll down, expand ONLY on click
    LaunchedEffect(listState.isScrollInProgress) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            // Minimize when scrolling past the map area
            val shouldMinimize = index > 0 || offset > 200

            if (shouldMinimize && isRadarExpanded) {
                isRadarExpanded = false
            }
            // REMOVED: No auto-expand on scroll up - user must click to expand
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (effectiveMeshState.isSpecialMode) {
                    Brush.verticalGradient(
                        colors = listOf(
                            effectiveMeshState.modeTheme.background,
                            effectiveMeshState.modeTheme.cardBackground.copy(alpha = 0.7f),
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
        NetworkBackgroundEffects(meshState, capabilities, modeTheme)

        Column(modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            NetworkMeshHeader(
                meshState = effectiveMeshState,
                capabilities = capabilities,
                onRefreshScan = onRefreshScan,
                viewMode = viewMode,
                onToggleViewMode = {
                    viewMode = when (viewMode) {
                        is MeshViewMode.Topology -> MeshViewMode.Geographic
                        is MeshViewMode.Geographic -> MeshViewMode.Performance
                        is MeshViewMode.Performance -> MeshViewMode.Topology
                    }
                },
                showMetricsOverlay = showMetricsOverlay,
                onToggleMetrics = { showMetricsOverlay = !showMetricsOverlay }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = 80.dp)
            )  {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(radarHeight)
                            .padding(16.dp)
                    ) {
                        ExpandableRadarVisualization(
                            meshState = effectiveMeshState,
                            nodes = nodes,
                            connections = connections,
                            anomalies = anomalies,
                            capabilities = capabilities,
                            viewMode = viewMode,
                            zoomLevel = zoomLevel,
                            isExpanded = isRadarExpanded,
                            radarOffsetX = radarOffsetX,
                            radarOffsetY = radarOffsetY,
                            onToggleExpand = { isRadarExpanded = !isRadarExpanded },
                            onOffsetChange = { dx, dy ->
                                if (isRadarExpanded) {
                                    radarOffsetX += dx
                                    radarOffsetY += dy
                                }
                            },
                            onNodeClick = { node ->
                                selectedNode = node
                                onNodeClick(node)
                            }
                        )

                        if (showMetricsOverlay && isRadarExpanded) {
                            NetworkMetricsOverlay(
                                meshState = effectiveMeshState,
                                nodes = nodes,
                                capabilities = capabilities,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(16.dp),
                                modeTheme = modeTheme
                            )
                        }

                        if (isRadarExpanded) {
                            ZoomControls(
                                zoomLevel = zoomLevel,
                                onZoomIn = { zoomLevel = (zoomLevel + 0.2f).coerceAtMost(3f) },
                                onZoomOut = { zoomLevel = (zoomLevel - 0.2f).coerceAtLeast(0.5f) },
                                meshState = effectiveMeshState,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(16.dp)
                            )
                        }

                        if (anomalies.isNotEmpty()) {
                            AnomalyAlertBanner(
                                anomalies = anomalies,
                                meshState = effectiveMeshState,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(16.dp),
                                modeTheme = modeTheme
                            )
                        }

                        // Expand/Minimize indicator with hint
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (!isRadarExpanded)
                                        (effectiveMeshState.modeTheme.primary).copy(alpha = 0.2f)
                                    else
                                        Color.Transparent
                                )
                                .padding(horizontal = if (!isRadarExpanded) 12.dp else 0.dp, vertical = 4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isRadarExpanded) {
                                    Text(
                                        text = "TAP TO EXPAND",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = modeTheme.primary,
                                        letterSpacing = 1.sp
                                    )
                                }
                                Icon(
                                    imageVector = if (isRadarExpanded)
                                        Icons.Filled.KeyboardArrowUp
                                    else
                                        Icons.Filled.UnfoldMore,
                                    contentDescription = if (isRadarExpanded) "Minimize" else "Expand",
                                    tint = modeTheme.primary,
                                    modifier = Modifier
                                        .size(if (isRadarExpanded) 32.dp else 20.dp)
                                        .alpha(0.9f)
                                )
                            }
                        }
                    }
                }

                item {
                    NetworkHealthMetricsCard(
                        meshState = effectiveMeshState,
                        nodes = nodes,
                        capabilities = capabilities,
                        modeTheme = modeTheme
                    )
                }

                // Route Tracing Card
                item {
                    RouteTraceCard(
                        isEnabled = routeTraceMode,
                        sourceNode = selectedSourceNode,
                        targetNode = selectedTargetNode,
                        routeTrace = tracedRoute,
                        onEnable = onEnableRouteTrace,
                        onDisable = onDisableRouteTrace,
                        onClear = onClearRouteTrace,
                        meshState = effectiveMeshState,
                        nodes = nodes,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                item {
                    DeviceCardsSection(
                        nodes = nodes,
                        meshState = effectiveMeshState,
                        capabilities = capabilities,
                        onNodeClick = { node ->
                            selectedNode = node
                            onNodeClick(node)
                        }
                    )
                }
            }
        }

        if (selectedNode != null) {
            NodeDetailSheet(
                node = selectedNode!!,
                meshState = effectiveMeshState,
                capabilities = capabilities,
                onDismiss = { selectedNode = null },
                pingResult = pingResults[selectedNode!!.id],
                onPing = onPingNode,
                onTraceRoute = { nodeId ->
                    selectedNode = null
                    onEnableRouteTrace()
                    // Source will be set when user clicks on map
                }
            )
        }


    }
}

// ═══════════════════════════════════════════════════════════════════
// EXPANDABLE RADAR VISUALIZATION
// ═══════════════════════════════════════════════════════════════════

@Composable
fun ExpandableRadarVisualization(
    meshState: NetworkMeshState,
    nodes: List<MeshNodePosition>,
    connections: List<NetworkConnection>,
    anomalies: List<NetworkAnomaly>,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    viewMode: MeshViewMode,
    zoomLevel: Float,
    isExpanded: Boolean,
    radarOffsetX: Float,
    radarOffsetY: Float,
    onToggleExpand: () -> Unit,
    onOffsetChange: (Float, Float) -> Unit,
    onNodeClick: (MeshNodePosition) -> Unit
) {
    val modeTheme = meshState.modeTheme
    var radarRotation by remember { mutableStateOf(0f) }
    var scanPulse by remember { mutableStateOf(0f) }

    LaunchedEffect(meshState.isActive, capabilities.performanceTier, isExpanded) {
        if (capabilities.performanceTier != DeviceCapabilitiesManager.PerformanceTier.HIGH || !meshState.isActive) return@LaunchedEffect

        while (true) {
            kotlinx.coroutines.delay(16)
            radarRotation = (radarRotation + (if (meshState.isSpecialMode) 3f else 1.5f)) % 360f
            scanPulse = (scanPulse + 0.02f) % 1f
        }
    }

    Card(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(isExpanded) {
                if (isExpanded) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onOffsetChange(dragAmount.x, dragAmount.y)
                    }
                } else {
                    detectTapGestures {
                        onToggleExpand()
                    }
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    if (dragAmount < -50f && isExpanded) {
                        onToggleExpand()
                    } else if (dragAmount > 50f && !isExpanded) {
                        onToggleExpand()
                    }
                }
            },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isSpecialMode) modeTheme.cardBackground.copy(alpha = 0.6f) else AppColors.CardBackground.copy(alpha = 0.6f)
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (capabilities.performanceTier == DeviceCapabilitiesManager.PerformanceTier.HIGH) 10.dp else 0.dp
        )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val containerWidth = this.maxWidth
            val containerHeight = this.maxHeight
            val radarRadius = (min(containerWidth.value, containerHeight.value).dp - 80.dp) / 2

            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width / 2
                val centerY = size.height / 2
                val radarMaxRadius = min(size.width, size.height) / 2 - 40.dp.toPx()

                val radarColor = modeTheme.primary

                for (i in 1..5) {
                    val radius = radarMaxRadius * (i / 5f) * zoomLevel
                    drawCircle(
                        color = radarColor,
                        radius = radius,
                        center = Offset(centerX, centerY),
                        style = Stroke(
                            width = if (i == 5) 2f else 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                        ),
                        alpha = if (isExpanded) 0.3f else 0.2f
                    )

                    if (isExpanded) {
                        val rangeKm = i * 0.2f
                        drawContext.canvas.nativeCanvas.apply {
                            val paint = android.graphics.Paint().apply {
                                color = radarColor.toArgb()
                                textSize = 24f
                                alpha = 76
                                textAlign = android.graphics.Paint.Align.CENTER
                            }
                            drawText(
                                "${rangeKm}km",
                                centerX,
                                centerY - radius + 30f,
                                paint
                            )
                        }
                    }
                }

                if (isExpanded) {
                    val directions = listOf(
                        Pair(0f, "N"),
                        Pair(90f, "E"),
                        Pair(180f, "S"),
                        Pair(270f, "W")
                    )

                    directions.forEach { (angle, label) ->
                        val angleRad = (angle - 90) * PI.toFloat() / 180f
                        val endX = centerX + cos(angleRad) * radarMaxRadius * zoomLevel
                        val endY = centerY + sin(angleRad) * radarMaxRadius * zoomLevel

                        drawLine(
                            color = radarColor,
                            start = Offset(centerX, centerY),
                            end = Offset(endX, endY),
                            strokeWidth = 1f,
                            alpha = 0.2f
                        )

                        drawContext.canvas.nativeCanvas.apply {
                            val paint = android.graphics.Paint().apply {
                                color = radarColor.toArgb()
                                textSize = 32f
                                alpha = 178
                                textAlign = android.graphics.Paint.Align.CENTER
                                isFakeBoldText = true
                            }
                            drawText(
                                label,
                                endX + cos(angleRad) * 40f,
                                endY + sin(angleRad) * 40f + 10f,
                                paint
                            )
                        }
                    }
                }

                if (capabilities.performanceTier == DeviceCapabilitiesManager.PerformanceTier.HIGH && meshState.isActive && isExpanded) {
                    val sweepAngle = 45f
                    for (i in 0..8) {
                        val offsetAngle = (i - 4) * (sweepAngle / 8f)
                        val currentAngle = radarRotation + offsetAngle - 90
                        val currentAngleRad = currentAngle * PI.toFloat() / 180f
                        val currentEndX = centerX + cos(currentAngleRad) * radarMaxRadius * zoomLevel
                        val currentEndY = centerY + sin(currentAngleRad) * radarMaxRadius * zoomLevel

                        drawLine(
                            color = radarColor,
                            start = Offset(centerX, centerY),
                            end = Offset(currentEndX, currentEndY),
                            strokeWidth = 3f,
                            alpha = 0.15f * (1f - abs(i - 4) / 4f),
                            cap = StrokeCap.Round
                        )
                    }

                    val pulseRadius = radarMaxRadius * zoomLevel * scanPulse
                    drawCircle(
                        color = radarColor,
                        radius = pulseRadius,
                        center = Offset(centerX, centerY),
                        style = Stroke(width = 2f),
                        alpha = (1f - scanPulse) * 0.5f
                    )
                }

                connections.forEach { connection ->
                    val fromNode = nodes.find { it.id == connection.fromNodeId }
                    val toNode = nodes.find { it.id == connection.toNodeId }

                    if (fromNode != null && toNode != null) {
                        val fromX = centerX + (fromNode.x - 0.5f) * radarMaxRadius * 2 * zoomLevel
                        val fromY = centerY + (fromNode.y - 0.5f) * radarMaxRadius * 2 * zoomLevel
                        val toX = centerX + (toNode.x - 0.5f) * radarMaxRadius * 2 * zoomLevel
                        val toY = centerY + (toNode.y - 0.5f) * radarMaxRadius * 2 * zoomLevel

                        val connectionColor = when {
                            connection.strength > 0.7f -> modeTheme.success
                            connection.strength > 0.4f -> modeTheme.warning
                            else -> modeTheme.error
                        }

                        drawLine(
                            color = connectionColor,
                            start = Offset(fromX, fromY),
                            end = Offset(toX, toY),
                            strokeWidth = 2f + connection.strength * 2f,
                            alpha = (0.4f + connection.strength * 0.3f) * if (isExpanded) 1f else 0.6f,
                            cap = StrokeCap.Round
                        )

                        if (capabilities.performanceTier == DeviceCapabilitiesManager.PerformanceTier.HIGH && isExpanded) {
                            val flowProgress = (System.currentTimeMillis() / 1000f) % 1f
                            val flowX = fromX + (toX - fromX) * flowProgress
                            val flowY = fromY + (toY - fromY) * flowProgress

                            drawCircle(
                                color = connectionColor,
                                radius = 4f,
                                center = Offset(flowX, flowY),
                                alpha = 0.8f
                            )
                        }
                    }
                }

                anomalies.forEach { anomaly ->
                    val anomalyX = centerX + (anomaly.x - 0.5f) * radarMaxRadius * 2 * zoomLevel
                    val anomalyY = centerY + (anomaly.y - 0.5f) * radarMaxRadius * 2 * zoomLevel
                    val anomalyRadius = anomaly.radius * radarMaxRadius * zoomLevel

                    val anomalyColor = when (anomaly.severity) {
                        WarningSeverity.CRITICAL -> modeTheme.error
                        WarningSeverity.HIGH -> AppColors.CombatOrange
                        WarningSeverity.MEDIUM -> modeTheme.warning
                        WarningSeverity.INFO -> modeTheme.primary
                    }

                    drawCircle(
                        color = anomalyColor,
                        radius = anomalyRadius,
                        center = Offset(anomalyX, anomalyY),
                        style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
                        alpha = if (isExpanded) 0.5f else 0.3f
                    )

                    drawCircle(
                        color = anomalyColor,
                        radius = anomalyRadius,
                        center = Offset(anomalyX, anomalyY),
                        alpha = if (isExpanded) 0.1f else 0.05f
                    )
                }

                drawCircle(
                    color = if (meshState.isSpecialMode) modeTheme.primary else modeTheme.success,
                    radius = if (isExpanded) 12f else 8f,
                    center = Offset(centerX, centerY)
                )

                drawCircle(
                    color = if (meshState.isSpecialMode) modeTheme.primary else modeTheme.success,
                    radius = if (isExpanded) 18f else 12f,
                    center = Offset(centerX, centerY),
                    style = Stroke(width = 3f),
                    alpha = 0.5f
                )

                if (capabilities.performanceTier == DeviceCapabilitiesManager.PerformanceTier.HIGH && isExpanded) {
                    drawCircle(
                        color = if (meshState.isSpecialMode) modeTheme.primary else modeTheme.success,
                        radius = 26f,
                        center = Offset(centerX, centerY),
                        style = Stroke(width = 2f),
                        alpha = 0.3f
                    )
                }
            }

            nodes.forEach { node ->
                val nodeOffsetX = (node.x - 0.5f) * radarRadius.value * 2 * zoomLevel
                val nodeOffsetY = (node.y - 0.5f) * radarRadius.value * 2 * zoomLevel

                Box(
                    modifier = Modifier.offset(
                        x = (containerWidth / 2 + nodeOffsetX.dp - (if (isExpanded) 20.dp else 12.dp)),
                        y = (containerHeight / 2 + nodeOffsetY.dp - (if (isExpanded) 20.dp else 12.dp))
                    )
                ) {
                    NetworkNode(
                        node = node,
                        meshState = meshState,
                        capabilities = capabilities,
                        isMinimized = !isExpanded,
                        onClick = { if (isExpanded) onNodeClick(node) }
                    )
                }
            }

            if (isExpanded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = 45.dp)
                ) {
                    Card(
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (meshState.isSpecialMode) modeTheme.cardBackground.copy(alpha = 0.9f) else AppColors.BackgroundDark.copy(alpha = 0.9f)
                        )
                    ) {
                        Text(
                            text = "YOU",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (meshState.isSpecialMode) modeTheme.primary else modeTheme.success,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            letterSpacing = 1.5.sp
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════
// NETWORK HEALTH METRICS CARD
// ═══════════════════════════════════════════════════════════════════

@Composable
fun NetworkHealthMetricsCard(
    meshState: NetworkMeshState,
    nodes: List<MeshNodePosition>,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    modeTheme: ModeColorScheme
) {
    val overallHealth = ((meshState.meshIntegrity + meshState.meshDensity + (1f - meshState.packetLoss)) / 3f * 100).toInt()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isSpecialMode)
                modeTheme.cardBackground.copy(alpha = 0.9f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NETWORK HEALTH",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    letterSpacing = 1.5.sp
                )

                Text(
                    text = "$overallHealth%",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        overallHealth > 80 -> modeTheme.success
                        overallHealth > 50 -> modeTheme.warning
                        else -> modeTheme.error
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = overallHealth / 100f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = when {
                    overallHealth > 80 -> modeTheme.success
                    overallHealth > 50 -> modeTheme.warning
                    else -> modeTheme.error
                },
                trackColor = AppColors.BackgroundDark
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HealthMetricItem(
                    icon = Icons.Outlined.SignalCellularAlt,
                    label = "Signal",
                    value = "${(meshState.signalQuality * 100).toInt()}%",
                    color = getSignalColor(meshState.signalQuality),
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )

                HealthMetricItem(
                    icon = Icons.Outlined.Speed,
                    label = "Latency",
                    value = "${meshState.avgLatency}ms",
                    color = getLatencyColor(meshState.avgLatency),
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )

                HealthMetricItem(
                    icon = Icons.Outlined.TrendingDown,
                    label = "Loss",
                    value = "${(meshState.packetLoss * 100).toInt()}%",
                    color = when {
                        meshState.packetLoss < 0.02f -> modeTheme.success
                        meshState.packetLoss < 0.05f -> modeTheme.warning
                        else -> modeTheme.error
                    },
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HealthMetricItem(
                    icon = Icons.Outlined.CloudUpload,
                    label = "Bandwidth",
                    value = "${meshState.totalThroughput.toInt()} KB/s",
                    color = modeTheme.primary,
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )

                HealthMetricItem(
                    icon = Icons.Outlined.Hub,
                    label = "Density",
                    value = "${(meshState.meshDensity * 100).toInt()}%",
                    color = when {
                        meshState.meshDensity > 0.7f -> modeTheme.success
                        meshState.meshDensity > 0.4f -> modeTheme.warning
                        else -> modeTheme.error
                    },
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )

                HealthMetricItem(
                    icon = Icons.Outlined.Security,
                    label = "Integrity",
                    value = "${(meshState.meshIntegrity * 100).toInt()}%",
                    color = when {
                        meshState.meshIntegrity > 0.8f -> modeTheme.success
                        meshState.meshIntegrity > 0.5f -> modeTheme.warning
                        else -> modeTheme.error
                    },
                    modifier = Modifier.weight(1f),
                    modeTheme = modeTheme
                )
            }
        }
    }
}

@Composable
fun HealthMetricItem(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    Column(
        modifier = modifier.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Text(
            text = label,
            fontSize = 9.sp,
            color = modeTheme.textMuted,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.8.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════
// DEVICE CARDS SECTION
// ═══════════════════════════════════════════════════════════════════

@Composable
fun DeviceCardsSection(
    nodes: List<MeshNodePosition>,
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    onNodeClick: (MeshNodePosition) -> Unit
) {
    val modeTheme = meshState.modeTheme

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CONNECTED DEVICES",
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 1.5.sp
            )

            Text(
                text = "${nodes.size} total",
                fontSize = 12.sp,
                color = modeTheme.primary,
                fontWeight = FontWeight.Bold
            )
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(nodes) { node ->
                DeviceCard(
                    node = node,
                    meshState = meshState,
                    capabilities = capabilities,
                    onClick = { onNodeClick(node) }
                )
            }
        }
    }
}

@Composable
fun DeviceCard(
    node: MeshNodePosition,
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    onClick: () -> Unit
) {
    val modeTheme = meshState.modeTheme
    val statusColor = when (node.status) {
        NodeStatus.ONLINE -> modeTheme.success
        NodeStatus.IDLE -> modeTheme.warning
        NodeStatus.CRITICAL -> modeTheme.error
        NodeStatus.OFFLINE -> modeTheme.textMuted
    }

    val timeSinceLastSeen = System.currentTimeMillis() - node.lastSeen
    val lastSeenText = when {
        timeSinceLastSeen < 60000 -> "Just now"
        timeSinceLastSeen < 3600000 -> "${timeSinceLastSeen / 60000}m ago"
        else -> "${timeSinceLastSeen / 3600000}h ago"
    }

    Card(
        modifier = Modifier
            .width(280.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isSpecialMode)
                modeTheme.cardBackground.copy(alpha = 0.9f)
            else
                AppColors.CardBackground
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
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
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.2f))
                            .border(2.dp, statusColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (node.type) {
                                NodeType.HUMAN -> Icons.Outlined.Person
                                NodeType.DEVICE -> Icons.Outlined.Devices
                                NodeType.RELAY -> Icons.Outlined.Router
                                NodeType.GATEWAY -> Icons.Outlined.Hub
                            },
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column {
                        Text(
                            text = node.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = node.role.uppercase(),
                            fontSize = 10.sp,
                            color = if (meshState.isSpecialMode) modeTheme.primary else modeTheme.tertiary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DeviceMetricCompact(
                    icon = Icons.Outlined.SignalCellularAlt,
                    value = "${(node.signalStrength * 100).toInt()}%",
                    color = getSignalColor(node.signalStrength)
                )

                DeviceMetricCompact(
                    icon = Icons.Outlined.Speed,
                    value = "${node.latency}ms",
                    color = getLatencyColor(node.latency)
                )

                if (node.batteryLevel != null) {
                    DeviceMetricCompact(
                        icon = Icons.Outlined.BatteryFull,
                        value = "${node.batteryLevel}%",
                        color = getBatteryColor(node.batteryLevel)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "${node.bandwidth.toInt()} KB/s",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = modeTheme.secondary
                    )
                    Text(
                        text = "Bandwidth",
                        fontSize = 9.sp,
                        color = modeTheme.textMuted
                    )
                }

                if (node.distance != null && node.bearing != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${node.distance.toInt()}km • ${node.bearing.toInt()}°",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = modeTheme.info
                        )
                        Text(
                            text = "Location",
                            fontSize = 9.sp,
                            color = modeTheme.textMuted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccessTime,
                        contentDescription = null,
                        tint = modeTheme.iconMuted,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = lastSeenText,
                        fontSize = 10.sp,
                        color = modeTheme.textMuted
                    )
                }

                Card(
                    shape = RoundedCornerShape(6.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when (node.status) {
                            NodeStatus.ONLINE -> modeTheme.success.copy(alpha = 0.2f)
                            NodeStatus.IDLE -> modeTheme.warning.copy(alpha = 0.2f)
                            NodeStatus.CRITICAL -> modeTheme.error.copy(alpha = 0.2f)
                            NodeStatus.OFFLINE -> modeTheme.textMuted.copy(alpha = 0.2f)
                        }
                    )
                ) {
                    Text(
                        text = when (node.signalStrength) {
                            in 0.8f..1f -> "EXCELLENT"
                            in 0.6f..0.8f -> "GOOD"
                            in 0.4f..0.6f -> "FAIR"
                            else -> "POOR"
                        },
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = getSignalColor(node.signalStrength),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        letterSpacing = 1.sp
                    )
                }
            }
        }
    }
}

@Composable
fun DeviceMetricCompact(
    icon: ImageVector,
    value: String,
    color: Color
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

// ═══════════════════════════════════════════════════════════════════
// BOTTOM NAVIGATION
// ═══════════════════════════════════════════════════════════════════


// ═══════════════════════════════════════════════════════════════════
// BACKGROUND EFFECTS
// ═══════════════════════════════════════════════════════════════════

@Composable
fun NetworkBackgroundEffects(
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    modeTheme: ModeColorScheme
) {
    when (capabilities.performanceTier) {
        DeviceCapabilitiesManager.PerformanceTier.HIGH -> {
            AnimatedGridPatternForMesh(meshState, capabilities, modeTheme)
            if (meshState.isActive) {
                FloatingDataPackets(meshState, capabilities, modeTheme)
            }
        }
        DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> {
            AnimatedGridPatternForMesh(meshState, capabilities, modeTheme)
        }
        DeviceCapabilitiesManager.PerformanceTier.LOW -> {
            StaticGradientOverlayForMesh()
        }
    }
}

@Composable
fun AnimatedGridPatternForMesh(
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    modeTheme: ModeColorScheme
) {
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
        targetValue = if (meshState.isSpecialMode) 0.15f else 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val gridColor = modeTheme.primary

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
fun StaticGradientOverlayForMesh() {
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

@Composable
fun FloatingDataPackets(
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    modeTheme: ModeColorScheme
) {
    // Decide particle count based on the new performance tier
    val maxParticleCount = when (capabilities.performanceTier) {
        DeviceCapabilitiesManager.PerformanceTier.HIGH -> 200 // Example: 200 for high tier
        DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 100 // Example: 100 for medium tier
        DeviceCapabilitiesManager.PerformanceTier.LOW -> 40  // Example: 40 for low tier
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Use the new variable (your original code divided by 2)
        repeat(maxParticleCount / 2) { index ->
            DataPacketParticle(index, meshState, capabilities, modeTheme)
        }
    }
}

@Composable
fun DataPacketParticle(
    index: Int,
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    modeTheme: ModeColorScheme
) {
    val infiniteTransition = rememberInfiniteTransition(label = "packet$index")

    val offsetX by infiniteTransition.animateFloat(
        initialValue = (index * 60f) % 400f,
        targetValue = ((index * 60f) % 400f) + 50f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 3000 + (index * 150),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "packetX$index"
    )

    val offsetY by infiniteTransition.animateFloat(
        initialValue = (index * 70f) % 800f,
        targetValue = ((index * 70f) % 800f) - 100f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 3500 + (index * 200),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "packetY$index"
    )

    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "packetAlpha$index"
    )

    val packetColor = modeTheme.primary

    Box(
        modifier = Modifier
            .offset(x = offsetX.dp, y = offsetY.dp)
            .size(3.dp)
            .clip(RoundedCornerShape(1.dp))
            .alpha(alpha)
            .background(packetColor)
    )
}

// ═══════════════════════════════════════════════════════════════════
// HEADER
// ═══════════════════════════════════════════════════════════════════

@Composable
fun NetworkMeshHeader(
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    onRefreshScan: () -> Unit,
    viewMode: MeshViewMode,
    onToggleViewMode: () -> Unit,
    showMetricsOverlay: Boolean,
    onToggleMetrics: () -> Unit
) {
    val modeTheme = meshState.modeTheme

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (meshState.isSpecialMode)
            modeTheme.cardBackground.copy(alpha = 0.96f)
        else
            AppColors.BackgroundDark.copy(alpha = 0.96f),
        tonalElevation = if (capabilities.performanceTier == DeviceCapabilitiesManager.PerformanceTier.HIGH) 12.dp else 0.dp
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
                    // Mesh network icon
                    Icon(
                        imageVector = Icons.Outlined.Hub,
                        contentDescription = "Mesh Network",
                        tint = modeTheme.primary,
                        modifier = Modifier.size(48.dp)
                    )

                    Column {
                        Text(
                            text = "NETWORK MESH",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 1.8.sp
                        )
                        Text(
                            text = when (viewMode) {
                                is MeshViewMode.Topology -> "Topology View"
                                is MeshViewMode.Geographic -> "Geographic View"
                                is MeshViewMode.Performance -> "Performance View"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (meshState.isSpecialMode)
                                modeTheme.primary
                            else
                                modeTheme.tertiary
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleMetrics,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (showMetricsOverlay)
                                Icons.Filled.Visibility
                            else
                                Icons.Filled.VisibilityOff,
                            contentDescription = "Toggle Metrics",
                            tint = if (meshState.isSpecialMode)
                                modeTheme.primary
                            else
                                modeTheme.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleViewMode,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Layers,
                            contentDescription = "Change View",
                            tint = modeTheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onRefreshScan,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh Scan",
                            tint = if (meshState.isSpecialMode) modeTheme.primary else modeTheme.success,
                            modifier = Modifier.size(22.dp)
                        )
                    }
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
                    Text(
                        text = "${meshState.activeNodes}/${meshState.totalNodes} ACTIVE",
                        fontSize = 12.sp,
                        color = if (meshState.isSpecialMode)
                            modeTheme.secondary
                        else
                            modeTheme.success,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )

                    Text("•", fontSize = 12.sp, color = modeTheme.textMuted)

                    Text(
                        text = "DENSITY: ${(meshState.meshDensity * 100).toInt()}%",
                        fontSize = 12.sp,
                        color = modeTheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Speed,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = getLatencyColor(meshState.avgLatency)
                    )
                    Text(
                        text = "${meshState.avgLatency}ms",
                        fontSize = 12.sp,
                        color = getLatencyColor(meshState.avgLatency),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
// ═══════════════════════════════════════════════════════════════════
// NETWORK NODE COMPONENT
// ═══════════════════════════════════════════════════════════════════

@Composable
fun NetworkNode(
    node: MeshNodePosition,
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    isMinimized: Boolean = false,
    onClick: () -> Unit
) {
    val modeTheme = meshState.modeTheme
    val statusColor = when (node.status) {
        NodeStatus.ONLINE -> modeTheme.success
        NodeStatus.IDLE -> modeTheme.warning
        NodeStatus.CRITICAL -> modeTheme.error
        NodeStatus.OFFLINE -> modeTheme.textMuted
    }

    val nodeIcon = when (node.type) {
        NodeType.HUMAN -> Icons.Outlined.Person
        NodeType.DEVICE -> Icons.Outlined.Devices
        NodeType.RELAY -> Icons.Outlined.Router
        NodeType.GATEWAY -> Icons.Outlined.Hub
    }

    val pulseAnim = rememberInfiniteTransition(label = "nodePulse${node.id}")
    val pulseAlpha by pulseAnim.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween((1500 / modeTheme.animationSpeed).toInt(), easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val nodeSize = if (isMinimized) {
        if (node.isGateway) 28.dp else 24.dp
    } else {
        if (node.isGateway) 48.dp else 40.dp
    }

    Box(
        modifier = Modifier
            .size(nodeSize)
            .clickable { onClick() }
    ) {
        if (capabilities.supportsAnimations && node.status == NodeStatus.ONLINE && !isMinimized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.3f)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = 0.2f))
            )
        }

        if (node.isGateway && !isMinimized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .border(2.dp, modeTheme.tertiary.copy(alpha = 0.6f), CircleShape)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (node.isGateway && !isMinimized) 6.dp else if (isMinimized) 2.dp else 4.dp)
                .clip(CircleShape)
                .background(statusColor.copy(alpha = 0.3f))
                .border(
                    if (isMinimized) 1.dp else 2.dp,
                    statusColor,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = nodeIcon,
                contentDescription = node.name,
                tint = statusColor,
                modifier = Modifier.size(
                    if (isMinimized) 12.dp
                    else if (node.isGateway) 20.dp
                    else 16.dp
                )
            )
        }

        if (!isMinimized) {
            // Signal strength indicator (top-right)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(getSignalColor(node.signalStrength))
                    .border(1.dp, AppColors.BackgroundDark, CircleShape)
            )

            // Gateway indicator (golden star, top-left)
            if (node.isGateway) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-4).dp, y = (-4).dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFD700)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = "Gateway",
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }

            // Friend badge (bottom-left)
            if (node.isFriend) {
                MapFriendBadge(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = (-4).dp, y = 4.dp),
                    modeTheme = modeTheme
                )
            }

            // AI score badge (bottom-right) - show instead of battery unless low
            if (node.batteryLevel != null && node.batteryLevel < 20) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(modeTheme.error)
                        .border(1.dp, AppColors.BackgroundDark, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Filled.BatteryAlert,
                        contentDescription = "Low Battery",
                        tint = Color.White,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.dp)
                    )
                }
            } else {
                // Show AI reliability score
                MapNodeAiBadge(
                    score = node.aiReliabilityScore,
                    meshState = meshState,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp)
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════
// METRICS OVERLAY
// ═══════════════════════════════════════════════════════════════════

@Composable
fun NetworkMetricsOverlay(
    meshState: NetworkMeshState,
    nodes: List<MeshNodePosition>,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MetricCard(
            icon = Icons.Outlined.Hub,
            label = "Mesh Density",
            value = "${(meshState.meshDensity * 100).toInt()}%",
            color = when {
                meshState.meshDensity > 0.7f -> modeTheme.success
                meshState.meshDensity > 0.4f -> modeTheme.warning
                else -> modeTheme.error
            },
            meshState = meshState,
            modeTheme = modeTheme
        )

        MetricCard(
            icon = Icons.Outlined.Security,
            label = "Integrity",
            value = "${(meshState.meshIntegrity * 100).toInt()}%",
            color = when {
                meshState.meshIntegrity > 0.8f -> modeTheme.success
                meshState.meshIntegrity > 0.5f -> modeTheme.warning
                else -> modeTheme.error
            },
            meshState = meshState,
            modeTheme = modeTheme
        )

        MetricCard(
            icon = Icons.Outlined.Speed,
            label = "Avg Latency",
            value = "${meshState.avgLatency}ms",
            color = getLatencyColor(meshState.avgLatency),
            meshState = meshState,
            modeTheme = modeTheme
        )

        MetricCard(
            icon = Icons.Outlined.CloudUpload,
            label = "Throughput",
            value = "${meshState.totalThroughput.toInt()} KB/s",
            color = modeTheme.primary,
            meshState = meshState,
            modeTheme = modeTheme
        )

        val activeConnections = nodes.count { it.status == NodeStatus.ONLINE }
        MetricCard(
            icon = Icons.Outlined.Cable,
            label = "Connections",
            value = "$activeConnections",
            color = if (meshState.isSpecialMode)
                modeTheme.secondary
            else
                modeTheme.info,
            meshState = meshState,
            modeTheme = modeTheme
        )
    }
}

@Composable
fun MetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    meshState: NetworkMeshState,
    modeTheme: ModeColorScheme
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (meshState.isSpecialMode)
                modeTheme.cardBackground.copy(alpha = 0.85f)
            else
                AppColors.BackgroundDark.copy(alpha = 0.85f)
        )
    ) {
        Row(
            modifier = Modifier
                .padding(10.dp)
                .widthIn(min = 120.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp)
            )

            Column {
                Text(
                    text = value,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = label,
                    fontSize = 9.sp,
                    color = modeTheme.textMuted,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════
// ZOOM CONTROLS
// ═══════════════════════════════════════════════════════════════════

@Composable
fun ZoomControls(
    zoomLevel: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier
) {
    val modeTheme = meshState.modeTheme

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FloatingActionButton(
            onClick = onZoomIn,
            modifier = Modifier.size(48.dp),
            containerColor = if (meshState.isSpecialMode)
                modeTheme.cardBackground.copy(alpha = 0.9f)
            else
                AppColors.CardBackground,
            contentColor = modeTheme.primary
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Zoom In",
                modifier = Modifier.size(24.dp)
            )
        }

        Card(
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (meshState.isSpecialMode)
                    modeTheme.cardBackground.copy(alpha = 0.9f)
                else
                    AppColors.CardBackground
            )
        ) {
            Text(
                text = "${(zoomLevel * 100).toInt()}%",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = modeTheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                textAlign = TextAlign.Center
            )
        }

        FloatingActionButton(
            onClick = onZoomOut,
            modifier = Modifier.size(48.dp),
            containerColor = if (meshState.isSpecialMode)
                modeTheme.cardBackground.copy(alpha = 0.9f)
            else
                AppColors.CardBackground,
            contentColor = modeTheme.primary
        ) {
            Icon(
                imageVector = Icons.Filled.Remove,
                contentDescription = "Zoom Out",
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════
// ANOMALY ALERT BANNER
// ═══════════════════════════════════════════════════════════════════

@Composable
fun AnomalyAlertBanner(
    anomalies: List<NetworkAnomaly>,
    meshState: NetworkMeshState,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    val criticalAnomalies = anomalies.filter { it.severity == WarningSeverity.CRITICAL }
    val highAnomalies = anomalies.filter { it.severity == WarningSeverity.HIGH }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (criticalAnomalies.isNotEmpty()) {
            AnomalyAlert(
                count = criticalAnomalies.size,
                severity = WarningSeverity.CRITICAL,
                meshState = meshState,
                modeTheme = modeTheme
            )
        }

        if (highAnomalies.isNotEmpty()) {
            AnomalyAlert(
                count = highAnomalies.size,
                severity = WarningSeverity.HIGH,
                meshState = meshState,
                modeTheme = modeTheme
            )
        }
    }
}

@Composable
fun AnomalyAlert(
    count: Int,
    severity: WarningSeverity,
    meshState: NetworkMeshState,
    modeTheme: ModeColorScheme
) {
    val pulseAnim = rememberInfiniteTransition(label = "anomalyPulse")
    val pulseAlpha by pulseAnim.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val severityColor = when (severity) {
        WarningSeverity.CRITICAL -> modeTheme.error
        WarningSeverity.HIGH -> AppColors.CombatOrange
        WarningSeverity.MEDIUM -> modeTheme.warning
        WarningSeverity.INFO -> modeTheme.primary
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = severityColor.copy(alpha = 0.15f)
        )
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .border(1.dp, severityColor.copy(alpha = pulseAlpha), RoundedCornerShape(10.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = severityColor,
                modifier = Modifier.size(20.dp)
            )

            Column {
                Text(
                    text = "${severity.name} ALERT",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = severityColor,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "$count anomal${if (count > 1) "ies" else "y"} detected",
                    fontSize = 11.sp,
                    color = Color.White
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════
// NODE DETAIL SHEET
// ═══════════════════════════════════════════════════════════════════

@Composable
fun NodeDetailSheet(
    node: MeshNodePosition,
    meshState: NetworkMeshState,
    capabilities: DeviceCapabilitiesManager.DeviceProfile,
    onDismiss: () -> Unit,
    pingResult: PingResult? = null,
    onPing: (String) -> Unit = {},
    onTraceRoute: (String) -> Unit = {}
) {
    val modeTheme = meshState.modeTheme

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable { onDismiss() }
    ) {
        Card(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp)
                .clickable(enabled = false) { },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (meshState.isSpecialMode) modeTheme.cardBackground else AppColors.CardBackground
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val statusColor = when (node.status) {
                            NodeStatus.ONLINE -> modeTheme.success
                            NodeStatus.IDLE -> modeTheme.warning
                            NodeStatus.CRITICAL -> modeTheme.error
                            NodeStatus.OFFLINE -> modeTheme.textMuted
                        }

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = 0.2f))
                                .border(2.dp, statusColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (node.type) {
                                    NodeType.HUMAN -> Icons.Outlined.Person
                                    NodeType.DEVICE -> Icons.Outlined.Devices
                                    NodeType.RELAY -> Icons.Outlined.Router
                                    NodeType.GATEWAY -> Icons.Outlined.Hub
                                },
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Column {
                            Text(
                                text = node.name,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = modeTheme.textPrimary
                            )
                            Text(
                                text = node.role.uppercase(),
                                fontSize = 11.sp,
                                color = modeTheme.tertiary,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = modeTheme.textSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NodeDetailMetric(
                        icon = Icons.Outlined.SignalCellularAlt,
                        label = "Signal",
                        value = "${(node.signalStrength * 100).toInt()}%",
                        color = getSignalColor(node.signalStrength),
                        modifier = Modifier.weight(1f)
                    )

                    NodeDetailMetric(
                        icon = Icons.Outlined.Speed,
                        label = "Latency",
                        value = "${node.latency}ms",
                        color = getLatencyColor(node.latency),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (node.batteryLevel != null) {
                        NodeDetailMetric(
                            icon = Icons.Outlined.BatteryFull,
                            label = "Battery",
                            value = "${node.batteryLevel}%",
                            color = getBatteryColor(node.batteryLevel),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    NodeDetailMetric(
                        icon = Icons.Outlined.CloudUpload,
                        label = "Bandwidth",
                        value = "${node.bandwidth.toInt()} KB/s",
                        color = modeTheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (node.distance != null && node.bearing != null) {
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NodeDetailMetric(
                            icon = Icons.Outlined.MyLocation,
                            label = "Distance",
                            value = "${node.distance.toInt()}km",
                            color = modeTheme.info,
                            modifier = Modifier.weight(1f)
                        )

                        NodeDetailMetric(
                            icon = Icons.Outlined.Explore,
                            label = "Bearing",
                            value = "${node.bearing.toInt()}°",
                            color = modeTheme.tertiary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = AppColors.BackgroundDark
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "CONNECTION INFO",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = modeTheme.textMuted,
                            letterSpacing = 1.2.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        InfoRow("Node ID", node.id)
                        InfoRow("Type", node.type.name)
                        InfoRow("Status", node.status.name)
                        InfoRow(
                            "Connected To",
                            if (node.connectedTo.isEmpty()) "Direct" else "${node.connectedTo.size} hops"
                        )
                        if (node.isGateway) {
                            InfoRow("Role", "Gateway Node", modeTheme.tertiary)
                        }
                    }
                }

                // Enhanced Info Row (AI Score, Transport, Gateway, Encryption)
                Spacer(modifier = Modifier.height(16.dp))

                EnhancedNodeInfoRow(
                    node = node,
                    meshState = meshState,
                    modeTheme = modeTheme
                )

                // Quick Actions (Ping, Trace Route)
                Spacer(modifier = Modifier.height(16.dp))

                NodeQuickActions(
                    node = node,
                    pingResult = pingResult,
                    onPing = onPing,
                    onTraceRoute = onTraceRoute,
                    meshState = meshState
                )
            }
        }
    }
}

@Composable
fun NodeDetailMetric(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
    ,
    modeTheme: ModeColorScheme) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.BackgroundDark
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Text(
                text = label,
                fontSize = 10.sp,
                color = modeTheme.textMuted,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = Color.White,
            modeTheme: ModeColorScheme) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = modeTheme.textSecondary
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ═══════════════════════════════════════════════════════════════════
// UTILITY FUNCTIONS
// ═══════════════════════════════════════════════════════════════════