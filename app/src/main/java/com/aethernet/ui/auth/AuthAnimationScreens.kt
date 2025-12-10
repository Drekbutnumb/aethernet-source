package com.aethernet.ui.auth

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.AppColors
import com.aethernet.DeviceCapabilities
import kotlinx.coroutines.delay
import kotlin.math.*
import kotlin.random.Random

// ═══════════════════════════════════════════════════════════════════════════════
// ═══════════════════════════════════════════════════════════════════════════════
//
//   █████╗ ███████╗████████╗██╗  ██╗███████╗██████╗ ███╗   ██╗███████╗████████╗
//  ██╔══██╗██╔════╝╚══██╔══╝██║  ██║██╔════╝██╔══██╗████╗  ██║██╔════╝╚══██╔══╝
//  ███████║█████╗     ██║   ███████║█████╗  ██████╔╝██╔██╗ ██║█████╗     ██║   
//  ██╔══██║██╔══╝     ██║   ██╔══██║██╔══╝  ██╔══██╗██║╚██╗██║██╔══╝     ██║   
//  ██║  ██║███████╗   ██║   ██║  ██║███████╗██║  ██║██║ ╚████║███████╗   ██║   
//  ╚═╝  ╚═╝╚══════╝   ╚═╝   ╚═╝  ╚═╝╚══════╝╚═╝  ╚═╝╚═╝  ╚═══╝╚══════╝   ╚═╝   
//
//  ADVANCED AUTH ANIMATION SCREENS
//  Pure Compose Canvas - No Lottie Dependencies
//  Cyberpunk Aesthetic with Neon Glow Effects
//
// ═══════════════════════════════════════════════════════════════════════════════
// ═══════════════════════════════════════════════════════════════════════════════


