package com.aethernet.settings

import android.net.Uri

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * SETTINGS DATA MODELS
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Comprehensive data models for all settings categories.
 * These models are used for persistence, UI state, and backend communication.
 */

// ═══════════════════════════════════════════════════════════════════════════════
// PROFILE MODELS
// ═══════════════════════════════════════════════════════════════════════════════

data class ProfileUpdateRequest(
    val displayName: String? = null,
    val bio: String? = null,
    val avatarUri: String? = null
)

data class AccountExportResult(
    val success: Boolean,
    val filePath: String? = null,
    val error: String? = null
)

// ═══════════════════════════════════════════════════════════════════════════════
// ACCOUNT/SYSTEM/NETWORK/SECURITY MODELS
// ═══════════════════════════════════════════════════════════════════════════════

data class AccountSettings(
    // Auth settings
    val autoLogin: Boolean = true,
    val sessionTimeout: Int = 30, // minutes
    val twoFactorEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val accountCreatedDate: Long = 0L,
    val lastPasswordChange: Long = 0L,
    // Profile/identity fields for UI
    val username: String = "",
    val email: String = "",
    val nodeId: String = "",
    val lastActive: Long = System.currentTimeMillis(),
    val profileVisibility: ProfileVisibility = ProfileVisibility.PUBLIC,
    val allowFriendRequests: Boolean = true,
    val showOnlineStatus: Boolean = true
)

enum class ProfileVisibility {
    PUBLIC, FRIENDS_ONLY, PRIVATE
}

data class SystemSettings(
    val theme: ThemeMode = ThemeMode.AUTO,
    val language: String = "en",
    val fontSize: FontSize = FontSize.MEDIUM,
    val hapticFeedback: Boolean = true,
    val animations: Boolean = true,
    val performanceTier: SystemPerformanceTier = SystemPerformanceTier.AUTO,
    val reducedMotion: Boolean = false,
    val highContrast: Boolean = false,
    // UI performance fields
    val enableAnimations: Boolean = true,
    val enableParticles: Boolean = true,
    val enableBlur: Boolean = true,
    val targetFrameRate: Int = 60,
    val powerSavingMode: Boolean = false,
    val adaptivePerformance: Boolean = true,
    val maxCacheSize: Int = 256, // MB
    val autoCleanCache: Boolean = true
)

enum class SystemPerformanceTier {
    LOW, MEDIUM, HIGH, AUTO
}

enum class ThemeMode {
    LIGHT, DARK, AUTO
}

enum class FontSize(val scale: Float) {
    SMALL(0.85f), MEDIUM(1.0f), LARGE(1.15f), EXTRA_LARGE(1.3f)
}

data class NetworkSettings(
    val autoConnectEnabled: Boolean = true,
    val preferredNetworkType: NetworkType = NetworkType.ALL,
    val maxConcurrentConnections: Int = 10,
    val connectionTimeout: Int = 30,
    val retryAttempts: Int = 3,
    val keepAliveInterval: Int = 60,
    val dnsOverride: String? = null,
    val proxyEnabled: Boolean = false,
    val proxyHost: String? = null,
    val proxyPort: Int? = null,
    // Mesh network fields for UI
    val meshEnabled: Boolean = true,
    val wifiDirectEnabled: Boolean = true,
    val bluetoothLEEnabled: Boolean = true,
    val maxConnections: Int = 8,
    val autoReconnect: Boolean = true,
    val scanInterval: Int = 30, // seconds
    val transmitPower: TransmitPower = TransmitPower.MEDIUM,
    val encryptionMode: EncryptionStrength = EncryptionStrength.AES_256,
    val packetCompression: Boolean = true,
    val qosEnabled: Boolean = true
)

enum class TransmitPower {
    LOW, MEDIUM, HIGH, MAX
}

enum class NetworkType {
    ALL, WIFI_ONLY, CELLULAR_ONLY, MESH_ONLY
}

data class SecuritySettings(
    val encryptionEnabled: Boolean = true,
    val encryptionStrength: EncryptionStrength = EncryptionStrength.AES_256,
    val autoLockEnabled: Boolean = true,
    val autoLockTimeout: Int = 5, // minutes
    val biometricUnlock: Boolean = false,
    val allowScreenshots: Boolean = true,
    val secureBootstrap: Boolean = true,
    val trustOnFirstUse: Boolean = false,
    val requireVerification: Boolean = true,
    // Additional security fields for UI
    val biometricEnabled: Boolean = false,
    val endToEndEncryption: Boolean = true,
    val keyRotationInterval: Int = 24, // hours
    val perfectForwardSecrecy: Boolean = true,
    val signatureVerification: Boolean = true,
    val trustedNodesOnly: Boolean = false,
    val anomalyDetection: Boolean = true
)

enum class EncryptionStrength {
    AES_128, AES_256, CHACHA20_POLY1305
}

// ═══════════════════════════════════════════════════════════════════════════════
// DIAGNOSTICS & ADVANCED MODELS
// ═══════════════════════════════════════════════════════════════════════════════

data class DiagnosticsData(
    val cpuUsage: Float = 0f,
    val memoryUsage: Float = 0f,
    val networkLatency: Int = 0,
    val packetLoss: Float = 0f,
    val activeConnections: Int = 0,
    val uptime: Long = 0L,
    val messagesProcessed: Int = 0,
    val dataTransferred: Float = 0f, // MB
    val nodeCount: Int = 0,
    val queueDepth: Int = 0,
    val errorRate: Float = 0f
)

data class AdvancedSettings(
    val developerMode: Boolean = false,
    val debugLogging: Boolean = false,
    val verboseLogging: Boolean = false,
    val experimentalFeatures: Boolean = false,
    val crashReporting: Boolean = true,
    val analyticsEnabled: Boolean = true,
    val betaFeatures: Boolean = false,
    val networkLogging: Boolean = false,
    val sqlLogging: Boolean = false,
    val performanceMonitoring: Boolean = true,
    // Additional fields for UI
    val verboseNetworkLogs: Boolean = false,
    val telemetryEnabled: Boolean = true,
    val advancedMetrics: Boolean = false
)

// SystemLog and LogLevel are defined in com.aethernet.settings.diagnostics.SystemLogBus