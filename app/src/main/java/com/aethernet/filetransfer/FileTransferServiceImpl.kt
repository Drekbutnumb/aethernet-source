package com.aethernet.filetransfer

import android.content.Context
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.NetworkProfileManager
import com.aethernet.filetransfer.chunking.Chunker
import com.aethernet.messaging.ApplicationDeliveryStatus
import com.aethernet.messaging.ApplicationMessagePriority
import com.aethernet.messaging.ApplicationMessageType
import com.aethernet.messaging.Message
import com.aethernet.messaging.reliability.ReliableMessenger
import com.aethernet.network.connection.PeerCapability
import com.aethernet.peer.PeerRepository
import com.aethernet.policy.manager.PolicyManager
import com.aethernet.telemetry.TelemetryExtensions
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber
import kotlin.coroutines.coroutineContext
import com.aethernet.transport.congestion.DualWindowCongestionController

/**
 * File Transfer Service Interface
 *
 * Provides file transfer capabilities across the mesh network with:
 * - Chunked file transfers with adaptive sizing
 * - Pause/resume functionality
 * - Network reconnection handling
 * - Priority-aware retry logic
 * - Concurrent chunk uploads
 */
interface FileTransferService {
    /**
     * Start a new file transfer
     *
     * @param filePath Local file path
     * @param receiverId Destination peer ID
     * @param fileName Optional custom filename
     * @return Transfer ID for tracking
     * @throws IllegalArgumentException if file is not accessible or peer doesn't support file transfer
     * @throws IllegalStateException if concurrent transfer limit reached
     */
    suspend fun startTransfer(filePath: String, receiverId: String, fileName: String? = null): String

    /**
     * Pause an active transfer
     *
     * @param transferId Transfer ID to pause
     */
    suspend fun pauseTransfer(transferId: String)

    /**
     * Resume a paused transfer
     *
     * @param transferId Transfer ID to resume
     */
    suspend fun resumeTransfer(transferId: String)

    /**
     * Cancel a transfer
     *
     * @param transferId Transfer ID to cancel
     */
    suspend fun cancelTransfer(transferId: String)

    /**
     * Cleanup and shutdown
     */
    fun shutdown()
}

/**
 * File Transfer Service Implementation
 *
 * Production-ready implementation with:
 * - AI-driven adaptive chunk sizing
 * - Concurrent chunk uploads with batching
 * - Exponential backoff retry with AI
 * - Network reconnection awareness
 * - Comprehensive telemetry
 * - Device capability-based concurrency
 */
