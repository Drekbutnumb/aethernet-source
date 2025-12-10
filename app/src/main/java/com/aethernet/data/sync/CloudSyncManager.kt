package com.aethernet.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.aethernet.data.remote.api.SyncApi
import com.aethernet.data.remote.dto.*
import com.aethernet.data.db.dao.*
import com.aethernet.data.entities.*
import com.aethernet.data.preferences.SecurePreferences
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import timber.log.Timber
import java.security.MessageDigest
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CloudSyncManager - Orchestrates sync between local database and cloud backend
 *
 * Simplified version that integrates with existing SyncMetadataDao.
 * Uses Gson for JSON serialization (already in project via Retrofit).
 */
@Singleton
class CloudSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncApi: SyncApi,
    private val syncMetadataDao: SyncMetadataDao,
    private val messageDao: MessageDao,
    private val peerDao: PeerDao,
    private val friendDao: FriendDao,
    private val securePreferences: SecurePreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()

    // Sync state
    private val _syncState = MutableStateFlow(CloudSyncState.IDLE)
    val syncState: StateFlow<CloudSyncState> = _syncState.asStateFlow()

    private val _lastSyncResult = MutableStateFlow<CloudSyncResult?>(null)
    val lastSyncResult: StateFlow<CloudSyncResult?> = _lastSyncResult.asStateFlow()

    // Configuration
    private val batchSize = 50

    companion object {
        private const val TAG = "CloudSyncManager"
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
                pushedCount = pushResult,
                pulledCount = pullResult,
                conflictCount = 0
            )

            _lastSyncResult.value = result
            _syncState.value = CloudSyncState.IDLE
            result

        } catch (e: Exception) {
            Timber.e(e, "Sync failed")
            val result = CloudSyncResult.Error(e.message ?: "Unknown error")
            _lastSyncResult.value = result
            _syncState.value = CloudSyncState.ERROR
            result
        }
    }

    /**
     * Push local changes to cloud
     */
    suspend fun pushChanges(): Int {
        val pendingCount = syncMetadataDao.getPendingSyncCount()
        if (pendingCount == 0) return 0

        val batch = syncMetadataDao.getNextSyncBatch(batchSize)
        var pushedCount = 0

        for (syncMeta in batch) {
            try {
                syncMetadataDao.markAsSyncing(syncMeta.syncId)

                val entityDto = serializeEntity(syncMeta)
                if (entityDto != null) {
                    val request = SyncPushRequest(
                        deviceId = getDeviceId(),
                        entities = listOf(entityDto),
                        lastKnownServerVersion = securePreferences.getLong(PREF_LAST_SYNC_VERSION, 0L)
                    )

                    val response = syncApi.push(request)
                    if (response.isSuccessful) {
                        syncMetadataDao.markAsSynced(syncMeta.syncId, Date())
                        pushedCount++
                    } else {
                        syncMetadataDao.markAsFailed(syncMeta.syncId, "HTTP ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                Timber.w(e, "Failed to push entity ${syncMeta.entityId}")
                syncMetadataDao.incrementSyncAttempts(syncMeta.syncId, e.message)
            }
        }

        return pushedCount
    }

    /**
     * Pull remote changes from cloud
     */
    suspend fun pullChanges(): Int {
        val lastVersion = securePreferences.getLong(PREF_LAST_SYNC_VERSION, 0L)

        return try {
            val response = syncApi.pull(
                since = lastVersion,
                limit = batchSize
            )

            if (response.isSuccessful && response.body() != null) {
                val pullResponse = response.body()!!
                var appliedCount = 0

                val entities: List<SyncEntityDto> = pullResponse.entities
                for (entity in entities) {
                    if (applyRemoteChange(entity)) {
                        appliedCount++
                    }
                }

                // Update last sync version
                if (entities.isNotEmpty()) {
                    val maxVersion = entities.maxOf { it.version }
                    securePreferences.putLong(PREF_LAST_SYNC_VERSION, maxVersion)
                }

                appliedCount
            } else {
                0
            }
        } catch (e: Exception) {
            Timber.e(e, "Pull changes failed")
            0
        }
    }

    /**
     * Mark an entity for sync
     */
    suspend fun markForSync(entityType: EntityType, entityId: String) {
        val existing = syncMetadataDao.getSyncForEntity(entityId, entityType)

        if (existing != null) {
            syncMetadataDao.updateSyncStatus(existing.syncId, SyncStatus.PENDING, Date())
        } else {
            val newSync = SyncMetadataEntity(
                syncId = UUID.randomUUID().toString(),
                entityType = entityType.name,
                entityId = entityId,
                syncStatus = SyncStatus.PENDING,
                needsSync = true,
                localModifiedAt = Date(),
                dataHash = "",
                lastModifiedBy = getDeviceId()
            )
            syncMetadataDao.insertSync(newSync)
        }
    }

    /**
     * Resolve a sync conflict
     */
    suspend fun resolveConflict(
        syncId: String,
        resolution: ConflictStrategy,
        chosenData: String? = null
    ): Boolean {
        return try {
            syncMetadataDao.resolveConflict(syncId, resolution, Date())
            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to resolve conflict $syncId")
            false
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ═══════════════════════════════════════════════════════════════════════════════

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun getDeviceId(): String {
        var deviceId = securePreferences.getString(PREF_DEVICE_ID, "")
        if (deviceId.isNullOrEmpty()) {
            deviceId = UUID.randomUUID().toString()
            securePreferences.putString(PREF_DEVICE_ID, deviceId)
        }
        return deviceId
    }

    private suspend fun serializeEntity(syncMeta: SyncMetadataEntity): SyncEntityDto? {
        val entityType = try {
            EntityType.valueOf(syncMeta.entityType)
        } catch (e: Exception) {
            return null
        }

        val payload: String? = when (entityType) {
            EntityType.MESSAGE -> {
                messageDao.getMessage(syncMeta.entityId)?.let { gson.toJson(it) }
            }
            EntityType.PEER -> {
                peerDao.getPeerById(syncMeta.entityId)?.let { gson.toJson(it) }
            }
            EntityType.FRIEND -> {
                friendDao.getFriend(syncMeta.entityId)?.let { gson.toJson(it) }
            }
            else -> null
        }

        return if (payload != null) {
            SyncEntityDto(
                entityType = syncMeta.entityType,
                entityId = syncMeta.entityId,
                version = syncMeta.version,
                dataHash = computeHash(payload),
                lastModifiedBy = getDeviceId(),
                isDeleted = false,
                payload = mapOf("data" to payload)
            )
        } else {
            null
        }
    }

    private suspend fun applyRemoteChange(entity: SyncEntityDto): Boolean {
        // For now, just log - implement actual entity application as needed
        Timber.d("Applying remote change: ${entity.entityType}/${entity.entityId}")
        return true
    }

    private fun computeHash(data: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(data.toByteArray())
        return hash.joinToString("") { "%02x".format(it) }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SYNC STATE & RESULT
// ═══════════════════════════════════════════════════════════════════════════════

enum class CloudSyncState {
    IDLE,
    SYNCING,
    ERROR
}

sealed class CloudSyncResult {
    data class Success(
        val pushedCount: Int,
        val pulledCount: Int,
        val conflictCount: Int
    ) : CloudSyncResult()

    data class Error(val message: String) : CloudSyncResult()
    object NoNetwork : CloudSyncResult()
    object AlreadySyncing : CloudSyncResult()
}