// ═══════════════════════════════════════════════════════════════════════════════
// SCREEN 1: SECURITY HARDENING
// ═══════════════════════════════════════════════════════════════════════════════
// 
// Visual: Multi-layered rotating shield with encryption matrix
// - 3 rotating hexagonal shield rings
// - Central lock icon that assembles
// - Binary/hex data streams
// - Energy pulses on completion
//
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun SecurityHardeningScreen(
    capabilities: DeviceCapabilities,
    onComplete: () -> Unit
) {
    var progress by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableIntStateOf(0) }
    
    val phases = listOf(
        "Initializing encryption matrix...",
        "Generating RSA-4096 keypair...",
        "Establishing secure protocols...",
        "Hardening complete"
    )
    
    // Progress animation
    LaunchedEffect(Unit) {
        while (progress < 1f) {
            delay(30)
            progress += 0.008f
            phase = (progress * 3).toInt().coerceIn(0, 3)
        }
        delay(800)
        onComplete()
    }
    
    val infiniteTransition = rememberInfiniteTransition(label = "hardening")
    
    // Shield rotations
    val ring1Rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring1"
    )
    
    val ring2Rotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring2"
    )
    
    val ring3Rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring3"
    )
    
    // Pulse effect
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )
    
    // Scan line
    val scanLineY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scanLine"
    )
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A0E1A),
                        Color(0xFF050810),
                        Color(0xFF0A0E1A)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Background matrix rain effect
        MatrixRainEffect(capabilities)
        
        // Floating hex particles
        FloatingHexParticles(capabilities, glowAlpha)
        
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp)
        ) {
            // Title
            Text(
                "SECURITY HARDENING",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.CyanPrimary,
                letterSpacing = 4.sp,
                fontFamily = FontFamily.Monospace
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                "Applying military-grade encryption",
                fontSize = 12.sp,
                color = AppColors.TextSecondary,
                fontFamily = FontFamily.Monospace
            )
            
            Spacer(modifier = Modifier.height(48.dp))
            
            // Main shield visualization
            Box(
                modifier = Modifier.size(280.dp),
                contentAlignment = Alignment.Center
            ) {
                // Outer glow
                Canvas(modifier = Modifier.size(280.dp)) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AppColors.CyanPrimary.copy(alpha = glowAlpha * 0.3f),
                                Color.Transparent
                            )
                        ),
                        radius = size.minDimension / 2
                    )
                }
                
                // Ring 1 - Outer hexagonal ring
                Canvas(
                    modifier = Modifier
                        .size(260.dp)
                        .rotate(ring1Rotation)
                ) {
                    val radius = size.minDimension / 2 - 10
                    drawHexagonRing(
                        center = Offset(size.width / 2, size.height / 2),
                        radius = radius,
                        strokeWidth = 2f,
                        color = AppColors.CyanPrimary.copy(alpha = 0.6f),
                        progress = progress
                    )
                }
                
                // Ring 2 - Middle ring
                Canvas(
                    modifier = Modifier
                        .size(200.dp)
                        .rotate(ring2Rotation)
                ) {
                    val radius = size.minDimension / 2 - 10
                    drawHexagonRing(
                        center = Offset(size.width / 2, size.height / 2),
                        radius = radius,
                        strokeWidth = 3f,
                        color = AppColors.AccentBlue.copy(alpha = 0.7f),
                        progress = progress
                    )
                }
                
                // Ring 3 - Inner ring
                Canvas(
                    modifier = Modifier
                        .size(140.dp)
                        .rotate(ring3Rotation)
                        .scale(pulseScale)
                ) {
                    val radius = size.minDimension / 2 - 10
                    drawHexagonRing(
                        center = Offset(size.width / 2, size.height / 2),
                        radius = radius,
                        strokeWidth = 4f,
                        color = AppColors.CyanPrimary,
                        progress = progress
                    )
                }
                
                // Central lock icon area
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    AppColors.CyanPrimary.copy(alpha = 0.15f),
                                    Color.Transparent
                                )
                            ),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (progress > 0.8f) Icons.Filled.Lock else Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = AppColors.CyanPrimary,
                        modifier = Modifier
                            .size(48.dp)
                            .alpha(0.5f + progress * 0.5f)
                    )
                }
                
                // Scan line overlay
                if (capabilities.enableGlow) {
                    Canvas(modifier = Modifier.size(260.dp)) {
                        val y = size.height * scanLineY
                        drawLine(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    AppColors.CyanPrimary.copy(alpha = 0.6f),
                                    Color.Transparent
                                )
                            ),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
                
                // Energy nodes at hexagon vertices
                repeat(6) { index ->
                    val angle = (index * 60f - 90f) * (PI / 180f).toFloat()
                    val nodeRadius = 120.dp
                    
                    Box(
                        modifier = Modifier
                            .offset(
                                x = (cos(angle) * nodeRadius.value).dp,
                                y = (sin(angle) * nodeRadius.value).dp
                            )
                            .size(12.dp)
                            .background(
                                if (progress > index / 6f) AppColors.CyanPrimary
                                else AppColors.CyanPrimary.copy(alpha = 0.2f),
                                CircleShape
                            )
                            .then(
                                if (progress > index / 6f && capabilities.enableGlow) {
                                    Modifier.blur(4.dp)
                                } else Modifier
                            )
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(48.dp))
            
            // Status text with typing effect
            Text(
                phases[phase],
                fontSize = 13.sp,
                color = AppColors.CyanPrimary,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.alpha(0.7f + glowAlpha * 0.3f)
            )
            
            Spacer(modifier = Modifier.height(24.dp))
            
            // Progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(4.dp)
                    .background(AppColors.CyanPrimary.copy(alpha = 0.1f), RoundedCornerShape(2.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    AppColors.AccentBlue,
                                    AppColors.CyanPrimary
                                )
                            ),
                            RoundedCornerShape(2.dp)
                        )
                )
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            Text(
                "${(progress * 100).toInt()}%",
                fontSize = 12.sp,
                color = AppColors.TextSecondary,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}


// ═══════════════════════════════════════════════════════════════════════════════
// SCREEN 2: SECURITY VERIFICATION (Step-by-Step)
// ═══════════════════════════════════════════════════════════════════════════════
//
// Visual: Terminal-style verification with progressive steps
// - Each step types out, processes, then confirms
// - Glowing borders and scan effects
// - No biometric - purely visual security theater
//
// ═══════════════════════════════════════════════════════════════════════════════

data class VerificationStep(
    val title: String,
    val detail: String,
    val duration: Long = 1500L
)

