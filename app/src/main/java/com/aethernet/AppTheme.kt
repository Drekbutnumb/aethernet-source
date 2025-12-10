package com.aethernet

// Import all necessary compose functions
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.core.DeviceCapabilitiesManager
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
fun DeviceCapabilitiesManager.DeviceProfile.getThemeColor(): Color {
    return when (this.performanceTier) {
        DeviceCapabilitiesManager.PerformanceTier.HIGH -> AppColors.AccentBlue // Or AetherNetColors.BluePrimary
        DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> AppColors.AccentGreen // Or AetherNetColors.GreenSuccess
        DeviceCapabilitiesManager.PerformanceTier.LOW -> AppColors.TextSecondary // Or AetherNetColors.TextTertiary
    }
}
// Also in AppTheme.kt

/**
 * Returns a blur radius appropriate for the device,
 * or 0.dp if blur is not supported.
 */
@Composable
fun DeviceCapabilitiesManager.DeviceProfile.getDynamicBlur(): Dp {
    return if (this.supportsBlur) {
        // Return different blur strengths
        when (this.performanceTier) {
            DeviceCapabilitiesManager.PerformanceTier.HIGH -> 16.dp
            DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 8.dp
            DeviceCapabilitiesManager.PerformanceTier.LOW -> 0.dp // supported, but we disable it
        }
    } else {
        0.dp // Not supported at all
    }
}
// ═══════════════════════════════════════════════════════════════════════════════
// STEP 1: MERGED AppColors OBJECT (COMPLETE)
// ═══════════════════════════════════════════════════════════════════════════════
object AppColors {

    // == Core Base Colors (from Login/Home) ==
    val CyanPrimary = Color(0xFF00E0FF)
    val BluePrimary = Color(0xFF0077FF)
    val BackgroundDark = Color(0xFF0A0E12) // Merged from DarkBackground
    val BackgroundSecondary = Color(0xFF1F2937) // from Login/Register
    val CardBackground = Color(0xFF121820)
    val TextPrimary = Color(0xFFE6EEF5)
    val TextSecondary = Color(0xFF9FAAB5)
    val TextMuted = Color(0xFF64748B)
    val ThreatElevated = Color(0xFFFFA726) // soft orange

    // == "AETHER" Colors (from Messaging) ==
    val AccentBlue = Color(0xFF00BFFF)
    val AccentGreen = Color(0xFF2AD224)
    val AccentGlow = Color(0x3300BFFF)
    val OutgoingBubble = Color(0xFF0077B6).copy(alpha = 0.8f)
    val IncomingBubble = Color(0xFF1E2124).copy(alpha = 0.8f)
    val EncryptedGlow = Color(0xFFB300FF).copy(alpha = 0.6f)
    val EncryptedPulsar = Color(0xFFCC33FF)
    val WarningYellow = Color(0xFFFFC04D)

    // == Functional & Mesh Colors (from Home/Mesh) ==
    val MeshActive = Color(0xFF00FFAD)
    val MeshInactive = Color(0xFFFF4040)
    val MeshHybrid = Color(0xFFA866FF)
    val ThreatLow = Color(0xFFFFB84D)
    val ThreatHigh = Color(0xFFFF3E3E) // Merged with CombatRed
    val ThreatGlow = Color(0x40FF3E3E)
    val MetricGood = Color(0xFF00FFC2)
    val MetricBad = Color(0xFFFF4F75)
    val GreenSuccess = Color(0xFF10B981)
    val GreenSuccessDark = Color(0xFF059669) // For GradientButton

    // == Combat Mode Colors (from Home) ==
    val CombatRed = Color(0xFFEF4444)
    val CombatOrange = Color(0xFFF59E0B)
    val CombatYellow = Color(0xFFFBBF24)

    // == Stealth Mode Colors ==
    val StealthPurple = Color(0xFF7C3AED)
    val StealthPurpleLight = Color(0xFFA78BFA)
    val StealthPurpleDark = Color(0xFF5B21B6)

    // == Emergency Mode Colors ==
    val EmergencyAmber = Color(0xFFF59E0B)
    val EmergencyAmberLight = Color(0xFFFCD34D)
    val EmergencyAmberDark = Color(0xFFD97706)

    // == Gradients (from Home) ==
    val IntegrityGradient = Brush.horizontalGradient(
        colors = listOf(CyanPrimary, MeshActive)
    )
    val CombatGradient = Brush.horizontalGradient(
        colors = listOf(CombatRed, CombatOrange, CombatYellow)
    )
    val StealthGradient = Brush.horizontalGradient(
        colors = listOf(StealthPurpleDark, StealthPurple, StealthPurpleLight)
    )
    val EmergencyGradient = Brush.horizontalGradient(
        colors = listOf(EmergencyAmberDark, EmergencyAmber, EmergencyAmberLight)
    )
    val SuccessGradient = Brush.horizontalGradient(
        colors = listOf(GreenSuccessDark, GreenSuccess)
    )
    val CardBorder = Color(0xFFCCCCCC)
}

