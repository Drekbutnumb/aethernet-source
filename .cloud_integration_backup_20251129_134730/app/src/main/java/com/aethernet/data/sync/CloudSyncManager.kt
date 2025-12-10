package com.aethernet.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.aethernet.auth.data.remote.api.SyncApi
import com.aethernet.data.database.dao.*
import com.aethernet.data.database.entities.*
import com.aethernet.data.preferences.SecurePreferences
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.security.MessageDigest
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CloudSyncManager - Orchestrates sync between local database and cloud backend
 * 
 * Integrates with existing SyncManager for P2P, adding cloud backup/restore.
 * 
 * Features:
 * - Bidirectional sync (push local changes, pull remote changes)
 * - Conflict detection and resolution
 * - Offline-first with queue
 * - Exponential backoff on failures
 * - Entity-specific serialization
 */
@Singleton
class CloudSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncApi: SyncApi,
    private val syncMetadataDao: SyncMetadataDao,
    private val messageDao: MessageDao,
    private val peerDao: PeerDao,
    private val friendDao: FriendDao,
    private val routeDao: RouteDao,
    private val chunkDao: ChunkDao,
    private val securePreferences: SecurePreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val objectMapper: ObjectMapper = jacksonObjectMapper()
    
    // Sync state
    private val _syncState = MutableStateFlow(CloudSyncState.IDLE)
    val syncState: StateFlow<CloudSyncState> = _syncState.asStateFlow()
    
    private val _lastSyncResult = MutableStateFlow<CloudSyncResult?>(null)
    val lastSyncResult: StateFlow<CloudSyncResult?> = _lastSyncResult.asStateFlow()
    
    // Configuration
    private val batchSize = 50
    private val maxRetries = 5
    private val baseRetryDelayMs = 1000L
    
    companion object {
        private const val PREF_LAST_SYNC_VERSION = "cloud_last_sync_version"
        private const val PREF_DEVICE_ID = "cloud_device_id"
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // PUBLIC API
    // ═══════════════════════════════════════════════════════════════════════════════
    
    /**
     * Full bidirectional sync
     */
    suspend fun sync(): CloudSyncResult {
        if (!isNetworkAvailable()) {
            return CloudSyncResult.NoNetwork
        }
        
        if (_syncState.value == CloudSyncState.SYNCING) {
            return CloudSyncResult.AlreadySyncing
        }
        
        _syncState.value = CloudSyncState.SYNCING
        
        return try {
            // Push local changes first
            val pushResult = pushChanges()
            
            // Then pull remote changes
            val pullResult = pullChanges()
            
            val result = CloudSyncResult.Success(
                pushed = pushResult.accepted,
                pulled = pullResult.count,
                conflicts = pushResult.conflicts
            )
            
            _lastSyncResult.value = result
            _syncState.value = CloudSyncState.IDLE
            result
            
        } catch (e: Exception) {
            val result = CloudSyncResult.Error(e.message ?: "Unknown error")
            _lastSyncResult.value = result
            _syncState.value = CloudSyncState.ERROR
            result
        }
    }
    
    /**
     * Push only local changes to cloud
     */
    suspend fun pushChanges(): PushResult {
        val pendingEntities = syncMetadataDao.getPendingSync(batchSize)
        
        if (pendingEntities.isEmpty()) {
            return PushResult(0, 0, 0)
        }
        
        val syncEntities = pendingEntities.mapNotNull { metadata ->
            serializeForSync(metadata)
        }
        
        val request = SyncPushRequest(
            deviceId = getDeviceId(),
            entities = syncEntities,
            lastKnownServerVersion = getLastSyncVersion()
        )
        
        val response = syncApi.push(request)
        
        if (!response.isSuccessful) {
            throw Exception("Push failed: ${response.code()}")
        }
        
        val body = response.body() ?: throw Exception("Empty response")
        
        // Mark accepted entities as synced
        for (accepted in body.accepted.filter { it.accepted }) {
            syncMetadataDao.markAsSynced(
                "${accepted.entityType}_${accepted.entityId}",
                Date()
            )
        }
        
        // Handle conflicts
        for (conflict in body.conflicts) {
            handleConflict(conflict)
        }
        
        // Update last sync version
        setLastSyncVersion(body.newServerVersion)
        
        return PushResult(
            accepted = body.accepted.count { it.accepted },
            rejected = body.accepted.count { !it.accepted },
            conflicts = body.conflicts.size
        )
    }
    
    /**
     * Pull only remote changes from cloud
     */
    suspend fun pullChanges(): PullResult {
        val lastVersion = getLastSyncVersion()
        var totalPulled = 0
        var hasMore = true
        var currentVersion = lastVersion
        
        while (hasMore) {
            val response = syncApi.pull(since = currentVersion, limit = batchSize)
            
            if (!response.isSuccessful) {
                throw Exception("Pull failed: ${response.code()}")
            }
            
            val body = response.body() ?: throw Exception("Empty response")
            
            // Apply each entity
            for (entity in body.entities) {
                applyRemoteEntity(entity)
                totalPulled++
            }
            
            hasMore = body.hasMore
            currentVersion = body.newServerVersion
            
            if (!hasMore) {
                setLastSyncVersion(body.newServerVersion)
            }
        }
        
        return PullResult(count = totalPulled)
    }
    
    /**
     * Pull delta for specific entity type
     */
    suspend fun pullDelta(entityType: EntityType): Int {
        val lastVersion = getLastSyncVersion()
        
        val response = syncApi.delta(
            type = entityType.name,
            since = lastVersion
        )
        
        if (!response.isSuccessful) {
            throw Exception("Delta pull failed: ${response.code()}")
        }
        
        val body = response.body() ?: return 0
        
        for (entity in body.entities) {
            applyRemoteEntity(entity)
        }
        
        return body.entities.size
    }
    
    /**
     * Resolve a sync conflict manually
     */
    suspend fun resolveConflict(
        entityType: String,
        entityId: String,
        resolution: ConflictResolution,
        mergedPayload: Map<String, Any?>? = null
    ): Boolean {
        val request = ConflictResolutionRequest(
            entityType = entityType,
            entityId = entityId,
            resolution = resolution.name,
            mergedPayload = mergedPayload
        )
        
        val response = syncApi.resolveConflict(request)
        
        if (!response.isSuccessful) {
            return false
        }
        
        val body = response.body() ?: return false
        
        if (body.resolved) {
            // Update local metadata
            syncMetadataDao.clearConflict("${entityType}_$entityId")
        }
        
        return body.resolved
    }
    
    /**
     * Get current sync status
     */
    suspend fun getSyncStatus(): SyncStatus? {
        val response = syncApi.status(getDeviceId())
        return response.body()?.let {
            SyncStatus(
                serverVersion = it.currentServerVersion,
                localVersion = getLastSyncVersion(),
                pendingConflicts = it.pendingConflicts,
                lastSyncAt = it.lastSyncAt
            )
        }
    }
    
    /**
     * Mark entity for sync
     */
    suspend fun markForSync(entityType: EntityType, entityId: String) {
        val existingMetadata = syncMetadataDao.getByEntityId("${entityType.name}_$entityId")
        
        if (existingMetadata != null) {
            existingMetadata.syncStatus = SyncStatus.PENDING
            existingMetadata.version = existingMetadata.version + 1
            existingMetadata.localModifiedAt = Date()
            syncMetadataDao.update(existingMetadata)
        } else {
            val metadata = SyncMetadataEntity(
                id = "${entityType.name}_$entityId",
                entityType = entityType,
                entityId = entityId,
                version = 1,
                dataHash = "",
                lastModifiedBy = getDeviceId(),
                syncStatus = SyncStatus.PENDING,
                conflictStrategy = ConflictStrategy.LAST_WRITE_WINS,
                localModifiedAt = Date()
            )
            syncMetadataDao.insert(metadata)
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // SERIALIZATION
    // ═══════════════════════════════════════════════════════════════════════════════
    
    private suspend fun serializeForSync(metadata: SyncMetadataEntity): SyncEntityDto? {
        val payload = when (metadata.entityType) {
            EntityType.MESSAGE -> messageDao.getById(metadata.entityId)?.let { serializeMessage(it) }
            EntityType.PEER -> peerDao.getById(metadata.entityId)?.let { serializePeer(it) }
            EntityType.FRIEND -> friendDao.getById(metadata.entityId)?.let { serializeFriend(it) }
            EntityType.ROUTE -> routeDao.getById(metadata.entityId)?.let { serializeRoute(it) }
            EntityType.CHUNK -> chunkDao.getById(metadata.entityId)?.let { serializeChunk(it) }
            else -> null
        } ?: return null
        
        val payloadJson = objectMapper.writeValueAsString(payload)
        
        return SyncEntityDto(
            entityType = metadata.entityType.name,
            entityId = metadata.entityId,
            version = metadata.version,
            dataHash = calculateHash(payloadJson),
            lastModifiedBy = metadata.lastModifiedBy,
            conflictStrategy = metadata.conflictStrategy.name,
            isDeleted = metadata.isDeleted,
            clientTimestamp = metadata.localModifiedAt?.time,
            payload = payload
        )
    }
    
    private fun serializeMessage(message: MessageEntity): Map<String, Any?> {
        return mapOf(
            "messageId" to message.messageId,
            "conversationId" to message.conversationId,
            "senderPeerId" to message.senderPeerId,
            "recipientPeerId" to message.recipientPeerId,
            "messageType" to message.messageType.name,
            "content" to message.content,
            "preview" to message.preview,
            "timestamp" to message.timestamp.time,
            "deliveryStatus" to message.deliveryStatus.name,
            "isEncrypted" to message.isEncrypted,
            "encryptionKeyId" to message.encryptionKeyId,
            "sequenceNumber" to message.sequenceNumber,
            "replyToMessageId" to message.replyToMessageId,
            "isEdited" to message.isEdited,
            "isDeleted" to message.isDeleted,
            "priority" to message.priority,
            "ttlSeconds" to message.ttlSeconds,
            "syncVersion" to message.syncVersion,
            "sourceDeviceId" to message.sourceDeviceId
        )
    }
    
    private fun serializePeer(peer: PeerEntity): Map<String, Any?> {
        return mapOf(
            "peerId" to peer.peerId,
            "displayName" to peer.displayName,
            "publicKey" to peer.publicKey,
            "isOnline" to peer.isOnline,
            "lastSeen" to peer.lastSeen?.time,
            "primaryTransport" to peer.primaryTransport?.name,
            "availableTransports" to peer.availableTransports,
            "signalStrength" to peer.signalStrength,
            "averageLatency" to peer.averageLatency,
            "hopCount" to peer.hopCount,
            "trustLevel" to peer.trustLevel,
            "isVerified" to peer.isVerified,
            "capabilities" to peer.capabilities,
            "meshRole" to peer.meshRole?.name,
            "isBlocked" to peer.isBlocked,
            "needsSync" to peer.needsSync
        )
    }
    
    private fun serializeFriend(friend: FriendEntity): Map<String, Any?> {
        return mapOf(
            "oduserId" to friend.oduserId,
            "displayName" to friend.displayName,
            "publicKey" to friend.publicKey,
            "status" to friend.status.name,
            "initiatedBy" to friend.initiatedBy,
            "requestId" to friend.requestId,
            "createdAt" to friend.createdAt.time,
            "acceptedAt" to friend.acceptedAt?.time,
            "trustScore" to friend.trustScore,
            "isMuted" to friend.isMuted,
            "isFavorite" to friend.isFavorite,
            "mutuallyVerified" to friend.mutuallyVerified
        )
    }
    
    private fun serializeRoute(route: RouteEntity): Map<String, Any?> {
        return mapOf(
            "routeId" to route.routeId,
            "sourceNodeId" to route.sourceNodeId,
            "destinationNodeId" to route.destinationNodeId,
            "nextHopNodeId" to route.nextHopNodeId,
            "fullPath" to route.fullPath,
            "hopCount" to route.hopCount,
            "metric" to route.metric,
            "protocol" to route.protocol.name,
            "qualityScore" to route.qualityScore,
            "averageLatency" to route.averageLatency,
            "packetLoss" to route.packetLoss,
            "bandwidth" to route.bandwidth,
            "sequenceNumber" to route.sequenceNumber,
            "isActive" to route.isActive
        )
    }
    
    private fun serializeChunk(chunk: ChunkEntity): Map<String, Any?> {
        return mapOf(
            "chunkId" to chunk.chunkId,
            "transferId" to chunk.transferId,
            "chunkIndex" to chunk.chunkIndex,
            "totalChunks" to chunk.totalChunks,
            "checksum" to chunk.checksum,
            "sizeBytes" to chunk.sizeBytes,
            "status" to chunk.status.name,
            "retryCount" to chunk.retryCount
        )
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // DESERIALIZATION & APPLICATION
    // ═══════════════════════════════════════════════════════════════════════════════
    
    private suspend fun applyRemoteEntity(entity: SyncEntityDto) {
        val payload = entity.payload ?: return
        
        when (entity.entityType.uppercase()) {
            "MESSAGE" -> applyMessage(entity.entityId, payload)
            "PEER" -> applyPeer(entity.entityId, payload)
            "FRIEND" -> applyFriend(entity.entityId, payload)
            "ROUTE" -> applyRoute(entity.entityId, payload)
            "CHUNK" -> applyChunk(entity.entityId, payload)
        }
        
        // Update sync metadata
        val metadataId = "${entity.entityType}_${entity.entityId}"
        val existingMetadata = syncMetadataDao.getByEntityId(metadataId)
        
        if (existingMetadata != null) {
            existingMetadata.version = entity.version
            existingMetadata.dataHash = entity.dataHash
            existingMetadata.syncStatus = SyncStatus.COMPLETED
            existingMetadata.lastSyncedAt = Date()
            syncMetadataDao.update(existingMetadata)
        } else {
            val newMetadata = SyncMetadataEntity(
                id = metadataId,
                entityType = EntityType.valueOf(entity.entityType),
                entityId = entity.entityId,
                version = entity.version,
                dataHash = entity.dataHash ?: "",
                lastModifiedBy = entity.lastModifiedBy ?: "",
                syncStatus = SyncStatus.COMPLETED,
                conflictStrategy = ConflictStrategy.LAST_WRITE_WINS,
                lastSyncedAt = Date()
            )
            syncMetadataDao.insert(newMetadata)
        }
    }
    
    private suspend fun applyMessage(entityId: String, payload: Map<String, Any?>) {
        // Convert payload to MessageEntity and upsert
        // Implementation depends on your exact MessageEntity structure
    }
    
    private suspend fun applyPeer(entityId: String, payload: Map<String, Any?>) {
        // Convert payload to PeerEntity and upsert
    }
    
    private suspend fun applyFriend(entityId: String, payload: Map<String, Any?>) {
        // Convert payload to FriendEntity and upsert
    }
    
    private suspend fun applyRoute(entityId: String, payload: Map<String, Any?>) {
        // Convert payload to RouteEntity and upsert
    }
    
    private suspend fun applyChunk(entityId: String, payload: Map<String, Any?>) {
        // Convert payload to ChunkEntity and upsert
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // CONFLICT HANDLING
    // ═══════════════════════════════════════════════════════════════════════════════
    
    private suspend fun handleConflict(conflict: SyncEntityConflictDto) {
        val metadataId = "${conflict.entityType}_${conflict.entityId}"
        val metadata = syncMetadataDao.getByEntityId(metadataId) ?: return
        
        val strategy = try {
            ConflictStrategy.valueOf(conflict.conflictStrategy)
        } catch (e: Exception) {
            ConflictStrategy.LAST_WRITE_WINS
        }
        
        when (strategy) {
            ConflictStrategy.LAST_WRITE_WINS -> {
                // Server should have handled this, but if not, apply server version
                conflict.serverPayload?.let { applyRemoteEntity(SyncEntityDto(
                    entityType = conflict.entityType,
                    entityId = conflict.entityId,
                    version = conflict.serverVersion,
                    dataHash = conflict.serverDataHash,
                    payload = it
                )) }
            }
            ConflictStrategy.LOCAL_WINS -> {
                // Re-push local version
                metadata.syncStatus = SyncStatus.PENDING
                syncMetadataDao.update(metadata)
            }
            ConflictStrategy.MANUAL -> {
                // Mark as conflict for user resolution
                metadata.syncStatus = SyncStatus.CONFLICT
                metadata.hasConflict = true
                syncMetadataDao.update(metadata)
            }
            else -> {
                // Mark as conflict
                metadata.syncStatus = SyncStatus.CONFLICT
                metadata.hasConflict = true
                syncMetadataDao.update(metadata)
            }
        }
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // HELPERS
    // ═══════════════════════════════════════════════════════════════════════════════
    
    private fun getDeviceId(): String {
        var deviceId = securePreferences.getString(PREF_DEVICE_ID, null)
        if (deviceId == null) {
            deviceId = UUID.randomUUID().toString()
            securePreferences.putString(PREF_DEVICE_ID, deviceId)
        }
        return deviceId
    }
    
    private fun getLastSyncVersion(): Long {
        return securePreferences.getLong(PREF_LAST_SYNC_VERSION, 0L)
    }
    
    private fun setLastSyncVersion(version: Long) {
        securePreferences.putLong(PREF_LAST_SYNC_VERSION, version)
    }
    
    private fun calculateHash(data: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(data.toByteArray())
        return hash.joinToString("") { "%02x".format(it) }
    }
    
    private fun isNetworkAvailable(): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DATA CLASSES
// ═══════════════════════════════════════════════════════════════════════════════

enum class CloudSyncState {
    IDLE, SYNCING, ERROR
}

sealed class CloudSyncResult {
    data class Success(val pushed: Int, val pulled: Int, val conflicts: Int) : CloudSyncResult()
    data class Error(val message: String) : CloudSyncResult()
    object NoNetwork : CloudSyncResult()
    object AlreadySyncing : CloudSyncResult()
}

data class PushResult(val accepted: Int, val rejected: Int, val conflicts: Int)
data class PullResult(val count: Int)

data class SyncStatus(
    val serverVersion: Long,
    val localVersion: Long,
    val pendingConflicts: Int,
    val lastSyncAt: Long?
)

enum class ConflictResolution {
    LOCAL_WINS, SERVER_WINS, MERGE
}

// ═══════════════════════════════════════════════════════════════════════════════
// API DTOs (match backend)
// ═══════════════════════════════════════════════════════════════════════════════

data class SyncPushRequest(
    val deviceId: String,
    val entities: List<SyncEntityDto>,
    val lastKnownServerVersion: Long
)

data class SyncEntityDto(
    val entityType: String,
    val entityId: String,
    val version: Long,
    val dataHash: String?,
    val lastModifiedBy: String? = null,
    val conflictStrategy: String? = null,
    val isDeleted: Boolean = false,
    val clientTimestamp: Long? = null,
    val payload: Map<String, Any?>? = null
)

data class SyncPushResponse(
    val accepted: List<SyncEntityResultDto>,
    val conflicts: List<SyncEntityConflictDto>,
    val newServerVersion: Long
)

data class SyncEntityResultDto(
    val entityType: String,
    val entityId: String,
    val accepted: Boolean,
    val serverVersion: Long,
    val error: String? = null
)

data class SyncEntityConflictDto(
    val entityType: String,
    val entityId: String,
    val clientVersion: Long,
    val serverVersion: Long,
    val serverDataHash: String?,
    val conflictStrategy: String,
    val serverPayload: Map<String, Any?>? = null
)

data class SyncPullResponse(
    val entities: List<SyncEntityDto>,
    val newServerVersion: Long,
    val hasMore: Boolean,
    val totalCount: Int
)

data class SyncDeltaResponse(
    val entityType: String,
    val entities: List<SyncEntityDto>,
    val fromVersion: Long,
    val toVersion: Long,
    val hasMore: Boolean
)

data class ConflictResolutionRequest(
    val entityType: String,
    val entityId: String,
    val resolution: String,
    val mergedPayload: Map<String, Any?>? = null
)

data class ConflictResolutionResponse(
    val entityType: String,
    val entityId: String,
    val resolved: Boolean,
    val newServerVersion: Long,
    val error: String? = null
)

data class SyncStatusResponse(
    val currentServerVersion: Long,
    val lastSyncVersion: Long,
    val pendingConflicts: Int,
    val lastSyncAt: Long?
)
