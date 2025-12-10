package com.aethernet.ui.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.network.connection.ConnectionManager
import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.entities.FriendshipStatus
import com.aethernet.discovery.DiscoveredPeerInfo
import com.aethernet.discovery.FriendAwareDiscoveryService
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.ui.discovery.DiscoveryControlRepository
import com.aethernet.ui.discovery.ControlPanelState
import com.aethernet.friends.repository.FriendsRepository
import com.aethernet.friends.repository.FriendActionResult
import com.aethernet.models.ConnectionRequest
import com.aethernet.models.ConnectionType
import com.aethernet.models.DeviceType
import com.aethernet.models.DiscoveredDevice
import com.aethernet.models.DiscoveryError
import com.aethernet.models.DiscoveryLog
import com.aethernet.models.DiscoveryState
import com.aethernet.models.DiscoverySuccess
import com.aethernet.models.TrustedFriend

import com.aethernet.network.transport.FriendDiscoveryStatus
import com.aethernet.network.transport.ScanMode
import com.aethernet.network.transport.TransportManager
import com.aethernet.ui.components.NodeRelationship
import com.aethernet.ui.components.UnifiedNodeData

import com.aethernet.ui.discovery.DiscoveredPeerUI
import com.aethernet.ui.discovery.TrustedFriendUI
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import com.aethernet.models.*
import com.aethernet.models.DiscoveryStatus as DiscoveryStatus
/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * DISCOVERY VIEW MODEL - PRODUCTION VERSION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Manages device discovery operations with real service integration.
 * Uses Hilt for dependency injection - no manual Factory needed.
 */

// Action sealed class for discovery operations
sealed class DiscoveryAction {
    object StartScan : DiscoveryAction()
    object StopScan : DiscoveryAction()
    data class ChangeScanMode(val mode: ScanMode) : DiscoveryAction()
    object RefreshScan : DiscoveryAction()
    data class ConnectToDevice(val device: DiscoveredDevice) : DiscoveryAction()
    data class AcceptRequest(val request: ConnectionRequest) : DiscoveryAction()
    data class DeclineRequest(val request: ConnectionRequest) : DiscoveryAction()
    data class CancelRequest(val request: ConnectionRequest) : DiscoveryAction()
    data class AddFriendById(val id: String) : DiscoveryAction()
    data class RemoveFriend(val friend: TrustedFriend) : DiscoveryAction()
    data class PingFriend(val friend: TrustedFriend) : DiscoveryAction()
    data class ViewNodeProfile(val nodeId: String) : DiscoveryAction()
    data class BlockUser(val userId: String) : DiscoveryAction()  // ADD THIS

    object ToggleVisibility : DiscoveryAction()
    object ToggleCombatMode : DiscoveryAction()
}

// Navigation events sealed class
sealed class DiscoveryEvent {
    data class NavigateToNodeProfile(val nodeId: String) : DiscoveryEvent()
}