// ═══════════════════════════════════════════════════════════════════════════════
// COMBAT THEME SYSTEM - CENTRALIZED MODE THEMING
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * COMPLETE Color scheme for each operational mode
 * This provides consistent theming across ALL modules
 *
 * Each mode has a full complementary palette:
 * - Primary/Secondary/Tertiary accents
 * - Surface colors at different elevations
 * - Text colors for different contexts
 * - Status colors that complement the mode
 * - Border and divider colors
 * - Badge and tag colors
 */
data class ModeColorScheme(
    // ═══════════════════════════════════════════════════════════════════════════
    // PRIMARY ACCENT COLORS
    // ═══════════════════════════════════════════════════════════════════════════
    val primary: Color,              // Main accent color
    val primaryLight: Color,         // Lighter variant for highlights
    val primaryDark: Color,          // Darker variant for pressed states
    val secondary: Color,            // Secondary accent (complementary)
    val secondaryLight: Color,       // Lighter secondary
    val secondaryDark: Color,        // Darker secondary
    val tertiary: Color,             // Third accent for variety
    val accent: Color,               // General accent (alias for primary or secondary)

    // ═══════════════════════════════════════════════════════════════════════════
    // BACKGROUND & SURFACE COLORS
    // ═══════════════════════════════════════════════════════════════════════════
    val background: Color,           // Main screen background
    val backgroundElevated: Color,   // Slightly elevated background
    val surface: Color,              // Surface (cards, sheets)
    val surfaceElevated: Color,      // Elevated surfaces (modals, dialogs)
    val cardBackground: Color,       // Card/container background
    val cardBackgroundHover: Color,  // Card hover/pressed state

    // ═══════════════════════════════════════════════════════════════════════════
    // TEXT COLORS
    // ═══════════════════════════════════════════════════════════════════════════
    val textPrimary: Color,          // Primary text (headings, names)
    val textSecondary: Color,        // Secondary text (descriptions)
    val textMuted: Color,            // Muted text (timestamps, hints)
    val textOnPrimary: Color,        // Text on primary color
    val textOnSecondary: Color,      // Text on secondary color
    val textAccent: Color,           // Accent-colored text (links, highlights)

    // ═══════════════════════════════════════════════════════════════════════════
    // BORDER & DIVIDER COLORS
    // ═══════════════════════════════════════════════════════════════════════════
    val border: Color,               // Default border color
    val borderLight: Color,          // Subtle border
    val borderAccent: Color,         // Accent border (focus, active)
    val divider: Color,              // Divider lines

    // ═══════════════════════════════════════════════════════════════════════════
    // STATUS COLORS (Mode-complementary variants)
    // ═══════════════════════════════════════════════════════════════════════════
    val success: Color,              // Success/positive (mode-tuned)
    val warning: Color,              // Warning/caution (mode-tuned)
    val error: Color,                // Error/danger (mode-tuned)
    val info: Color,                 // Info/neutral (mode-tuned)

    // ═══════════════════════════════════════════════════════════════════════════
    // BADGE & TAG COLORS
    // ═══════════════════════════════════════════════════════════════════════════
    val badgePrimary: Color,         // Primary badge background
    val badgeSecondary: Color,       // Secondary badge background
    val badgeText: Color,            // Badge text color
    val tagBackground: Color,        // Tag/chip background

    // ═══════════════════════════════════════════════════════════════════════════
    // ICON COLORS
    // ═══════════════════════════════════════════════════════════════════════════
    val iconPrimary: Color,          // Primary icon color
    val iconSecondary: Color,        // Secondary icon color
    val iconMuted: Color,            // Muted/disabled icon
    val iconOnPrimary: Color,        // Icon on primary background

    // ═══════════════════════════════════════════════════════════════════════════
    // GLOW & EFFECTS
    // ═══════════════════════════════════════════════════════════════════════════
    val glow: Color,                 // Glow effects
    val glowStrong: Color,           // Stronger glow
    val shimmer: Color,              // Shimmer/shine effect
    val overlay: Color,              // Overlay backgrounds

    // ═══════════════════════════════════════════════════════════════════════════
    // GRADIENTS
    // ═══════════════════════════════════════════════════════════════════════════
    val gradient: Brush,             // Primary gradient
    val gradientSubtle: Brush,       // Subtle background gradient
    val gradientIntense: Brush,      // Intense/vibrant gradient

    // ═══════════════════════════════════════════════════════════════════════════
    // MODE METADATA
    // ═══════════════════════════════════════════════════════════════════════════
    val modeName: String,            // Display name: "COMBAT", "STEALTH", "EMERGENCY"
    val modeSubtitle: String,        // Subtitle: "High Performance", "Low Signature"
    val modeIcon: String,            // Emoji icon: ⚔️, 🥷, 🚨
    val exitButtonText: String,      // "EXIT COMBAT", "EXIT STEALTH", "EXIT EMERGENCY"
    val animationSpeed: Float = 1f   // Animation multiplier (stealth = slower, emergency = faster)
)

