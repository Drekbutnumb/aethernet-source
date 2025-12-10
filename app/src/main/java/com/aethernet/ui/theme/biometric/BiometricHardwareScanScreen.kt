package com.aethernet.ui.biometric

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.aethernet.AetherNetColors
import com.aethernet.core.DeviceCapabilitiesManager
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

enum class ScanStage {
    INITIALIZING,
    SCANNING_HARDWARE,
    ANALYZING_PERFORMANCE,
    CALIBRATING_GRAPHICS,
    COMPLETE
}

@Composable
fun BiometricHardwareScanScreen(
    navController: NavController,
    onScanComplete: (DeviceCapabilitiesManager.DeviceProfile) -> Unit
) {
    val context = LocalContext.current
    var scanStage by remember { mutableStateOf(ScanStage.INITIALIZING) }
    var detectedProfile by remember { mutableStateOf<DeviceCapabilitiesManager.DeviceProfile?>(null) }
    var scanProgress by remember { mutableFloatStateOf(0f) }

    // Perform hardware detection
    LaunchedEffect(Unit) {
        delay(1000) // Initial delay for visual effect

        // Stage 1: Initializing
        scanStage = ScanStage.INITIALIZING
        delay(800)

        // Stage 2: Scanning Hardware
        scanStage = ScanStage.SCANNING_HARDWARE
        for (i in 1..25) {
            scanProgress = i / 100f
            delay(40)
        }

        // Detect hardware in background
        // ... inside your LaunchedEffect ...

// Detect hardware in background
// This ONE call runs your new public function, which
// handles both detecting AND saving internally.
        val profile = DeviceCapabilitiesManager.runHardwareScanAndSave(context) // <-- FIXED

// ... (other stages) ...

// You can now DELETE the old saveProfile(profile) call
// because 'runHardwareScanAndSave' already does it!

        // Stage 3: Analyzing Performance
        scanStage = ScanStage.ANALYZING_PERFORMANCE
        for (i in 26..60) {
            scanProgress = i / 100f
            delay(30)
        }

        // Stage 4: Calibrating Graphics
        scanStage = ScanStage.CALIBRATING_GRAPHICS
        for (i in 61..100) {
            scanProgress = i / 100f
            delay(25)
        }

        // Stage 5: Complete
        scanStage = ScanStage.COMPLETE
        detectedProfile = profile

        // Save profile


        delay(1500)
        onScanComplete(profile)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AetherNetColors.DarkBg)
    ) {
        // Animated background
        AnimatedScanBackground(scanStage, scanProgress)

        // Main content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Biometric scanner visualization
            BiometricScannerVisual(
                scanStage = scanStage,
                progress = scanProgress
            )

            Spacer(modifier = Modifier.height(48.dp))

            // Stage information
            ScanStageInfo(
                scanStage = scanStage,
                progress = scanProgress
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Hardware detection details
            if (scanStage != ScanStage.INITIALIZING) {
                HardwareDetectionDetails(
                    scanStage = scanStage,
                    profile = detectedProfile
                )
            }

            Spacer(modifier = Modifier.height(48.dp))

            // Progress indicator
            LinearProgressIndicator(
                progress = { scanProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = when (scanStage) {
                    ScanStage.COMPLETE -> AetherNetColors.GreenSuccess
                    else -> AetherNetColors.CyanPrimary
                },
                trackColor = AetherNetColors.BorderColor,
            )
        }
    }
}