@Composable
fun SecurityVerificationScreen(
    capabilities: DeviceCapabilities,
    onComplete: () -> Unit
) {
    val steps = remember {
        listOf(
            VerificationStep("Generating encryption keys", "RSA-4096 + AES-256-GCM", 1800L),
            VerificationStep("Binding device fingerprint", "Hardware security module", 1500L),
            VerificationStep("Creating mesh identity", "Decentralized node registration", 2000L),
            VerificationStep("Initializing secure channel", "TLS 1.3 handshake protocol", 1600L),
            VerificationStep("Configuring P2P protocols", "End-to-end encryption layer", 1400L),
            VerificationStep("Finalizing account security", "Zero-knowledge verification", 1200L)
        )
    }
    
    var currentStep by remember { mutableIntStateOf(-1) }
    var stepProgress by remember { mutableFloatStateOf(0f) }
    var completedSteps by remember { mutableStateOf(setOf<Int>()) }
    var displayedText by remember { mutableStateOf("") }
    var showDetail by remember { mutableStateOf(false) }
    
    // Step progression
    LaunchedEffect(Unit) {
        delay(500)
        for (i in steps.indices) {
            currentStep = i
            stepProgress = 0f
            displayedText = ""
            showDetail = false
            
            // Typing effect for title
            val title = steps[i].title
            for (charIndex in title.indices) {
                displayedText = title.substring(0, charIndex + 1)
                delay(25)
            }
            
            delay(200)
            showDetail = true
            
            // Progress animation
            val progressSteps = 50
            for (p in 0..progressSteps) {
                stepProgress = p / progressSteps.toFloat()
                delay(steps[i].duration / progressSteps)
            }
            
            delay(200)
            completedSteps = completedSteps + i
            delay(300)
        }
        delay(800)
        onComplete()
    }
    
    val infiniteTransition = rememberInfiniteTransition(label = "verification")
    
    val borderGlow by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "borderGlow"
    )
    
    val scanLineY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scanLine"
    )
    
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A0E1A),
                        Color(0xFF050810),
                        Color(0xFF0A0E1A)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Background effects
        FloatingHexParticles(capabilities, borderGlow * 0.5f)
        
        // Scan line effect over entire screen
        if (capabilities.enableGlow) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val y = size.height * scanLineY
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            AppColors.CyanPrimary.copy(alpha = 0.15f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 40.dp.toPx()
                )
            }
        }
        
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                HexagonIcon(
                    size = 20.dp,
                    color = AppColors.CyanPrimary.copy(alpha = borderGlow)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    "AETHERNET SECURITY PROTOCOL",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.CyanPrimary,
                    letterSpacing = 3.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.width(12.dp))
                HexagonIcon(
                    size = 20.dp,
                    color = AppColors.CyanPrimary.copy(alpha = borderGlow)
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            // Terminal card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                AppColors.CyanPrimary.copy(alpha = borderGlow * 0.8f),
                                AppColors.AccentBlue.copy(alpha = borderGlow * 0.4f),
                                AppColors.CyanPrimary.copy(alpha = borderGlow * 0.8f)
                            )
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF0A0E18).copy(alpha = 0.95f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(20.dp)
                ) {
                    // Terminal header bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color(0xFFFF5F56), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color(0xFFFFBD2E), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color(0xFF27CA40), CircleShape)
                            )
                        }
                        
                        Text(
                            "secure_init.sh",
                            fontSize = 11.sp,
                            color = AppColors.TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    Divider(color = AppColors.CyanPrimary.copy(alpha = 0.2f))
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    // Verification steps
                    steps.forEachIndexed { index, step ->
                        VerificationStepRow(
                            step = step,
                            isCompleted = index in completedSteps,
                            isCurrent = index == currentStep,
                            isPending = index > currentStep,
                            displayedText = if (index == currentStep) displayedText else step.title,
                            showDetail = index == currentStep && showDetail,
                            progress = if (index == currentStep) stepProgress else if (index in completedSteps) 1f else 0f,
                            pulseAlpha = pulseAlpha,
                            capabilities = capabilities
                        )
                        
                        if (index < steps.lastIndex) {
                            // Connection line between steps
                            Box(
                                modifier = Modifier
                                    .padding(start = 11.dp)
                                    .width(2.dp)
                                    .height(16.dp)
                                    .background(
                                        if (index in completedSteps) AppColors.MeshActive.copy(alpha = 0.5f)
                                        else AppColors.CyanPrimary.copy(alpha = 0.1f)
                                    )
                            )
                        }
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            // Overall progress
            val overallProgress = (completedSteps.size.toFloat() + 
                (if (currentStep >= 0 && currentStep !in completedSteps) stepProgress else 0f)) / steps.size
            
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                HexagonIcon(size = 16.dp, color = AppColors.CyanPrimary.copy(alpha = 0.5f))
                
                Spacer(modifier = Modifier.width(16.dp))
                
                Box(
                    modifier = Modifier
                        .width(200.dp)
                        .height(6.dp)
                        .background(AppColors.CyanPrimary.copy(alpha = 0.1f), RoundedCornerShape(3.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(overallProgress)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        AppColors.MeshActive,
                                        AppColors.CyanPrimary
                                    )
                                ),
                                RoundedCornerShape(3.dp)
                            )
                    )
                }
                
                Spacer(modifier = Modifier.width(16.dp))
                
                HexagonIcon(size = 16.dp, color = AppColors.CyanPrimary.copy(alpha = 0.5f))
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                "STEP ${(currentStep + 1).coerceIn(1, steps.size)} OF ${steps.size}",
                fontSize = 12.sp,
                color = AppColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )
        }
    }
}