/**
 * Centralized theme provider for all operational modes
 * Usage: val theme = CombatTheme.forMode(combatMode)
 */
object CombatTheme {

    // ═══════════════════════════════════════════════════════════════════════════════
    // NORMAL MODE - Calm Cyan/Teal professional theme
    // Clean, modern, trustworthy - the default AetherNet experience
    // ═══════════════════════════════════════════════════════════════════════════════
    val normalTheme = ModeColorScheme(
        // Primary accents - Cyan/Teal
        primary = AppColors.CyanPrimary,                    // #00D4FF
        primaryLight = Color(0xFF5CEFFF),                   // Lighter cyan
        primaryDark = Color(0xFF00A8CC),                    // Darker cyan
        secondary = AppColors.MeshActive,                   // Green accent #00E676
        secondaryLight = Color(0xFF69F0AE),                 // Light green
        secondaryDark = Color(0xFF00C853),                  // Dark green
        tertiary = AppColors.BluePrimary,                   // Blue accent #3B82F6
        accent = AppColors.CyanPrimary,                     // General accent (same as primary)

        // Backgrounds - Dark professional
        background = AppColors.BackgroundDark,              // #0F1419
        backgroundElevated = Color(0xFF151B22),             // Slightly lighter
        surface = AppColors.CardBackground,                 // #1A2332
        surfaceElevated = Color(0xFF222D3D),                // Elevated card
        cardBackground = AppColors.CardBackground,          // #1A2332
        cardBackgroundHover = Color(0xFF243040),            // Hover state

        // Text colors
        textPrimary = AppColors.TextPrimary,                // #F5F5F5
        textSecondary = AppColors.TextSecondary,            // #B0B0B0
        textMuted = AppColors.TextMuted,                    // #6B7280
        textOnPrimary = Color.White,
        textOnSecondary = Color.White,
        textAccent = AppColors.CyanPrimary,                 // Cyan links

        // Borders
        border = Color(0xFF2A3544),                         // Default border
        borderLight = Color(0xFF1E2836),                    // Subtle border
        borderAccent = AppColors.CyanPrimary.copy(alpha = 0.3f),
        divider = Color(0xFF1E2836),

        // Status colors - Standard semantic
        success = AppColors.GreenSuccess,                   // #22C55E
        warning = AppColors.WarningYellow,                  // #F59E0B
        error = AppColors.ThreatHigh,                       // #EF4444
        info = AppColors.AccentBlue,                        // #60A5FA

        // Badges
        badgePrimary = AppColors.CyanPrimary,
        badgeSecondary = AppColors.MeshActive,
        badgeText = Color.White,
        tagBackground = AppColors.CyanPrimary.copy(alpha = 0.15f),

        // Icons
        iconPrimary = AppColors.CyanPrimary,
        iconSecondary = AppColors.MeshActive,
        iconMuted = AppColors.TextMuted,
        iconOnPrimary = Color.White,

        // Effects
        glow = AppColors.CyanPrimary.copy(alpha = 0.4f),
        glowStrong = AppColors.CyanPrimary.copy(alpha = 0.6f),
        shimmer = AppColors.CyanPrimary.copy(alpha = 0.08f),
        overlay = Color.Black.copy(alpha = 0.6f),

        // Gradients
        gradient = AppColors.IntegrityGradient,
        gradientSubtle = Brush.verticalGradient(
            colors = listOf(
                AppColors.BackgroundDark,
                Color(0xFF0F1419)
            )
        ),
        gradientIntense = Brush.horizontalGradient(
            colors = listOf(AppColors.CyanPrimary, AppColors.BluePrimary)
        ),

        // Metadata
        modeName = "AETHERNET",
        modeSubtitle = "Mesh Network Active",
        modeIcon = "📡",
        exitButtonText = "",
        animationSpeed = 1f
    )

