package com.aethernet.ui.discovery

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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.AppColors
import com.aethernet.CombatTheme
import com.aethernet.ModeColorScheme
import com.aethernet.combat.CombatMode
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.core.TransportType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * DISCOVERY CONTROL PANEL - COMMAND CENTER UI
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Cyberpunk-styled control interface for network operations.
 * Matches HomeScreen aesthetic with neon accents and dark backgrounds.
 */

// ═══════════════════════════════════════════════════════════════════════════════
// MAIN CONTROL PANEL (Container for all controls)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NetworkControlPanel(
    state: ControlPanelState,
    onToggleCombatMode: () -> Unit,
    onSetDiscoveryMode: (MeshDiscoveryService.ServiceDiscoveryMode) -> Unit,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Get theme from centralized system
    val modeTheme = CombatTheme.forMode(state.combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(state.combatMode)
    val accentColor = modeTheme.primary
    val bgColor = if (isSpecialMode) modeTheme.background else Color(0xFF050A10)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.6f),
                            accentColor.copy(alpha = 0.1f),
                            accentColor.copy(alpha = 0.6f)
                        )
                    ),
                    shape = RoundedCornerShape(20.dp)
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with title and device tier
            ControlPanelHeader(
                deviceTier = state.deviceTier,
                combatMode = state.combatMode
            )

            // Transport Status Strip
            TransportStatusStrip(
                transportStatus = state.transportStatus,
                activeTransports = state.activeTransports,
                combatMode = state.combatMode,
                modeTheme = modeTheme
            )

            // Live Metrics Bar
            LiveMetricsBar(
                metrics = state.metrics,
                energy = state.energy,
                combatMode = state.combatMode
            )

            // AI + Motion + Health Row
            StatusIndicatorsRow(
                aiStatus = state.aiStatus,
                motion = state.motion,
                partition = state.partition,
                combatMode = state.combatMode,
                modeTheme = modeTheme
            )

            // Mode Selector Row
            ModeControlRow(
                discoveryMode = state.discovery.mode,
                combatMode = state.combatMode,
                isDiscoveryRunning = state.discovery.isRunning,
                onSetDiscoveryMode = onSetDiscoveryMode,
                onToggleCombatMode = onToggleCombatMode,
                onStartDiscovery = onStartDiscovery,
                onStopDiscovery = onStopDiscovery
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONTROL PANEL HEADER
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ControlPanelHeader(
    deviceTier: DeviceCapabilitiesManager.PerformanceTier,
    combatMode: CombatMode
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val accentColor = modeTheme.primary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Animated radar icon - speed adjusted by mode
            val rotation = rememberInfiniteTransition(label = "radar")
            val angle by rotation.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween((3000 / modeTheme.animationSpeed).toInt(), easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "radarSpin"
            )

            Icon(
                imageVector = Icons.Outlined.Radar,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier
                    .size(24.dp)
                    .rotate(angle)
            )

            Text(
                text = "NETWORK CONTROL",
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 2.sp
            )
        }

        // Device Tier Badge
        DeviceTierBadge(tier = deviceTier, combatMode = combatMode, modeTheme = modeTheme)
    }
}

@Composable
fun DeviceTierBadge(
    tier: DeviceCapabilitiesManager.PerformanceTier,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme
) {
    val (label, color, icon) = when (tier) {
        DeviceCapabilitiesManager.PerformanceTier.HIGH -> Triple("HIGH", modeTheme.success, Icons.Filled.Bolt)
        DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> Triple("MED", modeTheme.primary, Icons.Filled.Speed)
        DeviceCapabilitiesManager.PerformanceTier.LOW -> Triple("LOW", modeTheme.warning, Icons.Filled.BatterySaver)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            letterSpacing = 1.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// TRANSPORT STATUS STRIP
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun TransportStatusStrip(
    transportStatus: Map<TransportType, TransportStatus>,
    activeTransports: Set<TransportType>,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme
) {
    val transports = listOf(
        Triple(TransportType.BLUETOOTH_LE, "BLE", Icons.Filled.Bluetooth),
        Triple(TransportType.WIFI_DIRECT, "WiFi", Icons.Filled.Wifi),
        Triple(TransportType.NEARBY_CONNECTIONS, "Nearby", Icons.Filled.NearMe),
        Triple(TransportType.WIFI_AWARE, "Aware", Icons.Filled.Sensors)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0F15))
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        transports.forEach { (type, label, icon) ->
            val isActive = activeTransports.contains(type)
            val status = transportStatus[type]

            TransportIndicator(
                label = label,
                icon = icon,
                isActive = isActive,
                health = status?.health ?: 0f,
                combatMode = combatMode
            )
        }
    }
}