@Composable
private fun VerificationStepRow(
    step: VerificationStep,
    isCompleted: Boolean,
    isCurrent: Boolean,
    isPending: Boolean,
    displayedText: String,
    showDetail: Boolean,
    progress: Float,
    pulseAlpha: Float,
    capabilities: DeviceCapabilities
) {
    val iconAlpha by animateFloatAsState(
        targetValue = when {
            isCompleted -> 1f
            isCurrent -> pulseAlpha
            else -> 0.3f
        },
        animationSpec = tween(300),
        label = "iconAlpha"
    )
    
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Status icon
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                isCompleted -> {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = AppColors.MeshActive,
                        modifier = Modifier
                            .size(22.dp)
                            .then(
                                if (capabilities.enableGlow) Modifier.blur(2.dp) else Modifier
                            )
                    )
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = AppColors.MeshActive,
                        modifier = Modifier.size(22.dp)
                    )
                }
                isCurrent -> {
                    // Spinning loader
                    val rotation by rememberInfiniteTransition(label = "spin").animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1000, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "spinRotation"
                    )
                    
                    Canvas(modifier = Modifier.size(22.dp).rotate(rotation)) {
                        drawArc(
                            color = AppColors.CyanPrimary,
                            startAngle = 0f,
                            sweepAngle = 270f,
                            useCenter = false,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .border(
                                width = 1.5.dp,
                                color = AppColors.TextSecondary.copy(alpha = 0.3f),
                                shape = CircleShape
                            )
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            // Title with typing effect
            Row {
                Text(
                    displayedText,
                    fontSize = 14.sp,
                    fontWeight = if (isCurrent || isCompleted) FontWeight.Medium else FontWeight.Normal,
                    color = when {
                        isCompleted -> AppColors.MeshActive
                        isCurrent -> AppColors.CyanPrimary
                        else -> AppColors.TextSecondary.copy(alpha = 0.5f)
                    },
                    fontFamily = FontFamily.Monospace
                )
                
                // Blinking cursor
                if (isCurrent && displayedText.length < step.title.length) {
                    val cursorAlpha by rememberInfiniteTransition(label = "cursor").animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(500),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "cursorBlink"
                    )
                    
                    Text(
                        "▌",
                        fontSize = 14.sp,
                        color = AppColors.CyanPrimary.copy(alpha = cursorAlpha),
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            
            // Detail line
            if (showDetail || isCompleted) {
                Spacer(modifier = Modifier.height(4.dp))
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "└─ ",
                        fontSize = 11.sp,
                        color = AppColors.TextSecondary.copy(alpha = 0.4f),
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        step.detail,
                        fontSize = 11.sp,
                        color = AppColors.TextSecondary.copy(alpha = 0.6f),
                        fontFamily = FontFamily.Monospace
                    )
                }
                
                // Mini progress bar for current step
                if (isCurrent && !isCompleted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(AppColors.CyanPrimary.copy(alpha = 0.1f), RoundedCornerShape(1.5.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            AppColors.AccentBlue,
                                            AppColors.CyanPrimary
                                        )
                                    ),
                                    RoundedCornerShape(1.5.dp)
                                )
                        )
                    }
                }
            }
        }
    }
}