    // ═══════════════════════════════════════════════════════════════════════════════
    // HIGH_PERFORMANCE MODE - Intense Red/Orange combat theme
    // Aggressive, urgent, battle-ready - maximum performance & visibility
    // ═══════════════════════════════════════════════════════════════════════════════
    val combatTheme = ModeColorScheme(
        // Primary accents - Red/Crimson
        primary = AppColors.CombatRed,                      // #EF4444
        primaryLight = Color(0xFFF87171),                   // Light red
        primaryDark = Color(0xFFDC2626),                    // Dark red
        secondary = AppColors.CombatOrange,                 // Orange #F97316
        secondaryLight = Color(0xFFFB923C),                 // Light orange
        secondaryDark = Color(0xFFEA580C),                  // Dark orange
        tertiary = Color(0xFFFFD700),                       // Gold accent for emphasis
        accent = AppColors.CombatOrange,                    // Combat accent (orange)

        // Backgrounds - Deep dark red tint
        background = Color(0xFF1A0F0F),                     // Very dark red-black
        backgroundElevated = Color(0xFF231414),             // Slightly lighter
        surface = Color(0xFF1F1215),                        // Dark red surface
        surfaceElevated = Color(0xFF2A1A1C),                // Elevated surface
        cardBackground = Color(0xFF1A0A0A),                 // Deep red card
        cardBackgroundHover = Color(0xFF2D1515),            // Hover state

        // Text colors - High contrast for urgency
        textPrimary = Color(0xFFFFF5F5),                    // Warm white
        textSecondary = Color(0xFFD4B5B5),                  // Muted warm
        textMuted = Color(0xFF9B7A7A),                      // Red-tinted muted
        textOnPrimary = Color.White,
        textOnSecondary = Color.White,
        textAccent = Color(0xFFF87171),                     // Light red links

        // Borders - Red tinted
        border = Color(0xFF3D2020),                         // Red-tinted border
        borderLight = Color(0xFF2D1818),                    // Subtle red border
        borderAccent = AppColors.CombatRed.copy(alpha = 0.4f),
        divider = Color(0xFF2D1818),

        // Status colors - Combat-tuned (more intense)
        success = Color(0xFF4ADE80),                        // Brighter green
        warning = Color(0xFFFFD700),                        // Gold warning
        error = Color(0xFFFF6B6B),                          // Bright red error
        info = Color(0xFFFF9F43),                           // Orange info

        // Badges - Red/Orange
        badgePrimary = AppColors.CombatRed,
        badgeSecondary = AppColors.CombatOrange,
        badgeText = Color.White,
        tagBackground = AppColors.CombatRed.copy(alpha = 0.2f),

        // Icons - Red/Orange
        iconPrimary = AppColors.CombatRed,
        iconSecondary = AppColors.CombatOrange,
        iconMuted = Color(0xFF9B7A7A),
        iconOnPrimary = Color.White,

        // Effects - Intense red glow
        glow = AppColors.CombatRed.copy(alpha = 0.5f),
        glowStrong = AppColors.CombatRed.copy(alpha = 0.7f),
        shimmer = AppColors.CombatOrange.copy(alpha = 0.1f),
        overlay = Color(0xFF1A0A0A).copy(alpha = 0.8f),

        // Gradients - Red to orange
        gradient = AppColors.CombatGradient,
        gradientSubtle = Brush.verticalGradient(
            colors = listOf(
                Color(0xFF1A0F0F),
                Color(0xFF1F1215)
            )
        ),
        gradientIntense = Brush.horizontalGradient(
            colors = listOf(AppColors.CombatRed, AppColors.CombatOrange, Color(0xFFFFD700))
        ),

        // Metadata
        modeName = "COMBAT MODE",
        modeSubtitle = "High Performance",
        modeIcon = "⚔️",
        exitButtonText = "EXIT COMBAT",
        animationSpeed = 1.2f
    )