@Composable
fun TransportIndicator(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    health: Float,
    combatMode: CombatMode
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)
    val activeColor = if (isSpecialMode) modeTheme.primary else modeTheme.success
    val inactiveColor = modeTheme.textMuted
    val color = if (isActive) activeColor else inactiveColor

    val pulseAnim = rememberInfiniteTransition(label = "pulse$label")
    val pulse by pulseAnim.animateFloat(
        initialValue = 1f,
        targetValue = if (isActive) 1.2f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween((1000 / modeTheme.animationSpeed).toInt()),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .scale(if (isActive) pulse else 1f)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.15f))
                .border(2.dp, color.copy(alpha = if (isActive) 0.8f else 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = color,
                modifier = Modifier.size(18.dp)
            )
        }

        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            letterSpacing = 0.5.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// LIVE METRICS BAR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun LiveMetricsBar(
    metrics: LiveMetrics,
    energy: EnergyStatus,
    combatMode: CombatMode
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val accentColor = modeTheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.05f),
                        accentColor.copy(alpha = 0.1f),
                        accentColor.copy(alpha = 0.05f)
                    )
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Latency
        MetricChip(
            icon = Icons.Outlined.Speed,
            value = "${metrics.latencyMs}",
            unit = "ms",
            color = getLatencyColor(metrics.latencyMs, modeTheme),
            modeTheme = modeTheme
        )

        // Success Rate
        MetricChip(
            icon = Icons.Outlined.CheckCircle,
            value = "${metrics.successRate}",
            unit = "%",
            color = getSuccessColor(metrics.successRate, modeTheme),
            modeTheme = modeTheme
        )

        // Throughput
        MetricChip(
            icon = Icons.Outlined.SwapVert,
            value = "${metrics.throughputKbps.toInt()}",
            unit = "KB/s",
            color = accentColor,
            modeTheme = modeTheme
        )

        // Battery
        BatteryChip(
            percent = energy.batteryPercent,
            isCharging = energy.isCharging,
            isCritical = energy.isCritical,
            modeTheme = modeTheme
        )

        // Temperature
        TemperatureChip(
            tempC = energy.temperatureC,
            combatMode = combatMode,
            modeTheme = modeTheme
        )
    }
}