// ═══════════════════════════════════════════════════════════════════════════════
// SCREEN 3: WELCOME BURST
// ═══════════════════════════════════════════════════════════════════════════════
//
// Visual: Epic celebration with mesh network visualization
// - Central AetherNet logo materializing
// - Mesh nodes connecting with energy lines
// - Particle explosion and confetti
// - Ripple waves emanating outward
//
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun WelcomeBurstScreen(
    capabilities: DeviceCapabilities,
    onComplete: () -> Unit
) {
    var phase by remember { mutableIntStateOf(0) }
    var meshNodesVisible by remember { mutableIntStateOf(0) }
    var connectionProgress by remember { mutableFloatStateOf(0f) }
    var burstTriggered by remember { mutableStateOf(false) }
    
    // Animation sequence
    LaunchedEffect(Unit) {
        delay(300)
        
        // Phase 1: Nodes appear
        phase = 1
        for (i in 1..8) {
            meshNodesVisible = i
            delay(100)
        }
        
        // Phase 2: Connections form
        phase = 2
        delay(200)
        for (i in 0..100) {
            connectionProgress = i / 100f
            delay(15)
        }
        
        // Phase 3: Burst
        phase = 3
        burstTriggered = true
        delay(2500)
        
        onComplete()
    }
    
    val infiniteTransition = rememberInfiniteTransition(label = "welcome")
    
    val logoScale by animateFloatAsState(
        targetValue = if (phase >= 3) 1f else 0.5f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "logoScale"
    )
    
    val logoAlpha by animateFloatAsState(
        targetValue = if (phase >= 1) 1f else 0f,
        animationSpec = tween(800),
        label = "logoAlpha"
    )
    
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowPulse"
    )
    
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(20000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0A1520),
                        Color(0xFF050810),
                        Color(0xFF030508)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Ripple waves when burst triggers
        if (burstTriggered) {
            repeat(4) { index ->
                val rippleDelay = index * 200
                var rippleProgress by remember { mutableFloatStateOf(0f) }
                
                LaunchedEffect(burstTriggered) {
                    delay(rippleDelay.toLong())
                    for (i in 0..100) {
                        rippleProgress = i / 100f
                        delay(20)
                    }
                }
                
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val maxRadius = size.minDimension
                    val radius = rippleProgress * maxRadius
                    val alpha = (1f - rippleProgress) * 0.3f
                    
                    drawCircle(
                        color = AppColors.CyanPrimary.copy(alpha = alpha),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }
        }
        
        // Mesh network visualization
        Canvas(
            modifier = Modifier
                .size(300.dp)
                .rotate(rotationAngle * 0.1f)
        ) {
            val centerX = size.width / 2
            val centerY = size.height / 2
            val nodeRadius = size.minDimension / 2 - 40
            
            // Generate node positions
            val nodes = (0 until 8).map { index ->
                val angle = (index * 45f - 90f) * (PI / 180f).toFloat()
                Offset(
                    centerX + cos(angle) * nodeRadius,
                    centerY + sin(angle) * nodeRadius
                )
            }
            
            // Draw connections
            if (phase >= 2) {
                nodes.forEachIndexed { i, nodeA ->
                    nodes.forEachIndexed { j, nodeB ->
                        if (j > i) {
                            val progress = (connectionProgress * nodes.size - i).coerceIn(0f, 1f)
                            if (progress > 0) {
                                drawLine(
                                    color = AppColors.CyanPrimary.copy(alpha = progress * 0.4f),
                                    start = nodeA,
                                    end = Offset(
                                        nodeA.x + (nodeB.x - nodeA.x) * progress,
                                        nodeA.y + (nodeB.y - nodeA.y) * progress
                                    ),
                                    strokeWidth = 1.5.dp.toPx()
                                )
                            }
                        }
                    }
                }
            }
            
            // Draw nodes
            nodes.forEachIndexed { index, node ->
                if (index < meshNodesVisible) {
                    // Node glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AppColors.CyanPrimary.copy(alpha = glowPulse * 0.3f),
                                Color.Transparent
                            ),
                            center = node,
                            radius = 30.dp.toPx()
                        ),
                        center = node,
                        radius = 30.dp.toPx()
                    )
                    
                    // Node core
                    drawCircle(
                        color = AppColors.CyanPrimary,
                        center = node,
                        radius = 8.dp.toPx()
                    )
                    
                    // Inner highlight
                    drawCircle(
                        color = Color.White.copy(alpha = 0.7f),
                        center = node,
                        radius = 3.dp.toPx()
                    )
                }
            }
        }
        
        // Central content
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .scale(logoScale)
                .alpha(logoAlpha)
        ) {
            // AetherNet logo/icon
            Box(
                modifier = Modifier.size(100.dp),
                contentAlignment = Alignment.Center
            ) {
                // Outer glow
                if (phase >= 3 && capabilities.enableGlow) {
                    Canvas(modifier = Modifier.size(120.dp)) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    AppColors.CyanPrimary.copy(alpha = glowPulse * 0.4f),
                                    Color.Transparent
                                )
                            )
                        )
                    }
                }
                
                // Hexagon background
                Canvas(modifier = Modifier.size(90.dp)) {
                    val path = createHexagonPath(size)
                    drawPath(
                        path = path,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                AppColors.CyanPrimary.copy(alpha = 0.2f),
                                AppColors.AccentBlue.copy(alpha = 0.1f)
                            )
                        )
                    )
                    drawPath(
                        path = path,
                        color = AppColors.CyanPrimary,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
                
                Icon(
                    imageVector = Icons.Filled.Hub,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary,
                    modifier = Modifier.size(48.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                "WELCOME TO",
                fontSize = 12.sp,
                color = AppColors.TextSecondary,
                letterSpacing = 4.sp,
                fontFamily = FontFamily.Monospace
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                "AETHERNET",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.CyanPrimary,
                letterSpacing = 6.sp
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                "Your secure mesh identity is ready",
                fontSize = 14.sp,
                color = AppColors.TextSecondary,
                fontFamily = FontFamily.Monospace
            )
        }
        
        // Confetti/particles
        if (burstTriggered) {
            AdvancedConfettiEffect(capabilities)
        }
    }
}