@Composable
fun AnimatedScanBackground(scanStage: ScanStage, progress: Float) {
    val infiniteTransition = rememberInfiniteTransition(label = "bgAnimation")

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(20000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Rotating gradient orbs
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2
            val centerY = size.height / 2
            val radius = size.minDimension / 3

            // Draw rotating scan lines
            rotate(rotation) {
                for (i in 0..5) {
                    val angle = (i * 60f) * (PI / 180f).toFloat()
                    val x = centerX + cos(angle) * radius
                    val y = centerY + sin(angle) * radius

                    drawCircle(
                        color = AetherNetColors.CyanPrimary.copy(alpha = 0.1f),
                        radius = 100f + (progress * 50f),
                        center = Offset(x, y)
                    )
                }
            }
        }

        // Pulsing corner accents
        listOf(
            Alignment.TopStart to 0f,
            Alignment.TopEnd to 90f,
            Alignment.BottomEnd to 180f,
            Alignment.BottomStart to 270f
        ).forEach { (alignment, baseRotation) ->
            Box(
                modifier = Modifier
                    .align(alignment)
                    .offset(
                        x = if (alignment.toString().contains("End")) (-32).dp else 32.dp,
                        y = if (alignment.toString().contains("Bottom")) (-32).dp else 32.dp
                    )
                    .size(80.dp)
                    .rotate(baseRotation + (rotation / 4))
                    .alpha(0.15f)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val path = Path().apply {
                        moveTo(0f, size.height / 2)
                        lineTo(size.width / 2, 0f)
                        lineTo(size.width, size.height / 2)
                    }
                    drawPath(
                        path = path,
                        color = AetherNetColors.BluePrimary,
                        style = Stroke(width = 3f, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

@Composable
fun BiometricScannerVisual(scanStage: ScanStage, progress: Float) {
    val infiniteTransition = rememberInfiniteTransition(label = "scannerAnimation")

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ringRotation"
    )

    Box(
        modifier = Modifier.size(280.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer glow ring
        Box(
            modifier = Modifier
                .size((280 * pulseScale).dp)
                .clip(CircleShape)
                .alpha(0.3f)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            AetherNetColors.CyanPrimary.copy(alpha = 0.4f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Rotating scanner rings
        Canvas(
            modifier = Modifier
                .size(240.dp)
                .rotate(ringRotation)
        ) {
            val centerX = size.width / 2
            val centerY = size.height / 2

            // Draw multiple concentric rings
            for (i in 1..3) {
                val radius = (size.minDimension / 2) * (i / 3.5f)
                val alpha = (1f - (i / 4f)) * progress

                drawCircle(
                    color = AetherNetColors.CyanPrimary.copy(alpha = alpha),
                    radius = radius,
                    center = Offset(centerX, centerY),
                    style = Stroke(width = 2f)
                )
            }

            // Draw scanning arc
            val sweepAngle = 120f
            val startAngle = (ringRotation + 90f) % 360f

            drawArc(
                color = AetherNetColors.CyanLight.copy(alpha = 0.8f),
                startAngle = startAngle,
                sweepAngle = sweepAngle * progress,
                useCenter = false,
                style = Stroke(width = 4f, cap = StrokeCap.Round),
                size = size
            )
        }

        // Central hexagon
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(AetherNetColors.CardBg)
                .then(
                    if (scanStage == ScanStage.COMPLETE) {
                        Modifier.background(
                            Brush.radialGradient(
                                colors = listOf(
                                    AetherNetColors.GreenSuccess.copy(alpha = 0.3f),
                                    AetherNetColors.CardBg
                                )
                            )
                        )
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            // Hexagonal scanner pattern
            Canvas(modifier = Modifier.size(100.dp)) {
                val centerX = size.width / 2
                val centerY = size.height / 2
                val hexRadius = size.minDimension / 2.5f

                val path = Path().apply {
                    for (i in 0..5) {
                        val angle = (i * 60f - 30f) * (PI / 180f).toFloat()
                        val x = centerX + cos(angle) * hexRadius
                        val y = centerY + sin(angle) * hexRadius
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }

                drawPath(
                    path = path,
                    color = if (scanStage == ScanStage.COMPLETE)
                        AetherNetColors.GreenSuccess
                    else
                        AetherNetColors.CyanPrimary,
                    style = Stroke(width = 3f)
                )

                // Inner scanning lines
                if (scanStage != ScanStage.COMPLETE) {
                    for (i in 0..2) {
                        val y = centerY - hexRadius + (i * hexRadius * 0.7f)
                        val lineAlpha = if (y / size.height <= progress) 0.6f else 0.1f

                        drawLine(
                            color = AetherNetColors.CyanLight.copy(alpha = lineAlpha),
                            start = Offset(centerX - hexRadius / 2, y),
                            end = Offset(centerX + hexRadius / 2, y),
                            strokeWidth = 2f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            // Center indicator
            if (scanStage == ScanStage.COMPLETE) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(AetherNetColors.GreenSuccess),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✓",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(AetherNetColors.CyanPrimary)
                )
            }
        }
    }
}

@Composable
fun ScanStageInfo(scanStage: ScanStage, progress: Float) {
    val stageText = when (scanStage) {
        ScanStage.INITIALIZING -> "Initializing Systems"
        ScanStage.SCANNING_HARDWARE -> "Scanning Hardware"
        ScanStage.ANALYZING_PERFORMANCE -> "Analyzing Performance"
        ScanStage.CALIBRATING_GRAPHICS -> "Calibrating Graphics"
        ScanStage.COMPLETE -> "Scan Complete"
    }

    val stageDescription = when (scanStage) {
        ScanStage.INITIALIZING -> "Preparing biometric sensors"
        ScanStage.SCANNING_HARDWARE -> "Detecting CPU, memory, and GPU capabilities"
        ScanStage.ANALYZING_PERFORMANCE -> "Calculating optimal performance settings"
        ScanStage.CALIBRATING_GRAPHICS -> "Configuring visual effects and animations"
        ScanStage.COMPLETE -> "Device profile configured successfully"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stageText,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = if (scanStage == ScanStage.COMPLETE)
                AetherNetColors.GreenSuccess
            else
                AetherNetColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stageDescription,
            fontSize = 14.sp,
            color = AetherNetColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "${(progress * 100).toInt()}%",
            fontSize = 20.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = AetherNetColors.CyanLight
        )
    }
}

@Composable
fun HardwareDetectionDetails(
    scanStage: ScanStage,
    profile: DeviceCapabilitiesManager.DeviceProfile?
) {
    val detectionItems = when (scanStage) {
        ScanStage.SCANNING_HARDWARE -> listOf(
            "Processor cores",
            "Available memory",
            "GPU capabilities",
            "Android version"
        )
        ScanStage.ANALYZING_PERFORMANCE -> listOf(
            "Computing performance tier",
            "Graphics rendering capacity",
            "Animation support level",
            "Power optimization mode"
        )
        ScanStage.CALIBRATING_GRAPHICS -> listOf(
            "Visual effects configuration",
            "Blur effect support",
            "Haptic feedback calibration",
            "Frame rate optimization"
        )
        ScanStage.COMPLETE -> {
            profile?.let {
                listOf(
                    "Tier: ${it.performanceTier.name}",
                    "Memory: ${it.maxMemoryMB}MB",
                    "Cores: ${it.availableProcessors}",
                    "Android ${it.androidVersion}"
                )
            } ?: emptyList()
        }
        else -> emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AetherNetColors.CardBg.copy(alpha = 0.5f))
            .padding(20.dp)
    ) {
        detectionItems.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (scanStage == ScanStage.COMPLETE)
                                AetherNetColors.GreenSuccess
                            else
                                AetherNetColors.CyanPrimary
                        )
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = item,
                    fontSize = 13.sp,
                    color = AetherNetColors.TextSecondary,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}