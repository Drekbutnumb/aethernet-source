package com.aethernet.models

import java.util.UUID

// ═══════════════════════════════════════════════════════════════════════════════
// DATA CLASSES FOR DISCOVERY
// ═══════════════════════════════════════════════════════════════════════════════

data class DiscoveryState(
    val isScanning: Boolean = false,
    val scanProgress: Float = 0f,
    val devicesFound: Int = 0,
    val scanMode: ScanMode = ScanMode.BALANCED,
    val isVisible: Boolean = true,
    val isCombatMode: Boolean = false,
    val error: String? = null
)

data class DiscoveredDevice(
    val id: String,
    val name: String,
    val deviceType: DeviceType,
    val signalStrength: Float, // 0.0 to 1.0
    val distance: Float?, // in meters
    val connectionType: ConnectionType,
    val status: DiscoveryStatus,
    val batteryLevel: Int?, // 0 to 100
    val lastSeen: Long,
    val isTrusted: Boolean,
    val radarX: Float, // 0.0 to 1.0
    val radarY: Float  // 0.0 to 1.0
)

data class ConnectionRequest(
    val id: String,
    val deviceId: String,
    val deviceName: String,
    val timestamp: Long
)

data class TrustedFriend(
    val id: String,
    val name: String,
    val deviceId: String,
    val isOnline: Boolean,
    val signalStrength: Float?, // 0.0 to 1.0
    val lastSeen: Long,
    val avatar: String = "🛡️" // Added avatar from your original VM
)

data class DiscoveryLog(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long,
    val action: String,
    val deviceName: String,
    val success: Boolean
)

// ═══════════════════════════════════════════════════════════════════════════════
// ENUMS & EVENTS
// ═══════════════════════════════════════════════════════════════════════════════

enum class ScanMode { AGGRESSIVE, BALANCED, LOW_POWER }

// This fixes 'Unresolved reference: Tablet'
enum class DeviceType { PHONE, LAPTOP, RELAY, WATCH, UNKNOWN, TABLET }

enum class ConnectionType { WIFI_DIRECT, BLE, HYBRID, OFFLINE }
enum class DiscoveryStatus { IDLE, CONNECTING, CONNECTED, FAILED, REQUESTED }

// (These are from your ViewModel's error/success sealed classes)
sealed class DiscoveryError {
    data class InitializationFailed(val message: String) : DiscoveryError()
    data class ScanFailed(val message: String) : DiscoveryError()
    data class RefreshFailed(val message: String) : DiscoveryError()
    data class ConnectionFailed(val deviceName: String, val message: String) : DiscoveryError()
    data class RequestFailed(val message: String) : DiscoveryError()
    data class FriendAddFailed(val message: String) : DiscoveryError()
    data class PingFailed(val deviceName: String) : DiscoveryError()
    data class InvalidInput(val message: String) : DiscoveryError()
    data class NetworkError(val message: String) : DiscoveryError()
    data class PermissionDenied(val permission: String) : DiscoveryError()
}

sealed class DiscoverySuccess {
    data class ScanCompleted(val devicesFound: Int) : DiscoverySuccess()
    data class DevicesRefreshed(val count: Int) : DiscoverySuccess()
    data class DeviceConnected(val deviceName: String) : DiscoverySuccess()
    data class RequestAccepted(val deviceName: String) : DiscoverySuccess()
    data class FriendAdded(val friendName: String) : DiscoverySuccess()
    data class FriendPinged(val friendName: String) : DiscoverySuccess()
}

// ═══════════════════════════════════════════════════════════════════════════════
// (Classes your original production ViewModel needed)
// ═══════════════════════════════════════════════════════════════════════════════

data class TrustedDevice(
    val id: String,
    val name: String,
    val deviceId: String,
    val lastSeen: Long
)

sealed class DeviceUpdate {
    data class Discovered(val device: DiscoveredDevice) : DeviceUpdate()
    data class Lost(val deviceId: String) : DeviceUpdate()
    data class Updated(val device: DiscoveredDevice) : DeviceUpdate()
}

data class ConnectionResult(
    val isSuccess: Boolean,
    val error: String? = null
)

data class TrustResult(
    val isSuccess: Boolean,
    val device: TrustedDevice? = null,
    val error: String? = null
)

data class ScanProgress(
    val percentage: Float,
    val devices: List<DiscoveredDevice>
)