@Singleton
class FileTransferServiceImpl @Inject constructor(
    private val context: Context,
    private val chunker: Chunker,
    private val reliableMessenger: ReliableMessenger,
    private val policyManager: PolicyManager,
    private val telemetryExtensions: TelemetryExtensions,
    private val retryPolicy: FileTransferRetryPolicy,
    private val networkObserver: NetworkReconnectObserver,
    private val networkProfileManager: NetworkProfileManager,
    private val chunkSizeOptimizer: ChunkSizeOptimizer,
    private val peerRepository: PeerRepository,
    private val congestionController: DualWindowCongestionController,
    private val policyEnforcement: com.aethernet.policy.PolicyEnforcement,
    private val chunkDao: com.aethernet.data.db.dao.ChunkDao,
    private val networkTaskScheduler: com.aethernet.scheduler.NetworkTaskScheduler
) : FileTransferService {
    // REFACTOR: Consider splitting into smaller, focused classes

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeTransfers = mutableMapOf<String, TransferState>()

    init {
        // Start observing network for reconnection
        networkObserver.startObserving()
        
        // Schedule periodic chunk cleanup (every 30 minutes)
        schedulePeriodicCleanup()
    }

    @Throws(Exception::class)
    override suspend fun startTransfer(
        filePath: String,
        receiverId: String,
        fileName: String?
    ): String {
        // Check if peer supports file transfer
        val peerInfo = peerRepository.get(receiverId)
        if (!peerInfo.capabilities.contains(PeerCapability.FILE_TRANSFER)) {
            Timber.w("Peer $receiverId doesn't support file transfer")
            throw IllegalArgumentException("Peer doesn't support file transfer capability")
        }

        // POLICY ENFORCEMENT: Check file transfer policy
        val localPeerId = peerRepository.getLocalPeerId() ?: "local"
        val file = File(filePath)
        if (!policyEnforcement.enforceFileTransfer(localPeerId, receiverId, file.length())) {
            Timber.w("File transfer to $receiverId blocked by policy (size: ${file.length()})")
            throw IllegalStateException("File transfer blocked by policy")
        }

        // POWER-AWARE CONCURRENCY LIMIT
        val maxTransfers = getMaxConcurrentTransfers()
        val currentTransfers = activeTransfers.filter { !it.value.isPaused }.size

        if (currentTransfers >= maxTransfers) {
            val powerMode = networkProfileManager.getCurrentMode()
            Timber.w("File transfer limit reached: $currentTransfers/$maxTransfers (power mode: $powerMode)")
            throw IllegalStateException("Maximum concurrent file transfers reached ($maxTransfers) for current power mode")
        }

        val transfer = try {
            val file = File(filePath)
            if (!file.exists() || !file.canRead()) {
                throw IllegalArgumentException("File not accessible: $filePath")
            }
            FileTransfer(
                fileName = fileName ?: filePath.substringAfterLast('/'),
                filePath = filePath,
                fileSize = file.length(),
                senderId = "local",
                receiverId = receiverId
            )
        } catch (e: SecurityException) {
            Timber.e(e, "Security exception accessing file: $filePath")
            throw IllegalArgumentException("Cannot access file: permission denied", e)
        } catch (e: Exception) {
            Timber.e(e, "Failed to create file transfer for: $filePath")
            throw IllegalArgumentException("File not accessible: ${e.message}", e)
        }

        val state = TransferState(transfer)
        activeTransfers[transfer.id] = state

        val job = scope.launch {
            executeTransfer(state)
        }
        state.job = job

        Timber.d("Started file transfer: ${transfer.id} ($currentTransfers/$maxTransfers active)")
        return transfer.id
    }

    private suspend fun executeTransfer(state: TransferState) {
        val transfer = state.transfer
        val startTime = System.currentTimeMillis()

        try {
            telemetryExtensions.recordTransferStart(transfer.id, transfer.fileSize)

            // Get device tier for chunk concurrency
            val deviceTier = networkProfileManager.getDeviceTier()

            // Use ChunkSizeOptimizer for AI-driven adaptive chunk sizing
            val chunkSize = chunkSizeOptimizer.optimizeChunkSize(
                fileSize = transfer.fileSize,
                networkConditions = chunkSizeOptimizer.assessNetworkConditions(),
                deviceTier = when (deviceTier) {
                    DeviceCapabilitiesManager.PerformanceTier.LOW -> 1
                    DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 2
                    DeviceCapabilitiesManager.PerformanceTier.HIGH -> 3
                }
            )

            Timber.d("Using optimized chunk size: $chunkSize bytes for transfer ${transfer.id}")

            // Chunk the file
            val chunks = try {
                chunker.chunkFile(
                    fileId = transfer.id,
                    filePath = transfer.filePath,
                    chunkSize = chunkSize,
                    senderId = transfer.senderId,
                    recipientId = transfer.receiverId
                )
            } catch (e: Exception) {
                Timber.e(e, "I/O operation failed during chunking")
                throw e
            }

            state.totalChunks = chunks.size

            // CAPABILITY-DRIVEN CHUNK CONCURRENCY
            // Adjust concurrent chunks based on device tier
            val concurrentChunks = when (deviceTier) {
                DeviceCapabilitiesManager.PerformanceTier.LOW -> 1
                DeviceCapabilitiesManager.PerformanceTier.MEDIUM -> 2
                DeviceCapabilitiesManager.PerformanceTier.HIGH -> 3
            }

            Timber.d("Using $concurrentChunks concurrent chunks for transfer ${transfer.id}")

            // Process chunks in batches
            val chunkBatches = chunks.chunked(concurrentChunks)
            for (chunkBatch in chunkBatches) {
                if (!coroutineContext.isActive || state.isPaused) break

                // Upload batch concurrently
                coroutineScope {
                    val results = chunkBatch.map { chunk ->
                        async {
                            if (!coroutineContext.isActive || state.isPaused) return@async false

                            // Use retry policy
                            val result = retryPolicy.executeWithRetry("chunk_${chunk.chunkIndex}") {
                                val message = Message(
                                    senderPeerId = transfer.senderId,
                                    recipientPeerId = transfer.receiverId,
                                    content = chunk.data,
                                    type = ApplicationMessageType.FILE,
                                    priority = ApplicationMessagePriority.NORMAL,
                                    encrypted = true,
                                    requiresAck = true,
                                    deliveryStatus = ApplicationDeliveryStatus.PENDING
                                )

                                reliableMessenger.send(message)
                            }

                            result.isSuccess
                        }
                    }.awaitAll()

                    // Check for failures in batch
                    if (results.any { !it }) {
                        // Pause on any failure in batch
                        state.isPaused = true
                        networkObserver.registerPausedTransfer(transfer.id)
                        Timber.w("Transfer ${transfer.id} paused due to chunk failure in batch")
                        return@coroutineScope
                    }

                    // Update progress for successful batch
                    state.completedChunks += chunkBatch.size
                    val progress = state.completedChunks.toFloat() / state.totalChunks
                    telemetryExtensions.recordTransferProgress(transfer.id, progress)
                }

                // Break outer loop if paused
                if (state.isPaused) break
            }

            if (state.completedChunks == state.totalChunks) {
                val duration = System.currentTimeMillis() - startTime

                telemetryExtensions.recordTransferComplete(transfer.id)

                // Log detailed transfer analytics
                telemetryExtensions.logTransfer(
                    transferId = transfer.id,
                    bytesTransferred = transfer.fileSize,
                    durationMs = duration,
                    transportType = "MESH"
                )

                networkObserver.unregisterTransfer(transfer.id)
                activeTransfers.remove(transfer.id)
                
                // Finalize transfer in database
                finalizeTransfer(transfer.id)
                
                Timber.i("File transfer ${transfer.id} completed in ${duration}ms")
            }

        } catch (e: Exception) {
            Timber.e(e, "File transfer ${transfer.id} failed")
            telemetryExtensions.recordTransferFailed(transfer.id, e.message ?: "Unknown error")
            state.isPaused = true
            networkObserver.registerPausedTransfer(transfer.id)
        }
    }

    override suspend fun pauseTransfer(transferId: String) {
        activeTransfers[transferId]?.let { state ->
            state.job?.cancel()
            state.isPaused = true
            networkObserver.registerPausedTransfer(transferId)
        }
    }

    override suspend fun resumeTransfer(transferId: String) {
        activeTransfers[transferId]?.let { state ->
            if (state.isPaused) {
                state.isPaused = false
                val job = scope.launch {
                    executeTransferFromCheckpoint(state)
                }
                state.job = job
                networkObserver.unregisterTransfer(transferId)
            }
        }
    }

    private suspend fun executeTransferFromCheckpoint(state: TransferState) {
        // Resume from last completed chunk
        Timber.i("Resuming transfer ${state.transfer.id} from chunk ${state.completedChunks}")

        // Re-chunk and send remaining chunks
        val chunkSize = policyManager.getOptimalChunkSize(
            fileSize = state.transfer.fileSize,
            transportType = null
        )

        val allChunks = try {
            chunker.chunkFile(
                fileId = state.transfer.id,
                filePath = state.transfer.filePath,
                chunkSize = chunkSize,
                senderId = state.transfer.senderId,
                recipientId = state.transfer.receiverId
            )
        } catch (e: Exception) {
            Timber.e(e, "I/O operation failed during resume")
            return
        }

        val remainingChunks = allChunks.drop(state.completedChunks)

        remainingChunks.forEachIndexed { _, chunk ->
            if (!coroutineContext.isActive || state.isPaused) return

            val result = retryPolicy.executeWithRetry("chunk_${chunk.chunkIndex}") {
                val message = Message(
                    senderPeerId = state.transfer.senderId,      // Change senderId to senderPeerId
                    recipientPeerId = state.transfer.receiverId,  // Change receiverId to recipientPeerId
                    content = chunk.data,
                    type = ApplicationMessageType.FILE,
                    priority = ApplicationMessagePriority.NORMAL,
                    encrypted = true,
                    requiresAck = true,
                    deliveryStatus = ApplicationDeliveryStatus.PENDING
                )
                reliableMessenger.send(message)
            }

            if (result.isFailure) {
                state.isPaused = true
                networkObserver.registerPausedTransfer(state.transfer.id)
                return
            }

            state.completedChunks++
            val progress = state.completedChunks.toFloat() / state.totalChunks
            telemetryExtensions.recordTransferProgress(state.transfer.id, progress)
        }

        if (state.completedChunks == state.totalChunks) {
            telemetryExtensions.recordTransferComplete(state.transfer.id)
            networkObserver.unregisterTransfer(state.transfer.id)
            activeTransfers.remove(state.transfer.id)
            
            // Finalize transfer in database
            finalizeTransfer(state.transfer.id)
        }
    }

    override suspend fun cancelTransfer(transferId: String) {
        activeTransfers[transferId]?.let { state ->
            state.job?.cancel()
            networkObserver.unregisterTransfer(transferId)
            activeTransfers.remove(transferId)
        }
    }
    
    /**
     * Calculate maximum concurrent transfers based on network intensity profile
     */
    private fun getMaxConcurrentTransfers(): Int {
        val profile = networkProfileManager.getCurrentMode()
        // Use NetworkIntensityProfile.maxFileTransfers which is designed for this purpose
        return profile.maxFileTransfers.coerceIn(1, 8)
    }
    
    /**
     * Finalize a completed transfer in the database
     */
    private fun finalizeTransfer(transferId: String) {
        scope.launch {
            try {
                // Verify all chunks are complete
                val isComplete = chunkDao.isTransferComplete(transferId)
                if (isComplete) {
                    // Mark all chunks as COMPLETED (final state)
                    val chunks = chunkDao.getChunksByStatus(transferId, com.aethernet.data.entities.ChunkStatus.ACKNOWLEDGED)
                    chunks.forEach { chunk ->
                        chunkDao.updateChunkStatus(
                            chunk.chunkId,
                            com.aethernet.data.entities.ChunkStatus.COMPLETED,
                            java.util.Date()
                        )
                    }
                    Timber.i("Transfer $transferId finalized with ${chunks.size} chunks")
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to finalize transfer $transferId")
            }
        }
    }
    
    /**
     * Schedule periodic cleanup of stale/failed chunks
     */
    private fun schedulePeriodicCleanup() {
        // Submit periodic cleanup task every 30 minutes
        scope.launch {
            while (isActive) {
                delay(30 * 60 * 1000L) // 30 minutes
                performCleanup()
            }
        }
    }
    
    /**
     * Perform cleanup of stale transfers and exhausted chunks
     */
    private suspend fun performCleanup() {
        try {
            // Respect power constraints - don't cleanup in emergency mode
            val profile = networkProfileManager.getCurrentMode()
            if (profile == com.aethernet.core.NetworkProfiles.EMERGENCY) {
                Timber.d("Skipping cleanup in EMERGENCY mode")
                return
            }
            
            val now = java.util.Date()
            val staleThreshold = java.util.Date(now.time - 24 * 60 * 60 * 1000L) // 24 hours
            val exhaustedThreshold = java.util.Date(now.time - 7 * 24 * 60 * 60 * 1000L) // 7 days
            
            // Find stale incomplete transfers (not updated in 24h)
            val staleTransfers = chunkDao.getStaleTransfers(staleThreshold)
            Timber.d("Found ${staleTransfers.size} stale transfers")
            
            // Mark stale transfers as failed
            staleTransfers.forEach { transferId ->
                val failedChunks = chunkDao.getChunksByStatus(
                    transferId,
                    com.aethernet.data.entities.ChunkStatus.PENDING
                )
                failedChunks.forEach { chunk ->
                    chunkDao.markChunkAsFailed(chunk.chunkId, "Transfer stale - timeout")
                }
                Timber.i("Marked stale transfer $transferId as failed")
            }
            
            // Delete exhausted chunks (max retries exceeded, > 7 days old)
            val deletedExhausted = chunkDao.deleteExhaustedChunks(exhaustedThreshold)
            Timber.i("Deleted $deletedExhausted exhausted chunks")
            
            // Delete very old completed transfers (> 7 days)
            val deletedCompleted = chunkDao.deleteCompletedOldTransfers(exhaustedThreshold)
            Timber.i("Deleted $deletedCompleted old completed transfer chunks")
            
            telemetryExtensions.recordCleanup(
                staleCount = staleTransfers.size,
                exhaustedCount = deletedExhausted,
                completedCount = deletedCompleted
            )
        } catch (e: Exception) {
            Timber.e(e, "Cleanup failed")
        }
    }

    override fun shutdown() {
        scope.cancel()
        Timber.d("Service shutdown complete")
    }
}

private data class TransferState(
    val transfer: FileTransfer,
    var totalChunks: Int = 0,
    var completedChunks: Int = 0,
    var isPaused: Boolean = false,
    var job: Job? = null
)