// ═══════════════════════════════════════════════════════════════════════════════
// SHARED COMPONENTS & EFFECTS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun MatrixRainEffect(capabilities: DeviceCapabilities) {
    if (capabilities.tier == DeviceCapabilities.PerformanceTier.LOW) return
    
    val columnCount = if (capabilities.tier == DeviceCapabilities.PerformanceTier.HIGH || 
                         capabilities.tier == DeviceCapabilities.PerformanceTier.ULTRA) 15 else 8
    
    Box(modifier = Modifier.fillMaxSize()) {
        repeat(columnCount) { column ->
            MatrixColumn(
                column = column,
                totalColumns = columnCount,
                capabilities = capabilities
            )
        }
    }
}

@Composable
private fun MatrixColumn(
    column: Int,
    totalColumns: Int,
    capabilities: DeviceCapabilities
) {
    val infiniteTransition = rememberInfiniteTransition(label = "matrix$column")
    val offsetY by infiniteTransition.animateFloat(
        initialValue = -200f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 3000 + (column * 200),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "matrixY$column"
    )
    
    val chars = remember { "01".toList() }
    val xOffset = (column.toFloat() / totalColumns) 
    
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .offset(x = (xOffset * 400).dp, y = offsetY.dp)
            .alpha(0.15f)
    ) {
        repeat(10) { index ->
            Text(
                chars.random().toString(),
                fontSize = 12.sp,
                color = AppColors.CyanPrimary,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.alpha(1f - (index * 0.1f))
            )
        }
    }
}

@Composable
private fun FloatingHexParticles(
    capabilities: DeviceCapabilities,
    baseAlpha: Float
) {
    if (capabilities.tier == DeviceCapabilities.PerformanceTier.LOW) return
    
    val particleCount = if (capabilities.tier == DeviceCapabilities.PerformanceTier.HIGH ||
                           capabilities.tier == DeviceCapabilities.PerformanceTier.ULTRA) 12 else 6
    
    Box(modifier = Modifier.fillMaxSize()) {
        repeat(particleCount) { index ->
            FloatingHexParticle(index, baseAlpha)
        }
    }
}