    // ═══════════════════════════════════════════════════════════════════════════════
    // STEALTH MODE - Mysterious Purple/Violet theme
    // Subtle, elegant, covert - low visibility, maximum discretion
    // ═══════════════════════════════════════════════════════════════════════════════
    val stealthTheme = ModeColorScheme(
        // Primary accents - Purple/Violet
        primary = AppColors.StealthPurple,                  // #A855F7
        primaryLight = AppColors.StealthPurpleLight,        // #C084FC
        primaryDark = AppColors.StealthPurpleDark,          // #9333EA
        secondary = Color(0xFF8B5CF6),                      // Violet accent
        secondaryLight = Color(0xFFA78BFA),                 // Light violet
        secondaryDark = Color(0xFF7C3AED),                  // Dark violet
        tertiary = Color(0xFF06B6D4),                       // Cyan contrast for highlights
        accent = AppColors.StealthPurple,                   // Stealth accent (purple)

        // Backgrounds - Deep purple-black (darker than other modes)
        background = Color(0xFF0D0A12),                     // Very dark purple-black
        backgroundElevated = Color(0xFF13101A),             // Slightly lighter
        surface = Color(0xFF16121F),                        // Dark purple surface
        surfaceElevated = Color(0xFF1E1828),                // Elevated surface
        cardBackground = Color(0xFF0F0A15),                 // Deep purple card
        cardBackgroundHover = Color(0xFF1A1425),            // Hover state

        // Text colors - Muted, less contrast for subtlety
        textPrimary = Color(0xFFE8E3F0),                    // Soft purple-white
        textSecondary = Color(0xFFB8A8CC),                  // Muted purple-gray
        textMuted = Color(0xFF7B6B8F),                      // Purple-tinted muted
        textOnPrimary = Color.White,
        textOnSecondary = Color.White,
        textAccent = AppColors.StealthPurpleLight,          // Light purple links

        // Borders - Purple tinted (very subtle)
        border = Color(0xFF2A2235),                         // Purple-tinted border
        borderLight = Color(0xFF1E1828),                    // Very subtle border
        borderAccent = AppColors.StealthPurple.copy(alpha = 0.3f),
        divider = Color(0xFF1E1828),

        // Status colors - Stealth-tuned (muted, less vibrant)
        success = Color(0xFF34D399),                        // Muted green
        warning = Color(0xFFD4A574),                        // Muted amber/tan
        error = Color(0xFFE57373),                          // Muted red
        info = Color(0xFFB39DDB),                           // Purple info

        // Badges - Purple variants
        badgePrimary = AppColors.StealthPurple,
        badgeSecondary = Color(0xFF8B5CF6),
        badgeText = Color.White,
        tagBackground = AppColors.StealthPurple.copy(alpha = 0.15f),

        // Icons - Purple
        iconPrimary = AppColors.StealthPurple,
        iconSecondary = Color(0xFF8B5CF6),
        iconMuted = Color(0xFF7B6B8F),
        iconOnPrimary = Color.White,

        // Effects - Subtle purple glow (less intense)
        glow = AppColors.StealthPurple.copy(alpha = 0.3f),
        glowStrong = AppColors.StealthPurple.copy(alpha = 0.5f),
        shimmer = AppColors.StealthPurple.copy(alpha = 0.05f),
        overlay = Color(0xFF0D0A12).copy(alpha = 0.85f),

        // Gradients - Purple variants
        gradient = AppColors.StealthGradient,
        gradientSubtle = Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0D0A12),
                Color(0xFF16121F)
            )
        ),
        gradientIntense = Brush.horizontalGradient(
            colors = listOf(AppColors.StealthPurpleDark, AppColors.StealthPurple, Color(0xFF8B5CF6))
        ),

        // Metadata
        modeName = "STEALTH MODE",
        modeSubtitle = "Low Signature",
        modeIcon = "🥷",
        exitButtonText = "EXIT STEALTH",
        animationSpeed = 0.7f  // Slower, more subtle animations
    )

    // ═══════════════════════════════════════════════════════════════════════════════
    // EMERGENCY MODE - High-visibility Amber/Gold theme
    // Urgent, reliable, maximum visibility - critical communications
    // ═══════════════════════════════════════════════════════════════════════════════
    val emergencyTheme = ModeColorScheme(
        // Primary accents - Amber/Gold
        primary = AppColors.EmergencyAmber,                 // #F59E0B
        primaryLight = AppColors.EmergencyAmberLight,       // #FBBF24
        primaryDark = AppColors.EmergencyAmberDark,         // #D97706
        secondary = Color(0xFFFBBF24),                      // Gold/Yellow
        secondaryLight = Color(0xFFFCD34D),                 // Light gold
        secondaryDark = Color(0xFFF59E0B),                  // Dark gold
        tertiary = Color(0xFFFF6B35),                       // Orange-red for alerts
        accent = AppColors.EmergencyAmber,                  // Emergency accent (amber)

        // Backgrounds - Warm dark with amber tint
        background = Color(0xFF151008),                     // Dark warm black
        backgroundElevated = Color(0xFF1D150D),             // Slightly lighter
        surface = Color(0xFF1A1610),                        // Warm surface
        surfaceElevated = Color(0xFF241E15),                // Elevated surface
        cardBackground = Color(0xFF151008),                 // Dark amber card
        cardBackgroundHover = Color(0xFF2A2010),            // Hover state

        // Text colors - High contrast for visibility
        textPrimary = Color(0xFFFFFBEB),                    // Warm white/cream
        textSecondary = Color(0xFFD4C4A8),                  // Warm gray
        textMuted = Color(0xFF9A8B70),                      // Amber-tinted muted
        textOnPrimary = Color(0xFF1A0F05),                  // Dark text on amber (high contrast)
        textOnSecondary = Color(0xFF1A0F05),
        textAccent = Color(0xFFFBBF24),                     // Gold links

        // Borders - Amber tinted
        border = Color(0xFF3D3020),                         // Amber-tinted border
        borderLight = Color(0xFF2A2418),                    // Subtle border
        borderAccent = AppColors.EmergencyAmber.copy(alpha = 0.4f),
        divider = Color(0xFF2A2418),

        // Status colors - Emergency-tuned (high visibility)
        success = Color(0xFF22C55E),                        // Standard green
        warning = Color(0xFFFF6B35),                        // Orange-red warning
        error = Color(0xFFEF4444),                          // Bright red
        info = Color(0xFFFBBF24),                           // Gold info (primary color)

        // Badges - Amber/Gold
        badgePrimary = AppColors.EmergencyAmber,
        badgeSecondary = Color(0xFFFBBF24),
        badgeText = Color(0xFF1A0F05),                      // Dark text for visibility
        tagBackground = AppColors.EmergencyAmber.copy(alpha = 0.2f),

        // Icons - Amber/Gold
        iconPrimary = AppColors.EmergencyAmber,
        iconSecondary = Color(0xFFFBBF24),
        iconMuted = Color(0xFF9A8B70),
        iconOnPrimary = Color(0xFF1A0F05),                  // Dark icons on amber

        // Effects - Bright amber glow (high visibility)
        glow = AppColors.EmergencyAmber.copy(alpha = 0.5f),
        glowStrong = AppColors.EmergencyAmber.copy(alpha = 0.7f),
        shimmer = AppColors.EmergencyAmber.copy(alpha = 0.12f),
        overlay = Color(0xFF151008).copy(alpha = 0.75f),

        // Gradients - Amber to gold
        gradient = AppColors.EmergencyGradient,
        gradientSubtle = Brush.verticalGradient(
            colors = listOf(
                Color(0xFF151008),
                Color(0xFF1A1610)
            )
        ),
        gradientIntense = Brush.horizontalGradient(
            colors = listOf(AppColors.EmergencyAmberDark, AppColors.EmergencyAmber, Color(0xFFFBBF24))
        ),

        // Metadata
        modeName = "EMERGENCY MODE",
        modeSubtitle = "Maximum Reliability",
        modeIcon = "🚨",
        exitButtonText = "EXIT EMERGENCY",
        animationSpeed = 1.5f  // Faster, more urgent animations
    )

    /**
     * Get theme for a specific CombatMode
     * @param mode The current CombatMode from CombatModeManagerEnhanced
     * @return ModeColorScheme with all colors and settings for that mode
     */
    fun forMode(mode: com.aethernet.combat.CombatMode): ModeColorScheme {
        return when (mode) {
            com.aethernet.combat.CombatMode.NORMAL -> normalTheme
            com.aethernet.combat.CombatMode.HIGH_PERFORMANCE -> combatTheme
            com.aethernet.combat.CombatMode.STEALTH -> stealthTheme
            com.aethernet.combat.CombatMode.EMERGENCY -> emergencyTheme
        }
    }

    /**
     * Check if currently in any special mode (not NORMAL)
     */
    fun isSpecialMode(mode: com.aethernet.combat.CombatMode): Boolean {
        return mode != com.aethernet.combat.CombatMode.NORMAL
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// EXTENSION FUNCTIONS FOR EASY THEME ACCESS
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Get the current mode's theme from MeshNetworkState
 * Usage: meshState.modeTheme.primary
 */
val com.aethernet.ui.home.MeshNetworkState.modeTheme: ModeColorScheme
    get() = CombatTheme.forMode(
        if (this.isCombatMode) com.aethernet.combat.CombatMode.HIGH_PERFORMANCE
        else com.aethernet.combat.CombatMode.NORMAL
    )

/**
 * Check if in special mode from MeshNetworkState
 * Usage: if (meshState.isSpecialMode) { ... }
 */
val com.aethernet.ui.home.MeshNetworkState.isSpecialMode: Boolean
    get() = this.isCombatMode

/**
 * Get the primary accent color for current mode
 * Replaces: if (meshState.isCombatMode) AppColors.CombatRed else AppColors.CyanPrimary
 * Usage: meshState.accentColor
 */
val com.aethernet.ui.home.MeshNetworkState.accentColor: Color
    get() = if (this.isCombatMode) AppColors.CombatRed else AppColors.CyanPrimary

/**
 * Get the background color for current mode
 * Usage: meshState.modeBackground
 */
val com.aethernet.ui.home.MeshNetworkState.modeBackground: Color
    get() = CombatTheme.forMode(
        if (this.isCombatMode) com.aethernet.combat.CombatMode.HIGH_PERFORMANCE
        else com.aethernet.combat.CombatMode.NORMAL
    ).background

/**
 * Get card background for current mode
 * Usage: meshState.modeCardBackground
 */
val com.aethernet.ui.home.MeshNetworkState.modeCardBackground: Color
    get() = if (this.isCombatMode)
        CombatTheme.forMode(com.aethernet.combat.CombatMode.HIGH_PERFORMANCE).cardBackground
    else
        AppColors.CardBackground

// ═══════════════════════════════════════════════════════════════════════════════
// Extension functions for Mesh module's NetworkMeshState
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Get the current mode's theme from NetworkMeshState (mesh module)
 * Usage: meshState.modeTheme.primary
 */
val com.aethernet.ui.mesh.NetworkMeshState.modeTheme: ModeColorScheme
    get() = CombatTheme.forMode(
        if (this.isCombatMode) com.aethernet.combat.CombatMode.HIGH_PERFORMANCE
        else com.aethernet.combat.CombatMode.NORMAL
    )

/**
 * Check if in special mode from NetworkMeshState (mesh module)
 */
val com.aethernet.ui.mesh.NetworkMeshState.isSpecialMode: Boolean
    get() = this.isCombatMode

/**
 * Quick access to accent color for NetworkMeshState (mesh module)
 */
val com.aethernet.ui.mesh.NetworkMeshState.accentColor: Color
    get() = if (this.isCombatMode) AppColors.CombatRed else AppColors.CyanPrimary

// ═══════════════════════════════════════════════════════════════════════════════
// STEP 2: MERGED SHAPES & ENUMS (COMPLETE)
// ═══════════════════════════════════════════════════════════════════════════════

// --- Shapes ---
val CyberShape = RoundedCornerShape(8.dp)
val AppShape = RoundedCornerShape(12.dp)

// --- Enums (Merged from ALL files) ---

enum class ThreatLevel {
    NONE,
    LOW,
    ELEVATED,
    HIGH,
    CRITICAL; // <-- Added from HomeScreenTestActivity

    fun getColor(): Color = when (this) {
        NONE -> AppColors.TextSecondary
        LOW -> AppColors.ThreatLow
        ELEVATED -> AppColors.CombatOrange  // Make sure this line exists
        HIGH -> AppColors.ThreatHigh
        CRITICAL -> AppColors.CombatRed
    }
}

enum class MeshConnectionType { WIFI_DIRECT, WIFI_AWARE, BLUETOOTH_LE, HYBRID, OFFLINE }
enum class NodeType { HUMAN, DEVICE, RELAY, GATEWAY }
enum class NodeStatus { ONLINE, IDLE, OFFLINE, CRITICAL }
enum class ChatStatus {
    ONLINE, OFFLINE, ALERT, IDLE;

    fun getColor(): Color = when (this) {
        ONLINE  -> AppColors.MeshActive          // green
        OFFLINE -> AppColors.TextSecondary       // grey
        ALERT   -> AppColors.ThreatHigh          // red
        IDLE    -> AppColors.WarningYellow       // ✅ yellow
    }
}
enum class MessageType {
    TEXT, FILE, IMAGE, VIDEO
}
enum class MessageStatus {
    SENT, DELIVERED, READ
}
enum class ChatFilter(val label: String) {
    ALL("ALL NODES"), ENCRYPTED("ENCRYPTED"), ALERT("ALERT THREATS")
}

// ═══════════════════════════════════════════════════════════════════════════════
// UI MODEL TYPES FOR HOME/MESH SCREENS
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Warning item for combat mode and system alerts
 */
data class WarningItem(
    val icon: String,
    val title: String,
    val description: String,
    val severity: WarningSeverity
)

/**
 * Severity levels for warnings
 */
enum class WarningSeverity { CRITICAL, HIGH, MEDIUM, INFO }

/**
 * Partition warning state for mesh network
 */
data class PartitionWarningState(
    val isPartitioned: Boolean = false,
    val partitionCount: Int = 1,
    val reachableNodes: Int = 0,
    val unreachableNodes: Int = 0
)

/**
 * Message queue status
 */
data class QueueStatus(
    val pendingMessages: Int = 0,
    val hasQueuedMessages: Boolean = false
)

/**
 * Power/battery status
 */
data class PowerStatus(
    val batteryLevel: Int = 100,
    val isCharging: Boolean = false,
    val temperature: Float = 25f,
    val isPowerSaveMode: Boolean = false,
    val estimatedDrain: PowerDrainLevel = PowerDrainLevel.MINIMAL
)

/**
 * Power drain levels
 */
enum class PowerDrainLevel {
    MINIMAL, LOW, MODERATE, HIGH, EXTREME
}

/**
 * Encryption status for mesh connections
 */
data class EncryptionStatus(
    val allEncrypted: Boolean = true,
    val encryptedCount: Int = 0,
    val totalConnections: Int = 0
)

// ═══════════════════════════════════════════════════════════════════════════════
// STEP 3: CENTRALIZED HELPER FUNCTIONS (COMPLETE)
// ═══════════════════════════════════════════════════════════════════════════════

fun getSignalColor(signal: Float): Color {
    return when {
        signal > 0.8f -> AppColors.MeshActive
        signal > 0.5f -> AppColors.ThreatLow
        else -> AppColors.ThreatHigh
    }
}

fun getLatencyColor(latency: Int): Color {
    return when {
        latency < 50 -> AppColors.MeshActive
        latency < 150 -> AppColors.ThreatLow
        else -> AppColors.MetricBad
    }
}

fun getBatteryColor(level: Int): Color {
    return when {
        level > 50 -> AppColors.MetricGood
        level > 20 -> AppColors.ThreatLow
        else -> AppColors.MetricBad
    }
}

fun getMetricColor(usage: Float): Color {
    return when {
        usage < 0.6f -> AppColors.MetricGood
        usage < 0.8f -> AppColors.ThreatLow
        else -> AppColors.MetricBad
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// STEP 4: CENTRALIZED COMPOSABLE HELPERS (COMPLETE)
// ═══════════════════════════════════════════════════════════════════════════════
// Add this to your AppTheme.kt file

fun formatLastSeen(timestamp: Long): String {
    val diff = (System.currentTimeMillis() - timestamp) / 1000
    return when {
        diff < 60 -> "Just now"
        diff < 3600 -> "${diff / 60}m ago"
        diff < 86400 -> "${diff / 3600}h ago"
        else -> "${diff / 86400}d ago"
    }
}
@Composable
fun rememberDeviceCapabilitiesForMesh(): DeviceCapabilitiesManager.DeviceProfile {
    val context = LocalContext.current
    return remember {
        DeviceCapabilitiesManager.getCurrentProfile(context)
    }
}
@Composable
fun PulsingGlowModifier(isPulsing: Boolean, color: Color): Modifier {
    if (!isPulsing) return Modifier
    val infiniteTransition = rememberInfiniteTransition(label = "pulsingGlow")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "alphaPulse"
    )
    return Modifier.border(
        width = 2.dp,
        color = color.copy(alpha = alpha),
        shape = CircleShape
    )
}
@Composable
fun GradientButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    gradient: Brush
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient)
                .alpha(if (enabled) 1f else 0.5f),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )
        }
    }
}