@HiltViewModel
class DiscoveryViewModel @Inject constructor(
    private val meshDiscoveryService: MeshDiscoveryService,
    private val friendAwareDiscovery: FriendAwareDiscoveryService,
    private val friendsRepository: FriendsRepository,
    private val transportManager: TransportManager,
    private val connectionManager: ConnectionManager,
    private val discoveryControlRepository: DiscoveryControlRepository,
    private val friendDao: FriendDao
) : ViewModel() {

    // ═══════════════════════════════════════════════════════════════════════════
    // STATE MANAGEMENT
    // ═══════════════════════════════════════════════════════════════════════════

    private val _discoveryState = MutableStateFlow(DiscoveryState())
    val discoveryState: StateFlow<DiscoveryState> = _discoveryState.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _connectionRequests = MutableStateFlow<List<ConnectionRequest>>(emptyList())
    val connectionRequests: StateFlow<List<ConnectionRequest>> = _connectionRequests.asStateFlow()

    private val _trustedFriends = MutableStateFlow<List<TrustedFriend>>(emptyList())
    val trustedFriends: StateFlow<List<TrustedFriend>> = _trustedFriends.asStateFlow()

    private val _discoveryLogs = MutableStateFlow<List<DiscoveryLog>>(emptyList())
    val discoveryLogs: StateFlow<List<DiscoveryLog>> = _discoveryLogs.asStateFlow()

    private val _errorEvents = MutableSharedFlow<DiscoveryError>(replay = 0, extraBufferCapacity = 1)
    val errorEvents: SharedFlow<DiscoveryError> = _errorEvents.asSharedFlow()

    // ═══════════════════════════════════════════════════════════════════════════
    // PRIVATE PROPERTIES (existing code continues)
    // ═══════════════════════════════════════════════════════════════════════════
    private val _successEvents = MutableSharedFlow<DiscoverySuccess>(replay = 0, extraBufferCapacity = 1)
    val successEvents: SharedFlow<DiscoverySuccess> = _successEvents.asSharedFlow()

    // Navigation events
    private val _events = MutableSharedFlow<DiscoveryEvent>()
    val events: SharedFlow<DiscoveryEvent> = _events.asSharedFlow()

    // Expose controlState from repository for Control Panel
    val controlState: StateFlow<ControlPanelState> = discoveryControlRepository.controlState

    // ═══════════════════════════════════════════════════════════════════════════
    // PRIVATE PROPERTIES
    // ═══════════════════════════════════════════════════════════════════════════

    private var scanJob: Job? = null
    private var refreshJob: Job? = null
    private var deviceUpdateJob: Job? = null
    private var requestTimeoutJob: Job? = null

    private val deviceCache = mutableMapOf<String, DiscoveredDevice>()
    private val pendingOperations = mutableSetOf<String>()

    init {
        initializeViewModel()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // INITIALIZATION - REAL DATA OBSERVATION
    // ═══════════════════════════════════════════════════════════════════════════

    private fun initializeViewModel() {
        observeDiscoveredPeers()
        observeFriends()
        observeConnectionRequests()
        startPeriodicUpdates()

        addLog(DiscoveryLog(
            timestamp = System.currentTimeMillis(),
            action = "Discovery Initialized",
            deviceName = "System",
            success = true
        ))
    }

    /**
     * Observe discovered peers from FriendAwareDiscoveryService
     * Maps DiscoveredPeerInfo to DiscoveredDevice for UI
     */
    private fun observeDiscoveredPeers() {
        viewModelScope.launch {
            friendAwareDiscovery.discoveredPeers.collect { peersMap ->
                _discoveredDevices.value = peersMap.values.mapIndexed { index, peer ->
                    mapPeerToDevice(peer, index, peersMap.size)
                }
                _discoveryState.update { it.copy(devicesFound = _discoveredDevices.value.size) }
            }
        }
    }

    /**
     * Map DiscoveredPeerInfo to DiscoveredDevice
     */
    private fun mapPeerToDevice(peer: DiscoveredPeerInfo, index: Int, total: Int): DiscoveredDevice {
        // Calculate radar position in a circular pattern
        val angle = if (total > 0) (index.toFloat() / total.toFloat()) * 2f * Math.PI.toFloat() else 0f
        val radius = 0.3f + Random.nextFloat() * 0.4f // Random radius for visual variety

        // Extract info from transportInfo map if available
        val displayName = peer.transportInfo["displayName"] as? String
            ?: peer.transportInfo["name"] as? String
            ?: "Device-${peer.peerId.takeLast(4)}"

        val rssi = (peer.transportInfo["rssi"] as? Number)?.toInt()
        val signalStrength = rssi?.let { ((it + 100).coerceIn(0, 100)) / 100f } ?: 0.5f

        val batteryLevel = (peer.transportInfo["battery"] as? Number)?.toInt()
            ?: (peer.transportInfo["batteryLevel"] as? Number)?.toInt()

        val deviceTypeStr = peer.transportInfo["deviceType"] as? String
        val deviceType = when (deviceTypeStr?.lowercase()) {
            "phone", "smartphone" -> DeviceType.PHONE
            "laptop", "computer" -> DeviceType.LAPTOP
            "tablet" -> DeviceType.TABLET
            "watch", "wearable" -> DeviceType.WATCH
            "relay", "hub" -> DeviceType.RELAY
            else -> DeviceType.PHONE // Default
        }

        val connectionTypeStr = peer.transportInfo["transport"] as? String
        val connectionType = when (connectionTypeStr?.lowercase()) {
            "wifi", "wifi_direct", "wifidirect" -> ConnectionType.WIFI_DIRECT
            "ble", "bluetooth_le" -> ConnectionType.BLE
            "hybrid" -> ConnectionType.HYBRID
            else -> ConnectionType.WIFI_DIRECT
        }

        return DiscoveredDevice(
            id = peer.peerId,
            name = displayName,
            deviceType = deviceType,
            signalStrength = signalStrength,
            distance = null, // Not available from peer info
            connectionType = connectionType,
            status = if (peer.isOnline) com.aethernet.models.DiscoveryStatus.IDLE else com.aethernet.models.DiscoveryStatus.IDLE,            batteryLevel = batteryLevel,
            lastSeen = peer.lastSeenAt,
            isTrusted = peer.isFriend,
            radarX = 0.5f + cos(angle) * radius * 0.5f,
            radarY = 0.5f + sin(angle) * radius * 0.5f
        )
    }

    /**
     * Observe friends from database
     */
    private fun observeFriends() {
        viewModelScope.launch {
            friendDao.getAcceptedFriends().collect { friends ->
                _trustedFriends.value = friends.map { friend ->
                    TrustedFriend(
                        id = friend.oduserId,
                        name = friend.displayName,
                        deviceId = friend.oduserId, // Use oduserId as device identifier
                        avatar = "👤", // Default avatar
                        isOnline = friend.isOnline,
                        signalStrength = if (friend.isOnline) 0.7f + Random.nextFloat() * 0.3f else null,
                        lastSeen = friend.lastSeenAt
                    )
                }
            }
        }
    }

    /**
     * Observe incoming friend requests
     */
    private fun observeConnectionRequests() {
        viewModelScope.launch {
            friendDao.getIncomingRequests().collect { requests ->
                _connectionRequests.value = requests.map { friend ->
                    ConnectionRequest(
                        id = friend.oduserId,
                        deviceId = friend.oduserId, // Use oduserId as device identifier
                        deviceName = friend.displayName,
                        timestamp = friend.createdAt
                    )
                }
            }
        }
    }

    /**
     * Start periodic updates for device states
     */
    private fun startPeriodicUpdates() {
        deviceUpdateJob = viewModelScope.launch {
            while (isActive) {
                delay(5000) // Update every 5 seconds
                processRequestTimeouts()
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // ACTION HANDLER - WIRED TO REAL SERVICES
    // ═══════════════════════════════════════════════════════════════════════════

    fun onAction(action: DiscoveryAction) {
        when (action) {
            is DiscoveryAction.StartScan -> startDiscovery()
            is DiscoveryAction.StopScan -> stopDiscovery()
            is DiscoveryAction.ChangeScanMode -> changeScanMode(action.mode)
            is DiscoveryAction.RefreshScan -> refreshScan()
            is DiscoveryAction.ConnectToDevice -> connectToDevice(action.device)
            is DiscoveryAction.AcceptRequest -> acceptConnectionRequest(action.request)
            is DiscoveryAction.DeclineRequest -> declineConnectionRequest(action.request)
            is DiscoveryAction.CancelRequest -> cancelConnectionRequest(action.request)
            is DiscoveryAction.AddFriendById -> addFriendById(action.id)
            is DiscoveryAction.RemoveFriend -> removeFriend(action.friend)
            is DiscoveryAction.PingFriend -> pingFriend(action.friend)
            is DiscoveryAction.ViewNodeProfile -> viewNodeProfile(action.nodeId)
            is DiscoveryAction.BlockUser -> blockUser(action.userId)
            is DiscoveryAction.ToggleVisibility -> toggleVisibility()
            is DiscoveryAction.ToggleCombatMode -> toggleCombatMode()
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // NAVIGATION ACTIONS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun viewNodeProfile(nodeId: String) {
        viewModelScope.launch {
            _events.emit(DiscoveryEvent.NavigateToNodeProfile(nodeId))
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // CONTROL ACTIONS - DELEGATE TO REPOSITORY
    // ═══════════════════════════════════════════════════════════════════════════

    fun startDiscovery() {
        discoveryControlRepository.startDiscovery()
        _discoveryState.update { it.copy(isScanning = true, scanProgress = 0f) }

        addLog(DiscoveryLog(
            timestamp = System.currentTimeMillis(),
            action = "Discovery Started",
            deviceName = "System",
            success = true
        ))

        // Simulate scan progress
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val scanDuration = 15000L
            val updateInterval = 100L
            val steps = scanDuration / updateInterval

            repeat(steps.toInt()) { step ->
                delay(updateInterval)
                val progress = (step + 1).toFloat() / steps.toFloat()
                _discoveryState.update { it.copy(scanProgress = progress) }
            }

            _discoveryState.update { it.copy(isScanning = false, scanProgress = 1f) }
            emitSuccess(DiscoverySuccess.ScanCompleted(_discoveredDevices.value.size))
        }
    }

    fun stopDiscovery() {
        discoveryControlRepository.stopDiscovery()
        scanJob?.cancel()
        _discoveryState.update { it.copy(isScanning = false, scanProgress = 0f) }

        addLog(DiscoveryLog(
            timestamp = System.currentTimeMillis(),
            action = "Discovery Stopped",
            deviceName = "User",
            success = true
        ))
    }

    fun setDiscoveryMode(mode: MeshDiscoveryService.ServiceDiscoveryMode) {
        discoveryControlRepository.setDiscoveryMode(mode)

        addLog(DiscoveryLog(
            timestamp = System.currentTimeMillis(),
            action = "Mode Changed: ${mode.name}",
            deviceName = "System",
            success = true
        ))
    }

    fun toggleCombatMode() {
        discoveryControlRepository.toggleCombatMode()
        _discoveryState.update { it.copy(isCombatMode = !it.isCombatMode) }

        addLog(DiscoveryLog(
            timestamp = System.currentTimeMillis(),
            action = "Combat Mode Toggled",
            deviceName = "System",
            success = true
        ))
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // SCANNING OPERATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun changeScanMode(mode: ScanMode) {
        val modelMode = when (mode) {
            ScanMode.AGGRESSIVE -> com.aethernet.models.ScanMode.AGGRESSIVE
            ScanMode.BALANCED -> com.aethernet.models.ScanMode.BALANCED
            ScanMode.LOW_POWER -> com.aethernet.models.ScanMode.LOW_POWER
            else -> com.aethernet.models.ScanMode.BALANCED
        }
        _discoveryState.update { it.copy(scanMode = modelMode) }

        addLog(DiscoveryLog(
            timestamp = System.currentTimeMillis(),
            action = "Scan Mode: ${mode.name}",
            deviceName = "System",
            success = true
        ))
    }

    private fun refreshScan() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            try {
                // Trigger a fresh discovery cycle by restarting discovery
                meshDiscoveryService.stop()
                delay(100)
                meshDiscoveryService.start()
                emitSuccess(DiscoverySuccess.DevicesRefreshed(_discoveredDevices.value.size))

                addLog(DiscoveryLog(
                    timestamp = System.currentTimeMillis(),
                    action = "Discovery Refreshed",
                    deviceName = "System",
                    success = true
                ))
            } catch (e: Exception) {
                handleError(DiscoveryError.RefreshFailed(e.message ?: "Refresh failed"))
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // CONNECTION OPERATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun connectToDevice(device: DiscoveredDevice) {
        if (pendingOperations.contains(device.id)) return
        pendingOperations.add(device.id)

        updateDeviceStatus(device.id, DiscoveryStatus.CONNECTING)

        viewModelScope.launch {
            try {
                val transportType = when (device.connectionType) {
                    ConnectionType.WIFI_DIRECT -> com.aethernet.core.TransportType.WIFI_DIRECT
                    ConnectionType.BLE -> com.aethernet.core.TransportType.BLUETOOTH_LE
                    else -> com.aethernet.core.TransportType.WIFI_DIRECT
                }

                val success = connectionManager.connect(device.id, transportType)

                if (success) {
                    updateDeviceStatus(device.id, DiscoveryStatus.CONNECTED)
                    emitSuccess(DiscoverySuccess.DeviceConnected(device.name))

                    addLog(DiscoveryLog(
                        timestamp = System.currentTimeMillis(),
                        action = "Connected",
                        deviceName = device.name,
                        success = true
                    ))
                } else {
                    updateDeviceStatus(device.id, DiscoveryStatus.FAILED)
                    handleError(DiscoveryError.ConnectionFailed(device.name, "Connection refused"))
                }
            } catch (e: Exception) {
                updateDeviceStatus(device.id, DiscoveryStatus.FAILED)
                handleError(DiscoveryError.ConnectionFailed(device.name, e.message ?: "Connection failed"))
            } finally {
                pendingOperations.remove(device.id)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // FRIEND REQUEST OPERATIONS - USING REAL REPOSITORY
    // ═══════════════════════════════════════════════════════════════════════════

    private fun acceptConnectionRequest(request: ConnectionRequest) {
        viewModelScope.launch {
            try {
                val result = friendsRepository.acceptFriendRequest(request.id)
                if (result is FriendActionResult.Success) {
                    removeRequest(request.id)
                    emitSuccess(DiscoverySuccess.RequestAccepted(request.deviceName))

                    addLog(DiscoveryLog(
                        timestamp = System.currentTimeMillis(),
                        action = "Request Accepted",
                        deviceName = request.deviceName,
                        success = true
                    ))
                } else {
                    val errorMsg = (result as? FriendActionResult.Error)?.message ?: "Failed to accept"
                    handleError(DiscoveryError.RequestFailed(errorMsg))
                }
            } catch (e: Exception) {
                handleError(DiscoveryError.RequestFailed(e.message ?: "Accept failed"))
            }
        }
    }

    private fun declineConnectionRequest(request: ConnectionRequest) {
        viewModelScope.launch {
            try {
                val result = friendsRepository.rejectFriendRequest(request.id)
                if (result is FriendActionResult.Success) {
                    removeRequest(request.id)

                    addLog(DiscoveryLog(
                        timestamp = System.currentTimeMillis(),
                        action = "Request Declined",
                        deviceName = request.deviceName,
                        success = true
                    ))
                } else {
                    val errorMsg = (result as? FriendActionResult.Error)?.message ?: "Failed to decline"
                    handleError(DiscoveryError.RequestFailed(errorMsg))
                }
            } catch (e: Exception) {
                handleError(DiscoveryError.RequestFailed(e.message ?: "Decline failed"))
            }
        }
    }

    private fun cancelConnectionRequest(request: ConnectionRequest) {
        viewModelScope.launch {
            try {
                friendsRepository.cancelFriendRequest(request.id)
                removeRequest(request.id)

                addLog(DiscoveryLog(
                    timestamp = System.currentTimeMillis(),
                    action = "Request Cancelled",
                    deviceName = request.deviceName,
                    success = true
                ))
            } catch (e: Exception) {
                handleError(DiscoveryError.RequestFailed(e.message ?: "Cancel failed"))
            }
        }
    }

    private fun addFriendById(id: String) {
        if (id.isBlank()) {
            handleError(DiscoveryError.InvalidInput("Friend ID cannot be empty"))
            return
        }

        viewModelScope.launch {
            try {
                val result = friendsRepository.sendFriendRequest(id, "User-${id.takeLast(4)}", "")
                if (result is FriendActionResult.Success) {
                    emitSuccess(DiscoverySuccess.FriendAdded("Friend request sent"))

                    addLog(DiscoveryLog(
                        timestamp = System.currentTimeMillis(),
                        action = "Friend Request Sent",
                        deviceName = id,
                        success = true
                    ))
                } else {
                    val errorMsg = (result as? FriendActionResult.Error)?.message ?: "Failed to send request"
                    handleError(DiscoveryError.FriendAddFailed(errorMsg))
                }
            } catch (e: Exception) {
                handleError(DiscoveryError.FriendAddFailed(e.message ?: "Add friend failed"))
            }
        }
    }

    private fun removeFriend(friend: TrustedFriend) {
        viewModelScope.launch {
            try {
                friendsRepository.removeFriend(friend.id)

                addLog(DiscoveryLog(
                    timestamp = System.currentTimeMillis(),
                    action = "Friend Removed",
                    deviceName = friend.name,
                    success = true
                ))
            } catch (e: Exception) {
                handleError(DiscoveryError.FriendAddFailed(e.message ?: "Remove friend failed"))
            }
        }
    }

    private fun blockUser(userId: String) {
        viewModelScope.launch {
            try {
                friendsRepository.blockUser(userId)

                addLog(DiscoveryLog(
                    timestamp = System.currentTimeMillis(),
                    action = "User Blocked",
                    deviceName = userId,
                    success = true
                ))
            } catch (e: Exception) {
                handleError(DiscoveryError.RequestFailed(e.message ?: "Block user failed"))
            }
        }
    }

    private fun pingFriend(friend: TrustedFriend) {
        viewModelScope.launch {
            try {
                // TODO: Implement actual ping via messaging service
                delay(500) // Simulate ping
                emitSuccess(DiscoverySuccess.FriendPinged(friend.name))

                addLog(DiscoveryLog(
                    timestamp = System.currentTimeMillis(),
                    action = "Ping Sent",
                    deviceName = friend.name,
                    success = true
                ))
            } catch (e: Exception) {
                handleError(DiscoveryError.PingFailed(friend.name))
            }
        }
    }

    private fun toggleVisibility() {
        _discoveryState.update { it.copy(isVisible = !it.isVisible) }

        addLog(DiscoveryLog(
            timestamp = System.currentTimeMillis(),
            action = if (_discoveryState.value.isVisible) "Now Visible" else "Now Hidden",
            deviceName = "System",
            success = true
        ))
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // HELPER METHODS
    // ═══════════════════════════════════════════════════════════════════════════

    private fun updateDeviceStatus(deviceId: String, status: DiscoveryStatus) {
        _discoveredDevices.update { devices ->
            devices.map { device ->
                if (device.id == deviceId) device.copy(status = status) else device
            }
        }
    }

    private fun removeRequest(requestId: String) {
        _connectionRequests.update { requests ->
            requests.filter { it.id != requestId }
        }
    }

    private fun processRequestTimeouts() {
        val currentTime = System.currentTimeMillis()
        val timeoutThreshold = 120000L // 2 minutes

        _connectionRequests.update { requests ->
            requests.filter { request ->
                currentTime - request.timestamp < timeoutThreshold
            }
        }
    }

    private fun addLog(log: DiscoveryLog) {
        _discoveryLogs.update { logs ->
            (listOf(log) + logs).take(100) // Keep last 100 logs
        }
    }

    private fun handleError(error: DiscoveryError) {
        viewModelScope.launch {
            _errorEvents.emit(error)
        }
    }

    private fun emitSuccess(success: DiscoverySuccess) {
        viewModelScope.launch {
            _successEvents.emit(success)
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // UI MODEL TRANSFORMATIONS
    // ═══════════════════════════════════════════════════════════════════════════

    /**
     * Expose discovered devices as DiscoveredPeerUI for UI layer
     */
    val discoveredPeersUI: StateFlow<List<DiscoveredPeerUI>> =
        discoveredDevices.map { devices ->
            devices.map { device -> device.toDiscoveredPeerUI() }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /**
     * Expose trusted friends as TrustedFriendUI for UI layer
     */
    val trustedFriendsUI: StateFlow<List<TrustedFriendUI>> =
        trustedFriends.map { friends ->
            friends.map { friend -> friend.toTrustedFriendUI() }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /**
     * Expose all nodes as UnifiedNodeData for NodeCard display
     *
     * Combines discovered peers and trusted friends into a single
     * unified list for use with UniversalNodeCard components.
     */
    val allNodesForDisplay: StateFlow<List<UnifiedNodeData>> =
        combine(discoveredPeersUI, trustedFriendsUI) { peers: List<DiscoveredPeerUI>, friends: List<TrustedFriendUI> ->
            peers.map { peer -> peer.toUnifiedNodeData() } +
                    friends.map { friend -> friend.toUnifiedNodeData() }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList<UnifiedNodeData>())

    // ═══════════════════════════════════════════════════════════════════════════
    // CLEANUP
    // ═══════════════════════════════════════════════════════════════════════════

    override fun onCleared() {
        super.onCleared()
        scanJob?.cancel()
        refreshJob?.cancel()
        deviceUpdateJob?.cancel()
        requestTimeoutJob?.cancel()
        deviceCache.clear()
        pendingOperations.clear()
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// EXTENSION FUNCTIONS - UI MODEL TRANSFORMATIONS
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Convert DiscoveredDevice to DiscoveredPeerUI for UI layer
 */
fun DiscoveredDevice.toDiscoveredPeerUI(): DiscoveredPeerUI = DiscoveredPeerUI(
    id = this.id,
    name = this.name,
    lastSeen = this.lastSeen,
    transportType = when (this.connectionType) {
        ConnectionType.WIFI_DIRECT -> com.aethernet.core.TransportType.WIFI_DIRECT
        ConnectionType.BLE -> com.aethernet.core.TransportType.BLUETOOTH_LE
        ConnectionType.HYBRID -> com.aethernet.core.TransportType.NEARBY_CONNECTIONS
        ConnectionType.OFFLINE -> com.aethernet.core.TransportType.BLUETOOTH_CLASSIC
    },
    signalStrength = this.signalStrength,
    aiScore = 0.5f
)

/**
 * Convert TrustedFriend to TrustedFriendUI for UI layer
 */
fun TrustedFriend.toTrustedFriendUI(): TrustedFriendUI = TrustedFriendUI(
    id = this.id,
    name = this.name,
    avatar = this.avatar,
    isOnline = this.isOnline,
    lastSeen = this.lastSeen
)

/**
 * Convert DiscoveredPeerUI to UnifiedNodeData for NodeCard display
 */
fun DiscoveredPeerUI.toUnifiedNodeData(): UnifiedNodeData = UnifiedNodeData(
    nodeId = this.id,
    displayName = this.name,
    isOnline = true,
    signalStrength = this.signalStrength,
    transportType = this.transportType
)

/**
 * Convert TrustedFriendUI to UnifiedNodeData for NodeCard display
 */
fun TrustedFriendUI.toUnifiedNodeData(): UnifiedNodeData = UnifiedNodeData(
    nodeId = this.id,
    displayName = this.name,
    avatar = this.avatar,
    isOnline = this.isOnline,
    relationship = NodeRelationship.FRIEND
)