@Composable
private fun FloatingHexParticle(index: Int, baseAlpha: Float) {
    val infiniteTransition = rememberInfiniteTransition(label = "hex$index")
    
    val offsetX by infiniteTransition.animateFloat(
        initialValue = (index * 50f) % 400f,
        targetValue = ((index * 50f) % 400f) + (if (index % 2 == 0) 30f else -30f),
        animationSpec = infiniteRepeatable(
            animation = tween(4000 + index * 300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hexX$index"
    )
    
    val offsetY by infiniteTransition.animateFloat(
        initialValue = (index * 80f) % 600f,
        targetValue = ((index * 80f) % 600f) + 40f,
        animationSpec = infiniteRepeatable(
            animation = tween(5000 + index * 200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hexY$index"
    )
    
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(10000 + index * 500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hexRotation$index"
    )
    
    Canvas(
        modifier = Modifier
            .offset(x = offsetX.dp, y = offsetY.dp)
            .size(20.dp)
            .rotate(rotation)
            .alpha(baseAlpha * 0.3f)
    ) {
        val path = createHexagonPath(size)
        drawPath(
            path = path,
            color = AppColors.CyanPrimary,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

@Composable
private fun HexagonIcon(size: androidx.compose.ui.unit.Dp, color: Color) {
    Canvas(modifier = Modifier.size(size)) {
        val path = createHexagonPath(this.size)
        drawPath(path = path, color = color, style = Stroke(width = 1.5.dp.toPx()))
    }
}

@Composable
private fun AdvancedConfettiEffect(capabilities: DeviceCapabilities) {
    val particleCount = when (capabilities.tier) {
        DeviceCapabilities.PerformanceTier.ULTRA, DeviceCapabilities.PerformanceTier.HIGH -> 40
        DeviceCapabilities.PerformanceTier.MEDIUM -> 20
        DeviceCapabilities.PerformanceTier.LOW -> 10
    }
    
    Box(modifier = Modifier.fillMaxSize()) {
        repeat(particleCount) { index ->
            AdvancedConfettiParticle(index)
        }
    }
}

@Composable
private fun AdvancedConfettiParticle(index: Int) {
    var startOffset by remember { mutableStateOf(Offset.Zero) }
    
    LaunchedEffect(Unit) {
        startOffset = Offset(
            Random.nextFloat() * 400f,
            Random.nextFloat() * 100f + 300f
        )
    }
    
    val infiniteTransition = rememberInfiniteTransition(label = "confetti$index")
    
    val offsetY by infiniteTransition.animateFloat(
        initialValue = startOffset.y,
        targetValue = startOffset.y + 500f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 2000 + Random.nextInt(1000),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "confettiY$index"
    )
    
    val offsetX by infiniteTransition.animateFloat(
        initialValue = startOffset.x,
        targetValue = startOffset.x + (if (index % 2 == 0) 50f else -50f),
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "confettiX$index"
    )
    
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000 + index * 50, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "confettiRot$index"
    )
    
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000 + Random.nextInt(1000)),
            repeatMode = RepeatMode.Restart
        ),
        label = "confettiAlpha$index"
    )
    
    val colors = listOf(
        AppColors.CyanPrimary,
        AppColors.AccentBlue,
        AppColors.MeshActive,
        Color(0xFFFBBF24),
        Color(0xFF8B5CF6)
    )
    
    Box(
        modifier = Modifier
            .offset(x = offsetX.dp, y = offsetY.dp)
            .size((6 + index % 4).dp)
            .rotate(rotation)
            .alpha(alpha)
            .background(
                colors[index % colors.size],
                if (index % 3 == 0) CircleShape else RoundedCornerShape(1.dp)
            )
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
// DRAWING UTILITIES
// ═══════════════════════════════════════════════════════════════════════════════

private fun DrawScope.drawHexagonRing(
    center: Offset,
    radius: Float,
    strokeWidth: Float,
    color: Color,
    progress: Float
) {
    val path = Path()
    val sides = 6
    val angleStep = 360f / sides
    
    for (i in 0 until sides) {
        val angle = (i * angleStep - 90f) * (PI / 180f).toFloat()
        val x = center.x + radius * cos(angle)
        val y = center.y + radius * sin(angle)
        
        if (i == 0) path.moveTo(x, y)
        else path.lineTo(x, y)
    }
    path.close()
    
    // Draw based on progress
    val pathMeasure = PathMeasure()
    pathMeasure.setPath(path, false)
    
    val segmentPath = Path()
    pathMeasure.getSegment(0f, pathMeasure.length * progress, segmentPath, true)
    
    drawPath(
        path = segmentPath,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    )
}

private fun createHexagonPath(size: Size): Path {
    val path = Path()
    val radius = size.minDimension / 2
    val centerX = size.width / 2
    val centerY = size.height / 2
    
    for (i in 0 until 6) {
        val angle = (i * 60f - 90f) * (PI / 180f).toFloat()
        val x = centerX + radius * cos(angle)
        val y = centerY + radius * sin(angle)
        
        if (i == 0) path.moveTo(x, y)
        else path.lineTo(x, y)
    }
    path.close()
    
    return path
}