@Composable
fun GlowBorderBox(
    modifier: Modifier = Modifier,
    borderColor: Color = AppColors.AccentBlue,
    shape: Shape = CyberShape,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .border(1.dp, borderColor.copy(alpha = 0.5f), shape)
            .background(Color.Black.copy(alpha = 0.3f), shape)
            .clip(shape)
            .padding(1.dp)
    ) {
        content()
        // ... (Canvas code if you have it)
    }
}
// Performance configuration helpers for messaging module
object AppPerformanceConfig {
    fun getAnimationDurationMultiplier(tier: DeviceCapabilitiesManager.PerformanceTier): Float {
        return when (tier) {
            DeviceCapabilitiesManager.PerformanceTier.HIGH -> 1.0f
            DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 1.2f
            DeviceCapabilitiesManager.PerformanceTier.LOW -> 1.5f
        }
    }

    fun getMaxParticleCount(tier: DeviceCapabilitiesManager.PerformanceTier): Int {
        return when (tier) {
            DeviceCapabilitiesManager.PerformanceTier.HIGH -> 30
            DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 15
            DeviceCapabilitiesManager.PerformanceTier.LOW -> 0
        }
    }
}

// Add missing color reference
object AetherNetColors {
    // Reference to AppColors for compatibility
    val CyanPrimary = AppColors.CyanPrimary
    val CyanLight = AppColors.AccentBlue
    val BluePrimary = AppColors.BluePrimary
    val BlueLight = AppColors.AccentBlue.copy(alpha = 0.7f)
    val BlueDeep = AppColors.BluePrimary.copy(alpha = 0.8f)
    val DarkBg = AppColors.BackgroundDark
    val CardBg = AppColors.CardBackground
    val TextPrimary = AppColors.TextPrimary
    val TextSecondary = AppColors.TextSecondary
    val TextMuted = AppColors.TextMuted
    val TextTertiary = AppColors.TextMuted.copy(alpha = 0.7f)
    val GreenSuccess = AppColors.GreenSuccess
    val RedDanger = AppColors.ThreatHigh
    val YellowWarning = AppColors.WarningYellow
    val BorderColor = AppColors.CardBorder
    val YellowLight = Color(0xFFFFF5A5)   // soft yellow highlight
    val GreenDark   = Color(0xFF0E3A23)   // deep dark green


}