@Composable
fun MetricChip(
    icon: ImageVector,
    value: String,
    unit: String,
    color: Color,
    modeTheme: ModeColorScheme
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = unit,
            fontSize = 9.sp,
            color = color.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun BatteryChip(
    percent: Int,
    isCharging: Boolean,
    isCritical: Boolean,
    modeTheme: ModeColorScheme
) {
    val color = when {
        isCritical -> modeTheme.error
        percent < 20 -> modeTheme.primary
        percent < 50 -> modeTheme.warning
        else -> modeTheme.success
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isCharging) Icons.Filled.BatteryChargingFull
            else if (percent < 20) Icons.Filled.BatteryAlert
            else Icons.Filled.BatteryFull,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = "$percent%",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
fun TemperatureChip(
    tempC: Float,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme
) {
    val color = when {
        tempC > 45 -> modeTheme.error
        tempC > 38 -> modeTheme.primary
        tempC > 32 -> modeTheme.warning
        else -> modeTheme.success
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Thermostat,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = "${tempC.toInt()}°",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STATUS INDICATORS ROW (AI, Motion, Partition)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun StatusIndicatorsRow(
    aiStatus: AiNetworkStatus,
    motion: MotionStatus,
    partition: PartitionStatus,
    combatMode: CombatMode,
    modeTheme: ModeColorScheme
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // AI Network Status
        AiStatusCard(
            status = aiStatus,
            combatMode = combatMode,
            modifier = Modifier.weight(1f),
            modeTheme = modeTheme
        )

        // Motion Status
        MotionStatusCard(
            motion = motion,
            combatMode = combatMode,
            modifier = Modifier.weight(1f),
            modeTheme = modeTheme
        )

        // Partition Status
        PartitionStatusCard(
            partition = partition,
            combatMode = combatMode,
            modifier = Modifier.weight(1f),
            modeTheme = modeTheme
        )
    }
}

@Composable
fun AiStatusCard(
    status: AiNetworkStatus,
    combatMode: CombatMode,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    val color = when {
        status.isDegraded -> modeTheme.error
        status.congestion > 0.7f -> modeTheme.primary
        status.congestion > 0.4f -> modeTheme.warning
        else -> modeTheme.success
    }

    val scenarioLabel = when (status.scenario) {
        com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.NORMAL -> "STABLE"
        com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.CONGESTED -> "BUSY"
        com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.PARTITION_RISK -> "WEAK"
        com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.GATEWAY_UNSTABLE -> "UNSTABLE"
        com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.POWER_SAVING -> "SAVING"
        com.aethernet.ai.AdaptiveIntelligenceEngine.NetworkScenario.EMERGENCY -> "THREAT"
        else -> "..."
    }

    StatusCard(
        icon = Icons.Outlined.Psychology,
        label = "AI",
        value = scenarioLabel,
        color = color,
        modifier = modifier,
        modeTheme = modeTheme
    )
}

@Composable
fun MotionStatusCard(
    motion: MotionStatus,
    combatMode: CombatMode,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    val (icon, label, color) = when {
        motion.isVehicle -> Triple(Icons.Outlined.DirectionsCar, "VEHICLE", modeTheme.primary)
        motion.isWalking -> Triple(Icons.Outlined.DirectionsWalk, "WALKING", modeTheme.primary)
        motion.isStationary -> Triple(Icons.Outlined.LocationOn, "STATIC", modeTheme.success)
        else -> Triple(Icons.Outlined.QuestionMark, "?", modeTheme.textMuted)
    }

    StatusCard(
        icon = icon,
        label = "MOTION",
        value = label,
        color = if (motion.confidence > 0.5f) color else modeTheme.textMuted,
        modifier = modifier,
        modeTheme = modeTheme
    )
}

@Composable
fun PartitionStatusCard(
    partition: PartitionStatus,
    combatMode: CombatMode,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    val color = when {
        partition.isPartitioned -> modeTheme.error
        partition.unreachableNodes > 0 -> modeTheme.primary
        else -> modeTheme.success
    }

    val value = if (partition.isPartitioned) {
        "${partition.totalPartitions} SPLIT"
    } else {
        "${partition.reachableNodes} OK"
    }

    StatusCard(
        icon = if (partition.isPartitioned) Icons.Outlined.CallSplit else Icons.Outlined.Hub,
        label = "MESH",
        value = value,
        color = color,
        modifier = modifier,
        modeTheme = modeTheme
    )
}

@Composable
fun StatusCard(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    modeTheme: ModeColorScheme
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            textAlign = TextAlign.Center
        )
        Text(
            text = label,
            fontSize = 8.sp,
            color = modeTheme.textMuted,
            letterSpacing = 1.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// MODE CONTROL ROW
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ModeControlRow(
    discoveryMode: MeshDiscoveryService.ServiceDiscoveryMode,
    combatMode: CombatMode,
    isDiscoveryRunning: Boolean,
    onSetDiscoveryMode: (MeshDiscoveryService.ServiceDiscoveryMode) -> Unit,
    onToggleCombatMode: () -> Unit,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit
) {
    val isCombat = combatMode != CombatMode.NORMAL

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Discovery Mode Selector
        DiscoveryModeSelector(
            currentMode = discoveryMode,
            isRunning = isDiscoveryRunning,
            combatMode = combatMode,
            onModeSelected = onSetDiscoveryMode,
            modifier = Modifier.weight(1f)
        )

        // Scan Button
        ScanControlButton(
            isRunning = isDiscoveryRunning,
            combatMode = combatMode,
            onStart = onStartDiscovery,
            onStop = onStopDiscovery
        )

        // Combat Mode Toggle
        CombatModeButton(
            isActive = isCombat,
            mode = combatMode,
            onToggle = onToggleCombatMode
        )
    }
}

@Composable
fun DiscoveryModeSelector(
    currentMode: MeshDiscoveryService.ServiceDiscoveryMode,
    isRunning: Boolean,
    combatMode: CombatMode,
    onModeSelected: (MeshDiscoveryService.ServiceDiscoveryMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(combatMode)

    val modes = listOf(
        MeshDiscoveryService.ServiceDiscoveryMode.IDLE to "IDLE",
        MeshDiscoveryService.ServiceDiscoveryMode.ACTIVE to "ACTIVE",
        MeshDiscoveryService.ServiceDiscoveryMode.COMBAT to "COMBAT"
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A0F15))
            .border(1.dp, modeTheme.textMuted.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        modes.forEach { (mode, label) ->
            val isSelected = currentMode == mode
            val color = when {
                mode == MeshDiscoveryService.ServiceDiscoveryMode.COMBAT -> modeTheme.primary
                isSelected && isSpecialMode -> modeTheme.primary
                isSelected -> modeTheme.primary
                else -> modeTheme.textMuted
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) color.copy(alpha = 0.2f) else Color.Transparent)
                    .clickable { onModeSelected(mode) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = color,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

@Composable
fun ScanControlButton(
    isRunning: Boolean,
    combatMode: CombatMode,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val modeTheme = CombatTheme.forMode(combatMode)
    val color = modeTheme.primary

    val rotation = rememberInfiniteTransition(label = "scanRotation")
    val angle by rotation.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween((1500 / modeTheme.animationSpeed).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotate"
    )

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
                if (isRunning) color.copy(alpha = 0.2f)
                else Color(0xFF0A0F15)
            )
            .border(2.dp, color.copy(alpha = if (isRunning) 0.8f else 0.4f), CircleShape)
            .clickable { if (isRunning) onStop() else onStart() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
            contentDescription = if (isRunning) "Stop" else "Start",
            tint = color,
            modifier = Modifier
                .size(22.dp)
                .then(if (isRunning) Modifier.rotate(angle) else Modifier)
        )
    }
}

@Composable
fun CombatModeButton(
    isActive: Boolean,
    mode: CombatMode,
    onToggle: () -> Unit
) {
    val modeTheme = CombatTheme.forMode(mode)
    val pulseAnim = rememberInfiniteTransition(label = "combatPulse")
    val pulse by pulseAnim.animateFloat(
        initialValue = 1f,
        targetValue = if (isActive) 1.1f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = Modifier
            .size(44.dp)
            .scale(pulse)
            .clip(CircleShape)
            .background(
                if (isActive) AppColors.CombatRed.copy(alpha = 0.3f)
                else Color(0xFF0A0F15)
            )
            .border(
                width = 2.dp,
                brush = if (isActive) {
                    Brush.linearGradient(
                        colors = listOf(AppColors.CombatRed, modeTheme.primary)
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(modeTheme.textMuted.copy(alpha = 0.4f), modeTheme.textMuted.copy(alpha = 0.4f))
                    )
                },
                shape = CircleShape
            )
            .clickable { onToggle() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Bolt,
            contentDescription = "Combat Mode",
            tint = if (isActive) modeTheme.primary else modeTheme.textMuted,
            modifier = Modifier.size(24.dp)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// COMPACT MINI CONTROL BAR (For header area)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MiniControlBar(
    state: ControlPanelState,
    onToggleCombatMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val modeTheme = CombatTheme.forMode(state.combatMode)
    val isSpecialMode = CombatTheme.isSpecialMode(state.combatMode)
    val accentColor = modeTheme.primary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0F15).copy(alpha = 0.9f))
            .border(1.dp, accentColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Transport dots
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                TransportType.BLUETOOTH_LE to "B",
                TransportType.WIFI_DIRECT to "W",
                TransportType.NEARBY_CONNECTIONS to "N"
            ).forEach { (type, letter) ->
                val isActive = state.activeTransports.contains(type)
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) accentColor.copy(alpha = 0.3f)
                            else Color.Transparent
                        )
                        .border(
                            1.dp,
                            if (isActive) accentColor else modeTheme.textMuted.copy(alpha = 0.3f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = letter,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) accentColor else modeTheme.textMuted
                    )
                }
            }
        }

        // Quick metrics
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "${state.metrics.latencyMs}ms",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = getLatencyColor(state.metrics.latencyMs, modeTheme)
            )
            Text(
                text = "${state.metrics.successRate}%",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = getSuccessColor(state.metrics.successRate, modeTheme)
            )
            Text(
                text = "${state.energy.batteryPercent}%",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (state.energy.isCritical) modeTheme.error else modeTheme.success
            )
        }

        // Combat toggle mini
        Icon(
            imageVector = Icons.Filled.Bolt,
            contentDescription = "Combat",
            tint = if (isSpecialMode) modeTheme.primary else modeTheme.textMuted,
            modifier = Modifier
                .size(20.dp)
                .clickable { onToggleCombatMode() }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// HELPER FUNCTIONS
// ═══════════════════════════════════════════════════════════════════════════════

fun getLatencyColor(latencyMs: Int,
                    modeTheme: ModeColorScheme): Color = when {
    latencyMs < 50 -> modeTheme.success
    latencyMs < 100 -> modeTheme.primary
    latencyMs < 200 -> modeTheme.warning
    else -> modeTheme.error
}

fun getSuccessColor(rate: Int,
                    modeTheme: ModeColorScheme): Color = when {
    rate >= 95 -> modeTheme.success
    rate >= 80 -> modeTheme.primary
    rate >= 60 -> modeTheme.warning
    else -> modeTheme.error
}