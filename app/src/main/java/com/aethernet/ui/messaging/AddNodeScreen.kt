package com.aethernet.ui.messaging

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.aethernet.AppColors
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.DeviceProfile
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import com.aethernet.core.TransportType
import kotlinx.coroutines.delay

// ═══════════════════════════════════════════════════════════════════════════════
// DATA MODELS FOR ADD NODE
// ═══════════════════════════════════════════════════════════════════════════════

enum class DiscoveryMethod {
    AUTO_SCAN, MANUAL_CONNECT, QR_CODE, NFC
}

data class DiscoveredNode(
    val id: String,
    val name: String,
    val transport: TransportType,
    val signalStrength: Float,
    val distance: String
)

// ═══════════════════════════════════════════════════════════════════════════════
// ADD NODE SCREEN
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddNodeScreen(
    selectedMethod: DiscoveryMethod,
    onMethodSelect: (DiscoveryMethod) -> Unit,
    discoveredNodes: List<DiscoveredNode>,
    onNodeConnect: (String) -> Unit,
    onNavigateBack: () -> Unit,
    isScanning: Boolean,
    manualNodeId: String = "",
    onManualNodeIdChange: (String) -> Unit = {},
    onManualConnect: () -> Unit = {},
    error: String? = null,
    success: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }

    Scaffold(
        topBar = {
            AddNodeTopBar(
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
                SubtleBackgroundTexture()
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Discovery Methods
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            icon = Icons.Outlined.Radar,
                            title = "DISCOVERY METHOD"
                        )

                        DiscoveryMethodGrid(
                            selectedMethod = selectedMethod,
                            onMethodSelect = onMethodSelect,
                            deviceProfile = deviceProfile
                        )
                    }
                }

                // Manual Connect (if selected)
                if (selectedMethod == DiscoveryMethod.MANUAL_CONNECT) {
                    item {
                        ManualConnectCard(
                            nodeId = manualNodeId,
                            onNodeIdChange = onManualNodeIdChange,
                            onConnect = onManualConnect,
                            error = error,
                            success = success
                        )
                    }
                }

                // ═══════════════════════════════════════════════════════════════
                // ALWAYS VISIBLE: Scanning Radar (animates when active)
                // ═══════════════════════════════════════════════════════════════
                item {
                    ScanningIndicator(
                        deviceProfile = deviceProfile,
                        isActive = isScanning
                    )
                }

                // ═══════════════════════════════════════════════════════════════
                // ALWAYS VISIBLE: Discovered Nodes Section
                // ═══════════════════════════════════════════════════════════════
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            icon = Icons.Outlined.Devices,
                            title = if (discoveredNodes.isEmpty())
                                "DISCOVERED NODES"
                            else
                                "DISCOVERED NODES (${discoveredNodes.size})"
                        )

                        if (discoveredNodes.isEmpty()) {
                            EmptyNodesPlaceholder()
                        }
                    }
                }

                // Show discovered node cards when nodes are found
                if (discoveredNodes.isNotEmpty()) {
                    items(discoveredNodes) { node ->
                        DiscoveredNodeCard(
                            node = node,
                            onConnect = { onNodeConnect(node.id) },
                            deviceProfile = deviceProfile
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ADD NODE TOP BAR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun AddNodeTopBar(
    onNavigateBack: () -> Unit,
    deviceProfile: DeviceProfile
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        AppColors.CyanPrimary.copy(alpha = 0.9f),
                        AppColors.CyanPrimary.copy(alpha = 0.8f),
                        AppColors.CyanPrimary.copy(alpha = 0.7f)
                    )
                )
            )
            .drawBehind {
                // Bottom accent
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            AppColors.CyanPrimary.copy(alpha = 0.3f),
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
            IconButton(onClick = onNavigateBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = AppColors.TextPrimary
                )
            }

            Column(
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Text(
                    text = "Add New Node",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    ),
                    color = AppColors.TextPrimary
                )

                Text(
                    text = "Discover nearby AetherNet devices",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp
                    ),
                    color = AppColors.TextSecondary
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SECTION HEADER
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun SectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppColors.CyanPrimary,
            modifier = Modifier.size(14.dp)
        )

        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            ),
            color = AppColors.CyanPrimary
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DISCOVERY METHOD GRID
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun DiscoveryMethodGrid(
    selectedMethod: DiscoveryMethod,
    onMethodSelect: (DiscoveryMethod) -> Unit,
    deviceProfile: DeviceProfile
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MethodCard(
            method = DiscoveryMethod.AUTO_SCAN,
            icon = Icons.Outlined.Radar,
            label = "Auto Scan",
            description = "Nearby devices",
            isSelected = selectedMethod == DiscoveryMethod.AUTO_SCAN,
            onClick = { onMethodSelect(DiscoveryMethod.AUTO_SCAN) },
            deviceProfile = deviceProfile,
            modifier = Modifier.weight(1f)
        )

        MethodCard(
            method = DiscoveryMethod.MANUAL_CONNECT,
            icon = Icons.Outlined.Edit,
            label = "Manual",
            description = "Enter address",
            isSelected = selectedMethod == DiscoveryMethod.MANUAL_CONNECT,
            onClick = { onMethodSelect(DiscoveryMethod.MANUAL_CONNECT) },
            deviceProfile = deviceProfile,
            modifier = Modifier.weight(1f)
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MethodCard(
            method = DiscoveryMethod.QR_CODE,
            icon = Icons.Outlined.QrCode2,
            label = "QR Code",
            description = "Scan code",
            isSelected = selectedMethod == DiscoveryMethod.QR_CODE,
            onClick = { onMethodSelect(DiscoveryMethod.QR_CODE) },
            deviceProfile = deviceProfile,
            modifier = Modifier.weight(1f)
        )

        MethodCard(
            method = DiscoveryMethod.NFC,
            icon = Icons.Outlined.Nfc,
            label = "NFC",
            description = "Tap device",
            isSelected = selectedMethod == DiscoveryMethod.NFC,
            onClick = { onMethodSelect(DiscoveryMethod.NFC) },
            deviceProfile = deviceProfile,
            modifier = Modifier.weight(1f)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// METHOD CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun MethodCard(
    method: DiscoveryMethod,
    icon: ImageVector,
    label: String,
    description: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    deviceProfile: DeviceProfile,
    modifier: Modifier = Modifier
) {
    var shineOffset by remember { mutableStateOf(0f) }

    // Soft shine animation
    if (deviceProfile.tier >= PerformanceTier.MEDIUM) {
        LaunchedEffect(method) {
            delay((method.ordinal * 500).toLong())
            while (true) {
                animate(
                    initialValue = -1.5f,
                    targetValue = 2f,
                    animationSpec = tween(7000, easing = EaseInOut)
                ) { value, _ ->
                    shineOffset = value
                }
                delay(3000)
            }
        }
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .height(100.dp)
            .shadow(
                elevation = if (isSelected) 3.dp else 1.dp,
                shape = RoundedCornerShape(12.dp),
                ambientColor = AppColors.CyanPrimary.copy(alpha = 0.1f)
            ),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) AppColors.CyanPrimary.copy(alpha = 0.8f) else AppColors.CardBackground
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.horizontalGradient(
                        colors = if (isSelected) {
                            listOf(
                                AppColors.CyanPrimary.copy(alpha = 0.9f),
                                AppColors.CyanPrimary.copy(alpha = 0.8f),
                                AppColors.CyanPrimary.copy(alpha = 0.75f)
                            )
                        } else {
                            listOf(
                                AppColors.CardBackground,
                                AppColors.BackgroundSecondary,
                                AppColors.CardBackground
                            )
                        }
                    )
                )
                .then(
                    if (deviceProfile.tier >= PerformanceTier.MEDIUM) {
                        Modifier.drawWithContent {
                            drawContent()

                            val shineWidth = size.width * 0.6f
                            val shineStart = size.width * shineOffset

                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        AppColors.CyanPrimary.copy(alpha = 0.02f),
                                        AppColors.CyanPrimary.copy(alpha = 0.06f),
                                        AppColors.CyanPrimary.copy(alpha = 0.02f),
                                        Color.Transparent
                                    ),
                                    startX = shineStart,
                                    endX = shineStart + shineWidth
                                )
                            )

                            // Top accent
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        AppColors.CyanPrimary.copy(alpha = 0.3f),
                                        Color.Transparent
                                    )
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 2.dp.toPx()
                            )
                        }
                    } else Modifier
                )
                .border(
                    width = 1.5.dp,
                    color = if (isSelected) AppColors.CyanPrimary.copy(alpha = 0.4f) else AppColors.CyanPrimary.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(12.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    AppColors.CyanPrimary.copy(alpha = 0.15f),
                                    AppColors.CyanPrimary.copy(alpha = 0.1f)
                                )
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .border(
                            width = 1.dp,
                            color = AppColors.CyanPrimary.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (isSelected) AppColors.AccentBlue else AppColors.CyanPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (isSelected) AppColors.TextPrimary else AppColors.TextSecondary
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp
                    ),
                    color = AppColors.TextMuted
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// MANUAL CONNECT CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ManualConnectCard(
    nodeId: String = "",
    onNodeIdChange: (String) -> Unit = {},
    onConnect: () -> Unit = {},
    error: String? = null,
    success: String? = null
) {
    var nodeName by remember { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.CardBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            AppColors.CardBackground,
                            AppColors.BackgroundSecondary,
                            AppColors.CardBackground
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    color = AppColors.CyanPrimary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Node ID
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = "NODE ID",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    ),
                    color = AppColors.TextSecondary
                )

                BasicTextField(
                    value = nodeId,
                    onValueChange = onNodeIdChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = AppColors.CardBackground.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (error != null) AppColors.ThreatHigh.copy(alpha = 0.5f)
                            else AppColors.CyanPrimary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .padding(11.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = AppColors.TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    ),
                    decorationBox = { innerTextField ->
                        if (nodeId.isEmpty()) {
                            Text(
                                text = "e.g., 0x4F2A8B3C",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 12.sp,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                ),
                                color = AppColors.TextMuted
                            )
                        }
                        innerTextField()
                    }
                )

                // Error message
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = AppColors.ThreatHigh
                    )
                }

                // Success message
                success?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = AppColors.MeshActive
                    )
                }
            }

            // Node Name
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = "NODE NAME (OPTIONAL)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    ),
                    color = AppColors.TextSecondary
                )

                BasicTextField(
                    value = nodeName,
                    onValueChange = { nodeName = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = AppColors.CardBackground.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .border(
                            width = 1.5.dp,
                            color = AppColors.CyanPrimary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .padding(11.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = AppColors.TextPrimary,
                        fontSize = 12.sp
                    ),
                    decorationBox = { innerTextField ->
                        if (nodeName.isEmpty()) {
                            Text(
                                text = "Friendly name",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = AppColors.TextMuted
                            )
                        }
                        innerTextField()
                    }
                )
            }

            // Connect Button
            Button(
                onClick = onConnect,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(9.dp),
                enabled = nodeId.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent
                ),
                contentPadding = PaddingValues(0.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = if (nodeId.isNotBlank()) listOf(
                                    AppColors.GreenSuccess,
                                    AppColors.GreenSuccessDark
                                ) else listOf(
                                    AppColors.TextMuted.copy(alpha = 0.5f),
                                    AppColors.TextMuted.copy(alpha = 0.4f)
                                )
                            )
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (nodeId.isNotBlank()) AppColors.CyanPrimary.copy(alpha = 0.3f)
                            else Color.Gray.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(9.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = "Connect",
                            tint = if (nodeId.isNotBlank()) AppColors.TextPrimary else Color.Gray,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Connect",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (nodeId.isNotBlank()) AppColors.TextPrimary else Color.Gray
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SCANNING INDICATOR - ALWAYS VISIBLE, ANIMATES WHEN ACTIVE
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ScanningIndicator(
    deviceProfile: DeviceProfile,
    isActive: Boolean = false
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scanning")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isActive) 2000 else 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = if (isActive) 0.5f else 0.2f,
        targetValue = if (isActive) 1f else 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.CardBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            AppColors.CardBackground,
                            AppColors.BackgroundSecondary,
                            AppColors.CardBackground
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    color = if (isActive)
                        AppColors.CyanPrimary.copy(alpha = 0.3f)
                    else
                        AppColors.CyanPrimary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Rotating scan animation
            Box(
                modifier = Modifier.size(80.dp),
                contentAlignment = Alignment.Center
            ) {
                if (deviceProfile.tier >= PerformanceTier.MEDIUM) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                rotationZ = rotation
                                alpha = if (isActive) 1f else 0.4f
                            }
                    ) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    AppColors.CyanPrimary.copy(alpha = 0.7f),
                                    Color.Transparent
                                )
                            ),
                            startAngle = 0f,
                            sweepAngle = 120f,
                            useCenter = false,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Outlined.Radar,
                    contentDescription = "Scanning",
                    tint = AppColors.CyanPrimary.copy(alpha = if (isActive) pulseAlpha else 0.4f),
                    modifier = Modifier.size(32.dp)
                )
            }

            Text(
                text = if (isActive) "Scanning for nodes..." else "Radar Standby",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (isActive) AppColors.AccentBlue else AppColors.TextMuted
            )

            Text(
                text = if (isActive)
                    "Searching nearby devices via all available transports"
                else
                    "Select a discovery method to begin scanning",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                ),
                color = AppColors.TextMuted
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// EMPTY NODES PLACEHOLDER - ALWAYS VISIBLE WHEN NO NODES
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun EmptyNodesPlaceholder() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(11.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.CardBackground.copy(alpha = 0.5f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .border(
                    width = 1.dp,
                    color = AppColors.CyanPrimary.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(11.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DevicesOther,
                    contentDescription = null,
                    tint = AppColors.TextMuted.copy(alpha = 0.5f),
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "No nodes discovered yet",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = AppColors.TextMuted.copy(alpha = 0.6f)
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DISCOVERED NODE CARD
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun DiscoveredNodeCard(
    node: DiscoveredNode,
    onConnect: () -> Unit,
    deviceProfile: DeviceProfile
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
            .shadow(
                elevation = 1.dp,
                shape = RoundedCornerShape(11.dp)
            ),
        shape = RoundedCornerShape(11.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.CardBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            AppColors.CardBackground,
                            AppColors.BackgroundSecondary,
                            AppColors.CardBackground
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    color = AppColors.CyanPrimary.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(11.dp)
                )
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AppColors.CyanPrimary.copy(alpha = 0.2f),
                                AppColors.CyanPrimary.copy(alpha = 0.15f)
                            )
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .border(
                        width = 1.5.dp,
                        color = AppColors.CyanPrimary.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Devices,
                    contentDescription = "Node",
                    tint = AppColors.CyanPrimary,
                    modifier = Modifier.size(22.dp)
                )

                // Signal strength indicator
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(14.dp)
                        .background(
                            color = AppColors.MeshActive,
                            shape = CircleShape
                        )
                        .border(
                            width = 2.dp,
                            color = AppColors.BackgroundDark,
                            shape = CircleShape
                        )
                )
            }

            // Node info
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = AppColors.TextPrimary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Transport badge
                    val transportColor = when (node.transport) {
                        TransportType.WIFI_DIRECT -> AppColors.AccentBlue
                        TransportType.BLUETOOTH_LE -> AppColors.BluePrimary
                        TransportType.NEARBY_CONNECTIONS -> AppColors.MeshActive
                        else -> AppColors.TextMuted
                    }

                    Box(
                        modifier = Modifier
                            .height(16.dp)
                            .background(
                                color = transportColor.copy(alpha = 0.06f),
                                shape = RoundedCornerShape(4.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = transportColor.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(4.dp)
                            )
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = node.transport.name.replace('_', ' '),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = transportColor
                        )
                    }

                    Text(
                        text = "• ${node.distance}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = AppColors.TextMuted
                    )
                }
            }

            // Connect button
            Button(
                onClick = onConnect,
                modifier = Modifier
                    .height(32.dp)
                    .widthIn(min = 80.dp),
                shape = RoundedCornerShape(7.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent
                ),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    AppColors.GreenSuccess,
                                    AppColors.GreenSuccessDark
                                )
                            )
                        )
                        .border(
                            width = 1.5.dp,
                            color = AppColors.CyanPrimary.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(7.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Connect",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AppColors.AccentBlue
                    )
                }
            }
        }
    }
}